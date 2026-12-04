# Thanh phím tắt extra keys (T-025, T-041)

Mở **MENU (⚙) → Edit extra keys** hoặc **Settings → Termux → Terminal I/O → Extra keys**.
Vuốt ngang trên thanh extra keys phía trên bàn phím để xem thêm phím. Vuốt tiếp
từ cuối thanh để chuyển sang trang nhập văn bản của terminal.

- Chọn **Add shortcut** để thêm phím vào hàng. Nhãn là tùy chọn.
- **Single key** gửi một phím như F1, Esc hoặc phím mũi tên. Dùng **Choose key**
  để xem danh sách tên phím.
- **Key sequence** gửi các phím theo thứ tự, phân cách bằng khoảng trắng.
  Ví dụ, `CTRL b %` gửi Ctrl+B rồi gửi `%`.
- **Text or command** gửi nguyên văn nội dung. Bật **Press Enter after sending**
  nếu muốn gửi thêm Enter.
- Chạm vào một phím để sửa nhãn hoặc thao tác, di chuyển sang trái/phải, hoặc
  xóa. Nhấn giữ và kéo phím lên một phím khác để đổi vị trí. Thả lên
  **Add shortcut** để chuyển phím vào cuối hàng đó.

**Save** áp dụng cấu hình và giữ phím MENU để có thể mở lại trình sửa. Cấu hình
T-025 được đọc tự động và chuyển sang định dạng mới khi lưu. Nếu chưa có cấu hình
trong ứng dụng, trình sửa bắt đầu từ `extra-keys` trong `termux.properties` hoặc
bố cục mặc định. **Reset to default** xóa cấu hình trong ứng dụng.

## Kiểm tra trên thiết bị

1. Cập nhật ứng dụng có bố cục T-025 rồi mở trình sửa. Kiểm tra phím và thứ tự cũ.
2. Thêm F1, tổ hợp `CTRL b %` và một lệnh văn bản. Kiểm tra lệnh với cả hai trạng thái của Enter.
3. Kéo đổi vị trí, đổi nhãn, xóa một phím rồi bấm **Save**.
4. Vuốt ngang trên thanh phím và vuốt dọc trong terminal. Mở lại ứng dụng để kiểm tra lưu cấu hình.
5. Kiểm tra lại MENU, danh sách SSH đã lưu, các phím Ctrl/Alt và font terminal.
