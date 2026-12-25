#!/usr/bin/env bash
# 10-round tab-switch drift check. Usage: bash tabs-loop.sh SERIAL OUT ROUNDS
set -uo pipefail
SERIAL=${1:?serial}; OUT=${2:?outdir}; ROUNDS=${3:-10}
ADB=${ADB:-adb}
PHONE() { "$ADB" -s "$SERIAL" "$@"; }
APP=com.asmusic.app
ACT="$APP/com.kyant.backdrop.catalog.MainActivity"
mkdir -p "$OUT"
ensure_fg() {
  for attempt in 1 2 3 4; do
    PHONE shell am start -n "$ACT" >/dev/null 2>&1
    sleep 6
    FOCUS=$(PHONE shell dumpsys window 2>/dev/null | grep -m1 mCurrentFocus)
    case "$FOCUS" in *asmusic*) return 0;; esac
  done
  return 1
}
for i in $(seq 1 "$ROUNDS"); do
  PHONE shell am force-stop "$APP"; sleep 1
  if ! ensure_fg; then echo "round $i skipped (fg)"; continue; fi
  PHONE shell dumpsys gfxinfo "$APP" reset >/dev/null
  for x in 328 539 751 963 117; do PHONE shell input tap "$x" 2267; sleep 1.2; done
  sleep 1
  PHONE shell dumpsys gfxinfo "$APP" > "$OUT/tabs-$i.txt" 2>&1
  stats=$(grep -E 'Total frames rendered|Janky frames:|50th percentile|90th percentile|95th percentile' "$OUT/tabs-$i.txt" | tr '\n' ' ')
  echo "round $i: $stats"
done
