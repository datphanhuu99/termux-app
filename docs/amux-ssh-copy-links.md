# Copy và mở link khi dùng amux/tmux (kể cả qua SSH)

## Copy vào clipboard Android (OSC 52)
Termux nhận OSC 52 (`ESC ] 52 ; Pc ; base64 BEL/ST`) và ghi vào clipboard Android:
- Mọi selector (`c`, `p`, `s`, `0-7`, rỗng) đều vào clipboard. Truy vấn `?` bị bỏ qua (không cho đọc clipboard).
- Base64 bị xuống dòng (`base64` không `-w0`) vẫn nhận; tối đa ~100 KB.
- Chỉ nhận khi phiên đang hiện trên màn hình.
- Tắt: thêm `disable-osc52-clipboard = true` vào `~/.termux/termux.properties` rồi `termux-reload-settings`.

amux (mặc định từ bản này) đã `set -g set-clipboard on` và `terminal-features ',*:clipboard:hyperlinks'`,
nên copy trong copy-mode (kéo chuột hoặc `prefix [` … `Enter`) đi thẳng tới điện thoại, cả khi amux chạy trên máy SSH.
Với tmux gốc thêm vào `~/.tmux.conf`:
```
set -g set-clipboard on
set -as terminal-features ',*:clipboard:hyperlinks'
```

## Bôi đen bằng tay khi amux bật chuột
Khi chương trình bật mouse reporting, chạm/kéo một ngón được gửi cho amux. **Giữ lâu** luôn bắt đầu chọn chữ
kiểu Termux (bỏ qua chuột của amux); nhấc tay là tự copy, kéo hai tay cầm để chỉnh vùng chọn.
Lưu ý: amux vẽ lại theo ô màn hình, nên chọn nhiều dòng có thể dính viền pane khi chia đôi màn hình; khi đó dùng copy-mode của amux (OSC 52 ở trên).

## Chạm link / đường dẫn
- Chạm URL hoặc đường dẫn file mở hộp Mở/Copy/Chia sẻ. Bật/tắt bằng `terminal-onclick-url-open`.
- Chạy được cả khi amux bật chuột: chạm vào link thì mở link thay vì gửi click.
- URL bị xuống dòng: nhận cả xuống dòng mềm của Termux lẫn dòng do amux/tmux tự vẽ (dòng kín tới cột cuối và dòng sau bắt đầu bằng ký tự khác trắng).
- Hyperlink OSC 8 (`ESC ] 8 ;; URI ST`) được lưu theo ô, gạch chân và mở được.
- Đường dẫn `path:line[:col]`: bỏ phần số dòng khi mở.
- Phiên local: mở file bằng app phù hợp (FileProvider). Phiên SSH (host đã lưu): mở trình duyệt file SFTP ở thư mục chứa file
  (đường dẫn tương đối/`~/` tính từ home của host).

## amux-open qua SSH
`prefix u` / Ctrl+click trong amux trên máy SSH gửi `ESC ] 777 ; amux-open ; <URL hoặc /đường/dẫn> BEL` tới terminal của client.
Termux hiện hộp xác nhận rồi mở URL trên điện thoại, hoặc mở đường dẫn trong trình duyệt SFTP của host đó.
Terminal khác bỏ qua chuỗi này. Khi amux chạy ngay trong Termux, amux-open gọi thẳng `termux-open-url`/`termux-open`.
