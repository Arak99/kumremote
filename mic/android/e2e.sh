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
adb logcat -d -s SBJMIC_E2E:* OTHERMIC:* SBJMIC_CALL:* AudioRecord:E AudioPolicyService:* AndroidRuntime:E > out/e2e_logcat.txt 2>&1
adb pull /sdcard/Android/data/com.arak.sabaijaimic/files/shots out/ >/dev/null 2>&1 && mv out/shots/*.png out/ 2>/dev/null

# ---- v2.8: อัปเดตตัวเองแบบเงียบ (ไมค์ปิดอยู่) ----
P=com.arak.sabaijaimic
ver() { adb shell dumpsys package $P | grep -m1 versionName= | tr -d '\r '; }
waitver() { v=""; for i in $(seq 1 45); do v=$(ver); [ "$v" = "versionName=$1" ] && return 0; sleep 2; done; return 1; }
adb shell appops set $P REQUEST_INSTALL_PACKAGES allow
adb logcat -c
echo "before: $(ver)" > out/e2e_selfupdate.txt
adb shell am broadcast -f 0x20 -n $P/.TestUpdate --es base http://10.0.2.2:8765/
if waitver 9.9; then sleep 5; adb logcat -d -s SBJMIC_UPD:* > out/e2e_selfupdate_log.txt
  if grep -q "replaced now=9.9" out/e2e_selfupdate_log.txt && ! grep -q "status=-1" out/e2e_selfupdate_log.txt; then echo "SELFUPDATE-SILENT PASS" >> out/e2e_selfupdate.txt; else echo "SELFUPDATE-SILENT FAIL (no replaced log / needed user action)" >> out/e2e_selfupdate.txt; fi
else adb logcat -d -s SBJMIC_UPD:* > out/e2e_selfupdate_log.txt; echo "SELFUPDATE-SILENT FAIL ($(ver))" >> out/e2e_selfupdate.txt; fi
adb shell cmd statusbar expand-notifications; sleep 2; adb exec-out screencap -p > out/phone_17_updated_note.png; adb shell cmd statusbar collapse

# ---- กดอัปเดตระหว่างไมค์เปิด (แอปอยู่เบื้องหน้า) → หลังอัปเดตเปิดไมค์ต่อเองไหม ----
sleep 25   # Android ยอมให้อัปเดตเงียบได้ 1 ครั้งต่อ 30 วิ
adb logcat -c
adb shell am start -n $P/.MainActivity --ez startMic true; sleep 12
mic_running() { adb shell dumpsys activity services "$P" | grep -q "ServiceRecord.*MicService"; }
if mic_running; then echo "mic service before: running" >> out/e2e_selfupdate.txt
else echo "UPDATE-WHILE-MIC FAIL (service not running before update)" >> out/e2e_selfupdate.txt; fi
adb shell am broadcast -f 0x20 -n $P/.TestUpdate --es base http://10.0.2.2:8766/
if waitver 9.10; then sleep 15
  adb logcat -d -s SBJMIC_UPD:* > out/e2e_selfupdate_resume_log.txt
  adb shell dumpsys activity services $P | grep -c "MicService" | sed 's/^/mic service after: /' >> out/e2e_selfupdate.txt
  adb shell dumpsys audio | grep -iA3 "RecordActivityMonitor\|recording" | head -40 > out/e2e_selfupdate_audio.txt
  if mic_running; then echo "RESUME-AFTER-UPDATE PASS (automatic)" >> out/e2e_selfupdate.txt
  elif adb shell dumpsys notification | grep -qE "NotificationRecord.*$P .*id=6 "; then echo "RESUME-AFTER-UPDATE PASS (notification)" >> out/e2e_selfupdate.txt
  else echo "RESUME-AFTER-UPDATE FAIL (no service or notification)" >> out/e2e_selfupdate.txt; fi
  adb shell cmd statusbar expand-notifications; sleep 2; adb exec-out screencap -p > out/phone_18_after_update_mic.png; adb shell cmd statusbar collapse
else adb logcat -d -s SBJMIC_UPD:* > out/e2e_selfupdate_resume_log.txt; echo "UPDATE-WHILE-MIC FAIL ($(ver))" >> out/e2e_selfupdate.txt; fi
cat out/e2e_selfupdate.txt

cat out/e2e_instrument.txt
exit 0
