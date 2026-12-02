# Thử Java - Node-RED - MQTT không cần phần cứng

## Khởi động

Trong thư mục IoT_N20 chạy `docker compose up -d --build backend mqtt node-red`.

Mở http://localhost:1880. Nếu tab FireWatch cũ có các node chưa cấu hình, double-click tên tab và tắt Enabled (hoặc chọn Disabled tùy phiên bản). Giữ nguyên tab đó để tham khảo.

Menu góc phải > Import > select a file > chọn node-red/firewatch-simulation.json > Import. Chỉ import một lần, không tạo trùng endpoint. Chuyển sang tab FireWatch - Simulation > Deploy.

Flow nguồn này tách riêng, không ghi đè các node bạn đang kéo trên editor.

## Gửi lệnh từ backend Java

```bash
curl -i -X POST http://localhost:8080/api/pump/simulation/command \
  -H 'Content-Type: application/json' \
  -d '{"command":"ON","alertId":1}'
```

Java gọi Node-RED qua HTTP. Node-RED kiểm tra dữ liệu rồi gửi topic firewatch/simulation/pump/command. Mở Debug trong Node-RED để thấy MQTT command đã nhận. HTTP 202 chỉ xác nhận Node-RED tiếp nhận, không phải xác nhận ESP hay bơm chạy.

Trong thời gian lệnh còn hạn (theo PUMP_MAX_RUN_SECONDS, hiện tối đa 60 giây), bấm ô vuông bên trái node Giả lập ESP xác nhận lệnh mới nhất. MQTT giả lập trả trạng thái qua firewatch/simulation/pump/status; Node-RED POST về Java. Backend chỉ xác nhận feedback đúng commandId, đúng ON/OFF, simulation=true, chưa hết hạn và chưa xử lý.

```bash
curl http://localhost:8080/api/pump/status
```

Mong đợi capabilities.mode=simulation, hardwareEnabled=false, nodeRed.phase=confirmed; state.running=true sau phản hồi ON.

```bash
curl -i -X POST http://localhost:8080/api/pump/simulation/command \
  -H 'Content-Type: application/json' \
  -d '{"command":"OFF","alertId":1}'
```

Bấm inject lần nữa để giả lập xác nhận OFF; Java trả running=false. Khi ON hết thời gian, Java tự gửi OFF; vẫn cần phản hồi để xác nhận dừng. Nếu không phản hồi OFF, API ghi timeout, không giả vờ đã dừng. Bơm thật chưa được nối.

## Thử qua Telegram

Khi backend có NODE_RED_ENABLED=true (Compose đã cấu hình), hai nút Telegram gửi cùng luồng HTTP nêu trên. Bot nói rõ đang mô phỏng và chờ phản hồi. Sau khi bấm inject, xem trạng thái tại /api/pump/status và Debug; bản này chưa tự gửi thêm tin Telegram khi nhận feedback.

## Giới hạn bản demo local

Các endpoint /api/pump/simulation/* dùng cho demo nội bộ, chưa có xác thực và chưa dùng cho thiết bị thật hay public Internet. Topic mô phỏng tách khỏi firewatch/test/led đang dùng trên ESP. Không có lệnh retained. Trạng thái nằm trong RAM và mất khi backend khởi động lại. Nếu Java báo 502, kiểm tra flow đã Deploy, node-red đang chạy, và HTTP endpoint không bị trùng. Phản hồi 409 nghĩa là lệnh hết hạn/sai ID/sai trạng thái/đã được xử lý.

Để quay về mô phỏng trong Java khi chạy ngoài Docker, mặc định NODE_RED_ENABLED=false. Trong Compose, backend bật kết nối Node-RED và không tự quay về trạng thái thành công khi Node-RED lỗi.
