#!/usr/bin/env python3
"""
기존 S3 이미지(png/jpg/jpeg)를 WebP로 일괄 변환한다.

사진마다: S3에서 원본 다운로드 → 회전 정보(EXIF) 적용 → 긴 변 2400px 이하로 축소(확대는 안 함)
→ WebP 변환 → 같은 경로에 확장자만 .webp로 바꿔 업로드.
원본은 지우지 않는다. 끝나면 DB 주소를 바꾸는 SQL(02)과 되돌리는 SQL(03)을 만든다.

- 용량이 원본보다 커져도 변환한다 (results.csv 비고 칸에 "늘어남"으로 표시)
- GIF/움직이는 이미지는 건너뛴다
- results.csv에 사진별 결과를 바로바로 기록한다. 중간에 끊겨도 다시 실행하면
  이미 변환/건너뜀 처리된 사진은 넘어가고, 실패한 사진만 다시 시도한다.

사용법은 README.md 참고.
"""
import argparse
import csv
import io
import os
import sys
from datetime import datetime
from urllib.parse import unquote, urlparse

import boto3
from botocore.exceptions import ClientError
from PIL import Image, ImageOps

SCRIPT_DIR = os.path.dirname(os.path.abspath(__file__))
DEFAULT_TARGETS = os.path.join(SCRIPT_DIR, "targets.csv")
DEFAULT_RESULTS = os.path.join(SCRIPT_DIR, "results.csv")
UPDATE_SQL = os.path.join(SCRIPT_DIR, "02-update-urls.sql")
ROLLBACK_SQL = os.path.join(SCRIPT_DIR, "03-rollback-urls.sql")

CONVERTIBLE_EXTENSIONS = (".png", ".jpg", ".jpeg")
RESULT_FIELDS = ["old_url", "new_url", "status", "old_bytes", "new_bytes", "note"]

# results.csv의 status 값
CONVERTED = "변환"
SKIPPED = "건너뜀"
FAILED = "실패"
DRY_RUN = "시험"
DONE_STATUSES = (CONVERTED, SKIPPED)  # 다시 실행할 때 넘어가는 상태

GREW_NOTE = "늘어남"

# 이미지 URL이 저장된 DB 칸 (01-export-targets.sql과 같은 목록)
URL_COLUMNS = [
    ("session", "thumbnail_url"),
    ("session_image", "image_url"),
    ("history", "thumbnail_url"),
    ("history_image", "image_url"),
    ("project_gallery", "thumbnail_url"),
    ("project_gallery_image", "image_url"),
    ("project_image", "image_url"),
    ("project", "banner"),
]

SQL_INSERT_CHUNK = 200


class SkipImage(Exception):
    """변환하지 않고 건너뛸 이미지 (GIF 등)."""


# ---------------------------------------------------------------------------
# 설정 / S3
# ---------------------------------------------------------------------------

def load_env_file(path):
    """KEY=VALUE 형식의 .env 파일을 읽어 환경 변수로 넣는다. 이미 설정된 값은 덮어쓰지 않는다."""
    with open(path, encoding="utf-8") as f:
        for line in f:
            line = line.strip()
            if not line or line.startswith("#") or "=" not in line:
                continue
            key, value = line.split("=", 1)
            os.environ.setdefault(key.strip(), value.strip().strip('"').strip("'"))


def require_env(name):
    value = os.environ.get(name)
    if not value:
        sys.exit(f"환경 변수 {name}가 없습니다. README의 '준비' 단계를 확인해 주세요.")
    return value


def make_s3_client():
    return boto3.client(
        "s3",
        region_name=os.environ.get("AWS_REGION", "ap-northeast-2"),
        aws_access_key_id=require_env("AWS_ACCESS_KEY"),
        aws_secret_access_key=require_env("AWS_SECRET_KEY"),
    )


def head_object(s3, bucket, key):
    """객체가 있으면 메타데이터를, 없으면 None을 반환한다."""
    try:
        return s3.head_object(Bucket=bucket, Key=key)
    except ClientError as e:
        if e.response.get("Error", {}).get("Code") in ("404", "NoSuchKey", "NotFound"):
            return None
        raise


