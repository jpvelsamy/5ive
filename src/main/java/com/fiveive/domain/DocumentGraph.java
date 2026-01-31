package com.fiveive.domain;

import java.util.List;
import java.util.Map;

/**
 * Final JSON graph output representing all extracted document data.
 * @param documentPath Original PDF path
 * @param totalPages Total number of pages processed
 * @param pages List of page-level extractions
 * @param globalKeyValues Key-value pairs that span the entire document
 * @param jsonRepresentation Full JSON string representation of the graph
 */
public record DocumentGraph(
    String documentPath,
    int totalPages,
    List<PageExtraction> pages,
    Map<String, String> globalKeyValues,
    String jsonRepresentation
) {
    /**
     * Represents all extractions from a single page.
     */
    public record PageExtraction(
        int pageNumber,
        List<ExtractedTable> tables,
        ExtractedKeyValuePairs keyValuePairs,
        PageClassification classification
    ) {}

    /**
     * Classification of page content type.
     */
    public enum PageClassification {
        FORM,           // Contains form fields
        TABLE_HEAVY,    // Primarily tables
        TEXT_HEAVY,     // Primarily paragraphs
        MIXED,          // Combination of content types
        COVER,          // Cover/title page
        EMPTY           // Minimal content
    }
}
