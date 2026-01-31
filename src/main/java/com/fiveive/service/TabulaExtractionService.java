package com.fiveive.service;

import com.fiveive.domain.ExtractedTable;
import com.fiveive.domain.PageContent;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.stereotype.Service;
import technology.tabula.*;
import technology.tabula.detectors.DetectionAlgorithm;
import technology.tabula.detectors.NurminenDetectionAlgorithm;
import technology.tabula.detectors.SpreadsheetDetectionAlgorithm;
import technology.tabula.extractors.BasicExtractionAlgorithm;
import technology.tabula.extractors.SpreadsheetExtractionAlgorithm;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Service for extracting tables from PDF documents using tabula-java.
 * Uses both Nurminen and Spreadsheet detection algorithms for comprehensive table detection.
 */
@Service
public class TabulaExtractionService {

    private final DetectionAlgorithm nurminenDetector = new NurminenDetectionAlgorithm();
    private final DetectionAlgorithm spreadsheetDetector = new SpreadsheetDetectionAlgorithm();

    /**
     * Extract all page content from a PDF document.
     */
    public List<PageContent> extractAllPages(String pdfPath) throws IOException {
        List<PageContent> pages = new ArrayList<>();
        File pdfFile = new File(pdfPath);

        try (PDDocument document = Loader.loadPDF(pdfFile)) {
            ObjectExtractor extractor = new ObjectExtractor(document);
            PageIterator pageIterator = extractor.extract();

            while (pageIterator.hasNext()) {
                Page page = pageIterator.next();
                int pageNumber = page.getPageNumber();

                // Extract raw text
                String rawText = extractRawText(page);

                // Detect table regions using both algorithms
                List<Rectangle> nurminenTables = nurminenDetector.detect(page);
                List<Rectangle> spreadsheetTables = spreadsheetDetector.detect(page);

                // Merge detected regions (prefer spreadsheet detection for ruled tables)
                List<Rectangle> allTables = mergeTableRegions(nurminenTables, spreadsheetTables);

                // Convert to PageContent.TableRegion
                List<PageContent.TableRegion> tableRegions = allTables.stream()
                    .map(r -> new PageContent.TableRegion(r.getTop(), r.getLeft(), r.getWidth(), r.getHeight()))
                    .collect(Collectors.toList());

                pages.add(new PageContent(pageNumber, rawText, tableRegions));
            }
        }

        return pages;
    }

    /**
     * Extract tables from a specific page.
     */
    public List<ExtractedTable> extractTablesFromPage(String pdfPath, int pageNumber) throws IOException {
        List<ExtractedTable> extractedTables = new ArrayList<>();
        File pdfFile = new File(pdfPath);

        try (PDDocument document = Loader.loadPDF(pdfFile)) {
            ObjectExtractor extractor = new ObjectExtractor(document);
            Page page = extractor.extract(pageNumber);

            // Try spreadsheet extraction first (better for ruled tables)
            List<Rectangle> spreadsheetRegions = spreadsheetDetector.detect(page);

            if (!spreadsheetRegions.isEmpty()) {
                SpreadsheetExtractionAlgorithm sea = new SpreadsheetExtractionAlgorithm();
                int tableIndex = 0;
                for (Rectangle region : spreadsheetRegions) {
                    Page areaPage = page.getArea(region);
                    List<Table> tables = sea.extract(areaPage);
                    for (Table table : tables) {
                        extractedTables.add(convertTable(table, pageNumber, tableIndex++));
                    }
                }
            }

            // Also try Nurminen detection for borderless tables
            List<Rectangle> nurminenRegions = nurminenDetector.detect(page);
            BasicExtractionAlgorithm bea = new BasicExtractionAlgorithm();

            for (Rectangle region : nurminenRegions) {
                // Skip if already covered by spreadsheet detection
                if (isRegionCovered(region, spreadsheetRegions)) {
                    continue;
                }

                Page areaPage = page.getArea(region);
                List<Table> tables = bea.extract(areaPage);
                int tableIndex = extractedTables.size();
                for (Table table : tables) {
                    extractedTables.add(convertTable(table, pageNumber, tableIndex++));
                }
            }

            // If no tables detected by either algorithm, try full page extraction
            if (extractedTables.isEmpty()) {
                List<Table> tables = bea.extract(page);
                int tableIndex = 0;
                for (Table table : tables) {
                    if (!table.getRows().isEmpty()) {
                        extractedTables.add(convertTable(table, pageNumber, tableIndex++));
                    }
                }
            }
        }

        return extractedTables;
    }

