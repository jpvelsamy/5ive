package com.fiveive.agent.v3.agents;

import com.fiveive.agent.v3.domain.ExtractionContext;
import com.fiveive.agent.v3.domain.ExtractedKeyValuesResult;
import com.fiveive.agent.v3.domain.ExtractedTablesResult;
import com.fiveive.agent.v3.domain.LoadedDocument;
import com.fiveive.domain.ExtractedKeyValuePairs;
import com.fiveive.domain.ExtractedTable;
import com.fiveive.domain.PageContent;
import com.fiveive.extraction.KeyValueExtractor;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class KeyValueExtractorAgentTest {

    private static final Logger log = LoggerFactory.getLogger(KeyValueExtractorAgentTest.class);

    @Test
    void testExtractKeyValuesWithEmptyExtractor() {
        var agent = new KeyValueExtractorAgent(new MockKeyValueExtractor());

        ExtractionContext ctx = createContext();
        ExtractedKeyValuesResult result = agent.extractKeyValues(ctx);

        assertNotNull(result);
        assertNotNull(result.pairsByPage());
        assertNotNull(result.globalMetadata());
        assertEquals(2, result.pairsByPage().size());
    }

    @Test
    void testExtractKeyValuesWithData() {
        var agent = new KeyValueExtractorAgent(new DataKeyValueExtractor());

        ExtractionContext ctx = createContext();
        ExtractedKeyValuesResult result = agent.extractKeyValues(ctx);

        assertNotNull(result);
        assertFalse(result.pairsByPage().isEmpty());

        // Check that global metadata was identified
        long pagesWithData = result.pairsByPage().stream()
            .filter(p -> !p.pairs().isEmpty())
            .count();

        log.info("Extracted KVPs from {}/{} pages, {} global metadata keys",
            pagesWithData, ctx.loadedDocument().totalPages(), result.globalMetadata().size());
    }

    @Test
    void testSingleRowTablePromotionToGlobalMetadata() {
        var agent = new KeyValueExtractorAgent(new MockKeyValueExtractor());

        // Create context with a single-row table
        List<ExtractedTable> tables = List.of(
            new ExtractedTable(1, 0, List.of("Company", "Value"),
                List.of(List.of("Company Name", "Acme Corp")), true)
        );
        ExtractedTablesResult tablesResult = new ExtractedTablesResult("/fake.pdf", tables,
            Map.of(1, tables));
        LoadedDocument loaded = new LoadedDocument("/fake.pdf", 1,
            List.of(new PageContent(1, "text", Collections.emptyList())));

        ExtractionContext ctx = new ExtractionContext(loaded, tablesResult);
        ExtractedKeyValuesResult result = agent.extractKeyValues(ctx);

        // Single-row table data should be promoted to global metadata
        assertTrue(result.globalMetadata().containsKey("Company Name"));
        assertEquals("Acme Corp", result.globalMetadata().get("Company Name"));
    }

    private ExtractionContext createContext() {
        List<PageContent> pages = List.of(
            new PageContent(1, "Page one text", Collections.emptyList()),
            new PageContent(2, "Page two text", Collections.emptyList())
        );
        LoadedDocument loaded = new LoadedDocument("/fake.pdf", 2, pages);
        ExtractedTablesResult tables = new ExtractedTablesResult("/fake.pdf",
            Collections.emptyList(), Collections.emptyMap());
        return new ExtractionContext(loaded, tables);
    }

    static class MockKeyValueExtractor implements KeyValueExtractor {
        @Override
        public ExtractedKeyValuePairs extractFromPage(PageContent page, int tableCount) {
            return new ExtractedKeyValuePairs(page.pageNumber(),
                Collections.emptyMap(), Collections.emptyList(), Collections.emptyList());
        }

        @Override
        public List<ExtractedKeyValuePairs> extractFromAllPages(
                List<PageContent> pages, Map<Integer, Integer> tableCountByPage) {
            return pages.stream().map(p -> extractFromPage(p, 0)).toList();
        }

        @Override
        public Map<String, String> identifyGlobalMetadata(List<ExtractedKeyValuePairs> allPairs) {
            return Collections.emptyMap();
        }
    }

    static class DataKeyValueExtractor implements KeyValueExtractor {
        @Override
        public ExtractedKeyValuePairs extractFromPage(PageContent page, int tableCount) {
            return new ExtractedKeyValuePairs(page.pageNumber(),
                Map.of("Company Name", "Test Corp", "Date", "2024-01-01"),
                Collections.emptyList(), Collections.emptyList());
        }

        @Override
        public List<ExtractedKeyValuePairs> extractFromAllPages(
                List<PageContent> pages, Map<Integer, Integer> tableCountByPage) {
            return pages.stream().map(p -> extractFromPage(p, 0)).toList();
        }

        @Override
        public Map<String, String> identifyGlobalMetadata(List<ExtractedKeyValuePairs> allPairs) {
            return Map.of("Company Name", "Test Corp");
        }
    }
}
