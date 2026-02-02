package com.fiveive.curation.strategy;

import com.fiveive.curation.model.*;
import com.fiveive.curation.scorer.ConfidenceScorer;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Strategy that selects value based on page authority.
 * Cover pages are most authoritative, followed by table-heavy, then text-heavy.
 */
@Component
public class AuthorityBasedStrategy implements ConsolidationStrategy {

    private final ConfidenceScorer scorer;

    public AuthorityBasedStrategy(ConfidenceScorer scorer) {
        this.scorer = scorer;
    }

    @Override
    public ConsolidatedValue consolidate(ValueCluster cluster, double threshold) {
        // Get the occurrence from the most authoritative page
        ValueOccurrence bestOccurrence = cluster.occurrences().stream()
            .max(Comparator.comparingInt(this::getAuthorityRank)
                .thenComparingInt(o -> -o.pageNumber())) // Earlier page wins ties
            .orElse(cluster.occurrences().get(0));

        String bestValue = bestOccurrence.value();
        double confidence = scorer.score(cluster, bestOccurrence);

        // Build alternatives
        List<AlternativeValue> alternatives = buildAlternatives(cluster, bestValue);

        return ConsolidatedValue.of(
            bestValue,
            confidence,
            ConsolidationMethod.AUTHORITY_BASED,
            alternatives,
            cluster.getSourcePages(),
            threshold
        );
    }

    @Override
    public ConsolidationMethod getMethod() {
        return ConsolidationMethod.AUTHORITY_BASED;
    }

    @Override
    public boolean canHandle(ValueCluster cluster) {
        return true; // Can always apply
    }

    private int getAuthorityRank(ValueOccurrence occurrence) {
        if (occurrence.pageType() == null) return 0;
        return switch (occurrence.pageType()) {
            case COVER -> 4;
            case TABLE_HEAVY -> 3;
            case FORM -> 2;
            case TEXT_HEAVY -> 1;
            default -> 0;
        };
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