    /**
     * Extract tables from all pages.
     */
    public List<ExtractedTable> extractAllTables(String pdfPath) throws IOException {
        List<ExtractedTable> allTables = new ArrayList<>();
        File pdfFile = new File(pdfPath);

        try (PDDocument document = Loader.loadPDF(pdfFile)) {
            int totalPages = document.getNumberOfPages();
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                allTables.addAll(extractTablesFromPage(pdfPath, pageNum));
            }
        }

        return allTables;
    }

    /**
     * Convert tabula Table to our ExtractedTable domain object.
     */
    private ExtractedTable convertTable(Table table, int pageNumber, int tableIndex) {
        List<List<RectangularTextContainer>> tabulaRows = table.getRows();

        List<String> headers = new ArrayList<>();
        List<List<String>> dataRows = new ArrayList<>();

        boolean firstRow = true;
        for (List<RectangularTextContainer> row : tabulaRows) {
            List<String> cellValues = row.stream()
                .map(cell -> cell.getText().trim())
                .collect(Collectors.toList());

            if (firstRow) {
                // Heuristic: if first row has different formatting, treat as header
                headers = cellValues;
                firstRow = false;
            } else {
                dataRows.add(cellValues);
            }
        }

        // If only one data row, it might be a key-value pair table
        boolean isSingleRow = dataRows.size() == 1 ||
            (dataRows.isEmpty() && !headers.isEmpty());

        // If no data rows, headers are actually the only row
        if (dataRows.isEmpty() && !headers.isEmpty()) {
            dataRows.add(headers);
            headers = new ArrayList<>();
        }

        return new ExtractedTable(pageNumber, tableIndex, headers, dataRows, isSingleRow);
    }

    /**
     * Extract raw text content from a page.
     */
    private String extractRawText(Page page) {
        StringBuilder text = new StringBuilder();
        for (TextElement te : page.getText()) {
            text.append(te.getText());
        }
        return text.toString();
    }

    /**
     * Merge table regions from both detection algorithms.
     */
    private List<Rectangle> mergeTableRegions(List<Rectangle> nurminen, List<Rectangle> spreadsheet) {
        List<Rectangle> merged = new ArrayList<>(spreadsheet);

        for (Rectangle nr : nurminen) {
            boolean covered = false;
            for (Rectangle sr : spreadsheet) {
                if (rectanglesOverlap(nr, sr)) {
                    covered = true;
                    break;
                }
            }
            if (!covered) {
                merged.add(nr);
            }
        }

        return merged;
    }

    /**
     * Check if a region is already covered by detected tables.
     */
    private boolean isRegionCovered(Rectangle region, List<Rectangle> existingRegions) {
        for (Rectangle existing : existingRegions) {
            if (rectanglesOverlap(region, existing)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Check if two rectangles overlap significantly.
     */
    private boolean rectanglesOverlap(Rectangle r1, Rectangle r2) {
        double overlapThreshold = 0.5;

        double x1 = Math.max(r1.getLeft(), r2.getLeft());
        double y1 = Math.max(r1.getTop(), r2.getTop());
        double x2 = Math.min(r1.getLeft() + r1.getWidth(), r2.getLeft() + r2.getWidth());
        double y2 = Math.min(r1.getTop() + r1.getHeight(), r2.getTop() + r2.getHeight());

        if (x1 >= x2 || y1 >= y2) {
            return false;
        }

        double overlapArea = (x2 - x1) * (y2 - y1);
        double r1Area = r1.getWidth() * r1.getHeight();
        double r2Area = r2.getWidth() * r2.getHeight();
        double minArea = Math.min(r1Area, r2Area);

        return (overlapArea / minArea) > overlapThreshold;
    }
}
