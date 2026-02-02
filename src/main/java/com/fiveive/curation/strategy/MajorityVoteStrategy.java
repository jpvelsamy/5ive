package com.fiveive.curation.strategy;

import com.fiveive.curation.model.*;
import com.fiveive.curation.scorer.ConfidenceScorer;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Strategy that selects the most frequently occurring value.
 */
@Component
public class MajorityVoteStrategy implements ConsolidationStrategy {

    private final ConfidenceScorer scorer;

    public MajorityVoteStrategy(ConfidenceScorer scorer) {
        this.scorer = scorer;
    }

    @Override
    public ConsolidatedValue consolidate(ValueCluster cluster, double threshold) {
        String bestValue = cluster.getMostFrequentValue();

        // Confidence based on frequency ratio
        Map<String, Long> counts = cluster.getValueCounts();
        long bestCount = counts.get(bestValue);
        long totalCount = counts.values().stream().mapToLong(l -> l).sum();
        double frequencyRatio = (double) bestCount / totalCount;

        // Combine with scorer
        double scorerConfidence = scorer.getBestConfidence(cluster);
        double confidence = (frequencyRatio + scorerConfidence) / 2;

        // Build alternatives
        List<AlternativeValue> alternatives = buildAlternatives(cluster, bestValue);

        return ConsolidatedValue.of(
            bestValue,
            confidence,
            ConsolidationMethod.MAJORITY_VOTE,
            alternatives,
            cluster.getSourcePages(),
            threshold
        );
    }

    @Override
    public ConsolidationMethod getMethod() {
        return ConsolidationMethod.MAJORITY_VOTE;
    }

    @Override
    public boolean canHandle(ValueCluster cluster) {
        return true;
    }

    private List<AlternativeValue> buildAlternatives(ValueCluster cluster, String bestValue) {
        Map<String, Long> counts = cluster.getValueCounts();
        long total = counts.values().stream().mapToLong(l -> l).sum();

        return counts.entrySet().stream()
            .filter(e -> !e.getKey().equals(bestValue))
            .sorted(Map.Entry.<String, Long>comparingByValue().reversed())
            .limit(5)
            .map(e -> AlternativeValue.from(
                e.getKey(),
                (double) e.getValue() / total,
                cluster))
            .collect(Collectors.toList());
    }
}
