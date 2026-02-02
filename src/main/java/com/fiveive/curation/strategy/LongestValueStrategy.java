package com.fiveive.curation.strategy;

import com.fiveive.curation.model.*;
import com.fiveive.curation.scorer.ConfidenceScorer;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Strategy that selects the longest (most complete) value.
 * Useful for fields where more detail is preferred.
 */
@Component
public class LongestValueStrategy implements ConsolidationStrategy {

    private final ConfidenceScorer scorer;

    public LongestValueStrategy(ConfidenceScorer scorer) {
        this.scorer = scorer;
    }

    @Override
    public ConsolidatedValue consolidate(ValueCluster cluster, double threshold) {
        String bestValue = cluster.getLongestValue();

        // Confidence based on length comparison
        int maxLength = bestValue.length();
        double avgLength = cluster.occurrences().stream()
            .mapToInt(o -> o.value().length())
            .average()
            .orElse(maxLength);

        double lengthRatio = maxLength > 0 ? avgLength / maxLength : 1.0;
        double lengthConfidence = 1.0 - (lengthRatio * 0.3); // Penalty if avg is much shorter

        // Combine with scorer
        double scorerConfidence = scorer.getBestConfidence(cluster);
        double confidence = (lengthConfidence + scorerConfidence) / 2;

        // Build alternatives
        List<AlternativeValue> alternatives = buildAlternatives(cluster, bestValue);

        return ConsolidatedValue.of(
            bestValue,
            confidence,
            ConsolidationMethod.LONGEST_VALUE,
            alternatives,
            cluster.getSourcePages(),
            threshold
        );
    }

    @Override
    public ConsolidationMethod getMethod() {
        return ConsolidationMethod.LONGEST_VALUE;
    }

    @Override
    public boolean canHandle(ValueCluster cluster) {
        // Best for text-heavy fields where length indicates completeness
        return cluster.occurrences().stream()
            .anyMatch(o -> o.value().length() > 20);
    }

    private List<AlternativeValue> buildAlternatives(ValueCluster cluster, String bestValue) {
        Map<String, Double> scores = scorer.scoreAll(cluster);

        return scores.entrySet().stream()
            .filter(e -> !e.getKey().equals(bestValue))
            .sorted(Comparator.comparingInt((Map.Entry<String, Double> e) -> e.getKey().length()).reversed())
            .limit(5)
            .map(e -> AlternativeValue.from(e.getKey(), e.getValue(), cluster))
            .collect(Collectors.toList());
    }
}
