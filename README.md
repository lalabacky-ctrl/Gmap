# AutoKey

Gán **nút vô lăng** trên đầu máy ECARX/Geely (IHU689G): bấm 1, 2, 3 lần hoặc giữ để mở một ứng dụng, về app trước,
mở/tắt camera 360, về màn hình chính, hoặc không làm gì. Dùng được ba nút **MODE**,
**GELLY** và **nút trò chuyện** (hình người nói, góc dưới cụm nút bên trái).

Nút **bài kế**, **bài trước**, **dừng / phát** điều khiển thẳng app đang phát như YouTube, Spotify.

Chọn được một app tự mở lúc máy lên. Có bản mới thì AutoKey tự tải, tự cài.

**Mới chạy trên một xe thật** (bản `2026122502`). Mỗi bản đều chạy thử trên máy ảo Android 9 với "xe giả".

**Chủ sở hữu và phát triển:** Tống Thanh Tâm + Lê Trung Lực. **Nhóm Zalo:** Hội chủ xe Coolray Geely Culy hội.
Trong app xem ở **Cài đặt** → **Thông tin**.

## Một file APK

`AutoKey.apk` là AutoKeyServer (app hệ thống nhận phím vô lăng của xe) đã vá trong
[coon-hub](https://github.com/g-e-n-v/coon-hub) (bản `2026111301`), sửa thêm:

- Phím MODE / GELLY / trò chuyện được đếm số lần bấm rồi làm việc đã gán. MODE và GELLY không gửi sang Coon nữa, nên
  không cần cài Coon.
- Nút nhạc gửi lệnh thẳng tới app cài thêm đang phát (thay vì chỉ gửi tới trung tâm nhạc của xe).
- Thêm icon **AutoKey** để gán nút. Màn hình này chạy tiến trình riêng, có lỗi cũng không kéo theo
  phần xử lý phím.
- Tự chạy ngầm lúc máy vừa lên và lúc vừa cài đè xong, không phải mở app.
- Mở app nhanh: bỏ hiệu ứng chuyển cảnh, và nạp sẵn các app đã gán ở phía sau (xem [Mở app nhanh](#mở-app-nhanh)).
- Tự mở một app đã chọn mỗi lần máy lên (xem [Lúc máy lên](#lúc-máy-lên)).
- Tự cập nhật từ kho này (xem [Tự cập nhật](#tự-cập-nhật)).

Nút chưa gán gì thì xe xử lý y như cũ. Các nút khác (âm lượng, nghe gọi) không bị đụng tới,
code giống hệt AutoKeyServer theo xe `26020313`.

## Nút nhạc

| Lúc bấm | Lệnh vào đâu |
| --- | --- |
| App cài thêm (YouTube, Spotify…) đang phát | App đó |
| Nhạc, đài, Bluetooth của xe đang phát | Xe, như cũ |
| Không cái nào đang phát | Cái phát sau cùng |
| Đang gọi điện, dùng CarPlay, chỉnh HUD | Xe, như cũ |

Giữ bài kế / bài trước thì tua, nếu app có tua. YouTube không có nên giữ nút không làm gì.

Muốn biết lệnh vào đâu, mở AutoKey, bấm **Cài đặt** → **Nhật ký**: `Nút bài kế → YouTube ReVanced`,
hoặc `Nút bài kế → để xe xử lý (lý do)`.

## Nút trò chuyện

Chạm ô **Nút trò chuyện** dưới hình vô lăng để gán, ví dụ bấm 1 lần thì mở app Claude. Gán được như hai nút kia: bấm 1, 2,
3 lần hoặc giữ.

- Chưa gán ô nào thì bấm vẫn gọi trợ lý của xe, giữ lâu vẫn gọi trợ lý của CarPlay / Android Auto như cũ.
- Muốn giữ lại trợ lý xe thì để trống ô **Bấm 1 lần** rồi gán app cho ô khác, hoặc gán ô **Giữ** là **Gọi trợ lý xe**.
- Đang gọi điện thì nút này để xe xử lý, không mở app.
- AutoKey chỉ mở app. Nói chuyện với app đó thì chạm nút micro của nó.
- **Chưa thử trên xe thật.** Máy ảo chỉ biết xe có nhận lệnh gọi trợ lý, không có trợ lý để nghe trả lời.

## Về app trước

**Cách 1: gán hẳn việc "Về app trước" cho một nút**, ví dụ giữ MODE. Đang ở app nào bấm cũng về app vừa xem trước đó, bấm
lần nữa thì quay lại, cứ thế qua lại giữa hai app. Màn hình chính không tính là app: nằm chen giữa thì bỏ qua, đang ở
màn hình chính mà bấm thì ra app xem gần nhất. Chỉ mới mở một app thì về màn hình chính. Camera 360 đang phủ lên thì bấm
là tắt camera, thấy lại app.

**Cách 2: bấm lại chính nút đã mở app**, không phải gán gì thêm. Ví dụ MODE gán YouTube: đang xem bản đồ, bấm MODE ra
YouTube, bấm MODE lần nữa là về lại bản đồ. YouTube mở từ màn hình chính thì bấm lại là về màn hình chính. Bấm 2, 3 lần
hay giữ nút cũng vậy, miễn nút đó gán một app.

- App vừa mở thì chờ 1 giây (app chưa chạy sẵn: 3 giây) rồi mới bấm lại được. Nhờ vậy lỡ tay bấm liền hai cái, hay thấy
  app lên chậm mà bấm thêm, thì nó không bật ngược lại.
- App đang thu nhỏ trên góc, đang chia đôi màn hình, hoặc bị camera 360 phủ lên thì bấm là mở app đó ra, không quay về.
- Đang xem camera 360 mà bấm mở app hay về màn hình chính thì camera tự tắt. Đang lùi xe thì camera giữ nguyên.

## Giữ nút

Ô **Giữ** là việc làm thêm khi giữ nút 0,7 giây, làm ngay lúc còn đang giữ. Nút nào có gán ô này thì **bấm 1 lần** phải
chờ nhả tay ra mới làm, vì lúc vừa nhấn xuống chưa biết là bấm hay giữ. Để trống thì bấm 1 lần vẫn ăn ngay như cũ.

## Lúc máy lên

Ô **Lúc máy lên** dưới vô lăng chọn một app tự mở, ví dụ bản đồ. Màn hình chính hiện vài giây thì app mở ra.

- Xe đỗ một lúc, đầu máy ngủ rồi thức dậy (ngủ từ 1 phút trở lên) thì cũng mở. Chỉ tắt rồi bật màn hình thì không.
  Máy ảo không ngủ được, nên riêng chỗ này mới kiểm tra bằng test trên máy tính.
- Đang số lùi hoặc đang xem camera 360 thì chờ xong mới mở. Bấm nút mở app khác trước thì thôi, không giành màn hình.
- Mỗi lần máy lên chỉ mở một lần. Vừa chọn app xong thì lần máy lên sau mới có tác dụng.

## Mở app nhanh

- Nút chỉ gán **bấm 1 lần**: app mở ngay lúc ngón tay vừa nhấn xuống.
- Có gán thêm bấm 2 hoặc 3 lần: bấm 1 lần phải chờ 0,3 giây xem có bấm tiếp không. Chỉnh ở **Cài đặt** → **Nhịp bấm**:
  muốn ăn nhanh hơn thì chọn **Rất nhanh** (0,2 giây), hay bị tính thiếu lần thì chọn chậm hơn.
- App hiện ra liền, không trượt như lúc bấm icon (Android 9 mất tới 0,6 giây cho đoạn trượt).
- Máy lên được chừng 20 giây thì các app đã gán được nạp sẵn, nằm chờ phía sau chứ không hiện lên, nên lần mở đầu
  tiên cũng đỡ chờ. App nặng như YouTube thì thấy rõ, app nhẹ thì gần như không khác. Vừa gán app nào thì app đó
  cũng được nạp sẵn luôn. App bị **Buộc dừng**, chưa mở lần nào, hoặc lúc máy đang thiếu bộ nhớ thì không nạp.
  Máy cần bộ nhớ thì vẫn dọn các app này như thường.

## Tự cập nhật

Mỗi lần máy lên, rồi cứ 6 tiếng một lần, AutoKey hỏi thư mục `apk/` trên nhánh `main` của kho này xem có bản mới không.
Có thì tải về để đó, **lần máy lên sau mới cài**, vì lúc cài nút vô lăng ngưng chừng 20 giây. Không phải bấm gì, các nút
đã gán còn nguyên.

- Muốn có liền thì đỗ xe, mở AutoKey, bấm **Có bản mới** ở góc trên bên phải → **Cài ngay**. Chưa thấy nút đó thì vào
  **Cài đặt** → **Cập nhật** để hỏi lại. Tắt tự cập nhật cũng ở đó.
- Đầu máy phải có mạng. Không có mạng, hoặc tắt máy lúc đang tải, thì lần sau tự tải lại.
- File phải đúng cỡ và đúng mã SHA-256 ghi trong `apk/phien-ban.json`, đúng khóa ký, thì mới được cài. Không cài được thì
  bản cũ vẫn chạy, lý do ghi trong **Nhật ký**.
- Bản `2026122402` trở về trước chưa có phần này, phải cài tay lên bản mới một lần.
- **Ai đẩy được lên nhánh `main` thì đổi được app trên xe**: khóa ký là khóa công khai của Android, không giữ cửa được.
  Giữ kỹ tài khoản GitHub, bật xác thực hai bước.

Phát hành bản mới: tăng `NEW_VERSION`, sửa `NEWS` trong `patch.py`, đẩy mã lên cho GitHub dựng, rồi chép `AutoKey.apk` và
`phien-ban.json` vừa dựng vào `apk/` trên `main`. Hai file phải đi chung.

## Cài

1. Tải [**AutoKey.apk**](apk/AutoKey.apk?raw=true) (bản `2026122901`, dưới 6 MB), chép vào USB.
2. Cài `AutoKey.apk` đè lên AutoKeyServer (trình quản lý file, hoặc `adb install -r AutoKey.apk`).
   Đừng gỡ bản cũ trước. Phần xử lý phím tự chạy lại, không cần khởi động lại đầu máy.
3. Bấm **Mở** ngay trên màn hình cài xong, hoặc mở icon **AutoKey**. Góc trên bên trái phải là **● Đang chạy từ …**.
4. Bấm nút MODE trên vô lăng, nút đó phải nháy sáng trên hình.
5. Chạm một ô, ví dụ **MODE · Bấm 2 lần**, rồi chạm app ở bên phải hoặc việc khác ở bên trái là xong.

Vẫn báo **Chưa chạy** thì khởi động lại đầu máy một lần.

Từ đó nó tự chạy ngầm mỗi lần máy lên, không hiện gì trên màn hình trừ app chọn ở ô **Lúc máy lên**. Muốn kiểm tra:
khởi động lại đầu máy, bấm nút trên vô lăng trước, rồi mở AutoKey xem giờ ở **● Đang chạy từ …** có đúng lúc máy lên
không. **Nhật ký** cũng có dòng `Bắt đầu chạy bản …, … giây sau khi bật máy`.

File trong thư mục `apk/` là bản GitHub dựng và đã chạy thử trên máy ảo. Bản dựng của từng lần sửa code nằm ở
tab **Actions** → lần chạy "Build APK" → mục **AutoKey** cuối trang.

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

- Bấm lố tay thì cái dư bị bỏ qua: nút gán tới 2 lần mà bấm liền 3, 4 cái thì vẫn chỉ tính là 2 lần.
- App đã gán mà bị gỡ khỏi máy: bấm nút thì hiện dòng báo, và ô đó thành chữ đỏ trong AutoKey.
- Bản vá dựa trên AutoKeyServer `26020313`. Đầu máy chạy bản khác (ví dụ `260107718`) thì cài xong
  phải thử lại **tất cả** nút vô lăng (âm lượng, chuyển bài, nghe gọi, giọng nói). Có nút lỗi thì gỡ ra.
- Nếu đang dùng **Coon**, Coon sẽ không nhận được MODE / GELLY nữa.
- Nếu Coon cài một bản AutoKeyServer mới hơn, nó ghi đè bản này và AutoKey mất.
- Chưa gán ô **Giữ** thì giữ lâu tính như bấm 1 lần. Riêng khi 1 lần đang để "như xe": giữ MODE từ 1,2 giây không làm gì,
  giống xe.
- App đã gán mà đổi icon (YouTube ReVanced có mục này) hay cập nhật bản mới thì nút vẫn mở được, không phải gán lại.
- Đang số lùi và camera 360 đang toàn màn hình thì không mở app khác.
- Phím không ăn: mở AutoKey, **Cài đặt** → **Nhật ký**, bấm thử vài lần rồi chụp màn hình gửi để sửa.

## Chạy thử trên máy ảo, phần mềm giả lập

Cài `AutoKey.apk` lên giả lập thì mở được màn hình gán nút, nhưng báo **Máy này không phải xe, nút không chạy**:
giả lập thiếu thư viện `android.car` và `com.ecarx.xui` của xe. AutoKeyServer gốc của xe thì sập luôn.

`test/may-ao/build.sh` ghép thêm một "xe giả" thành bản giả lập, icon tên **AutoKey giả lập**. Bản này có bảng nút
nổi trên mọi app: bấm GELLY, MODE, nút trò chuyện, nút nhạc bằng chuột như bấm nút thật. Kéo bảng để dời chỗ, bấm dấu trừ để thu gọn.
Camera 360 thì hiện một hình giả. Có bản mới thì nó chỉ báo, phải cài tay. **Chỉ dùng cho giả lập, đừng cài lên ô tô.**

Cài mới thì **mở AutoKey một lần**, từ đó bảng nút tự hiện mỗi lần giả lập khởi động. Android không cho app vừa cài,
chưa mở lần nào, tự chạy. Trên xe AutoKey là app hệ thống nên không bị luật này.

```
sdkmanager "emulator" "platform-tools" "system-images;android-28;default;x86_64"
avdmanager create avd -n hu9 -k "system-images;android-28;default;x86_64"
emulator -avd hu9 &
python3 patch.py
bash test/may-ao/build.sh AutoKey.apk AutoKey-gia-lap.apk keys/platform.p12
adb install -r AutoKey-gia-lap.apk
```

Giả lập phải dùng khóa platform của AOSP thì mới cài được. Mới thử trên Android 9, giống xe.

`mvn -f test/don-vi test` thử từng phần của mã trên máy tính, không cần máy ảo, chừng nửa phút. GitHub cũng chạy nó mỗi lần
đẩy mã lên.

Chấm tự động trên máy ảo: cài thêm hai app nhạc giả, một cái đóng vai YouTube (có hai icon để thử đổi icon), một cái đóng vai
app theo xe, rồi chạy kịch bản. `kich-ban.sh` thử MODE / GELLY / trò chuyện, cả lúc đang lùi xe. `kich-ban-nhac.sh` thử nút nhạc.
`kich-ban-man-hinh.sh` chạm từng ô, từng mục trên màn hình AutoKey như người dùng. `kich-ban-may-len.sh` khởi động lại máy ảo
để thử ô "Lúc máy lên":

```
adb root
adb shell am startservice -n com.flyme.auto.keyserver/.service.AutoKeyService
bash test/may-ao/app-nhac/build.sh app-nhac-gia keys/platform.p12
adb install -r app-nhac-gia/test.youtube.apk
adb install -r app-nhac-gia/com.flyme.auto.testmusic.apk
bash test/may-ao/kich-ban.sh
bash test/may-ao/kich-ban-nhac.sh
bash test/may-ao/kich-ban-man-hinh.sh
bash test/may-ao/kich-ban-may-len.sh
```

`kich-ban-cap-nhat.sh` thử tự cập nhật, với hai bản cũ / mới và một GitHub giả chạy trên máy tính: lúc suôn sẻ, và lúc mất mạng,
đứt giữa chừng, máy hết chỗ, giờ sai, file ký lạ. Máy ảo phải mở với `-writable-system`:

```
bash test/may-ao/cap-nhat/build.sh cap-nhat-gia keys/platform.p12
bash test/may-ao/kich-ban-cap-nhat.sh cap-nhat-gia
```

Máy không có KVM vẫn chạy được (chậm):
`ANDROID_I_WANT_MY_TCG=yes emulator -avd hu9 -accel off -no-window`.

## Mã nguồn

| Chỗ | Là gì |
| --- | --- |
| `apk/` | File APK để cài, và tờ khai `phien-ban.json` để app trên xe biết có bản mới |
| `patch.py` | Tải APK gốc, sửa chỗ nhận nút và chỗ gửi lệnh nhạc, thêm mã và màn hình, ký lại |
| `axml.py` | Thêm vào manifest màn hình AutoKey, chỗ nhận tin máy vừa lên, việc tự cập nhật |
| `arsc.py`, `icon/` | Đổi icon app sang icon AutoKey |
| `src/` | Đếm số lần bấm, làm việc đã gán, quay về app trước, tự mở app lúc máy lên, nạp sẵn app, chọn app cho nút nhạc, tự cập nhật, màn hình cài đặt |
| `assets/` | Ảnh vô lăng trên màn hình gán nút (lấy từ app Coon) |
| `stubs/` | Khai báo giả các lớp có sẵn trong AutoKeyServer, chỉ để biên dịch |
| `test/don-vi/` | Thử từng phần của mã: đếm bấm, mở app, nút nhạc, tự cập nhật, màn hình cài đặt |
| `test/may-ao/` | "Xe giả" có bảng nút trên màn hình, app nhạc giả, GitHub giả và kịch bản chạy thử trên máy ảo |

Build trên máy tính: `bash tools/tao-khoa-platform.sh tai`, rồi `python3 patch.py`
(cần JDK, Maven, Android SDK trong `ANDROID_HOME`).
