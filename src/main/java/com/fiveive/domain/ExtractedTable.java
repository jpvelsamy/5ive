package com.fiveive.domain;

import java.util.List;

/**
 * Represents a table extracted from a PDF page.
 * @param pageNumber The page where the table was found
 * @param tableIndex Index of the table on the page (0-indexed)
 * @param headers Column headers (if detected)
 * @param rows Data rows as list of cell values
 * @param isSingleRow True if this is a single-row table (likely key-value pairs)
 */
public record ExtractedTable(
    int pageNumber,
    int tableIndex,
    List<String> headers,
    List<List<String>> rows,
    boolean isSingleRow
) {
    /**
     * Convert table to a simple map if it's a two-column key-value table.
     */
    public java.util.Map<String, String> toKeyValueMap() {
        java.util.Map<String, String> map = new java.util.LinkedHashMap<>();
        for (List<String> row : rows) {
            if (row.size() >= 2) {
                String key = row.get(0).trim();
                String value = row.get(1).trim();
                if (!key.isEmpty()) {
                    map.put(key, value);
                }
            }
        }
        return map;
    }
}
