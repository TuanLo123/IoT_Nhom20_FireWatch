# FireWatch AI - EZVIZ C6N Fire & Smoke Detection

Hệ thống gồm 3 phần:

- `ai-service/`: Python + FastAPI + Ultralytics YOLO, đọc ảnh hoặc RTSP từ EZVIZ C6N.
- `backend/`: Java Spring Boot, lưu lịch sử cảnh báo và làm gateway cho AI service.
- `frontend/`: HTML/CSS/JavaScript thuần, được Spring Boot phục vụ tại `http://localhost:8080`.

## Luồng hoạt động

`EZVIZ C6N -> RTSP -> Python/OpenCV/YOLO -> Spring Boot -> Web dashboard + Telegram`

Python gửi sự kiện phát hiện sang `POST /api/alerts` của Spring Boot. Frontend lấy trạng thái, lịch sử và ảnh mới nhất từ Spring Boot.

Khi có cảnh báo, Spring Boot gửi ảnh camera qua Telegram kèm hai nút
`Phun nước` và `Ngừng phun`. Ở giai đoạn hiện tại, hai nút cập nhật trạng thái
bơm mô phỏng. Khi chạy Docker, backend gửi HTTP tới Node-RED và MQTT qua topic
`firewatch/simulation/pump/*`; không gửi lệnh tới ESP8266 hoặc bơm thật.

## Thử kết nối Node-RED không cần phần cứng

Xem [hướng dẫn từng bước](node-red/TEST-SIMULATION.md). Import
`node-red/firewatch-simulation.json` vào Node-RED và Deploy trước khi thử nút Telegram.
Tab khung cũ chưa cấu hình phải được tắt để không ảnh hưởng Deploy; không cần xóa nó.

```bash
docker compose up -d --build backend mqtt node-red
```

Trạng thái `pending` nghĩa là chờ phản hồi giả lập; chỉ `confirmed` mới xác nhận
trạng thái mô phỏng. Node-RED lỗi thì backend báo lỗi, không giả vờ bơm đã chạy.
Ngoài Docker, `NODE_RED_ENABLED` mặc định false để dùng mô phỏng nội bộ như trước.

## Cấu hình Telegram

1. Tạo bot bằng `@BotFather` và lấy bot token.
2. Nhắn `/start` cho bot.
3. Mở `https://api.telegram.org/bot<TOKEN>/getUpdates` để lấy `message.chat.id`.
4. Thêm vào file `.env` ở thư mục gốc:

```text
TELEGRAM_BOT_TOKEN=<token_cua_bot>
TELEGRAM_CHAT_ID=<chat_id_cua_ban>
PUMP_MAX_RUN_SECONDS=15
```

Không gửi token lên GitHub hoặc chụp màn hình token. Khởi động lại backend sau
khi thay đổi `.env`:

```bash
docker compose up -d --build backend
```

Kiểm tra trạng thái bơm mô phỏng tại `GET /api/pump/status`.

## Chạy nhanh (chế độ demo, chưa cần camera/model)

### 1. AI service

```bash
cd ai-service
python3 -m venv .venv
source .venv/bin/activate
pip install -r requirements.txt
uvicorn app.main:app --reload --port 8000
```

### 2. Backend + frontend

Mở terminal khác (máy cần Maven 3.9+):

```bash
cd backend
mvn spring-boot:run
```

Mở `http://localhost:8080`. Trong giao diện, chọn ảnh để kiểm thử. Nếu chưa có `best.pt`, AI service dùng bộ phát hiện demo để kiểm tra toàn bộ luồng.

Hoặc chạy cả hai service bằng Docker: `docker compose up --build`.

## Dùng model YOLO đã train

Đặt file model tại `ai-service/models/best.pt`, sau đó khởi động lại AI service. Dataset Kaggle phải có nhãn YOLO với hai lớp `fire` và `smoke`; kiểm tra lại thứ tự lớp trong `data.yaml` trước khi train.

Ví dụ train:

```bash
yolo detect train data=/duong-dan/data.yaml model=yolov8n.pt epochs=50 imgsz=640
cp runs/detect/train/weights/best.pt ai-service/models/best.pt
```

Với dataset đầy đủ, nên chạy `ai-service/train_kaggle.py` trong Kaggle Notebook có GPU. Sau khi tải `best.pt`, đặt vào `ai-service/models/best.pt` và chạy lại `docker compose restart ai-service`.

## Kết nối EZVIZ C6N

1. Bật RTSP/LAN Live View trong ứng dụng EZVIZ nếu firmware yêu cầu.
2. Camera và máy chạy AI phải cùng mạng.
3. Sao chép file `.env.example` ở thư mục gốc thành `.env`, điền URL RTSP và không commit mã xác minh.

```text
rtsp://admin:<verification_code>@<camera_ip>:554/ch1/main
```

Sau đó gọi `POST http://localhost:8000/api/stream/start`. Dùng sub-stream (`/ch1/sub`) nếu máy xử lý chậm.

## API chính

- `GET /api/dashboard`: trạng thái và lịch sử từ Spring Boot.
- `POST /api/detect`: frontend gửi ảnh qua Spring Boot tới Python.
- `POST /api/alerts`: Python đẩy cảnh báo vào backend.
- `GET /api/stream/frame`: ảnh nhận diện mới nhất.
- `POST /api/stream/start|stop`: bật/tắt RTSP trên AI service.

> Đây là hệ thống hỗ trợ cảnh báo sớm cho mục đích học tập, không thay thế thiết bị PCCC đạt chuẩn.
