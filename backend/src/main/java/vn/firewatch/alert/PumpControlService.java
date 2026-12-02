package vn.firewatch.alert;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.annotation.JsonFormat;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

@Service
public class PumpControlService {
    private static final Logger log = LoggerFactory.getLogger(PumpControlService.class);

    public record PumpState(boolean running, Long alertId, String controlledBy,
                            Instant startedAt, Instant stopsAt, Instant updatedAt, String message) {}
    public record SimulationCommand(String commandId, String command, Long alertId,
                                    int durationSeconds, boolean simulation,
                                    @JsonFormat(shape = JsonFormat.Shape.STRING) Instant expiresAt) {}
    public record SimulationFeedback(String commandId, boolean running, boolean simulation) {}

    private final int maxRunSeconds;
    private final boolean nodeRedEnabled;
    private final boolean hardwareEnabled;
    private final RestClient nodeRed;
    private final AtomicReference<PumpState> state = new AtomicReference<>(
        new PumpState(false, null, null, null, null, Instant.now(), "Bơm mô phỏng đang tắt"));
    private SimulationCommand latestCommand;
    private String phase = "idle";

    @Autowired
    public PumpControlService(
            @Value("${pump.max-run-seconds:15}") int maxRunSeconds,
            @Value("${node-red.enabled:false}") boolean nodeRedEnabled,
            @Value("${node-red.url:http://localhost:1880}") String nodeRedUrl,
            @Value("${pump.hardware-enabled:false}") boolean hardwareEnabled) {
        this(maxRunSeconds, nodeRedEnabled, createClient(nodeRedUrl), hardwareEnabled);
    }

    PumpControlService(int maxRunSeconds, boolean nodeRedEnabled, RestClient nodeRed) {
        this(maxRunSeconds, nodeRedEnabled, nodeRed, false);
    }

    PumpControlService(int maxRunSeconds, boolean nodeRedEnabled, RestClient nodeRed, boolean hardwareEnabled) {
        if (hardwareEnabled && !nodeRedEnabled) throw new IllegalArgumentException("Hardware requires Node-RED");
        this.hardwareEnabled = hardwareEnabled;
        this.maxRunSeconds = Math.max(1, Math.min(maxRunSeconds, hardwareEnabled ? 5 : 60));
        this.nodeRedEnabled = nodeRedEnabled;
        this.nodeRed = nodeRed;
    }

