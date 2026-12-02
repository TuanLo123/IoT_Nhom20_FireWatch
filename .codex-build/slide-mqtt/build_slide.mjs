import fs from "node:fs/promises";
import path from "node:path";
import { pathToFileURL } from "node:url";
import { Presentation, PresentationFile } from "@oai/artifact-tool";

const workspaceDir = "/Users/buiductuan/Documents/Codex/2026-08-30/https-www-kaggle-com-datasets-sayedgamal99";
const SKILL_DIR = "/Users/buiductuan/.codex/plugins/cache/openai-primary-runtime/presentations/26.905.11957/skills/presentations";
const TMP_DIR = path.join(workspaceDir, ".codex-build/slide-mqtt");
const FINAL_PPTX = path.join(workspaceDir, "outputs/luong-he-thong-mqtt-v2.pptx");
const RUNTIME_PYTHON = "/Users/buiductuan/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/bin/python3";

const { resolvePresentationFont, finalizePresentation } = await import(
  pathToFileURL(path.join(SKILL_DIR, "container_tools/artifact_tool_utils.mjs")).href,
);
const family = resolvePresentationFont();

const p = Presentation.create({ slideSize: { width: 1280, height: 720 } });
const slide = p.slides.add();
slide.background.fill = "#FFFFFF";

function textBox(text, x, y, w, h, size, color, bold = false, align = "left") {
  const s = slide.shapes.add({
    geometry: "textbox",
    position: { left: x, top: y, width: w, height: h },
    fill: "none",
    line: { fill: "none", width: 0 },
  });
  s.text = text;
  s.text.style = {
    typeface: family,
    fontSize: size,
    bold,
    color,
    alignment: align,
    verticalAlignment: "middle",
    autoFit: "shrinkText",
  };
  return s;
}

function node(label, sub, x, y, w, h, color) {
  const s = slide.shapes.add({
    geometry: "roundRect",
    position: { left: x, top: y, width: w, height: h },
    fill: color,
    line: { style: "solid", fill: color, width: 1.5 },
  });
  s.text = label + "\n" + sub;
  s.text.style = {
    typeface: family,
    fontSize: 15,
    bold: true,
    color: "#FFFFFF",
    alignment: "center",
    verticalAlignment: "middle",
    autoFit: "shrinkText",
  };
  return s;
}

function connect(a, b, color = "#64748B", fromSide = "right", toSide = "left", kind = "straight") {
  return slide.shapes.connect(a, b, {
    kind,
    fromSide,
    toSide,
    line: { style: "solid", fill: color, width: 2.4 },
    tail: { type: "triangle", width: "sm", length: "sm" },
  });
}

// Header inspired by the supplied university template.
textBox("HUIT", 42, 18, 78, 42, 25, "#0A73BB", true, "center");
textBox("TRƯỜNG ĐẠI HỌC CÔNG THƯƠNG TP. HCM", 120, 16, 475, 28, 17, "#0A73BB", true);
textBox("HCMC UNIVERSITY OF INDUSTRY AND TRADE", 120, 42, 420, 20, 10, "#236AA5", true);
const rule = slide.shapes.add({ geometry: "rect", position: { left: 0, top: 67, width: 1280, height: 2 }, fill: "#0A73BB", line: { fill: "none", width: 0 } });

textBox("THÀNH PHẦN VÀ LUỒNG ĐIỀU KHIỂN HỆ THỐNG", 70, 85, 1120, 54, 30, "#0876BD", true);
slide.shapes.add({ geometry: "rect", position: { left: 70, top: 142, width: 100, height: 6 }, fill: "#FFB800", line: { fill: "none", width: 0 } });

// Section labels.
textBox("NHẬN DIỆN VÀ CẢNH BÁO", 70, 164, 310, 26, 13, "#0876BD", true);
textBox("ĐIỀU KHIỂN PHUN NƯỚC", 70, 382, 190, 26, 13, "#E75A32", true);

// Detection lane.
const camera = node("CAMERA EZVIZ", "Truyền hình ảnh RTSP", 70, 202, 160, 88, "#0876BD");
const ai = node("MÔ-ĐUN AI", "Nhận diện lửa và khói", 275, 202, 160, 88, "#40B4D0");
const backend = node("SPRING BOOT", "Xử lý sự cố và điều phối", 480, 202, 175, 88, "#5E6F82");
const telegram = node("TELEGRAM", "Gửi ảnh và nút xác nhận", 705, 202, 175, 88, "#F5AF00");
const website = node("WEBSITE", "Trạng thái và lịch sử", 930, 202, 175, 88, "#25A85A");

connect(camera, ai, "#0876BD");
connect(ai, backend, "#40B4D0");
connect(backend, telegram, "#F5AF00");
connect(backend, website, "#25A85A");

textBox("Kết quả nhận diện", 407, 175, 160, 24, 10, "#5E6F82", false, "center");
textBox("Cảnh báo kèm ảnh", 642, 175, 150, 24, 10, "#9A6B00", false, "center");
textBox("Lưu sự cố", 874, 175, 120, 24, 10, "#187A42", false, "center");

