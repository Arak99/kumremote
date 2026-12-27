#!/bin/bash
# ทดสอบแอปในเครื่องจำลอง (เรียกจาก .github/workflows/app.yml)
D=apk/android
adb install -r -g $D/app/build/outputs/apk/debug/app-debug.apk
adb install -r -g $D/app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb install -r -g $D/fakemusic/build/outputs/apk/debug/fakemusic-debug.apk   # YouTube Music ปลอม
adb install -r -g $D/fakemic/build/outputs/apk/debug/fakemic-debug.apk   # PhoneMic จำลอง (แบ่งเสียงด้วยไฟล์ตัวจริง)
FM=/sdcard/Android/data/com.arak.sabaijaimic/files; adb shell mkdir -p $FM; for p in $D/testaudio/wake_*.pcm; do adb push $p $FM/ >/dev/null; done
adb shell settings put system screen_off_timeout 1800000
# v2.49 เสียงพูดทดสอบ (ทำจากผู้ช่วยจริงก่อนหน้านี้) → ใส่แทนไมค์
F=/sdcard/Android/data/com.arak.sabaijai/files; adb shell mkdir -p $F
for p in out/say_play_16k.pcm out/say_pause_16k.pcm $D/testaudio/*.pcm; do [ -f $p ] && adb push $p $F/ >/dev/null; done
adb shell ls -la $F || true
adb logcat -c; adb logcat -G 4M || true
adb shell am instrument -w -e topic "$TOPIC" -e dead "$DEAD" com.arak.sabaijai.test/androidx.test.runner.AndroidJUnitRunner > out/e2e_instrument.txt 2>&1
adb logcat -d -s SBJ_E2E:* FAKEMUSIC:* FAKEMIC:* SBJMIC_SHARE:* SBJ_VOICE:* SBJ_LIVE:* SBJ_WAKE:* FAKEREC:* SBJ_LISTEN:* SBJ_DIAG:* SBJ_CLAUDE:* SBJ_MIC:* SBJ_PLAYER:* SBJ_YT:* ExoPlayerImplInternal:* PoTokenWebView:* PoTokenProviderImpl:* AndroidRuntime:E > out/e2e_logcat.txt 2>&1
adb pull /sdcard/Android/data/com.arak.sabaijai/files/shots out/ >/dev/null 2>&1 && mv out/shots/*.png out/ 2>/dev/null
cat out/e2e_instrument.txt
exit 0
