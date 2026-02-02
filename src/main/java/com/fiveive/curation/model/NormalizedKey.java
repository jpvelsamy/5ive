package com.fiveive.curation.model;

import java.util.Objects;

/**
 * Represents a normalized key with its canonical form and category.
 *
 * @param canonicalKey The normalized, lowercase, underscore-separated key
 * @param originalKey The original key as extracted from the document
 * @param category The semantic category of this key
 * @param normalizationConfidence Confidence in the normalization (0.0-1.0)
 */
public record NormalizedKey(
    String canonicalKey,
    String originalKey,
    KeyCategory category,
    double normalizationConfidence
) {
    public NormalizedKey {
        Objects.requireNonNull(canonicalKey, "canonicalKey cannot be null");
        Objects.requireNonNull(originalKey, "originalKey cannot be null");
        Objects.requireNonNull(category, "category cannot be null");
        if (normalizationConfidence < 0.0 || normalizationConfidence > 1.0) {
            throw new IllegalArgumentException("normalizationConfidence must be between 0.0 and 1.0");
        }
    }

    /**
     * Create a NormalizedKey with default high confidence.
     */
    public static NormalizedKey of(String canonicalKey, String originalKey, KeyCategory category) {
        return new NormalizedKey(canonicalKey, originalKey, category, 1.0);
    }

    /**
     * Create a NormalizedKey for an unknown category.
     */
    public static NormalizedKey unknown(String key) {
        String canonical = key.toLowerCase()
            .replaceAll("[^a-z0-9]+", "_")
            .replaceAll("^_|_$", "");
        return new NormalizedKey(canonical, key, KeyCategory.UNKNOWN, 0.5);
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;
        NormalizedKey that = (NormalizedKey) o;
        return canonicalKey.equals(that.canonicalKey);
    }

    @Override
    public int hashCode() {
        return Objects.hash(canonicalKey);
    }
}
