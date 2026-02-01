package com.fiveive.extraction;

import com.embabel.agent.api.common.Ai;
import com.fiveive.domain.ExtractedKeyValuePairs;
import com.fiveive.domain.PageContent;
import com.fiveive.extraction.impl.ClaudeKeyValueExtractor;
import com.fiveive.prompt.service.PromptService;
import com.fiveive.service.TabulaExtractionService;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.File;
import java.io.IOException;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Debug test for KVP extraction to diagnose why extractions yield no results.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
class KvpExtractionDebugTest {

    private static final Logger log = LoggerFactory.getLogger(KvpExtractionDebugTest.class);

    private static final String SOURCE_PDF_PATH = "/home/jpvel/agent-test/Al_Mazaya_2024.pdf";
    private static final String TEST_PDF_PATH = "/home/jpvel/agent-test/Al_Mazaya_2024_10pages.pdf";

    // Pages to extract for testing (1-indexed, covering different content types)
    private static final int[] TEST_PAGES = {1, 5, 10, 15, 20, 25, 30, 35, 40, 45};

    @Autowired
    private Ai ai;

    @Autowired
    private PromptService promptService;

    @Autowired
    private TabulaExtractionService tabulaService;

    @Autowired(required = false)
    private ClaudeKeyValueExtractor kvExtractor;

    @BeforeEach
    void createTestPdf() throws IOException {
        File testPdf = new File(TEST_PDF_PATH);
        if (testPdf.exists()) {
            log.info("Test PDF already exists: {}", TEST_PDF_PATH);
            return;
        }

        log.info("Creating test PDF with {} pages from {}", TEST_PAGES.length, SOURCE_PDF_PATH);

        try (PDDocument sourceDoc = Loader.loadPDF(new File(SOURCE_PDF_PATH));
             PDDocument testDoc = new PDDocument()) {

            int totalPages = sourceDoc.getNumberOfPages();
            log.info("Source document has {} pages", totalPages);

            for (int pageNum : TEST_PAGES) {
                if (pageNum <= totalPages) {
                    PDPage page = sourceDoc.getPage(pageNum - 1); // 0-indexed
                    testDoc.importPage(page);
                    log.info("Added page {} to test document", pageNum);
                } else {
                    log.warn("Page {} exceeds document pages ({})", pageNum, totalPages);
                }
            }

            testDoc.save(TEST_PDF_PATH);
            log.info("Created test PDF: {}", TEST_PDF_PATH);
        }
    }

    @Test
    void diagnosePageContentExtraction() throws IOException {
        log.info("=== DIAGNOSING PAGE CONTENT EXTRACTION ===");

        List<PageContent> pages = tabulaService.extractAllPages(TEST_PDF_PATH);
        log.info("Extracted {} pages", pages.size());

        for (PageContent page : pages) {
            String rawText = page.rawText();
            int textLength = rawText != null ? rawText.length() : 0;
            int tableCount = page.tables() != null ? page.tables().size() : 0;

            log.info("Page {}: textLength={}, tableCount={}",
                page.pageNumber(), textLength, tableCount);

            if (textLength > 0) {
                String preview = rawText.substring(0, Math.min(200, textLength))
                    .replaceAll("\\s+", " ");
                log.info("  Text preview: {}", preview);
            } else {
                log.warn("  WARNING: No text extracted from page {}", page.pageNumber());
            }
        }

        // Assert that at least some pages have text
        long pagesWithText = pages.stream()
            .filter(p -> p.rawText() != null && p.rawText().length() > 50)
            .count();

        log.info("Pages with substantial text (>50 chars): {}/{}", pagesWithText, pages.size());
        assertTrue(pagesWithText > 0, "At least some pages should have extracted text");
    }

    @Test
    void diagnosePromptRendering() {
        log.info("=== DIAGNOSING PROMPT RENDERING ===");

        // Check if prompt exists
        boolean hasPrompt = promptService.hasPrompt("extraction.keyvalue.page");
        log.info("Prompt 'extraction.keyvalue.page' exists: {}", hasPrompt);

        if (hasPrompt) {
            // Try rendering with sample data
            Map<String, Object> vars = new HashMap<>();
            vars.put("pageNumber", 1);
            vars.put("pageContent", "Sample Company Name: Al Mazaya\nDate: 2024\nAmount: 1,000,000 KWD");
            vars.put("tableCount", 2);
            vars.put("hasTableNote", true);

            String rendered = promptService.getRenderedPrompt("extraction.keyvalue.page", vars);
            log.info("Rendered prompt:\n{}", rendered);

            assertNotNull(rendered);
            assertTrue(rendered.contains("Al Mazaya"), "Prompt should contain injected content");
        } else {
            log.warn("Prompt not found - will use fallback");
        }
    }

