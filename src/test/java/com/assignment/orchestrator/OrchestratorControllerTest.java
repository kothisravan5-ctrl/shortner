package com.assignment.orchestrator;

import com.assignment.orchestrator.controller.OrchestratorController;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Direct (non-MockMvc) tests for OrchestratorController -- these call
 * the controller's methods straight, which is sufficient here since the
 * point being tested is "does triggering a scenario through this class
 * produce a correct summary," not Spring's request-mapping machinery
 * (that's already covered by ShortenerControllerMockMvcTest for the
 * shortener side).
 */
class OrchestratorControllerTest {

    private final OrchestratorController controller = new OrchestratorController();

    @Test
    void runningGreenfieldReturnsAllStagesSucceeded() {
        ResponseEntity<Map<String, Object>> response = controller.runScenario("greenfield");

        assertEquals(200, response.getStatusCode().value());
        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals("greenfield", body.get("scenario"));
        assertEquals(0L, body.get("failedTerminalEvents"),
                "a healthy greenfield run should have zero failed-terminal events");
        @SuppressWarnings("unchecked")
        var stages = (java.util.Set<String>) body.get("stages");
        assertTrue(stages.contains("release"), "release should be present among the completed stages");
    }

    @Test
    void runningGuardrailScenarioReturnsOneFailedTerminalEvent() {
        ResponseEntity<Map<String, Object>> response = controller.runScenario("guardrail");

        Map<String, Object> body = response.getBody();
        assertNotNull(body);
        assertEquals(1L, body.get("failedTerminalEvents"),
                "the guardrail scenario is specifically designed to have release blocked");
    }

    @Test
    void unknownScenarioReturns404WithAvailableList() {
        ResponseEntity<Map<String, Object>> response = controller.runScenario("does-not-exist");

        assertEquals(404, response.getStatusCode().value());
        @SuppressWarnings("unchecked")
        List<String> available = (List<String>) response.getBody().get("available");
        assertTrue(available.contains("greenfield"));
        assertTrue(available.contains("resilience"));
    }

    @Test
    void listRunsIncludesEveryTriggeredScenario() {
        controller.runScenario("greenfield");
        List<Map<String, Object>> runs = controller.listRuns();
        assertTrue(runs.stream().anyMatch(r -> "greenfield".equals(r.get("scenario"))),
                "listRuns should include the run just triggered");
    }

    @Test
    void fleetMetricsReflectsRegisteredRuns() {
        controller.runScenario("resilience");
        Map<String, Object> metrics = controller.fleetMetrics();
        assertTrue(((Number) metrics.get("runs")).intValue() >= 1);
    }
}
