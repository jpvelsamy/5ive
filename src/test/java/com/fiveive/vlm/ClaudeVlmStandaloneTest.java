package com.fiveive.vlm;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiveive.domain.ExtractedKeyValuePairs;
import com.fiveive.vlm.adapter.ClaudeVlmAdapter;
import com.fiveive.vlm.config.VlmConfiguration;
import com.fiveive.vlm.model.*;
import com.fiveive.vlm.util.PdfToImageConverter;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;

import static org.junit.jupiter.api.Assertions.*;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Standalone tests for ClaudeVlmAdapter (no Spring context).
 * Requires ANTHROPIC_API_KEY environment variable or system property.
 */
class ClaudeVlmStandaloneTest {

    private static final Logger log = LoggerFactory.getLogger(ClaudeVlmStandaloneTest.class);
    private static final String TEST_PDF_PATH = "/home/jpvel/agent-test/Al_Mazaya_2024_10pages.pdf";

    private static ClaudeVlmAdapter vlmAdapter;
    private static PdfToImageConverter pdfConverter;

    private static String getApiKey() {
        String key = System.getenv("ANTHROPIC_API_KEY");
        if (key == null || key.isBlank()) {
            key = System.getProperty("ANTHROPIC_API_KEY");
        }
        return key;
    }

    @BeforeAll
    static void setup() {
        String apiKey = getApiKey();
        assumeTrue(apiKey != null && !apiKey.isBlank(),
            "ANTHROPIC_API_KEY not set - skipping VLM tests");

        // Create configuration
        VlmConfiguration config = new VlmConfiguration();
        config.getClaude().setApiKey(apiKey);
        config.getClaude().setDefaultModel("claude-sonnet-4-5-20250929");
        config.getClaude().setDefaultMaxOutputTokens(4096);
        config.getClaude().setDefaultTemperature(0.2);
        config.getClaude().setTimeoutSeconds(120);
        config.getBatch().setBatchSize(1);

        // Create adapter
        ObjectMapper objectMapper = new ObjectMapper();
        vlmAdapter = new ClaudeVlmAdapter(config, objectMapper);
        vlmAdapter.init();

        // Create PDF converter
        pdfConverter = new PdfToImageConverter();

        log.info("Test setup complete. VLM available: {}", vlmAdapter.isAvailable());
    }

    @Test
    void testServiceAvailable() {
        assertTrue(vlmAdapter.isAvailable(), "VLM service should be available");
        assertEquals("Claude", vlmAdapter.getProviderName());
        log.info("SUCCESS: VLM service is available");
    }

    @Test
    void testSinglePageTextExtraction() throws IOException {
        log.info("Testing single page text extraction...");

        // Convert page 1 to image
        PdfToImageConverter.PageImage pageImage = pdfConverter.convertPage(TEST_PDF_PATH, 1);
        log.info("Converted page 1: {}x{}, {} bytes",
            pageImage.width(), pageImage.height(), pageImage.imageData().length);

        // Build extraction request
        VlmExtractionRequest request = VlmExtractionRequest.builder()
            .imageData(pageImage.imageData())
            .mediaType(pageImage.mediaType())
            .prompt("What is the title or main heading visible on this page? Reply with just the text you see.")
            .maxOutputTokens(500)
            .temperature(0.1)
            .pageNumber(1)
            .sourceDocument(TEST_PDF_PATH)
            .build();

        // Execute extraction
        log.info("Sending request to Claude...");
        VlmExtractionResponse<String> response = vlmAdapter.extractText(request);

        // Log results
        log.info("Response received:");
        log.info("  Success: {}", response.success());
        log.info("  Latency: {} ms", response.latencyMs());
        log.info("  Input tokens: {}", response.inputTokensUsed());
        log.info("  Output tokens: {}", response.outputTokensUsed());
        log.info("  Model: {}", response.modelUsed());

        if (response.success()) {
            log.info("  Response text: {}", response.rawResponse());
        } else {
            log.error("  Error: {}", response.errorMessage());
        }

        // Assertions - with helpful error message
        if (!response.success()) {
            fail("Extraction failed: " + response.errorMessage());
        }
        assertNotNull(response.rawResponse(), "Should have response text");
        assertTrue(response.inputTokensUsed() > 0, "Should have used input tokens");
        assertTrue(response.outputTokensUsed() > 0, "Should have used output tokens");

        log.info("SUCCESS: Single page text extraction completed");
    }

    @Test
    void testKvpExtraction() throws IOException {
        log.info("Testing KVP extraction...");

        // Convert page 5 (likely has more content) to image
        PdfToImageConverter.PageImage pageImage = pdfConverter.convertPage(TEST_PDF_PATH, 5);
        log.info("Converted page 5: {}x{}, {} bytes",
            pageImage.width(), pageImage.height(), pageImage.imageData().length);

        // Build extraction request with full KVP prompt
        String prompt = """
            Analyze this PDF page image and extract all key-value pairs and important information.

            Return a JSON object with this exact structure (no markdown, just JSON):
            {
              "pageNumber": 5,
              "pairs": {
                "key1": "value1"
              },
              "formFields": [],
              "paragraphSummaries": []
            }

            Extract any text that looks like "Label: Value" or tabular data.
            Return valid JSON only.
            """;

        VlmExtractionRequest request = VlmExtractionRequest.builder()
            .imageData(pageImage.imageData())
            .mediaType(pageImage.mediaType())
            .prompt(prompt)
            .maxOutputTokens(2048)
            .temperature(0.2)
            .pageNumber(5)
            .sourceDocument(TEST_PDF_PATH)
            .build();

        // Execute extraction
        log.info("Sending KVP extraction request to Claude...");
        VlmExtractionResponse<ExtractedKeyValuePairs> response =
            vlmAdapter.extract(request, ExtractedKeyValuePairs.class);

        // Log results
        log.info("Response received:");
        log.info("  Success: {}", response.success());
        log.info("  Latency: {} ms", response.latencyMs());
        log.info("  Input tokens: {}", response.inputTokensUsed());
        log.info("  Output tokens: {}", response.outputTokensUsed());

        if (response.success() && response.data() != null) {
            ExtractedKeyValuePairs kvp = response.data();
            log.info("  Extracted KVP:");
            log.info("    Page number: {}", kvp.pageNumber());
            log.info("    Pairs count: {}", kvp.pairs() != null ? kvp.pairs().size() : 0);
            if (kvp.pairs() != null && !kvp.pairs().isEmpty()) {
                kvp.pairs().forEach((k, v) -> log.info("      {} -> {}", k, v));
            }
            log.info("    Form fields: {}", kvp.formFields() != null ? kvp.formFields().size() : 0);
            log.info("    Summaries: {}", kvp.paragraphSummaries() != null ? kvp.paragraphSummaries().size() : 0);
            if (kvp.paragraphSummaries() != null && !kvp.paragraphSummaries().isEmpty()) {
                kvp.paragraphSummaries().forEach(ps ->
                    log.info("      [{}] {}", ps.section(),
                        ps.summary().length() > 80 ? ps.summary().substring(0, 80) + "..." : ps.summary()));
            }
        } else {
            log.warn("  Raw response: {}", response.rawResponse());
            log.warn("  Error: {}", response.errorMessage());
        }

        // Basic assertions - we want to see the response structure
        if (!response.success() && response.rawResponse() == null) {
            fail("KVP extraction failed: " + response.errorMessage());
        }
        assertNotNull(response.rawResponse(), "Should have raw response");

        log.info("SUCCESS: KVP extraction completed");
    }
}
