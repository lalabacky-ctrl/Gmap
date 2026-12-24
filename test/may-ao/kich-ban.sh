#!/bin/bash
# Chạy các tình huống bấm nút trên máy ảo đã cài bản xe giả và app giả của app-nhac/build.sh, tự chấm ĐẠT / HỎNG.
# Máy ảo chậm thì tăng thời gian chờ: CHO=12 bash test/may-ao/kich-ban.sh
CHO=${CHO:-5}
ADB=$ANDROID_HOME/platform-tools/adb
# Máy ảo có sẵn một tiến trình đọc nhật ký liên tục, nó làm "logcat -c" chừa lại 3 giây cuối nên chấm sai. Tắt nó đi.
$ADB shell "setprop ctl.stop goldfish-logcat" || echo "Chưa có quyền root: chạy adb root trước, không thì chấm có thể sai"
APP=com.flyme.auto.keyserver
MODE=1090719744; GELLY=1090719232
APP_CALC="app:com.android.calculator2/com.android.calculator2.Calculator"
APP_CLOCK="app:com.android.deskclock/com.android.deskclock.DeskClock"
ICON=test.youtube/test.nhac.Icon # app giả có hai icon: Icon1 đang bật, Icon2 đang tắt
hong=0
$ADB shell pm path test.youtube | grep -q package: || { echo "Chưa cài app giả: chạy app-nhac/build.sh rồi cài test.youtube.apk"; exit 1; }

gan() { # nút, số lần, việc (- là bỏ gán)
  if [ "$3" = - ]; then $ADB shell settings delete global "autokey_$1_$2" >/dev/null
  else $ADB shell "settings put global autokey_$1_$2 '$3'"; fi
}

thu() { # tên, nút, số lần bấm, giữ (ms), nghỉ giữa hai lần (ms), app phải hiện, chuỗi phải có trong log, chuỗi không được có
  $ADB shell "cmd activity start-activity -W -a android.settings.SETTINGS >/dev/null 2>&1; sleep 1; logcat -c
    cmd activity broadcast -a test.fakecar.KEY --ei prop $2 --ei clicks $3 --ei hold $4 --ei gap $5 >/dev/null; sleep $CHO"
  local dang_o log loi=""
  dang_o=$($ADB shell dumpsys activity activities | grep -m1 mResumedActivity)
  log=$($ADB logcat -d -v brief)
  [[ $dang_o == *"$6"* ]] || loi+=" | đang ở: ${dang_o##*u0 }"
  grep -qE "$7" <<<"$log" || loi+=" | thiếu: $7"
  [ -n "$8" ] && grep -qE "$8" <<<"$log" && loi+=" | không được có: $8"
  grep -qE "FATAL EXCEPTION|ANR in com.flyme" <<<"$log" && loi+=" | app sập hoặc treo"
  if [ -z "$loi" ]; then echo "ĐẠT   $1"; else echo "HỎNG  $1$loi"; hong=$((hong + 1)); fi
}

nhat_ky() { # tên, kết quả gần nhất trong nhật ký phải có chữ này
  local dong
  dong=$($ADB shell settings get global autokey_nhat_ky | grep "→" | tail -1)
  if [[ $dong == *"$2"* ]]; then echo "ĐẠT   $1"; else echo "HỎNG  $1 | nhật ký: $dong"; hong=$((hong + 1)); fi
}

doi_icon() { # bật icon này, tắt icon kia
  $ADB shell "pm enable $ICON$1; pm disable $ICON$2" >/dev/null
}

may_len() { # tắt hẳn AutoKey rồi báo "máy vừa lên", không mở app, không gọi hộ như hệ thống xe
  $ADB shell "am force-stop $APP; sleep 1; pidof $APP && echo 'HỎNG  Không tắt được AutoKey để thử'
    cmd activity broadcast --include-stopped-packages -a android.intent.action.BOOT_COMPLETED \
      -n $APP/vn.cockpit.keyhook.WakeReceiver >/dev/null; sleep $((CHO + 5))"
}

nap_san() { # tên, gói, app phải được nạp sẵn phía sau không (co / khong)
  local thay=khong
  for _ in $(seq 1 12); do
    $ADB shell pidof "$2" >/dev/null && thay=co && break
    sleep 3
  done
  $ADB shell dumpsys activity activities | grep -m1 mResumedActivity | grep -q "$2" && thay="hiện cả lên màn hình"
  if [ "$thay" = "$3" ]; then echo "ĐẠT   $1"; else echo "HỎNG  $1 | nạp sẵn: $thay"; hong=$((hong + 1)); fi
}

