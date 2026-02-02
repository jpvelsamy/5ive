package com.fiveive.curation.strategy;

import com.fiveive.curation.model.*;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Strategy that uses LLM to arbitrate between conflicting values.
 * This is the fallback when other strategies cannot resolve conflicts.
 */
@Component
public class LlmArbitrationStrategy implements ConsolidationStrategy {

    private static final Logger log = LoggerFactory.getLogger(LlmArbitrationStrategy.class);

    private static final String ARBITRATION_PROMPT = """
        You are a document analyst tasked with resolving conflicting values extracted from a PDF document.

        Field: {fieldName}
        Category: {category}

        The following values were extracted from different pages:
        {valueList}

        Context for each value:
        {contextList}

        Based on the page types and extraction contexts, determine which value is most likely correct.
        Consider:
        1. Page authority (cover pages and tables are more authoritative)
        2. Value completeness (more complete values are often better)
        3. Consistency across pages
        4. Typical patterns for this type of field

        Respond with ONLY a JSON object in this exact format:
        {"selectedValue": "the chosen value", "confidence": 0.85, "reasoning": "brief explanation"}
        """;

    private final ChatClient.Builder chatClientBuilder;

    public LlmArbitrationStrategy(ChatClient.Builder chatClientBuilder) {
        this.chatClientBuilder = chatClientBuilder;
    }

    @Override
    public ConsolidatedValue consolidate(ValueCluster cluster, double threshold) {
        try {
            return arbitrateWithLlm(cluster, threshold);
        } catch (Exception e) {
            log.warn("LLM arbitration failed, falling back to most frequent value: {}", e.getMessage());
            return fallbackConsolidation(cluster, threshold);
        }
    }

    private ConsolidatedValue arbitrateWithLlm(ValueCluster cluster, double threshold) {
        String fieldName = cluster.key().canonicalKey();
        String category = cluster.key().category().name();

        // Build value list
        Map<String, Long> valueCounts = cluster.getValueCounts();
        String valueList = valueCounts.entrySet().stream()
            .map(e -> String.format("- \"%s\" (appears %d times)", e.getKey(), e.getValue()))
            .collect(Collectors.joining("\n"));

        // Build context list
        String contextList = cluster.occurrences().stream()
            .map(o -> String.format("- Page %d (%s): \"%s\"",
                o.pageNumber(),
                o.pageType() != null ? o.pageType().name() : "UNKNOWN",
                o.value()))
            .collect(Collectors.joining("\n"));

        PromptTemplate template = new PromptTemplate(ARBITRATION_PROMPT);
        Prompt prompt = template.create(Map.of(
            "fieldName", fieldName,
            "category", category,
            "valueList", valueList,
            "contextList", contextList
        ));

        ChatClient chatClient = chatClientBuilder.build();
        String response = chatClient.prompt(prompt).call().content();

        // Parse LLM response
        ArbitrationResult result = parseArbitrationResult(response, cluster);

        List<AlternativeValue> alternatives = buildAlternatives(cluster, result.selectedValue);

        return ConsolidatedValue.fromLlmArbitration(
            result.selectedValue,
            result.confidence,
            alternatives,
            cluster.getSourcePages(),
            result.reasoning,
            threshold
        );
    }

    private ArbitrationResult parseArbitrationResult(String response, ValueCluster cluster) {
        try {
            // Extract JSON from response
            String json = response;
            if (response.contains("{")) {
                json = response.substring(response.indexOf("{"), response.lastIndexOf("}") + 1);
            }

            // Simple JSON parsing (avoiding full Jackson dependency for this)
            String selectedValue = extractJsonString(json, "selectedValue");
            double confidence = extractJsonDouble(json, "confidence");
            String reasoning = extractJsonString(json, "reasoning");

            // Validate the selected value exists in the cluster
            if (!cluster.getValueCounts().containsKey(selectedValue)) {
                log.warn("LLM selected value not in cluster, using most frequent");
                return new ArbitrationResult(
                    cluster.getMostFrequentValue(),
                    0.6,
                    "LLM response validation failed, using fallback"
                );
            }

            return new ArbitrationResult(selectedValue, confidence, reasoning);
        } catch (Exception e) {
            log.warn("Failed to parse LLM arbitration response: {}", e.getMessage());
            return new ArbitrationResult(
                cluster.getMostFrequentValue(),
                0.5,
                "Failed to parse LLM response: " + e.getMessage()
            );
        }
    }

    private String extractJsonString(String json, String key) {
        String pattern = "\"" + key + "\"\\s*:\\s*\"([^\"]+)\"";
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(pattern).matcher(json);
        if (matcher.find()) {
            return matcher.group(1);
        }
        return "";
    }

    private double extractJsonDouble(String json, String key) {
        String pattern = "\"" + key + "\"\\s*:\\s*([0-9.]+)";
        java.util.regex.Matcher matcher = java.util.regex.Pattern.compile(pattern).matcher(json);
        if (matcher.find()) {
            return Double.parseDouble(matcher.group(1));
        }
        return 0.5;
    }

    private ConsolidatedValue fallbackConsolidation(ValueCluster cluster, double threshold) {
        String bestValue = cluster.getMostFrequentValue();
        Map<String, Long> counts = cluster.getValueCounts();
        long bestCount = counts.get(bestValue);
        long total = counts.values().stream().mapToLong(l -> l).sum();
        double confidence = (double) bestCount / total * 0.7; // Reduced confidence for fallback

        List<AlternativeValue> alternatives = buildAlternatives(cluster, bestValue);

        return ConsolidatedValue.fromLlmArbitration(
            bestValue,
            confidence,
            alternatives,
            cluster.getSourcePages(),
            "LLM arbitration failed, fell back to most frequent value",
            threshold
        );
    }

    @Override
    public ConsolidationMethod getMethod() {
        return ConsolidationMethod.LLM_ARBITRATION;
    }

    @Override
    public boolean canHandle(ValueCluster cluster) {
        // LLM arbitration can handle any cluster but is expensive
        // Should only be used when other strategies fail
        return true;
    }

    private List<AlternativeValue> buildAlternatives(ValueCluster cluster, String bestValue) {
        Map<String, Long> counts = cluster.getValueCounts();
        long total = counts.values().stream().mapToLong(l -> l).sum();

        return counts.entrySet().stream()
            .filter(e -> !e.getKey().equals(bestValue))
            .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
            .limit(5)
            .map(e -> AlternativeValue.from(
                e.getKey(),
                (double) e.getValue() / total,
                cluster))
            .collect(Collectors.toList());
    }

    private record ArbitrationResult(String selectedValue, double confidence, String reasoning) {}
}
