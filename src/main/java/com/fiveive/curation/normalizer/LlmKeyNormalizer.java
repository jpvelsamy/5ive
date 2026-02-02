package com.fiveive.curation.normalizer;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiveive.curation.config.CurationConfiguration;
import com.fiveive.curation.config.CurationConfiguration.LlmConfig;
import com.fiveive.curation.model.KeyCategory;
import com.fiveive.curation.model.NormalizedKey;
import com.fiveive.vlm.adapter.ClaudeVlmAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * LLM-based key normalizer using Claude for semantic understanding.
 * Provides better normalization for complex or domain-specific keys.
 */
@Component
@Primary
public class LlmKeyNormalizer implements KeyNormalizer {

    private static final Logger log = LoggerFactory.getLogger(LlmKeyNormalizer.class);

    private static final String NORMALIZATION_PROMPT = """
        You are a key normalization assistant for document extraction.

        Given these keys extracted from a financial/business document, normalize each to a canonical form.

        Rules:
        1. canonical_key: lowercase, underscore_separated, no special chars
        2. category: one of METADATA, FINANCIAL, DATE, IDENTIFIER
           - METADATA: company name, document type, title, author
           - FINANCIAL: amounts, totals, balances, reserves, capital, profit, loss
           - DATE: dates, periods, fiscal years, quarters
           - IDENTIFIER: IDs, codes, references, account numbers
        3. confidence: 0.0-1.0 based on how certain you are

        Input keys:
        %s

        Return ONLY valid JSON (no markdown):
        {
          "normalizations": [
            {"original": "Company Name", "canonical": "company_name", "category": "METADATA", "confidence": 0.95}
          ]
        }
        """;

    private final LlmConfig config;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final String apiKey;
    private final RuleBasedKeyNormalizer fallback;

    // Cache for normalized keys
    private final Map<String, NormalizedKey> cache = new ConcurrentHashMap<>();

    public LlmKeyNormalizer(
            CurationConfiguration curationConfig,
            ObjectMapper objectMapper,
            RuleBasedKeyNormalizer fallback) {
        this.config = curationConfig.getKeyNormalization().getLlm();
        this.objectMapper = objectMapper;
        this.fallback = fallback;
        this.apiKey = System.getenv("ANTHROPIC_API_KEY");
        this.httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(30))
            .build();

