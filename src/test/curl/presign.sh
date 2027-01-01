#!/usr/bin/env bash
# Performance test for the generation of pre-signed URLs. Requires a running demo application.
# Usage: BASE_URL=http://localhost:8080 ./presign.sh [N] [METHOD] [RUNS]   (default: 100 PUT 10)
# The first run is reported separately, because it may include JVM warm-up, if the application was just started.
set -u
export LC_ALL=C
cd "$(dirname "${BASH_SOURCE[0]}")" || exit 1
# shellcheck source=lib.sh
source ./lib.sh

N="${1:-100}"
METHOD="${2:-PUT}"
RUNS="${3:-10}"
SCOPE="presign-$(date +%s)-$$"
TIMES="$WORK_DIR/times"

wait_for_server 30 || exit 2

echo "== generate $N pre-signed URLs for $METHOD, $RUNS runs"
for ((run = 1; run <= RUNS; run++)); do
  request GET "/s3/pre-signed-batch?n=$N&method=$METHOD&scope=$SCOPE"
  if [[ "$LAST_STATUS" != "200" ]]; then
    fail "run $run" "status $LAST_STATUS: $(cat "$LAST_BODY")"
    break
  fi
  check_eq "run $run: number of URLs" "$N" "$(grep -o '"url":' "$LAST_BODY" | wc -l | tr -d ' ')"
  millis="$(header generation-time-in-ms)"
  echo "$millis" >> "$TIMES"
  echo "     generation-time-in-ms: $millis"
done

if [[ -s "$TIMES" ]]; then
  echo "== generation time for $N URLs in ms"
  echo "first run: $(head -1 "$TIMES")"
  tail -n +2 "$TIMES" | sort -n | awk -v n="$N" '
    { t[NR] = $1; sum += $1 }
    END {
      if (NR == 0) exit
      median = NR % 2 ? t[(NR + 1) / 2] : (t[NR / 2] + t[NR / 2 + 1]) / 2
      printf "other runs: min %.3f, median %.3f, avg %.3f, max %.3f (median per URL: %.4f)\n", t[1], median, sum / NR, t[NR], median / n
    }'
fi

summary
