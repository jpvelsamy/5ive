package com.fiveive.agent.v3.agents;

import com.fiveive.agent.v3.domain.ClassifiedPagesResult;
import com.fiveive.agent.v3.domain.ExtractionContext;
import com.fiveive.agent.v3.domain.ExtractedTablesResult;
import com.fiveive.agent.v3.domain.LoadedDocument;
import com.fiveive.classification.impl.HeuristicPageClassifier;
import com.fiveive.domain.DocumentGraph.PageClassification;
import com.fiveive.domain.ExtractedTable;
import com.fiveive.domain.PageContent;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PageClassifierAgentTest {

    private static final Logger log = LoggerFactory.getLogger(PageClassifierAgentTest.class);

    @Test
    void testClassifyPagesWithHeuristic() {
        var agent = new PageClassifierAgent(new HeuristicPageClassifier());

        List<PageContent> pages = List.of(
            new PageContent(1, "Annual Report Cover Page - " + "X".repeat(120), Collections.emptyList()),
            new PageContent(2, "A".repeat(600), Collections.emptyList()),
            new PageContent(3, "Short", Collections.emptyList())
        );
        LoadedDocument loaded = new LoadedDocument("/fake.pdf", 3, pages);

        List<ExtractedTable> tables = List.of(
            new ExtractedTable(3, 0, List.of("A"), List.of(List.of("1")), false),
            new ExtractedTable(3, 1, List.of("B"), List.of(List.of("2")), false)
        );
        ExtractedTablesResult tablesResult = new ExtractedTablesResult("/fake.pdf", tables,
            Map.of(3, tables));

        ExtractionContext ctx = new ExtractionContext(loaded, tablesResult);
        ClassifiedPagesResult result = agent.classifyPages(ctx);

        assertNotNull(result);
        assertEquals(3, result.classifications().size());

        // All pages should have a classification (no nulls)
        for (var entry : result.classifications().entrySet()) {
            assertNotNull(entry.getValue(), "Page " + entry.getKey() + " should have classification");
        }

        // Page 1 should be COVER (first page, short text)
        assertEquals(PageClassification.COVER, result.classifications().get(1));
        // Page 2 should be TEXT_HEAVY (lots of text, no tables)
        assertEquals(PageClassification.TEXT_HEAVY, result.classifications().get(2));
        // Page 3 should be TABLE_HEAVY (2 tables, short text)
        assertEquals(PageClassification.TABLE_HEAVY, result.classifications().get(3));

        log.info("Classifications: {}", result.classifications());
    }

    @Test
    void testClassifyAllPagesHaveResult() {
        var agent = new PageClassifierAgent(new HeuristicPageClassifier());

        List<PageContent> pages = List.of(
            new PageContent(1, "", Collections.emptyList()),
            new PageContent(2, "", Collections.emptyList()),
            new PageContent(3, "", Collections.emptyList()),
            new PageContent(4, "", Collections.emptyList()),
            new PageContent(5, "", Collections.emptyList())
        );
        LoadedDocument loaded = new LoadedDocument("/fake.pdf", 5, pages);
        ExtractedTablesResult tables = new ExtractedTablesResult("/fake.pdf",
            Collections.emptyList(), Collections.emptyMap());

        ExtractionContext ctx = new ExtractionContext(loaded, tables);
        ClassifiedPagesResult result = agent.classifyPages(ctx);

        assertEquals(5, result.classifications().size());
    }
}
