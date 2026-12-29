#!/bin/bash
# Chạy các tình huống bấm nút trên máy ảo đã cài bản xe giả và app giả của app-nhac/build.sh, tự chấm ĐẠT / HỎNG.
# Máy ảo chậm thì tăng thời gian chờ: CHO=12 bash test/may-ao/kich-ban.sh
CHO=${CHO:-5}
ADB=$ANDROID_HOME/platform-tools/adb
# Máy ảo có sẵn một tiến trình đọc nhật ký liên tục, nó làm "logcat -c" chừa lại 3 giây cuối nên chấm sai. Tắt nó đi.
$ADB shell "setprop ctl.stop goldfish-logcat" || echo "Chưa có quyền root: chạy adb root trước, không thì chấm có thể sai"
APP=com.flyme.auto.keyserver
MODE=1090719744; GELLY=1090719232; NOI=1090651392 # NOI là nút trò chuyện
CAN_SO=289408001 # tín hiệu cần số: xe giả gửi 1 rồi 2, dừng ở 2 là số lùi. Khởi động lại phần phím mới hết lùi
APP_CALC="app:com.android.calculator2/com.android.calculator2.Calculator"
APP_CLOCK="app:com.android.deskclock/com.android.deskclock.DeskClock"
ICON=test.youtube/test.nhac.Icon # app giả có hai icon: Icon1 đang bật, Icon2 đang tắt
hong=0
$ADB shell pm path test.youtube | grep -q package: || { echo "Chưa cài app giả: chạy app-nhac/build.sh rồi cài test.youtube.apk"; exit 1; }

gan() { # nút, số lần, việc (- là bỏ gán)
  if [ "$3" = - ]; then $ADB shell settings delete global "autokey_$1_$2" >/dev/null
  else $ADB shell "settings put global autokey_$1_$2 '$3'"; fi
}

