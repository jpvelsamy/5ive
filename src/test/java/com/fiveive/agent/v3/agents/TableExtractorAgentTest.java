package com.fiveive.agent.v3.agents;

import com.fiveive.agent.v3.domain.ExtractedTablesResult;
import com.fiveive.agent.v3.domain.LoadedDocument;
import com.fiveive.domain.ExtractedTable;
import com.fiveive.domain.PageContent;
import com.fiveive.extraction.TableExtractor;
import com.fiveive.extraction.impl.TabulaDocumentLoader;
import com.fiveive.extraction.impl.TabulaTableExtractor;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class TableExtractorAgentTest {

    private static final Logger log = LoggerFactory.getLogger(TableExtractorAgentTest.class);
    private static final String TEST_PDF_PATH =
        "/home/jpvel/agent-test/Al_Mazaya_2024_10pages.pdf";

    @Test
    void testExtractTablesFromRealPdf() {
        var loader = new TabulaDocumentLoader();
        var pages = loader.loadDocument(TEST_PDF_PATH);
        var agent = new TableExtractorAgent(new TabulaTableExtractor());

        LoadedDocument loaded = new LoadedDocument(TEST_PDF_PATH, pages.size(), pages);
        ExtractedTablesResult result = agent.extractTables(loaded);

        assertNotNull(result);
        assertEquals(TEST_PDF_PATH, result.pdfPath());
        assertNotNull(result.allTables());
        assertNotNull(result.tablesByPage());
        assertFalse(result.allTables().isEmpty(), "Should find at least one table");

        for (ExtractedTable table : result.allTables()) {
            assertTrue(table.pageNumber() > 0);
            assertNotNull(table.rows());
        }

        log.info("Extracted {} tables across {} pages",
            result.allTables().size(), result.tablesByPage().size());
    }

    @Test
    void testExtractTablesWithStub() {
        List<ExtractedTable> stubTables = List.of(
            new ExtractedTable(1, 0, List.of("A", "B"), List.of(List.of("1", "2")), false),
            new ExtractedTable(1, 1, List.of("Key"), List.of(List.of("Val")), true),
            new ExtractedTable(2, 0, List.of("X"), List.of(List.of("Y")), false)
        );
        var agent = new TableExtractorAgent(new StubTableExtractor(stubTables));

        LoadedDocument loaded = new LoadedDocument("/fake.pdf", 2,
            List.of(
                new PageContent(1, "text", Collections.emptyList()),
                new PageContent(2, "text", Collections.emptyList())
            ));

        ExtractedTablesResult result = agent.extractTables(loaded);

        assertEquals(3, result.allTables().size());
        assertEquals(2, result.tablesByPage().size());
        assertEquals(2, result.tablesByPage().get(1).size());
        assertEquals(1, result.tablesByPage().get(2).size());
    }

    @Test
    void testExtractTablesEmpty() {
        var agent = new TableExtractorAgent(new StubTableExtractor(Collections.emptyList()));

        LoadedDocument loaded = new LoadedDocument("/fake.pdf", 1,
            List.of(new PageContent(1, "text only", Collections.emptyList())));

        ExtractedTablesResult result = agent.extractTables(loaded);

        assertTrue(result.allTables().isEmpty());
        assertTrue(result.tablesByPage().isEmpty());
    }

    static class StubTableExtractor implements TableExtractor {
        private final List<ExtractedTable> tables;

        StubTableExtractor(List<ExtractedTable> tables) {
            this.tables = tables;
        }

        @Override
        public List<ExtractedTable> extractAllTables(String pdfPath) {
            return tables;
        }

        @Override
        public List<ExtractedTable> extractTablesFromPage(String pdfPath, int pageNumber) {
            return tables.stream()
                .filter(t -> t.pageNumber() == pageNumber)
                .toList();
        }
    }
}
