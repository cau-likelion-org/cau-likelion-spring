<div align="center">

# 중앙대학교 멋쟁이사자처럼 공식 홈페이지 (Server)

<p>
동아리 소개부터 아기사자 활동 관리, 신규 부원 리크루팅까지<br>
한 서버에서 처리합니다.
</p>

<a href="https://cau-likelion.org/"><img src="https://img.shields.io/badge/서비스_바로가기-cau--likelion.org-FF7710?style=for-the-badge" alt="서비스"></a>

<br><br>

<img src="https://img.shields.io/badge/Java_17-007396?style=flat-square&logo=openjdk&logoColor=white">
<img src="https://img.shields.io/badge/Spring_Boot_4.1-6DB33F?style=flat-square&logo=springboot&logoColor=white">
<img src="https://img.shields.io/badge/MySQL_8.4-4479A1?style=flat-square&logo=mysql&logoColor=white">
<img src="https://img.shields.io/badge/Docker-2496ED?style=flat-square&logo=docker&logoColor=white">
<img src="https://img.shields.io/badge/AWS-232F3E?style=flat-square&logo=amazonwebservices&logoColor=white">
<img src="https://img.shields.io/badge/GitHub_Actions-2088FF?style=flat-square&logo=githubactions&logoColor=white">

</div>

<br>

<br>

## 아키텍처

<img width="1600" height="1040" alt="architecture" src="https://github.com/user-attachments/assets/baee319b-fa10-4a88-a48d-a399e8429f1f" />

- `main`에 push하면 GitHub Actions가 빌드해서 Docker 이미지를 GHCR에 올리고, EC2는 그 이미지를 받아 컨테이너만 교체합니다.
- 요청은 Elastic IP → nginx(HTTPS) → Spring Boot 순서로 들어오고, 데이터는 RDS(MySQL), 파일은 S3, 컨테이너 로그는 CloudWatch Logs에 저장됩니다.

<br>

## 기술 스택

| 구분 | 사용 기술 |
|---|---|
| Language / Framework | Java 17, Spring Boot 4.1, Spring Data JPA, Spring Security |
| Database | MySQL 8.4 (AWS RDS) |
| Infra | AWS EC2 (t3.micro), S3, CloudWatch Logs, nginx, Docker |
| CI/CD | GitHub Actions, GHCR |
| 인증 | Google OAuth (ID Token), JWT |
| 기타 | Bucket4j (요청 제한), Thumbnailator·WebP (이미지 처리), Firebase Admin (FCM), Gmail SMTP, springdoc (Swagger), k6 (부하 테스트) |

<br>

## 주요 기능

| 도메인 | 기능 |
|---|---|
| 소개 페이지 | 트랙·커리큘럼·인재상·FAQ·정량 지표·활동·로드맵 관리, 랜딩에 노출할 프로젝트 지정 |
| 프로젝트 · 갤러리 · 블로그 | 프로젝트 게시, 추억·세션 갤러리, 블로그 URL만 넣으면 썸네일·요약을 스크래핑해 등록 |
| 아기사자 관리 | 주차별 과제 제출·평가(개별 마감일 지원), 출결 체크, 상벌점 계산 |
| 리크루팅 | 회차·공고 관리, 지원자 계정과 이메일 인증, 지원서·파일 제출, 면접 시간 선택, 서류·최종 결과 공개 예약, 결과 조회, 지원 현황 대시보드, CSV 내보내기 |
| 알림 | 모집 알림 구독, 모집 공고 메일 예약 발송, FCM 푸시 |

<br>

## 신경 쓴 부분

### 1. 메모리 1GB 서버에서 안정적으로 운영하기

EC2 t3.micro(메모리 1GB) 한 대에 nginx와 Spring Boot가 같이 떠 있어서, JVM이 메모리를 다 쓰면 리눅스가 프로세스를 예고 없이 죽일 수 있었습니다.

- k6로 운영과 같은 제한(메모리 700MB, CPU 2개)을 건 컨테이너에 부하 테스트를 하며 메모리를 항목별로 측정
- 힙 400MB → 300MB (실제 사용은 최대 약 190MB), Tomcat 스레드 200 → 100, 스레드 스택 1MB → 512KB, malloc 영역 2개로 제한
- 힙 밖 메모리 약 445MB → 약 330MB로 줄이고, 컨테이너 한도(700MB) 안에서 nginx·OS가 쓸 여유 확보
- 힙이 부족하면 반쯤 죽은 채로 버티지 않고 바로 종료 → Docker가 재시작

### 2. 부하 테스트로 병목 찾기

공개 API와 리크루팅 시나리오(지원 페이지 조회, 마감 직전 제출, 결과 공개 순간)를 k6로 재현했습니다.

