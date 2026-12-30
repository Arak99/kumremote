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
# v3.5 แก้แค่หน้าตา (หัวข้อ commit มี [หน้าตา]) → ทดสอบเฉพาะหน้าจอ + ตัวฟังคำเรียก + อัปเดตทับ (~12 นาที แทน ~35)
C=com.arak.sabaijai.E2ETest; ONLY=""
if git log -1 --format=%s | grep -q "\[หน้าตา\]"; then ONLY="-e class $C#u1_chatShowsTime,$C#u3_appColors,$C#u4_touchpadInApp,$C#u5_volumeGripAndLock,$C#p4c_volumeBars,$C#p4d_languageDoesNotJump,$C#z_screens,$C#h6_typedConversationKeepsContext,$C#k1_memoryAndHistorySaved,$C#p6_versionFull,$C#w1_wakeWordOnPhone,$C#w4_listensAgainAfterRestart,$C#z4_samsungA73NothingCut,$C#zz_leaveWakeOn"; echo "UI only"; fi
if git log -1 --format=%s | grep -q "\[อัปเดต\]"; then ONLY="-e class $C#q1_updateButtonReallyWorks,$C#p6_versionFull,$C#w1_wakeWordOnPhone,$C#zz_leaveWakeOn"; echo "update only"; fi   # v3.9 แก้แค่หน้าต่างอัปเดต
if git log -1 --format=%s | grep -q "\[ตั้งค่า\]"; then ONLY="-e class $C#p7_settingsPages,$C#p4d_languageDoesNotJump,$C#p5_boardSettings,$C#p6_versionFull,$C#z_screens,$C#z4_samsungA73NothingCut,$C#w1_wakeWordOnPhone,$C#zz_leaveWakeOn"; echo "settings only"; fi   # v3.10 หน้าตั้งค่า
if git log -1 --format=%s | grep -q "\[สถานะไมค์\]"; then ONLY="-e class $C#p8_micStates,$C#p4d_languageDoesNotJump,$C#p5_boardSettings,$C#p6_versionFull,$C#p7_settingsPages,$C#u1_chatShowsTime,$C#u3_appColors,$C#h1_liveTalkPlaysMusic,$C#h6_typedConversationKeepsContext,$C#h7_fallbackAtOnce,$C#x2_learnVoicesAndTellApart,$C#x3_switchesByVoice,$C#x4_introduceByVoice,$C#z_screens,$C#z4_samsungA73NothingCut,$C#w1_wakeWordOnPhone,$C#w4_listensAgainAfterRestart,$C#zz_leaveWakeOn"; echo "mic status set"; fi   # v3.11
if git log -1 --format=%s | grep -q "\[เสียงคน\]"; then ONLY="-e class $C#x2_learnVoicesAndTellApart,$C#x3_switchesByVoice,$C#x4_introduceByVoice,$C#z4_samsungA73NothingCut,$C#w1_wakeWordOnPhone,$C#w2_wakeHandsFree,$C#w4_listensAgainAfterRestart,$C#h1_liveTalkPlaysMusic,$C#h4_sharesMicWithPhoneMic,$C#h7_fallbackAtOnce,$C#zz_leaveWakeOn"; echo "voices only"; fi   # ลองเร็วในสาขาทดลองเท่านั้น
adb shell am instrument -w $ONLY -e topic "$TOPIC" -e dead "$DEAD" com.arak.sabaijai.test/androidx.test.runner.AndroidJUnitRunner > out/e2e_instrument.txt 2>&1
# v3.3 อัปเดตจริง: ติดตั้งแอปทับ → ตัวฟังโดนปิด → เปิดแอป ต้องกลับมาฟังเอง (ข้อที่พลาดกับมือถือ Arak 28/12)
adb install -r -g $D/app/build/outputs/apk/debug/app-debug.apk; sleep 6
{ echo "--- after update, before opening ---"; adb shell dumpsys activity services com.arak.sabaijai | grep -c "VoiceService" ; adb shell dumpsys notification --noredact | grep -a "สบายใจ" | head -5; } > out/e2e_after_update.txt 2>&1
adb shell am start -n com.arak.sabaijai/.MainActivity; sleep 25
{ echo "--- after opening ---"; adb shell dumpsys activity services com.arak.sabaijai | grep -E "VoiceService|isForeground" ; adb shell dumpsys audio | grep -a "com.arak.sabaijai" | tail -5; adb logcat -d -s SBJ_DIAG:* SBJ_VOICE:* | tail -15; } >> out/e2e_after_update.txt 2>&1
if grep -q "wake state: on=true.*listening=true" out/e2e_after_update.txt; then echo "AFTER UPDATE: listening again" >> out/e2e_after_update.txt; else echo "AFTER UPDATE: NOT LISTENING" >> out/e2e_after_update.txt; sed -i 's/^OK (/AFTER-UPDATE FAIL (/' out/e2e_instrument.txt; fi
cat out/e2e_after_update.txt
adb exec-out screencap -p > out/v33_after_update.png
adb logcat -d -s SBJ_E2E:* FAKEMUSIC:* FAKEMIC:* SBJMIC_SHARE:* SBJ_VOICE:* SBJ_LIVE:* SBJ_WAKE:* FAKEREC:* SBJ_LISTEN:* SBJ_DIAG:* SBJ_CLAUDE:* SBJ_MIC:* SBJ_PLAYER:* SBJ_YT:* ExoPlayerImplInternal:* PoTokenWebView:* PoTokenProviderImpl:* AndroidRuntime:E > out/e2e_logcat.txt 2>&1
adb pull /sdcard/Android/data/com.arak.sabaijai/files/shots out/ >/dev/null 2>&1 && mv out/shots/*.png out/ 2>/dev/null
cat out/e2e_instrument.txt
exit 0
