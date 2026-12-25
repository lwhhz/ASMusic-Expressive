#!/usr/bin/env bash
# Expressive 性能场景采集：
#   playlist = 打开「每日精选」歌单详情（open）+ 长列表上下滚动（scroll）
#   player   = 迷你播放条上滑展开播放页（expand）+ 顶部下滑收起（collapse）
# 每个场景每轮重新冷启动应用，并输出 gfxinfo 分位帧耗时、Janky frames、TOTAL PSS 与截图。
#
# 用法: bash scripts/measure-expressive-scenarios.sh SERIAL OUTDIR [ROUNDS] [SCENARIO]
#   SCENARIO: playlist | player | all（默认 all）
#   ROUNDS:   默认 3
# 前置条件：USB 真机/模拟器已解锁；player 场景需要设备已有当前播放歌曲（迷你播放条可见）。
set -uo pipefail

SERIAL=${1:?Usage: bash scripts/measure-expressive-scenarios.sh SERIAL OUTDIR [ROUNDS] [SCENARIO]}
OUT=${2:?outdir is required}
ROUNDS=${3:-3}
SCENARIO=${4:-all}
ADB=${ADB:-adb}
# Git Bash on Windows 会把 /sdcard/... 这类参数误转成 Windows 路径。
export MSYS_NO_PATHCONV=1 2>/dev/null || true
export MSYS2_ARG_CONV_EXCL='*'

APP=com.asmusic.app.expressive
ACT="$APP/com.kyant.backdrop.catalog.expressive.ExpressiveActivity"
UI_XML=/sdcard/expressive_perf_ui.xml

case "$SCENARIO" in
  playlist|player|all) ;;
  *) echo "unsupported scenario: $SCENARIO (expected playlist, player, or all)" >&2; exit 2 ;;
esac

mkdir -p "$OUT"
PHONE() { "$ADB" -s "$SERIAL" "$@"; }
phone_text() { PHONE shell "$@" 2>/dev/null | tr -d '\r'; }

SIZE=$(phone_text wm size | grep -oE '[0-9]+x[0-9]+' | tail -1)
if [ -z "${SIZE:-}" ]; then
  echo "cannot read device display size (is device $SERIAL connected?)" >&2
  exit 2
