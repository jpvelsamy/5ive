package com.fiveive.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiveive.domain.ExtractedKeyValuePairs;
import com.fiveive.extraction.impl.VlmKeyValueExtractor;
import com.fiveive.vlm.adapter.ClaudeVlmAdapter;
import com.fiveive.vlm.config.VlmConfiguration;
import com.fiveive.vlm.util.PdfToImageConverter;
import com.fiveive.domain.PageContent;
import com.fiveive.prompt.model.PromptConfiguration;
import com.fiveive.prompt.repository.PromptRepository;
import com.fiveive.prompt.service.PromptService;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Integration test for VLM-based KVP extraction pipeline.
 * Tests the full flow: PDF -> Images -> Claude API -> ExtractedKeyValuePairs
 */
class VlmPipelineIntegrationTest {

    private static final Logger log = LoggerFactory.getLogger(VlmPipelineIntegrationTest.class);
    private static final String TEST_PDF_PATH = "/home/jpvel/agent-test/Al_Mazaya_2024_10pages.pdf";

    private static VlmKeyValueExtractor kvpExtractor;
    private static PdfToImageConverter pdfConverter;

    @BeforeAll
    static void setup() {
        String apiKey = System.getenv("ANTHROPIC_API_KEY");
        assumeTrue(apiKey != null && !apiKey.isBlank(),
            "ANTHROPIC_API_KEY not set - skipping integration test");

        // Create VLM configuration
        VlmConfiguration config = new VlmConfiguration();
        config.getClaude().setApiKey(apiKey);
        config.getClaude().setDefaultModel("claude-sonnet-4-5-20250929");
        config.getClaude().setDefaultMaxOutputTokens(4096);
        config.getClaude().setDefaultTemperature(0.2);
        config.getClaude().setTimeoutSeconds(120);
        config.getBatch().setBatchSize(1);

        // Create components
        ObjectMapper objectMapper = new ObjectMapper();
        ClaudeVlmAdapter vlmAdapter = new ClaudeVlmAdapter(config, objectMapper);
        vlmAdapter.init();

        pdfConverter = new PdfToImageConverter();

        // Create a mock PromptRepository that always returns empty (uses fallback prompts)
        PromptRepository mockRepository = new PromptRepository() {
            @Override public Optional<PromptConfiguration> findById(String id) { return Optional.empty(); }
            @Override public List<PromptConfiguration> findByUseCase(String useCase) { return Collections.emptyList(); }
            @Override public List<PromptConfiguration> findAllActive() { return Collections.emptyList(); }
            @Override public List<PromptConfiguration> findAll() { return Collections.emptyList(); }
            @Override public List<PromptConfiguration> findByTag(String tag) { return Collections.emptyList(); }
            @Override public PromptConfiguration save(PromptConfiguration prompt) { return prompt; }
            @Override public void deleteById(String id) {}
            @Override public boolean existsById(String id) { return false; }
            @Override public void refresh() {}
        };

        PromptService promptService = new PromptService(mockRepository);
        kvpExtractor = new VlmKeyValueExtractor(vlmAdapter, config, promptService, pdfConverter);

        log.info("Integration test setup complete. VLM available: {}", vlmAdapter.isAvailable());
    }

    @Test
    void testExtractFromPdf_FirstThreePages() {
        log.info("Testing VLM pipeline with first 3 pages...");

        // Create mock page content (we only need page numbers for VLM extraction)
        List<PageContent> pages = List.of(
            new PageContent(1, "", Collections.emptyList()),
            new PageContent(2, "", Collections.emptyList()),
            new PageContent(3, "", Collections.emptyList())
        );

        Map<Integer, Integer> tableCountByPage = Map.of(1, 0, 2, 0, 3, 0);

        // Execute extraction
        log.info("Starting VLM extraction for 3 pages...");
        long startTime = System.currentTimeMillis();

        List<ExtractedKeyValuePairs> results = kvpExtractor.extractFromPdf(
            TEST_PDF_PATH, pages, tableCountByPage);

        long duration = System.currentTimeMillis() - startTime;
        log.info("Extraction completed in {} ms", duration);

        // Verify results
        assertNotNull(results, "Results should not be null");
        assertEquals(3, results.size(), "Should have 3 page results");

        int totalPairs = 0;
        int totalSummaries = 0;

        for (ExtractedKeyValuePairs kvp : results) {
            log.info("Page {}: {} pairs, {} summaries",
                kvp.pageNumber(),
                kvp.pairs() != null ? kvp.pairs().size() : 0,
                kvp.paragraphSummaries() != null ? kvp.paragraphSummaries().size() : 0);

            if (kvp.pairs() != null) {
                totalPairs += kvp.pairs().size();
                kvp.pairs().forEach((k, v) ->
                    log.info("  {} -> {}", k, v.length() > 50 ? v.substring(0, 50) + "..." : v));
            }

            if (kvp.paragraphSummaries() != null) {
                totalSummaries += kvp.paragraphSummaries().size();
                kvp.paragraphSummaries().forEach(ps ->
                    log.info("  [{}] {}",
                        ps.section(),
                        ps.summary().length() > 60 ? ps.summary().substring(0, 60) + "..." : ps.summary()));
            }
        }

        log.info("Total: {} pairs, {} summaries extracted from 3 pages", totalPairs, totalSummaries);

        // At least the first page should have some content
        assertTrue(totalPairs > 0 || totalSummaries > 0,
            "Should extract at least some content from the document");

        log.info("SUCCESS: VLM pipeline integration test passed");
    }

    @Test
    void testIdentifyGlobalMetadata() {
        log.info("Testing global metadata identification...");

        // Create test data with typical document metadata
        ExtractedKeyValuePairs page1 = new ExtractedKeyValuePairs(
            1,
            Map.of(
                "Company Name", "AL-MAZAYA HOLDING COMPANY",
                "Document Type", "CONSOLIDATED FINANCIAL STATEMENTS",
                "Date", "DECEMBER 31, 2024"
            ),
            Collections.emptyList(),
            Collections.emptyList()
        );

        ExtractedKeyValuePairs page2 = new ExtractedKeyValuePairs(
            2,
            Map.of(
                "Auditor", "Ernst & Young",
                "Report Date", "January 15, 2025"
            ),
            Collections.emptyList(),
            Collections.emptyList()
        );

        List<ExtractedKeyValuePairs> allPairs = List.of(page1, page2);

        // Identify global metadata
        Map<String, String> globalMetadata = kvpExtractor.identifyGlobalMetadata(allPairs);

        log.info("Identified {} global metadata fields:", globalMetadata.size());
        globalMetadata.forEach((k, v) -> log.info("  {} -> {}", k, v));

        // Should identify document-level fields
        assertFalse(globalMetadata.isEmpty(), "Should identify some global metadata");
        assertTrue(globalMetadata.containsKey("Company Name") ||
                   globalMetadata.containsKey("Date") ||
                   globalMetadata.containsKey("Document Type"),
            "Should identify company/date/document type as global metadata");

        log.info("SUCCESS: Global metadata identification test passed");
    }
}
