#!/usr/bin/env bash
# 长列表场景：打开指定歌单并滚动，记录帧与内存。用法: bash longlist.sh SERIAL OUT LABEL PLAYLIST
set -uo pipefail
SERIAL=${1:?serial}; OUT=${2:?outdir}; LABEL=${3:?label}; TARGET=${4:?playlist name}
ADB=${ADB:-adb}
PHONE() { "$ADB" -s "$SERIAL" "$@"; }
APP=com.asmusic.app
ACT="$APP/com.kyant.backdrop.catalog.MainActivity"
mkdir -p "$OUT"
RATE=$(PHONE shell dumpsys display 2>/dev/null | grep -m1 mActiveRenderFrameRate | sed 's/.*=//' | tr -d '\r')
echo "rate=$RATE"

dump_ui() { PHONE shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; PHONE exec-out cat /sdcard/ui.xml; }
bounds_of() {
  dump_ui | tr '>' '>\n' | grep -o "text=\"$1\"[^/]*bounds=\"[^\"]*\"" | head -1 \
    | sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/'
}

PHONE shell am force-stop "$APP"; sleep 1
PHONE shell am start -n "$ACT" >/dev/null 2>&1; sleep 8
PHONE shell input tap 539 2267; sleep 2
# 往下滚一点，让目标歌单从底栏后面露出来
for i in 1 2 3; do
  B=$(bounds_of "$TARGET")
  set -- $B
  if [ $# -eq 4 ]; then
    Y=$(( $2 + ($4 - $2) / 2 ))
    if [ "$Y" -lt 1850 ]; then break; fi
  fi
  PHONE shell input swipe 540 1600 540 1100 350; sleep 1
done
B=$(bounds_of "$TARGET"); set -- $B
if [ $# -ne 4 ]; then echo "target not found: $TARGET"; exit 3; fi
X=$(( $1 + ($3 - $1) / 2 )); Y=$(( $2 + ($4 - $2) / 2 ))
echo "tap $X,$Y"
PHONE shell dumpsys gfxinfo "$APP" reset >/dev/null
PHONE shell input tap "$X" "$Y"
sleep 3
PHONE shell dumpsys gfxinfo "$APP" > "$OUT/$LABEL-open-gfx.txt" 2>&1
PHONE shell dumpsys meminfo "$APP" > "$OUT/$LABEL-open-mem.txt" 2>&1
echo "open: $(grep -E 'Total frames rendered|Janky frames:|50th percentile|90th percentile|95th percentile' "$OUT/$LABEL-open-gfx.txt" | tr '\n' ' ')"
echo "open mem: $(grep -E 'TOTAL PSS|WebViews' "$OUT/$LABEL-open-mem.txt" | tr '\n' ' ')"
PHONE shell dumpsys gfxinfo "$APP" reset >/dev/null
for i in 1 2 3 4 5 6; do
  if [ $((i % 2)) -eq 1 ]; then PHONE shell input swipe 530 1800 530 700 400; else PHONE shell input swipe 530 700 530 1800 400; fi
  sleep 0.5
done
sleep 1
PHONE shell dumpsys gfxinfo "$APP" > "$OUT/$LABEL-scroll-gfx.txt" 2>&1
PHONE shell dumpsys meminfo "$APP" > "$OUT/$LABEL-scroll-mem.txt" 2>&1
echo "scroll: $(grep -E 'Total frames rendered|Janky frames:|50th percentile|90th percentile|95th percentile' "$OUT/$LABEL-scroll-gfx.txt" | tr '\n' ' ')"
echo "scroll mem: $(grep -E 'TOTAL PSS' "$OUT/$LABEL-scroll-mem.txt" | tr '\n' ' ')"
PHONE exec-out screencap -p > "$OUT/$LABEL-page.png"
PHONE shell input keyevent 4
