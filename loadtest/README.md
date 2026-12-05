# 공개 API 부하 테스트

비로그인 사용자도 호출할 수 있는 API(`SecurityConfig`의 `permitAll`)가 요청이 몰렸을 때 얼마나 버티는지 확인한다.
개선(N+1 해결, rate limit 등) 전후에 **같은 데이터, 같은 시나리오**로 측정해서 비교한다.

## 파일 구성

| 파일 | 역할 |
|---|---|
| `../docker-compose.loadtest.yml` | 백엔드 컨테이너에 운영(EC2 t3.micro)과 같은 제한(메모리 700m, CPU 2개)을 덧씌움 |
| `seed.sql` | 테스트 데이터 (기수 901~905, FAQ `[LT]` 표시) |
| `cleanup.sql` | `seed.sql`로 넣은 데이터만 삭제 |
| `smoke.js` | 가상 사용자 1명으로 대상 API가 200을 주는지 확인 |
| `single-api.js` | API 하나에 가상 사용자 10 → 50 → 100 → 200명, 단계마다 1분 |
| `mixed.js` | FAQ 50% / 프로젝트 목록 30% / 블로그 목록 20%를 섞어서 호출 |
| `lib/common.js` | 단계별 scenario, 판정 기준(p95 < 1초, 실패율 < 1%), 결과 저장 |
| `results/` | 테스트 결과 JSON (k6 `handleSummary`가 저장) |

## 실행 순서

```bash
# 0. k6 설치 (최초 1회)
brew install k6

# 1. 운영과 같은 제한으로 서버 실행
docker compose -f docker-compose.yml -f docker-compose.loadtest.yml up -d --build

# 2. 테스트 데이터 넣기 (로컬 DB 전용)
set -a; source .env; set +a
docker exec -i chunghaha-db mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" < loadtest/seed.sql

# 3. 스모크 테스트
k6 run loadtest/smoke.js

# 4. 단일 API 테스트 (테스트 사이에 1분 정도 쉬기)
k6 run -e TARGET=/api/admin/faqs loadtest/single-api.js        # 기준선
k6 run -e TARGET=/api/projects loadtest/single-api.js
k6 run -e TARGET=/api/blogs loadtest/single-api.js
k6 run -e TARGET=/api/gallery/projects loadtest/single-api.js

# 5. 혼합 테스트
k6 run loadtest/mixed.js

# 테스트 중 다른 터미널에서 서버 자원 확인
docker stats chunghaha-backend

# 6. 정리
docker exec -i chunghaha-db mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" < loadtest/cleanup.sql
docker compose -f docker-compose.yml -f docker-compose.loadtest.yml down
```

선택 옵션: `-e VU_LEVELS=10,50,100,200`, `-e STAGE_DURATION=1m`, `-e THINK_TIME=1` (요청 사이 대기 초)

## 결과 해석 시 주의

- 로컬은 t3 CPU 크레딧 제한이 없고 DB가 같은 PC에 있어서 **운영보다 좋게 나온다** → "최대치"로 해석
- 가상 사용자는 요청 후 1초 쉬므로, 가상 사용자 수 ≈ 초당 요청 수의 상한
- 부하 생성기(k6)와 서버가 같은 PC의 CPU를 나눠 쓴다

## 결과 기록

### 개선 전 부하 테스트 (2026-11-11, `develop` 3d704ee)

200명 단계 기준. 판정 기준은 p95 < 1,000ms, 실패율 < 1%.

| API | p95 (ms) | 초당 처리 (최대 200) | 최대 CPU | 최대 메모리 | 판정 |
|---|---|---|---|---|---|
| `GET /api/projects` | **1,488** | **106.9** | 216% | 664MB | ❌ 기준 초과 |
| `GET /api/blogs` | 94 | 195.9 | 49% | 656MB | ✅ |
| `GET /api/gallery/projects` | 61 | 198.2 | 37% | 656MB | ✅ |
| `GET /api/admin/faqs` (기준선) | 29 | 200.0 | 44% | 580MB | ✅ |
| 혼합 (FAQ 50 / 프로젝트 30 / 블로그 20) | 114 | 192.0 | 205% | 655MB | ✅ (max 2.4초 섞임) |

