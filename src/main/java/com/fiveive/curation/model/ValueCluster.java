package com.fiveive.curation.model;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Represents a cluster of all values found for a single normalized key.
 *
 * @param key The normalized key
 * @param occurrences All value occurrences across pages
 */
public record ValueCluster(
    NormalizedKey key,
    List<ValueOccurrence> occurrences
) {
    public ValueCluster {
        Objects.requireNonNull(key, "key cannot be null");
        Objects.requireNonNull(occurrences, "occurrences cannot be null");
        if (occurrences.isEmpty()) {
            throw new IllegalArgumentException("occurrences cannot be empty");
        }
        occurrences = List.copyOf(occurrences);
    }

    /**
     * Check if all occurrences have the same value.
     */
    public boolean isUnanimous() {
        return getDistinctValues().size() == 1;
    }

    /**
     * Get distinct values in this cluster.
     */
    public Set<String> getDistinctValues() {
        return occurrences.stream()
            .map(ValueOccurrence::value)
            .collect(Collectors.toSet());
    }

    /**
     * Get frequency count for each value.
     */
    public Map<String, Long> getValueCounts() {
        return occurrences.stream()
            .collect(Collectors.groupingBy(
                ValueOccurrence::value,
                LinkedHashMap::new,
                Collectors.counting()
            ));
    }

    /**
     * Get the most frequently occurring value.
     */
    public String getMostFrequentValue() {
        return getValueCounts().entrySet().stream()
            .max(Map.Entry.comparingByValue())
            .map(Map.Entry::getKey)
            .orElse(null);
    }

    /**
     * Get the value from the first occurrence (by page number).
     */
    public String getFirstOccurrenceValue() {
        return occurrences.stream()
            .min(Comparator.comparingInt(ValueOccurrence::pageNumber))
            .map(ValueOccurrence::value)
            .orElse(null);
    }

    /**
     * Get the longest value.
     */
    public String getLongestValue() {
        return occurrences.stream()
            .map(ValueOccurrence::value)
            .max(Comparator.comparingInt(String::length))
            .orElse(null);
    }

    /**
     * Get occurrences for a specific value.
     */
    public List<ValueOccurrence> getOccurrencesForValue(String value) {
        return occurrences.stream()
            .filter(o -> o.value().equals(value))
            .toList();
    }

    /**
     * Get all page numbers where this key appears.
     */
    public List<Integer> getSourcePages() {
        return occurrences.stream()
            .map(ValueOccurrence::pageNumber)
            .distinct()
            .sorted()
            .toList();
    }

    /**
     * Get the number of occurrences.
     */
    public int size() {
        return occurrences.size();
    }
}
