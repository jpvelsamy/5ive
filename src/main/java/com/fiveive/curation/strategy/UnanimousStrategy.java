package com.fiveive.curation.strategy;

import com.fiveive.curation.model.*;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * Strategy for clusters where all values are unanimous (identical).
 * This is the simplest case with highest confidence.
 */
@Component
public class UnanimousStrategy implements ConsolidationStrategy {

    @Override
    public ConsolidatedValue consolidate(ValueCluster cluster, double threshold) {
        String value = cluster.getMostFrequentValue();

        return ConsolidatedValue.of(
            value,
            1.0, // Full confidence for unanimous values
            ConsolidationMethod.UNANIMOUS,
            Collections.emptyList(), // No alternatives when unanimous
            cluster.getSourcePages(),
            threshold
        );
    }

    @Override
    public ConsolidationMethod getMethod() {
        return ConsolidationMethod.UNANIMOUS;
    }

    @Override
    public boolean canHandle(ValueCluster cluster) {
        return cluster.isUnanimous();
    }
}
