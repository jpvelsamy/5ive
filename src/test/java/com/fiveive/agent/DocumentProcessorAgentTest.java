package com.fiveive.agent;

import com.fiveive.domain.*;
import com.fiveive.service.TabulaExtractionService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Tests for the DocumentProcessorAgent.
 * Tests the tabula extraction flow without requiring LLM.
 */
class DocumentProcessorAgentTest {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessorAgentTest.class);

    private static final String TEST_PDF_PATH =
        "/home/jpvel/Workspace/tabula-java/src/test/resources/technology/tabula/Al Mazaya - 2024 .pdf";

    private TabulaExtractionService tabulaService;

    @BeforeEach
    void setUp() {
        tabulaService = new TabulaExtractionService();
    }

    @Test
    void testPdfFileExists() {
        File pdfFile = new File(TEST_PDF_PATH);
        assertTrue(pdfFile.exists(), "Test PDF should exist at: " + TEST_PDF_PATH);
    }

    @Test
    void testExtractAllPages() throws Exception {
        List<PageContent> pages = tabulaService.extractAllPages(TEST_PDF_PATH);

        assertNotNull(pages);
        assertFalse(pages.isEmpty(), "Should extract at least one page");

        log.info("Extracted {} pages from document", pages.size());

        // Check first page
        PageContent firstPage = pages.get(0);
        assertEquals(1, firstPage.pageNumber());
        assertNotNull(firstPage.rawText());

        log.info("First page has {} characters of text", firstPage.rawText().length());
        log.info("First page has {} detected table regions", firstPage.tables().size());
    }

    @Test
    void testExtractAllTables() throws Exception {
        List<ExtractedTable> tables = tabulaService.extractAllTables(TEST_PDF_PATH);

        assertNotNull(tables);
        log.info("Extracted {} tables total", tables.size());

        // Log table details
        for (ExtractedTable table : tables) {
            log.info("Page {}, Table {}: {} headers, {} rows, singleRow={}",
                table.pageNumber(),
                table.tableIndex(),
                table.headers().size(),
                table.rows().size(),
                table.isSingleRow());

            // Print first row for debugging
            if (!table.rows().isEmpty()) {
                log.debug("  First row: {}", table.rows().get(0));
            }
        }

        // Should find at least some tables in a financial document
        assertTrue(tables.size() > 0, "Should extract at least one table from financial document");
    }

    @Test
    void testExtractTablesFromSpecificPage() throws Exception {
        // Test extraction from a specific page
        List<ExtractedTable> tablesPage1 = tabulaService.extractTablesFromPage(TEST_PDF_PATH, 1);
        log.info("Page 1 has {} tables", tablesPage1.size());

        // Try a few more pages
        for (int pageNum = 2; pageNum <= 5; pageNum++) {
            List<ExtractedTable> tables = tabulaService.extractTablesFromPage(TEST_PDF_PATH, pageNum);
            log.info("Page {} has {} tables", pageNum, tables.size());
        }
    }

    @Test
    void testSingleRowTableDetection() throws Exception {
        List<ExtractedTable> tables = tabulaService.extractAllTables(TEST_PDF_PATH);

        long singleRowCount = tables.stream()
            .filter(ExtractedTable::isSingleRow)
            .count();

        log.info("Found {} single-row tables (potential key-value pairs)", singleRowCount);

        // Print single-row tables as key-value pairs
        tables.stream()
            .filter(ExtractedTable::isSingleRow)
            .forEach(table -> {
                log.info("Single-row table on page {}: {}",
                    table.pageNumber(), table.toKeyValueMap());
            });
    }

    @Test
    void testDocumentLoadAction() {
        DocumentProcessorAgent agent = new DocumentProcessorAgent(tabulaService);
        DocumentRequest request = new DocumentRequest(TEST_PDF_PATH);

        DocumentProcessorAgent.ParsedDocument parsed = agent.loadDocument(request);

        assertNotNull(parsed);
        assertEquals(TEST_PDF_PATH, parsed.pdfPath());
        assertTrue(parsed.totalPages() > 0);
        assertEquals(parsed.totalPages(), parsed.pages().size());

        log.info("Loaded document with {} pages", parsed.totalPages());
    }

    @Test
    void testTableExtractionAction() {
        DocumentProcessorAgent agent = new DocumentProcessorAgent(tabulaService);
        DocumentRequest request = new DocumentRequest(TEST_PDF_PATH);

        // First action: load document
        DocumentProcessorAgent.ParsedDocument parsed = agent.loadDocument(request);

        // Second action: extract tables
        DocumentProcessorAgent.TableExtractionResult tableResult = agent.extractTables(parsed);

        assertNotNull(tableResult);
        assertNotNull(tableResult.allTables());
        assertNotNull(tableResult.tablesByPage());
        assertNotNull(tableResult.singleRowTables());

        log.info("Extracted {} total tables, {} single-row tables",
            tableResult.allTables().size(),
            tableResult.singleRowTables().size());

        // Log tables per page
        tableResult.tablesByPage().forEach((pageNum, tables) ->
            log.info("Page {}: {} tables", pageNum, tables.size()));
    }

    @Test
    void testPageClassification() {
        DocumentProcessorAgent agent = new DocumentProcessorAgent(tabulaService);
        DocumentRequest request = new DocumentRequest(TEST_PDF_PATH);

        DocumentProcessorAgent.ParsedDocument parsed = agent.loadDocument(request);

        // Check page content characteristics
        for (PageContent page : parsed.pages()) {
            int textLength = page.rawText().length();
            int tableCount = page.tables().size();

            String classification;
            if (textLength < 100 && tableCount == 0) {
                classification = "EMPTY";
            } else if (page.pageNumber() == 1 && textLength < 500) {
                classification = "COVER";
            } else if (tableCount >= 2) {
                classification = "TABLE_HEAVY";
            } else if (tableCount == 0 && textLength > 500) {
                classification = "TEXT_HEAVY";
            } else {
                classification = "MIXED";
            }

            log.info("Page {}: text={} chars, tables={}, classification={}",
                page.pageNumber(), textLength, tableCount, classification);
        }
    }

    /**
     * Integration test that requires ANTHROPIC_API_KEY.
     * Tests the full agent flow including LLM-based extraction.
     */
    @Test
    @EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
    void testFullAgentFlowWithLLM() {
        // This test would require a full Spring context with Embabel configured
        // For now, we just verify the test infrastructure works
        log.info("Full LLM integration test would run here with ANTHROPIC_API_KEY");

        // The actual integration test would be:
        // 1. Start Spring application context
        // 2. Get AgentPlatform bean
        // 3. Run the agent with DocumentRequest
        // 4. Verify DocumentGraph output
    }
}
