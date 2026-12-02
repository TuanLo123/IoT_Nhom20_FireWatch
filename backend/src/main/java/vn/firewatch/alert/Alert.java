package vn.firewatch.alert;

import jakarta.persistence.*;
import java.time.Instant;

@Entity
public class Alert {
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;
    private String type;
    private double confidence;
    private String status;
    private Instant detectedAt;

    protected Alert() {}
    public Alert(String type, double confidence, String status, Instant detectedAt) {
        this.type = type; this.confidence = confidence; this.status = status; this.detectedAt = detectedAt;
    }
    public Long getId() { return id; }
    public String getType() { return type; }
    public double getConfidence() { return confidence; }
    public String getStatus() { return status; }
    public Instant getDetectedAt() { return detectedAt; }
}
