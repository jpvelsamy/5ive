package com.fiveive.curation.scorer;

import com.fiveive.curation.config.CurationConfiguration;
import com.fiveive.curation.config.CurationConfiguration.ConfidenceScoringConfig;
import com.fiveive.curation.config.CurationConfiguration.ScoringWeights;
import com.fiveive.curation.config.CurationConfiguration.BonusPattern;
import com.fiveive.curation.model.ValueCluster;
import com.fiveive.curation.model.ValueOccurrence;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Weighted confidence scorer that combines multiple factors.
 *
 * Factors:
 * - Frequency: How often this value appears (0.25)
 * - Page Authority: Cover > Table > Text pages (0.25)
 * - Value Completeness: Longer values preferred (0.20)
 * - First Occurrence: Earlier pages more authoritative (0.15)
 * - Consistency: Agreement with other values (0.15)
 */
@Component
public class WeightedConfidenceScorer implements ConfidenceScorer {

    private static final Logger log = LoggerFactory.getLogger(WeightedConfidenceScorer.class);

    private final ConfidenceScoringConfig config;
    private final List<Pattern> bonusPatterns;

    public WeightedConfidenceScorer(CurationConfiguration curationConfig) {
        this.config = curationConfig.getConfidenceScoring();
        this.bonusPatterns = compileBonusPatterns();
        log.info("WeightedConfidenceScorer initialized with threshold: {}",
            config.getConflictThreshold());
    }

    @Override
    public double score(ValueCluster cluster, ValueOccurrence candidate) {
        ScoringWeights weights = config.getWeights();
        double score = 0.0;

        // 1. Frequency score
        double frequencyScore = scoreFrequency(cluster, candidate.value());
        score += weights.getFrequency() * frequencyScore;

        // 2. Page authority score
        double authorityScore = scorePageAuthority(candidate);
        score += weights.getPageAuthority() * authorityScore;

        // 3. Value completeness score
        double completenessScore = scoreCompleteness(candidate.value());
        score += weights.getValueCompleteness() * completenessScore;

        // 4. First occurrence score
        double firstOccurrenceScore = scoreFirstOccurrence(cluster, candidate);
        score += weights.getFirstOccurrence() * firstOccurrenceScore;

        // 5. Consistency score
        double consistencyScore = scoreConsistency(cluster, candidate);
        score += weights.getConsistency() * consistencyScore;

        return Math.min(1.0, Math.max(0.0, score));
    }

    @Override
    public Map<String, Double> scoreAll(ValueCluster cluster) {
        Map<String, List<Double>> valueScores = new HashMap<>();

        // Score each occurrence
        for (ValueOccurrence occurrence : cluster.occurrences()) {
            double score = score(cluster, occurrence);
            valueScores.computeIfAbsent(occurrence.value(), k -> new ArrayList<>()).add(score);
        }

        // Average scores for each unique value
        return valueScores.entrySet().stream()
            .collect(Collectors.toMap(
                Map.Entry::getKey,
                e -> e.getValue().stream().mapToDouble(d -> d).average().orElse(0.0)
            ));
    }

    @Override
    public String getBestValue(ValueCluster cluster) {
        Map<String, Double> scores = scoreAll(cluster);
        return scores.entrySet().stream()
            .max(Map.Entry.comparingByValue())
            .map(Map.Entry::getKey)
            .orElse(cluster.getMostFrequentValue());
    }

    @Override
    public double getBestConfidence(ValueCluster cluster) {
        Map<String, Double> scores = scoreAll(cluster);
        return scores.values().stream()
            .max(Double::compare)
            .orElse(0.0);
    }

    // =========================================================================
    // Scoring Factors
    // =========================================================================

    /**
     * Score based on how frequently this value appears.
     * Most frequent value gets 1.0, others get proportional scores.
     */
    private double scoreFrequency(ValueCluster cluster, String value) {
        Map<String, Long> counts = cluster.getValueCounts();
        long maxCount = counts.values().stream().max(Long::compare).orElse(1L);
        long valueCount = counts.getOrDefault(value, 0L);
        return (double) valueCount / maxCount;
    }

    /**
     * Score based on page type authority.
     * Cover pages are most authoritative, text-heavy least.
     */
    private double scorePageAuthority(ValueOccurrence occurrence) {
        String pageType = occurrence.pageType() != null
            ? occurrence.pageType().name()
            : "UNKNOWN";
        return config.getPageAuthorityScore(pageType);
    }

    /**
     * Score based on value completeness.
     * Longer, more detailed values are preferred.
     */
    private double scoreCompleteness(String value) {
        if (value == null || value.isBlank()) {
            return 0.0;
        }

        int minLength = config.getValueCompleteness().getMinCompleteLength();
        double baseScore = Math.min(1.0, (double) value.length() / minLength);

        // Apply bonus patterns
        double bonus = 0.0;
        for (int i = 0; i < bonusPatterns.size(); i++) {
            if (bonusPatterns.get(i).matcher(value).find()) {
                bonus += config.getValueCompleteness().getBonusPatterns().get(i).getBonus();
            }
        }

        return Math.min(1.0, baseScore + bonus);
    }

    /**
     * Score based on position in document.
     * First occurrence gets highest score.
     */
    private double scoreFirstOccurrence(ValueCluster cluster, ValueOccurrence candidate) {
        int minPage = cluster.occurrences().stream()
            .mapToInt(ValueOccurrence::pageNumber)
            .min()
            .orElse(1);

        if (candidate.pageNumber() == minPage) {
            return 1.0;
        }

        int maxPage = cluster.occurrences().stream()
            .mapToInt(ValueOccurrence::pageNumber)
            .max()
            .orElse(minPage);

        if (maxPage == minPage) {
            return 1.0;
        }

        // Linear decay from first to last page
        double position = (double) (candidate.pageNumber() - minPage) / (maxPage - minPage);
        return 1.0 - (position * 0.5); // Range: 1.0 to 0.5
    }

    /**
     * Score based on consistency with other occurrences.
     * Values that appear with similar values on other pages score higher.
     */
    private double scoreConsistency(ValueCluster cluster, ValueOccurrence candidate) {
        if (cluster.isUnanimous()) {
            return 1.0;
        }

        // Count how many other occurrences have the same value
        long sameValueCount = cluster.occurrences().stream()
            .filter(o -> o.value().equals(candidate.value()))
            .count();

        return (double) sameValueCount / cluster.size();
    }

    // =========================================================================
    // Helper methods
    // =========================================================================

    private List<Pattern> compileBonusPatterns() {
        return config.getValueCompleteness().getBonusPatterns().stream()
            .map(bp -> Pattern.compile(bp.getPattern()))
            .collect(Collectors.toList());
    }
}
