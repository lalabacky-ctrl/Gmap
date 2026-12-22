# AutoKey

Gán **nút vô lăng** trên đầu máy ECARX/Geely (IHU689G): bấm 1, 2 hoặc 3 lần để mở một ứng dụng,
mở/tắt camera 360, về màn hình chính, hoặc không làm gì. Dùng được hai nút **MODE** và **GELLY**.

**Chưa thử trên xe thật.** Mã đã build và chạy thử mô phỏng trên máy tính.

## Một file APK

`AutoKey.apk` là AutoKeyServer (app hệ thống nhận phím vô lăng của xe) đã vá trong
[coon-hub](https://github.com/g-e-n-v/coon-hub) (bản `2026111301`), sửa thêm:

- Phím MODE / GELLY được đếm số lần bấm rồi làm việc đã gán (thay vì gửi sang Coon).
- Thêm icon **AutoKey** để gán nút. Màn hình này chạy tiến trình riêng, có lỗi cũng không kéo theo
  phần xử lý phím.

Nút chưa gán gì thì xe xử lý y như cũ.

## Cài

1. Tab **Actions** → lần chạy "Build APK" mới nhất → tải mục **AutoKey** (cuối trang), rồi giải nén.
2. Cài `AutoKey.apk` đè lên AutoKeyServer (trình quản lý file, hoặc `adb install -r AutoKey.apk`).
3. **Khởi động lại đầu máy.**
4. Mở icon **AutoKey**. Dòng đầu phải là **ĐANG CHẠY**.
5. Bấm nút MODE trên vô lăng, dòng "Gần nhất" phải đổi theo. Rồi gán việc cho từng kiểu bấm.

Không thấy icon trên màn hình thì mở bằng máy tính:

```
adb shell am start -n com.flyme.auto.keyserver/vn.cockpit.keyhook.SettingsActivity
```

## Gỡ, quay về bản gốc

Gỡ bản cập nhật rồi khởi động lại đầu máy, xe dùng lại AutoKeyServer có sẵn:

```
adb uninstall com.flyme.auto.keyserver
```

Không có máy tính: thử vào Cài đặt → Ứng dụng → AutoKeyServer → Gỡ bản cập nhật.

## Lưu ý

- Bản vá dựa trên AutoKeyServer `26020313`. Đầu máy chạy bản khác (ví dụ `260107718`) thì cài xong
  phải thử lại **tất cả** nút vô lăng (âm lượng, chuyển bài, nghe gọi, giọng nói). Có nút lỗi thì gỡ ra.
- Nếu đang dùng **Coon**, Coon sẽ không nhận được MODE / GELLY nữa.
- Nếu Coon cài một bản AutoKeyServer mới hơn, nó ghi đè bản này và AutoKey mất.
- Đã gán bấm 2 hoặc 3 lần thì bấm 1 lần chậm hơn khoảng nửa giây, vì phải chờ lần bấm kế tiếp.
- Với nút đã gán, giữ lâu được tính như bấm 1 lần.
- Đang số lùi và camera 360 đang toàn màn hình thì không mở app khác.
- Phím không ăn: mở **Nhật ký** trong AutoKey, chép lại gửi để sửa.

## Mã nguồn

| Chỗ | Là gì |
| --- | --- |
| `patch.py` | Tải APK gốc, sửa 3 chỗ, thêm mã và màn hình, ký lại |
| `axml.py` | Thêm icon AutoKey vào manifest |
| `src/` | Đếm số lần bấm, làm việc đã gán, màn hình cài đặt |
| `stubs/` | Khai báo giả các lớp có sẵn trong AutoKeyServer, chỉ để biên dịch |

Build trên máy tính: `bash tools/tao-khoa-platform.sh tai`, rồi `python3 patch.py`
(cần JDK, Maven, Android SDK trong `ANDROID_HOME`).
