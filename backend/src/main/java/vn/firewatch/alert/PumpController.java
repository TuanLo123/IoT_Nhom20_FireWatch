package vn.firewatch.alert;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
@RequestMapping("/api/pump")
public class PumpController {
    private final PumpControlService pump;

    public PumpController(PumpControlService pump) {
        this.pump = pump;
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return Map.of(
            "state", pump.status(),
            "capabilities", pump.capabilities(),
            "nodeRed", pump.connectionStatus()
        );
    }

    public record TestCommand(String command, Long alertId) {}

    @PostMapping("/simulation/command")
    public ResponseEntity<?> command(@RequestBody TestCommand request) {
        if (pump.hardwareEnabled()) return ResponseEntity.status(409).body(Map.of("error", "Simulation API disabled in hardware mode; use Telegram"));
        try {
            if ("ON".equals(request.command())) return ResponseEntity.ok(pump.start(request.alertId(), "simulation-api"));
            if ("OFF".equals(request.command())) return ResponseEntity.ok(pump.stop(request.alertId(), "simulation-api", "Dừng mô phỏng"));
            return ResponseEntity.badRequest().body(Map.of("error", "command phải là ON hoặc OFF"));
        } catch (IllegalStateException error) {
            return ResponseEntity.status(502).body(Map.of("error", error.getMessage()));
        }
    }

    @PostMapping("/simulation/feedback")
    public ResponseEntity<?> feedback(@RequestBody PumpControlService.SimulationFeedback feedback) {
        if (pump.hardwareEnabled()) return ResponseEntity.status(409).body(Map.of("accepted", false));
        if (!pump.acceptFeedback(feedback)) {
            return ResponseEntity.status(409).body(Map.of("accepted", false,
                "error", "Phản hồi sai ID, sai trạng thái, đã xử lý hoặc hết hạn"));
        }
        return ResponseEntity.ok(Map.of("accepted", true, "simulation", true, "state", pump.status()));
    }

    @PostMapping("/hardware/feedback")
    public ResponseEntity<?> hardwareFeedback(@RequestBody PumpControlService.SimulationFeedback feedback) {
        if (!pump.hardwareEnabled() || feedback.simulation() || !pump.acceptFeedback(feedback)) {
            return ResponseEntity.status(409).body(Map.of("accepted", false));
        }
        return ResponseEntity.ok(Map.of("accepted", true, "simulation", false, "state", pump.status()));
    }
}
