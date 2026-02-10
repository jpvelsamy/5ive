package com.fiveive.vlm.adapter;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import com.fiveive.vlm.VlmExtractionService;
import com.fiveive.vlm.config.VlmConfiguration;
import com.fiveive.vlm.model.*;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.concurrent.*;

/**
 * Claude SDK implementation of VlmExtractionService.
 * Uses direct HTTP calls to the Anthropic API for vision capabilities.
 */
@Component
public class ClaudeVlmAdapter implements VlmExtractionService {

    private static final Logger log = LoggerFactory.getLogger(ClaudeVlmAdapter.class);
    private static final String ANTHROPIC_API_URL = "https://api.anthropic.com/v1/messages";
    private static final String ANTHROPIC_VERSION = "2023-06-01";

    private final VlmConfiguration config;
    private final ObjectMapper objectMapper;
    private HttpClient httpClient;
    private ExecutorService executorService;
    private String apiKey;

    public ClaudeVlmAdapter(VlmConfiguration config, ObjectMapper objectMapper) {
        this.config = config;
        this.objectMapper = objectMapper;
    }

    @PostConstruct
    public void init() {
        this.apiKey = resolveApiKey();
        if (apiKey != null && !apiKey.isBlank()) {
            this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(config.getClaude().getTimeoutSeconds()))
                .build();
            log.info("Claude VLM adapter ready — model: {}", config.getClaude().getDefaultModel());
        } else {
            log.warn("Claude VLM adapter has no API key — service will be unavailable");
        }

