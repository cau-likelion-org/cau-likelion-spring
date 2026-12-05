#!/bin/bash
# 메모리 측정 한 바퀴: 서버를 다시 띄우고 → 데이터 초기화 → 리크루팅 시나리오 3개 → 서버 종료(NMT 요약 출력)
# 테스트 중에는 1초마다 스레드 수·실제 메모리(RSS)를 기록한다.
#
# 사용: ./loadtest/run-memory.sh {라벨}       (예: before, tune1)
# 결과: loadtest/results/threads-{라벨}.csv, gc-{라벨}.log, k6-{라벨}-*.log, backend-{라벨}.log, {라벨}.done
set -uo pipefail

LABEL="${1:?라벨을 넣어주세요 (예: tune1)}"
cd "$(dirname "$0")/.."
RESULTS=loadtest/results

set -a; source .env; set +a

docker compose -f docker-compose.yml -f docker-compose.loadtest.yml up -d --build backend > "$RESULTS/up-$LABEL.log" 2>&1
docker exec -i chunghaha-db mysql -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" < loadtest/cleanup-recruitment.sql 2>/dev/null
docker exec -i chunghaha-db mysql --default-character-set=utf8mb4 -u"$MYSQL_USER" -p"$MYSQL_PASSWORD" "$MYSQL_DATABASE" < loadtest/seed-recruitment.sql 2>/dev/null

for _ in $(seq 1 40); do
  [ "$(curl -s -o /dev/null -w '%{http_code}' localhost:8080/api/recruitment/rounds/latest-notice)" = "200" ] && break
  sleep 3
done
sleep 5

OUT="$RESULTS/threads-$LABEL.csv"
echo "time,threads,rss_kb" > "$OUT"
(
  while true; do
    line=$(docker exec chunghaha-backend sh -c 'awk "/^Threads/{t=\$2} /^VmRSS/{r=\$2} END{print t\",\"r}" /proc/1/status' 2>/dev/null)
    [ -n "$line" ] && echo "$(date +%H:%M:%S),$line" >> "$OUT"
    sleep 1
  done
) &
SAMPLER=$!

k6 run --quiet loadtest/recruitment-apply-page.js > "$RESULTS/k6-$LABEL-apply.log" 2>&1
k6 run --quiet loadtest/recruitment-result-open.js > "$RESULTS/k6-$LABEL-result.log" 2>&1
k6 run --quiet -e PRELOGIN=1 loadtest/recruitment-submit.js > "$RESULTS/k6-$LABEL-submit.log" 2>&1

kill "$SAMPLER" 2>/dev/null
docker cp chunghaha-backend:/tmp/gc.log "$RESULTS/gc-$LABEL.log" 2>/dev/null
docker stop -t 30 chunghaha-backend > /dev/null
docker logs chunghaha-backend > "$RESULTS/backend-$LABEL.log" 2>&1
echo DONE > "$RESULTS/$LABEL.done"
