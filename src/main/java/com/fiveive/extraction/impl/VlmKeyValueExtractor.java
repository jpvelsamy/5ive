package com.fiveive.extraction.impl;

import com.fiveive.domain.ExtractedKeyValuePairs;
import com.fiveive.domain.PageContent;
import com.fiveive.extraction.KeyValueExtractor;
import com.fiveive.prompt.service.PromptService;
import com.fiveive.vlm.VlmExtractionService;
import com.fiveive.vlm.config.VlmConfiguration;
import com.fiveive.vlm.model.*;
import com.fiveive.vlm.util.PdfToImageConverter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Key-value extractor implementation using direct VLM (Vision Language Model) API.
 * Uses PDF page images sent directly to Claude for visual extraction.
 *
 * <p>This implementation bypasses Embabel's Ai interface and uses the VlmExtractionService
 * for direct Claude SDK access with full control over parameters.
 */
@Component
@Primary
public class VlmKeyValueExtractor implements KeyValueExtractor {

    private static final Logger log = LoggerFactory.getLogger(VlmKeyValueExtractor.class);

    private static final String PROMPT_PAGE_EXTRACTION = "extraction.keyvalue.page";
    private static final String PROMPT_GLOBAL_METADATA = "extraction.global.metadata";

    private final VlmExtractionService vlmService;
    private final VlmConfiguration vlmConfig;
    private final PromptService promptService;
    private final PdfToImageConverter pdfConverter;

    // Cache for converted PDF pages per document
    private final Map<String, List<PdfToImageConverter.PageImage>> pageImageCache = new HashMap<>();

    public VlmKeyValueExtractor(
            VlmExtractionService vlmService,
            VlmConfiguration vlmConfig,
            PromptService promptService,
            PdfToImageConverter pdfConverter) {
        this.vlmService = vlmService;
        this.vlmConfig = vlmConfig;
        this.promptService = promptService;
        this.pdfConverter = pdfConverter;
    }

    @Override
    public ExtractedKeyValuePairs extractFromPage(PageContent page, int existingTableCount) {
        log.debug("VLM extracting key-value pairs from page {}", page.pageNumber());

        // Check if VLM service is available
        if (!vlmService.isAvailable()) {
            log.warn("VLM service not available, returning empty result for page {}", page.pageNumber());
            return emptyResult(page.pageNumber());
        }

        // Build the extraction prompt
        String prompt = buildExtractionPrompt(page.pageNumber(), existingTableCount);

        // We need the source document path to get the image
        // For single page extraction without document context, we fall back to text-based
        log.warn("Single page extraction without document context - use extractFromAllPages for VLM extraction");
        return emptyResult(page.pageNumber());
    }

    /**
     * Extract key-value pairs from a PDF document using vision-based extraction.
     *
     * @param pdfPath Path to the PDF document
     * @param pages List of page contents (used for table count info)
     * @param tableCountByPage Map of page number to table count
     * @return List of extracted key-value pairs per page
     */
    @Override
    public List<ExtractedKeyValuePairs> extractFromPdf(
            String pdfPath,
            List<PageContent> pages,
            Map<Integer, Integer> tableCountByPage) {

        log.info("Sending {} page images to Claude for visual extraction from {}", pages.size(), pdfPath);

        if (!vlmService.isAvailable()) {
            log.error("VLM service not available");
            return pages.stream()
                .map(p -> emptyResult(p.pageNumber()))
                .collect(Collectors.toList());
        }

        try {
            // Convert PDF pages to images
            List<PdfToImageConverter.PageImage> pageImages = pdfConverter.convertAllPages(pdfPath);
            pageImageCache.put(pdfPath, pageImages);

            // Build batch request
            String basePrompt = buildVisionExtractionPrompt();
            String systemPrompt = buildSystemPrompt();

            List<VlmBatchExtractionRequest.ImagePage> imagePages = pageImages.stream()
                .map(img -> new VlmBatchExtractionRequest.ImagePage(
                    img.imageData(),
                    img.mediaType(),
                    img.pageNumber()
                ))
                .collect(Collectors.toList());

            VlmBatchExtractionRequest batchRequest = VlmBatchExtractionRequest.builder()
                .images(imagePages)
                .prompt(basePrompt)
                .systemPrompt(systemPrompt)
                .maxOutputTokens(vlmConfig.getClaude().getDefaultMaxOutputTokens())
                .temperature(vlmConfig.getClaude().getDefaultTemperature())
                .modelId(vlmConfig.getClaude().getDefaultModel())
                .sourceDocument(pdfPath)
                .build();

            // Execute batch extraction
            VlmBatchExtractionResponse<ExtractedKeyValuePairs> batchResponse =
                vlmService.extractBatch(batchRequest, ExtractedKeyValuePairs.class);

            log.info("Batch complete — {}/{} pages extracted successfully",
                batchResponse.successCount(), batchResponse.totalProcessed());

            // Convert to list, maintaining page order
            List<ExtractedKeyValuePairs> results = new ArrayList<>();
            for (PageContent page : pages) {
                VlmExtractionResponse<ExtractedKeyValuePairs> response =
                    batchResponse.getResponseForPage(page.pageNumber());

                if (response != null && response.success() && response.data() != null) {
                    results.add(response.data());
                } else {
                    String error = response != null ? response.errorMessage() : "No response";
                    log.warn("Page {} extraction failed: {}", page.pageNumber(), error);
                    results.add(emptyResult(page.pageNumber()));
                }
            }

            return results;

        } catch (IOException e) {
            log.error("Failed to convert PDF to images: {}", e.getMessage(), e);
            return pages.stream()
                .map(p -> emptyResult(p.pageNumber()))
                .collect(Collectors.toList());
        }
    }

