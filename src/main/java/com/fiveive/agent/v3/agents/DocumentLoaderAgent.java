package com.fiveive.agent.v3.agents;

import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.annotation.Agent;
import com.fiveive.agent.v3.domain.LoadedDocument;
import com.fiveive.agent.v3.domain.PipelineException;
import com.fiveive.domain.DocumentRequest;
import com.fiveive.domain.PageContent;
import com.fiveive.extraction.DocumentLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Agent responsible for loading and parsing PDF documents.
 * Wraps the {@link DocumentLoader} interface.
 */
@Agent(
    name = "document-loader",
    description = "Loads and parses PDF documents, extracting raw page content and table regions"
)
@Component
public class DocumentLoaderAgent {

    private static final Logger log = LoggerFactory.getLogger(DocumentLoaderAgent.class);

    private final DocumentLoader documentLoader;

    public DocumentLoaderAgent(DocumentLoader documentLoader) {
        this.documentLoader = documentLoader;
    }

    @Action
    @AchievesGoal(description = "Load a PDF document and produce page contents")
    public LoadedDocument loadDocument(DocumentRequest request) {
        log.info("Loading document: {}", request.pdfPath());

        try {
            List<PageContent> pages = documentLoader.loadDocument(request.pdfPath());

            long pagesWithText = pages.stream()
                .filter(p -> p.rawText() != null && !p.rawText().isBlank())
                .count();
            long pagesWithTables = pages.stream()
                .filter(p -> !p.tables().isEmpty())
                .count();

            log.info("Loaded {} pages ({} with text, {} with table regions)",
                pages.size(), pagesWithText, pagesWithTables);

            return new LoadedDocument(request.pdfPath(), pages.size(), pages);
        } catch (DocumentLoader.DocumentLoadException e) {
            log.error("Failed to load document: {}", e.getMessage());
            throw new PipelineException("document-loader", e);
        }
    }
}
