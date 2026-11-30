#!/bin/bash
# ทดสอบแอปในเครื่องจำลอง (เรียกจาก .github/workflows/mic.yml)
adb install -r -g mic/android/app/build/outputs/apk/debug/app-debug.apk
adb install -r -g mic/android/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb install -r -g mic/android/othermic/build/outputs/apk/debug/othermic-debug.apk   # แอปจำลอง "แอปอื่นที่ใช้ไมค์"
adb logcat -c
CODE=$(cat /tmp/fakepc/code.txt 2>/dev/null)
ARGS=""
[ -n "$CODE" ] && ARGS="-e code $CODE"
adb shell am instrument -w $ARGS com.arak.sabaijaimic.test/androidx.test.runner.AndroidJUnitRunner > out/e2e_instrument.txt 2>&1
adb logcat -d -s SBJMIC_E2E:* OTHERMIC:* AndroidRuntime:E > out/e2e_logcat.txt 2>&1
adb pull /sdcard/Android/data/com.arak.sabaijaimic/files/shots out/ >/dev/null 2>&1 && mv out/shots/*.png out/ 2>/dev/null
cat out/e2e_instrument.txt
exit 0