        // Initialize executor for batch processing
        int batchSize = config.getBatch().getBatchSize();
        this.executorService = Executors.newFixedThreadPool(Math.max(1, batchSize));
        log.info("Batch processing ready — parallel size: {}", batchSize);
    }

    @Override
    public <T> VlmExtractionResponse<T> extract(VlmExtractionRequest request, Class<T> responseType) {
        long startTime = System.currentTimeMillis();

        if (!isAvailable()) {
            return VlmExtractionResponse.failure(
                "Claude VLM service is not available. Check API key configuration.",
                System.currentTimeMillis() - startTime,
                request.pageNumber()
            );
        }

        try {
            // Build the request body
            String requestBody = buildRequestBody(request);

            // Execute the API call
            log.debug("Sending extraction request for page {} to Claude", request.pageNumber());
            HttpRequest httpRequest = HttpRequest.newBuilder()
                .uri(URI.create(ANTHROPIC_API_URL))
                .header("Content-Type", "application/json")
                .header("x-api-key", apiKey)
                .header("anthropic-version", ANTHROPIC_VERSION)
                .POST(HttpRequest.BodyPublishers.ofString(requestBody))
                .timeout(Duration.ofSeconds(config.getClaude().getTimeoutSeconds()))
                .build();

            HttpResponse<String> httpResponse = httpClient.send(httpRequest, HttpResponse.BodyHandlers.ofString());
            long latencyMs = System.currentTimeMillis() - startTime;

            // Parse the response
            JsonNode responseJson = objectMapper.readTree(httpResponse.body());

            // Check for errors
            if (httpResponse.statusCode() != 200) {
                String errorMsg = responseJson.has("error")
                    ? responseJson.get("error").get("message").asText()
                    : "HTTP " + httpResponse.statusCode();
                log.error("Claude API error for page {}: {}", request.pageNumber(), errorMsg);
                return VlmExtractionResponse.failure(errorMsg, latencyMs, request.pageNumber());
            }

            // Extract text from response
            String rawResponse = extractTextFromResponse(responseJson);

            // Get token usage
            JsonNode usage = responseJson.get("usage");
            int inputTokens = usage.get("input_tokens").asInt();
            int outputTokens = usage.get("output_tokens").asInt();
            String model = responseJson.get("model").asText();

            log.debug("Received response for page {} in {}ms, tokens: in={}, out={}",
                request.pageNumber(), latencyMs, inputTokens, outputTokens);

            // Parse the response to the target type
            T data = null;

            if (responseType == String.class) {
                @SuppressWarnings("unchecked")
                T stringData = (T) rawResponse;
                data = stringData;
            } else {
                try {
                    // Try to extract JSON from the response (Claude may wrap it in markdown)
                    String jsonContent = extractJsonFromResponse(rawResponse);
                    data = objectMapper.readValue(jsonContent, responseType);
                } catch (Exception e) {
                    String errorMessage = "Failed to parse response as " + responseType.getSimpleName() + ": " + e.getMessage();
                    log.warn("JSON parsing failed for page {}: {}", request.pageNumber(), errorMessage);
                    return VlmExtractionResponse.partialFailure(
                        rawResponse, errorMessage,
                        inputTokens, outputTokens,
                        latencyMs, model, request.pageNumber()
                    );
                }
            }

            return VlmExtractionResponse.success(
                data, rawResponse, inputTokens, outputTokens,
                latencyMs, model, request.pageNumber()
            );

        } catch (Exception e) {
            long latencyMs = System.currentTimeMillis() - startTime;
            log.error("Extraction failed for page {}: {}", request.pageNumber(), e.getMessage(), e);
            return VlmExtractionResponse.failure(
                "API call failed: " + e.getMessage(),
                latencyMs,
                request.pageNumber()
            );
        }
    }

    @Override
    public VlmExtractionResponse<String> extractText(VlmExtractionRequest request) {
        return extract(request, String.class);
    }

    @Override
    public <T> VlmBatchExtractionResponse<T> extractBatch(VlmBatchExtractionRequest request, Class<T> responseType) {
        log.info("Processing {} page images from {}",
            request.images().size(), request.sourceDocument());

        List<VlmExtractionResponse<T>> responses = new ArrayList<>();
        int batchSize = config.getBatch().getBatchSize();

        if (batchSize <= 1) {
            // Sequential processing
            for (VlmBatchExtractionRequest.ImagePage imagePage : request.images()) {
                VlmExtractionRequest singleRequest = VlmExtractionRequest.builder()
                    .imageData(imagePage.imageData())
                    .mediaType(imagePage.mediaType())
                    .prompt(request.prompt())
                    .systemPrompt(request.systemPrompt())
                    .maxOutputTokens(request.maxOutputTokens())
                    .temperature(request.temperature())
                    .modelId(request.modelId())
                    .pageNumber(imagePage.pageNumber())
                    .sourceDocument(request.sourceDocument())
                    .build();

                responses.add(extract(singleRequest, responseType));
            }
        } else {
            // Parallel processing with batch size
            List<CompletableFuture<VlmExtractionResponse<T>>> futures = new ArrayList<>();

            for (VlmBatchExtractionRequest.ImagePage imagePage : request.images()) {
                VlmExtractionRequest singleRequest = VlmExtractionRequest.builder()
                    .imageData(imagePage.imageData())
                    .mediaType(imagePage.mediaType())
                    .prompt(request.prompt())
                    .systemPrompt(request.systemPrompt())
                    .maxOutputTokens(request.maxOutputTokens())
                    .temperature(request.temperature())
                    .modelId(request.modelId())
                    .pageNumber(imagePage.pageNumber())
                    .sourceDocument(request.sourceDocument())
                    .build();

                futures.add(CompletableFuture.supplyAsync(
                    () -> extract(singleRequest, responseType),
                    executorService
                ));
            }

            // Wait for all to complete
            CompletableFuture.allOf(futures.toArray(new CompletableFuture[0])).join();

            for (CompletableFuture<VlmExtractionResponse<T>> future : futures) {
                try {
                    responses.add(future.get());
                } catch (Exception e) {
                    log.error("Failed to get batch result: {}", e.getMessage());
                }
            }
        }

        VlmBatchExtractionResponse<T> batchResponse = VlmBatchExtractionResponse.fromResponses(
            responses, request.sourceDocument()
        );

        log.info("All pages processed — {}/{} successful, tokens used: in={}, out={}",
            batchResponse.successCount(), batchResponse.totalProcessed(),
            batchResponse.totalInputTokens(), batchResponse.totalOutputTokens());

        return batchResponse;
    }

    @Override
    public boolean isAvailable() {
        return httpClient != null && apiKey != null && !apiKey.isBlank();
    }

    /**
     * Update the API key at runtime. Reinitializes the HTTP client if the key is valid.
     * This allows providing an API key via shell command without restarting the application.
     */
    public void updateApiKey(String newApiKey) {
        if (newApiKey == null || newApiKey.isBlank()) {
            log.warn("Attempted to update API key with null/blank value — ignoring");
            return;
        }
        this.apiKey = newApiKey;
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(config.getClaude().getTimeoutSeconds()))
            .build();
        log.info("API key updated at runtime — Claude VLM adapter is now available");
    }

    @Override
    public String getProviderName() {
        return "Claude";
    }

    private String resolveApiKey() {
        // Priority: config > env var
        String key = config.getClaude().getApiKey();
        if (key == null || key.isBlank()) {
            key = System.getenv("ANTHROPIC_API_KEY");
        }
        return key;
    }

    private String buildRequestBody(VlmExtractionRequest request) throws IOException {
        ObjectNode root = objectMapper.createObjectNode();

        root.put("model", request.modelId());
        root.put("max_tokens", request.maxOutputTokens());

        // Add system prompt if provided
        if (request.systemPrompt() != null && !request.systemPrompt().isBlank()) {
            root.put("system", request.systemPrompt());
        }

        // Build messages array
        ArrayNode messages = root.putArray("messages");
        ObjectNode userMessage = messages.addObject();
        userMessage.put("role", "user");

        // Build content array with image and text
        ArrayNode content = userMessage.putArray("content");

        // Add image content block
        ObjectNode imageBlock = content.addObject();
        imageBlock.put("type", "image");
        ObjectNode source = imageBlock.putObject("source");
        source.put("type", "base64");
        source.put("media_type", request.mediaType());
        source.put("data", Base64.getEncoder().encodeToString(request.imageData()));

        // Add text content block
        ObjectNode textBlock = content.addObject();
        textBlock.put("type", "text");
        textBlock.put("text", request.prompt());

        return objectMapper.writeValueAsString(root);
    }

    private String extractTextFromResponse(JsonNode responseJson) {
        StringBuilder text = new StringBuilder();
        JsonNode content = responseJson.get("content");
        if (content != null && content.isArray()) {
            for (JsonNode block : content) {
                if ("text".equals(block.get("type").asText())) {
                    text.append(block.get("text").asText());
                }
            }
        }
        return text.toString();
    }

    private String extractJsonFromResponse(String rawResponse) {
        // Claude sometimes wraps JSON in markdown code blocks
        String trimmed = rawResponse.trim();

        // Remove markdown code blocks if present
        if (trimmed.startsWith("```json")) {
            trimmed = trimmed.substring(7);
        } else if (trimmed.startsWith("```")) {
            trimmed = trimmed.substring(3);
        }

        if (trimmed.endsWith("```")) {
            trimmed = trimmed.substring(0, trimmed.length() - 3);
        }

        return trimmed.trim();
    }
}
