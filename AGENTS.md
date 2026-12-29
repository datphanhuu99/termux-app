# Hướng dẫn cho agent (Codex, Claude, ...)

Build, test và cài đặt **chỉ qua Docker** — không cài Android SDK/Gradle trên máy host, không chạy `gradlew`/`gradle` trên host.

| Việc | Lệnh | Kết quả |
|---|---|---|
| Build APK debug | `/mnt/workspace/datphan/project/_docker/build.sh termux` (hoặc `docker compose run --rm builder debug`) | `output/debug/*.apk` + bản lưu ở `project/_out/termux/` |
| Build release | `docker compose run --rm builder release` | `output/release/*.apk` |
| Unit test | `docker/run-tests.sh [--tests '*X*']` | in `TOTAL tests=… failures=…`; HTML ở `output/test-report/` |
| Cài lên máy | `docker/install.sh` (adb, cài đè giữ dữ liệu) | |
| Đổi image builder | sửa `/mnt/workspace/datphan/project/_docker/builders/android/Dockerfile` rồi `_docker/build.sh images` | |

Quy ước:
- APK chỉ nằm ở `output/<variant>/`. Không chép APK ra `/tmp`, thư mục home hay đổi tên để test; cài thẳng từ `output/`.
- Source mount chỉ đọc; build diễn ra trong volume chung `build-work` (`/work/termux`); image `builder-android:latest` + volume `gradle-cache` dùng chung với project khác (xem `project/_docker/README.md`). Không tạo `app/build` trong repo.
- Test Robolectric lỗi "Failed to fetch maven artifact ...android-all-instrumented:<ver>" → thêm `<ver>:<sha1>` vào vòng tải jar trong `project/_docker/builders/android/Dockerfile` (mirror Aliyun, sha1 lấy từ repo1.maven.org) rồi `_docker/build.sh images`.
- Không chạy nhiều container builder cùng lúc (dùng chung `/work/termux`).

Chi tiết: `docs/docker-build.md`.

## Quy tắc cho code mình thêm (fork)

Code gốc upstream (termux-app) giữ nguyên style/cấu trúc, không format lại. Các quy tắc dưới chỉ áp cho phần fork thêm: Home, SSH/amux, duyệt tệp, phím phụ, QuickSessionSheet, màn hình ngoài/desktop, khoá app, gợi ý lệnh, clipboard… (xem `git log a69a8a9..` — `a69a8a9` là baseline upstream).

Cấu trúc:
- Một package cho mỗi tính năng: `com.termux.app.home`, `.ssh`, `.files`, `.remote`, `.display`, `.extrakeys`, `.clipboard`, `.lock`, `.suggest`, `.attachment`, `.terminal` (UI quanh TerminalView). Tính năng mới → package mới, không thả file vào `com.termux.app`.
- File ≤ ~400 dòng, method ≤ ~60 dòng. Vượt thì tách class theo trách nhiệm.
- `TermuxActivity` chỉ nối dây (tạo đối tượng, chuyển sự kiện vòng đời, delegate). Logic nghiệp vụ (dựng lệnh SSH, ghi lịch sử phiên, clipboard, cử chỉ, cầu nối desktop…) nằm ở class của tính năng.
- Không hardcode chuỗi/màu/kích thước hiển thị: dùng `strings.xml` (kèm `values-vi`), `colors.xml`, `dimens.xml`. Hằng số kỹ thuật (key prefs, ngưỡng dp) đặt tên `static final`.
- Xoá code chết, import và resource không dùng khi đụng tới.

Pin:
- Không giữ wakelock nếu không có đường release rõ ràng (release khi hết phiên/khi idle, có timeout).
- Không chạy timer/polling (`postDelayed` lặp, `Handler`, `Timer`) khi màn hình tắt hoặc app ở nền: dừng ở `onStop`, chạy lại ở `onStart`.
- Không vẽ lại (`invalidate`, render) khi dữ liệu không đổi; không vẽ khi view không hiển thị.
- Keepalive mạng (SSH `ServerAliveInterval`, ping) phải thích ứng trạng thái màn hình: tắt màn hình/nền → giãn chu kỳ.

Review:
- Commit nhỏ, mỗi commit một việc; message tiếng Việt, có mã task (vd `[TMX-80] refactor(clipboard): …`), không thêm Co-Authored-By.
- Refactor không đổi hành vi, tách riêng commit với sửa lỗi/tính năng.
- Trước khi push: build debug + unit test qua Docker (bảng trên).

## E2E (tay/adb) — đính kèm tệp (TMX-105)
- Đính kèm cùng một ảnh 2 lần liên tiếp (local và SSH), xoá đường dẫn đã dán rồi đính kèm lại: lần 2 phải thành công, đường dẫn mới được dán.
- Đang tải (ảnh lớn): bấm nhãn trạng thái → Huỷ: nhãn biến mất, toast "Đã huỷ", `~/attachments` local và `~/attachments/.*.part` remote không còn file dở; bấm ATTACH chọn lại ngay được.
- Đang tải mà bấm ATTACH: toast báo đang bận, không mở picker.
- Mở picker rồi quay lại không chọn gì: ATTACH lần sau vẫn mở picker.
- Cắt mạng giữa lúc tải SSH: tối đa ~2 phút nhãn chuyển sang "Upload failed" với chẩn đoán, ATTACH lại được.