- 모든 테스트에서 실패한 요청은 0건, 컨테이너 재시작 0회
- `GET /api/projects`는 100명부터 p95가 590ms로 오르기 시작했고, 200명에서 CPU 2개를 모두 쓰면서 처리량이 초당 약 107건에서 멈춤 (N+1: 목록 1번에 쿼리 301번, 응답 약 264KB)
- 혼합 테스트에서 FAQ의 p95는 25ms로 낮았지만, 200명 단계에서 최대 2초 응답이 섞임 → 무거운 API의 영향이 가벼운 API에 번지기 시작
- 나머지 API는 200명까지 여유가 있어서, 진짜 한계를 알려면 스트레스 테스트(`-e VU_LEVELS=300,500,800,1000` 또는 `-e THINK_TIME=0`)가 필요

### 개선 전 스트레스 테스트 (2026-11-16, `develop` 3d704ee)

가상 사용자 300 → 500 → 800 → 1000명, 단계마다 1분. 나머지 조건은 부하 테스트와 같다.

```bash
k6 run -e VU_LEVELS=300,500,800,1000 -e TARGET=/api/projects loadtest/single-api.js
k6 run -e VU_LEVELS=300,500,800,1000 loadtest/mixed.js
```

1000명 이상은 macOS 기본 파일 열기 제한에 걸릴 수 있어서 먼저 `ulimit -n 10240`을 실행한다.

**p95 응답 시간 (ms)**

| API | 300명 | 500명 | 800명 | 1000명 |
|---|---|---|---|---|
| `GET /api/projects` | **4,731** | **6,690** | **9,610** | **11,284** |
| 혼합 | 486 | **1,497** | **3,513** | **4,911** |
| `GET /api/blogs` | 93 | 82 | 643 | **2,021** |
| `GET /api/gallery/projects` | 70 | 188 | 106 | 459 |
| `GET /api/admin/faqs` | 63 | 68 | 186 | 87 |

**초당 처리량** (단계별 요청 수 ÷ 60초, 대략값. 1000명이면 최대 약 1000)

| API | 300명 | 500명 | 800명 | 1000명 |
|---|---|---|---|---|
| `GET /api/projects` | **97** | **102** | **109** | **113** |
| 혼합 | 277 | 307 | 286 | 287 |
| `GET /api/blogs` | 295 | 485 | 720 | **585** |
| `GET /api/gallery/projects` | 290 | 467 | 774 | 908 |
| `GET /api/admin/faqs` | 285 | 488 | 755 | 960 |

**최대 CPU / 메모리**

| API | 최대 CPU | 최대 메모리 |
|---|---|---|
| `GET /api/projects` | 216% | 698.7MB |
| 혼합 | 249% | 698.8MB |
| `GET /api/blogs` | 260% | 696.3MB |
| `GET /api/gallery/projects` | 279% | 697.8MB |
| `GET /api/admin/faqs` | 158% | 670.8MB |

- 모든 테스트에서 실패한 요청 0건, 컨테이너 재시작 0회, OOM 0회
- `GET /api/projects`의 한계는 초당 약 100~110건. 사용자를 늘려도 처리량은 그대로고 응답 시간만 늘어남 (요청이 Tomcat 대기열에서 기다림)
- 혼합에서는 서버 전체가 초당 약 290건에서 멈춤. 혼자서는 1000명에서도 p95 87ms였던 FAQ가 p95 3.5초까지 느려짐 → 프로젝트 목록이 서버 전체의 한계를 정함
- `GET /api/blogs`는 800~1000명 사이에서 한계. 1000명에서는 처리량이 오히려 줄어듦 (720 → 585). 페이지네이션이 없어 응답이 크고, 테스트 동안 받은 데이터가 12GB
- FAQ와 갤러리는 1000명까지 통과. 다만 1000명 단계에서는 k6도 같은 PC의 CPU를 많이 써서, 서버의 한계가 아니라 측정 범위의 한계일 수 있음
- 메모리가 제한(700MB)에 거의 닿음. 테스트 후에도 673MB로 여유 약 26MB (테스트 전 642MB)
- 실패가 0건인 것은 k6가 응답을 60초까지 기다리기 때문. 운영에서는 nginx가 60초가 지나면 504를 준다

