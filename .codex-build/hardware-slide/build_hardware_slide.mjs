import fs from "node:fs/promises";
import path from "node:path";
import { pathToFileURL } from "node:url";
import { Presentation, PresentationFile } from "@oai/artifact-tool";

const workspaceDir = "/Users/buiductuan/Documents/Codex/2026-08-30/https-www-kaggle-com-datasets-sayedgamal99";
const SKILL_DIR = "/Users/buiductuan/.codex/plugins/cache/openai-primary-runtime/presentations/26.905.11957/skills/presentations";
const TMP_DIR = path.join(workspaceDir, ".codex-build/hardware-slide");
const FINAL_PPTX = path.join(workspaceDir, "outputs/gioi-thieu-phan-cung-firewatch.pptx");
const RUNTIME_PYTHON = "/Users/buiductuan/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/bin/python3";
const imagePath = path.join(workspaceDir, "assets/linh-kien-phan-cung-minh-hoa.png");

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
    typeface: family, fontSize: size, bold, color,
    alignment: align, verticalAlignment: "middle", autoFit: "shrinkText",
  };
  return s;
}

// Header following the visual language of the supplied HUIT slide.
textBox("HUIT", 42, 18, 78, 42, 25, "#0A73BB", true, "center");
textBox("TRƯỜNG ĐẠI HỌC CÔNG THƯƠNG TP. HCM", 120, 16, 475, 28, 17, "#0A73BB", true);
textBox("HCMC UNIVERSITY OF INDUSTRY AND TRADE", 120, 42, 420, 20, 10, "#236AA5", true);
slide.shapes.add({ geometry: "rect", position: { left: 0, top: 67, width: 1280, height: 2 }, fill: "#0A73BB", line: { fill: "none", width: 0 } });

textBox("PHẦN CỨNG SỬ DỤNG", 70, 84, 780, 54, 31, "#0876BD", true);
slide.shapes.add({ geometry: "rect", position: { left: 70, top: 141, width: 100, height: 6 }, fill: "#FFB800", line: { fill: "none", width: 0 } });
textBox("Mô hình điều khiển bơm nước qua Telegram và MQTT", 740, 91, 455, 38, 16, "#526274", true, "right");

// Product visual generated specifically for this slide.
const bytes = await fs.readFile(imagePath);
slide.images.add({
  blob: bytes,
  contentType: "image/png",
  alt: "Wemos D1 Mini, relay 5V, bơm chìm mini, ống silicon, dây Dupont và nguồn USB",
  fit: "cover",
  crop: { left: 0.01, top: 0.16, right: 0.01, bottom: 0.14 },
  position: { left: 70, top: 166, width: 1140, height: 192 },
  geometry: "roundRect",
  borderRadius: "rounded-xl",
});

const rows = [
  ["THIẾT BỊ", "GIÁ THAM KHẢO", "MỤC ĐÍCH SỬ DỤNG"],
  ["Camera EZVIZ C6N", "Đã có", "Cung cấp hình ảnh RTSP cho mô-đun AI"],
  ["Wemos D1 Mini ESP8266", "52.000 – 76.000đ", "Nhận lệnh MQTT qua Wi-Fi và điều khiển relay"],
  ["Relay 1 kênh 5V", "18.000 – 20.000đ", "Đóng hoặc ngắt nguồn điện cấp cho bơm"],
  ["Bơm chìm mini 3–5V", "Khoảng 16.000đ", "Hút nước từ chai chứa và đẩy qua ống"],
  ["Ống silicon 7–8mm", "Khoảng 5.000 – 15.000đ", "Dẫn nước từ đầu ra của bơm"],
  ["Dây Dupont + nguồn USB 5V", "4.000 – 5.000đ + tận dụng", "Đấu nối mạch và cấp nguồn điện áp thấp"],
];

const table = slide.tables.add({
  rows: rows.length,
  columns: 3,
  left: 70,
  top: 380,
  width: 1140,
  height: 248,
  columnWidths: [300, 220, 620],
  values: rows,
});
table.style = "TableGrid";
table.rows[0].height = 38;
for (let r = 1; r < rows.length; r++) table.rows[r].height = 35;

const all = table.cells.block({ row: 0, column: 0, rowCount: rows.length, columnCount: 3 });
all.textStyle.typeface = family;
all.textStyle.fontSize = 13;
all.textStyle.color = "#334155";
all.borders = { style: "solid", fill: "#D8E2EC", width: 1 };

