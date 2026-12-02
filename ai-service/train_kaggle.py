"""Paste/run this file in a Kaggle GPU notebook with the dataset attached."""
import shutil
import subprocess
import sys
from pathlib import Path

subprocess.check_call([sys.executable, "-m", "pip", "install", "-q", "ultralytics==8.3.152"])

dataset = Path("/kaggle/input/smoke-fire-detection-yolo")
if not dataset.exists():
    matches = list(Path("/kaggle/input").rglob("data/train/images"))
    if not matches:
        raise FileNotFoundError("Hãy Add Input dataset Smoke-Fire-Detection-YOLO vào notebook")
    dataset = matches[0].parents[2]

config = Path("/kaggle/working/firewatch-data.yaml")
config.write_text(f"""path: {dataset}
train: data/train/images
val: data/val/images
test: data/test/images
names:
  0: smoke
  1: fire
nc: 2
""")

from ultralytics import YOLO

model = YOLO("yolov8n.pt")
results = model.train(
    data=str(config), epochs=50, imgsz=640, batch=16, device=0,
    project="/kaggle/working/firewatch", name="yolov8n",
    patience=12, workers=4, pretrained=True, plots=True,
)
best = Path(results.save_dir) / "weights/best.pt"
shutil.copy2(best, "/kaggle/working/best.pt")
print("Download file: /kaggle/working/best.pt")
