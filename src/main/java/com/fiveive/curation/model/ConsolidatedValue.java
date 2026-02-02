package com.fiveive.curation.model;

import java.util.List;
import java.util.Objects;

/**
 * Represents the consolidated result for a single key.
 *
 * @param bestValue The selected best value
 * @param confidenceScore Confidence in this selection (0.0-1.0)
 * @param method How this value was selected
 * @param alternatives Other values that were considered
 * @param sourcePages All pages where the key appeared
 * @param autoResolved True if confidence >= threshold, false if flagged for review
 * @param reasoning Explanation if LLM arbitration was used
 */
public record ConsolidatedValue(
    String bestValue,
    double confidenceScore,
    ConsolidationMethod method,
    List<AlternativeValue> alternatives,
    List<Integer> sourcePages,
    boolean autoResolved,
    String reasoning
) {
    public ConsolidatedValue {
        Objects.requireNonNull(bestValue, "bestValue cannot be null");
        Objects.requireNonNull(method, "method cannot be null");
        Objects.requireNonNull(sourcePages, "sourcePages cannot be null");
        if (confidenceScore < 0.0 || confidenceScore > 1.0) {
            throw new IllegalArgumentException("confidenceScore must be between 0.0 and 1.0");
        }
        alternatives = alternatives != null ? List.copyOf(alternatives) : List.of();
        sourcePages = List.copyOf(sourcePages);
    }

    /**
     * Create a unanimous result (all pages agree).
     */
    public static ConsolidatedValue unanimous(String value, List<Integer> sourcePages) {
        return new ConsolidatedValue(
            value,
            1.0,
            ConsolidationMethod.UNANIMOUS,
            List.of(),
            sourcePages,
            true,
            null
        );
    }

    /**
     * Create a result from consolidation.
     */
    public static ConsolidatedValue of(
            String bestValue,
            double confidence,
            ConsolidationMethod method,
            List<AlternativeValue> alternatives,
            List<Integer> sourcePages,
            double threshold) {
        return new ConsolidatedValue(
            bestValue,
            confidence,
            method,
            alternatives,
            sourcePages,
            confidence >= threshold,
            null
        );
    }

    /**
     * Create a result from LLM arbitration.
     */
    public static ConsolidatedValue fromLlmArbitration(
            String bestValue,
            double confidence,
            List<AlternativeValue> alternatives,
            List<Integer> sourcePages,
            String reasoning,
            double threshold) {
        return new ConsolidatedValue(
            bestValue,
            confidence,
            ConsolidationMethod.LLM_ARBITRATION,
            alternatives,
            sourcePages,
            confidence >= threshold,
            reasoning
        );
    }

    /**
     * Check if this value has alternatives.
     */
    public boolean hasAlternatives() {
        return alternatives != null && !alternatives.isEmpty();
    }

    /**
     * Get the number of pages where this key was found.
     */
    public int occurrenceCount() {
        return sourcePages.size();
    }
}
