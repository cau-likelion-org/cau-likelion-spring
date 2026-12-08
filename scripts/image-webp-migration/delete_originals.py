#!/usr/bin/env python3
"""
WebP 변환이 끝난 원본(png/jpg/jpeg)을 S3에서 삭제한다.
02-update-urls.sql을 실행하고, 사이트에서 문제없는 걸 확인한 뒤(1~2주)에만 실행한다.

- results.csv에서 "변환" 상태인 사진의 원본만 대상으로 한다
- 새 WebP 파일이 S3에 실제로 있는 경우에만 원본을 지운다
- 기본은 삭제할 목록만 보여 준다. --yes를 붙여야 실제로 삭제한다
- 삭제한 목록은 deleted-originals.csv에 남긴다
"""
import argparse
import csv
import os
import sys
from datetime import datetime

from convert_to_webp import (
    CONVERTED,
    DEFAULT_RESULTS,
    SCRIPT_DIR,
    head_object,
    load_env_file,
    load_results,
    make_s3_client,
    mb,
    replace_extension,
    require_env,
    s3_key_from_url,
)

DELETED_LOG = os.path.join(SCRIPT_DIR, "deleted-originals.csv")


def main():
    parser = argparse.ArgumentParser(description="WebP 변환이 끝난 원본 이미지 삭제")
    parser.add_argument("--env-file", help="AWS 키가 들어 있는 .env 파일 경로")
    parser.add_argument("--results", default=DEFAULT_RESULTS, help="결과 기록 파일 (기본: results.csv)")
    parser.add_argument("--extra-host", action="append", default=[], help="convert_to_webp.py에 넘긴 값과 동일하게")
    parser.add_argument("--yes", action="store_true", help="실제로 삭제 (없으면 목록만 출력)")
    args = parser.parse_args()
    extra_hosts = [h.lower() for h in args.extra_host]

    if args.env_file:
        load_env_file(args.env_file)
    bucket = require_env("AWS_S3_BUCKET")
    s3 = make_s3_client()

    rows = [r for r in load_results(args.results).values() if r["status"] == CONVERTED]
    if not rows:
        sys.exit("변환된 사진이 없습니다.")

    targets = []
    for row in rows:
        key = s3_key_from_url(row["old_url"], bucket, extra_hosts)
        if key is None:
            continue
        original = head_object(s3, bucket, key)
        if original is None:
            continue  # 이미 지워짐
        if head_object(s3, bucket, replace_extension(key, ".webp")) is None:
            print(f"[보류] WebP 파일이 없어 원본을 남깁니다: {row['old_url']}")
            continue
        targets.append((row["old_url"], key, original["ContentLength"]))

    total = sum(size for _, _, size in targets)
    print(f"버킷: {bucket}")
    print(f"삭제 대상 원본: {len(targets)}장, {mb(total)}")

    if not args.yes:
        for url, _, size in targets:
            print(f"  {mb(size)}  {url}")
        print("\n목록만 출력했습니다. 실제로 지우려면 --yes를 붙여 다시 실행하세요.")
        return

    if input("정말 삭제할까요? 되돌릴 수 없습니다. (delete 입력) ").strip() != "delete":
        sys.exit("취소했습니다.")

    log_exists = os.path.exists(DELETED_LOG)
    with open(DELETED_LOG, "a", encoding="utf-8-sig", newline="") as f:
        writer = csv.writer(f)
        if not log_exists:
            writer.writerow(["deleted_at", "old_url", "bytes"])
        for i, (url, key, size) in enumerate(targets, 1):
            s3.delete_object(Bucket=bucket, Key=key)
            writer.writerow([f"{datetime.now():%Y-%m-%d %H:%M:%S}", url, size])
            print(f"[{i}/{len(targets)}] 삭제 {url}")

    print(f"\n원본 {len(targets)}장 삭제 완료 ({mb(total)})")


if __name__ == "__main__":
    main()
