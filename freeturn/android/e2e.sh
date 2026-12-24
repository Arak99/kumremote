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
# รูปหลายรูป 2 อัลบั้ม สำหรับทดสอบตารางเลือกรูป
adb shell mkdir -p /sdcard/DCIM/Camera
adb push freeturn/icon-192.png /sdcard/DCIM/Camera/c0.png
adb shell 'for i in $(seq 1 45); do cp /sdcard/Pictures/ft_test.png /sdcard/Pictures/p$i.png; done; for i in 1 2 3; do cp /sdcard/DCIM/Camera/c0.png /sdcard/DCIM/Camera/c$i.png; done'
adb shell mkdir -p /sdcard/Pictures/kinds
adb push freeturn/android/testphotos/. /sdcard/Pictures/kinds/
adb shell content call --uri content://media --method scan_volume --arg external_primary
sleep 5
adb logcat -c
adb shell am instrument -w -e class com.arak.freeturn.E2ETest -e media content://media/external/images/media/$ID com.arak.freeturn.test/androidx.test.runner.AndroidJUnitRunner > out/e2e_instrument.txt 2>&1
adb pull /sdcard/Android/data/com.arak.freeturn/files/shots out/ >/dev/null 2>&1 && mv out/shots/*.png out/shots/*.txt out/ 2>/dev/null
adb shell pm clear com.arak.freeturn
adb shell am instrument -w -e class com.arak.freeturn.DeniedTest com.arak.freeturn.test/androidx.test.runner.AndroidJUnitRunner > out/e2e_denied.txt 2>&1
grep -q "^OK (" out/e2e_denied.txt || { sed -i 's/^OK (/was OK (/' out/e2e_instrument.txt; echo "FAILED: denied test" >> out/e2e_instrument.txt; }
cat out/e2e_denied.txt
adb logcat -d -s AndroidRuntime:E ActivityManager:W > out/e2e_logcat.txt 2>&1
adb pull /sdcard/Android/data/com.arak.freeturn/files/shots out/ >/dev/null 2>&1 && mv out/shots/*.png out/shots/*.txt out/ 2>/dev/null
cat out/e2e_instrument.txt
exit 0
