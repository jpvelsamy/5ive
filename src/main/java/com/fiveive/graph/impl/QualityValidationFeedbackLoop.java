package com.fiveive.graph.impl;

import com.fiveive.domain.DocumentGraph;
import com.fiveive.domain.DocumentGraph.PageClassification;
import com.fiveive.domain.DocumentGraph.PageExtraction;
import com.fiveive.graph.FeedbackLoop;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Feedback loop implementation for quality validation.
 * Implements FeedbackLoop following Single Responsibility Principle.
 */
@Component
public class QualityValidationFeedbackLoop implements FeedbackLoop {

    private static final Logger log = LoggerFactory.getLogger(QualityValidationFeedbackLoop.class);

    private final Config config;

    public QualityValidationFeedbackLoop() {
        this.config = Config.defaults();
    }

    public QualityValidationFeedbackLoop(Config config) {
        this.config = config;
    }

    @Override
    public DocumentGraph refine(DocumentGraph graph) {
        log.info("Running feedback loop with {} iterations max", config.maxIterations());

        DocumentGraph current = graph;

        for (int iteration = 0; iteration < config.maxIterations(); iteration++) {
            if (!needsRefinement(current)) {
                log.info("Graph meets quality threshold after {} iterations", iteration);
                break;
            }

            log.debug("Refinement iteration {}", iteration + 1);
            current = performRefinementIteration(current);
        }

        // Cross-reference validation
        if (config.enableCrossReferenceValidation()) {
            current = validateCrossReferences(current);
        }

        return current;
    }

    @Override
    public boolean needsRefinement(DocumentGraph graph) {
        double qualityScore = calculateQualityScore(graph);
        boolean needsWork = qualityScore < config.qualityThreshold();

        log.debug("Quality score: {} (threshold: {}), needs refinement: {}",
            qualityScore, config.qualityThreshold(), needsWork);

        return needsWork;
    }

    private double calculateQualityScore(DocumentGraph graph) {
        if (graph.pages().isEmpty()) {
            return 0.0;
        }

        int totalPages = graph.pages().size();
        int pagesWithData = 0;

        for (PageExtraction page : graph.pages()) {
            boolean hasData = hasExtractedData(page);
            if (hasData || page.classification() == PageClassification.EMPTY) {
                pagesWithData++;
            }
        }

        // Calculate score based on data coverage
        double coverage = (double) pagesWithData / totalPages;

        // Bonus for having global metadata
        double metadataBonus = graph.globalKeyValues().isEmpty() ? 0.0 : 0.1;

        return Math.min(1.0, coverage + metadataBonus);
    }

    private boolean hasExtractedData(PageExtraction page) {
        return !page.tables().isEmpty() ||
            (page.keyValuePairs() != null && (
                !page.keyValuePairs().pairs().isEmpty() ||
                !page.keyValuePairs().formFields().isEmpty() ||
                !page.keyValuePairs().paragraphSummaries().isEmpty()
            ));
    }

    private DocumentGraph performRefinementIteration(DocumentGraph graph) {
        List<PageExtraction> refinedPages = new ArrayList<>();
        Map<String, String> additionalGlobalKv = new HashMap<>();

        for (PageExtraction page : graph.pages()) {
            // Check if page has minimal data but shouldn't be empty
            if (!hasExtractedData(page) &&
                page.classification() != PageClassification.EMPTY &&
                page.classification() != PageClassification.COVER) {

                log.debug("Page {} has minimal data for classification {}",
                    page.pageNumber(), page.classification());

                // In a full implementation, we could re-run extraction here
                // For now, we just flag it in logs
            }

            // Promote single-row tables to global metadata if they look like document info
            for (var table : page.tables()) {
                if (table.isSingleRow()) {
                    Map<String, String> kvMap = table.toKeyValueMap();
                    for (var entry : kvMap.entrySet()) {
                        if (looksLikeGlobalMetadata(entry.getKey())) {
                            additionalGlobalKv.put(entry.getKey(), entry.getValue());
                        }
                    }
                }
            }

            refinedPages.add(page);
        }

        // Merge additional global metadata
        Map<String, String> mergedGlobalKv = new LinkedHashMap<>(graph.globalKeyValues());
        mergedGlobalKv.putAll(additionalGlobalKv);

        return new DocumentGraph(
            graph.documentPath(),
            graph.totalPages(),
            refinedPages,
            mergedGlobalKv,
            graph.jsonRepresentation()
        );
    }

    private DocumentGraph validateCrossReferences(DocumentGraph graph) {
        log.debug("Validating cross-references");

        // Track key occurrences across pages
        Map<String, List<Integer>> keyOccurrences = new HashMap<>();

        for (PageExtraction page : graph.pages()) {
            if (page.keyValuePairs() != null && page.keyValuePairs().pairs() != null) {
                for (String key : page.keyValuePairs().pairs().keySet()) {
                    keyOccurrences.computeIfAbsent(key, k -> new ArrayList<>())
                        .add(page.pageNumber());
                }
            }
        }

        // Log duplicates for review
        for (var entry : keyOccurrences.entrySet()) {
            if (entry.getValue().size() > 1) {
                log.debug("Key '{}' appears on multiple pages: {}",
                    entry.getKey(), entry.getValue());
            }
        }

        // For now, we don't modify the graph, just validate
        return graph;
    }

    private boolean looksLikeGlobalMetadata(String key) {
        if (key == null || key.isEmpty()) {
            return false;
        }

        String keyLower = key.toLowerCase();
        Set<String> metadataIndicators = Set.of(
            "date", "title", "name", "company", "report",
            "document", "version", "author", "period", "year"
        );

        return metadataIndicators.stream().anyMatch(keyLower::contains);
    }
}
