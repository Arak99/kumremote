#!/bin/bash
# กดอัปเดตในแอปรุ่นที่ปล่อยจริง กับหน้าโหลดจริง
mkdir -p shots; P=com.arak.freeturn; U=https://arak99.github.io/kumremote/freeturn; NEW=$1
live() { curl -s "$U/version.json?t=$(date +%s)" | grep -oP '"android":"\K[0-9.]+'; }
ver() { adb shell dumpsys package $P | grep -m1 versionName= | tr -d '\r ' | cut -d= -f2; }
where() { adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb shell cat /sdcard/u.xml | tr '>' '\n' | grep -E "$1" | head -1 | grep -oP 'bounds="\[\K[0-9]+,[0-9]+\]\[[0-9]+,[0-9]+' | tr '][,' '   '; }
hit() { for k in $(seq 1 ${2:-10}); do set -- "$1" "$2" $(where "$1"); [ -n "$6" ] && { adb shell input tap $((($3+$5)/2)) $((($4+$6)/2)); return 0; }; set -- "$1" "$2"; sleep 1; done; echo "  not found: $1"; adb shell cat /sdcard/u.xml | grep -oP '(text|content-desc)="\K[^"]+' | head -24 | sed "s/^/    sees /"; return 1; }
snap() { adb exec-out screencap -p > "shots/$1.png"; }
wait_ver() { for k in $(seq 1 40); do [ "$(ver)" = "$1" ] && return 0; [ $((k % 8)) = 0 ] && hit 'text="(Update|UPDATE)"' 1 >/dev/null && echo "  Android asked to confirm"; sleep 1; done; return 1; }
fresh() { adb uninstall $P >/dev/null 2>&1; adb install /tmp/v$1.apk >/dev/null; adb shell am start -a android.intent.action.VIEW -t image/png -d content://media/external/images/media/$ID --grant-read-uri-permission -n $P/.MainActivity >/dev/null; sleep 13; }
card() { hit 'text="(อัปเดตเลย|Update now|ลองใหม่|Try again)"'; }
allow() { hit 'Allow from this source' 6 && { sleep 2; adb shell input keyevent BACK; }; }
row() { hit 'text="(ตั้งค่า|Settings)"' && sleep 2 && hit 'text="(อัปเดตแอป|App update)"'; }
adb shell settings put global hide_error_dialogs 1; adb shell settings put secure immersive_mode_confirmations confirmed; sleep 20; adb logcat -c
adb shell mkdir -p /sdcard/Pictures; adb push freeturn/icon-512.png /sdcard/Pictures/ft_test.png >/dev/null; adb shell content call --uri content://media --method scan_volume --arg external_primary >/dev/null; sleep 6
ID=$(adb shell content query --uri content://media/external/images/media --projection _id | grep -oP '_id=\K[0-9]+' | tail -1); echo "page says $(live) photo $ID"
for v in 2.15 2.16 2.17 2.18; do curl -sI $U/FreeTurn_v$v.apk | head -1 | tr -d '\r' | sed "s/^/file $v /"; done
for v in 2.15 2.16 2.17; do adb logcat -c; fresh $v; snap ${v}_1; card; sleep 3; allow; sleep 2; snap ${v}_2; if wait_ver $NEW; then echo "PASS $v -> $NEW by the button"; else echo "FAIL $v still $(ver)"; fi; sleep 3; snap ${v}_3; adb logcat -d -s FT_UPD:* AndroidRuntime:E | tail -15 | sed 's/^/   /'; done
# อัปเดตจากแถวในตั้งค่า
adb uninstall $P >/dev/null; adb install /tmp/v2.17.apk >/dev/null; adb shell am start -n $P/.MainActivity >/dev/null; sleep 13; adb shell appops set $P REQUEST_INSTALL_PACKAGES allow; row; sleep 2; snap row_1; [ "$(ver)" = $NEW ] || { sleep 4; [ "$(ver)" = $NEW ] || hit 'text="(อัปเดตแอป|App update)"' 3; }; if wait_ver $NEW; then echo "PASS 2.17 -> $NEW from the settings row"; else echo "FAIL row still $(ver)"; snap row_fail; fi
exit 0
