package com.fiveive.curation.model;

import java.util.List;
import java.util.Objects;

/**
 * Represents an alternative value that was not selected as the best.
 *
 * @param value The alternative value
 * @param score The confidence score for this alternative (0.0-1.0)
 * @param sourcePages Pages where this value was found
 */
public record AlternativeValue(
    String value,
    double score,
    List<Integer> sourcePages
) {
    public AlternativeValue {
        Objects.requireNonNull(value, "value cannot be null");
        Objects.requireNonNull(sourcePages, "sourcePages cannot be null");
        sourcePages = List.copyOf(sourcePages);
    }

    /**
     * Create an AlternativeValue from a ValueCluster and score.
     */
    public static AlternativeValue from(String value, double score, ValueCluster cluster) {
        List<Integer> pages = cluster.getOccurrencesForValue(value).stream()
            .map(ValueOccurrence::pageNumber)
            .distinct()
            .sorted()
            .toList();
        return new AlternativeValue(value, score, pages);
    }
}
