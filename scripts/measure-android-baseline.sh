#!/usr/bin/env bash
set -euo pipefail

serial=${1:?Usage: bash scripts/measure-android-baseline.sh SERIAL MODE SCENARIO [OUTPUT]}
mode=${2:?Expected classic or merged}
scenario=${3:?Expected startup, tabs, scroll, player, or library}
output=${4:-artifacts/baseline-android}
adb_bin=${ADB:-adb}
app=com.asmusic.app
activity="$app/com.kyant.backdrop.catalog.MainActivity"
[[ "$mode" == classic || "$mode" == merged ]] || exit 2
case "$scenario" in startup|tabs|scroll|player|library) ;; *) exit 2 ;; esac
mkdir -p "$output"
adb_phone() { "$adb_bin" -s "$serial" "$@"; }
start() { adb_phone shell am start -W -n "$activity"; }
tap() { adb_phone shell input tap "$1" "$2"; }
reset_frames() { adb_phone shell dumpsys gfxinfo "$app" reset >/dev/null; }
if [[ "$mode" == merged ]]; then new_x=330; home_x=110; else new_x=341; home_x=142; fi
prefix="$output/$mode-$scenario"
# Coordinates are for the documented 1080x2400 test phone. Set the mode in the app first.
case "$scenario" in
  startup)
    adb_phone shell am force-stop "$app"
    start > "$prefix-start.txt"
    sleep 2
    ;;
  tabs)
    tap "$home_x" 2267
    sleep 1
    reset_frames
    for x in "$new_x" 540 745 945 "$home_x"; do tap "$x" 2267; sleep 0.6; done
    ;;
  scroll)
    tap "$new_x" 2267
    sleep 2
    reset_frames
    for direction in up down up down; do
      if [[ "$direction" == up ]]; then
        adb_phone shell input swipe 530 1790 530 560 450
      else
        adb_phone shell input swipe 530 560 530 1790 450
      fi
      sleep 0.5
    done
    ;;
  player)
    # Merged: Today with a restored track. Classic: 日语流行 playlist with otukare visible.
    reset_frames
    if [[ "$mode" == merged ]]; then
      adb_phone shell input swipe 320 1985 320 420 850
    else
      tap 310 1450
    fi
    sleep 1
    ;;
  library)
    tap 540 2267
    sleep 1
    reset_frames
    tap 216 605
    sleep 2
    ;;
esac
adb_phone shell dumpsys gfxinfo "$app" > "$prefix-gfx.txt"
adb_phone shell dumpsys meminfo "$app" > "$prefix-memory.txt"
adb_phone exec-out screencap -p > "$prefix.png"
awk '/TotalTime|WaitTime|LaunchState/ {print}' "$prefix-start.txt" 2>/dev/null || true
awk '/Total frames rendered|Janky frames:|Janky frames \(legacy\)|percentile:|TOTAL PSS:|TOTAL RSS:|WebViews:/' "$prefix-gfx.txt" "$prefix-memory.txt"
