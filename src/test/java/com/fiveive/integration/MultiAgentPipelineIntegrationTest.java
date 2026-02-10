package com.fiveive.integration;

import com.fiveive.agent.v2.DocumentProcessorAgentV2;
import com.fiveive.agent.v3.agents.*;
import com.fiveive.agent.v3.domain.PipelineResult;
import com.fiveive.agent.v3.orchestrator.DocumentPipelineOrchestrator;
import com.fiveive.classification.impl.HeuristicPageClassifier;
import com.fiveive.domain.DocumentGraph;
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

/**
 * Integration test verifying that the V3 multi-agent pipeline produces
 * equivalent output to the V2 single-agent pipeline.
 */
class MultiAgentPipelineIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(MultiAgentPipelineIntegrationTest.class);
    private static final String TEST_PDF_PATH =
        "/home/jpvel/agent-test/Al_Mazaya_2024_10pages.pdf";

    private DocumentPipelineOrchestrator v3Orchestrator;
    private DocumentProcessorAgentV2 v2Agent;

    @BeforeEach
    void setUp() {
        var loader = new TabulaDocumentLoader();
        var tableExtractor = new TabulaTableExtractor();
        var mockKvExtractor = new MockKeyValueExtractor();
        var classifier = new HeuristicPageClassifier();
        var graphBuilder = new DocumentGraphBuilder();
        var feedbackLoop = new QualityValidationFeedbackLoop();

        // V3 multi-agent
        v3Orchestrator = new DocumentPipelineOrchestrator(
            new DocumentLoaderAgent(loader),
            new TableExtractorAgent(tableExtractor),
            new KeyValueExtractorAgent(mockKvExtractor),
            new PageClassifierAgent(classifier),
            new KeyConsolidationAgent(null),
            new GraphBuilderAgent(graphBuilder, feedbackLoop)
        );

        // V2 single agent
        v2Agent = new DocumentProcessorAgentV2(
            loader, tableExtractor, mockKvExtractor,
            classifier, graphBuilder, feedbackLoop, null
        );
    }

    @Test
    void testV3ProducesValidOutput() {
        PipelineResult v3Result = v3Orchestrator.processDocument(TEST_PDF_PATH);

        assertNotNull(v3Result);
        assertNotNull(v3Result.documentGraph());

        DocumentGraph graph = v3Result.documentGraph();
        assertEquals(TEST_PDF_PATH, graph.documentPath());
        assertEquals(10, graph.totalPages());
        assertEquals(10, graph.pages().size());
        assertNotNull(graph.jsonRepresentation());
        assertFalse(graph.jsonRepresentation().isEmpty());

        // All pages should have classifications
        for (var page : graph.pages()) {
            assertNotNull(page.classification());
        }

        log.info("V3 pipeline: {} pages, JSON length {}, {} stage reports",
            graph.totalPages(), graph.jsonRepresentation().length(),
            v3Result.stageReports().size());
    }

    @Test
    void testV3MatchesV2Output() {
        PipelineResult v3Result = v3Orchestrator.processDocument(TEST_PDF_PATH);
        DocumentGraph v2Result = v2Agent.processDocument(TEST_PDF_PATH);

        DocumentGraph v3Graph = v3Result.documentGraph();

        // Same document path and page count
        assertEquals(v2Result.documentPath(), v3Graph.documentPath());
        assertEquals(v2Result.totalPages(), v3Graph.totalPages());
        assertEquals(v2Result.pages().size(), v3Graph.pages().size());

        // Same page classifications
        for (int i = 0; i < v2Result.pages().size(); i++) {
            assertEquals(
                v2Result.pages().get(i).classification(),
                v3Graph.pages().get(i).classification(),
                "Page " + (i + 1) + " classification should match");
        }

        log.info("V3 output matches V2: {} pages, classifications aligned",
            v3Graph.totalPages());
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
}