        log.info("LlmKeyNormalizer initialized. Available: {}", isAvailable());
    }

    @Override
    public NormalizedKey normalize(String key) {
        if (key == null || key.isBlank()) {
            return NormalizedKey.unknown("");
        }

        // Check cache
        if (config.isCacheEnabled() && cache.containsKey(key)) {
            return cache.get(key);
        }

        // Single key - use batch with size 1
        List<NormalizedKey> results = normalizeBatch(List.of(key));
        return results.isEmpty() ? fallback.normalize(key) : results.get(0);
    }

    @Override
    public List<NormalizedKey> normalizeBatch(List<String> keys) {
        if (keys == null || keys.isEmpty()) {
            return List.of();
        }

        // Filter out cached keys
        List<String> uncachedKeys = keys.stream()
            .filter(k -> !cache.containsKey(k))
            .distinct()
            .collect(Collectors.toList());

        // If all cached, return from cache
        if (uncachedKeys.isEmpty()) {
            return keys.stream()
                .map(cache::get)
                .collect(Collectors.toList());
        }

        // Call LLM if available, otherwise fallback
        if (!isAvailable()) {
            log.debug("LLM not available, using fallback for {} keys", uncachedKeys.size());
            return fallback.normalizeBatch(keys);
        }

        try {
            // Process in batches
            List<NormalizedKey> results = new ArrayList<>();
            for (int i = 0; i < uncachedKeys.size(); i += config.getBatchSize()) {
                int end = Math.min(i + config.getBatchSize(), uncachedKeys.size());
                List<String> batch = uncachedKeys.subList(i, end);

                List<NormalizedKey> batchResults = callLlm(batch);
                results.addAll(batchResults);

                // Cache results
                for (int j = 0; j < batch.size() && j < batchResults.size(); j++) {
                    cache.put(batch.get(j), batchResults.get(j));
                }
            }

            // Map back to original order, including cached
            return keys.stream()
                .map(k -> cache.getOrDefault(k, fallback.normalize(k)))
                .collect(Collectors.toList());

        } catch (Exception e) {
            log.error("LLM normalization failed, using fallback: {}", e.getMessage());
            return fallback.normalizeBatch(keys);
        }
    }

    @Override
    public boolean areEquivalent(String key1, String key2) {
        NormalizedKey n1 = normalize(key1);
        NormalizedKey n2 = normalize(key2);
        return n1.canonicalKey().equals(n2.canonicalKey());
    }

    @Override
    public String getAdapterName() {
        return "llm";
    }

    @Override
    public boolean isAvailable() {
        return config.isEnabled() && apiKey != null && !apiKey.isBlank();
    }

    // =========================================================================
    // Private methods
    // =========================================================================

    private List<NormalizedKey> callLlm(List<String> keys) throws Exception {
        String keysJson = objectMapper.writeValueAsString(keys);
        String prompt = String.format(NORMALIZATION_PROMPT, keysJson);

        String requestBody = buildRequestBody(prompt);

        HttpRequest request = HttpRequest.newBuilder()
            .uri(URI.create("https://api.anthropic.com/v1/messages"))
            .header("Content-Type", "application/json")
            .header("x-api-key", apiKey)
            .header("anthropic-version", "2023-06-01")
            .timeout(Duration.ofSeconds(60))
            .POST(HttpRequest.BodyPublishers.ofString(requestBody))
            .build();

        HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());

        if (response.statusCode() != 200) {
            throw new RuntimeException("LLM API error: " + response.statusCode());
        }

        return parseResponse(response.body(), keys);
    }

    private String buildRequestBody(String prompt) throws Exception {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", config.getModel());
        body.put("max_tokens", config.getMaxTokens());
        body.put("temperature", config.getTemperature());
        body.put("messages", List.of(
            Map.of("role", "user", "content", prompt)
        ));
        return objectMapper.writeValueAsString(body);
    }

    private List<NormalizedKey> parseResponse(String responseBody, List<String> originalKeys) {
        try {
            var responseNode = objectMapper.readTree(responseBody);
            var contentArray = responseNode.get("content");
            if (contentArray == null || !contentArray.isArray() || contentArray.isEmpty()) {
                log.warn("Empty content in LLM response");
                return fallback.normalizeBatch(originalKeys);
            }

            String text = contentArray.get(0).get("text").asText();

            // Extract JSON from response (in case there's extra text)
            int jsonStart = text.indexOf('{');
            int jsonEnd = text.lastIndexOf('}') + 1;
            if (jsonStart < 0 || jsonEnd <= jsonStart) {
                log.warn("No JSON found in LLM response");
                return fallback.normalizeBatch(originalKeys);
            }

            String jsonText = text.substring(jsonStart, jsonEnd);
            NormalizationResponse normResponse = objectMapper.readValue(
                jsonText, NormalizationResponse.class);

            // Map results back to original keys
            Map<String, NormalizationEntry> entryMap = new HashMap<>();
            for (NormalizationEntry entry : normResponse.normalizations) {
                entryMap.put(entry.original, entry);
            }

            return originalKeys.stream()
                .map(key -> {
                    NormalizationEntry entry = entryMap.get(key);
                    if (entry != null) {
                        KeyCategory category = parseCategory(entry.category);
                        return new NormalizedKey(
                            entry.canonical,
                            key,
                            category,
                            entry.confidence
                        );
                    }
                    return fallback.normalize(key);
                })
                .collect(Collectors.toList());

        } catch (Exception e) {
            log.error("Failed to parse LLM response: {}", e.getMessage());
            return fallback.normalizeBatch(originalKeys);
        }
    }

    private KeyCategory parseCategory(String category) {
        try {
            return KeyCategory.valueOf(category.toUpperCase());
        } catch (Exception e) {
            return KeyCategory.UNKNOWN;
        }
    }

    // Response DTOs
    @JsonIgnoreProperties(ignoreUnknown = true)
    private static class NormalizationResponse {
        public List<NormalizationEntry> normalizations = List.of();
    }

    @JsonIgnoreProperties(ignoreUnknown = true)
    private static class NormalizationEntry {
        public String original;
        public String canonical;
        public String category;
        public double confidence;
    }
}
