package com.nexusai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Map;

@RestController
@RequestMapping("/api")
@CrossOrigin(origins = "*")
public class GenerateController {

    @Value("${GEMINI_API_KEY:}")
    private String geminiKey;

    private final HttpClient http = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(30))
            .build();

    private final ObjectMapper mapper = new ObjectMapper();

    // ============================================================
    // GENERATE ENDPOINT
    // ============================================================
    @PostMapping("/generate")
    public ResponseEntity<?> generate(@RequestBody GenerateRequest req) {
        try {
            if (req.getPrompt() == null || req.getPrompt().isBlank()) {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Prompt is required"));
            }

            String type = req.getType();
            if ("image".equals(type)) {
                return generateImage(req.getPrompt());
            } else if ("text".equals(type) || "code".equals(type)) {
                return generateText(req.getPrompt(), type);
            } else {
                return ResponseEntity.badRequest()
                        .body(Map.of("error", "Unknown type: " + type));
            }
        } catch (Exception e) {
            e.printStackTrace();
            return ResponseEntity.status(500)
                    .body(Map.of("error", e.getMessage()));
        }
    }

    // ============================================================
    // TEXT & CODE — via Gemini
    // ============================================================
    private ResponseEntity<?> generateText(String prompt, String type) throws Exception {
        String system = "code".equals(type)
                ? "You are a senior software engineer. Return only clean, runnable code with brief inline comments. Do not include explanations outside the code block."
                : "You are a professional content writer. Write clear, engaging, well-structured copy.";

        ObjectNode body = mapper.createObjectNode();
        body.put("model", "gemini-3.1-flash-lite");

        ArrayNode messages = mapper.createArrayNode();

        ObjectNode systemMsg = mapper.createObjectNode();
        systemMsg.put("role", "system");
        systemMsg.put("content", system);
        messages.add(systemMsg);

        ObjectNode userMsg = mapper.createObjectNode();
        userMsg.put("role", "user");
        userMsg.put("content", prompt);
        messages.add(userMsg);

        body.set("messages", messages);

        String responseBody = post(
                "https://generativelanguage.googleapis.com/v1beta/openai/chat/completions",
                body,
                geminiKey
        );

        JsonNode root = mapper.readTree(responseBody);
        String output = root.path("choices").path(0)
                            .path("message").path("content").asText();

        return ResponseEntity.ok(Map.of("output", output));
    }

    // ============================================================
    // IMAGE — via Pollinations
    // ============================================================
    private ResponseEntity<?> generateImage(String prompt) throws Exception {
        String encoded = URLEncoder.encode(prompt, StandardCharsets.UTF_8);
        String imageUrl = "https://image.pollinations.ai/prompt/" + encoded
                + "?width=1024&height=1024&nologo=true&seed="
                + (int)(Math.random() * 1_000_000);

        return ResponseEntity.ok(Map.of(
                "output", imageUrl,
                "is_image", true
        ));
    }

    // ============================================================
    // SHARED POST HELPER
    // ============================================================
    private String post(String url, ObjectNode body, String apiKey) throws Exception {
        HttpRequest request = HttpRequest.newBuilder()
                .uri(URI.create(url))
                .timeout(Duration.ofSeconds(60))
                .header("Authorization", "Bearer " + apiKey)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(mapper.writeValueAsString(body)))
                .build();

        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() >= 400) {
            throw new RuntimeException("API error " + response.statusCode()
                    + ": " + response.body());
        }
        return response.body();
    }
}