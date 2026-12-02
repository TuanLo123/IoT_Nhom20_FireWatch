"""Train FireWatch YOLO and copy the best checkpoint into models/best.pt."""
import argparse
import shutil
from pathlib import Path

import yaml
from ultralytics import YOLO


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--dataset", required=True, help="Folder containing data/train and data/val")
    parser.add_argument("--epochs", type=int, default=50)
    parser.add_argument("--imgsz", type=int, default=640)
    parser.add_argument("--batch", type=int, default=16)
    parser.add_argument("--device", default="0", help="0 for GPU, mps for Apple Silicon, cpu otherwise")
    parser.add_argument("--model", default="yolov8n.pt")
    parser.add_argument("--output", default="models/best.pt")
    args = parser.parse_args()

    dataset = Path(args.dataset).resolve()
    train_images = dataset / "data/train/images"
    val_images = dataset / "data/val/images"
    if not train_images.is_dir() or not val_images.is_dir():
        raise SystemExit(f"Dataset không hợp lệ: cần {train_images} và {val_images}")

    generated_yaml = Path("firewatch-data.yaml").resolve()
    generated_yaml.write_text(yaml.safe_dump({
        "path": str(dataset),
        "train": "data/train/images",
        "val": "data/val/images",
        "test": "data/test/images",
        "names": {0: "smoke", 1: "fire"},
        "nc": 2,
    }, sort_keys=False), encoding="utf-8")

    model = YOLO(args.model)
    results = model.train(
        data=str(generated_yaml), epochs=args.epochs, imgsz=args.imgsz,
        batch=args.batch, device=args.device, project="runs/firewatch",
        name="yolov8n", patience=12, cache=False, workers=4,
        pretrained=True, plots=True,
    )
    best = Path(results.save_dir) / "weights/best.pt"
    output = Path(args.output)
    output.parent.mkdir(parents=True, exist_ok=True)
    shutil.copy2(best, output)
    print(f"\nBEST_MODEL={output.resolve()}")


if __name__ == "__main__":
    main()
