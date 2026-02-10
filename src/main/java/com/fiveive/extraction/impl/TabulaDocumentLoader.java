package com.fiveive.extraction.impl;

import com.fiveive.domain.PageContent;
import com.fiveive.extraction.DocumentLoader;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import technology.tabula.*;
import technology.tabula.detectors.DetectionAlgorithm;
import technology.tabula.detectors.NurminenDetectionAlgorithm;
import technology.tabula.detectors.SpreadsheetDetectionAlgorithm;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Document loader implementation using PDFBox and Tabula.
 * Implements DocumentLoader interface following Single Responsibility Principle.
 */
@Component
public class TabulaDocumentLoader implements DocumentLoader {

    private static final Logger log = LoggerFactory.getLogger(TabulaDocumentLoader.class);

    private final DetectionAlgorithm nurminenDetector = new NurminenDetectionAlgorithm();
    private final DetectionAlgorithm spreadsheetDetector = new SpreadsheetDetectionAlgorithm();

    @Override
    public List<PageContent> loadDocument(String pdfPath) {
        log.info("Opening PDF: {}", pdfPath);
        List<PageContent> pages = new ArrayList<>();
        File pdfFile = new File(pdfPath);

        try (PDDocument document = Loader.loadPDF(pdfFile)) {
            ObjectExtractor extractor = new ObjectExtractor(document);
            PageIterator pageIterator = extractor.extract();

            while (pageIterator.hasNext()) {
                Page page = pageIterator.next();
                pages.add(extractPageContent(page));
            }

            log.info("Done! Found {} pages ready to process", pages.size());
            return pages;

        } catch (IOException e) {
            throw new DocumentLoadException("Failed to load PDF: " + pdfPath, e);
        }
    }

    @Override
    public int getPageCount(String pdfPath) {
        File pdfFile = new File(pdfPath);
        try (PDDocument document = Loader.loadPDF(pdfFile)) {
            return document.getNumberOfPages();
        } catch (IOException e) {
            throw new DocumentLoadException("Failed to get page count: " + pdfPath, e);
        }
    }

    private PageContent extractPageContent(Page page) {
        int pageNumber = page.getPageNumber();

        // Extract raw text
        String rawText = extractRawText(page);

        // Detect table regions using both algorithms
        List<Rectangle> nurminenTables = nurminenDetector.detect(page);
        List<Rectangle> spreadsheetTables = spreadsheetDetector.detect(page);

        // Merge detected regions
        List<Rectangle> allTables = mergeTableRegions(nurminenTables, spreadsheetTables);

        // Convert to PageContent.TableRegion
        List<PageContent.TableRegion> tableRegions = allTables.stream()
            .map(r -> new PageContent.TableRegion(
                r.getTop(), r.getLeft(), r.getWidth(), r.getHeight()))
            .collect(Collectors.toList());

        return new PageContent(pageNumber, rawText, tableRegions);
    }

    private String extractRawText(Page page) {
        StringBuilder text = new StringBuilder();
        for (TextElement te : page.getText()) {
            text.append(te.getText());
        }
        return text.toString();
    }

    private List<Rectangle> mergeTableRegions(List<Rectangle> nurminen, List<Rectangle> spreadsheet) {
        List<Rectangle> merged = new ArrayList<>(spreadsheet);

        for (Rectangle nr : nurminen) {
            boolean covered = spreadsheet.stream()
                .anyMatch(sr -> rectanglesOverlap(nr, sr));
            if (!covered) {
                merged.add(nr);
            }
        }

        return merged;
    }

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
        double minArea = Math.min(
            r1.getWidth() * r1.getHeight(),
            r2.getWidth() * r2.getHeight()
        );

        return (overlapArea / minArea) > overlapThreshold;
    }
}
