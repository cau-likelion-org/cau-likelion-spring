# 기존 S3 이미지 WebP 일괄 변환

Vercel 이미지 최적화를 끄기 위해, 예전에 올라간 무거운 PNG/JPG를 WebP로 바꾸는 일회성 작업입니다.
서버 코드는 바꾸지 않습니다.

- **대상**: 세션·추억·프로젝트 갤러리(썸네일+이미지), 프로젝트 이미지·배너 중 `.png/.jpg/.jpeg`
- **변환**: WebP(품질 80), 긴 변 최대 2400px (작은 이미지는 확대하지 않음), 회전 정보(EXIF) 적용
- **제외**: GIF, 움직이는 이미지 (용량이 커지는 이미지도 변환하고 `results.csv`에 "늘어남"으로 표시)
- **방식**: 같은 경로에 `.webp`로 새로 올리고 DB 주소를 바꿈 → 원본은 확인이 끝날 때까지 남겨 둠

```
SQL ① 목록 뽑기 (EC2)  →  Python 변환·업로드 (노트북)  →  SQL ② 주소 바꾸기 (EC2)
```

## 파일

| 파일 | 역할 | 실행 위치 |
|---|---|---|
| `01-export-targets.sql` | DB에서 바꿀 사진 주소 목록 뽑기 | EC2 |
| `convert_to_webp.py` | 다운로드 → 변환 → 업로드, ②·③ SQL 생성 | 노트북 |
| `delete_originals.py` | 확인이 끝난 뒤 원본 삭제 | 노트북 |

실행하면 생기는 파일 (커밋되지 않음): `targets.csv`, `results.csv`, `02-update-urls.sql`, `03-rollback-urls.sql`, `deleted-originals.csv`

## 0. 준비 (노트북, 처음 한 번)

```bash
cd scripts/image-webp-migration
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
```

이 폴더에 `.env` 파일을 만들고 **운영 버킷** 값을 넣습니다. (루트 `.gitignore`의 `.env` 규칙으로 커밋되지 않음)

```
AWS_ACCESS_KEY=...
AWS_SECRET_KEY=...
AWS_REGION=ap-northeast-2
AWS_S3_BUCKET=chunghaha-storage
```

## 1. 대상 목록 뽑기 (EC2)

`01-export-targets.sql`을 EC2로 복사한 뒤 실행합니다.

```bash
# 노트북에서
scp -i <키.pem> scripts/image-webp-migration/01-export-targets.sql <사용자>@<EC2 주소>:~/

# EC2에서 (비밀번호는 화면에 안 보이게 입력)
read -s MYSQL_PWD && export MYSQL_PWD
docker run --rm -i -e MYSQL_PWD mysql:8.4 \
  mysql -h <RDS 엔드포인트> -u chunghaha -N -B chunghaha < ~/01-export-targets.sql > ~/targets.csv
wc -l ~/targets.csv && head ~/targets.csv
```

`targets.csv`를 노트북의 이 폴더로 가져옵니다.

```bash
# 노트북에서
scp -i <키.pem> <사용자>@<EC2 주소>:~/targets.csv scripts/image-webp-migration/
```

> `head`로 본 주소가 `https://chunghaha-storage.s3...amazonaws.com/...` 형태가 아니라 CloudFront 등 다른 도메인이면,
> 아래 2·3단계 명령에 `--extra-host <그 도메인>`을 붙여 주세요.

## 2. 시험 실행 (노트북)

```bash
# 업로드 없이 10장만 변환해서 용량 확인
python convert_to_webp.py --env-file .env --dry-run --limit 10

# 실제로 10장 업로드
python convert_to_webp.py --env-file .env --limit 10
```

`results.csv`의 `new_url`을 브라우저로 열어 화질을 확인합니다. (이 단계에서는 사이트에 아무 변화가 없습니다)

## 3. 전체 실행 (노트북)

```bash
python convert_to_webp.py --env-file .env
```

- 이미 처리한 사진은 넘어가므로, 중간에 끊겨도 같은 명령을 다시 실행하면 됩니다
- 실패한 사진은 다시 실행할 때 재시도합니다. 계속 실패하면 `results.csv`의 `note` 칸을 확인하세요
- 끝나면 `02-update-urls.sql`, `03-rollback-urls.sql`이 생성되고 요약이 출력됩니다

## 4. DB 주소 바꾸기 (EC2)

운영진이 글을 수정하지 않는 시간에 진행합니다.

```bash
# 노트북에서
scp -i <키.pem> scripts/image-webp-migration/02-update-urls.sql scripts/image-webp-migration/03-rollback-urls.sql <사용자>@<EC2 주소>:~/

# EC2에서 - 먼저 대상 테이블 백업
read -s MYSQL_PWD && export MYSQL_PWD
docker run --rm -i -e MYSQL_PWD mysql:8.4 \
  mysqldump -h <RDS 엔드포인트> -u chunghaha --no-tablespaces --set-gtid-purged=OFF chunghaha \
  session session_image history history_image project_gallery project_gallery_image project_image project \
  > ~/backup-before-webp.sql
ls -lh ~/backup-before-webp.sql

# 주소 바꾸기 - 칸마다 바뀐 행 수가 출력됩니다
docker run --rm -i -e MYSQL_PWD mysql:8.4 \
  mysql -h <RDS 엔드포인트> -u chunghaha chunghaha < ~/02-update-urls.sql
```

## 5. 확인

사이트에서 세션·추억·프로젝트 갤러리와 프로젝트 페이지의 이미지가 잘 나오는지 확인합니다.

**문제가 있으면** 원래 주소로 되돌립니다. (원본 파일이 남아 있어서 바로 복구됩니다)

```bash
docker run --rm -i -e MYSQL_PWD mysql:8.4 \
  mysql -h <RDS 엔드포인트> -u chunghaha chunghaha < ~/03-rollback-urls.sql
```

## 6. 원본 삭제 (1~2주 뒤, 노트북)

```bash
# 삭제할 목록만 출력
python delete_originals.py --env-file .env

# 실제 삭제 (확인 문구 'delete' 입력 필요)
python delete_originals.py --env-file .env --yes
```

새 WebP 파일이 S3에 있는 원본만 삭제하고, 지운 목록은 `deleted-originals.csv`에 남깁니다.
삭제한 뒤에는 `03-rollback-urls.sql`로 되돌릴 수 없으니, 반드시 사이트 확인이 끝난 뒤에 실행하세요.
