package com.fiveive.curation.strategy;

import com.fiveive.curation.model.*;
import com.fiveive.curation.scorer.ConfidenceScorer;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Strategy that selects the value from the first occurrence (earliest page).
 * Based on the assumption that initial mentions are often more authoritative.
 */
@Component
public class FirstOccurrenceStrategy implements ConsolidationStrategy {

    private final ConfidenceScorer scorer;

    public FirstOccurrenceStrategy(ConfidenceScorer scorer) {
        this.scorer = scorer;
    }

    @Override
    public ConsolidatedValue consolidate(ValueCluster cluster, double threshold) {
        // Get the first occurrence (earliest page, then earliest extraction time)
        ValueOccurrence firstOccurrence = cluster.occurrences().stream()
            .min(Comparator.comparingInt(ValueOccurrence::pageNumber)
                .thenComparing(ValueOccurrence::extractedAt))
            .orElse(cluster.occurrences().get(0));

        String bestValue = firstOccurrence.value();
        double confidence = scorer.score(cluster, firstOccurrence);

        // Build alternatives
        List<AlternativeValue> alternatives = buildAlternatives(cluster, bestValue);

        return ConsolidatedValue.of(
            bestValue,
            confidence,
            ConsolidationMethod.FIRST_OCCURRENCE,
            alternatives,
            cluster.getSourcePages(),
            threshold
        );
    }

    @Override
    public ConsolidationMethod getMethod() {
        return ConsolidationMethod.FIRST_OCCURRENCE;
    }

    @Override
    public boolean canHandle(ValueCluster cluster) {
        // Best for document types where first mention is authoritative
        // E.g., cover pages, title pages
        return cluster.occurrences().stream()
            .anyMatch(o -> o.pageNumber() <= 2);
    }

    private List<AlternativeValue> buildAlternatives(ValueCluster cluster, String bestValue) {
        Map<String, Double> scores = scorer.scoreAll(cluster);

        return scores.entrySet().stream()
            .filter(e -> !e.getKey().equals(bestValue))
            .sorted(Map.Entry.<String, Double>comparingByValue().reversed())
            .limit(5)
            .map(e -> AlternativeValue.from(e.getKey(), e.getValue(), cluster))
            .collect(Collectors.toList());
    }
}
