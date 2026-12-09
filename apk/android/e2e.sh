#!/bin/bash
# ทดสอบแอปในเครื่องจำลอง (เรียกจาก .github/workflows/app.yml)
D=apk/android
adb install -r -g $D/app/build/outputs/apk/debug/app-debug.apk
adb install -r -g $D/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb install -r -g $D/fakemusic/build/outputs/apk/debug/fakemusic-debug.apk   # YouTube Music ปลอม
adb shell settings put system screen_off_timeout 1800000
# ตัวฟังเสียงปลอม (ทดสอบไมค์ v2.48) ต้องได้ไมค์ตลอด ไม่ใช่แค่ตอนแอปอยู่หน้าจอ
adb shell appops set com.arak.fakemusic RECORD_AUDIO allow; adb shell appops set com.arak.sabaijai RECORD_AUDIO allow
adb logcat -c; adb logcat -G 4M || true
adb shell am instrument -w -e topic "$TOPIC" -e dead "$DEAD" com.arak.sabaijai.test/androidx.test.runner.AndroidJUnitRunner > out/e2e_instrument.txt 2>&1
adb logcat -d -s SBJ_E2E:* FAKEMUSIC:* FAKEREC:* SBJ_PLAYER:* SBJ_YT:* ExoPlayerImplInternal:* PoTokenWebView:* PoTokenProviderImpl:* AndroidRuntime:E > out/e2e_logcat.txt 2>&1
adb pull /sdcard/Android/data/com.arak.sabaijai/files/shots out/ >/dev/null 2>&1 && mv out/shots/*.png out/ 2>/dev/null
cat out/e2e_instrument.txt
exit 0
