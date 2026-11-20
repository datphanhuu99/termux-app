# Docker APK build

Thiết kế đã được người dùng duyệt: một service Compose `builder`, nhận `debug`
hoặc `release`, xuất APK tại `output/<variant>/`. Debug cài trực tiếp; release
chưa ký khi thiếu keystore, hoặc ký và xác minh bằng keystore riêng khi được cấu hình.

Source mount chỉ đọc và được đồng bộ vào volume build riêng. Cache Gradle lưu
qua các lần chạy. Mật khẩu ký lấy từ môi trường, không đưa vào image hoặc lệnh ký.
Build thất bại trả mã lỗi; chỉ xuất APK sau khi Gradle và bước ký thành công.
Kiểm tra gồm Compose config, Bash syntax và mô phỏng các nhánh script. Build APK
thật cần Docker daemon có thể truy cập cùng kết nối mạng để tải dependency.
