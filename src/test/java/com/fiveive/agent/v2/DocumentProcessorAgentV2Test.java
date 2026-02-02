package com.fiveive.agent.v2;

import com.fiveive.classification.impl.HeuristicPageClassifier;
import com.fiveive.domain.*;
import com.fiveive.domain.DocumentGraph.PageClassification;
import com.fiveive.extraction.impl.TabulaDocumentLoader;
import com.fiveive.extraction.impl.TabulaTableExtractor;
import com.fiveive.graph.impl.DocumentGraphBuilder;
import com.fiveive.graph.impl.QualityValidationFeedbackLoop;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the SOLID-compliant DocumentProcessorAgentV2.
 * Tests the component integration without requiring LLM.
 */
class DocumentProcessorAgentV2Test {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessorAgentV2Test.class);

    private static final String TEST_PDF_PATH =
        "/home/jpvel/Workspace/tabula-java/src/test/resources/technology/tabula/Al Mazaya - 2024 .pdf";

    private TabulaDocumentLoader documentLoader;
    private TabulaTableExtractor tableExtractor;
    private HeuristicPageClassifier pageClassifier;
    private DocumentGraphBuilder graphBuilder;
    private QualityValidationFeedbackLoop feedbackLoop;

    @BeforeEach
    void setUp() {
        documentLoader = new TabulaDocumentLoader();
        tableExtractor = new TabulaTableExtractor();
        pageClassifier = new HeuristicPageClassifier();
        graphBuilder = new DocumentGraphBuilder();
        feedbackLoop = new QualityValidationFeedbackLoop();
    }

    @Test
    void testPdfFileExists() {
        File pdfFile = new File(TEST_PDF_PATH);
        assertTrue(pdfFile.exists(), "Test PDF should exist at: " + TEST_PDF_PATH);
    }

    @Test
    void testDocumentLoaderComponent() {
        List<PageContent> pages = documentLoader.loadDocument(TEST_PDF_PATH);

        assertNotNull(pages);
        assertFalse(pages.isEmpty());
        assertEquals(61, pages.size(), "Al Mazaya PDF should have 61 pages");

        log.info("DocumentLoader: Loaded {} pages", pages.size());
    }

    @Test
    void testTableExtractorComponent() {
        List<ExtractedTable> tables = tableExtractor.extractAllTables(TEST_PDF_PATH);

        assertNotNull(tables);
        log.info("TableExtractor: Extracted {} tables", tables.size());

        // Verify table structure
        for (ExtractedTable table : tables) {
            assertNotNull(table.rows());
            assertTrue(table.pageNumber() > 0);
        }
    }

    @Test
    void testPageClassifierComponent() {
        List<PageContent> pages = documentLoader.loadDocument(TEST_PDF_PATH);
        Map<Integer, List<ExtractedTable>> tablesByPage = tableExtractor.extractTablesByPage(TEST_PDF_PATH);

        // Convert to table count
        Map<Integer, Integer> tableCountByPage = new java.util.HashMap<>();
        tablesByPage.forEach((page, tables) -> tableCountByPage.put(page, tables.size()));

        Map<Integer, PageClassification> classifications =
            pageClassifier.classifyAllPages(pages, tableCountByPage);

        assertNotNull(classifications);
        assertEquals(pages.size(), classifications.size());

        // Log classification summary
        Map<PageClassification, Long> summary = new java.util.HashMap<>();
        for (PageClassification c : classifications.values()) {
            summary.merge(c, 1L, Long::sum);
        }
        log.info("PageClassifier summary: {}", summary);
    }

    @Test
    void testGraphBuilderComponent() {
        List<PageContent> pages = documentLoader.loadDocument(TEST_PDF_PATH);
        Map<Integer, List<ExtractedTable>> tablesByPage = tableExtractor.extractTablesByPage(TEST_PDF_PATH);

        Map<Integer, Integer> tableCountByPage = new java.util.HashMap<>();
        tablesByPage.forEach((page, tables) -> tableCountByPage.put(page, tables.size()));

        Map<Integer, PageClassification> classifications =
            pageClassifier.classifyAllPages(pages, tableCountByPage);

        // Build graph without LLM-extracted key-values
        DocumentGraph graph = graphBuilder.buildGraph(
            TEST_PDF_PATH,
            pages,
            tablesByPage,
            Collections.emptyList(),  // No LLM key-values for this test
            classifications,
            Collections.emptyMap()    // No global metadata
        );

        assertNotNull(graph);
        assertEquals(TEST_PDF_PATH, graph.documentPath());
        assertEquals(pages.size(), graph.totalPages());
        assertNotNull(graph.jsonRepresentation());
        assertFalse(graph.jsonRepresentation().isEmpty());

        log.info("GraphBuilder: Built graph with {} pages, JSON length: {}",
            graph.totalPages(), graph.jsonRepresentation().length());
    }

    @Test
    void testFeedbackLoopComponent() {
        // Create a minimal graph for testing
        DocumentGraph testGraph = new DocumentGraph(
            TEST_PDF_PATH,
            3,
            List.of(
                new DocumentGraph.PageExtraction(1, Collections.emptyList(),
                    emptyKvPairs(1), PageClassification.COVER),
                new DocumentGraph.PageExtraction(2, Collections.emptyList(),
                    emptyKvPairs(2), PageClassification.TEXT_HEAVY),
                new DocumentGraph.PageExtraction(3, Collections.emptyList(),
                    emptyKvPairs(3), PageClassification.TABLE_HEAVY)
            ),
            Collections.emptyMap(),
            "{}"
        );

        // Test feedback loop
        boolean needsRefinement = feedbackLoop.needsRefinement(testGraph);
        log.info("FeedbackLoop: needsRefinement = {}", needsRefinement);

        DocumentGraph refined = feedbackLoop.refine(testGraph);
        assertNotNull(refined);
    }

    @Test
    void testFullAgentFlowWithoutLlm() {
        // Create agent with mock key-value extractor (no LLM, no consolidation)
        DocumentProcessorAgentV2 agent = new DocumentProcessorAgentV2(
            documentLoader,
            tableExtractor,
            new MockKeyValueExtractor(),  // No LLM calls
            pageClassifier,
            graphBuilder,
            feedbackLoop,
            null  // No consolidation service
        );

        // Run the full flow
        DocumentGraph result = agent.processDocument(TEST_PDF_PATH);

        // Verify result
        assertNotNull(result);
        assertEquals(TEST_PDF_PATH, result.documentPath());
        assertEquals(61, result.totalPages());
        assertNotNull(result.pages());
        assertFalse(result.pages().isEmpty());
        assertNotNull(result.jsonRepresentation());

        log.info("Full V2 agent flow completed:");
        log.info("  - Total pages: {}", result.totalPages());
        log.info("  - Global metadata: {}", result.globalKeyValues().size());
        log.info("  - JSON length: {}", result.jsonRepresentation().length());

        // Log page classifications
        Map<PageClassification, Long> summary = new java.util.HashMap<>();
        for (var page : result.pages()) {
            summary.merge(page.classification(), 1L, Long::sum);
        }
        log.info("  - Classifications: {}", summary);
    }

    @Test
    void testActionChaining() {
        DocumentProcessorAgentV2 agent = new DocumentProcessorAgentV2(
            documentLoader,
            tableExtractor,
            new MockKeyValueExtractor(),
            pageClassifier,
            graphBuilder,
            feedbackLoop,
            null  // No consolidation service
        );

        // Test individual actions
        DocumentRequest request = new DocumentRequest(TEST_PDF_PATH);

        // Action 1
        DocumentProcessorAgentV2.LoadedDocument loaded = agent.loadDocument(request);
        assertNotNull(loaded);
        assertEquals(61, loaded.totalPages());

        // Action 2
        DocumentProcessorAgentV2.ExtractedTablesResult tables = agent.extractTables(loaded);
        assertNotNull(tables);
        assertNotNull(tables.tablesByPage());

        // Action 3
        DocumentProcessorAgentV2.ExtractedKeyValuesResult keyValues = agent.extractKeyValues(loaded, tables);
        assertNotNull(keyValues);

        // Action 4
        DocumentProcessorAgentV2.ClassifiedPagesResult classifications = agent.classifyPages(loaded, tables);
        assertNotNull(classifications);
        assertEquals(61, classifications.classifications().size());

        // Action 5 (Consolidation - optional)
        DocumentProcessorAgentV2.ConsolidatedKeyValuesResult consolidated = agent.consolidateKeyValues(loaded, keyValues);
        assertNotNull(consolidated);

        // Action 6 (Goal)
        DocumentGraph graph = agent.buildDocumentGraph(loaded, tables, keyValues, classifications, consolidated);
        assertNotNull(graph);

        log.info("All 6 actions executed successfully");
    }

    private ExtractedKeyValuePairs emptyKvPairs(int pageNumber) {
        return new ExtractedKeyValuePairs(
            pageNumber,
            Collections.emptyMap(),
            Collections.emptyList(),
            Collections.emptyList()
        );
    }

    /**
     * Mock KeyValueExtractor for testing without LLM.
     */
    static class MockKeyValueExtractor implements com.fiveive.extraction.KeyValueExtractor {
        @Override
        public ExtractedKeyValuePairs extractFromPage(PageContent page, int existingTableCount) {
            return new ExtractedKeyValuePairs(
                page.pageNumber(),
                Collections.emptyMap(),
                Collections.emptyList(),
                Collections.emptyList()
            );
        }

        @Override
        public List<ExtractedKeyValuePairs> extractFromAllPages(
                List<PageContent> pages,
                Map<Integer, Integer> tableCountByPage) {
            return pages.stream()
                .map(p -> extractFromPage(p, 0))
                .toList();
        }

        @Override
        public Map<String, String> identifyGlobalMetadata(List<ExtractedKeyValuePairs> allPairs) {
            return Collections.emptyMap();
        }
    }
}