// Human decision label and actuation lane.
textBox("Người dùng chọn PHUN 3 / 5 / 10 GIÂY hoặc DỪNG KHẨN CẤP", 655, 310, 430, 42, 14, "#B06A00", true, "center");
const down = slide.shapes.connect(telegram, backend, {
  kind: "elbow",
  fromSide: "bottom",
  toSide: "bottom",
  line: { style: "dashed", fill: "#E75A32", width: 2.2 },
  tail: { type: "triangle", width: "sm", length: "sm" },
});

const mqtt = node("MQTT BROKER", "Truyền lệnh và trạng thái", 70, 430, 175, 88, "#E75A32");
const esp = node("ESP8266", "Nhận lệnh qua Wi-Fi", 290, 430, 160, 88, "#9C55C8");
const relay = node("RELAY 5V", "Đóng hoặc ngắt nguồn", 495, 430, 160, 88, "#4056A1");
const pump = node("BƠM MINI 5V", "Hút nước từ chai chứa", 700, 430, 175, 88, "#0A8E9E");

connect(mqtt, esp, "#E75A32");
connect(esp, relay, "#9C55C8");
connect(relay, pump, "#4056A1");

// Backend publishes commands down to MQTT.
connect(backend, mqtt, "#E75A32", "bottom", "top", "elbow");
textBox("Publish lệnh MQTT", 258, 382, 150, 28, 11, "#C53E26", true, "center");

// Status feedback lane.
const status = node("PHẢN HỒI", "Bơm đang chạy / đã dừng", 930, 430, 175, 88, "#25A85A");
connect(pump, status, "#25A85A");
connect(status, backend, "#25A85A", "top", "bottom", "elbow");
textBox("Trạng thái trả về Website và Telegram", 877, 390, 260, 32, 11, "#187A42", true, "center");

// Safety note.
const note = slide.shapes.add({
  geometry: "roundRect",
  position: { left: 70, top: 560, width: 1035, height: 66 },
  fill: "#F5F8FB",
  line: { style: "solid", fill: "#D6E0EA", width: 1 },
});
note.text = "AN TOÀN  •  Bơm chỉ chạy sau khi người dùng xác nhận  •  ESP8266 tự ngắt khi hết thời gian  •  Lệnh dừng khẩn cấp có mức ưu tiên cao nhất";
note.text.style = {
  typeface: family, fontSize: 14, bold: true, color: "#3F5063",
  alignment: "center", verticalAlignment: "middle", autoFit: "shrinkText",
};

textBox("Camera → AI → Backend → Telegram; xác nhận → MQTT → ESP8266 → Relay → Bơm", 70, 640, 1100, 34, 17, "#526274", true, "center");
slide.shapes.add({ geometry: "rect", position: { left: 0, top: 697, width: 1280, height: 23 }, fill: "#0876BD", line: { fill: "none", width: 0 } });
textBox("IoT • Nhóm 20", 22, 699, 200, 18, 9, "#FFFFFF", false);

slide.speakerNotes.textFrame.setText(
  "Luồng điều khiển: AI gửi sự cố tới Spring Boot. Spring Boot gửi ảnh cảnh báo qua Telegram. Khi người dùng xác nhận, backend publish lệnh MQTT. ESP8266 nhận lệnh, điều khiển relay và tự ngắt bơm khi hết thời gian. ESP8266 gửi trạng thái trở lại backend qua MQTT."
);

await fs.mkdir(TMP_DIR, { recursive: true });
await fs.mkdir(path.dirname(FINAL_PPTX), { recursive: true });
const preview = await p.export({ slide, format: "png", scale: 1.5 });
await fs.writeFile(path.join(TMP_DIR, "slide-preview.png"), new Uint8Array(await preview.arrayBuffer()));

const stagingDir = path.join(workspaceDir, ".codex-finalizer");
await fs.mkdir(stagingDir, { recursive: true });
const candidatePath = path.join(stagingDir, "candidate-mqtt.pptx");
await (await PresentationFile.exportPptx(p)).save(candidatePath);

await finalizePresentation({
  explicitTotalSlideCount: 1,
  requiredNativeTableOwnerSlides: [],
  requiredNativeChartOwnerSlides: [],
  workspaceDir,
  candidatePath,
  finalPath: FINAL_PPTX,
  pythonExecutable: RUNTIME_PYTHON,
  integrityValidatorPath: path.join(SKILL_DIR, "container_tools/inspect_presentation_package_integrity.py"),
  layoutValidatorPath: path.join(SKILL_DIR, "container_tools/inspect_presentation_layout_geometry.py"),
  layoutArgs: ["--expected-slide-size-emu", "12192000,6858000", "--validate-heading-fit"],
  fontPolicy: { basis: "design", families: [family] },
  verifyArtifactToolImport: true,
  receiptPath: path.join(stagingDir, "luong-he-thong-mqtt-v2.validation.json"),
});

console.log(FINAL_PPTX);
