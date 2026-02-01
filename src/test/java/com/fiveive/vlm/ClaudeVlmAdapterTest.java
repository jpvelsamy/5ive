package com.fiveive.vlm;

import com.fiveive.domain.ExtractedKeyValuePairs;
import com.fiveive.vlm.adapter.ClaudeVlmAdapter;
import com.fiveive.vlm.config.VlmConfiguration;
import com.fiveive.vlm.model.*;
import com.fiveive.vlm.util.PdfToImageConverter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.io.IOException;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration tests for ClaudeVlmAdapter.
 * Requires ANTHROPIC_API_KEY environment variable.
 */
@SpringBootTest
@EnabledIfEnvironmentVariable(named = "ANTHROPIC_API_KEY", matches = ".+")
class ClaudeVlmAdapterTest {

    private static final Logger log = LoggerFactory.getLogger(ClaudeVlmAdapterTest.class);

    private static final String TEST_PDF_PATH = "/home/jpvel/agent-test/Al_Mazaya_2024.pdf";

    @Autowired
    private VlmExtractionService vlmService;

    @Autowired
    private VlmConfiguration vlmConfig;

    @Autowired
    private PdfToImageConverter pdfConverter;

    @Test
    void testServiceAvailable() {
        assertTrue(vlmService.isAvailable(), "VLM service should be available with API key");
        assertEquals("Claude", vlmService.getProviderName());
    }

    @Test
    void testConfigurationLoaded() {
        assertNotNull(vlmConfig);
        assertNotNull(vlmConfig.getClaude().getDefaultModel());
        assertTrue(vlmConfig.getClaude().getDefaultMaxOutputTokens() > 0);
        assertTrue(vlmConfig.getBatch().getBatchSize() >= 1);

        log.info("Configuration loaded:");
        log.info("  Model: {}", vlmConfig.getClaude().getDefaultModel());
        log.info("  Max output tokens: {}", vlmConfig.getClaude().getDefaultMaxOutputTokens());
        log.info("  Temperature: {}", vlmConfig.getClaude().getDefaultTemperature());
        log.info("  Batch size: {}", vlmConfig.getBatch().getBatchSize());
    }

    @Test
    void testPdfToImageConversion() throws IOException {
        // Convert first page to image
        PdfToImageConverter.PageImage pageImage = pdfConverter.convertPage(TEST_PDF_PATH, 1);

        assertNotNull(pageImage);
        assertEquals(1, pageImage.pageNumber());
        assertTrue(pageImage.imageData().length > 0);
        assertEquals("image/png", pageImage.mediaType());
        assertTrue(pageImage.width() > 0);
        assertTrue(pageImage.height() > 0);

        log.info("Converted page 1: {}x{}, {} bytes",
            pageImage.width(), pageImage.height(), pageImage.imageData().length);
    }

    @Test
    void testSinglePageExtraction() throws IOException {
        // Convert page to image
        PdfToImageConverter.PageImage pageImage = pdfConverter.convertPage(TEST_PDF_PATH, 1);

        // Build extraction request
        VlmExtractionRequest request = VlmExtractionRequest.builder()
            .imageData(pageImage.imageData())
            .mediaType(pageImage.mediaType())
            .prompt("""
                Analyze this PDF page image and extract key-value pairs.
                Return JSON: {"pageNumber": 1, "pairs": {}, "formFields": [], "paragraphSummaries": []}
                """)
            .maxOutputTokens(2048)
            .temperature(0.2)
            .pageNumber(1)
            .sourceDocument(TEST_PDF_PATH)
            .build();

        // Extract
        log.info("Sending extraction request to Claude VLM...");
        VlmExtractionResponse<String> response = vlmService.extractText(request);

        log.info("Response received:");
        log.info("  Success: {}", response.success());
        log.info("  Latency: {} ms", response.latencyMs());
        log.info("  Input tokens: {}", response.inputTokensUsed());
        log.info("  Output tokens: {}", response.outputTokensUsed());
        log.info("  Model: {}", response.modelUsed());

        if (response.success()) {
            log.info("  Raw response:\n{}", response.rawResponse());
        } else {
            log.error("  Error: {}", response.errorMessage());
        }

        assertTrue(response.success(), "Extraction should succeed");
        assertNotNull(response.rawResponse());
        assertTrue(response.inputTokensUsed() > 0, "Should have used input tokens");
        assertTrue(response.outputTokensUsed() > 0, "Should have used output tokens");
    }

