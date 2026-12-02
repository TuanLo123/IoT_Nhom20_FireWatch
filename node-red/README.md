# Node-RED trong IoT_N20

Node-RED được thêm vào Docker Compose. Tab FireWatch ban đầu vẫn được giữ nguyên; flow mô phỏng để import riêng nằm trong firewatch-simulation.json. Xem TEST-SIMULATION.md để thử kết nối với Java mà không cần phần cứng.

## Khởi động

```bash
docker compose up -d mqtt node-red
```

Mở http://localhost:1880. Nếu container đang chạy khi file flow được cập nhật, chạy `docker compose restart node-red` rồi tải lại trang. Dữ liệu editor được lưu tại node-red/data.

## Luồng chính dự kiến khi hoàn thiện phần cứng

1. Camera EZVIZ truyền video RTSP tới Python AI.
2. AI xác nhận lửa/khói qua nhiều khung hình rồi gửi sự cố tới backend Java.
3. Backend lưu lịch sử, hiển thị trên website và gửi cảnh báo kèm ảnh qua Telegram.
4. Người dùng kiểm tra ảnh, nhấn Phun nước hoặc Ngừng phun.
5. Backend xác thực người điều khiển và gửi lệnh qua HTTP nội bộ tới Node-RED.
6. Node-RED kiểm tra lệnh và thời hạn, rồi publish MQTT tới broker Mosquitto.
7. ESP8266 subscribe topic lệnh, nhận yêu cầu và điều khiển relay đóng/ngắt nguồn riêng của bơm.
8. ESP gửi trạng thái đầu ra trở lại MQTT. Node-RED chuyển trạng thái về backend để cập nhật web/Telegram.

Phải phân biệt gửi lệnh thành công với ESP đã xác nhận. Trạng thái relay ON chỉ xác nhận đầu ra điều khiển, không chứng minh nước thực sự chảy nếu không có cảm biến lưu lượng.

ESP phải mặc định tắt đầu ra khi khởi động; tự dừng tại thiết bị khi hết thời gian giới hạn hoặc mất kết nối. Lệnh bật không retained, có ID và thời hạn để hạn chế thực thi lặp/lệnh cũ. Telegram chỉ báo thiết bị đã xác nhận sau khi nhận phản hồi từ ESP.

## Trạng thái hiện tại

Backend đã có HTTP gửi lệnh mô phỏng tới Node-RED và nhận phản hồi mô phỏng. Cần import firewatch-simulation.json và Deploy trước khi thử. Việc điều khiển phần cứng thật vẫn chưa triển khai. ESP hiện vẫn dùng code thử LED cũ nếu chưa nạp lại firmware. Flow mô phỏng dùng topic riêng và chỉ cập nhật trạng thái sau khi bấm inject giả lập xác nhận.

Editor chỉ mở trên localhost của Mac. MQTT đang dùng cấu hình thử nội bộ không mật khẩu.