const header = table.cells.block({ row: 0, column: 0, rowCount: 1, columnCount: 3 });
header.fill = "#0876BD";
header.textStyle.bold = true;
header.textStyle.color = "#FFFFFF";
header.textStyle.fontSize = 13;

for (let r = 1; r < rows.length; r++) {
  const row = table.cells.block({ row: r, column: 0, rowCount: 1, columnCount: 3 });
  row.fill = r % 2 === 0 ? "#F2F7FB" : "#FFFFFF";
}
const priceColumn = table.cells.block({ row: 1, column: 1, rowCount: rows.length - 1, columnCount: 1 });
priceColumn.textStyle.bold = true;
priceColumn.textStyle.color = "#E75A32";

const total = slide.shapes.add({
  geometry: "roundRect",
  position: { left: 70, top: 645, width: 1140, height: 38 },
  fill: "#FFF4DD",
  line: { style: "solid", fill: "#FFB800", width: 1 },
});
total.text = "CHI PHÍ MUA THÊM DỰ KIẾN:  khoảng 95.000 – 132.000đ  |  Chưa tính phí vận chuyển; chai nước và nguồn USB có thể tận dụng";
total.text.style = {
  typeface: family, fontSize: 14, bold: true, color: "#8A5B00",
  alignment: "center", verticalAlignment: "middle", autoFit: "shrinkText",
};

slide.shapes.add({ geometry: "rect", position: { left: 0, top: 697, width: 1280, height: 23 }, fill: "#0876BD", line: { fill: "none", width: 0 } });
textBox("IoT • Nhóm 20", 22, 699, 200, 18, 9, "#FFFFFF");
textBox("Giá tham khảo ngày 23/09/2026", 1015, 699, 240, 18, 9, "#FFFFFF", false, "right");

slide.speakerNotes.textFrame.setText(
  "Giá tham khảo ngày 23/09/2026, có thể thay đổi theo cửa hàng và tình trạng hàng. " +
  "Nguồn: NShop Wemos D1 Mini 52.000đ (https://nshopvn.com/product/kit-rf-thu-phat-wifi-esp8266-nodemcu-lua-d1-mini/); " +
  "relay 1 kênh 5V 18.000–20.000đ (https://nshopvn.com/product/module-1-relay-voi-opto-cach-ly-kich-h-l-5vdc/); " +
  "bơm chìm mini 3–5V 16.000đ (https://nshopvn.com/product/dong-co-bom-chim-mini-usb-5v/); " +
  "dây Dupont 4.000–5.000đ/10 sợi (https://nshopvn.com/product/day-cam-test-board). " +
  "Ảnh linh kiện là hình minh họa do AI tạo, dùng để nhận diện nhóm thiết bị."
);

await fs.mkdir(TMP_DIR, { recursive: true });
await fs.mkdir(path.dirname(FINAL_PPTX), { recursive: true });
const preview = await p.export({ slide, format: "png", scale: 1.5 });
await fs.writeFile(path.join(TMP_DIR, "hardware-slide-preview.png"), new Uint8Array(await preview.arrayBuffer()));

const stagingDir = path.join(workspaceDir, ".codex-finalizer");
await fs.mkdir(stagingDir, { recursive: true });
const candidatePath = path.join(stagingDir, "candidate-hardware-slide.pptx");
await (await PresentationFile.exportPptx(p)).save(candidatePath);

await finalizePresentation({
  explicitTotalSlideCount: 1,
  requiredNativeTableOwnerSlides: [1],
  requiredNativeChartOwnerSlides: [],
  workspaceDir,
  candidatePath,
  finalPath: FINAL_PPTX,
  pythonExecutable: RUNTIME_PYTHON,
  integrityValidatorPath: path.join(SKILL_DIR, "container_tools/inspect_presentation_package_integrity.py"),
  layoutValidatorPath: path.join(SKILL_DIR, "container_tools/inspect_presentation_layout_geometry.py"),
  layoutArgs: ["--expected-slide-size-emu", "12192000,6858000", "--validate-heading-fit", "--require-native-table-slide", "1"],
  fontPolicy: { basis: "design", families: [family, "Calibri"] },
  verifyArtifactToolImport: true,
  receiptPath: path.join(stagingDir, "gioi-thieu-phan-cung-firewatch.validation.json"),
});

console.log(FINAL_PPTX);
