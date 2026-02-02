package com.fiveive.curation.scorer;

import com.fiveive.curation.model.ValueCluster;
import com.fiveive.curation.model.ValueOccurrence;

import java.util.Map;

/**
 * Interface for scoring confidence of value occurrences.
 */
public interface ConfidenceScorer {

    /**
     * Score a single value occurrence within a cluster.
     *
     * @param cluster The value cluster containing all occurrences
     * @param candidate The specific occurrence to score
     * @return Confidence score (0.0-1.0)
     */
    double score(ValueCluster cluster, ValueOccurrence candidate);

    /**
     * Score all values in a cluster.
     *
     * @param cluster The value cluster to score
     * @return Map of value to confidence score
     */
    Map<String, Double> scoreAll(ValueCluster cluster);

    /**
     * Get the best value from a cluster based on scoring.
     *
     * @param cluster The value cluster
     * @return The value with highest confidence
     */
    String getBestValue(ValueCluster cluster);

    /**
     * Get the confidence of the best value.
     *
     * @param cluster The value cluster
     * @return Confidence of the best value
     */
    double getBestConfidence(ValueCluster cluster);
}
