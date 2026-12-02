package vn.firewatch.alert;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;

import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

@Service
public class TelegramBotService {
    private static final Logger log = LoggerFactory.getLogger(TelegramBotService.class);
    private static final DateTimeFormatter TIME_FORMAT = DateTimeFormatter
        .ofPattern("dd/MM/yyyy HH:mm:ss")
        .withZone(ZoneId.of("Asia/Ho_Chi_Minh"));

    private final String chatId;
    private final boolean enabled;
    private final RestClient telegram;
    private final RestClient ai;
    private final ObjectMapper objectMapper;
    private final PumpControlService pump;
    private final AtomicLong updateOffset = new AtomicLong(0);

    public TelegramBotService(
            @Value("${telegram.bot.token:}") String token,
            @Value("${telegram.chat-id:}") String chatId,
            @Value("${ai.service.url:http://localhost:8000}") String aiServiceUrl,
            ObjectMapper objectMapper,
            PumpControlService pump) {
        this.chatId = chatId == null ? "" : chatId.trim();
        this.enabled = token != null && !token.isBlank() && !this.chatId.isBlank();
        this.telegram = RestClient.builder()
            .baseUrl("https://api.telegram.org/bot" + (token == null ? "" : token.trim()))
            .build();
        this.ai = RestClient.builder().baseUrl(aiServiceUrl).build();
        this.objectMapper = objectMapper;
        this.pump = pump;

        if (!enabled) {
            log.info("Telegram đang tắt. Hãy cấu hình TELEGRAM_BOT_TOKEN và TELEGRAM_CHAT_ID.");
        }
    }

    public void sendAlert(Alert alert) {
        if (!enabled) return;

        String caption = "🚨 CẢNH BÁO FIREWATCH\n"
            + "Loại: " + displayType(alert.getType()) + "\n"
            + "Độ tin cậy: " + Math.round(alert.getConfidence() * 100) + "%\n"
            + "Thời gian: " + TIME_FORMAT.format(alert.getDetectedAt()) + "\n"
            + "Mã sự cố: #" + alert.getId() + "\n\n"
            + "Hãy kiểm tra hình ảnh trước khi điều khiển bơm.";

        String keyboard = keyboard(alert.getId());
        try {
            byte[] frame = ai.get()
                .uri("/api/stream/frame")
                .retrieve()
                .body(byte[].class);

            if (frame != null && frame.length > 0) {
                sendPhoto(frame, caption, keyboard);
                return;
            }
        } catch (Exception error) {
            log.warn("Không lấy được frame mới nhất để gửi Telegram: {}", error.getMessage());
        }

        try {
            sendMessage(caption + "\n(Không lấy được ảnh camera)", keyboard);
        } catch (Exception error) {
            // Telegram không được làm hỏng API nhận cảnh báo hoặc việc lưu lịch sử.
            log.error("Không gửi được cảnh báo Telegram: {}", error.getMessage());
        }
    }

    @Scheduled(fixedDelayString = "${telegram.poll-delay-ms:1000}")
    void pollUpdates() {
        if (!enabled) return;

        try {
            JsonNode response = telegram.get()
                .uri(uri -> uri
                    .path("/getUpdates")
                    .queryParam("offset", updateOffset.get())
                    .queryParam("timeout", 10)
                    .queryParam("allowed_updates", "[\"callback_query\"]")
                    .build())
                .retrieve()
                .body(JsonNode.class);

            if (response == null || !response.path("ok").asBoolean()) return;

            for (JsonNode update : response.path("result")) {
                updateOffset.set(update.path("update_id").asLong() + 1);
                JsonNode callback = update.path("callback_query");
                if (!callback.isMissingNode() && !callback.isEmpty()) {
                    handleCallback(callback);
                }
            }
        } catch (Exception error) {
            log.warn("Telegram polling lỗi: {}", error.getMessage());
        }
    }

