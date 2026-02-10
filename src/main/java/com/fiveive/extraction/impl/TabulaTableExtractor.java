package com.fiveive.extraction.impl;

import com.fiveive.domain.ExtractedTable;
import com.fiveive.extraction.TableExtractor;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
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
 * Table extractor implementation using Tabula-java.
 * Implements TableExtractor interface following Single Responsibility Principle.
 */
@Component
public class TabulaTableExtractor implements TableExtractor {

    private static final Logger log = LoggerFactory.getLogger(TabulaTableExtractor.class);

    private final DetectionAlgorithm nurminenDetector = new NurminenDetectionAlgorithm();
    private final DetectionAlgorithm spreadsheetDetector = new SpreadsheetDetectionAlgorithm();

    @Override
    public List<ExtractedTable> extractAllTables(String pdfPath) {
        log.debug("Extracting all tables from: {}", pdfPath);
        List<ExtractedTable> allTables = new ArrayList<>();
        File pdfFile = new File(pdfPath);

        try (PDDocument document = Loader.loadPDF(pdfFile)) {
            int totalPages = document.getNumberOfPages();
            for (int pageNum = 1; pageNum <= totalPages; pageNum++) {
                allTables.addAll(extractTablesFromPage(pdfPath, pageNum));
            }
        } catch (IOException e) {
            throw new RuntimeException("Failed to extract tables from: " + pdfPath, e);
        }

        log.info("Found {} tables across the document", allTables.size());
        return allTables;
    }

    @Override
    public List<ExtractedTable> extractTablesFromPage(String pdfPath, int pageNumber) {
        List<ExtractedTable> extractedTables = new ArrayList<>();
        File pdfFile = new File(pdfPath);

        try (PDDocument document = Loader.loadPDF(pdfFile)) {
            ObjectExtractor extractor = new ObjectExtractor(document);
            Page page = extractor.extract(pageNumber);

            // Try spreadsheet extraction first (better for ruled tables)
            List<Rectangle> spreadsheetRegions = spreadsheetDetector.detect(page);
            extractedTables.addAll(extractWithSpreadsheetAlgorithm(page, spreadsheetRegions, pageNumber));

            // Also try Nurminen detection for borderless tables
            List<Rectangle> nurminenRegions = nurminenDetector.detect(page);
            extractedTables.addAll(extractWithBasicAlgorithm(
                page, nurminenRegions, spreadsheetRegions, pageNumber, extractedTables.size()));

            // Fallback: full page extraction if no tables detected
            if (extractedTables.isEmpty()) {
                extractedTables.addAll(extractFullPage(page, pageNumber));
            }

        } catch (IOException e) {
            throw new RuntimeException("Failed to extract tables from page " + pageNumber, e);
        }

        return extractedTables;
    }

    private List<ExtractedTable> extractWithSpreadsheetAlgorithm(
            Page page, List<Rectangle> regions, int pageNumber) {

        List<ExtractedTable> tables = new ArrayList<>();
        if (regions.isEmpty()) {
            return tables;
        }

        SpreadsheetExtractionAlgorithm sea = new SpreadsheetExtractionAlgorithm();
        int tableIndex = 0;

        for (Rectangle region : regions) {
            Page areaPage = page.getArea(region);
            for (Table table : sea.extract(areaPage)) {
                tables.add(convertTable(table, pageNumber, tableIndex++));
            }
        }

        return tables;
    }

    private List<ExtractedTable> extractWithBasicAlgorithm(
            Page page,
            List<Rectangle> nurminenRegions,
            List<Rectangle> spreadsheetRegions,
            int pageNumber,
            int startIndex) {

        List<ExtractedTable> tables = new ArrayList<>();
        BasicExtractionAlgorithm bea = new BasicExtractionAlgorithm();
        int tableIndex = startIndex;

        for (Rectangle region : nurminenRegions) {
            // Skip if already covered by spreadsheet detection
            if (isRegionCovered(region, spreadsheetRegions)) {
                continue;
            }

            Page areaPage = page.getArea(region);
            for (Table table : bea.extract(areaPage)) {
                tables.add(convertTable(table, pageNumber, tableIndex++));
            }
        }

        return tables;
    }

    private List<ExtractedTable> extractFullPage(Page page, int pageNumber) {
        List<ExtractedTable> tables = new ArrayList<>();
        BasicExtractionAlgorithm bea = new BasicExtractionAlgorithm();
        int tableIndex = 0;

        for (Table table : bea.extract(page)) {
            if (!table.getRows().isEmpty()) {
                tables.add(convertTable(table, pageNumber, tableIndex++));
            }
        }

        return tables;
    }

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
                headers = cellValues;
                firstRow = false;
            } else {
                dataRows.add(cellValues);
            }
        }

        boolean isSingleRow = dataRows.size() == 1 ||
            (dataRows.isEmpty() && !headers.isEmpty());

        // If no data rows, headers are actually the only row
        if (dataRows.isEmpty() && !headers.isEmpty()) {
            dataRows.add(headers);
            headers = new ArrayList<>();
        }

        return new ExtractedTable(pageNumber, tableIndex, headers, dataRows, isSingleRow);
    }

    private boolean isRegionCovered(Rectangle region, List<Rectangle> existingRegions) {
        double overlapThreshold = 0.5;

        for (Rectangle existing : existingRegions) {
            double x1 = Math.max(region.getLeft(), existing.getLeft());
            double y1 = Math.max(region.getTop(), existing.getTop());
            double x2 = Math.min(region.getLeft() + region.getWidth(),
                existing.getLeft() + existing.getWidth());
            double y2 = Math.min(region.getTop() + region.getHeight(),
                existing.getTop() + existing.getHeight());

            if (x1 < x2 && y1 < y2) {
                double overlapArea = (x2 - x1) * (y2 - y1);
                double regionArea = region.getWidth() * region.getHeight();
                if ((overlapArea / regionArea) > overlapThreshold) {
                    return true;
                }
            }
        }
        return false;
    }
}
