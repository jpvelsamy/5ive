package com.fiveive.extraction;

import com.fiveive.domain.ExtractedKeyValuePairs;
import com.fiveive.domain.PageContent;

import java.util.List;
import java.util.Map;

/**
 * Interface for extracting key-value pairs from document content.
 * Single Responsibility: Key-value pair identification and extraction.
 */
public interface KeyValueExtractor {

    /**
     * Extract key-value pairs from a single page.
     *
     * @param page The page content to analyze
     * @param existingTableCount Number of tables already detected (to avoid duplication)
     * @return Extracted key-value pairs
     */
    ExtractedKeyValuePairs extractFromPage(PageContent page, int existingTableCount);

    /**
     * Extract key-value pairs from all pages.
     *
     * @param pages List of page contents
     * @param tableCountByPage Map of page number to table count
     * @return List of extracted key-value pairs per page
     */
    List<ExtractedKeyValuePairs> extractFromAllPages(
        List<PageContent> pages,
        Map<Integer, Integer> tableCountByPage
    );

    /**
     * Extract key-value pairs from a PDF document.
     * This method supports vision-based extraction by providing the PDF path.
     *
     * @param pdfPath Path to the PDF document
     * @param pages List of page contents
     * @param tableCountByPage Map of page number to table count
     * @return List of extracted key-value pairs per page
     */
    default List<ExtractedKeyValuePairs> extractFromPdf(
        String pdfPath,
        List<PageContent> pages,
        Map<Integer, Integer> tableCountByPage
    ) {
        // Default implementation delegates to text-based extraction
        return extractFromAllPages(pages, tableCountByPage);
    }

    /**
     * Identify document-level (global) metadata from all extracted pairs.
     *
     * @param allPairs All extracted key-value pairs
     * @return Map of global metadata key-value pairs
     */
    Map<String, String> identifyGlobalMetadata(List<ExtractedKeyValuePairs> allPairs);
}
