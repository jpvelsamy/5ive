package com.fiveive.agent.v3.domain;

import com.fiveive.domain.ExtractedTable;

import java.util.List;
import java.util.Map;

/**
 * Result of table extraction — all tables found across the document.
 *
 * @param pdfPath      Path to the source PDF file
 * @param allTables    Flat list of every extracted table
 * @param tablesByPage Tables grouped by page number
 */
public record ExtractedTablesResult(
    String pdfPath,
    List<ExtractedTable> allTables,
    Map<Integer, List<ExtractedTable>> tablesByPage
) {}