    @Override
    public List<ExtractedKeyValuePairs> extractFromAllPages(
            List<PageContent> pages,
            Map<Integer, Integer> tableCountByPage) {

        log.info("Extracting key-value pairs from {} pages via VLM", pages.size());

        // For VLM extraction, we need the PDF path
        // This method is called from the legacy interface - try to infer or fall back
        log.warn("extractFromAllPages called without PDF path - using page-by-page fallback");

        return pages.stream()
            .map(page -> {
                int tableCount = tableCountByPage.getOrDefault(page.pageNumber(), 0);
                return extractFromPage(page, tableCount);
            })
            .collect(Collectors.toList());
    }

    @Override
    public Map<String, String> identifyGlobalMetadata(List<ExtractedKeyValuePairs> allPairs) {
        log.debug("Identifying global metadata from {} page extractions", allPairs.size());

        // Collect all key-value pairs
        Map<String, String> allKvPairs = new LinkedHashMap<>();
        for (ExtractedKeyValuePairs pageKv : allPairs) {
            if (pageKv.pairs() != null) {
                allKvPairs.putAll(pageKv.pairs());
            }
        }

        if (allKvPairs.isEmpty()) {
            return Collections.emptyMap();
        }

        // Use heuristics to identify document-level metadata
        // (VLM call for this is optional - using heuristics for efficiency)
        return identifyGlobalMetadataByHeuristics(allKvPairs);
    }

    private String buildExtractionPrompt(int pageNumber, int tableCount) {
        if (promptService.hasPrompt(PROMPT_PAGE_EXTRACTION)) {
            Map<String, Object> variables = new HashMap<>();
            variables.put("pageNumber", pageNumber);
            variables.put("pageContent", "[Image content - visual extraction]");
            variables.put("tableCount", tableCount);
            variables.put("hasTableNote", tableCount > 0);
            return promptService.getRenderedPrompt(PROMPT_PAGE_EXTRACTION, variables);
        }

        return buildVisionExtractionPrompt();
    }

    private String buildVisionExtractionPrompt() {
        return """
            Analyze this PDF page image and extract all key-value pairs, form fields, and important information.

            Focus on:
            1. Form fields (label: value pairs) - look for fields with labels and filled values
            2. Important metadata (dates, names, IDs, amounts, account numbers)
            3. Key information from text paragraphs
            4. Header/footer information that appears consistent

            Return a JSON object with this exact structure (no markdown, just JSON):
            {
              "pageNumber": <page number>,
              "pairs": {
                "key1": "value1",
                "key2": "value2"
              },
              "formFields": [
                {"label": "Field Name", "value": "Field Value", "fieldType": "text|date|number|checkbox"}
              ],
              "paragraphSummaries": [
                {"section": "Section Title", "summary": "Key information from this section"}
              ]
            }

            Important:
            - Extract actual values you see in the image, not placeholders
            - Use the exact text/numbers as they appear
            - Include currency symbols and units where present
            - For dates, preserve the original format
            - Return valid JSON only, no markdown formatting
            """;
    }

    private String buildSystemPrompt() {
        return """
            You are a document analysis assistant specialized in extracting structured data from PDF documents.
            You have excellent visual understanding and can accurately read text, numbers, and form fields from images.
            Always return valid JSON matching the requested schema.
            Be precise with numbers, dates, and currency values.
            """;
    }

    private Map<String, String> identifyGlobalMetadataByHeuristics(Map<String, String> allPairs) {
        Map<String, String> globalKv = new LinkedHashMap<>();

        Set<String> metadataKeywords = Set.of(
            "date", "title", "name", "number", "id", "company",
            "author", "version", "document", "report", "year",
            "account", "total", "balance", "period"
        );

        for (Map.Entry<String, String> entry : allPairs.entrySet()) {
            String keyLower = entry.getKey().toLowerCase();
            boolean isMetadata = metadataKeywords.stream()
                .anyMatch(keyLower::contains);

            if (isMetadata) {
                globalKv.put(entry.getKey(), entry.getValue());
            }
        }

        return globalKv;
    }

    private ExtractedKeyValuePairs emptyResult(int pageNumber) {
        return new ExtractedKeyValuePairs(
            pageNumber,
            Collections.emptyMap(),
            Collections.emptyList(),
            Collections.emptyList()
        );
    }
}
