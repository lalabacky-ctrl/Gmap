#!/bin/bash
# Thử nút nhạc trên máy ảo đã cài bản xe giả và hai app của app-nhac/build.sh, tự chấm ĐẠT / HỎNG.
# Chấm theo lệnh mà app nhạc giả và trung tâm nhạc giả của xe nhận được: phải đúng lệnh và đúng một lần.
# Máy ảo chậm thì tăng thời gian chờ: CHO=5 bash test/may-ao/kich-ban-nhac.sh
CHO=${CHO:-3}
ADB=$ANDROID_HOME/platform-tools/adb
# Máy ảo có sẵn một tiến trình đọc nhật ký liên tục, nó làm "logcat -c" chừa lại 3 giây cuối nên chấm sai. Tắt nó đi.
$ADB shell "setprop ctl.stop goldfish-logcat" || echo "Chưa có quyền root: chạy adb root trước, không thì chấm có thể sai"
KE=1090650624; TRUOC=1090651136; DUNG=1090652160
APP=test.youtube; APPXE=com.flyme.auto.testmusic
hong=0

app() { # gói, việc (xem Player.java), thêm gì cho lệnh am
  $ADB shell "logcat -c; cmd activity start-service -n $1/test.nhac.Player -a $2 $3 >/dev/null
    n=0; until logcat -d -s AppNhac | grep -q 'trang thai' || [ \$n = 20 ]; do n=\$((n+1)); sleep 0.1; done"
}
xe() { # trạng thái trung tâm nhạc của xe: 1 phát, 0 dừng
  $ADB shell "cmd activity broadcast -a test.fakecar.NHAC --ei state $1 >/dev/null; sleep 0.4"
}
bam() { # tên, nút, giữ (ms), các lệnh phải nhận được theo thứ tự (rỗng: không ai nhận gì)
  local log nhan
  # Có người nhận lệnh thì chờ thêm một chút xem có ai nhận lần nữa không.
  log=$($ADB shell "logcat -c; cmd activity broadcast -a test.fakecar.KEY --ei prop $2 --ei clicks 1 --ei hold $3 >/dev/null
    sleep $(awk "BEGIN{print $3 / 1000}"); n=0
    until logcat -d -v raw -s AppNhac FakeCar | grep -q 'nhan.*[:h] ' || [ \$n = $((CHO * 5)) ]; do n=\$((n+1)); sleep 0.2; done
    sleep 0.7; logcat -d -v raw -s AppNhac FakeCar AndroidRuntime:E")
  nhan=$(sed -nE 's/^nhac xe nhan lenh ([0-9]+).*/xe \1/p; s/^[a-z.]+ nhan: (.*)/app \1/p' <<<"$log" | tr -d '\r')
  # Giữ nút thì lệnh tua lặp lại mỗi nửa giây: gộp lại. Bấm thường thì không gộp, hai lần là hỏng.
  if [ "$3" -gt 1200 ]; then nhan=$(uniq <<<"$nhan"); fi
  nhan=$(paste -sd, <<<"$nhan")
  if grep -q "FATAL EXCEPTION" <<<"$log"; then nhan+=" + APP SẬP"; fi
  if [ "$nhan" = "$4" ]; then echo "ĐẠT   $1"; else echo "HỎNG  $1 | cần: [$4] | nhận: [$nhan]"; hong=$((hong + 1)); fi
}
# Bắt đầu lại từ đầu: không app nào mở, xe vừa phát xong rồi dừng.
lai() { $ADB shell "cmd activity force-stop $APP; cmd activity force-stop $APPXE"; xe 1; xe 0; }

phan1() {
  lai
  bam "Không có app nào: bài kế để xe xử lý" $KE 80 "xe 10"
  bam "Không có app nào: bài trước để xe xử lý" $TRUOC 80 "xe 9"
  bam "Không có app nào: dừng / phát để xe xử lý" $DUNG 80 "xe 1"
  xe 0; app $APP phat
  bam "App đang phát: bài kế" $KE 80 "app bai ke"
  bam "App đang phát: bài trước" $TRUOC 80 "app bai truoc"
  bam "App đang phát: dừng" $DUNG 80 "app dung"
  bam "App vừa dừng: phát tiếp" $DUNG 80 "app phat"
  app $APP dung
  bam "App dừng bằng tay trên màn hình: phát tiếp" $DUNG 80 "app phat"
  app $APP khong
  bam "App đang đổi bài, báo không phát gì: vẫn chuyển bài" $KE 80 "app bai ke"
  app $APP phat
  bam "Giữ nút bài kế, app không có tua: không ai nhận" $KE 2200 ""
  app $APP phat "--el lenh 118"
  bam "Giữ nút bài kế, app có tua: app tua" $KE 2200 "app tua toi"
  app $APP phat "--el lenh 6"
  bam "App không báo có bài kế: gửi phím như tai nghe" $KE 80 "app phim 87"
}
phan2() {
  lai; app $APP phat; app $APP dung; xe 1
  bam "Xe đang phát, app dừng từ trước: bài kế cho xe" $KE 80 "xe 10"
  bam "Giữ nút bài kế khi xe đang phát: xe tua" $KE 2200 "xe 4"
  bam "Xe đang phát: dừng xe" $DUNG 80 "xe 0"
  bam "Bấm lại: xe phát tiếp, không bật app" $DUNG 80 "xe 1"
  sleep 3; xe 0
  bam "Dừng xe bằng tay trên màn hình, bấm nút: xe phát tiếp" $DUNG 80 "xe 1"
  xe 0; app $APP phat
  bam "Mở lại app: bài kế cho app" $KE 80 "app bai ke"
  app $APPXE phat
  bam "App nhạc theo xe đang phát: để xe xử lý" $KE 80 "xe 10"
}
phan3() {
  lai; app $APP phat; app $APP het; sleep 2.5
  bam "Vừa hết video: bài kế cho app" $KE 80 "app bai ke"
  lai; app $APP phat; app $APP khong
  bam "App mở mà không phát gì: để xe xử lý" $KE 80 "xe 10"
  lai; app $APP phat; app $APP dung; app $APPXE giong; sleep 2.5
  bam "Đang chỉ đường, bấm phát: app phát tiếp" $DUNG 80 "app phat"
  lai; app $APP phat; app $APP dung; app $APPXE tieng; sleep 2.5
  bam "App theo xe đang phát tiếng: để xe xử lý" $KE 80 "xe 10"
  lai; app $APP phat
  bam "App đang phát: bài kế" $KE 80 "app bai ke"
  app $APP an
  bam "App tắt phiên nhạc trong lúc đổi bài: lệnh vẫn tới app" $KE 80 "app phim 87,app bai ke"
  sleep 4
  bam "Đóng app rồi: để xe xử lý" $KE 80 "xe 10"
}
phan4() { # cuộc gọi giả của máy ảo
  lai; app $APP phat
  $ADB emu gsm call 5550100 >/dev/null; sleep 3; $ADB emu gsm accept 5550100 >/dev/null; sleep 2; app $APP phat
  bam "Đang gọi điện: bài kế không vào app" $KE 80 ""
  bam "Đang gọi điện: dừng / phát không vào app" $DUNG 80 ""
  $ADB emu gsm cancel 5550100 >/dev/null; sleep 2; app $APP phat
  bam "Gọi xong: bài kế lại vào app" $KE 80 "app bai ke"
}

for p in ${@:-1 2 3 4}; do phan$p; done
$ADB shell "cmd activity force-stop $APP; cmd activity force-stop $APPXE"
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong tình huống hỏng."; exit 1; }
