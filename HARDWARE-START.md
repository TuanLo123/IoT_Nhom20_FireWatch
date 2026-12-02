# Chạy camera, web, Telegram và bơm thật qua Node-RED

## Trạng thái và điều kiện

Code cũ trên ESP chỉ bật relay một giây lúc khởi động, không nhận lệnh Telegram. Nạp firmware trong firmware/firewatch_pump trước. Không bật nguồn bơm trong lúc nạp firmware hay kiểm tra kết nối.

Mạch: ESP 3V3 -> relay VCC 3.3V; GND -> GND; D1 -> IN. Nguồn riêng 5V (+) -> COM; NO -> đỏ bơm; đen bơm -> nguồn (-); NC trống. Đầu nguồn USB/DC phải là bản 5V, không tăng áp. ESP và mọi mối nối để khô, xa chỗ hứng nước. Đầu ra ESP không cấp điện trực tiếp cho bơm.

## 1. Chuẩn bị firmware

Mở firmware/firewatch_pump/firewatch_pump.ino trong Arduino IDE.
Cài PubSubClient (Nick O'Leary), ArduinoJson phiên bản 7 (Benoit Blanchon).
Trong tab secrets.h, điền tên Wi-Fi 2.4GHz, mật khẩu, và MQTT_HOST là IP Wi-Fi của Mac chạy Docker. Không gửi mật khẩu lên chat.
Trên Mac chạy ipconfig getifaddr en0 để lấy IP; nếu không ra, xem Wi-Fi Details.
Mac, ESP và camera phải kết nối được trong mạng nội bộ, không dùng guest network cách ly thiết bị.

Chọn NodeMCU 1.0 (ESP-12E Module), cổng usbserial đã thử. Ngắt nguồn bơm; tháo dây relay khi ESP đã rút USB; nạp firmware ESP riêng.
Rút USB sau khi nạp, nối lại ba dây rồi cấp USB cho ESP. Nguồn bơm vẫn chưa bật.

Firmware không tự bật lúc boot. Nó chỉ nhận lệnh đúng session kết nối hiện tại, không gia hạn một chu kỳ đang chạy, từ chối lệnh trùng trong bộ nhớ, tự tắt bằng millis tối đa 5 giây và tắt khi phát hiện mất Wi-Fi/MQTT. Lệnh ON yêu cầu ESP đồng bộ giờ NTP và chưa hết hạn; OFF không cần đồng bộ giờ. Reconnect không tự bật lại.

## 2. Khởi động dịch vụ và import flow thật

Trong thư mục IoT_N20:

```bash
docker compose up -d mqtt node-red ai-service
```

Node-RED: http://localhost:1880. Import node-red/firewatch-hardware.json một lần, chọn tab FireWatch - Hardware, Deploy. Giữ flow mô phỏng cũ để tham khảo; flow thật dùng endpoint và topic hardware riêng. Không nối các node giả lập vào topic hardware.

Serial Monitor 115200: chờ MQTT OK. Trong Debug Node-RED, kiểm tra:
deviceId=pump-1, simulation=false, running=false, clockReady=true.
Nếu clockReady=false, chờ đồng bộ giờ; kiểm tra Internet cho ESP nếu vẫn không được. Nếu MQTT lỗi -2, kiểm tra broker và IP Mac trong secrets.h rồi nạp lại.

## 3. Bật chế độ phần cứng trong backend

Chỉnh file .env ở thư mục IoT_N20, giữ nguyên token và RTSP đang có, thêm/sửa từng dòng:

```env
PUMP_HARDWARE_ENABLED=true
PUMP_MAX_RUN_SECONDS=5
```

```bash
docker compose up -d --build --no-deps backend
```

Chỉ build Java; không build hay cài lại thư viện AI.

GET http://localhost:8080/api/pump/status phải có capabilities.mode=hardware và hardwareEnabled=true.
Các API /simulation/command và /simulation/feedback bị từ chối trong chế độ hardware; chỉ nút Telegram gửi lệnh cho phần cứng. Luồng Node-RED không có nút Inject để giả xác nhận thiết bị.

Để quay lại mô phỏng: đặt PUMP_HARDWARE_ENABLED=false, tạo lại backend bằng docker compose up -d --no-deps --force-recreate backend.

## 4. Camera và web

Nếu IP camera đổi thì cập nhật RTSP_URL trong .env rồi tạo lại ai-service (không cần build):

```bash
docker compose up -d --force-recreate --no-build ai-service
curl -X POST http://localhost:8000/api/stream/start
curl http://localhost:8000/api/stream/status
```

Cần hasFrame=true, lastError=null và modelMode=yolo cho nhận diện model đã train.
Web/frontend được Java phục vụ tại http://localhost:8080, không cần process frontend riêng.
Gửi thử cảnh báo bằng ảnh trên web hoặc camera. Hình Telegram hiện lấy frame camera; chưa tự gửi lại ảnh upload.

## 5. Thử đầu ra rồi mới cấp điện bơm

Khi nguồn bơm còn rút: nhấn Phun nước từ Telegram để thử relay với firmware mới. Node-RED chuyển lệnh, ESP xác nhận ON rồi OFF sau tối đa 5 giây. Xem Debug và /api/pump/status; phase=confirmed chỉ xác nhận ESP đã đặt đầu ra relay, không đo lưu lượng nước. Telegram hiện báo đã gửi yêu cầu, chưa tự gửi thêm tin khi feedback về.

Khi thử relay đạt: đặt bơm chìm đúng loại vào hộp nước sạch, gắn ống cố định vào hộp hứng, giữ mối nối ngoài nước. Cấp nguồn 5V riêng cho bơm. Bật nguồn ESP không làm bơm chạy. Chủ động nhấn Phun nước để thử, dùng Ngừng phun để dừng sớm. Có thể rút nguồn bơm trực tiếp nếu cần dừng tại chỗ. Không chạy bơm khô.

## Giới hạn bản demo

MQTT hiện không có username/password, HTTP nội bộ chưa có xác thực riêng. Chỉ thử trên LAN tin cậy, không port-forward ra Internet. Broker không giữ lệnh ON (retain=false), firmware giới hạn 5 giây không thể tăng từ Telegram. Đây là thiết bị demo, không phải hệ thống chữa cháy thực tế; không thử với đám cháy thật hoặc nước gần điện lưới. Không suy ra nước đã chảy chỉ từ relay ON.
