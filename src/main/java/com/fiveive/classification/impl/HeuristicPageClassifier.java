package com.fiveive.classification.impl;

import com.fiveive.classification.PageClassifier;
import com.fiveive.domain.DocumentGraph.PageClassification;
import com.fiveive.domain.PageContent;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Page classifier using heuristic rules.
 * Implements PageClassifier following Single Responsibility Principle.
 * This is a fast, deterministic classifier that doesn't require LLM calls.
 */
@Component
public class HeuristicPageClassifier implements PageClassifier {

    private static final Logger log = LoggerFactory.getLogger(HeuristicPageClassifier.class);

    private static final int EMPTY_TEXT_THRESHOLD = 100;
    private static final int COVER_TEXT_THRESHOLD = 500;
    private static final int TEXT_HEAVY_THRESHOLD = 500;
    private static final int FORM_INDICATOR_THRESHOLD = 3;

    private static final Set<String> FORM_KEYWORDS = Set.of(
        "name:", "date:", "signature", "address:", "phone:",
        "email:", "id:", "number:", "field", "enter", "fill",
        "please provide", "required", "optional"
    );

    @Override
    public PageClassification classifyPage(PageContent page, int tableCount) {
        String text = page.rawText();
        int textLength = text != null ? text.length() : 0;
        String textLower = text != null ? text.toLowerCase() : "";

        // Empty page
        if (textLength < EMPTY_TEXT_THRESHOLD && tableCount == 0) {
            return PageClassification.EMPTY;
        }

        // Cover page (first page with minimal text)
        if (page.pageNumber() == 1 && textLength < COVER_TEXT_THRESHOLD) {
            return PageClassification.COVER;
        }

        // Form detection
        int formIndicators = countFormIndicators(textLower);
        if (formIndicators >= FORM_INDICATOR_THRESHOLD) {
            return PageClassification.FORM;
        }

        // Table-heavy page
        if (tableCount >= 2 || (tableCount == 1 && textLength < TEXT_HEAVY_THRESHOLD)) {
            return PageClassification.TABLE_HEAVY;
        }

        // Text-heavy page
        if (tableCount == 0 && textLength > TEXT_HEAVY_THRESHOLD) {
            return PageClassification.TEXT_HEAVY;
        }

        // Default to mixed
        return PageClassification.MIXED;
    }

    @Override
    public Map<Integer, PageClassification> classifyAllPages(
            List<PageContent> pages,
            Map<Integer, Integer> tableCountByPage) {

        log.info("Classifying {} pages using heuristics", pages.size());

        Map<Integer, PageClassification> classifications = new HashMap<>();

        for (PageContent page : pages) {
            int tableCount = tableCountByPage.getOrDefault(page.pageNumber(), 0);
            PageClassification classification = classifyPage(page, tableCount);
            classifications.put(page.pageNumber(), classification);

            log.debug("Page {}: {} (text={} chars, tables={})",
                page.pageNumber(), classification,
                page.rawText() != null ? page.rawText().length() : 0,
                tableCount);
        }

        return classifications;
    }

    private int countFormIndicators(String textLower) {
        int count = 0;
        for (String keyword : FORM_KEYWORDS) {
            if (textLower.contains(keyword)) {
                count++;
            }
        }
        return count;
    }
}
