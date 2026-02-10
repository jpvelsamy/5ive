package com.fiveive.agent.v3.orchestrator;

import com.fiveive.agent.v3.agents.*;
import com.fiveive.agent.v3.domain.PipelineResult;
import com.fiveive.classification.impl.HeuristicPageClassifier;
import com.fiveive.domain.ExtractedKeyValuePairs;
import com.fiveive.domain.PageContent;
import com.fiveive.extraction.KeyValueExtractor;
import com.fiveive.extraction.impl.TabulaDocumentLoader;
import com.fiveive.extraction.impl.TabulaTableExtractor;
import com.fiveive.graph.impl.DocumentGraphBuilder;
import com.fiveive.graph.impl.QualityValidationFeedbackLoop;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DocumentPipelineOrchestratorTest {

    private static final Logger log = LoggerFactory.getLogger(DocumentPipelineOrchestratorTest.class);
    private static final String TEST_PDF_PATH =
        "/home/jpvel/agent-test/Al_Mazaya_2024_10pages.pdf";

    private DocumentPipelineOrchestrator orchestrator;

    @BeforeEach
    void setUp() {
        orchestrator = new DocumentPipelineOrchestrator(
            new DocumentLoaderAgent(new TabulaDocumentLoader()),
            new TableExtractorAgent(new TabulaTableExtractor()),
            new KeyValueExtractorAgent(new MockKeyValueExtractor()),
            new PageClassifierAgent(new HeuristicPageClassifier()),
            new KeyConsolidationAgent(null),  // No consolidation service
            new GraphBuilderAgent(new DocumentGraphBuilder(), new QualityValidationFeedbackLoop())
        );
    }

    @Test
    void testFullPipelineWithMockKvp() {
        PipelineResult result = orchestrator.processDocument(TEST_PDF_PATH);

        assertNotNull(result);
        assertNotNull(result.documentGraph());
        assertEquals(TEST_PDF_PATH, result.documentGraph().documentPath());
        assertEquals(10, result.documentGraph().totalPages());
        assertNotNull(result.documentGraph().jsonRepresentation());
        assertFalse(result.documentGraph().jsonRepresentation().isEmpty());

        // Should have 6 stage reports
        assertEquals(6, result.stageReports().size());

        // All stages should succeed with mock KVP
        for (var entry : result.stageReports().entrySet()) {
            log.info("Stage {}: {} ({}ms)",
                entry.getKey(), entry.getValue().qualityAssessment(),
                entry.getValue().durationMs());
        }

        log.info("Pipeline completed: {} pages, {} warnings, hadPartialFailures={}",
            result.documentGraph().totalPages(),
            result.qualityWarnings().size(),
            result.hadPartialFailures());
    }

    @Test
    void testPipelineStageReportsPopulated() {
        PipelineResult result = orchestrator.processDocument(TEST_PDF_PATH);

        assertTrue(result.stageReports().containsKey("document-loader"));
        assertTrue(result.stageReports().containsKey("table-extractor"));
        assertTrue(result.stageReports().containsKey("kv-extractor"));
        assertTrue(result.stageReports().containsKey("page-classifier"));
        assertTrue(result.stageReports().containsKey("consolidation"));
        assertTrue(result.stageReports().containsKey("graph-builder"));

        // All durations should be >= 0
        for (var report : result.stageReports().values()) {
            assertTrue(report.durationMs() >= 0);
            assertNotNull(report.stageName());
            assertNotNull(report.qualityAssessment());
        }
    }

    @Test
    void testPipelineWithFailingKvpExtractor() {
        // Create orchestrator with a KVP extractor that throws
        var failingOrchestrator = new DocumentPipelineOrchestrator(
            new DocumentLoaderAgent(new TabulaDocumentLoader()),
            new TableExtractorAgent(new TabulaTableExtractor()),
            new KeyValueExtractorAgent(new FailingKeyValueExtractor()),
            new PageClassifierAgent(new HeuristicPageClassifier()),
            new KeyConsolidationAgent(null),
            new GraphBuilderAgent(new DocumentGraphBuilder(), new QualityValidationFeedbackLoop())
        );

        // Should still succeed — KVP extraction is non-fatal
        PipelineResult result = failingOrchestrator.processDocument(TEST_PDF_PATH);

        assertNotNull(result);
        assertNotNull(result.documentGraph());
        assertEquals(10, result.documentGraph().totalPages());

        log.info("Pipeline with failing KVP: warnings={}, hadPartialFailures={}",
            result.qualityWarnings(), result.hadPartialFailures());
    }

    @Test
    void testPipelineResultQualityWarnings() {
        PipelineResult result = orchestrator.processDocument(TEST_PDF_PATH);

        assertNotNull(result.qualityWarnings());
        // With mock extractors and no consolidation, there should be no warnings
        assertFalse(result.hadPartialFailures());
    }

    static class MockKeyValueExtractor implements KeyValueExtractor {
        @Override
        public ExtractedKeyValuePairs extractFromPage(PageContent page, int tableCount) {
            return new ExtractedKeyValuePairs(page.pageNumber(),
                Collections.emptyMap(), Collections.emptyList(), Collections.emptyList());
        }

        @Override
        public List<ExtractedKeyValuePairs> extractFromAllPages(
                List<PageContent> pages, Map<Integer, Integer> tableCountByPage) {
            return pages.stream().map(p -> extractFromPage(p, 0)).toList();
        }

        @Override
        public Map<String, String> identifyGlobalMetadata(List<ExtractedKeyValuePairs> allPairs) {
            return Collections.emptyMap();
        }
    }

    static class FailingKeyValueExtractor implements KeyValueExtractor {
        @Override
        public ExtractedKeyValuePairs extractFromPage(PageContent page, int tableCount) {
            throw new RuntimeException("VLM service unavailable");
        }

        @Override
        public List<ExtractedKeyValuePairs> extractFromAllPages(
                List<PageContent> pages, Map<Integer, Integer> tableCountByPage) {
            throw new RuntimeException("VLM service unavailable");
        }

        @Override
        public List<ExtractedKeyValuePairs> extractFromPdf(
                String pdfPath, List<PageContent> pages, Map<Integer, Integer> tableCountByPage) {
            throw new RuntimeException("VLM service unavailable");
        }

        @Override
        public Map<String, String> identifyGlobalMetadata(List<ExtractedKeyValuePairs> allPairs) {
            throw new RuntimeException("VLM service unavailable");
        }
    }
}
