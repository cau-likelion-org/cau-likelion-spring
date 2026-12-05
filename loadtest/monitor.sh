#!/bin/bash
# 부하 테스트 중 서버 컨테이너의 CPU·메모리를 1초마다 기록한다.
# k6와 같이 띄워두고, k6가 끝나면 Ctrl+C로 멈춘다.
#
# 사용: ./loadtest/monitor.sh recruitment-result-open
# 결과: loadtest/results/monitor-{이름}-{시각}.csv
#
# 참고: GC 로그는 docker-compose.loadtest.yml 설정으로 컨테이너의 /tmp/gc.log에 쌓인다.
#       테스트 후 꺼내기: docker cp chunghaha-backend:/tmp/gc.log loadtest/results/gc-{이름}.log
set -euo pipefail

NAME="${1:-test}"
CONTAINER="${CONTAINER:-chunghaha-backend}"
OUT="loadtest/results/monitor-${NAME}-$(date +%Y%m%dT%H%M%S).csv"

echo "time,cpu,mem_usage,mem_limit,mem_percent" > "$OUT"
echo "기록 중: $OUT (Ctrl+C로 종료)"

while true; do
  docker stats --no-stream --format '{{.CPUPerc}},{{.MemUsage}},{{.MemPerc}}' "$CONTAINER" \
    | sed 's# / #,#' \
    | sed "s#^#$(date +%H:%M:%S),#" >> "$OUT"
  sleep 1
done
