#!/bin/bash
# Khởi động lại máy ảo thật sự, chấm xem app chọn ở ô "Lúc máy lên" có tự mở không, và có mở lại lung tung không.
# Máy ảo đã cài bản xe giả. Mất chừng một phút, không có KVM thì vài phút.
ADB=$ANDROID_HOME/platform-tools/adb
APP=com.flyme.auto.keyserver; CLOCK=com.android.deskclock
hong=0
dang_o() { timeout 10 $ADB shell dumpsys activity activities 2>/dev/null | grep -m1 mResumedActivity; }
cham() { if [ "$2" = 0 ]; then echo "ĐẠT   $1"; else echo "HỎNG  $1 | đang ở: $(dang_o)"; hong=$((hong + 1)); fi; }

# Android gom cài đặt vài giây mới ghi xuống máy: khởi động lại liền là mất cái vừa đặt.
$ADB shell "settings delete global autokey_nhat_ky; settings put global autokey_khoi_dong app:$CLOCK/com.android.deskclock.DeskClock
  sleep 3; sync" >/dev/null
$ADB reboot; timeout 60 $ADB wait-for-disconnect
until [ "$(timeout 5 $ADB shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ]; do sleep 2; done
for _ in $(seq 1 90); do dang_o | grep -q $CLOCK && break; sleep 2; done
sleep 10 # màn hình chính lên trễ thì cũng đã lên
dang_o | grep -q $CLOCK; cham "Máy vừa lên: app đã chọn tự mở ra và còn nguyên đó" $?
$ADB shell settings get global autokey_nhat_ky | grep -q "Máy lên → Mở"; cham "Nhật ký ghi lại lúc tự mở" $?

$ADB root >/dev/null; sleep 3; $ADB wait-for-device
$ADB shell "input keyevent HOME; sleep 2; kill -9 \$(pidof $APP); sleep 2
  am startservice -n $APP/.service.AutoKeyService >/dev/null; sleep 15"
! dang_o | grep -q $CLOCK; cham "Phần phím sập rồi chạy lại: không mở app thêm lần nữa" $?
$ADB shell settings delete global autokey_khoi_dong >/dev/null
[ $hong = 0 ] && echo "Tất cả đều đạt." || { echo "$hong tình huống hỏng."; exit 1; }
