package com.fiveive.curation.normalizer;

import com.fiveive.curation.model.NormalizedKey;

import java.util.List;

/**
 * Interface for normalizing extracted keys to canonical forms.
 * Implementations can use rules-based or LLM-based approaches.
 */
public interface KeyNormalizer {

    /**
     * Normalize a single key to its canonical form.
     *
     * @param key The original key as extracted
     * @return NormalizedKey with canonical form and category
     */
    NormalizedKey normalize(String key);

    /**
     * Normalize multiple keys in batch (more efficient for LLM-based).
     *
     * @param keys List of original keys
     * @return List of normalized keys in same order
     */
    List<NormalizedKey> normalizeBatch(List<String> keys);

    /**
     * Check if two keys are semantically equivalent.
     *
     * @param key1 First key
     * @param key2 Second key
     * @return true if keys represent the same concept
     */
    boolean areEquivalent(String key1, String key2);

    /**
     * Get the name of this normalizer adapter.
     *
     * @return Adapter name (e.g., "llm", "rule-based")
     */
    String getAdapterName();

    /**
     * Check if this normalizer is available.
     *
     * @return true if ready to use
     */
    boolean isAvailable();
}