    private void handleCallback(JsonNode callback) {
        String callbackId = callback.path("id").asText();
        String callbackChatId = callback.path("message").path("chat").path("id").asText();
        String data = callback.path("data").asText();
        String userId = callback.path("from").path("id").asText("unknown");

        if (!chatId.equals(callbackChatId)) {
            answerCallback(callbackId, "Bạn không có quyền điều khiển bơm", true);
            return;
        }

        Long alertId = parseAlertId(data);
        try {
        if (data.startsWith("pump:start:")) {
            PumpControlService.PumpState state = pump.start(alertId, userId);
            answerCallback(callbackId, "Đã gửi yêu cầu", false);
            sendMessage((pump.hardwareEnabled() ? "💧 Sự cố #" : "🧪 Thử nghiệm #") + alertId
                + "\n" + state.message()
                + (pump.hardwareEnabled() ? "\nGiới hạn mỗi lần phun: 5 giây." : "\nChưa kết nối bơm thật."), null);
        } else if (data.startsWith("pump:stop:")) {
            PumpControlService.PumpState state = pump.stop(alertId, userId, "Người dùng đã nhấn ngừng phun");
            answerCallback(callbackId, "Đã gửi yêu cầu dừng", false);
            sendMessage((pump.hardwareEnabled() ? "⛔ Sự cố #" : "🧪 Thử nghiệm #") + alertId + "\n" + state.message(), null);
        } else {
            answerCallback(callbackId, "Lệnh không hợp lệ", true);
        }
        } catch (IllegalStateException error) {
            answerCallback(callbackId, error.getMessage(), true);
        }
    }

    private void sendPhoto(byte[] image, String caption, String keyboard) {
        MultiValueMap<String, Object> body = new LinkedMultiValueMap<>();
        body.add("chat_id", chatId);
        body.add("caption", caption);
        body.add("reply_markup", keyboard);
        body.add("photo", new ByteArrayResource(image) {
            @Override public String getFilename() { return "firewatch-alert.jpg"; }
        });

        telegram.post()
            .uri("/sendPhoto")
            .contentType(MediaType.MULTIPART_FORM_DATA)
            .body(body)
            .retrieve()
            .toBodilessEntity();
    }

    private void sendMessage(String text, String keyboard) {
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("chat_id", chatId);
        body.add("text", text);
        if (keyboard != null) body.add("reply_markup", keyboard);

        telegram.post()
            .uri("/sendMessage")
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(body)
            .retrieve()
            .toBodilessEntity();
    }

    private void answerCallback(String callbackId, String text, boolean showAlert) {
        MultiValueMap<String, String> body = new LinkedMultiValueMap<>();
        body.add("callback_query_id", callbackId);
        body.add("text", text);
        body.add("show_alert", Boolean.toString(showAlert));

        telegram.post()
            .uri("/answerCallbackQuery")
            .contentType(MediaType.APPLICATION_FORM_URLENCODED)
            .body(body)
            .retrieve()
            .toBodilessEntity();
    }

    private String keyboard(Long alertId) {
        try {
            return objectMapper.writeValueAsString(Map.of(
                "inline_keyboard", List.of(List.of(
                    Map.of("text", "💧 Phun nước", "callback_data", "pump:start:" + alertId),
                    Map.of("text", "⛔ Ngừng phun", "callback_data", "pump:stop:" + alertId)
                ))
            ));
        } catch (Exception error) {
            throw new IllegalStateException("Không tạo được nút Telegram", error);
        }
    }

    private Long parseAlertId(String data) {
        try {
            return Long.parseLong(data.substring(data.lastIndexOf(':') + 1));
        } catch (Exception ignored) {
            return null;
        }
    }

    private String displayType(String type) {
        if ("fire".equalsIgnoreCase(type)) return "Lửa";
        if ("smoke".equalsIgnoreCase(type)) return "Khói";
        return type;
    }
}
