# Thử nhập tiếng Việt bằng Gboard

Bản sửa này thêm chế độ nhập thử nghiệm. Mặc định tắt.
Khi bật, terminal khai báo ô nhập văn bản để Gboard ghép dấu. App giữ bộ đệm
nhập gần nhất, đồng bộ các lần sửa dấu bằng Backspace và phần chữ thay đổi,
đồng thời hỗ trợ các lần chỉnh sửa theo batch của InputConnection. Cách này
cũng nhận được `replaceText` trên Android mới qua BaseInputConnection.

## Build và bật trên điện thoại

```bash
docker compose run --rm builder release
```

Cài APK đã ký trong `output/release/`. Dùng cùng keystore với bản đang cài để
cập nhật giữ dữ liệu. Nếu APK release chưa ký, xem [hướng dẫn ký](docker-build.md).
Không cần build lại Docker image cho thay đổi mã Java này.

Mở **Settings → Termux → Terminal I/O → Vietnamese / Gboard input (experimental)**
(tiếng Việt: **Nhập tiếng Việt / Gboard (thử nghiệm)**) và bật công tắc.
Quay lại terminal để thử gõ; app tự kết nối lại với Gboard, không cần sửa file
hay chạy `termux-reload-settings`.

Nếu đã bật bằng file từ bản trước, Settings sẽ hiển thị trạng thái đó. Sau khi
bạn bật/tắt bằng Settings, lựa chọn trong Settings được ưu tiên và được lưu qua
các lần mở app.

### Tùy chọn cấu hình bằng file

Nếu chưa chọn trong Settings, bạn vẫn có thể dùng file cấu hình:

```bash
mkdir -p ~/.termux
nano ~/.termux/termux.properties
```

Thêm hoặc sửa thành một dòng duy nhất:

```properties
enable-ime-text-editing = true
```

Chạy `termux-reload-settings`, ẩn rồi mở lại Gboard. Nếu chưa áp dụng, đóng và
mở lại app. Chế độ mới ưu tiên hơn `enforce-char-based-input`.

## Thử trên máy

1. Ở shell, chạy `cat` để gõ một dòng thử, tránh thực thi nhầm văn bản thành lệnh.
2. Gõ trực tiếp bằng Gboard Telex: `Tiếng Việt: ă â ê ô ơ ư đ, á à ả ã ạ`.
3. Kiểm tra chữ thay đổi dấu ngay khi gõ; bấm Space, thêm từ rồi Backspace.
4. Bấm Enter: dòng nhập phải giữ đúng dấu, không lặp lại từ vừa chốt. `cat`
   sẽ in lại dòng nên nhìn thấy hai dòng là bình thường. Bấm Ctrl+D trên dòng
   trống để thoát `cat`.
5. Thử Ctrl+C, Tab, phím mũi tên, dán clipboard, đổi phiên, ẩn/mở bàn phím và
   chuyển tiếng Anh/Việt. Chữ mới không được xóa hay sửa chữ từ ngữ cảnh trước.

Nếu lỗi, ghi lại Android phiên bản nào, Gboard Telex/VNI, chuỗi phím đã gõ,
kết quả mong đợi và kết quả thực tế. Không cần bật ghi log phím; bản sửa không
thêm ghi log nội dung nhập.

## Giới hạn và cách tắt

Đây là đồng bộ đầu vào, không phải bản sao trạng thái của shell. Ưu tiên thử ở
shell hoặc chương trình nhập dòng. Các chương trình xử lý từng phím như Vim ở
normal mode, trò chơi, hoặc ứng dụng tự quản lý con trỏ có thể không hiểu thao
tác xóa/ghi lại giống shell. Trước khi dùng các chương trình đó, tắt công tắc
trong **Settings → Termux → Terminal I/O**. Nếu chỉ cấu hình bằng file:

```properties
enable-ime-text-editing = false
```

Sau đó chạy lại `termux-reload-settings`. Khi tắt, app dùng đường nhập cũ.

Bộ đệm chỉ chứa chữ do IME vừa nhập, không đọc ngược nội dung màn hình. Nó
được bỏ khi gặp ký tự điều khiển/Enter, điều hướng, nhập ngoài IME, dán, mất
focus, đổi kết nối hoặc đổi phiên; giới hạn ngữ cảnh là 1024 UTF-16 code units.
Tiếng Việt dạng dấu kết hợp được chuẩn hóa NFC trước khi gửi vào PTY.

## Kiểm tra trong môi trường phát triển

- `ImeTextBufferTest`: thay dấu, thay giữa từ, xóa, Unicode ngoài BMP, NFC và
  reset ngữ cảnh; có thể chạy bằng JUnit 4 trên JVM mà không cần Android.
- `ImeTextInputConnectionTest`: kiểm tra commit, composing, delete/replace batch,
  Backspace, Enter, selection và đóng kết nối; dùng Robolectric trong module app.
- Chưa xác nhận luồng sự kiện Gboard thực tế trên điện thoại. Đây là phần cần
  kiểm thử sau khi cài APK.

Đã chạy trong phiên triển khai: 6 kiểm thử JUnit của bộ đệm đều qua; chuỗi sửa
dấu tạo ra kết quả `tiếng Việt` trong Bash thật qua PTY/readline; toàn bộ Java
của terminal-view và terminal-emulator biên dịch được với SDK Android 35 có sẵn
(dùng stub cho annotation và resource ID). Đây không phải build APK đầy đủ.
Chưa chạy bộ test Robolectric hoặc build Docker do không truy cập được Docker
socket và không tải được dependency qua mạng trong phiên làm việc.