    @Test
    void testTypedExtraction() throws IOException {
        // Convert page to image
        PdfToImageConverter.PageImage pageImage = pdfConverter.convertPage(TEST_PDF_PATH, 1);

        // Build extraction request with full prompt
        VlmExtractionRequest request = VlmExtractionRequest.builder()
            .imageData(pageImage.imageData())
            .mediaType(pageImage.mediaType())
            .prompt("""
                Analyze this PDF page image and extract all key-value pairs, form fields, and important information.

                Return a JSON object with this exact structure:
                {
                  "pageNumber": 1,
                  "pairs": {
                    "key1": "value1"
                  },
                  "formFields": [
                    {"label": "Field Name", "value": "Field Value", "fieldType": "text"}
                  ],
                  "paragraphSummaries": [
                    "Key fact from the page"
                  ]
                }

                Return valid JSON only, no markdown.
                """)
            .maxOutputTokens(4096)
            .temperature(0.2)
            .pageNumber(1)
            .sourceDocument(TEST_PDF_PATH)
            .build();

        // Extract with typed response
        log.info("Sending typed extraction request to Claude VLM...");
        VlmExtractionResponse<ExtractedKeyValuePairs> response =
            vlmService.extract(request, ExtractedKeyValuePairs.class);

        log.info("Response received:");
        log.info("  Success: {}", response.success());
        log.info("  Latency: {} ms", response.latencyMs());

        if (response.success() && response.data() != null) {
            ExtractedKeyValuePairs kvp = response.data();
            log.info("  Extracted data:");
            log.info("    Page number: {}", kvp.pageNumber());
            log.info("    Pairs: {}", kvp.pairs());
            log.info("    Form fields: {}", kvp.formFields().size());
            log.info("    Summaries: {}", kvp.paragraphSummaries().size());

            assertNotNull(kvp.pairs());
        } else {
            log.warn("  Error or null data: {}", response.errorMessage());
            log.info("  Raw response: {}", response.rawResponse());
        }
    }

    @Test
    void testBatchExtraction() throws IOException {
        // Convert first 3 pages
        List<PdfToImageConverter.PageImage> pageImages =
            pdfConverter.convertPageRange(TEST_PDF_PATH, 1, 3);

        assertEquals(3, pageImages.size());

        // Build batch request
        List<VlmBatchExtractionRequest.ImagePage> images = pageImages.stream()
            .map(img -> new VlmBatchExtractionRequest.ImagePage(
                img.imageData(),
                img.mediaType(),
                img.pageNumber()
            ))
            .toList();

        VlmBatchExtractionRequest batchRequest = VlmBatchExtractionRequest.builder()
            .images(images)
            .prompt("""
                Extract key-value pairs from this page.
                Return JSON: {"pageNumber": N, "pairs": {}, "formFields": [], "paragraphSummaries": []}
                """)
            .maxOutputTokens(2048)
            .temperature(0.2)
            .sourceDocument(TEST_PDF_PATH)
            .build();

        // Execute batch
        log.info("Sending batch extraction request for {} pages...", images.size());
        VlmBatchExtractionResponse<ExtractedKeyValuePairs> batchResponse =
            vlmService.extractBatch(batchRequest, ExtractedKeyValuePairs.class);

        log.info("Batch response:");
        log.info("  Total processed: {}", batchResponse.totalProcessed());
        log.info("  Success count: {}", batchResponse.successCount());
        log.info("  Failure count: {}", batchResponse.failureCount());
        log.info("  Total input tokens: {}", batchResponse.totalInputTokens());
        log.info("  Total output tokens: {}", batchResponse.totalOutputTokens());
        log.info("  Total latency: {} ms", batchResponse.totalLatencyMs());
        log.info("  Average latency: {} ms", batchResponse.getAverageLatencyMs());

        assertEquals(3, batchResponse.totalProcessed());
        assertTrue(batchResponse.successCount() > 0, "At least some should succeed");
    }
}
