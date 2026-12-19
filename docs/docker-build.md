# Build APK bằng Docker

Image `builder-android:latest` và các volume cache dùng chung giữa các project trên máy này,
định nghĩa ở `/mnt/workspace/datphan/project/_docker` (xem README ở đó). `Dockerfile` trong repo
không còn được compose dùng (để tham khảo).

```bash
/mnt/workspace/datphan/project/_docker/build.sh termux [debug|release|test]   # cách ưu tiên
# hoặc, cùng image/volume:
docker compose run --rm builder debug
docker compose run --rm builder release
```

APK nằm trong `output/debug/` hoặc `output/release/`. Mặc định tạo APK universal
cho các kiến trúc được dự án hỗ trợ. Debug đã ký bằng test key có sẵn của dự án;
release chưa ký nếu chưa cấu hình keystore. Mỗi lần build thành công thay thế
APK cũ của cùng loại; nếu build lỗi, container trả mã lỗi và giữ output cũ.

Code được đọc lại mỗi lần chạy container. Sau khi sửa Java hoặc resource, chỉ
cần chạy lại lệnh `run`; sau khi sửa Dockerfile hoặc script cần chạy lại `build`.
Không chạy nhiều container builder đồng thời vì chúng dùng chung thư mục build.

## Ký release để cài trên điện thoại

Đặt keystore của bạn tại `.signing/release.jks`, sau đó:

```bash
mkdir -p .signing
cp .env.example .env
```

Nếu chưa có keystore, có thể tạo bằng JDK trên máy:

```bash
keytool -genkeypair -v -keystore .signing/release.jks \
  -alias termux -keyalg RSA -keysize 2048 -validity 10000
```

Điền `.env` (mật khẩu chứa `$` nên đặt trong dấu nháy đơn để Compose không nội suy):

```dotenv
RELEASE_KEYSTORE=/source/.signing/release.jks
RELEASE_KEY_ALIAS=termux
RELEASE_STORE_PASSWORD='your-store-password'
RELEASE_KEY_PASSWORD='your-key-password'
```

```bash
docker compose run --rm builder release
```

APK có hậu tố `-signed.apk`, đã kiểm tra chữ ký bằng `apksigner verify`.
Giữ an toàn keystore và mật khẩu để ký các bản cập nhật sau. Bản đang cài có
chữ ký khác (kể cả bản debug) sẽ không nhận cập nhật từ APK ký bằng key này.
`.env`, `.signing/`, và `output/` được bỏ qua bởi Git; keystore không được đưa
vào Docker image. Không chia sẻ kết quả `docker compose config` khi đã điền mật khẩu.

## Môi trường và cache

Image dùng JDK 17, Gradle 8.13, SDK 36, Build Tools 35.0.0 và NDK
29.0.14206865. Container gọi Gradle 8.13 trực tiếp để tương thích AGP 8.13.2;
wrapper 9.2.1 của source vẫn giữ nguyên. Khi thay SDK/NDK trong
`gradle.properties`, cập nhật Dockerfile tương ứng và build lại image.

Lần đầu cần Internet để tải image, SDK, dependency và bootstrap Termux, đồng
thời cần nhiều GB dung lượng trống. Cache Gradle và build nằm trong Docker volumes.
Linux amd64 là nền tảng build; máy ARM cần Docker có hỗ trợ giả lập amd64.

Trên Linux, nếu UID/GID khác 1000, đặt trong `.env` theo kết quả `id -u` và `id -g`
để APK có đúng chủ sở hữu. Nếu gặp `permission denied` tại Docker socket, cần
cấu hình quyền truy cập Docker cho tài khoản trên máy rồi chạy lại.

Xóa cache (lần build sau sẽ tải/build lại):

```bash
docker run --rm -v build-work:/work builder-android:latest rm -rf /work/termux
```
(volume `gradle-cache` dùng chung với project khác; chỉ xoá khi chấp nhận tải lại cho tất cả.)

Lệnh này giữ lại APK trong `output/`.

## Unit test

```bash
docker/run-tests.sh                      # = docker compose run --rm builder test
docker/run-tests.sh --tests '*Desktop*'  # chạy một phần
```

In tổng `TOTAL tests=… failures=…` và lỗi gom nhóm; báo cáo HTML ở `output/test-report/index.html`.
Luôn chạy với `--rerun-tasks` nên không bị "SUCCESS" giả do Gradle coi là up-to-date.
Jar `android-all-instrumented` của Robolectric được tải sẵn vào image (mirror Aliyun, kiểm tra sha1)
vì Maven Central hay trả 429; cần SDK mới thì thêm vào vòng tải trong `Dockerfile`.

## Cài lên điện thoại

```bash
docker/install.sh                        # máy adb đầu tiên
ANDROID_SERIAL=10.42.0.248:5555 docker/install.sh
```

## Quy ước nơi để APK

APK chỉ nằm ở `output/<variant>/`; không chép ra `/tmp` hay thư mục home, không build Gradle trên host.
Xem thêm `AGENTS.md`.
