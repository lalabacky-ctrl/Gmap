#!/bin/bash
# Chạm từng ô, từng mục trên màn hình AutoKey như người dùng, rồi bấm nút xem có chạy đúng cái vừa chọn không.
# Máy ảo phải cài bản xe giả, đã adb root. Dùng: kich-ban-man-hinh.sh
ADB=$ANDROID_HOME/platform-tools/adb
APP=com.flyme.auto.keyserver; MAN_HINH=$APP/vn.cockpit.keyhook.SettingsActivity
MODE=1090719744; GELLY=1090719232; NOI=1090651392 # NOI là nút trò chuyện
CALC=com.android.calculator2/com.android.calculator2.Calculator; CLOCK=com.android.deskclock/com.android.deskclock.DeskClock
hong=0
cham() { if [ "$2" = 0 ]; then echo "ĐẠT   $1"; else echo "HỎNG  $1 | $3"; hong=$((hong + 1)); fi; }

# Dựng Tay.java, chạy sẵn trong máy ảo, nói chuyện với nó qua đường ống.
TAM=$(mktemp -d); JAR=$ANDROID_HOME/platforms/android-34/android.jar
trap 'kill $TAY_PID 2>/dev/null; rm -rf "$TAM"; $ADB shell rm -f /data/local/tmp/tay.jar' EXIT
javac -nowarn -encoding utf-8 -source 8 -target 8 -cp "$JAR" -d "$TAM" "$(dirname "$0")/Tay.java" 2>/dev/null \
  && "$ANDROID_HOME/build-tools/34.0.0/d8" --min-api 28 --lib "$JAR" --output "$TAM/tay.jar" "$TAM"/*.class 2>/dev/null \
  && $ADB push -q "$TAM/tay.jar" /data/local/tmp/tay.jar || { echo "Không dựng được Tay.java"; exit 1; }
coproc TAY { $ADB shell "CLASSPATH=/system/framework/uiautomator.jar:/data/local/tmp/tay.jar exec app_process /system/bin Tay"; }
read -r -t 60 dong <&"${TAY[0]}"; [ "$dong" = "san sang" ] || { echo "Tay.java không chạy được: $dong"; exit 1; }
hoi() { local dong=; echo "$1|$2|$3" >&"${TAY[1]}"; read -r -t 60 dong <&"${TAY[0]}"; [ "$dong" = co ]; }
thay() { hoi thay 1 "$1"; }        # chữ (mẫu) phải hiện trên màn hình
an() { hoi cham "${2:-1}" "$1"; }  # chạm vào chữ này, cái thứ mấy
an_lai() { hoi lai; }              # chạm lại chỗ vừa rồi
gia_tri() { $ADB shell settings get global "autokey_$1"; }
dang_o() { $ADB shell dumpsys activity activities | grep -m1 mResumedActivity; }
bam() { # nút, số lần, giữ (ms)
  $ADB shell "cmd activity broadcast -a test.fakecar.KEY --ei prop $1 --ei clicks $2 --ei hold ${3:-80} --ei gap 120 >/dev/null"
}
sap() { $ADB shell logcat -d -v brief | grep -E "FATAL EXCEPTION|ANR in com.flyme"; }
chon() { # tên ô, cột (1 GELLY, 2 MODE), tựa hộp, chữ để chạm trong hộp, tên cài đặt, giá trị phải thành, chữ phải hiện trên thẻ
  an "$1" "$2" && thay "$3" && an "$4" && thay "Cài đặt" && thay "$7" && [ "$(gia_tri "$5")" = "$6" ]
  cham "$3: chọn $4" $? "giá trị: $(gia_tri "$5")"
}

$ADB shell "for k in mode home voice; do for n in 1 2 3 giu; do settings delete global autokey_\${k}_\$n; done; done >/dev/null
  settings delete global autokey_khoi_dong >/dev/null; settings delete global autokey_thoi_gian_cho >/dev/null; settings delete global autokey_nhat_ky >/dev/null
  input keyevent HOME; sleep 1; kill -9 \$(pidof $APP:autokey) 2>/dev/null; sleep 1; am start -W -n $MAN_HINH >/dev/null; logcat -c"
thay "●  Đang chạy từ [0-9:]+"; cham "Mở AutoKey: báo phần phím đang chạy" $?
thay "Bấm thử nút trên vô lăng để kiểm tra"; cham "Chưa bấm gì: nhắc bấm thử" $?

chon "Bấm 1 lần.*" 1 "Nút GELLY  ·  bấm 1 lần" "Về app trước" home_1 app_truoc "Về app trước"
chon "Bấm 2 lần" 1 "Nút GELLY  ·  bấm 2 lần" "Mở / tắt camera 360" home_2 cam360 "Mở / tắt camera 360"
chon "Bấm 3 lần" 1 "Nút GELLY  ·  bấm 3 lần" "Clock" home_3 "app:$CLOCK" "Mở Clock"
chon "Giữ nút" 1 "Nút GELLY  ·  giữ nút" "Về màn hình chính" home_giu mac_dinh "Về màn hình chính"
chon "Bấm 1 lần.*" 2 "Nút MODE  ·  bấm 1 lần" "Calculator" mode_1 "app:$CALC" "Mở Calculator"
chon "Bấm 2 lần" 2 "Nút MODE  ·  bấm 2 lần" "Về màn hình chính" mode_2 man_hinh_chinh "Về màn hình chính"
chon "Bấm 3 lần" 2 "Nút MODE  ·  bấm 3 lần" "Đổi nguồn nhạc" mode_3 mac_dinh "Đổi nguồn nhạc"
chon "Giữ nút" 2 "Nút MODE  ·  giữ nút" "Mở / tắt camera 360" mode_giu cam360 "Mở / tắt camera 360"
chon "Lúc máy lên" 1 "Lúc máy lên" "Clock" khoi_dong "app:$CLOCK" "Mở Clock"

thay "Nút trò chuyện  ·  như xe" && thay "Gọi trợ lý xe"; cham "Ô nút trò chuyện lúc chưa gán: như xe" $?
an "Nút trò chuyện.*" && thay "Bấm 1 lần  ·  như xe" && thay "Giữ nút"; cham "Chạm ô nút trò chuyện: hiện đủ bốn ô" $?
chon_noi() { # tên ô, tựa hộp, chữ để chạm, tên cài đặt, giá trị phải thành, chữ phải hiện
  an "$1" && thay "Nút trò chuyện  ·  $2" && an "$3" && thay "Bấm 3 lần" && thay "$6" && [ "$(gia_tri "$4")" = "$5" ]
  cham "Nút trò chuyện  ·  $2: chọn $3" $? "giá trị: $(gia_tri "$4")"
}
chon_noi "Bấm 1 lần.*" "bấm 1 lần" "Calculator" voice_1 "app:$CALC" "Mở Calculator"
chon_noi "Bấm 2 lần" "bấm 2 lần" "Về app trước" voice_2 app_truoc "Về app trước"
chon_noi "Bấm 3 lần" "bấm 3 lần" "Mở / tắt camera 360" voice_3 cam360 "Mở / tắt camera 360"
chon_noi "Giữ nút" "giữ nút" "Gọi trợ lý xe" voice_giu mac_dinh "Gọi trợ lý xe"
an "Đóng" && thay "Nút trò chuyện  ·  bấm 1 lần, và 3 ô nữa" && thay "Mở Calculator"
cham "Đóng hộp: ô ngoài hiện việc đã gán và còn mấy ô nữa" $?

thu() { # tên, nút, số lần, giữ, app phải hiện, dòng "Gần nhất" phải có
  $ADB shell "am start -W -n $MAN_HINH >/dev/null; sleep 1"; bam "$2" "$3" "$4"; sleep 5
  local o; o=$(dang_o); [[ $o == *$5* ]]; cham "$1" $? "đang ở ${o##*u0 }"
  $ADB shell am start -W -n $MAN_HINH >/dev/null; thay "Gần nhất  .*$6"; cham "   và ghi đúng việc vừa làm" $? "nhật ký: $(gia_tri nhat_ky | tail -2 | head -1)"
}
thu "Bấm thử nút: MODE 1 lần ra Máy tính" $MODE 1 80 calculator2 "Nút MODE bấm 1 lần → Mở Calculator"
thu "Bấm thử nút: GELLY 3 lần ra Đồng hồ" $GELLY 3 80 deskclock "Nút GELLY bấm 3 lần → Mở Clock"
thu "Bấm thử nút: MODE 2 lần về màn hình chính" $MODE 2 80 launcher3 "Nút MODE bấm 2 lần → Về màn hình chính"
thu "Bấm thử nút: GELLY giữ về màn hình chính" $GELLY 1 1000 launcher3 "Nút GELLY giữ → Như xe"
thu "Bấm thử nút: trò chuyện 1 lần ra Máy tính" $NOI 1 80 calculator2 "Nút trò chuyện bấm 1 lần → Mở Calculator"

chon "Bấm 1 lần.*" 1 "Nút GELLY  ·  bấm 1 lần" "Về màn hình chính .như xe." home_1 mac_dinh "Bấm 1 lần  ·  như xe"
chon "Bấm 1 lần.*" 2 "Nút MODE  ·  bấm 1 lần" "Không làm gì" mode_1 khong "Không làm gì"
chon "Bấm 2 lần" 2 "Nút MODE  ·  bấm 2 lần" "Không gán" mode_2 khong "Chưa gán"
chon "Lúc máy lên" 1 "Lúc máy lên" "Không mở gì" khoi_dong khong "Không mở gì"

an "Bấm 3 lần" 1 && thay "Nút GELLY  ·  bấm 3 lần" && an "Đóng" && thay "Cài đặt" && [ "$(gia_tri home_3)" = "app:$CLOCK" ]
cham "Mở hộp chọn rồi bấm Đóng: không đổi gì" $? "giá trị: $(gia_tri home_3)"
an "Bấm 3 lần" 1 && thay "Nút GELLY  ·  bấm 3 lần" && $ADB shell input keyevent BACK && thay "Cài đặt" && [ "$(gia_tri home_3)" = "app:$CLOCK" ] \
  && [[ $(dang_o) == *SettingsActivity* ]]
cham "Mở hộp chọn rồi bấm phím quay lại: chỉ đóng hộp" $? "giá trị: $(gia_tri home_3), $(dang_o)"

an "Cài đặt" && thay "Nhịp bấm"; cham "Mở Cài đặt" $?
for n in "Rất nhanh 200" "Vừa 400" "Chậm 500" "Rất chậm 700" "Nhanh 300"; do
  ten=${n% *}; ms=${n##* }
  an "Nhịp bấm" && an "$ten  ·  chờ 0,${ms%00} giây" && thay "$ten  ›" && [ "$(gia_tri thoi_gian_cho)" = "$ms" ]
  cham "Nhịp bấm: chọn $ten" $? "giá trị: $(gia_tri thoi_gian_cho)"
done
! sap; cham "Tới đây chưa sập, chưa treo lần nào" $?
$ADB shell logcat -c; an "Thử mở / tắt camera 360"; sleep 1; an_lai; sleep 1 # camera phủ kín, chữ nằm dưới
[ "$($ADB shell logcat -d -v brief -s FakeCar | grep -oE 'camera 360 (mo|tat)' | tr '\n' ' ')" = "camera 360 mo camera 360 tat " ]
cham "Thử mở / tắt camera 360: mở rồi tắt" $? "$($ADB shell logcat -d -v brief -s FakeCar | tail -2)"
an "Nhật ký" && thay "Bấm nút trên vô lăng là hiện thêm ngay ở đây."; cham "Mở Nhật ký" $?
bam $MODE 3; thay ".*Nút MODE bấm 3 lần → Như xe.*Nút MODE nhấn.*"; cham "Đang xem nhật ký mà bấm nút: hiện thêm ngay, có cả lúc nhấn nhả" $?
an "Đóng" && an "Cài đặt" && an "Thông tin" && thay "Tống Thanh Tâm . Lê Trung Lực" && thay "Hội chủ xe Coolray Geely Culy hội"
cham "Mở Thông tin: có tên chủ sở hữu và nhóm Zalo" $?
an "Đóng" && an "Cài đặt" && an "Cập nhật" && thay "Đang chạy bản [0-9]+.*|Có bản mới [0-9]+|Không hỏi được GitHub.*"
cham "Mở Cập nhật: có bản đang chạy, bản mới hoặc lý do chưa hỏi được" $?
an "Đóng" && thay "Nút GELLY"; cham "Đóng hộp Cập nhật" $?
! sap; cham "Hết bài vẫn không sập, không treo" $?

$ADB shell "for k in mode home voice; do for n in 1 2 3 giu; do settings delete global autokey_\${k}_\$n; done; done >/dev/null"
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong chỗ hỏng."; exit 1; }