    private static RestClient createClient(String nodeRedUrl) {
        var factory = new JdkClientHttpRequestFactory(
            HttpClient.newBuilder()
                // Node-RED uses HTTP/1.1; avoid a cleartext HTTP/2 (h2c) upgrade.
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(2)).build());
        factory.setReadTimeout(Duration.ofSeconds(3));
        return RestClient.builder().baseUrl(nodeRedUrl).requestFactory(factory).build();
    }

    public synchronized PumpState start(Long alertId, String controlledBy) {
        if (nodeRedEnabled) return dispatch("ON", alertId, controlledBy);
        Instant now = Instant.now();
        state.set(new PumpState(true, alertId, controlledBy, now,
            now.plusSeconds(maxRunSeconds), now, "Bơm đang chạy (mô phỏng nội bộ)"));
        return state.get();
    }

    public synchronized PumpState stop(Long alertId, String controlledBy, String reason) {
        if (nodeRedEnabled) return dispatch("OFF", alertId, controlledBy);
        PumpState current = state.get();
        state.set(new PumpState(false, alertId != null ? alertId : current.alertId(),
            controlledBy, current.startedAt(), null, Instant.now(), reason + " (mô phỏng)"));
        return state.get();
    }

    private PumpState dispatch(String command, Long alertId, String controlledBy) {
        Instant now = Instant.now();
        PumpState current = state.get();
        latestCommand = new SimulationCommand(UUID.randomUUID().toString(), command,
            alertId != null ? alertId : current.alertId(),
            "ON".equals(command) ? maxRunSeconds : 0, !hardwareEnabled, now.plusSeconds(maxRunSeconds));
        phase = "pending";
        // Keep the last confirmed state until matching simulated feedback is received.
        state.set(new PumpState(current.running(), latestCommand.alertId(), controlledBy,
            current.startedAt(), "ON".equals(command) ? latestCommand.expiresAt() : current.stopsAt(),
            now, "Đang gửi yêu cầu " + command + (hardwareEnabled ? " tới thiết bị" : " (mô phỏng)")));
        try {
            JsonNode reply = nodeRed.post().uri(hardwareEnabled ? "/firewatch/hardware/pump/command" : "/firewatch/simulation/pump/command")
                .contentType(MediaType.APPLICATION_JSON).body(latestCommand)
                .retrieve().body(JsonNode.class);
            if (reply == null || !reply.path("accepted").asBoolean()
                    || !reply.has("simulation") || reply.path("simulation").asBoolean() == hardwareEnabled
                    || !latestCommand.commandId().equals(reply.path("commandId").asText())) {
                throw new IllegalStateException("Invalid Node-RED acknowledgement");
            }
            state.set(new PumpState(current.running(), latestCommand.alertId(), controlledBy,
                current.startedAt(), state.get().stopsAt(), Instant.now(),
                "ON".equals(command) ? "Đã gửi yêu cầu phun nước. Đang chờ thiết bị xác nhận."
                    : "Đã gửi yêu cầu dừng. Đang chờ thiết bị xác nhận."));
        } catch (Exception error) {
            phase = "error";
            state.set(new PumpState(current.running(), latestCommand.alertId(), controlledBy,
                current.startedAt(), current.stopsAt(), Instant.now(),
                "Chưa gửi được yêu cầu tới thiết bị. Kiểm tra kết nối."));
            log.warn("Node-RED simulation command failed: {}", error.getClass().getSimpleName());
            Throwable cause = error;
            while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
            log.warn("Node-RED transport root cause: {}", cause.getClass().getSimpleName());
            throw new IllegalStateException("Không gửi được lệnh tới Node-RED. Kiểm tra flow và container.");
        }
        return state.get();
    }

    public synchronized boolean acceptFeedback(SimulationFeedback feedback) {
        if (!nodeRedEnabled || latestCommand == null || !(hardwareEnabled ? ("pending".equals(phase) || "confirmed".equals(phase)) : "pending".equals(phase))
                || feedback.simulation() == hardwareEnabled
                || !latestCommand.commandId().equals(feedback.commandId())
                || (!hardwareEnabled && ("ON".equals(latestCommand.command()) != feedback.running()))
                || (hardwareEnabled && feedback.running() && !"ON".equals(latestCommand.command()))
                || ((!hardwareEnabled || feedback.running()) && !Instant.now().isBefore(latestCommand.expiresAt()))) {
            return false;
        }
        PumpState current = state.get();
        Instant now = Instant.now();
        state.set(new PumpState(feedback.running(), latestCommand.alertId(), current.controlledBy(),
            feedback.running() ? now : current.startedAt(),
            feedback.running() ? latestCommand.expiresAt() : null, now,
            hardwareEnabled
                ? (feedback.running() ? "ESP đã xác nhận bật relay." : "ESP đã xác nhận tắt relay.")
                : (feedback.running() ? "Thiết bị MÔ PHỎNG xác nhận ON; không có bơm thật"
                                      : "Thiết bị MÔ PHỎNG xác nhận OFF; không có bơm thật")));
        phase = "confirmed";
        return true;
    }

    public boolean hardwareEnabled() { return hardwareEnabled; }

    public PumpState status() { return state.get(); }

    public synchronized Map<String, Object> connectionStatus() {
        return Map.of("enabled", nodeRedEnabled, "phase", phase,
            "latestCommand", latestCommand == null ? Map.of() : latestCommand);
    }

    @Scheduled(fixedDelay = 500)
    synchronized void autoStop() {
        PumpState current = state.get();
        if (!nodeRedEnabled) {
            if (current.running() && current.stopsAt() != null
                    && !Instant.now().isBefore(current.stopsAt())) {
                stop(current.alertId(), "system", "Bơm đã tự ngắt sau thời gian giới hạn");
            }
            return;
        }
        if (latestCommand == null || Instant.now().isBefore(latestCommand.expiresAt())) return;
        if (hardwareEnabled && !current.running() && "confirmed".equals(phase)) return;
        if ("ON".equals(latestCommand.command()) && !"error".equals(phase)) {
            // Also cancel an ON that has never received simulated feedback.
            try {
                dispatch("OFF", current.alertId(), "system");
            } catch (IllegalStateException ignored) {
                // Error state is exposed by the status API; do not claim a confirmed stop.
            }
        } else if ("pending".equals(phase)) {
            phase = "timeout";
            state.set(new PumpState(current.running(), current.alertId(), current.controlledBy(),
                current.startedAt(), current.stopsAt(), Instant.now(),
                "Hết hạn chờ phản hồi mô phỏng; chưa xác nhận được trạng thái"));
        }
    }

    public Map<String, Object> capabilities() {
        return Map.of("mode", hardwareEnabled ? "hardware" : "simulation", "mqttEnabled", nodeRedEnabled,
            "nodeRedEnabled", nodeRedEnabled, "hardwareEnabled", hardwareEnabled,
            "maxRunSeconds", maxRunSeconds);
    }
}
