package com.fiveive.agent.v3.domain;

import com.fiveive.domain.PageContent;

import java.util.List;

/**
 * Result of document loading — all page contents extracted from the PDF.
 *
 * @param pdfPath    Path to the source PDF file
 * @param totalPages Total number of pages loaded
 * @param pages      Extracted content for each page
 */
public record LoadedDocument(
    String pdfPath,
    int totalPages,
    List<PageContent> pages
) {}