- 프로젝트 목록 조회의 N+1 문제 발견 (목록 1번에 쿼리 307번)
- 연관 데이터를 한 번에 불러오도록 바꿔 쿼리 307 → 10번
- 200명 동시 접속 기준 p95 1,488ms → 141ms, 처리량 초당 약 107건 → 약 194건

자세한 측정 방법과 결과는 [`loadtest/README.md`](loadtest/README.md)에 있습니다.

### 3. 배포 자동화

- EC2에서 직접 빌드하면 메모리 부족으로 죽을 수 있어서, 빌드는 GitHub Actions에서 하고 EC2는 GHCR 이미지만 받아 실행
- 컨테이너 로그를 CloudWatch Logs로 보내서 재배포로 컨테이너가 지워져도 로그가 남음 (EC2 IAM 역할로 인증해서 키를 따로 두지 않음)

### 4. 파일 업로드

- **리크루팅 첨부 파일**: 서버를 거치지 않고 presigned URL로 브라우저에서 S3에 바로 업로드. 임시 경로에 올린 뒤 제출할 때 정식 경로로 옮기고, 제출되지 않은 임시 파일은 S3 수명 주기 규칙으로 하루 뒤 자동 삭제
- 지원 파일은 비공개 경로에 저장하고, 볼 때만 기한이 있는 열람 링크를 발급
- **일반 이미지**: 업로드할 때 긴 변 1920px로 리사이징 (헤더만 먼저 읽어 크기를 확인하고, 작은 이미지는 원본 유지)
- 기존 이미지 약 580장을 WebP로 일괄 변환하는 일회용 스크립트 작성 ([`scripts/image-webp-migration`](scripts/image-webp-migration))

### 5. 지원자 개인정보 보관·파기

리크루팅은 이름, 연락처, 학번 같은 개인정보를 다루기 때문에 보관 기간을 정하고 자동으로 지우게 했습니다.

| 대상 | 파기 시점 |
|---|---|
| 미제출자 · 불합격자 | 최종 결과 공개 후 3개월 (결과 확인 기간이 끝난 뒤) |
| 합격자 | 해당 기수 활동 연도의 12월 31일 이후 |

- 매일 04:00 스케줄러가 보관 기간이 지난 지원서·첨부 파일·계정을 삭제
- 지운 뒤에도 회차별 통계를 볼 수 있도록, 삭제 직전에 개인을 식별할 수 없는 집계만 스냅샷으로 남김 (스냅샷 생성과 삭제를 한 트랜잭션으로 묶어서 통계 없이 원본만 사라지는 일이 없게 함)

### 6. 동시 요청 처리

- 같은 지원자의 지원서가 두 번 저장되지 않도록 DB 유니크 제약을 두고, 동시에 제출하면 "이미 지원함"으로 응답
- 지원서가 들어온 뒤에는 문항·면접 시간 설정을 바꿀 수 없게 잠금
- 통계 스냅샷은 회차 행에 락을 걸어 동시에 조회해도 한 번만 생성

### 7. 요청 제한

- IP별 요청 횟수 제한 (전체 1분 200회, 로그인·계정·인증번호 확인 1분 60회, 인증번호 발송·알림 구독 신청 1분 5회)
- 지원 파일 업로드 주소 발급은 지원자마다 최대 20회, 30초마다 1회씩 다시 사용 가능 (Bucket4j)
- 이메일 인증번호는 5분 유효, 재발송은 60초 뒤부터, 5번 틀리면 무효
- 비밀번호 해싱은 CPU를 많이 써서 동시에 실행되는 수를 제한

<br>

## 패키지 구조

도메인별로 패키지를 나누고, 각 도메인 안은 `controller / service / repository / domain / dto`로 구성했습니다.

```text
com.example.cau_likelion_spring
 ├── global          # 공통 설정, 예외 처리, JWT, 요청 제한, 파일 업로드, 메일
 ├── auth            # 구글 로그인, JWT 발급
 ├── member          # 회원, 가입 허용 이메일, FCM 토큰
 ├── organization    # 기수, 파트
 ├── intro           # 소개·랜딩 페이지 콘텐츠
 ├── project         # 프로젝트
 ├── gallery         # 갤러리 (프로젝트 / 추억 / 세션)
 ├── blog            # 블로그 큐레이션
 ├── assignment      # 과제
 ├── attendance      # 출결
 ├── mypage          # 마이페이지 (상벌점 등)
 ├── notification    # 모집 알림 구독, 메일 발송
 └── recruitment     # 리크루팅
```

<br>

## 로컬 실행

```bash
cp .env.example .env      # 값 채우기
docker compose up -d --build
```

환경변수, IDE에서 실행하는 방법, 배포 환경 참고사항은 [`docs/setup.md`](docs/setup.md)에 있습니다.<br>
API 문서는 서버 실행 후 `/swagger-ui/index.html`에서 볼 수 있습니다.

<br>