fi
W=${SIZE%x*}
H=${SIZE#*x}

dump_ui() {
  local attempt xml
  for attempt in 1 2 3; do
    PHONE shell rm -f "$UI_XML" >/dev/null 2>&1
    PHONE shell uiautomator dump "$UI_XML" >/dev/null 2>&1 || true
    xml=$(PHONE exec-out cat "$UI_XML" 2>/dev/null | tr -d '\r')
    if printf '%s' "$xml" | grep -q '<hierarchy'; then
      printf '%s\n' "$xml"
      return 0
    fi
    sleep 0.5
  done
  return 1
}

# bounds_of_attr ATTR VALUE：精确匹配属性值，输出 "x1 y1 x2 y2"。
bounds_of_attr() {
  local attr=$1 value=$2
  dump_ui | tr '>' '\n' | grep -F "$attr=\"$value\"" | head -1 |
    sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/'
}

# bounds_of_desc_contains SUBSTR：按 content-desc 子串匹配（如「迷你播放器」）。
bounds_of_desc_contains() {
  local needle=$1
  dump_ui | tr '>' '\n' | grep -E "content-desc=\"[^\"]*${needle}[^\"]*\"" | head -1 |
    sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/'
}

center_x() { local b=($1); echo $(( (b[0] + b[2]) / 2 )); }
center_y() { local b=($1); echo $(( (b[1] + b[3]) / 2 )); }

wait_for_text() {
  local needle=$1 tries=${2:-20} xml
  for _ in $(seq 1 "$tries"); do
    xml=$(dump_ui) || { sleep 0.4; continue; }
    if printf '%s' "$xml" | grep -Fq "text=\"$needle\""; then return 0; fi
    sleep 0.4
  done
  return 1
}

wait_for_desc_contains() {
  local needle=$1 tries=${2:-20} xml
  for _ in $(seq 1 "$tries"); do
    xml=$(dump_ui) || { sleep 0.4; continue; }
    if printf '%s' "$xml" | grep -Eq "content-desc=\"[^\"]*${needle}[^\"]*\""; then return 0; fi
    sleep 0.4
  done
  return 1
}

start_app() {
  local log=$1
  PHONE shell am force-stop "$APP" >/dev/null 2>&1 || true
  sleep 1
  PHONE shell am start -W -n "$ACT" > "$log" 2>&1 || true
  wait_for_text "每日精选" 25
}

capture_stats() {
  local label=$1 gfx=$2 mem=$3 png=$4
  PHONE shell dumpsys gfxinfo "$APP" > "$gfx" 2>&1
  PHONE shell dumpsys meminfo "$APP" > "$mem" 2>&1
  if [ -n "$png" ]; then PHONE exec-out screencap -p > "$png" 2>/dev/null || true; fi
  printf '  %-22s %s | %s\n' "$label" "$(gfx_brief "$gfx")" "$(mem_brief "$mem")"
}

reset_gfx() { PHONE shell dumpsys gfxinfo "$APP" reset >/dev/null 2>&1 || true; }

gfx_brief() {
  local file=$1
  printf '%s | %s | %s | %s | %s' \
    "$(metric_raw "$file" 'Total frames rendered')" \
    "$(metric_raw "$file" 'Janky frames:')" \
    "$(metric_raw "$file" '50th percentile')" \
    "$(metric_raw "$file" '90th percentile')" \
    "$(metric_raw "$file" '95th percentile')"
}

mem_brief() { grep -m1 'TOTAL PSS' "$1" 2>/dev/null | tr -s ' ' | sed -E 's/^ //'; }

metric_raw() {
  grep -m1 -E "$2" "$1" 2>/dev/null | tr -s ' ' | sed -E 's/^ //'
}

# 汇总字段：label / frames / janky / p50 / p90 / p95 / p99 / pssKB
summary_row() {
  local label=$1 gfx=$2 mem=$3
  local frames janky p50 p90 p95 p99 pss
  frames=$(grep -m1 'Total frames rendered' "$gfx" 2>/dev/null | sed -E 's/.*: *([0-9]+).*/\1/' || true)
  janky=$(grep -m1 'Janky frames:' "$gfx" 2>/dev/null | sed -E 's/.*: *([0-9]+).*/\1/' || true)
  p50=$(grep -m1 '50th percentile' "$gfx" 2>/dev/null | sed -E 's/.*: *([0-9.]+)ms.*/\1/' || true)
  p90=$(grep -m1 '90th percentile' "$gfx" 2>/dev/null | sed -E 's/.*: *([0-9.]+)ms.*/\1/' || true)
  p95=$(grep -m1 '95th percentile' "$gfx" 2>/dev/null | sed -E 's/.*: *([0-9.]+)ms.*/\1/' || true)
  p99=$(grep -m1 '99th percentile' "$gfx" 2>/dev/null | sed -E 's/.*: *([0-9.]+)ms.*/\1/' || true)
  pss=$(grep -m1 'TOTAL PSS' "$mem" 2>/dev/null | sed -E 's/.*TOTAL PSS: *([0-9]+).*/\1/' || true)
  printf '%s\t%s\t%s\t%s\t%s\t%s\t%s\t%s\n' "$label" "${frames:-}" "${janky:-}" "${p50:-}" "${p90:-}" "${p95:-}" "${p99:-}" "${pss:-}" |
    tee -a "$SUMMARY"
}

run_playlist_round() {
  local i=$1 open_gfx open_mem scroll_gfx scroll_mem home_log
  home_log="$OUT/playlist-$i-start.txt"
  echo "- playlist round $i"
  if ! start_app "$home_log"; then
    echo "  home did not load (每日精选 not found); see $home_log" >&2
    return 1
  fi
  local button
  button=$(bounds_of_attr "text" "查看歌单")
  if [ -z "$button" ]; then
    echo "  cannot find 每日精选 查看歌单 button" >&2
    return 1
  fi
  local bx by
  bx=$(center_x "$button")
  by=$(center_y "$button")

  reset_gfx
  PHONE shell input tap "$bx" "$by" >/dev/null
  if ! wait_for_text "播放全部" 25; then
    echo "  playlist detail did not open (播放全部 not found)" >&2
    return 1
  fi
  sleep 2
  open_gfx="$OUT/playlist-$i-open-gfx.txt"
  open_mem="$OUT/playlist-$i-open-mem.txt"
  capture_stats "playlist-open" "$open_gfx" "$open_mem" "$OUT/playlist-$i-open.png"
  summary_row "playlist-open-$i" "$open_gfx" "$open_mem"

  reset_gfx
  local x1=$(( W / 2 )) upper=$(( H * 30 / 100 )) lower=$(( H * 76 / 100 )) j
  for j in 1 2 3 4 5 6; do
    if [ $((j % 2)) -eq 1 ]; then
      PHONE shell input swipe "$x1" "$lower" "$x1" "$upper" 360 >/dev/null
    else
      PHONE shell input swipe "$x1" "$upper" "$x1" "$lower" 360 >/dev/null
    fi
    sleep 0.25
  done
  sleep 1
  scroll_gfx="$OUT/playlist-$i-scroll-gfx.txt"
  scroll_mem="$OUT/playlist-$i-scroll-mem.txt"
  capture_stats "playlist-scroll" "$scroll_gfx" "$scroll_mem" "$OUT/playlist-$i-scroll.png"
  summary_row "playlist-scroll-$i" "$scroll_gfx" "$scroll_mem"
}

run_player_round() {
  local i=$1 expand_gfx expand_mem collapse_gfx collapse_mem home_log
  home_log="$OUT/player-$i-start.txt"
  echo "- player round $i"
  if ! start_app "$home_log"; then
    echo "  home did not load (每日精选 not found); see $home_log" >&2
    return 1
  fi
  if ! wait_for_desc_contains "迷你播放器" 15 && ! wait_for_desc_contains "打开正在播放" 5; then
    echo "  mini player not found: play a song on the device first, then rerun player scenario" >&2
    return 1
  fi
  local bar
  bar=$(bounds_of_desc_contains "迷你播放器")
  if [ -z "$bar" ]; then bar=$(bounds_of_desc_contains "打开正在播放"); fi
  local bar_x bar_y end_y
  bar_x=$(center_x "$bar")
  bar_y=$(center_y "$bar")
  end_y=$(( H * 22 / 100 ))

  # 展开：从迷你播放条向上滑（与真实手势一致，超过 60dp 即展开）。
  reset_gfx
  PHONE shell input swipe "$bar_x" "$bar_y" "$bar_x" "$end_y" 320 >/dev/null
  if ! wait_for_desc_contains "收起播放页" 20; then
    echo "  player did not expand from mini bar swipe" >&2
    return 1
  fi
  sleep 1
  expand_gfx="$OUT/player-$i-expand-gfx.txt"
  expand_mem="$OUT/player-$i-expand-mem.txt"
  capture_stats "player-expand" "$expand_gfx" "$expand_mem" "$OUT/player-$i-expand.png"
  summary_row "player-expand-$i" "$expand_gfx" "$expand_mem"

  # 收起：从顶栏（「收起播放页」按钮所在行）向下滑。
  local collapse_button top_y collapse_end
  collapse_button=$(bounds_of_desc_contains "收起播放页")
  if [ -z "$collapse_button" ]; then
    echo "  cannot locate player top bar collapse control" >&2
    return 1
  fi
  top_y=$(center_y "$collapse_button")
  collapse_end=$(( H * 62 / 100 ))
  reset_gfx
  PHONE shell input swipe $(( W / 2 )) "$top_y" $(( W / 2 )) "$collapse_end" 360 >/dev/null
  sleep 1.2
  collapse_gfx="$OUT/player-$i-collapse-gfx.txt"
  collapse_mem="$OUT/player-$i-collapse-mem.txt"
  capture_stats "player-collapse" "$collapse_gfx" "$collapse_mem" "$OUT/player-$i-collapse.png"
  summary_row "player-collapse-$i" "$collapse_gfx" "$collapse_mem"
}

PHONE shell input keyevent KEYCODE_WAKEUP >/dev/null 2>&1 || true
SUMMARY="$OUT/summary.tsv"
: > "$SUMMARY"
{
  echo "# Expressive 性能场景采集"
  echo "time=$(date '+%Y-%m-%d %H:%M:%S')"
  echo "serial=$SERIAL"
  echo "device=$(phone_text getprop ro.product.model) android=$(phone_text getprop ro.build.version.release) sdk=$(phone_text getprop ro.build.version.sdk)"
  echo "size=${W}x${H} rounds=$ROUNDS scenario=$SCENARIO"
} > "$OUT/meta.txt"
printf 'label\tframes\tjanky\tp50ms\tp90ms\tp95ms\tp99ms\tpssKB\n' > "$SUMMARY"

overall=0
for i in $(seq 1 "$ROUNDS"); do
  if [ "$SCENARIO" = "playlist" ] || [ "$SCENARIO" = "all" ]; then
    run_playlist_round "$i" || overall=1
  fi
  if [ "$SCENARIO" = "player" ] || [ "$SCENARIO" = "all" ]; then
    run_player_round "$i" || overall=1
  fi
  PHONE shell am force-stop "$APP" >/dev/null 2>&1 || true
  sleep 0.5
done

echo "--- summary ($SUMMARY) ---"
cat "$SUMMARY"
exit "$overall"