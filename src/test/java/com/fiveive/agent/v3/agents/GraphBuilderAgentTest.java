package com.fiveive.agent.v3.agents;

import com.fiveive.agent.v3.domain.*;
import com.fiveive.domain.DocumentGraph;
import com.fiveive.domain.DocumentGraph.PageClassification;
import com.fiveive.domain.ExtractedKeyValuePairs;
import com.fiveive.domain.ExtractedTable;
import com.fiveive.domain.PageContent;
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

class GraphBuilderAgentTest {

    private static final Logger log = LoggerFactory.getLogger(GraphBuilderAgentTest.class);

    private GraphBuilderAgent agent;

    @BeforeEach
    void setUp() {
        agent = new GraphBuilderAgent(
            new DocumentGraphBuilder(),
            new QualityValidationFeedbackLoop()
        );
    }

    @Test
    void testBuildGraphWithAllInputs() {
        GraphBuildInputs inputs = createInputs(
            Map.of("Company", "Test Corp"));

        DocumentGraph result = agent.buildDocumentGraph(inputs);

        assertNotNull(result);
        assertEquals("/fake.pdf", result.documentPath());
        assertEquals(2, result.totalPages());
        assertNotNull(result.jsonRepresentation());
        assertFalse(result.jsonRepresentation().isEmpty());
        assertNotEquals("{}", result.jsonRepresentation());

        log.info("Built graph: {} pages, JSON length {}",
            result.totalPages(), result.jsonRepresentation().length());
    }

    @Test
    void testBuildGraphWithEmptyData() {
        GraphBuildInputs inputs = createInputs(Collections.emptyMap());

        DocumentGraph result = agent.buildDocumentGraph(inputs);

        assertNotNull(result);
        assertEquals(2, result.totalPages());
        assertNotNull(result.jsonRepresentation());
    }

    @Test
    void testBuildGraphWithNullConsolidatedDocument() {
        // ConsolidatedKeyValuesResult with null document but valid metadata
        LoadedDocument loaded = createLoadedDocument();
        ExtractedTablesResult tables = new ExtractedTablesResult("/fake.pdf",
            Collections.emptyList(), Collections.emptyMap());
        ExtractedKeyValuesResult kvResult = new ExtractedKeyValuesResult(
            Collections.emptyList(), Map.of("Key", "Value"));
        ClassifiedPagesResult classifications = new ClassifiedPagesResult(
            Map.of(1, PageClassification.COVER, 2, PageClassification.TEXT_HEAVY));
        ConsolidatedKeyValuesResult consolidated = new ConsolidatedKeyValuesResult(
            null, Map.of("Key", "ConsolidatedValue"));

        GraphBuildInputs inputs = new GraphBuildInputs(
            loaded, tables, kvResult, classifications, consolidated);

        DocumentGraph result = agent.buildDocumentGraph(inputs);

        assertNotNull(result);
        // Should use consolidated metadata
        assertTrue(result.globalKeyValues().containsKey("Key"));
    }

    @Test
    void testBuildGraphFeedbackLoopRuns() {
        GraphBuildInputs inputs = createInputs(Collections.emptyMap());

        // The feedback loop should run and the graph should still be valid
        DocumentGraph result = agent.buildDocumentGraph(inputs);

        assertNotNull(result);
        assertNotNull(result.pages());
        assertEquals(2, result.pages().size());
    }

    private GraphBuildInputs createInputs(Map<String, String> metadata) {
        LoadedDocument loaded = createLoadedDocument();
        ExtractedTablesResult tables = new ExtractedTablesResult("/fake.pdf",
            Collections.emptyList(), Collections.emptyMap());
        ExtractedKeyValuesResult kvResult = new ExtractedKeyValuesResult(
            List.of(
                new ExtractedKeyValuePairs(1, Collections.emptyMap(),
                    Collections.emptyList(), Collections.emptyList()),
                new ExtractedKeyValuePairs(2, Collections.emptyMap(),
                    Collections.emptyList(), Collections.emptyList())
            ), metadata);
        ClassifiedPagesResult classifications = new ClassifiedPagesResult(
            Map.of(1, PageClassification.COVER, 2, PageClassification.TEXT_HEAVY));
        ConsolidatedKeyValuesResult consolidated = new ConsolidatedKeyValuesResult(
            null, metadata);

        return new GraphBuildInputs(loaded, tables, kvResult, classifications, consolidated);
    }

    private LoadedDocument createLoadedDocument() {
        return new LoadedDocument("/fake.pdf", 2, List.of(
            new PageContent(1, "Cover page", Collections.emptyList()),
            new PageContent(2, "Text content here", Collections.emptyList())
        ));
    }
}
