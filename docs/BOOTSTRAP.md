# Bootstrap cho DTerm (com.dterm.app)

Bootstrap chính thức của Termux được build cho prefix `/data/data/com.termux/files/usr`,
nên không dùng được cho app đổi package. DTerm phải tự build bootstrap từ source bằng
[termux-packages](https://github.com/termux/termux-packages) với `scripts/build-bootstraps.sh`.
(`generate-bootstraps.sh` tải deb prebuilt của com.termux nên KHÔNG dùng được.)

Bản hiện tại: chỉ aarch64, termux-packages commit `f652a35a`, gói chuẩn + `openssh`,
zip ~33 MB. Ở `app/bootstrap.properties` chỉ khai báo các arch đã có; gradle chỉ đóng gói
ABI tương ứng (abiFilters/splits), arch không khai báo thì không có trong APK.

## Cách build lại

```sh
cd /mnt/workspace/datphan/build-tmx94          # cần ~40 GB, /home không đủ chỗ
git clone https://github.com/termux/termux-packages.git && cd termux-packages
git checkout f652a35a54e709e2e24e7685f36ef17dc66cdab7   # hoặc mới hơn, rồi sửa patch nếu lệch
git apply <termux-app>/docs/bootstrap/termux-packages-dterm.patch
```

Patch (`docs/bootstrap/termux-packages-dterm.patch`) làm:
1. `scripts/properties.sh`: `TERMUX_APP__PACKAGE_NAME="com.dterm.app"`.
2. `packages/apt/build.sh`: `sources.list` trỏ `deb https://datphanhuu99.github.io/dterm-packages stable main`
   (repo Termux chính thức không dùng được với prefix này; repo DTerm hiện là placeholder).
3. `packages/termux-tools/build.sh`: export `TERMUX_APP_PACKAGE`/`TERMUX_BASE_DIR`/... trước configure.
   Nếu không, configure.ac của termux-tools mặc định `com.termux` (pkg, login, chsh... sẽ sai đường dẫn).
4. `scripts/run-docker.sh`: bỏ nạp AppArmor profile trên host (cần `sudo` có mật khẩu), container chạy
   `apparmor=unconfined`.
5. `scripts/build-bootstraps.sh`: nếu có `bootstrap-allow-<arch>.txt` thì chỉ giải nén gói trong danh sách.
   Mặc định script giải nén MỌI deb trong `output/`, gồm cả build-deps (python, perl, doxygen, tcl...) → zip 122 MB.

```sh
# 1. Build (lần đầu ~1 giờ với 12 CPU). Ảnh docker có thể đứt khi pull: pull riêng trước, thử lại.
docker pull ghcr.io/termux/package-builder
./scripts/run-docker.sh ./scripts/build-bootstraps.sh --architectures aarch64 --add openssh > ../build.log 2>&1

# 2. Danh sách gói runtime = closure Depends/Pre-Depends từ gói chuẩn + openssh
python3 -I <termux-app>/docs/bootstrap/closure.py output aarch64 \
  apt,bash,libbz2,command-not-found,coreutils,dash,diffutils,findutils,gawk,grep,gzip,less,procps,psmisc,sed,tar,termux-core,termux-exec,termux-keyring,termux-tools,util-linux,ed,debianutils,dos2unix,inetutils,lsof,nano,net-tools,patch,unzip,openssh \
  > bootstrap-allow-aarch64.txt

# 3. Đóng lại zip (không compile lại, gói đã build được bỏ qua)
./scripts/run-docker.sh ./scripts/build-bootstraps.sh --architectures aarch64 --add openssh > ../build2.log 2>&1

# 4. Bỏ share/man, share/doc, share/info (giữ include/) để zip < 40 MB
python3 -I <termux-app>/docs/bootstrap/trim.py bootstrap-aarch64.zip ../bootstrap-aarch64.zip
```

Arch khác: thay `aarch64` bằng `arm`/`i686`/`x86_64` ở cả 4 bước.

## Đưa vào app

```sh
cp ../bootstrap-aarch64.zip <termux-app>/app/src/main/cpp/          # *.zip bị .gitignore
cp ../bootstrap-aarch64.zip /mnt/workspace/datphan/project/_out/termux/bootstrap/
sha256sum ../bootstrap-aarch64.zip   # ghi vào app/bootstrap.properties: aarch64=<sha256>
/mnt/workspace/datphan/project/_docker/build.sh termux debug
```

Log build phải có `Using local DTerm bootstraps`. `Android.mk` khai báo các zip là
`LOCAL_ADDITIONAL_DEPENDENCIES`, vì `.incbin` không được make theo dõi (nếu thiếu, .so cũ trong cache vẫn được dùng).

## Kiểm tra

```sh
mkdir /tmp/bs && cd /tmp/bs && unzip -q bootstrap-aarch64.zip
cat etc/apt/sources.list                         # repo dterm-packages
strings bin/bash | grep /data/data/              # com.dterm.app
grep -rl --binary-files=text '/data/data/com\.termux' .
```

Lệnh cuối hiện còn 5 file, đều là comment hoặc giá trị mặc định `#ifndef` trong header
(termux.properties ví dụ, termux-auth.h, header termux-exec, ssh-agent/run, termux-exec-ld-preload-lib).

APK: `unzip -l <apk> | grep lib/` chỉ có `lib/arm64-v8a/`; `libtermux-bootstrap.so` chứa nguyên zip.

## Lưu ý

- Repo apt `https://datphanhuu99.github.io/dterm-packages` là placeholder: phải tự publish deb build từ
  cùng checkout thì `pkg install` mới chạy. Repo Termux chính thức KHÔNG dùng được (sai prefix).
- Man/info/doc đã bị bỏ khỏi bootstrap; `apt reinstall <gói>` để có lại.
- Đổi package name lần nữa: `./scripts/run-docker.sh ./clean.sh` hoặc thêm `-f`.