### 테스트 중 발견

- `/api/health`는 `SecurityConfig`에 permitAll로만 등록돼 있고 컨트롤러가 없음. 없는 경로 요청이 404가 아닌 500으로 응답되고, 매번 스택 트레이스가 로그에 남음

### 개선 후 ① 프로젝트 목록 N+1 해결 (2026-12-03, `develop` 7d71da4)

#197(`findAllByProjectIn`으로 N+1 제거, 목록 조회 쿼리 307 → 10) 반영 후 같은 조건으로 다시 측정했다.
이번 변경의 영향을 받는 프로젝트 목록·혼합과, 측정 환경이 개선 전과 같은지 보는 기준선(FAQ)만 측정했다.
측정 중에는 같은 PC의 다른 컨테이너를 멈춰 개선 전과 조건을 맞췄다.

**부하 테스트 (200명 단계)**

| API | p95 (ms) 전 → 후 | 초당 처리 전 → 후 | 최대 CPU 전 → 후 | 최대 메모리 전 → 후 | 판정 |
|---|---|---|---|---|---|
| `GET /api/projects` | 1,488 → **141** | 106.9 → **194** | 216% → 157% | 664 → 673MB | ✅ (전: ❌) |
| 혼합 | 114 → **44** | 192.0 → 199 | 205% → **72%** | 655 → 666MB | ✅ |
| `GET /api/admin/faqs` (기준선) | 29 → 29 | 200.0 → 199 | 44% → 45% | 580 → 603MB | ✅ |

**스트레스 테스트 p95 응답 시간 (ms), 전 → 후**

| API | 300명 | 500명 | 800명 | 1000명 |
|---|---|---|---|---|
| `GET /api/projects` | 4,731 → **374** | 6,690 → **1,520** | 9,610 → **2,907** | 11,284 → **4,234** |
| 혼합 | 486 → **50** | 1,497 → **37** | 3,513 → **686** | 4,911 → **1,091** |
| `GET /api/admin/faqs` (기준선) | 63 → 38 | 68 → 52 | 186 → 62 | 87 → 56 |

**스트레스 테스트 초당 처리량, 전 → 후**

| API | 300명 | 500명 | 800명 | 1000명 |
|---|---|---|---|---|
| `GET /api/projects` | 97 → **285** | 102 → **292** | 109 → **301** | 113 → **296** |
| 혼합 | 277 → 297 | 307 → **494** | 286 → **641** | 287 → **708** |
| `GET /api/admin/faqs` (기준선) | 285 → 298 | 488 → 493 | 755 → 776 | 960 → 970 |

**스트레스 테스트 최대 CPU / 메모리, 전 → 후**

| API | 최대 CPU | 최대 메모리 |
|---|---|---|
| `GET /api/projects` | 216% → 217% | 698.7 → 699.8MB |
| 혼합 | 249% → 209% | 698.8 → 699.8MB |
| `GET /api/admin/faqs` | 158% → 115% | 670.8 → 698.7MB |

- 기준선(FAQ)이 개선 전과 거의 같아서, 두 측정의 환경은 비교할 수 있는 수준
- 모든 테스트에서 실패한 요청 0건, 컨테이너 재시작 0회, OOM 0회
- `GET /api/projects`의 한계가 초당 약 100~110건 → **약 290~300건으로 약 3배**. 200명까지는 기준(p95 < 1초) 통과, 500명부터는 다시 CPU 2개를 다 쓰면서 처리량이 멈추고 응답 시간만 늘어남
- 혼합에서 서버 전체 한계가 초당 약 290건 → **약 700건으로 약 2.4배**. 500명까지는 p95 37ms로 여유. 800명부터는 프로젝트 목록이 CPU를 차지하면서 FAQ·블로그도 p95 약 800ms로 함께 느려짐
- 남은 병목: 프로젝트 목록 응답이 여전히 큼(스트레스 테스트 한 번에 받은 데이터 18.7GB). 페이지네이션은 이번 계획에서 제외했으므로 rate limit으로 요청 수를 제한하는 것이 다음 단계
- 메모리는 여전히 제한(700MB)에 거의 닿음(최대 699.8MB). JVM 메모리 점검이 필요
(N+1 해결, rate limit 적용 후 같은 시나리오로 측정해서 채운다)

