package com.fiveive.domain;

import java.util.List;
import java.util.Map;

/**
 * Key-value pairs extracted from document content using LLM.
 * @param pageNumber The page from which pairs were extracted
 * @param pairs Map of field names to their values
 * @param formFields Structured form fields if detected
 * @param paragraphSummaries Key information extracted from paragraphs
 */
public record ExtractedKeyValuePairs(
    int pageNumber,
    Map<String, String> pairs,
    List<FormField> formFields,
    List<ParagraphSummary> paragraphSummaries
) {
    public record FormField(
        String label,
        String value,
        String fieldType  // text, date, number, checkbox, etc.
    ) {}

    public record ParagraphSummary(
        String section,
        String summary
    ) {}
}
