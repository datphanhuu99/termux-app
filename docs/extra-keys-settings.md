# Cài đặt extra keys (T-025)

Mở **MENU (⚙) → Edit extra keys**, hoặc **Settings → Termux → Terminal I/O → Extra keys**.
Chạm phím để thay, di chuyển hoặc xóa; dùng **+** để thêm phím và **Add row**
để thêm hàng (tối đa bốn hàng). **Save** lưu cấu hình vào SharedPreferences và
áp dụng khi trở lại terminal. Phím MENU được giữ tự động để luôn mở được menu.
Cấu hình đã lưu ưu tiên hơn `extra-keys` trong `termux.properties`.

**Reset to default** xóa cấu hình trong ứng dụng và trở lại terminal, sử dụng
`termux.properties` (hoặc mặc định nếu chưa cấu hình). Back rời màn hình mà không
lưu. Xoay màn hình giữ bản đang sửa nhưng chưa lưu.

## Kiểm tra trên thiết bị

1. Thêm F1 và PGUP, xóa một phím khác, đổi thứ tự, rồi Save.
2. Kiểm tra thanh phím cập nhật ngay và các phím gửi đúng thao tác.
3. Force stop ứng dụng rồi mở lại: cấu hình đã lưu phải còn nguyên.
4. Mở lại trình sửa, thêm hàng rồi xoay màn hình: hàng mới phải còn.
5. Back khi chưa Save: thanh phím vẫn dùng cấu hình cũ.
6. Reset: thanh phím trở về cấu hình từ file/mặc định; mở lại ứng dụng vẫn vậy.
7. Xóa hết phím rồi Save: MENU vẫn có để mở lại trình sửa.

Build bằng `docker compose run --rm builder debug` theo `docs/docker-build.md`.
Unit test Android chạy trong cùng Docker builder, sau khi build đồng bộ source:

```sh
docker compose run --rm --entrypoint bash builder -c \
  'gradle --no-daemon --console=plain testDebugUnitTest'
```

Không chạy đồng thời build và test vì dùng chung build volume.
