package com.fiveive.curation.model;

import com.fiveive.domain.DocumentGraph.PageClassification;

import java.time.Instant;
import java.util.Objects;

/**
 * Represents a single occurrence of a value for a key on a specific page.
 *
 * @param value The extracted value
 * @param pageNumber The page where this value was found (1-indexed)
 * @param pageType The classification of the source page
 * @param extractionConfidence Confidence from the extraction (0.0-1.0)
 * @param extractedAt Timestamp when this value was extracted
 */
public record ValueOccurrence(
    String value,
    int pageNumber,
    PageClassification pageType,
    double extractionConfidence,
    Instant extractedAt
) {
    public ValueOccurrence {
        Objects.requireNonNull(value, "value cannot be null");
        if (pageNumber < 1) {
            throw new IllegalArgumentException("pageNumber must be >= 1");
        }
        if (extractionConfidence < 0.0 || extractionConfidence > 1.0) {
            throw new IllegalArgumentException("extractionConfidence must be between 0.0 and 1.0");
        }
    }

    /**
     * Create a ValueOccurrence with current timestamp and default confidence.
     */
    public static ValueOccurrence of(String value, int pageNumber, PageClassification pageType) {
        return new ValueOccurrence(value, pageNumber, pageType, 1.0, Instant.now());
    }

    /**
     * Create a ValueOccurrence with specified confidence.
     */
    public static ValueOccurrence of(String value, int pageNumber, PageClassification pageType, double confidence) {
        return new ValueOccurrence(value, pageNumber, pageType, confidence, Instant.now());
    }
}
