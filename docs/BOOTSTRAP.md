# Bootstrap cho DTerm (com.dterm.app)

Bootstrap chính thức của Termux được build cho prefix `/data/data/com.termux/files/usr`,
nên không dùng được cho app đổi package. DTerm phải tự build bootstrap từ source bằng
[termux-packages](https://github.com/termux/termux-packages) với `scripts/build-bootstraps.sh`.
(`generate-bootstraps.sh` tải deb prebuilt của com.termux nên KHÔNG dùng được.)

## Cách build lại

```sh
cd /mnt/workspace/datphan/build-tmx94   # cần ~20-40 GB, /home không đủ chỗ
git clone --depth 1 https://github.com/termux/termux-packages.git
cd termux-packages

# 1. Đổi package name
sed -i 's/^TERMUX_APP__PACKAGE_NAME="com.termux"/TERMUX_APP__PACKAGE_NAME="com.dterm.app"/' scripts/properties.sh

# 2. sources.list của apt trỏ về repo riêng (repo Termux chính thức không dùng được với prefix này)
#    sửa termux_step_post_make_install() trong packages/apt/build.sh thành:
#      echo "deb https://datphanhuu99.github.io/dterm-packages stable main"

# 3. Máy không có sudo không cần mật khẩu: bỏ nạp AppArmor profile trên host
#    (run-docker.sh gọi `sudo apparmor_parser`). Thêm dòng trước load_apparmor_profile():
#      APPARMOR_PARSER=""
#    và đổi `--security-opt apparmor=_custom-termux-package-builder-$CONTAINER_NAME`
#    thành `--security-opt apparmor=unconfined`.

# 4. Build (chạy hàng giờ)
./scripts/run-docker.sh ./scripts/build-bootstraps.sh --architectures aarch64 --add openssh > ../build-aarch64.log 2>&1
./scripts/run-docker.sh ./scripts/build-bootstraps.sh --architectures arm --add openssh > ../build-arm.log 2>&1
```

Kết quả: `termux-packages/bootstrap-<arch>.zip`. Chép vào `app/src/main/cpp/bootstrap-<arch>.zip`
(file zip bị `.gitignore`, không commit) và bản lưu ở `/mnt/workspace/datphan/project/_out/termux/bootstrap/`
kèm `SHA256SUMS`.

## Kiểm tra

```sh
mkdir /tmp/bs && cd /tmp/bs && unzip -q bootstrap-aarch64.zip
cat etc/apt/sources.list                       # phải là repo dterm-packages
strings bin/bash | grep /data/data/            # phải là com.dterm.app
grep -rl --binary-files=text /data/data/com.termux . | head   # phải rỗng
```

## Lưu ý

- Repo apt `https://datphanhuu99.github.io/dterm-packages` hiện là placeholder: phải tự publish
  các deb build từ cùng checkout termux-packages thì `pkg install` mới chạy.
- Đổi package name lần nữa: `./scripts/run-docker.sh ./clean.sh` hoặc thêm `-f`.
