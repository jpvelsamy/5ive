package com.fiveive.curation.service;

import com.fiveive.curation.config.CurationConfiguration;
import com.fiveive.curation.model.*;
import com.fiveive.curation.normalizer.KeyNormalizer;
import com.fiveive.curation.strategy.ConsolidationStrategy;
import com.fiveive.curation.strategy.StrategySelector;
import com.fiveive.domain.DocumentGraph.PageClassification;
import com.fiveive.domain.ExtractedKeyValuePairs;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Main service that consolidates extracted key-value pairs across document pages.
 *
 * The consolidation process:
 * 1. Normalize keys to canonical forms
 * 2. Cluster values by normalized key
 * 3. Apply consolidation strategies to resolve conflicts
 * 4. Build consolidated document with audit trail
 */
@Service
public class KeyConsolidationService {

    private static final Logger log = LoggerFactory.getLogger(KeyConsolidationService.class);

    private final KeyNormalizer keyNormalizer;
    private final StrategySelector strategySelector;
    private final CurationConfiguration config;

    public KeyConsolidationService(
            KeyNormalizer keyNormalizer,
            StrategySelector strategySelector,
            CurationConfiguration config) {
        this.keyNormalizer = keyNormalizer;
        this.strategySelector = strategySelector;
        this.config = config;
        log.info("KeyConsolidationService initialized with normalizer: {}",
            keyNormalizer.getAdapterName());
    }

    /**
     * Consolidate key-value pairs from multiple pages into a unified document.
     *
     * @param documentPath Path to the source document
     * @param extractions List of extractions from each page
     * @return Consolidated document with resolved values and audit trail
     */
    public ConsolidatedDocument consolidate(
            String documentPath,
            List<ExtractedKeyValuePairs> extractions) {

        log.info("Starting consolidation for {} with {} page extractions",
            documentPath, extractions.size());

        Instant startTime = Instant.now();

        // 1. Build value clusters from all extractions
        Map<String, ValueCluster> clusters = buildClusters(extractions);
        log.debug("Built {} value clusters from extractions", clusters.size());

        // 2. Consolidate each cluster
        double threshold = config.getConfidenceScoring().getConflictThreshold();
        Map<String, ConsolidatedValue> globalMetadata = new LinkedHashMap<>();
        List<ConflictReport> unresolvedConflicts = new ArrayList<>();

        int unanimousCount = 0;
        int autoResolvedCount = 0;
        int manualReviewCount = 0;

        for (Map.Entry<String, ValueCluster> entry : clusters.entrySet()) {
            String canonicalKey = entry.getKey();
            ValueCluster cluster = entry.getValue();

            // Select and apply strategy
            ConsolidationStrategy strategy = strategySelector.selectStrategy(cluster);
            ConsolidatedValue consolidated = strategy.consolidate(cluster, threshold);

            globalMetadata.put(canonicalKey, consolidated);

            // Track statistics
            if (cluster.isUnanimous()) {
                unanimousCount++;
            } else if (consolidated.autoResolved()) {
                autoResolvedCount++;
            } else {
                manualReviewCount++;
                unresolvedConflicts.add(buildConflictReport(cluster, consolidated));
            }

            log.debug("Consolidated key '{}' -> '{}' (method: {}, confidence: {:.2f})",
                canonicalKey, consolidated.bestValue(),
                consolidated.method(), consolidated.confidenceScore());
        }

        // 3. Build page-specific data map
        Map<Integer, Map<String, String>> pageSpecificData = buildPageSpecificData(extractions);

        // 4. Build statistics using builder
        ConsolidationStats.Builder statsBuilder = ConsolidationStats.builder()
            .totalKeys(clusters.size());

        // Add confidence scores
        for (ConsolidatedValue cv : globalMetadata.values()) {
            statsBuilder.addConfidence(cv.confidenceScore());
        }

        // Set counts
        for (int i = 0; i < unanimousCount; i++) statsBuilder.incrementUnanimous();
        for (int i = 0; i < autoResolvedCount; i++) statsBuilder.incrementConsolidated();
        for (int i = 0; i < manualReviewCount; i++) statsBuilder.incrementConflicting();

        ConsolidationStats stats = statsBuilder.build();

        log.info("Consolidation complete: {} total keys, {} unanimous, {} consolidated, {} conflicting",
            stats.totalKeys(), stats.unanimousKeys(),
            stats.consolidatedKeys(), stats.conflictingKeys());

        return new ConsolidatedDocument(
            documentPath,
            extractions.size(),
            Instant.now(),
            globalMetadata,
            pageSpecificData,
            unresolvedConflicts,
            extractions,
            stats
        );
    }

