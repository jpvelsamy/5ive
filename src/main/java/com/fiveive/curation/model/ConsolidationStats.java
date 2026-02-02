package com.fiveive.curation.model;

/**
 * Statistics about the consolidation process.
 *
 * @param totalKeys Total number of unique keys found
 * @param unanimousKeys Keys where all pages agreed
 * @param consolidatedKeys Keys that were successfully consolidated
 * @param conflictingKeys Keys that need human review
 * @param avgConfidence Average confidence score across all consolidated keys
 * @param totalTokensUsed Total LLM tokens used (if LLM was involved)
 */
public record ConsolidationStats(
    int totalKeys,
    int unanimousKeys,
    int consolidatedKeys,
    int conflictingKeys,
    double avgConfidence,
    long totalTokensUsed
) {
    /**
     * Calculate percentage of unanimous keys.
     */
    public double unanimousPercentage() {
        return totalKeys > 0 ? (double) unanimousKeys / totalKeys * 100 : 0;
    }

    /**
     * Calculate percentage of auto-resolved keys.
     */
    public double autoResolvedPercentage() {
        return totalKeys > 0 ? (double) (unanimousKeys + consolidatedKeys) / totalKeys * 100 : 0;
    }

    /**
     * Calculate percentage of conflicting keys.
     */
    public double conflictPercentage() {
        return totalKeys > 0 ? (double) conflictingKeys / totalKeys * 100 : 0;
    }

    /**
     * Builder for ConsolidationStats.
     */
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private int totalKeys;
        private int unanimousKeys;
        private int consolidatedKeys;
        private int conflictingKeys;
        private double totalConfidence;
        private int confidenceCount;
        private long totalTokensUsed;

        public Builder totalKeys(int totalKeys) {
            this.totalKeys = totalKeys;
            return this;
        }

        public Builder incrementUnanimous() {
            this.unanimousKeys++;
            return this;
        }

        public Builder incrementConsolidated() {
            this.consolidatedKeys++;
            return this;
        }

        public Builder incrementConflicting() {
            this.conflictingKeys++;
            return this;
        }

        public Builder addConfidence(double confidence) {
            this.totalConfidence += confidence;
            this.confidenceCount++;
            return this;
        }

        public Builder addTokens(long tokens) {
            this.totalTokensUsed += tokens;
            return this;
        }

        public ConsolidationStats build() {
            double avgConf = confidenceCount > 0 ? totalConfidence / confidenceCount : 0;
            return new ConsolidationStats(
                totalKeys,
                unanimousKeys,
                consolidatedKeys,
                conflictingKeys,
                avgConf,
                totalTokensUsed
            );
        }
    }
}
