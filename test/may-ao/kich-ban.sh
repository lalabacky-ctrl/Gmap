#!/bin/bash
# Chạy các tình huống bấm nút trên máy ảo đã cài bản xe giả, in ra app đang hiện và việc đã làm.
ADB=$ANDROID_HOME/platform-tools/adb
MODE=1090719744; GELLY=1090719232
set_key() { if [ "$3" = - ]; then $ADB shell settings delete global autokey_$1_$2 >/dev/null; else $ADB shell "settings put global autokey_$1_$2 '$3'"; fi; }
top() { $ADB shell dumpsys activity activities | grep -m1 mResumedActivity | grep -oE "u0 [^ ]+" | cut -c4-; }
case_() { # tên, prop, clicks, hold, gap
  $ADB shell am start -W -a android.settings.SETTINGS >/dev/null 2>&1; sleep 3
  $ADB logcat -c
  echo "### $1   (đang ở: $(top))"
  $ADB shell am broadcast -a test.fakecar.KEY --ei prop $2 --ei clicks $3 --ei hold $4 --ei gap $5 >/dev/null
  sleep 14
  echo "    sau đó ở: $(top)"
  $ADB logcat -d -v time | grep -E "I/AutoKey|W/AutoKey|短按事件|dispose HomeKeyHandler|controlAVM|FATAL|ANR in" \
    | sed -E 's/^[0-9-]+ [0-9:]+\.([0-9]+) ./    /; s/\( *[0-9]+\)//; s/ ;\[ Thread.*//' | cut -c1-150
}
APP_CALC="app:com.android.calculator2/com.android.calculator2.Calculator"
APP_CLOCK="app:com.android.deskclock/com.android.deskclock.DeskClock"
for k in mode home; do for n in 1 2 3; do set_key $k $n -; done; done

case_ "1. GELLY chưa gán gì, bấm 1 lần (phải về màn hình chính như xe)" $GELLY 1 80 120
set_key mode 2 cam360
case_ "2. MODE đã gán 2 lần=camera, bấm 1 lần (phải đổi nguồn âm như xe)" $MODE 1 80 120
case_ "3. MODE bấm 2 lần (phải gọi camera 360, không đổi nguồn)" $MODE 2 80 120
case_ "4. MODE bấm 2 lần CHẬM, cách 1.2s (phải tính là 2 lần bấm đơn)" $MODE 2 80 1200
case_ "5. MODE giữ lâu 1.5s (không làm gì, giống xe)" $MODE 1 1500 120
set_key home 2 $APP_CLOCK; set_key home 3 $APP_CALC
case_ "6. GELLY bấm 3 lần (phải mở Máy tính)" $GELLY 3 80 120
case_ "7. GELLY bấm 2 lần (phải mở Đồng hồ)" $GELLY 2 80 120
case_ "8. GELLY bấm 1 lần (phải về màn hình chính)" $GELLY 1 80 120
set_key mode 1 $APP_CALC; set_key mode 2 -
case_ "9. MODE chỉ gán bấm 1 lần=Máy tính (mở ngay)" $MODE 1 80 120
