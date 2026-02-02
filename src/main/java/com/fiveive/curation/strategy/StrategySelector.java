package com.fiveive.curation.strategy;

import com.fiveive.curation.config.CurationConfiguration;
import com.fiveive.curation.model.ConsolidationMethod;
import com.fiveive.curation.model.KeyCategory;
import com.fiveive.curation.model.ValueCluster;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Selects the appropriate consolidation strategy based on cluster characteristics
 * and configuration preferences.
 */
@Component
public class StrategySelector {

    private static final Logger log = LoggerFactory.getLogger(StrategySelector.class);

    private final Map<ConsolidationMethod, ConsolidationStrategy> strategyMap;
    private final CurationConfiguration config;

    public StrategySelector(
            List<ConsolidationStrategy> strategies,
            CurationConfiguration config) {
        this.strategyMap = strategies.stream()
            .collect(Collectors.toMap(
                ConsolidationStrategy::getMethod,
                Function.identity()
            ));
        this.config = config;
        log.info("StrategySelector initialized with {} strategies", strategies.size());
    }

    /**
     * Select the best strategy for a given cluster.
     *
     * @param cluster The value cluster to consolidate
     * @return The selected strategy
     */
    public ConsolidationStrategy selectStrategy(ValueCluster cluster) {
        // 1. Unanimous clusters always use UnanimousStrategy
        if (cluster.isUnanimous()) {
            return getStrategy(ConsolidationMethod.UNANIMOUS);
        }

        // 2. Check for category-specific strategy preferences
        KeyCategory category = cluster.key().category();
        ConsolidationMethod preferredMethod = getPreferredMethod(category);

        ConsolidationStrategy preferred = strategyMap.get(preferredMethod);
        if (preferred != null && preferred.canHandle(cluster)) {
            log.debug("Using preferred strategy {} for category {}",
                preferredMethod, category);
            return preferred;
        }

        // 3. Apply heuristics based on cluster characteristics
        return selectByHeuristics(cluster);
    }

    /**
     * Get a specific strategy by method.
     */
    public ConsolidationStrategy getStrategy(ConsolidationMethod method) {
        ConsolidationStrategy strategy = strategyMap.get(method);
        if (strategy == null) {
            log.warn("Strategy not found for method {}, falling back to MAJORITY_VOTE", method);
            return strategyMap.get(ConsolidationMethod.MAJORITY_VOTE);
        }
        return strategy;
    }

    private ConsolidationMethod getPreferredMethod(KeyCategory category) {
        // Get from configuration or use defaults
        List<String> order = config.getConsolidation().getStrategyOrder();

        // Category-specific preferences
        return switch (category) {
            case METADATA -> ConsolidationMethod.AUTHORITY_BASED;
            case FINANCIAL -> ConsolidationMethod.MAJORITY_VOTE;
            case DATE -> ConsolidationMethod.FIRST_OCCURRENCE;
            case IDENTIFIER -> ConsolidationMethod.LONGEST_VALUE;
            default -> parseMethod(order.get(0));
        };
    }

    private ConsolidationStrategy selectByHeuristics(ValueCluster cluster) {
        // Check if there's a clear majority (>60% of occurrences)
        Map<String, Long> counts = cluster.getValueCounts();
        long total = counts.values().stream().mapToLong(l -> l).sum();
        long maxCount = counts.values().stream().max(Long::compare).orElse(0L);

        if ((double) maxCount / total >= 0.6) {
            log.debug("Clear majority detected, using MAJORITY_VOTE");
            return getStrategy(ConsolidationMethod.MAJORITY_VOTE);
        }

        // Check if values vary significantly in length
        int minLen = cluster.occurrences().stream()
            .mapToInt(o -> o.value().length()).min().orElse(0);
        int maxLen = cluster.occurrences().stream()
            .mapToInt(o -> o.value().length()).max().orElse(0);

        if (maxLen > minLen * 2 && maxLen > 20) {
            log.debug("Significant length variation, using LONGEST_VALUE");
            return getStrategy(ConsolidationMethod.LONGEST_VALUE);
        }

        // Check if there's a cover page value
        boolean hasCoverPage = cluster.occurrences().stream()
            .anyMatch(o -> o.pageType() != null &&
                o.pageType().name().equals("COVER"));

        if (hasCoverPage) {
            log.debug("Cover page present, using AUTHORITY_BASED");
            return getStrategy(ConsolidationMethod.AUTHORITY_BASED);
        }

        // Default to configured order
        List<String> order = config.getConsolidation().getStrategyOrder();
        for (String methodName : order) {
            ConsolidationMethod method = parseMethod(methodName);
            ConsolidationStrategy strategy = strategyMap.get(method);
            if (strategy != null && strategy.canHandle(cluster)) {
                log.debug("Using {} from configured order", method);
                return strategy;
            }
        }

        // Ultimate fallback
        log.debug("Using MAJORITY_VOTE as fallback");
        return getStrategy(ConsolidationMethod.MAJORITY_VOTE);
    }

    private ConsolidationMethod parseMethod(String name) {
        try {
            return ConsolidationMethod.valueOf(name.toUpperCase());
        } catch (IllegalArgumentException e) {
            return ConsolidationMethod.MAJORITY_VOTE;
        }
    }
}
