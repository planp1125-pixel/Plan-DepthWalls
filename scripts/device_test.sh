#!/bin/bash
# Runs inside the Android emulator job. Saves screenshots, screen recordings and logs to test-out/.
set -x
OUT=test-out
PKG=com.mydepth.clock
mkdir -p $OUT
shot() { adb exec-out screencap -p > "$OUT/$1.png"; }

adb root; sleep 4; adb wait-for-device
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell settings put system screen_off_timeout 1800000
adb shell input keyevent 224; adb shell wm dismiss-keyguard; sleep 2

# 1. Main screen (first run auto-loads the Alpine Sunset preset)
adb logcat -c
adb shell am start -W -n $PKG/.MainActivity
sleep 15
shot 01_main
adb shell input swipe 540 2100 540 1100 400; sleep 2; shot 02_main_scrolled
adb shell input swipe 540 2100 540 1100 400; sleep 2; shot 03_main_scrolled_more

# 2. Swipe the preview for a colour effect
adb shell input swipe 540 2100 540 3000 300; adb shell input swipe 540 1100 540 2400 300; sleep 1
adb shell input swipe 800 700 200 720 120; sleep 1; shot 04_after_swipe_filter
adb shell input swipe 200 700 800 720 120; sleep 1

# 3. Set as live wallpaper
adb shell am start -a android.service.wallpaper.CHANGE_LIVE_WALLPAPER \
  --ecn android.service.wallpaper.extra.LIVE_WALLPAPER_COMPONENT $PKG/.DepthWallpaperService
sleep 8; shot 05_wallpaper_picker
python3 scripts/tap_text.py "set wallpaper" "apply"; sleep 4; shot 06_after_set_tap
python3 scripts/tap_text.py "home and lock screen" "home and lock screens" "home & lock"; sleep 5
adb shell input keyevent 3; sleep 3; shot 07_home

# 4. Wake-up animation on the lock screen
adb shell input keyevent 26; sleep 4
adb shell screenrecord --time-limit 7 /sdcard/wake.mp4 &
REC=$!; sleep 1.5
adb shell input keyevent 224
wait $REC; sleep 1
adb pull /sdcard/wake.mp4 $OUT/wake.mp4
shot 08_lock_screen

# 5. Always-On screen and unlock transition
adb shell wm dismiss-keyguard; sleep 2
adb shell screenrecord --time-limit 12 /sdcard/aod.mp4 &
REC=$!; sleep 1.5
adb shell am start -n $PKG/.AodActivity
sleep 5; shot 09_aod
adb shell am broadcast -a android.intent.action.USER_PRESENT
sleep 1.5; shot 10_after_unlock
wait $REC; sleep 1
adb pull /sdcard/aod.mp4 $OUT/aod.mp4

adb logcat -d > $OUT/logcat_full.txt
grep -iE "mydepth|AndroidRuntime|FATAL|depth" $OUT/logcat_full.txt | tail -300 > $OUT/logcat.txt
true
