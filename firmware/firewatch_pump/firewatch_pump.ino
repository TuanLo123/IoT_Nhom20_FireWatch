#include <ESP8266WiFi.h>
#include <PubSubClient.h>
#include <ArduinoJson.h>
#include <time.h>
#include "secrets.h"

// Relay 3.3V low-level trigger, tested separately before connecting pump power.
const uint8_t RELAY_PIN = D1;
const char* COMMAND_TOPIC = "firewatch/hardware/pump/command";
const char* STATUS_TOPIC = "firewatch/hardware/pump/status";
const char* AVAILABILITY_TOPIC = "firewatch/hardware/pump/availability";
const unsigned long MAX_RUN_MS = 5000;

WiFiClient net;
PubSubClient mqtt(net);
bool running = false;
bool statusDirty = true;
unsigned long stoppedAt = 0, lastAttempt = 0, lastStatus = 0;
String sessionId, commandId;
String seen[16];
uint8_t seenIndex = 0;
const char* stopReason = "boot";

void relayOff(const char* reason) {
  digitalWrite(RELAY_PIN, HIGH);
  running = false;
  stopReason = reason;
  statusDirty = true;
}

void publishStatus() {
  if (!mqtt.connected()) return;
  JsonDocument doc;
  doc["deviceId"] = "pump-1";
  doc["sessionId"] = sessionId;
  doc["commandId"] = commandId;
  doc["running"] = running;
  doc["simulation"] = false;
  doc["reason"] = stopReason;
  doc["clockReady"] = time(nullptr) > 1700000000;
  char buffer[512];
  serializeJson(doc, buffer, sizeof(buffer));
  statusDirty = !mqtt.publish(STATUS_TOPIC, buffer, false);
  lastStatus = millis();
}

void onCommand(char*, byte* bytes, unsigned int length) {
  if (length > 700) return;
  JsonDocument doc;
  if (deserializeJson(doc, bytes, length)) return;
  const String id = doc["commandId"] | "";
  const String cmd = doc["command"] | "";
  const String session = doc["sessionId"] | "";
  if (!doc["simulation"].is<bool>() || doc["simulation"].as<bool>() ||
      session != sessionId || id.length() != 36) return;

  // OFF is always allowed for the current session, even after expiry.
  if (cmd == "OFF") {
    commandId = id;
    relayOff("command");
    publishStatus();
    return;
  }
  if (cmd != "ON" || WiFi.status() != WL_CONNECTED || !mqtt.connected()) return;
  for (const auto& oldId : seen) {
    if (oldId == id) { publishStatus(); return; }
  }
  const time_t now = time(nullptr);
  const long expiry = doc["expiresAtUnix"] | 0L;
  const int seconds = doc["durationSeconds"] | 0;
  if (now < 1700000000 || expiry <= now || expiry - now > 65 ||
      seconds < 1 || seconds > 5) {
    Serial.println("Tu choi ON: dong ho/thoi han/thoi luong khong hop le");
    return;
  }
  // A second ON must not extend an already running cycle.
  if (running) {
    Serial.println("Tu choi ON: bom dang chay");
    return;
  }
  seen[seenIndex] = id;
  seenIndex = (seenIndex + 1) % 16;
  commandId = id;
  unsigned long duration = (unsigned long)seconds * 1000UL;
  const unsigned long remaining = (unsigned long)(expiry - now) * 1000UL;
  if (duration > remaining) duration = remaining;
  if (duration > MAX_RUN_MS) duration = MAX_RUN_MS;
  stoppedAt = millis() + duration;
  running = true;
  stopReason = "command";
  digitalWrite(RELAY_PIN, LOW);
  publishStatus();
}

void setup() {
  digitalWrite(RELAY_PIN, HIGH);
  pinMode(RELAY_PIN, OUTPUT);
  Serial.begin(115200);
  Serial.println("\nFireWatch hardware: relay OFF");
  WiFi.persistent(false);
  WiFi.mode(WIFI_STA);
  WiFi.setAutoReconnect(true);
  WiFi.begin(WIFI_NAME, WIFI_PASSWORD);
  configTime(0, 0, "pool.ntp.org", "time.google.com");
  mqtt.setServer(MQTT_HOST, 1883);
  mqtt.setCallback(onCommand);
  mqtt.setBufferSize(1024);
  mqtt.setKeepAlive(5);
  mqtt.setSocketTimeout(1);
}

void loop() {
  if (running && (int32_t)(millis() - stoppedAt) >= 0) relayOff("timeout");
  if (WiFi.status() != WL_CONNECTED || !mqtt.connected()) {
    if (running) relayOff("connection-lost");
  }
  // Reconnect only when output is off; never block a running pump on reconnect.
  if (WiFi.status() == WL_CONNECTED && !mqtt.connected() && !running &&
      (lastAttempt == 0 || millis() - lastAttempt >= 3000)) {
    lastAttempt = millis();
    sessionId = String(ESP.getChipId(), HEX) + "-" + String(ESP.getCycleCount(), HEX)
      + "-" + String(micros(), HEX);
    const String clientId = "firewatch-pump-" + String(ESP.getChipId(), HEX);
    if (mqtt.connect(clientId.c_str(), AVAILABILITY_TOPIC, 0, true, "offline")) {
      mqtt.subscribe(COMMAND_TOPIC, 0);
      mqtt.publish(AVAILABILITY_TOPIC, "online", true);
      relayOff("reconnected");
      publishStatus();
      Serial.print("MQTT OK; IP ESP: ");
      Serial.println(WiFi.localIP());
    } else {
      Serial.print("MQTT loi: "); Serial.println(mqtt.state());
    }
  }
  if (mqtt.connected()) mqtt.loop();
  if (running && (int32_t)(millis() - stoppedAt) >= 0) relayOff("timeout");
  if (statusDirty || millis() - lastStatus >= 2000) publishStatus();
  delay(5);
}
