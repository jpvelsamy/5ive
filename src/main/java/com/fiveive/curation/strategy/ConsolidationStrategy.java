package com.fiveive.curation.strategy;

import com.fiveive.curation.model.ConsolidatedValue;
import com.fiveive.curation.model.ConsolidationMethod;
import com.fiveive.curation.model.ValueCluster;

/**
 * Interface for strategies that consolidate conflicting values.
 */
public interface ConsolidationStrategy {

    /**
     * Consolidate a value cluster to select the best value.
     *
     * @param cluster The cluster of values to consolidate
     * @param threshold Confidence threshold for auto-resolution
     * @return The consolidated result
     */
    ConsolidatedValue consolidate(ValueCluster cluster, double threshold);

    /**
     * Get the consolidation method this strategy uses.
     *
     * @return The method type
     */
    ConsolidationMethod getMethod();

    /**
     * Check if this strategy can handle the given cluster.
     *
     * @param cluster The value cluster
     * @return true if this strategy applies
     */
    boolean canHandle(ValueCluster cluster);
}
