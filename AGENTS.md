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