# Bấm nút khi đang ở app Cài đặt. Muốn thử lúc đang ở app khác thì đặt lệnh mở nó vào DANG_O.
# Muốn bấm chen thêm nút khác cùng lúc thì đặt lệnh bấm vào CHEN.
thu() { # tên, nút, số lần bấm, giữ (ms), nghỉ giữa hai lần (ms), app phải hiện, chuỗi phải có trong log, chuỗi không được có
  $ADB shell "cmd activity start-activity -W -a android.settings.SETTINGS >/dev/null 2>&1; $DANG_O sleep 1; logcat -c
    cmd activity broadcast -a test.fakecar.KEY --ei prop $2 --ei clicks $3 --ei hold $4 --ei gap $5 >/dev/null; $CHEN sleep $CHO"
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
TRO_LY="sendVoiceBroadcast, action:"  # việc gốc của nút trò chuyện: gọi trợ lý xe
SET=com.android.settings; NHA=com.android.launcher3; CALC=com.android.calculator2; CLOCK=com.android.deskclock
MO_CALC="cmd activity start-activity -W -n $CALC/.Calculator >/dev/null 2>&1;"
VE_NHA="cmd activity start-activity -W -a android.intent.action.MAIN -c android.intent.category.HOME >/dev/null 2>&1;"
# đóng hết app đang mở, chỉ còn màn hình chính
DONG_HET='cmd activity stack list | while read a b c; do
  case "$a$c" in Stack*) id=${b#id=};; configuration=*mActivityType=standard*) echo $id;; esac
done | while read id; do cmd activity stack remove $id </dev/null; done >/dev/null 2>&1;'
DANG_O=; CHEN=

for k in mode home voice; do for n in 1 2 3 giu; do gan $k $n -; done; done
$ADB shell settings delete global autokey_khoi_dong >/dev/null
thu "GELLY chưa gán, bấm 1 lần: về màn hình chính như xe" $GELLY 1 80 120 $NHA "GELLY nhấn — để xe xử lý"
thu "MODE chưa gán, bấm 1 lần: đổi nguồn âm như xe" $MODE 1 80 120 $SET "$DOI_NGUON"
gan mode 2 cam360
thu "MODE gán 2 lần = camera, bấm 1 lần: đổi nguồn âm như xe" $MODE 1 80 120 $SET "$DOI_NGUON" $CAMERA
thu "MODE bấm 2 lần: mở camera 360, không đổi nguồn âm" $MODE 2 80 120 $SET "camera 360 mo" "$DOI_NGUON"
thu "MODE bấm 2 lần nữa: tắt camera 360" $MODE 2 80 120 $SET "camera 360 tat" "$DOI_NGUON"
thu "MODE bấm 2 lần cách nhau 1,2 giây: tính là hai lần bấm đơn" $MODE 2 80 1200 $SET "$DOI_NGUON" $CAMERA
$ADB shell settings put global autokey_thoi_gian_cho 700
thu "Nhịp bấm Rất chậm, hai cái cách nhau 0,6 giây: tính là 2 lần" $MODE 2 80 600 $SET "camera 360 mo" "$DOI_NGUON"
$ADB shell settings put global autokey_thoi_gian_cho 200
thu "Nhịp bấm Rất nhanh, hai cái cách nhau 0,4 giây: tính là hai lần bấm đơn" $MODE 2 80 400 $SET "$DOI_NGUON" $CAMERA
thu "Nhịp bấm Rất nhanh, bấm liền hai cái: tính là 2 lần" $MODE 2 60 80 $SET "camera 360 tat" "$DOI_NGUON"
$ADB shell settings delete global autokey_thoi_gian_cho >/dev/null
thu "MODE lỡ tay bấm 3 lần: chỉ mở camera 360, cái dư bỏ qua" $MODE 3 80 120 $SET "camera 360 mo" "$DOI_NGUON"
thu "MODE lỡ tay bấm 4 lần: chỉ tắt camera 360, hai cái dư bỏ qua" $MODE 4 80 120 $SET "camera 360 tat" "$DOI_NGUON|camera 360 mo"
thu "MODE giữ 1,5 giây: không làm gì, như xe" $MODE 1 1500 120 $SET "giữ lâu → không làm gì" "$DOI_NGUON|$CAMERA"
gan home 2 $APP_CLOCK; gan home 3 $APP_CALC
thu "GELLY bấm 3 lần: mở Máy tính" $GELLY 3 80 120 com.android.calculator2 "GELLY bấm 3 lần"
thu "GELLY bấm 2 lần: mở Đồng hồ" $GELLY 2 80 120 com.android.deskclock "GELLY bấm 2 lần"
thu "GELLY bấm 1 lần: về màn hình chính" $GELLY 1 80 120 $NHA "GELLY bấm 1 lần"
CHEN="cmd activity broadcast -a test.fakecar.KEY --ei prop $MODE --ei clicks 2 --ei hold 80 --ei gap 120 >/dev/null;"
thu "GELLY bấm 3 lần, MODE bấm 2 lần chen vào: nút nào đếm riêng nút nấy" $GELLY 3 80 120 com.android.calculator2 "GELLY bấm 3 lần" "GELLY bấm [12] lần|MODE bấm 1 lần"
thu "Chen như vậy lần nữa: MODE vẫn đếm đủ 2 lần" $GELLY 3 80 120 com.android.calculator2 "MODE bấm 2 lần → cam360" "GELLY bấm [12] lần|MODE bấm 1 lần"
CHEN=; gan mode 1 man_hinh_chinh; gan mode 2 -
thu "MODE gán về màn hình chính" $MODE 1 80 120 $NHA "MODE bấm 1 lần → man_hinh_chinh" "$DOI_NGUON"
gan mode 1 $APP_CALC
thu "MODE chỉ gán 1 lần = Máy tính: mở ngay" $MODE 1 80 120 com.android.calculator2 "MODE bấm 1 lần"
thu "App hiện ra liền, không chạy hiệu ứng chuyển cảnh" $MODE 1 80 120 com.android.calculator2 "START u0 .*flg=0x10210000 cmp=com.android.calculator2"
DANG_O=$MO_CALC
thu "Đang xem app đó mà bấm lại: về app trước" $MODE 1 80 120 $SET "MODE bấm 1 lần → ve:$SET"
thu "Đang xem app đó mà lỡ bấm liền hai cái: về app trước rồi đứng yên" $MODE 2 80 120 $SET "MODE bấm 1 lần → ve:$SET" "START u0"
DANG_O="$VE_NHA $MO_CALC"
thu "Mở app từ màn hình chính, bấm lại: về màn hình chính" $MODE 1 80 120 $NHA "MODE bấm 1 lần → man_hinh_chinh"
gan mode 1 app_truoc
thu "Nút gán Về app trước: bỏ qua màn hình chính nằm chen giữa" $MODE 1 80 120 $SET "MODE bấm 1 lần → ve:$SET" "START u0"
DANG_O=$MO_CALC
thu "Về app trước, bấm liền hai cái: về một lần rồi đứng yên" $MODE 2 80 120 $SET "MODE bấm 1 lần → ve:$SET" "ve:$CALC"
thu "Về app trước, lát sau bấm nữa: quay lại app hồi nãy" $MODE 2 80 1300 $CALC "MODE bấm 1 lần → ve:$CALC"
DANG_O="$MO_CALC $VE_NHA"
thu "Về app trước lúc đang ở màn hình chính: ra app xem gần nhất" $MODE 1 80 120 $CALC "MODE bấm 1 lần → ve:$CALC"
DANG_O="$VE_NHA $DONG_HET"
thu "Về app trước mà chưa mở app nào: đứng yên và báo lên màn hình" $MODE 1 80 120 $NHA "báo: Chưa có app nào để về"
DANG_O=; gan mode 1 $APP_CALC
thu "Bấm liền hai cái lúc mở app: app mở ra rồi đứng yên" $MODE 2 80 120 $CALC "MODE bấm 1 lần → app:$CALC" "→ ve:|→ man_hinh_chinh"
gan mode giu $APP_CLOCK
thu "MODE có gán giữ, bấm ngắn: vẫn mở Máy tính" $MODE 1 80 120 $CALC "MODE bấm 1 lần → app:$CALC" "MODE giữ"
thu "MODE giữ: mở Đồng hồ" $MODE 1 1000 120 $CLOCK "MODE giữ → app:$CLOCK" "MODE bấm"
gan mode giu app_truoc; DANG_O=$MO_CALC
thu "MODE giữ gán Về app trước" $MODE 1 1000 120 $SET "MODE giữ → ve:$SET" "MODE bấm"
gan mode giu -; gan home giu cam360; DANG_O=
thu "GELLY chỉ gán giữ, bấm ngắn: về màn hình chính như xe" $GELLY 1 80 120 $NHA "GELLY bấm 1 lần → mac_dinh" $CAMERA
thu "GELLY giữ: mở camera 360" $GELLY 1 1000 120 $SET "camera 360 mo" "GELLY bấm"
DANG_O=$MO_CALC
thu "Camera 360 đang phủ lên app, bấm nút của app: tắt camera, app vẫn ở đó" $MODE 1 80 120 $CALC "camera 360 tat" "→ ve:|camera 360 mo"
DANG_O=
thu "Camera đã tắt, bấm mở app: không bật camera lên" $MODE 1 80 120 $CALC "MODE bấm 1 lần → app:$CALC" "camera 360"
thu "GELLY giữ: mở lại camera 360" $GELLY 1 1000 120 $SET "camera 360 mo"
thu "Đang xem camera 360, bấm mở app khác: tắt camera, app hiện ra" $MODE 1 80 120 $CALC "camera 360 tat" "camera 360 mo"
thu "GELLY giữ lần nữa: mở camera 360" $GELLY 1 1000 120 $SET "camera 360 mo"
thu "Đang xem camera 360, bấm về màn hình chính: tắt camera" $GELLY 1 80 120 $NHA "camera 360 tat" "camera 360 mo"
thu "Bật camera 360 để tắt bằng nút" $GELLY 1 1000 120 $SET "camera 360 mo"
thu "GELLY giữ lần nữa: tắt camera 360" $GELLY 1 1000 120 $SET "camera 360 tat"
gan home giu -
gan mode 1 app:khong.co/khong.co.App
thu "MODE gán app đã gỡ: báo lên màn hình, không sập" $MODE 1 80 120 $SET "báo: App gán cho Nút MODE đã gỡ" "$DOI_NGUON|$CAMERA"
gan mode 1 app:${ICON}1; doi_icon 2 1
thu "App đã gán vừa đổi icon: vẫn mở app đó" $MODE 1 80 120 test.youtube "MODE bấm 1 lần" "$DOI_NGUON|$CAMERA"
nhat_ky "App đã gán vừa đổi icon: nhật ký ghi tên đang dùng" "Mở Icon hai"
doi_icon 1 2
thu "App đã gán đổi lại icon cũ: vẫn mở app đó" $MODE 1 80 120 test.youtube "MODE bấm 1 lần" "$DOI_NGUON|$CAMERA"
gan mode 1 khong
thu "MODE gán không làm gì: đứng yên" $MODE 1 80 120 $SET "MODE bấm 1 lần" "$DOI_NGUON|$CAMERA"
thu "Nút trò chuyện chưa gán: gọi trợ lý xe" $NOI 1 80 120 $SET "$TRO_LY" "$CAMERA|$DOI_NGUON"
thu "Nút trò chuyện chưa gán, giữ lâu: cũng là việc của xe" $NOI 1 1500 120 $SET "handleLongPress"
gan voice 1 $APP_CALC
thu "Nút trò chuyện gán Máy tính: mở app, không gọi trợ lý" $NOI 1 80 120 $CALC "Nút trò chuyện bấm 1 lần → app:$CALC" "$TRO_LY"
DANG_O=$MO_CALC
thu "Đang xem app đó, bấm lại nút trò chuyện: về app trước" $NOI 1 80 120 $SET "Nút trò chuyện bấm 1 lần → ve:$SET" "$TRO_LY"
DANG_O=; gan voice 1 -; gan voice 2 $APP_CLOCK
thu "Nút trò chuyện chỉ gán 2 lần, bấm 1 lần: vẫn gọi trợ lý xe" $NOI 1 80 120 $SET "$TRO_LY" "handleLongPress"
thu "Nút trò chuyện bấm 2 lần: mở Đồng hồ, không gọi trợ lý" $NOI 2 80 120 $CLOCK "Nút trò chuyện bấm 2 lần → app:$CLOCK" "$TRO_LY"
thu "Nút trò chuyện chỉ gán 2 lần, giữ lâu: như xe" $NOI 1 1500 120 $SET "handleLongPress"
gan voice 2 -; gan voice giu $APP_CLOCK
thu "Nút trò chuyện chỉ gán giữ, bấm ngắn: vẫn gọi trợ lý xe" $NOI 1 80 120 $SET "$TRO_LY" "handleLongPress"
thu "Nút trò chuyện giữ: mở Đồng hồ" $NOI 1 1000 120 $CLOCK "Nút trò chuyện giữ → app:$CLOCK" "$TRO_LY"
gan voice giu -; gan voice 1 $APP_CALC
gan mode 1 $APP_CALC; gan mode 2 app_truoc; gan home giu cam360
$ADB shell "cmd activity broadcast -a test.fakecar.KEY --ei prop $CAN_SO --ei clicks 1 >/dev/null"
thu "Đang lùi mà camera 360 chưa hiện: nút vẫn mở app như xe" $MODE 1 80 120 $CALC "MODE bấm 1 lần → app:$CALC"
thu "Đang lùi: giữ GELLY vẫn mở được camera 360" $GELLY 1 1000 120 $SET "camera 360 mo"
thu "Đang lùi nhìn camera 360, bấm nút mở app: không mở gì đè lên" $MODE 1 80 120 $SET "đang lùi xe, không mở app" "START u0 .*$CALC"
thu "Đang lùi nhìn camera 360, bấm nút trò chuyện: không mở gì đè lên" $NOI 1 80 120 $SET "đang lùi xe, không mở app" "START u0 .*$CALC"
thu "Đang lùi nhìn camera 360, bấm về app trước: đứng yên" $MODE 2 80 120 $SET "đang lùi xe, không mở app" "→ ve:|camera 360 tat"
gan mode 2 -; gan home giu -; gan voice 1 -; may_len
thu "Máy vừa lên, chưa mở AutoKey: nút chạy ngay" $MODE 1 80 120 com.android.calculator2 "MODE bấm 1 lần"
gan mode 1 $APP_CLOCK
$ADB shell "input keyevent HOME; sleep 2; am kill com.android.deskclock"; may_len
nap_san "Máy vừa lên, chưa bấm gì: app đã gán được nạp sẵn phía sau" com.android.deskclock co
$ADB shell am force-stop com.android.deskclock; may_len
nap_san "App bị buộc dừng: không tự nạp" com.android.deskclock khong
gan mode 1 -
$ADB shell "settings put global autokey_khoi_dong '$APP_CLOCK'"; may_len
nap_san "Phần phím chạy lại giữa chừng: không tự mở app của lúc máy lên" $CLOCK khong
$ADB shell settings delete global autokey_khoi_dong >/dev/null

[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong tình huống hỏng."; exit 1; }