    @Test
    void diagnoseSinglePageKvpExtraction() throws IOException {
        log.info("=== DIAGNOSING SINGLE PAGE KVP EXTRACTION ===");

        assertNotNull(kvExtractor, "ClaudeKeyValueExtractor should be injected");

        // Get first page with actual content
        List<PageContent> pages = tabulaService.extractAllPages(TEST_PDF_PATH);
        PageContent testPage = pages.stream()
            .filter(p -> p.rawText() != null && p.rawText().length() > 100)
            .findFirst()
            .orElse(pages.get(0));

        log.info("Testing KVP extraction on page {} (text length: {})",
            testPage.pageNumber(), testPage.rawText().length());

        // Log the actual text being sent
        String textToSend = testPage.rawText();
        if (textToSend.length() > 2000) {
            textToSend = textToSend.substring(0, 2000) + "...";
        }
        log.info("Page text:\n{}", textToSend);

        // Extract KVP
        long startTime = System.currentTimeMillis();
        ExtractedKeyValuePairs result = kvExtractor.extractFromPage(testPage, 0);
        long elapsed = System.currentTimeMillis() - startTime;

        log.info("Extraction completed in {} ms", elapsed);
        log.info("Result: pageNumber={}", result.pageNumber());
        log.info("  pairs: {}", result.pairs());
        log.info("  formFields: {}", result.formFields());
        log.info("  paragraphSummaries: {}", result.paragraphSummaries());

        // Check if we got any results
        int totalExtracted = result.pairs().size() +
            result.formFields().size() +
            result.paragraphSummaries().size();

        log.info("Total items extracted: {}", totalExtracted);

        if (totalExtracted == 0) {
            log.error("NO DATA EXTRACTED - INVESTIGATING FURTHER");

            // Try direct LLM call with simpler prompt
            String directPrompt = """
                Extract key-value pairs from this text. Return as JSON with format:
                {"pageNumber": 1, "pairs": {"key1": "value1"}, "formFields": [], "paragraphSummaries": []}

                Text:
                """ + textToSend.substring(0, Math.min(500, textToSend.length()));

            log.info("Trying direct LLM call with simplified prompt...");
            try {
                String directResponse = ai.withDefaultLlm().generateText(directPrompt);
                log.info("Direct LLM response: {}", directResponse);
            } catch (Exception e) {
                log.error("Direct LLM call failed: {}", e.getMessage(), e);
            }
        }
    }

    @Test
    void diagnoseMultiplePageExtraction() throws IOException {
        log.info("=== DIAGNOSING MULTIPLE PAGE EXTRACTION ===");

        assertNotNull(kvExtractor, "ClaudeKeyValueExtractor should be injected");

        List<PageContent> pages = tabulaService.extractAllPages(TEST_PDF_PATH);
        Map<Integer, Integer> tableCountByPage = new HashMap<>();

        // Count tables per page
        for (PageContent page : pages) {
            tableCountByPage.put(page.pageNumber(),
                page.tables() != null ? page.tables().size() : 0);
        }

        // Limit to first 3 pages for quick diagnosis
        List<PageContent> testPages = pages.subList(0, Math.min(3, pages.size()));

        log.info("Testing extraction on {} pages", testPages.size());

        int successCount = 0;
        int failCount = 0;

        for (PageContent page : testPages) {
            log.info("--- Processing page {} ---", page.pageNumber());
            int tableCount = tableCountByPage.getOrDefault(page.pageNumber(), 0);

            ExtractedKeyValuePairs result = kvExtractor.extractFromPage(page, tableCount);

            int extracted = result.pairs().size() + result.formFields().size();
            if (extracted > 0) {
                successCount++;
                log.info("SUCCESS: Page {} yielded {} pairs, {} form fields",
                    page.pageNumber(), result.pairs().size(), result.formFields().size());
            } else {
                failCount++;
                log.warn("FAILURE: Page {} yielded no results", page.pageNumber());
            }
        }

        log.info("=== SUMMARY ===");
        log.info("Success: {}, Failures: {}", successCount, failCount);

        // We should have at least some successes
        assertTrue(successCount > 0 || failCount < testPages.size(),
            "At least some pages should yield results or we need to fix the extraction");
    }
}
