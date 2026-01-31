package com.fiveive.agent;

import com.embabel.agent.api.common.Ai;
import com.fiveive.domain.*;
import com.fiveive.service.TabulaExtractionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for DocumentProcessorAgent with full Spring context.
 * Requires ANTHROPIC_API_KEY environment variable.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
class DocumentProcessorAgentIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessorAgentIntegrationTest.class);

    private static final String TEST_PDF_PATH =
        "/home/jpvel/Workspace/tabula-java/src/test/resources/technology/tabula/Al Mazaya - 2024 .pdf";

    @Autowired
    private DocumentProcessorAgent agent;

    @Autowired
    private TabulaExtractionService tabulaService;

    @Autowired
    private Ai ai;

    @Test
    void testFullDocumentProcessingFlow() throws Exception {
        File pdfFile = new File(TEST_PDF_PATH);
        assertTrue(pdfFile.exists(), "Test PDF should exist");

        log.info("Starting full document processing for: {}", TEST_PDF_PATH);

        // Step 1: Load document
        DocumentRequest request = new DocumentRequest(TEST_PDF_PATH);
        DocumentProcessorAgent.ParsedDocument parsed = agent.loadDocument(request);

        assertNotNull(parsed);
        assertTrue(parsed.totalPages() > 0);
        log.info("Loaded {} pages", parsed.totalPages());

        // Step 2: Extract tables
        DocumentProcessorAgent.TableExtractionResult tableResult = agent.extractTables(parsed);

        assertNotNull(tableResult);
        log.info("Extracted {} tables", tableResult.allTables().size());

        // Step 3: Extract key-value pairs using LLM
        DocumentProcessorAgent.KeyValueExtractionResult kvResult =
            agent.extractKeyValuePairs(parsed, tableResult, ai);

        assertNotNull(kvResult);
        log.info("Extracted key-value pairs from {} pages", kvResult.pairsByPage().size());

        // Step 4: Classify pages
        DocumentProcessorAgent.PageClassificationResult classificationResult =
            agent.classifyPages(parsed, tableResult, ai);

        assertNotNull(classificationResult);
        log.info("Classified {} pages", classificationResult.classifications().size());

        // Step 5: Build final graph
        DocumentGraph result = agent.buildDocumentGraph(
            parsed, tableResult, kvResult, classificationResult, ai);

        // Verify result structure
        assertNotNull(result, "Should produce a DocumentGraph");
        assertEquals(TEST_PDF_PATH, result.documentPath());
        assertTrue(result.totalPages() > 0, "Should have at least one page");
        assertNotNull(result.pages());
        assertNotNull(result.globalKeyValues());
        assertNotNull(result.jsonRepresentation());

        // Log results
        log.info("=== Document Processing Results ===");
        log.info("Total pages: {}", result.totalPages());
        log.info("Global key-values: {}", result.globalKeyValues().size());

        for (DocumentGraph.PageExtraction page : result.pages()) {
            log.info("Page {} [{}]: {} tables, {} KV pairs",
                page.pageNumber(),
                page.classification(),
                page.tables().size(),
                page.keyValuePairs().pairs().size());
        }

        // Log JSON (truncated)
        String json = result.jsonRepresentation();
        if (json.length() > 500) {
            log.info("JSON output (truncated):\n{}", json.substring(0, 500) + "...");
        } else {
            log.info("JSON output:\n{}", json);
        }
    }

    @Test
    void testGlobalKeyValueExtraction() throws Exception {
        File pdfFile = new File(TEST_PDF_PATH);
        assertTrue(pdfFile.exists(), "Test PDF should exist");

        DocumentRequest request = new DocumentRequest(TEST_PDF_PATH);
        DocumentProcessorAgent.ParsedDocument parsed = agent.loadDocument(request);
        DocumentProcessorAgent.TableExtractionResult tableResult = agent.extractTables(parsed);
        DocumentProcessorAgent.KeyValueExtractionResult kvResult =
            agent.extractKeyValuePairs(parsed, tableResult, ai);
        DocumentProcessorAgent.PageClassificationResult classificationResult =
            agent.classifyPages(parsed, tableResult, ai);

        DocumentGraph result = agent.buildDocumentGraph(
            parsed, tableResult, kvResult, classificationResult, ai);

        assertNotNull(result);

        // Verify that global key-values were extracted
        log.info("Global metadata extracted:");
        result.globalKeyValues().forEach((key, value) ->
            log.info("  {}: {}", key, value));

        // Verify page classifications
        for (DocumentGraph.PageExtraction page : result.pages()) {
            assertNotNull(page.classification(), "Each page should have a classification");
        }
    }
}
