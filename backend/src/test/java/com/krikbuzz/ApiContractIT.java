package com.krikbuzz;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.http.*;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Full Section 3 API contract test against real PostgreSQL via Testcontainers.
 * Automatically runs in CI and whenever Docker is available locally.
 */
@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@Testcontainers(disabledWithoutDocker = true)
class ApiContractIT {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17-alpine");

    @DynamicPropertySource
    static void props(DynamicPropertyRegistry registry) {
        registry.add("app.simulator.enabled", () -> "false");
        registry.add("app.ai.enabled", () -> "false");
        registry.add("app.admin.email", () -> "admin@krikbuzz.test");
        registry.add("app.admin.password", () -> "AdminStrongPass123!");
        registry.add("app.jwt.secret", () -> "test-only-super-secure-secret-at-least-32-bytes-long!");
    }

    @LocalServerPort
    int port;

    @Autowired
    JsonMapper jsonMapper;

    private RestClient client() {
        return RestClient.builder().baseUrl("http://localhost:" + port).build();
    }

    @Test
    void fullApiContract() throws Exception {
        var http = client();

        // 1. Health exact shape
        String health = http.get().uri("/api/health").retrieve().body(String.class);
        assertEquals("{\"status\":\"ok\"}", health.replaceAll("\\s+", ""));

        // 2. Signup ignores role field & forces FAN
        String signupBody = http.post().uri("/api/auth/signup")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "Fan1@Example.com", "password", "password123", "name", "Fan One", "role", "ADMIN"))
                .retrieve().body(String.class);
        JsonNode fanJson = jsonMapper.readTree(signupBody);
        assertEquals("FAN", fanJson.path("user").path("role").asText());
        String fanToken = fanJson.path("token").asText();
        assertFalse(fanToken.isBlank());

        // 3. Duplicate email (case-insensitive) -> 409
        var dupEx = assertThrows(HttpClientErrorException.class, () ->
                http.post().uri("/api/auth/signup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("email", "fan1@example.com", "password", "password123", "name", "Dup"))
                        .retrieve().toBodilessEntity()
        );
        assertEquals(HttpStatus.CONFLICT, dupEx.getStatusCode());

        // 4. Admin login
        String adminLogin = http.post().uri("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("email", "admin@krikbuzz.test", "password", "AdminStrongPass123!"))
                .retrieve().body(String.class);
        String adminToken = jsonMapper.readTree(adminLogin).path("token").asText();

        // 5. Fan gets 403 on simulate; unauth gets 401
        assertEquals(HttpStatus.UNAUTHORIZED, assertThrows(HttpClientErrorException.class, () ->
                http.post().uri("/api/matches/demo/simulate")
                        .contentType(MediaType.APPLICATION_JSON).body(Map.of("count", 1))
                        .retrieve().toBodilessEntity()).getStatusCode());
        assertEquals(HttpStatus.FORBIDDEN, assertThrows(HttpClientErrorException.class, () ->
                http.post().uri("/api/matches/demo/simulate")
                        .header("Authorization", "Bearer " + fanToken)
                        .contentType(MediaType.APPLICATION_JSON).body(Map.of("count", 1))
                        .retrieve().toBodilessEntity()).getStatusCode());

        // 6. Matches includes demo
        String matches = http.get().uri("/api/matches").retrieve().body(String.class);
        assertTrue(matches.contains("\"demo\""));

        // 7. Unknown match -> 404
        assertEquals(HttpStatus.NOT_FOUND, assertThrows(HttpClientErrorException.class, () ->
                http.get().uri("/api/matches/does-not-exist/balls").retrieve().toBodilessEntity()).getStatusCode());

        // 8. Admin simulates 2 balls
        String simResp = http.post().uri("/api/matches/demo/simulate")
                .header("Authorization", "Bearer " + adminToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("count", 2))
                .retrieve().body(String.class);
        assertEquals(2, jsonMapper.readTree(simResp).path("count").asInt());

        // 9. Balls replay ?since=1 returns seq 2 only
        String ballsResp = http.get().uri("/api/matches/demo/balls?since=1").retrieve().body(String.class);
        JsonNode ballsArr = jsonMapper.readTree(ballsResp).path("balls");
        assertEquals(1, ballsArr.size());
        assertEquals(2, ballsArr.get(0).path("seq").asLong());
        assertEquals("ball", ballsArr.get(0).path("type").asText());

        // 10. Prediction: over 1 is locked (409), over 2 accepted (201), duplicate over 2 -> 409
        assertEquals(HttpStatus.CONFLICT, assertThrows(HttpClientErrorException.class, () ->
                http.post().uri("/api/matches/demo/predictions")
                        .header("Authorization", "Bearer " + fanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("innings", 1, "over", 1, "bucket", "6-10"))
                        .retrieve().toBodilessEntity()).getStatusCode());

        var predOk = http.post().uri("/api/matches/demo/predictions")
                .header("Authorization", "Bearer " + fanToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("innings", 1, "over", 2, "bucket", "6-10"))
                .retrieve().toBodilessEntity();
        assertEquals(HttpStatus.CREATED, predOk.getStatusCode());

        assertEquals(HttpStatus.CONFLICT, assertThrows(HttpClientErrorException.class, () ->
                http.post().uri("/api/matches/demo/predictions")
                        .header("Authorization", "Bearer " + fanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("innings", 1, "over", 2, "bucket", "0-5"))
                        .retrieve().toBodilessEntity()).getStatusCode());

        // 11. Chat: abuse -> 422, 6th message -> 429
        assertEquals(HttpStatus.UNPROCESSABLE_CONTENT, assertThrows(HttpClientErrorException.class, () ->
                http.post().uri("/api/matches/demo/chat")
                        .header("Authorization", "Bearer " + fanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("text", "you are a f*cking cheat"))
                        .retrieve().toBodilessEntity()).getStatusCode());

        // 1 message already hit rate limiter above? No, 1st slot consumed; 4 more allowed, 6th -> 429
        for (int i = 0; i < 4; i++) {
            http.post().uri("/api/matches/demo/chat")
                    .header("Authorization", "Bearer " + fanToken)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("text", "Great shot #" + i))
                    .retrieve().toBodilessEntity();
        }
        assertEquals(HttpStatus.TOO_MANY_REQUESTS, assertThrows(HttpClientErrorException.class, () ->
                http.post().uri("/api/matches/demo/chat")
                        .header("Authorization", "Bearer " + fanToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body(Map.of("text", "Too fast"))
                        .retrieve().toBodilessEntity()).getStatusCode());

        // 12. Ask: grounded score + unsupported refusal
        String askScore = http.post().uri("/api/matches/demo/ask")
                .header("Authorization", "Bearer " + fanToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("question", "What is the score?"))
                .retrieve().body(String.class);
        assertTrue(jsonMapper.readTree(askScore).path("answer").asText().contains("/"));

        String askRefusal = http.post().uri("/api/matches/demo/ask")
                .header("Authorization", "Bearer " + fanToken)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("question", "Who will win tomorrow?"))
                .retrieve().body(String.class);
        assertTrue(jsonMapper.readTree(askRefusal).path("answer").asText().toLowerCase().contains("factual"));
    }
}