---

# 리크루팅 시나리오

모집 기간에 요청이 몰리는 순간 3개를 재현한다. 위 공개 API 테스트와 같은 서버 환경(`docker-compose.loadtest.yml`), 같은 판정 기준(p95 < 1초, 실패율 < 1%)을 쓴다.

## 파일 구성

| 파일 | 역할 |
|---|---|
| `seed-recruitment.sql` | 기수 906 회차 (접수 중 + 서류 결과 공개됨), 파트 2개, 문항, 지원자 300명 (`lt-r{번호}@test.com` / `test1234`) |
| `cleanup-recruitment.sql` | 위 데이터와 테스트 중 생긴 지원서만 삭제 |
| `lib/recruitment.js` | 로그인, 회차 정보 조회, 업로드 주소 발급 + S3 업로드, 제출 |
| `files/` | 업로드용 작은 파일 (PNG 68B, PDF 193B) |
| `recruitment-apply-page.js` | ① 지원하기 페이지 조회: 공고 → 폼 선택지 → 면접 시간 → 문항 (10 → 50 → 100 → 200명) |
| `recruitment-submit.js` | ② 마감 직전 제출: 201~300번 100명이 동시에 로그인 → 파일 2개 업로드 → 제출 |
| `recruitment-result-open.js` | ③ 결과 공개 순간: 1~300번이 10초 안에 몰려서 로그인 → 서류 결과 조회 |
| `monitor.sh` | 테스트 중 서버 컨테이너 CPU·메모리를 1초마다 CSV로 기록 |

## 실행 순서

```bash
# 1. 운영과 같은 제한으로 서버 실행 (GC 로그 포함)
docker compose -f docker-compose.yml -f docker-compose.loadtest.yml up -d --build

# 2. 테스트 데이터 넣기 (한글이 깨지지 않게 utf8mb4)
set -a; source .env; set +a
docker exec -i chunghaha-db mysql --default-character-set=utf8mb4 -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" < loadtest/seed-recruitment.sql

# 3. 시나리오마다: 다른 터미널에서 모니터링을 켜고 k6 실행
./loadtest/monitor.sh recruitment-apply-page        # 터미널 A
k6 run loadtest/recruitment-apply-page.js           # 터미널 B
#    k6가 끝나면 터미널 A에서 Ctrl+C

./loadtest/monitor.sh recruitment-result-open
k6 run loadtest/recruitment-result-open.js

./loadtest/monitor.sh recruitment-submit
k6 run loadtest/recruitment-submit.js               # 다시 돌리려면 cleanup → seed 후

# 4. GC 로그 꺼내기 (서버 재시작 전까지 누적되므로 시나리오마다 서버를 다시 띄우면 구분이 쉽다)
docker cp chunghaha-backend:/tmp/gc.log loadtest/results/gc-recruitment.log

# 5. 정리
docker exec -i chunghaha-db mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" < loadtest/cleanup-recruitment.sql
docker compose -f docker-compose.yml -f docker-compose.loadtest.yml down
```

- 결과 공개 시나리오는 제출 시나리오보다 **먼저** 돌린다 (제출 후엔 201~300번이 "평가 중"으로 바뀜)
- 제출 시나리오는 실제 S3 버킷에 작은 파일을 올린다. `recruitment/tmp/`는 하루 뒤 자동 삭제되고, 정식 폴더(`recruitment/{회차 id}/`)는 콘솔에서 지운다
- 로컬(맥)에서는 운영처럼 스왑이 생기지 않으므로, 스왑 영향은 운영과 같은 EC2에서 확인해야 한다

## 결과 기록

### 개선 전

(측정 후 채운다)

### 개선 후

(JVM·Tomcat 설정 조정 후 같은 시나리오로 측정해서 채운다)
