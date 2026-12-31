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

## E2E (tay/adb) — chép/chuyển giữa máy, clipboard (TMX-108)
- Máy A → máy B (2 máy khác cổng/khoá): chọn vài file + 1 thư mục → Sao chép → đổi sang máy B → "Dán vào đây": mở phiên "Truyền tệp" có tiến độ, đủ file/thư mục ở B, nguồn A còn nguyên.
- Cùng thao tác với Di chuyển: xong thì A mất file; cắt mạng một trong hai máy giữa chừng → báo lỗi trong phiên, file nguồn còn đủ.
- Trùng tên ở đích: hộp thoại giữ cả hai/đổi tên/ghi đè/bỏ qua; Huỷ thì không chép gì và clip còn.
- Thanh "📋 N mục · máy ˄ [Dán] ✕": chạm chữ mở sheet liệt kê (icon, tên, máy:thư mục); ✕ từng dòng bỏ mục, mục cuối bỏ thì thanh biến mất; "Xoá hết"; chạm ≥48dp, thử dark mode.
- Đang giữ clip: tạo thư mục, đổi tên, xem trước, xoá, sắp xếp/tìm, chuyển máy — thanh dán vẫn còn.
- Giữ lâu một thư mục khi có clip: menu "Dán vào đây"/"Chọn"; dán vào thư mục con không cần mở nó.
- Sao chép lần 2 thay clip (không cộng dồn). Desktop (màn ngoài) vẫn copy/paste được cùng clip.
- Clip chỉ mất khi phiên "Truyền tệp" thoát 0: cắt mạng giữa chừng (copy hoặc move) → clip còn, bấm Dán lại được. Ghi đè file trùng mà lỗi giữa chừng → file cũ ở đích còn nguyên, không còn `.<tên>.dterm-part`.
- Dán máy → điện thoại (copy) vào đúng thư mục đang duyệt; thử với máy macOS/busybox (không có `find -printf`) vẫn kiểm đủ. ✕ trên thanh có "Hoàn tác"; dán vào thư mục con báo "Đã dán vào X".

## E2E (tay/adb) — nút thông tin máy (TMX-109)
- Mở phiên SSH tới máy Linux: nút nổi `🌡 62°` hiện bên phải (không có nhiệt → `CPU 23%`); phiên local và Home không có nút.
- Màu chữ nút: xanh <70°, vàng 70–84°, đỏ ≥85° (chạy tải CPU để thử). Kéo nút → thả bám mép gần nhất, thoát/mở lại app vẫn đúng chỗ.
- Chạm nút: sheet CPU %/load, CPU/GPU °C, quạt, chế độ nguồn, RAM, disk, MB/s đĩa, ↑↓ mạng, top 5; số cập nhật ~3s; mục thiếu hiện "—". Có QKit (`$XDG_RUNTIME_DIR/qkit/status.json` mới <10s) → "Nguồn: QKit", GPU/quạt/nguồn có số; tắt QKit >10s → quay về /proc.
- Dừng poll: sang Home, đổi sang tab local, `exit` phiên SSH, tắt màn hình/ra nền → `ps` trên máy kia không còn `sh -c ... sysinfo` sau vài giây; mở lại thì chạy lại. Cắt mạng → nút "—", tự nối lại sau ~10s khi mạng về.
- Giữ lâu nút → ẩn cho máy đó (toast); máy khác vẫn hiện. Bật lại: menu ⋮ terminal → "Hiện nút thông tin máy".
- Probe: `res/raw/sysinfo_probe.sh` (sh, in `key=value`, kết thúc `end=1`); chạy thử `SYSINFO_ONCE=1 sh sysinfo_probe.sh`.
