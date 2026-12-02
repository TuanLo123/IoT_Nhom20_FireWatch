import asyncio
import os
import time
from contextlib import asynccontextmanager
from datetime import datetime, timezone
from pathlib import Path
from threading import Lock, Thread
from typing import Optional

import cv2
import httpx
import numpy as np
from dotenv import load_dotenv
from fastapi import FastAPI, HTTPException, Request
from fastapi.middleware.cors import CORSMiddleware
from fastapi.responses import Response
from pydantic import BaseModel

load_dotenv()

BASE_DIR = Path(__file__).resolve().parent.parent
MODEL_PATH = Path(os.getenv("MODEL_PATH", "models/best.pt"))
if not MODEL_PATH.is_absolute():
    MODEL_PATH = BASE_DIR / MODEL_PATH
THRESHOLD = float(os.getenv("CONFIDENCE_THRESHOLD", "0.45"))
BACKEND_URL = os.getenv("BACKEND_ALERT_URL", "http://localhost:8080/api/alerts")
RTSP_URL = os.getenv("RTSP_URL", "")
COOLDOWN = float(os.getenv("ALERT_COOLDOWN_SECONDS", "10"))


class Detection(BaseModel):
    type: str
    confidence: float
    x1: int
    y1: int
    x2: int
    y2: int


class DetectionResult(BaseModel):
    status: str
    detections: list[Detection]
    detectedAt: str
    processingMs: int
    modelMode: str


class Detector:
    def __init__(self):
        self.model = None
        self.mode = "demo"
        if MODEL_PATH.exists():
            from ultralytics import YOLO
            self.model = YOLO(str(MODEL_PATH))
            self.mode = "yolo"

    def detect(self, frame: np.ndarray):
        started = time.perf_counter()
        detections = []
        annotated = frame.copy()
        if self.model:
            result = self.model.predict(frame, conf=THRESHOLD, verbose=False)[0]
            names = result.names
            for box in result.boxes:
                cls_id = int(box.cls.item())
                label = str(names[cls_id]).lower()
                if label not in {"fire", "smoke"}:
                    continue
                x1, y1, x2, y2 = map(int, box.xyxy[0].tolist())
                confidence = float(box.conf.item())
                detections.append(Detection(type=label, confidence=confidence, x1=x1, y1=y1, x2=x2, y2=y2))
        else:
            # Demo fallback: vùng đỏ/cam lớn được xem như fire để kiểm thử end-to-end.
            hsv = cv2.cvtColor(frame, cv2.COLOR_BGR2HSV)
            mask = cv2.inRange(hsv, np.array([0, 120, 150]), np.array([35, 255, 255]))
            contours, _ = cv2.findContours(mask, cv2.RETR_EXTERNAL, cv2.CHAIN_APPROX_SIMPLE)
            for contour in contours:
                if cv2.contourArea(contour) < frame.shape[0] * frame.shape[1] * 0.01:
                    continue
                x, y, w, h = cv2.boundingRect(contour)
                detections.append(Detection(type="fire", confidence=0.70, x1=x, y1=y, x2=x+w, y2=y+h))

        for item in detections:
            color = (30, 65, 255) if item.type == "fire" else (130, 130, 130)
            cv2.rectangle(annotated, (item.x1, item.y1), (item.x2, item.y2), color, 2)
            cv2.putText(annotated, f"{item.type.upper()} {item.confidence:.0%}",
                        (item.x1, max(22, item.y1 - 8)), cv2.FONT_HERSHEY_SIMPLEX, .65, color, 2)
        elapsed = int((time.perf_counter() - started) * 1000)
        status = "danger" if any(d.type == "fire" for d in detections) else "warning" if detections else "safe"
        return DetectionResult(status=status, detections=detections,
                               detectedAt=datetime.now(timezone.utc).isoformat(),
                               processingMs=elapsed, modelMode=self.mode), annotated


class StreamWorker:
    def __init__(self, detector: Detector):
        self.detector = detector
        self.running = False
        self.frame: Optional[bytes] = None
        self.latest: Optional[DetectionResult] = None
        self.last_error: Optional[str] = None
        self.lock = Lock()
        self.last_alert = 0.0

    def start(self):
        if self.running:
            return
        if not RTSP_URL or "YOUR_VERIFICATION_CODE" in RTSP_URL:
            raise ValueError("RTSP_URL chưa được cấu hình")
        self.running = True
        Thread(target=self._loop, daemon=True).start()

    def stop(self):
        self.running = False

    def _loop(self):
        cap = None
        while self.running:
            if cap is None or not cap.isOpened():
                if cap is not None:
                    cap.release()
                self.last_error = "Đang kết nối RTSP qua TCP..."
                cap = cv2.VideoCapture(
                    RTSP_URL,
                    cv2.CAP_FFMPEG,
                    [cv2.CAP_PROP_OPEN_TIMEOUT_MSEC, 5000,
                     cv2.CAP_PROP_READ_TIMEOUT_MSEC, 5000],
                )
                if not cap.isOpened():
                    self.last_error = "Không mở được RTSP. Kiểm tra IP, mã xác minh và cổng 554."
                    time.sleep(2)
                    continue
                self.last_error = None
            ok, raw = cap.read()
            if not ok:
                self.last_error = "Đã kết nối RTSP nhưng không đọc được frame; đang thử kết nối lại."
                cap.release()
                cap = None
                time.sleep(1)
                continue
            result, annotated = self.detector.detect(raw)
            encoded, jpg = cv2.imencode(".jpg", annotated, [cv2.IMWRITE_JPEG_QUALITY, 80])
            if encoded:
                with self.lock:
                    self.frame = jpg.tobytes()
                    self.latest = result
            if result.detections and time.time() - self.last_alert >= COOLDOWN:
                self.last_alert = time.time()
                try:
                    httpx.post(BACKEND_URL, json=result.model_dump(), timeout=3)
                except Exception:
                    pass
        if cap is not None:
            cap.release()


detector = Detector()
stream = StreamWorker(detector)


@asynccontextmanager
async def lifespan(_app: FastAPI):
    yield
    stream.stop()


app = FastAPI(title="FireWatch AI Service", version="1.0.0", lifespan=lifespan)
app.add_middleware(CORSMiddleware, allow_origins=["http://localhost:8080"], allow_methods=["*"], allow_headers=["*"])


@app.get("/api/health")
def health():
    return {"status": "UP", "modelMode": detector.mode, "modelPath": str(MODEL_PATH)}


@app.post("/api/detect", response_model=DetectionResult)
async def detect(request: Request):
    data = await request.body()
    if not data:
        raise HTTPException(400, "Nội dung ảnh trống")
    frame = cv2.imdecode(np.frombuffer(data, np.uint8), cv2.IMREAD_COLOR)
    if frame is None:
        raise HTTPException(400, "Tệp không phải ảnh hợp lệ")
    result, _ = await asyncio.to_thread(detector.detect, frame)
    return result


@app.post("/api/stream/start")
def start_stream():
    try:
        stream.start()
        return {"running": True}
    except ValueError as exc:
        raise HTTPException(400, str(exc)) from exc


@app.post("/api/stream/stop")
def stop_stream():
    stream.stop()
    return {"running": False}


@app.get("/api/stream/status")
def stream_status():
    return {"running": stream.running, "hasFrame": stream.frame is not None,
            "lastError": stream.last_error, "latest": stream.latest}


@app.get("/api/stream/frame")
def stream_frame():
    with stream.lock:
        if not stream.frame:
            raise HTTPException(404, "Chưa có frame từ camera")
        return Response(stream.frame, media_type="image/jpeg", headers={"Cache-Control": "no-store"})