def s3_key_from_url(url, bucket, extra_hosts=()):
    """우리 버킷의 URL이면 S3 키를, 아니면 None을 반환한다.

    S3Uploader가 저장하는 주소(https://{bucket}.s3.{region}.amazonaws.com/{key})와
    경로 방식(https://s3.{region}.amazonaws.com/{bucket}/{key}), --extra-host로 넘긴 도메인(CloudFront 등)을 인식한다.
    """
    parsed = urlparse(url)
    host = (parsed.hostname or "").lower()
    path = unquote(parsed.path)

    if host.startswith(f"{bucket}.s3") and host.endswith("amazonaws.com"):
        key = path.lstrip("/")
    elif host.startswith("s3") and host.endswith("amazonaws.com") and path.startswith(f"/{bucket}/"):
        key = path[len(bucket) + 2:]
    elif host in extra_hosts:
        key = path.lstrip("/")
    else:
        return None
    return key or None


def replace_extension(value, extension):
    """마지막 확장자를 바꾼다. (abc.png → abc.webp)"""
    return value[: value.rfind(".")] + extension


def to_webp_url(url):
    parsed = urlparse(url)
    return parsed._replace(path=replace_extension(parsed.path, ".webp")).geturl()


# ---------------------------------------------------------------------------
# 이미지 변환
# ---------------------------------------------------------------------------

def to_webp(data, max_side, quality):
    """이미지 바이트를 WebP 바이트로 바꾼다. 긴 변이 max_side보다 클 때만 줄인다."""
    with Image.open(io.BytesIO(data)) as original:
        # 스마트폰 사진(MPO)도 한 파일에 여러 장이 들어 있어 is_animated가 True로 나오지만 움직이는 이미지가 아니다.
        # 그래서 GIF와 움직이는 PNG(APNG)/WebP만 건너뛰고, MPO는 첫 장(실제 사진)을 변환한다.
        animated = getattr(original, "is_animated", False) and original.format in ("PNG", "WEBP")
        if original.format == "GIF" or animated:
            raise SkipImage("GIF/움직이는 이미지")

        # CMYK 이미지의 색 프로필은 RGB로 바꾼 뒤에는 맞지 않으므로 버린다
        icc_profile = None if original.mode == "CMYK" else original.info.get("icc_profile")
        has_alpha = original.mode in ("RGBA", "LA", "PA") or (
            original.mode == "P" and "transparency" in original.info
        )

        # 스마트폰 사진은 픽셀은 눕혀 두고 회전 정보만 따로 들고 있어서, 먼저 적용해야 세로 사진이 눕지 않는다
        image = ImageOps.exif_transpose(original)
        image = image.convert("RGBA" if has_alpha else "RGB")
        image.thumbnail((max_side, max_side), Image.Resampling.LANCZOS)  # 작은 이미지는 그대로 둠

        output = io.BytesIO()
        save_options = {"format": "WEBP", "quality": quality, "method": 6}
        if icc_profile:
            save_options["icc_profile"] = icc_profile
        image.save(output, **save_options)
        return output.getvalue()


# ---------------------------------------------------------------------------
# 파일 입출력
# ---------------------------------------------------------------------------

def load_targets(path):
    if not os.path.exists(path):
        sys.exit(f"{path} 파일이 없습니다. 먼저 01-export-targets.sql 결과를 저장해 주세요.")
    urls = []
    seen = set()
    with open(path, encoding="utf-8-sig") as f:
        for line in f:
            url = line.strip()
            if url and url not in seen:
                seen.add(url)
                urls.append(url)
    return urls


def load_results(path):
    """원본 URL → 결과 행. 같은 URL이 여러 번 있으면 마지막 결과를 쓴다."""
    results = {}
    if os.path.exists(path):
        with open(path, encoding="utf-8-sig", newline="") as f:
            for row in csv.DictReader(f):
                results[row["old_url"]] = row
    return results


def save_results(path, results):
    # 엑셀에서 한글이 깨지지 않게 BOM 포함(utf-8-sig)으로 저장. 임시 파일에 쓰고 바꿔치기해서 중간에 끊겨도 안 깨지게 함
    tmp_path = path + ".tmp"
    with open(tmp_path, "w", encoding="utf-8-sig", newline="") as f:
        writer = csv.DictWriter(f, fieldnames=RESULT_FIELDS)
        writer.writeheader()
        writer.writerows(results.values())
    os.replace(tmp_path, path)


def sql_string(value):
    return "'" + value.replace("\\", "\\\\").replace("'", "''") + "'"


