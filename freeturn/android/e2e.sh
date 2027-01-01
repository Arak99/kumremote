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
# วิดีโอหลายชนิดในคลัง
adb shell mkdir -p /sdcard/Movies/clips; adb push freeturn/android/testvideos/. /sdcard/Movies/clips/
# อัลบั้มชื่อแบบมือถือจริง ยาวปนสั้น อัลบั้มหนึ่งรูปล่าสุดเสีย อัลบั้มหนึ่งเสียทั้งอัลบั้ม
adb shell 'cd /sdcard/Pictures; for d in Facebook "Bualuang mBanking" Messenger "WhatsApp Images" Broken; do mkdir -p "$d"; [ "$d" = Broken ] || cp ft_test.png "$d/a.png"; done; sleep 2; echo no > "Bualuang mBanking/z.jpg"; echo no > Broken/b.jpg'
# รูปหลายรูป 2 อัลบั้ม สำหรับทดสอบตารางเลือกรูป
adb shell mkdir -p /sdcard/DCIM/Camera
adb push freeturn/icon-192.png /sdcard/DCIM/Camera/c0.png
adb shell 'for i in $(seq 1 45); do cp /sdcard/Pictures/ft_test.png /sdcard/Pictures/p$i.png; done; for i in 1 2 3; do cp /sdcard/DCIM/Camera/c0.png /sdcard/DCIM/Camera/c$i.png; done'
adb shell mkdir -p /sdcard/Pictures/kinds
adb push freeturn/android/testphotos/. /sdcard/Pictures/kinds/
adb shell content call --uri content://media --method scan_volume --arg external_primary
sleep 5
# quick.txt = รุ่นที่แก้แค่หน้าตา: บรรทัดแรกคือเลขรุ่น บรรทัดต่อไปคือชื่อข้อที่ต้องตรวจ · เลขไม่ตรงกับรุ่นที่สร้าง = ตรวจครบทุกข้อเหมือนเดิม
V=$(grep -oP 'versionName = .*"\K[0-9.]+(?=")' freeturn/android/app/build.gradle.kts); Q=freeturn/android/quick.txt; CLS=com.arak.freeturn.E2ETest; QUICK=0
if [ -f $Q ] && [ "$(head -1 $Q | tr -d '\r ')" = "$V" ]; then QUICK=1; CLS=$(tail -n +2 $Q | grep -v '^$' | sed 's/^/com.arak.freeturn.E2ETest#/' | paste -sd,); fi
echo "quick=$QUICK $CLS" | tee out/kind_of_run.txt
adb logcat -c
adb shell am instrument -w -e class $CLS -e media content://media/external/images/media/$ID com.arak.freeturn.test/androidx.test.runner.AndroidJUnitRunner > out/e2e_instrument.txt 2>&1
adb pull /sdcard/Android/data/com.arak.freeturn/files/shots out/ >/dev/null 2>&1 && mv out/shots/*.png out/shots/*.txt out/ 2>/dev/null
adb logcat -d -s FT_SHARP:* FT_VID:* AndroidRuntime:E TestRunner:I > out/e2e_sharp.txt 2>&1
cat out/e2e_instrument.txt; sed -i "s/^OK (/pictures OK (/" out/e2e_instrument.txt; exit 0   # กิ่งดูภาพเร็วเท่านั้น
# ---- อัปเดตในแอปจริงทั้งเส้นทาง: การ์ดขึ้น → กดอัปเดตเลย → เปิดสวิตช์อนุญาต → กลับมาแอปทำต่อเอง → เลขรุ่นเปลี่ยน → รูปเดิมยังอยู่ ----
P=com.arak.freeturn
ver() { adb shell dumpsys package $P | grep -m1 versionName= | tr -d '\r ' | cut -d= -f2; }
where() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | tr '>' '\n' | grep -E "$1" | head -1 | grep -oP 'bounds="\[\K[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+' | tr '][,' '   ' ; }
hit() { for k in $(seq 1 12); do set -- "$1" $(where "$1"); [ -n "$5" ] && { adb shell input tap $((($2+$4)/2)) $((($3+$5)/2)); return 0; }; sleep 1; done; echo "not found: $1"; return 1; }
{ echo "before $(ver)"
adb shell run-as $P sh -c "'cd shared_prefs; sed -i \"s#</map>#<string name=\\\"base\\\">http://10.0.2.2:8765/good/</string><string name=\\\"lang\\\">th</string></map>#\" freeturn.xml; sed -i /laterV/d freeturn.xml'"
adb shell run-as $P cat shared_prefs/freeturn.xml | grep -c 10.0.2.2
adb shell appops set $P REQUEST_INSTALL_PACKAGES default
adb logcat -c; adb shell am start -n $P/.MainActivity; sleep 6; adb exec-out screencap -p > out/ft_70_offer.png
hit 'text="อัปเดตเลย"'; sleep 4; adb exec-out screencap -p > out/ft_71_allow_switch.png
hit 'Allow from this source'; sleep 2; adb shell input keyevent BACK; sleep 1; adb exec-out screencap -p > out/ft_72_going_on.png
for k in $(seq 1 40); do [ "$(ver)" = 9.9 ] && break; sleep 1; done; sleep 3; adb exec-out screencap -p > out/ft_73_after.png
echo "after $(ver)"; adb shell am start -n $P/.MainActivity; sleep 2; adb exec-out screencap -p > out/ft_74_new_version.png
if [ "$(ver)" = 9.9 ] && adb shell run-as $P ls files/sets | grep -q '^[0-9]'; then echo "UPDATE-IN-APP PASS"; else echo "UPDATE-IN-APP FAIL"; fi; } > out/e2e_update.txt 2>&1
adb logcat -d -s FT_UPD:* AndroidRuntime:E >> out/e2e_update.txt 2>&1; cat out/e2e_update.txt
grep -q "UPDATE-IN-APP PASS" out/e2e_update.txt || { sed -i 's/^OK (/was OK (/' out/e2e_instrument.txt; echo "FAILED: in-app update" >> out/e2e_instrument.txt; }
# ---- สลับแอป แอปถูกปิด รอยืนยัน เน็ตหลุด: ต้องทำต่อเองจนเสร็จ ไม่ขึ้นว่าไม่สำเร็จ ----
SRV=/tmp/upd/log.txt
snap() { adb exec-out screencap -p > "out/ft_8u_$1.png"; }
come() { adb shell am start -n $P/.MainActivity >/dev/null; }
away() { adb shell input keyevent HOME; sleep 1; adb shell am start -a android.settings.SETTINGS >/dev/null; }
net() { adb shell svc wifi $1; adb shell svc data $1; }
fresh() {   # ลงรุ่นปัจจุบันใหม่ เปิดรูป แล้วกดอัปเดตเลย ($1 = ให้ Android ถามยืนยันก่อนติดตั้งไหม)
  adb uninstall $P >/dev/null 2>&1; adb install -r /tmp/now.apk >/dev/null || return 1; net enable; adb shell appops set $P REQUEST_INSTALL_PACKAGES allow; adb shell pm grant $P android.permission.POST_NOTIFICATIONS
  echo "<?xml version='1.0' encoding='utf-8' standalone='yes' ?><map><string name=\"lang\">${UL:-th}</string><boolean name=\"auto\" value=\"false\" /><boolean name=\"askInstall\" value=\"$1\" /><string name=\"base\">http://10.0.2.2:8765/${BASE:-slow}/</string></map>" > /tmp/pref.xml
  adb push /tmp/pref.xml /data/local/tmp/pref.xml >/dev/null; adb shell chmod 644 /data/local/tmp/pref.xml; adb shell "run-as $P sh -c 'mkdir -p shared_prefs; cp /data/local/tmp/pref.xml shared_prefs/freeturn.xml'"
  adb logcat -c; adb shell am start -a android.intent.action.VIEW -t image/png -d content://media/external/images/media/$ID --grant-read-uri-permission -n $P/.MainActivity >/dev/null; sleep 4; [ -n "$HOOK" ] && { where 'text="อัปเดตเลย"' | grep -q . || sleep 4; $HOOK; sleep 2; snap moved_before; }; hit 'text="(อัปเดตเลย|Update now)"' || return 1
  [ -z "$HOOK" ] && return 0; sleep 2; adb logcat -d -s FT_UPD:I | grep -q LOADING || { echo "tap again"; snap moved_tap1; hit 'text="อัปเดตเลย"'; }; }
# เส้นอัปเดตต้องไปทางขวาอย่างเดียว จนเต็ม
bars() { adb logcat -d -s FT_BAR:I | grep -oP "FT_BAR *: \K[0-9]+" | awk -v f="$1" 'NR>1 && $1<p {print "bar went back " p " -> " $1; b=1} {p=$1; n++} END {print "bar steps " n+0 " last " p+0; exit (b || n<2 || (f && p<100)) ? 1 : 0}'; }
done99() { for k in $(seq 1 $1); do [ "$(ver)" = 9.9 ] && return 0; sleep 1; done; echo "still $(ver)"; return 1; }
nofail() { if adb logcat -d -s FT_UPD:I | grep 'FAILED '; then return 1; fi; }
ranged() { tail -n +$(($1 + 1)) $SRV | grep -Eq 'path=/slow/FreeTurn_v9\.9\.apk Range=bytes=[1-9][0-9]*- status=206'; }   # โหลดต่อจากเดิมจริง ไม่ได้เริ่มใหม่
u_switch() { fresh false || return 1; sleep 4; snap switch_1; away; sleep 12; come; sleep 2; snap switch_2; nofail && done99 60 && nofail; }
shade() { adb shell cmd statusbar expand-notifications; sleep 2; snap $1; adb shell cmd statusbar collapse; sleep 1; }
size() { adb shell run-as $P stat -c %s files/upd/FreeTurn.apk 2>/dev/null | tr -d '\r'; }
# ไปใช้แอปอื่นแล้วมือถือพักแอปที่อยู่ข้างหลังเร็วๆ (แบบมือถือจริงที่ประหยัดแบต): ต้องโหลดต่อจนติดตั้งเสร็จ โดยไม่ต้องกลับมาที่แอป
u_away() { adb shell device_config set_sync_disabled_for_tests persistent; for n in activity_manager_native_boot activity_manager; do adb shell device_config put $n freeze_debounce_timeout 1000; done; adb shell device_config put activity_manager_native_boot use_freezer true; UL=$1 fresh false || return 1; sleep 3; away; adb shell am start -a android.intent.action.DIAL >/dev/null; sleep 1; adb shell am start -a android.settings.SETTINGS >/dev/null; sleep 1; adb shell am start -a android.media.action.STILL_IMAGE_CAMERA >/dev/null; sleep 1; adb shell am start -a android.settings.DISPLAY_SETTINGS >/dev/null; sleep 1
  adb shell cmd jobscheduler timeout $P 4; adb shell cmd jobscheduler cancel $P 4; sleep 4; local A=$(size); adb shell dumpsys activity services $P | grep -E 'ServiceRecord|isForeground' | tr -d '\r'; adb shell dumpsys activity processes $P | grep -E 'isFrozen|oom: max|empty=' | tr -d '\r' | head -8; adb shell dumpsys activity settings | grep -iE 'freez' | head -5
  local J=$(adb shell dumpsys activity processes $P | grep -oP 'oom: .* cur=\K[0-9]+' | head -1); echo "priority $J"; [ "${J:-999}" -le 200 ] || return 1; sleep 6; local B=$(size); echo "size $A -> $B"; shade away_$1; adb logcat -b events -d | grep -E 'am_(un)?freeze' | grep "$(adb shell pidof $P | tr -d '\r'),$P" | tail -4; adb shell dumpsys activity activities | grep -m1 topResumedActivity
  [ -n "$B" ] && [ "${A:-0}" -lt "$B" ] || return 1; done99 45 && nofail || return 1; sleep 2; snap away_done_$1; ! adb shell dumpsys notification --noredact | grep -q "NotificationRecord.*pkg=$P"; }
u_away_th() { u_away th; }; u_away_en() { u_away en; }
u_killed() { local L=$(wc -l < $SRV) A; fresh false || return 1; sleep 5; away; A=$(adb shell pidof $P | tr -d '\r'); adb shell run-as $P kill -9 $A; sleep 2; [ "$(adb shell pidof $P | tr -d '\r')" != "$A" ] || return 1
  come; sleep 3; snap killed; done99 60 && nofail && ranged $L; }
u_confirm() { UL=en fresh true || return 1; sleep 4; away; local W=0; for k in $(seq 1 60); do adb logcat -d -s FT_UPD:I | grep -q 'result -1 ' && { W=1; break; }; sleep 1; done; [ $W = 1 ] || return 1
  sleep 5; shade confirm_away; [ "$(ver)" != 9.9 ] || return 1; come; sleep 4; snap confirm_ask; nofail || return 1; hit 'text="(Update|UPDATE)"' && done99 60 && nofail; }
u_cancel() { fresh true || return 1; for k in $(seq 1 60); do adb logcat -d -s FT_UPD:I | grep -q 'result -1 ' && break; sleep 1; done; sleep 4; snap cancel_ask; hit 'text="(Cancel|CANCEL)"' || return 1; sleep 5; snap cancel_after
  adb logcat -d -s FT_UPD:I | grep -q 'FAILED 9.9 cancel' && [ "$(ver)" != 9.9 ] && [ -n "$(where 'text="ลองใหม่"')" ]; }
u_net() { fresh false || return 1; sleep 4; net disable; sleep 8; snap net_8s; nofail || return 1; local L=$(wc -l < $SRV); net enable; local R=0; for k in $(seq 1 40); do ranged $L && { R=1; break; }; sleep .5; done; [ $R = 1 ] || return 1; nofail || return 1
  net disable; sleep 24; snap net_24s; adb logcat -d -s FT_UPD:I | grep -q 'FAILED 9.9 net' || return 1; L=$(wc -l < $SRV); net enable; done99 90 && ranged $L; }
# แอปจำรุ่นเก่าที่ถูกลบออกจากเว็บไปแล้ว: ต้องไปโหลดรุ่นล่าสุดเอง ไม่ขึ้นว่าไม่สำเร็จ
newer_out() { echo '{"android":"9.9"}' > /tmp/upd/moved/version.json; }
u_moved() { mkdir -p /tmp/upd/moved; echo '{"android":"9.8"}' > /tmp/upd/moved/version.json; cp /tmp/upd/good/FreeTurn_v9.9.apk /tmp/upd/moved/; local L=$(wc -l < $SRV)
  BASE=moved HOOK=newer_out fresh false || return 1   # Android ไม่ให้ติดตั้งเงียบซ้ำภายใน 30 วินาที จึงอาจถามยืนยัน
  done99 20 || hit 'text="(Update|UPDATE)"'; done99 60 && nofail && tail -n +$((L + 1)) $SRV | grep -q 'v9\.8\.apk .*status=404' && tail -n +$((L + 1)) $SRV | grep -q 'v9\.9\.apk .*status=200'; }
# ไฟล์บนเว็บเปลี่ยนกลางทาง ต้องโหลดใหม่ทั้งไฟล์ แต่เส้นไม่ถอยหลัง
u_changed() { fresh false || return 1; sleep 6; net disable; sleep 4; touch -d '1 hour ago' /tmp/upd/good/FreeTurn_v9.9.apk; local L=$(wc -l < $SRV); net enable; sleep 12; snap changed; done99 90 && nofail && tail -n +$((L + 1)) $SRV | grep -q 'path=/slow/FreeTurn_v9\.9\.apk Range=bytes=[1-9][0-9]*- status=200'; }
for t in away_th away_en switch killed confirm cancel net moved changed; do if u_$t && { [[ $t = away* ]] || bars; }; then echo "RESUME-$t PASS"; else echo "RESUME-$t FAIL"; snap ${t}_fail; fi; adb logcat -d -s FT_UPD:* AndroidRuntime:E | tail -60 | sed 's/^/   /'; done > out/e2e_resume.txt 2>&1
net enable; cat out/e2e_resume.txt; cp $SRV out/upd_server.txt
[ $(grep -c '^RESUME-.* PASS$' out/e2e_resume.txt) = 9 ] || { sed -i 's/^OK (/was OK (/' out/e2e_instrument.txt; echo "FAILED: resume update" >> out/e2e_instrument.txt; }
[ $QUICK = 1 ] && { cat out/e2e_instrument.txt; exit 0; }
adb shell svc wifi enable; sleep 5
# ---- อัปเดตให้เอง: เปิดแอปไม่มีการ์ดกวน → ออกจากแอป → ติดตั้งเงียบ → เปิดมาเป็นรุ่นใหม่ · ตอนใช้แอปอยู่ต้องไม่ติดตั้ง
adb uninstall $P; adb install -r /tmp/now.apk; adb logcat -c
{ adb shell appops set $P REQUEST_INSTALL_PACKAGES allow; adb shell am start -n $P/.MainActivity; sleep 6; adb shell am force-stop $P
adb shell run-as $P sh -c "'cd shared_prefs; sed -i \"s#</map>#<string name=\\\"base\\\">http://10.0.2.2:8765/good/</string><string name=\\\"lang\\\">th</string></map>#\" freeturn.xml'"
adb shell am start -a android.intent.action.VIEW -t image/png -d content://media/external/images/media/$ID --grant-read-uri-permission -n $P/.MainActivity; sleep 9; adb exec-out screencap -p > out/ft_75_auto_quiet.png
echo "card: [$(where 'text="อัปเดตเลย"')]"; CARD=$(where 'text="อัปเดตเลย"')
adb shell cmd jobscheduler run -f $P 2; sleep 12; IN=$(ver); echo "in use $IN"
adb shell input keyevent HOME; sleep 66; for t in 1 2 3; do adb shell cmd jobscheduler run -f $P 2 || adb shell cmd jobscheduler run -f $P 1; for k in $(seq 1 15); do [ "$(ver)" = 9.9 ] && break 2; sleep 1; done; done
adb exec-out screencap -p > out/ft_76_auto_home.png; echo "after $(ver)"; adb shell am start -n $P/.MainActivity; sleep 3; adb exec-out screencap -p > out/ft_77_auto_opened.png
if [ "$(ver)" = 9.9 ] && [ "$IN" != 9.9 ] && [ -z "$CARD" ] && adb shell run-as $P ls files/sets | grep -q '^[0-9]'; then echo "AUTO-UPDATE PASS"; else echo "AUTO-UPDATE FAIL"; fi; } > out/e2e_auto.txt 2>&1
adb logcat -d -s FT_UPD:* AndroidRuntime:E >> out/e2e_auto.txt 2>&1; cat out/e2e_auto.txt
grep -q "AUTO-UPDATE PASS" out/e2e_auto.txt || { sed -i 's/^OK (/was OK (/' out/e2e_instrument.txt; echo "FAILED: auto update" >> out/e2e_instrument.txt; }
adb uninstall $P; adb install -r /tmp/now.apk
adb shell am instrument -w -e class com.arak.freeturn.DeniedTest com.arak.freeturn.test/androidx.test.runner.AndroidJUnitRunner > out/e2e_denied.txt 2>&1
grep -q "^OK (" out/e2e_denied.txt || { sed -i 's/^OK (/was OK (/' out/e2e_instrument.txt; echo "FAILED: denied test" >> out/e2e_instrument.txt; }
cat out/e2e_denied.txt
adb logcat -d -s AndroidRuntime:E ActivityManager:W FT_SHARP:* > out/e2e_logcat.txt 2>&1
adb pull /sdcard/Android/data/com.arak.freeturn/files/shots out/ >/dev/null 2>&1 && mv out/shots/*.png out/shots/*.txt out/ 2>/dev/null
cat out/e2e_instrument.txt
exit 0
