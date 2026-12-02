package vn.firewatch.alert;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.http.client.MockClientHttpRequest;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;

class PumpNodeRedIntegrationTest {
    private MockRestServiceServer server;
    private PumpControlService pump;
    private RestClient client;
    private final ObjectMapper json = new ObjectMapper();
    private final AtomicReference<String> sentCommand = new AtomicReference<>();

    @BeforeEach
    void setUp() {
        var builder = RestClient.builder().baseUrl("http://node-red:1880");
        server = MockRestServiceServer.bindTo(builder).build();
        client = builder.build();
        pump = new PumpControlService(15, true, client);
    }

    private void expectCommand(boolean success) {
        expectCommand(success, false);
    }

    private void expectCommand(boolean success, boolean hardware) {
        server.expect(requestTo("http://node-red:1880/firewatch/" + (hardware ? "hardware" : "simulation") + "/pump/command"))
            .andRespond(request -> {
                String body = ((MockClientHttpRequest) request).getBodyAsString();
                sentCommand.set(body);
                String commandId = json.readTree(body).path("commandId").asText();
                return withStatus(success ? HttpStatus.ACCEPTED : HttpStatus.SERVICE_UNAVAILABLE)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body("{\"accepted\":true,\"simulation\":" + (!hardware) + ",\"commandId\":\"" + commandId + "\"}")
                    .createResponse(request);
            });
    }

    @Test
    void confirmsOnlyMatchingSimulatedFeedbackAndForwardsStop() throws Exception {
        expectCommand(true);
        expectCommand(true);
        assertFalse(pump.start(7L, "tester").running(), "HTTP acceptance is not device confirmation");
        var command = json.readTree(sentCommand.get());
        assertTrue(command.path("expiresAt").isTextual(), "Node-RED Date.parse requires an ISO date string");
        assertTrue(java.time.Instant.parse(command.path("expiresAt").asText()).isAfter(java.time.Instant.now()));
        assertTrue(command.path("simulation").asBoolean());
        assertEquals("ON", command.path("command").asText());
        assertEquals(15, command.path("durationSeconds").asInt());
        String onId = command.path("commandId").asText();
        assertFalse(pump.acceptFeedback(new PumpControlService.SimulationFeedback("stale", true, true)));
        assertFalse(pump.acceptFeedback(new PumpControlService.SimulationFeedback(onId, true, false)));
        assertFalse(pump.acceptFeedback(new PumpControlService.SimulationFeedback(onId, false, true)));
        assertTrue(pump.acceptFeedback(new PumpControlService.SimulationFeedback(onId, true, true)));
        assertTrue(pump.status().running());
        assertFalse(pump.acceptFeedback(new PumpControlService.SimulationFeedback(onId, true, true)));

        pump.stop(7L, "tester", "stop");
        var off = json.readTree(sentCommand.get());
        assertEquals("OFF", off.path("command").asText());
        assertTrue(pump.status().running(), "Do not claim stopped before confirmation");
        assertFalse(pump.acceptFeedback(new PumpControlService.SimulationFeedback(onId, true, true)));
        assertTrue(pump.acceptFeedback(new PumpControlService.SimulationFeedback(off.path("commandId").asText(), false, true)));
        assertFalse(pump.status().running());
        server.verify();
    }

    @Test
    void rejectsFailedTransportInsteadOfPretendingPumpStarted() {
        expectCommand(false);
        assertThrows(IllegalStateException.class, () -> pump.start(7L, "tester"));
        assertFalse(pump.status().running());
        assertEquals("error", pump.connectionStatus().get("phase"));
        server.verify();
    }

    @Test
    void expiresUnconfirmedOnAndForwardsAutomaticOff() throws Exception {
        pump = new PumpControlService(1, true, client);
        expectCommand(true);
        expectCommand(true);
        pump.start(1L, "tester");
        String expiredId = json.readTree(sentCommand.get()).path("commandId").asText();
        Thread.sleep(1100);
        assertFalse(pump.acceptFeedback(new PumpControlService.SimulationFeedback(expiredId, true, true)));
        pump.autoStop();
        assertEquals("OFF", json.readTree(sentCommand.get()).path("command").asText());
        assertEquals("pending", pump.connectionStatus().get("phase"));
        assertFalse(pump.status().running());
        server.verify();
    }

    @Test
    void hardwareUsesSeparateEndpointRejectsFakeFeedbackAndAcceptsDeviceAutoOff() throws Exception {
        pump = new PumpControlService(60, true, client, true);
        expectCommand(true, true);
        pump.start(1L, "tester");
        var command = json.readTree(sentCommand.get());
        assertFalse(command.path("simulation").asBoolean());
        assertEquals(5, command.path("durationSeconds").asInt());
        assertEquals(true, pump.capabilities().get("hardwareEnabled"));
        String id = command.path("commandId").asText();
        assertFalse(pump.acceptFeedback(new PumpControlService.SimulationFeedback(id, true, true)));
        assertFalse(pump.acceptFeedback(new PumpControlService.SimulationFeedback("old-id", true, false)));
        assertTrue(pump.acceptFeedback(new PumpControlService.SimulationFeedback(id, true, false)));
        assertTrue(pump.status().running());
        assertTrue(pump.acceptFeedback(new PumpControlService.SimulationFeedback(id, false, false)));
        assertFalse(pump.status().running());
        server.verify();
    }

    @Test
    void oldInternalSimulationStillWorksWhenIntegrationDisabled() {
        var internal = new PumpControlService(5, false, RestClient.create());
        assertTrue(internal.start(1L, "tester").running());
        assertFalse(internal.stop(1L, "tester", "test").running());
    }
}
