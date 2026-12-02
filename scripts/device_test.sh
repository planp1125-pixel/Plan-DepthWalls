#!/bin/bash
# Runs inside the Android emulator job. Saves screenshots, screen recordings and logs to test-out/.
set -x
OUT=test-out
PKG=com.mydepth.clock
BASE=https://raw.githubusercontent.com/planp1125-pixel/Plan-DepthWalls/main/wallpapers
mkdir -p $OUT
dismiss() { python3 scripts/tap_text.py --once "wait" > /dev/null 2>&1; }
shot() { dismiss; adb exec-out screencap -p > "$OUT/$1.png"; }

adb root; sleep 4; adb wait-for-device
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell appops set $PKG SYSTEM_ALERT_WINDOW allow
adb shell settings put system screen_off_timeout 1800000
adb shell input keyevent 224; adb shell wm dismiss-keyguard; sleep 2
adb shell settings put global hide_error_dialogs 1
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell am force-stop com.google.android.apps.nexuslauncher; sleep 5; dismiss
adb logcat -c

# 1. Home: categories
adb shell am start -W -n $PKG/.MainActivity
sleep 15; shot 01_home_categories
adb shell input swipe 540 1800 540 700 400; sleep 3; shot 02_home_scrolled

# 2. A category grid
adb shell am start -W -n $PKG/.CategoryActivity --es cat anime
sleep 10; shot 03_category_anime

# 3. Editor with a wallpaper (download + subject cut-out)
adb shell am start -W -n $PKG/.EditorActivity --es url "$BASE/anime/anime-01.jpg"
sleep 40; shot 04_editor
dismiss; python3 scripts/tap_text.py "font"; sleep 2; shot 05_editor_font
python3 scripts/tap_text.py "color"; sleep 2; shot 06_editor_color
python3 scripts/tap_text.py "color"; sleep 1
adb shell input swipe 900 1900 200 1920 120; sleep 1; shot 07_editor_swipe_effect
adb shell input swipe 200 1900 900 1920 120; sleep 1

# 4. Apply -> system live wallpaper picker
dismiss; python3 scripts/tap_text.py "apply"; sleep 25; shot 08_wallpaper_picker
dismiss; python3 scripts/tap_text.py "set wallpaper" "apply"; sleep 5; shot 09_after_set_tap
dismiss; python3 scripts/tap_text.py "home screen and lock screen" "home and lock screen" "home & lock"; sleep 6
adb shell input keyevent 3; sleep 3; shot 10_home_screen

# 5. Living lock screen: wake, record the moving lock screen, then unlock (motion should stop, clock hidden)
adb shell locksettings set-disabled false; sleep 1
adb shell input keyevent 26; sleep 4
adb shell input keyevent 224; sleep 0.3
adb shell screenrecord --time-limit 8 /sdcard/wake.mp4 &
REC=$!
sleep 3; shot 11a_lock_living
wait $REC; sleep 1
adb shell wm dismiss-keyguard; sleep 2; shot 11b_home_after_unlock
adb pull /sdcard/wake.mp4 $OUT/wake.mp4
shot 11_lock_screen

# 6. Always-On screen and unlock transition
adb shell wm dismiss-keyguard; sleep 2
adb shell screenrecord --time-limit 12 /sdcard/aod.mp4 &
REC=$!; sleep 1.5
adb shell am start -n $PKG/.AodActivity
sleep 5; shot 12_aod
adb shell am broadcast -a android.intent.action.USER_PRESENT
sleep 1.5; shot 13_after_unlock
wait $REC; sleep 1
adb pull /sdcard/aod.mp4 $OUT/aod.mp4

# 7. Settings + My Photos tabs
adb shell am start -W -n $PKG/.MainActivity --activity-clear-task; sleep 4
python3 scripts/tap_text.py "settings"; sleep 2; shot 14_settings
python3 scripts/tap_text.py "my photos"; sleep 2; shot 15_my_photos

adb logcat -d > $OUT/logcat_full.txt
grep -iE "mydepth|AndroidRuntime|FATAL|mlkit|segment" $OUT/logcat_full.txt | tail -300 > $OUT/logcat.txt


# 8. Daily wallpaper: enable it, trigger the job now and check the wallpaper changed
adb shell am start -W -n $PKG/.MainActivity --activity-clear-task; sleep 4
python3 scripts/tap_text.py "settings"; sleep 2
python3 scripts/tap_text.py "change wallpaper every day"; sleep 2
adb shell cmd jobscheduler run -f com.mydepth.clock 7701; sleep 60
adb shell input keyevent 3; sleep 3; shot 16_after_daily_job
adb logcat -d | grep -iE 'mydepth|AndroidRuntime|FATAL|JobScheduler' | tail -100 > $OUT/logcat_after_daily.txt
true