def write_url_sql(path, pairs, title):
    """(바꿀 주소, 새 주소) 목록으로 8개 칸을 한 번에 바꾸는 SQL 파일을 만든다."""
    lines = [
        f"-- {title}",
        f"-- 생성: {datetime.now():%Y-%m-%d %H:%M:%S}, 대상 {len(pairs)}개",
        "-- 실행 전에 DB 백업을 받아 주세요. 칸마다 바뀐 행 수가 출력됩니다.",
        "",
        "SET NAMES utf8mb4;",
        "",
        "DROP TEMPORARY TABLE IF EXISTS webp_url_map;",
        "CREATE TEMPORARY TABLE webp_url_map (",
        "    from_url VARCHAR(1024) NOT NULL,",
        "    to_url VARCHAR(1024) NOT NULL,",
        "    INDEX idx_from_url (from_url(255))",
        ");",
        "",
    ]
    for start in range(0, len(pairs), SQL_INSERT_CHUNK):
        chunk = pairs[start:start + SQL_INSERT_CHUNK]
        lines.append("INSERT INTO webp_url_map (from_url, to_url) VALUES")
        lines.append(",\n".join(f"    ({sql_string(a)}, {sql_string(b)})" for a, b in chunk) + ";")
        lines.append("")

    lines.append("START TRANSACTION;")
    lines.append("")
    for table, column in URL_COLUMNS:
        lines.append(
            f"UPDATE `{table}` t JOIN webp_url_map m ON t.{column} = m.from_url SET t.{column} = m.to_url;"
        )
        lines.append(f"SELECT '{table}.{column}' AS target, ROW_COUNT() AS changed_rows;")
    lines += ["", "COMMIT;", "", "DROP TEMPORARY TABLE webp_url_map;", ""]

    with open(path, "w", encoding="utf-8") as f:
        f.write("\n".join(lines))


# ---------------------------------------------------------------------------
# 사진 한 장 처리
# ---------------------------------------------------------------------------

def make_row(old_url, status, new_url="", old_bytes="", new_bytes="", note=""):
    return {
        "old_url": old_url,
        "new_url": new_url,
        "status": status,
        "old_bytes": old_bytes,
        "new_bytes": new_bytes,
        "note": note,
    }


def process(s3, bucket, url, args):
    if not url.lower().endswith(CONVERTIBLE_EXTENSIONS):
        return make_row(url, SKIPPED, note="png/jpg/jpeg 아님")

    key = s3_key_from_url(url, bucket, args.extra_host)
    if key is None:
        return make_row(url, SKIPPED, note="우리 버킷 주소 아님")

    new_key = replace_extension(key, ".webp")
    new_url = to_webp_url(url)

    # 이전 실행에서 이미 올라간 경우 - 다시 변환하지 않음
    if not args.dry_run:
        existing = head_object(s3, bucket, new_key)
        if existing is not None:
            original = head_object(s3, bucket, key)
            old_bytes = original["ContentLength"] if original else ""
            return make_row(url, CONVERTED, new_url, old_bytes, existing["ContentLength"], "이미 변환돼 있음")

    try:
        obj = s3.get_object(Bucket=bucket, Key=key)
    except ClientError as e:
        if e.response.get("Error", {}).get("Code") in ("NoSuchKey", "404"):
            return make_row(url, FAILED, note="S3에 원본 파일 없음")
        raise
    data = obj["Body"].read()

    try:
        webp = to_webp(data, args.max_side, args.quality)
    except SkipImage as e:
        return make_row(url, SKIPPED, old_bytes=len(data), note=str(e))

    note = GREW_NOTE if len(webp) > len(data) else ""

    if args.dry_run:
        return make_row(url, DRY_RUN, new_url, len(data), len(webp), note)

    put_options = {"Bucket": bucket, "Key": new_key, "Body": webp, "ContentType": "image/webp"}
    if obj.get("CacheControl"):
        put_options["CacheControl"] = obj["CacheControl"]
    s3.put_object(**put_options)

    return make_row(url, CONVERTED, new_url, len(data), len(webp), note)


# ---------------------------------------------------------------------------
# 요약
# ---------------------------------------------------------------------------

def mb(value):
    """사람이 읽기 쉬운 용량 (1MB 미만은 KB로)."""
    if value < 1024 * 1024:
        return f"{value / 1024:.0f}KB"
    return f"{value / 1024 / 1024:.1f}MB"


