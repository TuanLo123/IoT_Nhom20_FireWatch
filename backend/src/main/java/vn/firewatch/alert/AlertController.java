package vn.firewatch.alert;

import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestClient;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.beans.factory.annotation.Value;
import java.time.Instant;
import java.util.*;

@RestController
@RequestMapping("/api")
public class AlertController {
    private final AlertRepository repository;
    private final RestClient ai;
    private final TelegramBotService telegram;

    public AlertController(AlertRepository repository,
                           TelegramBotService telegram,
                           @Value("${ai.service.url:http://localhost:8000}") String aiServiceUrl) {
        this.repository = repository;
        this.telegram = telegram;
        this.ai = RestClient.builder().baseUrl(aiServiceUrl).build();
    }

    public record Detection(String type, double confidence, int x1, int y1, int x2, int y2) {}
    public record AiResult(String status, List<Detection> detections, Instant detectedAt, long processingMs, String modelMode) {}

    @GetMapping("/alerts")
    public List<Alert> alerts() { return repository.findTop20ByOrderByDetectedAtDesc(); }

    @PostMapping("/alerts")
    public ResponseEntity<Void> receive(@RequestBody AiResult result) {
        saveAndNotify(result);
        return ResponseEntity.accepted().build();
    }

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard() {
        var alerts = repository.findTop20ByOrderByDetectedAtDesc();
        return Map.of("systemStatus", alerts.isEmpty() ? "safe" : alerts.get(0).getStatus(),
                      "totalAlerts", repository.count(), "alerts", alerts);
    }

    @PostMapping(value = "/detect", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public AiResult detect(@RequestPart("file") MultipartFile file) throws Exception {
        var result = ai.post().uri("/api/detect")
            .contentType(Optional.ofNullable(file.getContentType())
                .map(MediaType::parseMediaType).orElse(MediaType.APPLICATION_OCTET_STREAM))
            .body(file.getBytes()).retrieve().body(AiResult.class);
        if (result != null) saveAndNotify(result);
        return result;
    }

    private void saveAndNotify(AiResult result) {
        if (result.detections() == null || result.detections().isEmpty()) return;

        Alert mostConfident = result.detections().stream()
            .map(d -> repository.save(new Alert(
                d.type(), d.confidence(), result.status(), result.detectedAt())))
            .max(Comparator.comparingDouble(Alert::getConfidence))
            .orElse(null);

        if (mostConfident != null) telegram.sendAlert(mostConfident);
    }

}
