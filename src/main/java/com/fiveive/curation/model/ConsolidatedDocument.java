package com.fiveive.curation.model;

import com.fiveive.domain.ExtractedKeyValuePairs;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * The final consolidated output containing all results from the Key Consolidation Agent.
 *
 * @param documentPath Path to the source document
 * @param totalPages Number of pages in the document
 * @param consolidatedAt Timestamp of consolidation
 * @param globalMetadata Consolidated global metadata (deduplicated, high-confidence)
 * @param pageSpecificData Page-specific data that was not consolidated
 * @param unresolvedConflicts Conflicts that need human review
 * @param originalExtractions Full audit trail of original extractions (immutable)
 * @param stats Statistics about the consolidation process
 */
public record ConsolidatedDocument(
    String documentPath,
    int totalPages,
    Instant consolidatedAt,
    Map<String, ConsolidatedValue> globalMetadata,
    Map<Integer, Map<String, String>> pageSpecificData,
    List<ConflictReport> unresolvedConflicts,
    List<ExtractedKeyValuePairs> originalExtractions,
    ConsolidationStats stats
) {
    public ConsolidatedDocument {
        Objects.requireNonNull(documentPath, "documentPath cannot be null");
        Objects.requireNonNull(consolidatedAt, "consolidatedAt cannot be null");
        Objects.requireNonNull(globalMetadata, "globalMetadata cannot be null");
        Objects.requireNonNull(stats, "stats cannot be null");

        globalMetadata = Map.copyOf(globalMetadata);
        pageSpecificData = pageSpecificData != null ? Map.copyOf(pageSpecificData) : Map.of();
        unresolvedConflicts = unresolvedConflicts != null ? List.copyOf(unresolvedConflicts) : List.of();
        originalExtractions = originalExtractions != null ? List.copyOf(originalExtractions) : List.of();
    }

    /**
     * Check if there are any unresolved conflicts.
     */
    public boolean hasConflicts() {
        return unresolvedConflicts != null && !unresolvedConflicts.isEmpty();
    }

    /**
     * Get the number of consolidated keys.
     */
    public int consolidatedKeyCount() {
        return globalMetadata.size();
    }

    /**
     * Get a consolidated value by key.
     */
    public ConsolidatedValue getValue(String key) {
        return globalMetadata.get(key);
    }

    /**
     * Get the best value for a key (just the string).
     */
    public String getBestValue(String key) {
        ConsolidatedValue cv = globalMetadata.get(key);
        return cv != null ? cv.bestValue() : null;
    }

    /**
     * Check if a key was consolidated with high confidence.
     */
    public boolean isHighConfidence(String key, double threshold) {
        ConsolidatedValue cv = globalMetadata.get(key);
        return cv != null && cv.confidenceScore() >= threshold;
    }

    /**
     * Get all keys that were consolidated.
     */
    public List<String> getConsolidatedKeys() {
        return globalMetadata.keySet().stream().sorted().toList();
    }

    /**
     * Get keys by category.
     */
    public Map<KeyCategory, List<String>> getKeysByCategory() {
        // This would require storing NormalizedKey in ConsolidatedValue
        // For now, return empty - can be enhanced later
        return Map.of();
    }

    /**
     * Builder for ConsolidatedDocument.
     */
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private String documentPath;
        private int totalPages;
        private Instant consolidatedAt = Instant.now();
        private Map<String, ConsolidatedValue> globalMetadata = Map.of();
        private Map<Integer, Map<String, String>> pageSpecificData = Map.of();
        private List<ConflictReport> unresolvedConflicts = List.of();
        private List<ExtractedKeyValuePairs> originalExtractions = List.of();
        private ConsolidationStats stats;

        public Builder documentPath(String documentPath) {
            this.documentPath = documentPath;
            return this;
        }

        public Builder totalPages(int totalPages) {
            this.totalPages = totalPages;
            return this;
        }

        public Builder consolidatedAt(Instant consolidatedAt) {
            this.consolidatedAt = consolidatedAt;
            return this;
        }

        public Builder globalMetadata(Map<String, ConsolidatedValue> globalMetadata) {
            this.globalMetadata = globalMetadata;
            return this;
        }

        public Builder pageSpecificData(Map<Integer, Map<String, String>> pageSpecificData) {
            this.pageSpecificData = pageSpecificData;
            return this;
        }

        public Builder unresolvedConflicts(List<ConflictReport> unresolvedConflicts) {
            this.unresolvedConflicts = unresolvedConflicts;
            return this;
        }

        public Builder originalExtractions(List<ExtractedKeyValuePairs> originalExtractions) {
            this.originalExtractions = originalExtractions;
            return this;
        }

        public Builder stats(ConsolidationStats stats) {
            this.stats = stats;
            return this;
        }

        public ConsolidatedDocument build() {
            return new ConsolidatedDocument(
                documentPath,
                totalPages,
                consolidatedAt,
                globalMetadata,
                pageSpecificData,
                unresolvedConflicts,
                originalExtractions,
                stats
            );
        }
    }
}