def print_summary(results):
    rows = list(results.values())
    count = {s: sum(1 for r in rows if r["status"] == s) for s in (CONVERTED, DRY_RUN, SKIPPED, FAILED)}
    measured = [r for r in rows if r["status"] in (CONVERTED, DRY_RUN) and r["old_bytes"] and r["new_bytes"]]
    old_total = sum(int(r["old_bytes"]) for r in measured)
    new_total = sum(int(r["new_bytes"]) for r in measured)
    grew = sum(1 for r in rows if r["note"] == GREW_NOTE)

    print()
    print("===== 요약 (results.csv 전체 기준) =====")
    print(f"전체: {len(rows)}장")
    print(f"변환: {count[CONVERTED]}장 / 시험(업로드 안 함): {count[DRY_RUN]}장")
    print(f"건너뜀: {count[SKIPPED]}장 / 실패: {count[FAILED]}장")
    if measured:
        saved = (1 - new_total / old_total) * 100 if old_total else 0
        print(f"용량: {mb(old_total)} → {mb(new_total)} ({saved:.0f}% 감소)")
    print(f"용량 늘어남: {grew}장")
    if count[FAILED]:
        print("실패한 사진은 results.csv의 note 칸을 확인하고, 다시 실행하면 실패한 것만 재시도합니다.")


# ---------------------------------------------------------------------------
# main
# ---------------------------------------------------------------------------

def parse_args():
    parser = argparse.ArgumentParser(description="S3 이미지 WebP 일괄 변환")
    parser.add_argument("--env-file", help="AWS 키가 들어 있는 .env 파일 경로")
    parser.add_argument("--targets", default=DEFAULT_TARGETS, help="대상 URL 목록 (기본: targets.csv)")
    parser.add_argument("--results", default=DEFAULT_RESULTS, help="결과 기록 파일 (기본: results.csv)")
    parser.add_argument("--limit", type=int, help="이번에 처리할 최대 장수 (시험용)")
    parser.add_argument("--dry-run", action="store_true", help="변환해서 용량만 계산하고 업로드는 안 함")
    parser.add_argument("--max-side", type=int, default=2400, help="긴 변 최대 픽셀 (기본 2400)")
    parser.add_argument("--quality", type=int, default=80, help="WebP 품질 0~100 (기본 80)")
    parser.add_argument("--extra-host", action="append", default=[],
                        help="버킷을 가리키는 다른 도메인(CloudFront 등). 여러 개면 여러 번 지정")
    parser.add_argument("--yes", action="store_true", help="시작 전 확인 질문 생략")
    return parser.parse_args()


def main():
    args = parse_args()
    args.extra_host = [h.lower() for h in args.extra_host]
    if args.env_file:
        load_env_file(args.env_file)

    bucket = require_env("AWS_S3_BUCKET")
    s3 = make_s3_client()

    targets = load_targets(args.targets)
    results = load_results(args.results)
    pending = [u for u in targets if results.get(u, {}).get("status") not in DONE_STATUSES]
    todo = pending[: args.limit] if args.limit is not None else pending

    mode = "시험(업로드 안 함)" if args.dry_run else "실제 업로드"
    print(f"버킷: {bucket} / 모드: {mode} / 긴 변 {args.max_side}px / 품질 {args.quality}")
    print(f"대상 {len(targets)}장 중 이미 처리됨 {len(targets) - len(pending)}장, 이번에 처리 {len(todo)}장")

    if not todo:
        print("처리할 사진이 없습니다.")
    elif not args.dry_run and not args.yes:
        if input("진행할까요? (y/N) ").strip().lower() != "y":
            sys.exit("취소했습니다.")

    for i, url in enumerate(todo, 1):
        try:
            row = process(s3, bucket, url, args)
        except Exception as e:  # 한 장 실패로 전체가 멈추지 않게 기록만 하고 넘어감
            row = make_row(url, FAILED, note=f"{type(e).__name__}: {e}"[:300])
        results[url] = row
        save_results(args.results, results)

        size = ""
        if row["old_bytes"] and row["new_bytes"]:
            size = f" {mb(int(row['old_bytes']))} → {mb(int(row['new_bytes']))}"
        note = f" ({row['note']})" if row["note"] else ""
        print(f"[{i}/{len(todo)}] {row['status']}{size}{note} {url}")

    converted = [(r["old_url"], r["new_url"]) for r in results.values() if r["status"] == CONVERTED]
    if converted:
        write_url_sql(UPDATE_SQL, converted, "이미지 WebP 일괄 변환 ② DB 주소를 새 WebP 주소로 바꾸기")
        write_url_sql(ROLLBACK_SQL, [(b, a) for a, b in converted], "이미지 WebP 일괄 변환 - 원래 주소로 되돌리기")
        print(f"\nSQL 생성: {os.path.basename(UPDATE_SQL)}, {os.path.basename(ROLLBACK_SQL)} (변환 {len(converted)}장 기준)")

    print_summary(results)


if __name__ == "__main__":
    main()
