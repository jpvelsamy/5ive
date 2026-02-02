package com.fiveive.integration;

import com.fiveive.agent.v2.DocumentProcessorAgentV2;
import com.fiveive.classification.PageClassifier;
import com.fiveive.classification.impl.HeuristicPageClassifier;
import com.fiveive.curation.config.CurationConfiguration;
import com.fiveive.curation.model.ConsolidatedDocument;
import com.fiveive.curation.model.ConsolidatedValue;
import com.fiveive.curation.normalizer.RuleBasedKeyNormalizer;
import com.fiveive.curation.scorer.WeightedConfidenceScorer;
import com.fiveive.curation.service.KeyConsolidationService;
import com.fiveive.curation.strategy.*;
import com.fiveive.domain.DocumentGraph;
import com.fiveive.domain.ExtractedKeyValuePairs;
import com.fiveive.domain.PageContent;
import com.fiveive.extraction.DocumentLoader;
import com.fiveive.extraction.KeyValueExtractor;
import com.fiveive.extraction.TableExtractor;
import com.fiveive.extraction.impl.TabulaDocumentLoader;
import com.fiveive.extraction.impl.TabulaTableExtractor;
import com.fiveive.graph.FeedbackLoop;
import com.fiveive.graph.GraphBuilder;
import com.fiveive.graph.impl.DocumentGraphBuilder;
import com.fiveive.graph.impl.QualityValidationFeedbackLoop;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration test demonstrating the Key Consolidation Agent in action.
 */
class ConsolidationIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(ConsolidationIntegrationTest.class);
    private static final String TEST_PDF = "test-documents/test_10_pages.pdf";

    private DocumentProcessorAgentV2 agent;
    private KeyConsolidationService consolidationService;

    @BeforeEach
    void setUp() {
        // Set up all dependencies
        DocumentLoader documentLoader = new TabulaDocumentLoader();
        TableExtractor tableExtractor = new TabulaTableExtractor();
        PageClassifier pageClassifier = new HeuristicPageClassifier();
        GraphBuilder graphBuilder = new DocumentGraphBuilder();
        FeedbackLoop feedbackLoop = new QualityValidationFeedbackLoop();

        // Set up consolidation service
        CurationConfiguration config = new CurationConfiguration();
        var keyNormalizer = new RuleBasedKeyNormalizer(config);
        var scorer = new WeightedConfidenceScorer(config);
        List<ConsolidationStrategy> strategies = List.of(
            new UnanimousStrategy(),
            new MajorityVoteStrategy(scorer),
            new AuthorityBasedStrategy(scorer),
            new LongestValueStrategy(scorer),
            new FirstOccurrenceStrategy(scorer)
        );
        var strategySelector = new StrategySelector(strategies, config);
        consolidationService = new KeyConsolidationService(keyNormalizer, strategySelector, config);

        // Mock KV extractor that simulates extracted values with some conflicts
        KeyValueExtractor mockKvExtractor = new MockKeyValueExtractor();

        agent = new DocumentProcessorAgentV2(
            documentLoader,
            tableExtractor,
            mockKvExtractor,
            pageClassifier,
            graphBuilder,
            feedbackLoop,
            consolidationService
        );
    }

    @Test
    void testConsolidationWithMockData() {
        log.info("=".repeat(60));
        log.info("CONSOLIDATION INTEGRATION TEST");
        log.info("=".repeat(60));

        // Create mock page content (simulating 10 pages)
        List<PageContent> mockPages = new ArrayList<>();
        for (int i = 1; i <= 10; i++) {
            mockPages.add(new PageContent(i, "Mock content for page " + i, List.of()));
        }

        // Create mock extractor and get extractions
        MockKeyValueExtractor mockExtractor = new MockKeyValueExtractor();
        List<ExtractedKeyValuePairs> extractions = mockExtractor.extractFromAllPages(mockPages, Map.of());

        log.info("Simulated {} page extractions", extractions.size());

        // Run consolidation directly
        ConsolidatedDocument consolidated = consolidationService.consolidate("/mock/document.pdf", extractions);

        assertNotNull(consolidated);

        log.info("\n--- CONSOLIDATION DETAILS ---");
        log.info("Total keys: {}", consolidated.stats().totalKeys());
        log.info("Unanimous: {}", consolidated.stats().unanimousKeys());
        log.info("Auto-resolved: {}", consolidated.stats().consolidatedKeys());
        log.info("Need review: {}", consolidated.stats().conflictingKeys());

        log.info("\n--- CONSOLIDATED VALUES WITH CONFIDENCE ---");
        consolidated.globalMetadata().forEach((key, cv) -> {
            log.info("  {} = '{}' (confidence: {}%, method: {})",
                key, cv.bestValue(), String.format("%.1f", cv.confidenceScore() * 100), cv.method());
            if (cv.hasAlternatives()) {
                cv.alternatives().forEach(alt ->
                    log.info("      ALT: '{}' (score: {}%)",
                        alt.value(), String.format("%.1f", alt.score() * 100))
                );
            }
        });

        if (consolidated.hasConflicts()) {
            log.info("\n--- CONFLICTS NEEDING REVIEW ---");
            consolidated.unresolvedConflicts().forEach(conflict ->
                log.info("  {} - suggested: '{}' ({}%)",
                    conflict.key().canonicalKey(),
                    conflict.suggestedValue(),
                    String.format("%.1f", conflict.suggestedConfidence() * 100))
            );
        }

        // Assertions
        assertTrue(consolidated.stats().totalKeys() > 0);
        assertFalse(consolidated.globalMetadata().isEmpty());

        log.info("\n" + "=".repeat(60));
        log.info("TEST COMPLETED SUCCESSFULLY");
        log.info("=".repeat(60));
    }

    /**
     * Mock KeyValueExtractor that produces values with some conflicts.
     */
    static class MockKeyValueExtractor implements KeyValueExtractor {

        @Override
        public ExtractedKeyValuePairs extractFromPage(PageContent page, int existingTableCount) {
            int pageNum = page.pageNumber();

            // Simulate extracted KVPs with some variations across pages
            Map<String, String> pairs = new LinkedHashMap<>();

            if (pageNum == 1) {
                // Cover page - most authoritative
                pairs.put("Document Title", "Annual Financial Report 2024");
                pairs.put("Company Name", "Acme Corporation");
                pairs.put("Report Date", "December 31, 2024");
                pairs.put("Total Revenue", "$1,250,000.00");
            } else if (pageNum == 2) {
                // Second page with some variations
                pairs.put("Company", "Acme Corp");  // Shorter version
                pairs.put("Date", "12/31/2024");    // Different format
                pairs.put("Revenue", "$1,250,000"); // No cents
            } else if (pageNum == 3) {
                pairs.put("Organization", "Acme Corporation");  // Same as page 1
                pairs.put("Fiscal Year End", "2024-12-31");     // ISO format
                pairs.put("Total Revenue", "$1,250,000.00");    // Same as page 1
            } else if (pageNum <= 5) {
                // Financial pages
                pairs.put("Net Income", "$350,000");
                pairs.put("Total Assets", "$5,500,000");
                pairs.put("Company", "Acme Corporation");
            } else {
                // Later pages - less authoritative
                pairs.put("Report Period", "FY 2024");
                pairs.put("Prepared By", "Finance Department");
            }

            return new ExtractedKeyValuePairs(
                pageNum,
                pairs,
                List.of(),
                List.of()
            );
        }

        @Override
        public Map<String, String> identifyGlobalMetadata(List<ExtractedKeyValuePairs> allPairs) {
            // Return empty - let consolidation handle it
            return Map.of();
        }

        @Override
        public List<ExtractedKeyValuePairs> extractFromAllPages(
                List<PageContent> pages,
                Map<Integer, Integer> tableCountByPage) {
            List<ExtractedKeyValuePairs> results = new ArrayList<>();
            for (PageContent page : pages) {
                results.add(extractFromPage(page, tableCountByPage.getOrDefault(page.pageNumber(), 0)));
            }
            return results;
        }

        @Override
        public List<ExtractedKeyValuePairs> extractFromPdf(
                String pdfPath,
                List<PageContent> pages,
                Map<Integer, Integer> tableCountByPage) {
            return extractFromAllPages(pages, tableCountByPage);
        }
    }
}
