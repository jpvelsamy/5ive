package com.fiveive.domain;

import java.util.List;

/**
 * Represents extracted content from a single PDF page.
 * @param pageNumber The page number (1-indexed)
 * @param rawText All text content from the page
 * @param tables List of detected table regions on this page
 */
public record PageContent(
    int pageNumber,
    String rawText,
    List<TableRegion> tables
) {
    public record TableRegion(
        double top,
        double left,
        double width,
        double height
    ) {}
}
