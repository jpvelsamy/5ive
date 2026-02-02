package com.fiveive.curation.model;

import java.util.List;
import java.util.Objects;

/**
 * Report of a key-value conflict that could not be auto-resolved.
 * These are flagged for human review.
 *
 * @param key The normalized key with conflict
 * @param conflictingValues All values found for this key
 * @param suggestedValue The system's best guess for resolution
 * @param suggestedConfidence Confidence in the suggestion (0.0-1.0)
 * @param method Method used to determine suggestion
 * @param reasoning Explanation for the suggestion
 */
public record ConflictReport(
    NormalizedKey key,
    List<ValueOccurrence> conflictingValues,
    String suggestedValue,
    double suggestedConfidence,
    ConsolidationMethod method,
    String reasoning
) {
    public ConflictReport {
        Objects.requireNonNull(key, "key cannot be null");
        Objects.requireNonNull(conflictingValues, "conflictingValues cannot be null");
        if (conflictingValues.size() < 2) {
            throw new IllegalArgumentException("conflictingValues must have at least 2 values");
        }
        conflictingValues = List.copyOf(conflictingValues);
    }

    /**
     * Create a conflict report from a ValueCluster and suggested resolution.
     */
    public static ConflictReport from(
            ValueCluster cluster,
            String suggestedValue,
            double confidence,
            ConsolidationMethod method,
            String reasoning) {
        return new ConflictReport(
            cluster.key(),
            cluster.occurrences(),
            suggestedValue,
            confidence,
            method,
            reasoning
        );
    }

    /**
     * Get distinct values involved in this conflict.
     */
    public List<String> getDistinctValues() {
        return conflictingValues.stream()
            .map(ValueOccurrence::value)
            .distinct()
            .toList();
    }

    /**
     * Get pages involved in this conflict.
     */
    public List<Integer> getSourcePages() {
        return conflictingValues.stream()
            .map(ValueOccurrence::pageNumber)
            .distinct()
            .sorted()
            .toList();
    }
}
