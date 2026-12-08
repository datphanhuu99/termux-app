# Hướng dẫn cho agent (Codex, Claude, ...)

Build, test và cài đặt **chỉ qua Docker** — không cài Android SDK/Gradle trên máy host, không chạy `gradlew`/`gradle` trên host.

| Việc | Lệnh | Kết quả |
|---|---|---|
| Build APK debug | `docker compose run --rm builder debug` | `output/debug/*.apk` |
| Build release | `docker compose run --rm builder release` | `output/release/*.apk` |
| Unit test | `docker/run-tests.sh [--tests '*X*']` | in `TOTAL tests=… failures=…`; HTML ở `output/test-report/` |
| Cài lên máy | `docker/install.sh` (adb, cài đè giữ dữ liệu) | |
| Đổi Dockerfile/script | `docker compose build builder` | |

Quy ước:
- APK chỉ nằm ở `output/<variant>/`. Không chép APK ra `/tmp`, thư mục home hay đổi tên để test; cài thẳng từ `output/`.
- Source mount chỉ đọc; build diễn ra trong volume `build-cache` (`/build`). Không tạo `app/build` trong repo.
- Test Robolectric lỗi "Failed to fetch maven artifact ...android-all-instrumented:<ver>" → thêm `<ver>:<sha1>` vào vòng tải jar trong `Dockerfile` (mirror Aliyun, sha1 lấy từ repo1.maven.org) rồi `docker compose build builder`.
- Không chạy nhiều container builder cùng lúc (dùng chung `/build`).

Chi tiết: `docs/docker-build.md`.
