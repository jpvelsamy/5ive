package com.fiveive.classification;

import com.fiveive.domain.DocumentGraph.PageClassification;
import com.fiveive.domain.PageContent;

import java.util.List;
import java.util.Map;

/**
 * Interface for classifying PDF pages by content type.
 * Single Responsibility: Page content classification.
 */
public interface PageClassifier {

    /**
     * Classify a single page.
     *
     * @param page The page content
     * @param tableCount Number of tables on this page
     * @return Classification of the page
     */
    PageClassification classifyPage(PageContent page, int tableCount);

    /**
     * Classify all pages in a document.
     *
     * @param pages List of page contents
     * @param tableCountByPage Map of page number to table count
     * @return Map of page number to classification
     */
    Map<Integer, PageClassification> classifyAllPages(
        List<PageContent> pages,
        Map<Integer, Integer> tableCountByPage
    );
}
