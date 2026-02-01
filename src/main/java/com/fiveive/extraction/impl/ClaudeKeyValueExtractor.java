package com.fiveive.extraction.impl;

import com.embabel.agent.api.common.Ai;
import com.fiveive.domain.ExtractedKeyValuePairs;
import com.fiveive.domain.PageContent;
import com.fiveive.extraction.KeyValueExtractor;
import com.fiveive.prompt.service.PromptService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Key-value extractor implementation using Claude LLM.
 * Implements KeyValueExtractor interface following Single Responsibility Principle.
 *
 * <p>Prompt configurations:
 * <ul>
 *   <li>extraction-prompts.yaml#extraction.keyvalue.page</li>
 *   <li>extraction-prompts.yaml#extraction.global.metadata</li>
 * </ul>
 */
@Component
public class ClaudeKeyValueExtractor implements KeyValueExtractor {

    private static final Logger log = LoggerFactory.getLogger(ClaudeKeyValueExtractor.class);
    private static final int MAX_TEXT_LENGTH = 2000;

    private static final String PROMPT_PAGE_EXTRACTION = "extraction.keyvalue.page";
    private static final String PROMPT_GLOBAL_METADATA = "extraction.global.metadata";

    private final Ai ai;
    private final PromptService promptService;

    public ClaudeKeyValueExtractor(Ai ai, PromptService promptService) {
        this.ai = ai;
        this.promptService = promptService;
    }

    @Override
    public ExtractedKeyValuePairs extractFromPage(PageContent page, int existingTableCount) {
        log.debug("Extracting key-value pairs from page {}", page.pageNumber());

        String prompt = buildExtractionPrompt(page, existingTableCount);

        try {
            ExtractedKeyValuePairs result = ai.withDefaultLlm()
                .createObjectIfPossible(prompt, ExtractedKeyValuePairs.class);

            if (result != null) {
                log.debug("Page {}: extracted {} key-value pairs",
                    page.pageNumber(), result.pairs().size());
                return result;
            }
        } catch (Exception e) {
            log.warn("Failed to extract key-value pairs from page {}: {}",
                page.pageNumber(), e.getMessage());
        }

        // Return empty result on failure
        return emptyResult(page.pageNumber());
    }

    @Override
    public List<ExtractedKeyValuePairs> extractFromAllPages(
            List<PageContent> pages,
            Map<Integer, Integer> tableCountByPage) {

        log.info("Extracting key-value pairs from {} pages", pages.size());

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

        // Use Claude to identify document-level metadata
        String prompt = buildGlobalMetadataPrompt(allKvPairs);

        try {
            @SuppressWarnings("unchecked")
            Map<String, String> result = ai.withDefaultLlm()
                .createObjectIfPossible(prompt, Map.class);

            if (result != null) {
                log.info("Identified {} global metadata fields", result.size());
                return result;
            }
        } catch (Exception e) {
            log.warn("Failed to identify global metadata: {}", e.getMessage());
        }

        // Fallback: use heuristics
        return identifyGlobalMetadataByHeuristics(allKvPairs);
    }

    private String buildExtractionPrompt(PageContent page, int tableCount) {
        String truncatedText = truncateText(page.rawText(), MAX_TEXT_LENGTH);

        // Try to use prompt from configuration
        if (promptService.hasPrompt(PROMPT_PAGE_EXTRACTION)) {
            Map<String, Object> variables = new HashMap<>();
            variables.put("pageNumber", page.pageNumber());
            variables.put("pageContent", truncatedText);
            variables.put("tableCount", tableCount);
            variables.put("hasTableNote", tableCount > 0);
            return promptService.getRenderedPrompt(PROMPT_PAGE_EXTRACTION, variables);
        }

        // Fallback to hardcoded prompt
        log.warn("Prompt {} not found, using fallback", PROMPT_PAGE_EXTRACTION);
        StringBuilder prompt = new StringBuilder();
        prompt.append(String.format("""
            Extract key-value pairs, form fields, and important information from this PDF page content.
            Page number: %d

            Focus on:
            1. Form fields (label: value pairs)
            2. Important metadata (dates, names, IDs, amounts)
            3. Key information from paragraphs

            Exclude table data as it's extracted separately.

            Page text content:
            %s

            """, page.pageNumber(), truncatedText));

        if (tableCount > 0) {
            prompt.append(String.format("""
                Note: %d table(s) detected on this page - focus on non-table content.

                """, tableCount));
        }

        prompt.append("""
            Return an ExtractedKeyValuePairs object with:
            - pageNumber: the page number
            - pairs: Map of key-value pairs found
            - formFields: List of FormField objects (label, value, fieldType)
            - paragraphSummaries: List of key sentences/facts from paragraphs
            """);

        return prompt.toString();
    }

    private String buildGlobalMetadataPrompt(Map<String, String> allPairs) {
        // Try to use prompt from configuration
        if (promptService.hasPrompt(PROMPT_GLOBAL_METADATA)) {
            Map<String, Object> variables = Map.of(
                "allPairs", allPairs.toString()
            );
            return promptService.getRenderedPrompt(PROMPT_GLOBAL_METADATA, variables);
        }

        // Fallback to hardcoded prompt
        log.warn("Prompt {} not found, using fallback", PROMPT_GLOBAL_METADATA);
        return String.format("""
            From these extracted key-value pairs, identify which are document-level metadata
            (e.g., document title, date, author, document number, company name, etc.)
            vs page-specific data.

            Extracted pairs:
            %s

            Return a JSON object containing ONLY the document-level metadata pairs.
            """, allPairs);
    }

    private Map<String, String> identifyGlobalMetadataByHeuristics(Map<String, String> allPairs) {
        Map<String, String> globalKv = new LinkedHashMap<>();

        Set<String> metadataKeywords = Set.of(
            "date", "title", "name", "number", "id", "company",
            "author", "version", "document", "report", "year"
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

    private String truncateText(String text, int maxLength) {
        if (text == null || text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength) + "...";
    }
}