    /**
     * Build value clusters from all extractions, grouping by normalized key.
     */
    private Map<String, ValueCluster> buildClusters(List<ExtractedKeyValuePairs> extractions) {
        Map<String, List<ValueOccurrence>> occurrencesByKey = new LinkedHashMap<>();
        Map<String, NormalizedKey> normalizedKeys = new HashMap<>();

        for (ExtractedKeyValuePairs extraction : extractions) {
            int pageNumber = extraction.pageNumber();
            PageClassification pageType = inferPageClassification(extraction);
            Instant extractedAt = Instant.now();

            // Process each key-value pair
            if (extraction.pairs() != null) {
                for (Map.Entry<String, String> pair : extraction.pairs().entrySet()) {
                    String originalKey = pair.getKey();
                    String value = pair.getValue();

                    if (value == null || value.isBlank()) {
                        continue;
                    }

                    // Normalize the key
                    NormalizedKey normalized = keyNormalizer.normalize(originalKey);
                    String canonicalKey = normalized.canonicalKey();

                    // Store the normalized key (use first encountered)
                    normalizedKeys.putIfAbsent(canonicalKey, normalized);

                    // Create occurrence with default confidence
                    ValueOccurrence occurrence = new ValueOccurrence(
                        value.trim(),
                        pageNumber,
                        pageType,
                        1.0, // Default confidence
                        extractedAt
                    );

                    // Add to cluster
                    occurrencesByKey
                        .computeIfAbsent(canonicalKey, k -> new ArrayList<>())
                        .add(occurrence);
                }
            }
        }

        // Convert to ValueCluster objects
        Map<String, ValueCluster> clusters = new LinkedHashMap<>();
        for (Map.Entry<String, List<ValueOccurrence>> entry : occurrencesByKey.entrySet()) {
            String canonicalKey = entry.getKey();
            NormalizedKey key = normalizedKeys.get(canonicalKey);
            List<ValueOccurrence> occurrences = entry.getValue();

            clusters.put(canonicalKey, new ValueCluster(key, occurrences));
        }

        return clusters;
    }

    /**
     * Infer page classification based on heuristics.
     */
    private PageClassification inferPageClassification(ExtractedKeyValuePairs extraction) {
        // Heuristic based on content
        int pairCount = extraction.pairs() != null ? extraction.pairs().size() : 0;

        if (extraction.pageNumber() == 1) {
            return PageClassification.COVER;
        } else if (pairCount > 10) {
            return PageClassification.TABLE_HEAVY;
        } else {
            return PageClassification.TEXT_HEAVY;
        }
    }

    /**
     * Build page-specific data preserving original extractions.
     */
    private Map<Integer, Map<String, String>> buildPageSpecificData(
            List<ExtractedKeyValuePairs> extractions) {

        Map<Integer, Map<String, String>> pageData = new LinkedHashMap<>();

        for (ExtractedKeyValuePairs extraction : extractions) {
            if (extraction.pairs() != null) {
                pageData.put(extraction.pageNumber(),
                    new LinkedHashMap<>(extraction.pairs()));
            }
        }

        return pageData;
    }

    /**
     * Build a conflict report for unresolved conflicts.
     */
    private ConflictReport buildConflictReport(ValueCluster cluster, ConsolidatedValue consolidated) {
        return ConflictReport.from(
            cluster,
            consolidated.bestValue(),
            consolidated.confidenceScore(),
            consolidated.method(),
            consolidated.reasoning()
        );
    }
}
