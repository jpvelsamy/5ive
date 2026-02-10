package com.fiveive.agent.v3.agents;

import com.fiveive.agent.v3.domain.LoadedDocument;
import com.fiveive.agent.v3.domain.PipelineException;
import com.fiveive.domain.DocumentRequest;
import com.fiveive.domain.PageContent;
import com.fiveive.extraction.DocumentLoader;
import com.fiveive.extraction.impl.TabulaDocumentLoader;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.File;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DocumentLoaderAgentTest {

    private static final Logger log = LoggerFactory.getLogger(DocumentLoaderAgentTest.class);
    private static final String TEST_PDF_PATH =
        "/home/jpvel/agent-test/Al_Mazaya_2024_10pages.pdf";

    @Test
    void testLoadDocumentWithRealPdf() {
        var agent = new DocumentLoaderAgent(new TabulaDocumentLoader());
        LoadedDocument result = agent.loadDocument(new DocumentRequest(TEST_PDF_PATH));

        assertNotNull(result);
        assertEquals(TEST_PDF_PATH, result.pdfPath());
        assertEquals(10, result.totalPages());
        assertEquals(10, result.pages().size());

        log.info("Loaded {} pages from real PDF", result.totalPages());
    }

    @Test
    void testLoadDocumentWithStub() {
        List<PageContent> stubPages = List.of(
            new PageContent(1, "Page one text", Collections.emptyList()),
            new PageContent(2, "Page two text", Collections.emptyList())
        );
        var agent = new DocumentLoaderAgent(new StubDocumentLoader(stubPages));

        LoadedDocument result = agent.loadDocument(new DocumentRequest("/fake/path.pdf"));

        assertEquals("/fake/path.pdf", result.pdfPath());
        assertEquals(2, result.totalPages());
        assertEquals(2, result.pages().size());
    }

    @Test
    void testLoadDocumentFileNotFound() {
        var agent = new DocumentLoaderAgent(new TabulaDocumentLoader());

        assertThrows(PipelineException.class, () ->
            agent.loadDocument(new DocumentRequest("/nonexistent/file.pdf")));
    }

    @Test
    void testLoadDocumentWithEmptyPages() {
        var agent = new DocumentLoaderAgent(new StubDocumentLoader(Collections.emptyList()));

        LoadedDocument result = agent.loadDocument(new DocumentRequest("/fake/empty.pdf"));

        assertEquals(0, result.totalPages());
        assertTrue(result.pages().isEmpty());
    }

    static class StubDocumentLoader implements DocumentLoader {
        private final List<PageContent> pages;

        StubDocumentLoader(List<PageContent> pages) {
            this.pages = pages;
        }

        @Override
        public List<PageContent> loadDocument(String pdfPath) {
            return pages;
        }

        @Override
        public int getPageCount(String pdfPath) {
            return pages.size();
        }
    }
}
