# AutoKey

Gán **nút vô lăng** trên đầu máy ECARX/Geely (IHU689G): bấm 1, 2 hoặc 3 lần để mở một ứng dụng,
mở/tắt camera 360, về màn hình chính, hoặc không làm gì. Dùng được hai nút **MODE** và **GELLY**.

**Chưa thử trên xe thật.** Mã đã build và chạy thử mô phỏng trên máy tính.

## Gồm hai file

AutoKeyServer là app hệ thống của xe, nhận mọi phím vô lăng. AutoKey không thay thế nó.

| File | Là gì |
| --- | --- |
| `AutoKey.apk` | App gán nút |
| `AutoKeyServer-va.apk` | AutoKeyServer đã vá trong [coon-hub](https://github.com/g-e-n-v/coon-hub) (bản `2026111301`), sửa thêm để gửi phím sang AutoKey |

Phần sửa thêm (`tools/autokeyserver`):

- Phím MODE / GELLY gửi sang AutoKey (thay vì sang Coon).
- Nhận lệnh từ AutoKey để mở camera 360, mở app, hoặc chạy lại việc mặc định của nút.

Nút chưa gán gì, hoặc không cài AutoKey, thì xe xử lý y như cũ.

## Cài

1. Tab **Actions** → lần chạy "Build APK" mới nhất → tải `AutoKeyServer-va` và `AutoKey` (cuối trang), rồi giải nén.
2. Cài `AutoKeyServer-va.apk` đè lên AutoKeyServer (trình quản lý file, hoặc `adb install -r AutoKeyServer-va.apk`).
3. **Khởi động lại đầu máy.**
4. Cài `AutoKey.apk`, mở app. Dòng đầu phải là **ĐÃ KẾT NỐI**.
5. Bấm nút MODE trên vô lăng, dòng "Phím gần nhất" phải đổi theo. Rồi gán việc cho từng kiểu bấm.

Đầu máy hay tắt app chạy nền thì cho AutoKey vào danh sách được chạy nền (whitelist pin).

## Gỡ, quay về bản gốc

Gỡ bản cập nhật của AutoKeyServer rồi khởi động lại đầu máy, xe dùng lại bản có sẵn:

```
adb uninstall com.flyme.auto.keyserver
```

Không có máy tính: thử vào Cài đặt → Ứng dụng → AutoKeyServer → Gỡ bản cập nhật.

## Lưu ý

- Bản vá dựa trên AutoKeyServer `26020313`. Đầu máy chạy bản khác (ví dụ `260107718`) thì cài xong
  phải thử lại **tất cả** nút vô lăng (âm lượng, chuyển bài, nghe gọi, giọng nói). Có nút lỗi thì gỡ ra.
- Nếu đang dùng **Coon**, Coon sẽ không nhận được MODE / GELLY nữa.
- Nếu Coon cài một bản AutoKeyServer mới hơn, nó ghi đè bản này và phần gán nút ngừng chạy.
- Đã gán bấm 2 hoặc 3 lần thì bấm 1 lần chậm hơn khoảng nửa giây, vì app chờ lần bấm kế tiếp.
- Với nút đã gán, giữ lâu được tính như bấm 1 lần.
- Đang số lùi và camera 360 đang toàn màn hình thì không mở app khác.
- Phím không ăn: mở **Nhật ký** trong app, chép các dòng `PHÍM:` gửi lại để sửa.
