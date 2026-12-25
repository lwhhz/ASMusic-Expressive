#!/usr/bin/env bash
# Stage-3 measurement harness for ASMusic (classic floating mode, 1080x2400 @420dpi).
# Usage: bash measure.sh SERIAL OUTDIR RUNS
set -uo pipefail
SERIAL=${1:?serial}; OUT=${2:?outdir}; RUNS=${3:-3}
ADB=${ADB:-adb}
PHONE() { "$ADB" -s "$SERIAL" "$@"; }
APP=com.asmusic.app
ACT="$APP/com.kyant.backdrop.catalog.MainActivity"
TAB_Y=2267
TABS=(117 328 539 751 963)   # 今天 新歌 我的 统计 搜索
mkdir -p "$OUT"

mode=$(PHONE shell settings get system font_scale | tr -d '\r')
echo "font_scale=$mode" | tee "$OUT/meta.txt"
PHONE shell wm size >> "$OUT/meta.txt" 2>&1
PHONE shell wm density >> "$OUT/meta.txt" 2>&1

settle() { sleep "${1:-1}"; }

run_startup() {
  local n=$1
  PHONE shell am force-stop "$APP"; settle 2
  PHONE shell am start -W -n "$ACT" > "$OUT/startup-$n-start.txt" 2>&1
  sleep 4
  PHONE shell dumpsys gfxinfo "$APP" > "$OUT/startup-$n-gfx.txt" 2>&1
  PHONE shell dumpsys meminfo "$APP" > "$OUT/startup-$n-mem.txt" 2>&1
  grep -E 'TotalTime|LaunchState|WaitTime' "$OUT/startup-$n-start.txt" || true
}

run_tabs() {
  local n=$1
  PHONE shell am force-stop "$APP"; settle 2
  PHONE shell am start -W -n "$ACT" > "$OUT/tabs-$n-start.txt" 2>&1
  sleep 8
  PHONE shell dumpsys gfxinfo "$APP" reset > /dev/null 2>&1
  for x in "${TABS[@]}"; do PHONE shell input tap "$x" "$TAB_Y"; sleep 1.2; done
  settle 1
  PHONE shell dumpsys gfxinfo "$APP" framestats > "$OUT/tabs-$n-framestats.txt" 2>&1
  PHONE shell dumpsys gfxinfo "$APP" > "$OUT/tabs-$n-gfx.txt" 2>&1
  PHONE shell dumpsys meminfo "$APP" > "$OUT/tabs-$n-mem.txt" 2>&1
  grep -E 'Total frames rendered|Janky frames:|50th percentile|90th percentile|95th percentile' "$OUT/tabs-$n-gfx.txt" | head -6
}

run_scroll() {
  local n=$1
  PHONE shell input tap 328 "$TAB_Y"; sleep 2
  PHONE shell dumpsys gfxinfo "$APP" reset > /dev/null 2>&1
  for i in 1 2 3 4; do
    if [ $((i % 2)) -eq 1 ]; then PHONE shell input swipe 530 1790 530 560 450; else PHONE shell input swipe 530 560 530 1790 450; fi
    sleep 0.6
  done
  settle 1
  PHONE shell dumpsys gfxinfo "$APP" framestats > "$OUT/scroll-$n-framestats.txt" 2>&1
  PHONE shell dumpsys gfxinfo "$APP" > "$OUT/scroll-$n-gfx.txt" 2>&1
  grep -E 'Total frames rendered|Janky frames:|95th percentile' "$OUT/scroll-$n-gfx.txt" | head -4
}

run_library() {
  local n=$1
  PHONE shell input tap 539 "$TAB_Y"; sleep 2
  PHONE shell dumpsys gfxinfo "$APP" reset > /dev/null 2>&1
  PHONE shell input tap 216 605; sleep 2.5
  PHONE shell dumpsys gfxinfo "$APP" framestats > "$OUT/library-$n-framestats.txt" 2>&1
  PHONE shell dumpsys gfxinfo "$APP" > "$OUT/library-$n-gfx.txt" 2>&1
  grep -E 'Total frames rendered|Janky frames:|95th percentile' "$OUT/library-$n-gfx.txt" | head -4
}

scenario=${4:-all}
for i in $(seq 1 "$RUNS"); do
  case "$scenario" in
    all|startup) echo "== startup run $i =="; run_startup "$i" ;;
  esac
  case "$scenario" in
    all|tabs) echo "== tabs run $i =="; run_tabs "$i" ;;
  esac
done
case "$scenario" in all|scroll) echo "== scroll =="; run_scroll 1 ;;
esac
case "$scenario" in all|library) echo "== library =="; run_library 1 ;;
esac
PHONE exec-out screencap -p > "$OUT/final.png"
echo "done"
