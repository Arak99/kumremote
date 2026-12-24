#!/bin/bash
# ทดสอบแอปในเครื่องจำลอง (เรียกจาก .github/workflows/freeturn.yml)
D=freeturn/android/app/build/outputs/apk
adb install -r $D/debug/app-debug.apk
adb install -r $D/androidTest/debug/app-debug-androidTest.apk
adb shell settings put global hide_error_dialogs 1
sleep 45   # รอมือถือจำลองตั้งตัวให้เสร็จก่อน
adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null
adb shell am force-stop com.google.android.apps.nexuslauncher
adb shell settings put secure immersive_mode_confirmations confirmed
adb shell mkdir -p /sdcard/Pictures
adb push freeturn/icon-512.png /sdcard/Pictures/ft_test.png
adb shell am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Pictures/ft_test.png
sleep 5
ID=$(adb shell content query --uri content://media/external/images/media --projection _id | grep -oP '_id=\K[0-9]+' | tail -1)
echo "media id: $ID"
adb logcat -c
adb shell am instrument -w -e media content://media/external/images/media/$ID com.arak.freeturn.test/androidx.test.runner.AndroidJUnitRunner > out/e2e_instrument.txt 2>&1
adb logcat -d -s AndroidRuntime:E ActivityManager:W > out/e2e_logcat.txt 2>&1
adb pull /sdcard/Android/data/com.arak.freeturn/files/shots out/ >/dev/null 2>&1 && mv out/shots/*.png out/
cat out/e2e_instrument.txt
exit 0
