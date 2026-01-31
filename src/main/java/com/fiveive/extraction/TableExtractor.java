package com.fiveive.extraction;

import com.fiveive.domain.ExtractedTable;

import java.util.List;
import java.util.Map;

/**
 * Interface for extracting tables from PDF documents.
 * Single Responsibility: Table detection and extraction.
 */
public interface TableExtractor {

    /**
     * Extract all tables from a PDF document.
     *
     * @param pdfPath Path to the PDF file
     * @return List of all extracted tables
     */
    List<ExtractedTable> extractAllTables(String pdfPath);

    /**
     * Extract tables from a specific page.
     *
     * @param pdfPath Path to the PDF file
     * @param pageNumber Page number (1-indexed)
     * @return List of tables from that page
     */
    List<ExtractedTable> extractTablesFromPage(String pdfPath, int pageNumber);

    /**
     * Extract tables grouped by page number.
     *
     * @param pdfPath Path to the PDF file
     * @return Map of page number to list of tables
     */
    default Map<Integer, List<ExtractedTable>> extractTablesByPage(String pdfPath) {
        return extractAllTables(pdfPath).stream()
            .collect(java.util.stream.Collectors.groupingBy(ExtractedTable::pageNumber));
    }

    /**
     * Find single-row tables (potential key-value pair tables).
     *
     * @param pdfPath Path to the PDF file
     * @return List of single-row tables
     */
    default List<ExtractedTable> extractSingleRowTables(String pdfPath) {
        return extractAllTables(pdfPath).stream()
            .filter(ExtractedTable::isSingleRow)
            .toList();
    }
}