DOI_NGUON="onRelease短按逻辑"    # việc gốc của MODE: đổi nguồn âm
CAMERA="controlAVM"
SET=com.android.settings; NHA=com.android.launcher3

for k in mode home; do for n in 1 2 3; do gan $k $n -; done; done
thu "GELLY chưa gán, bấm 1 lần: về màn hình chính như xe" $GELLY 1 80 120 $NHA "GELLY nhấn — để xe xử lý"
thu "MODE chưa gán, bấm 1 lần: đổi nguồn âm như xe" $MODE 1 80 120 $SET "$DOI_NGUON"
gan mode 2 cam360
thu "MODE gán 2 lần = camera, bấm 1 lần: đổi nguồn âm như xe" $MODE 1 80 120 $SET "$DOI_NGUON" $CAMERA
thu "MODE bấm 2 lần: mở camera 360, không đổi nguồn âm" $MODE 2 80 120 $SET "camera 360 mo" "$DOI_NGUON"
thu "MODE bấm 2 lần nữa: tắt camera 360" $MODE 2 80 120 $SET "camera 360 tat" "$DOI_NGUON"
thu "MODE bấm 2 lần cách nhau 1,2 giây: tính là hai lần bấm đơn" $MODE 2 80 1200 $SET "$DOI_NGUON" $CAMERA
thu "MODE giữ 1,5 giây: không làm gì, như xe" $MODE 1 1500 120 $SET "giữ lâu → không làm gì" "$DOI_NGUON|$CAMERA"
gan home 2 $APP_CLOCK; gan home 3 $APP_CALC
thu "GELLY bấm 3 lần: mở Máy tính" $GELLY 3 80 120 com.android.calculator2 "GELLY bấm 3 lần"
thu "GELLY bấm 2 lần: mở Đồng hồ" $GELLY 2 80 120 com.android.deskclock "GELLY bấm 2 lần"
thu "GELLY bấm 1 lần: về màn hình chính" $GELLY 1 80 120 $NHA "GELLY bấm 1 lần"
gan mode 1 $APP_CALC; gan mode 2 -
thu "MODE chỉ gán 1 lần = Máy tính: mở ngay" $MODE 1 80 120 com.android.calculator2 "MODE bấm 1 lần"
thu "App hiện ra liền, không chạy hiệu ứng chuyển cảnh" $MODE 1 80 120 com.android.calculator2 "START u0 .*flg=0x10210000 cmp=com.android.calculator2"
gan mode 1 app:khong.co/khong.co.App
thu "MODE gán app đã gỡ: không mở gì, không sập" $MODE 1 80 120 $SET "MODE bấm 1 lần" "$DOI_NGUON|$CAMERA"
gan mode 1 app:${ICON}1; doi_icon 2 1
thu "App đã gán vừa đổi icon: vẫn mở app đó" $MODE 1 80 120 test.youtube "MODE bấm 1 lần" "$DOI_NGUON|$CAMERA"
nhat_ky "App đã gán vừa đổi icon: nhật ký ghi tên đang dùng" "Mở Icon hai"
doi_icon 1 2
thu "App đã gán đổi lại icon cũ: vẫn mở app đó" $MODE 1 80 120 test.youtube "MODE bấm 1 lần" "$DOI_NGUON|$CAMERA"
gan mode 1 khong
thu "MODE gán không làm gì: đứng yên" $MODE 1 80 120 $SET "MODE bấm 1 lần" "$DOI_NGUON|$CAMERA"
gan mode 1 $APP_CALC; may_len
thu "Máy vừa lên, chưa mở AutoKey: nút chạy ngay" $MODE 1 80 120 com.android.calculator2 "MODE bấm 1 lần"
gan mode 1 $APP_CLOCK
$ADB shell "input keyevent HOME; sleep 2; am kill com.android.deskclock"; may_len
nap_san "Máy vừa lên, chưa bấm gì: app đã gán được nạp sẵn phía sau" com.android.deskclock co
$ADB shell am force-stop com.android.deskclock; may_len
nap_san "App bị buộc dừng: không tự nạp" com.android.deskclock khong
gan mode 1 -

[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong tình huống hỏng."; exit 1; }
