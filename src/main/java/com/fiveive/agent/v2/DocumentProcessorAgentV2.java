package com.fiveive.agent.v2;

import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.annotation.Agent;
import com.fiveive.classification.PageClassifier;
import com.fiveive.curation.model.ConsolidatedDocument;
import com.fiveive.curation.service.KeyConsolidationService;
import com.fiveive.domain.*;
import com.fiveive.domain.DocumentGraph.PageClassification;
import com.fiveive.extraction.DocumentLoader;
import com.fiveive.extraction.KeyValueExtractor;
import com.fiveive.extraction.TableExtractor;
import com.fiveive.graph.FeedbackLoop;
import com.fiveive.graph.GraphBuilder;
import com.fiveive.logging.ConversationLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Refactored Document Processor Agent following SOLID principles.
 *
 * <p>This agent orchestrates document processing by delegating to specialized components:
 * <ul>
 *   <li>{@link DocumentLoader} - Loads and parses PDF documents</li>
 *   <li>{@link TableExtractor} - Extracts tables using Tabula</li>
 *   <li>{@link KeyValueExtractor} - Extracts key-value pairs using LLM</li>
 *   <li>{@link PageClassifier} - Classifies pages by content type</li>
 *   <li>{@link GraphBuilder} - Builds the final document graph</li>
 *   <li>{@link FeedbackLoop} - Validates and refines extractions</li>
 * </ul>
 *
 * <p>SOLID Principles Applied:
 * <ul>
 *   <li><b>S</b>ingle Responsibility: Each component has one reason to change</li>
 *   <li><b>O</b>pen/Closed: New extractors/classifiers can be added via interfaces</li>
 *   <li><b>L</b>iskov Substitution: All implementations are interchangeable</li>
 *   <li><b>I</b>nterface Segregation: Clients depend only on needed interfaces</li>
 *   <li><b>D</b>ependency Inversion: Agent depends on abstractions, not concretions</li>
 * </ul>
 */
@Agent(
    name = "document-processor-v2",
    description = "SOLID-compliant document processor that extracts tables, forms, and key-value pairs into a JSON graph"
)
@Component
public class DocumentProcessorAgentV2 {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessorAgentV2.class);

    // Dependencies injected via constructor (Dependency Inversion)
    private final DocumentLoader documentLoader;
    private final TableExtractor tableExtractor;
    private final KeyValueExtractor keyValueExtractor;
    private final PageClassifier pageClassifier;
    private final GraphBuilder graphBuilder;
    private final FeedbackLoop feedbackLoop;
    private final KeyConsolidationService keyConsolidationService;

    public DocumentProcessorAgentV2(
            DocumentLoader documentLoader,
            TableExtractor tableExtractor,
            KeyValueExtractor keyValueExtractor,
            PageClassifier pageClassifier,
            GraphBuilder graphBuilder,
            FeedbackLoop feedbackLoop,
            @Nullable KeyConsolidationService keyConsolidationService) {
        this.documentLoader = documentLoader;
        this.tableExtractor = tableExtractor;
        this.keyValueExtractor = keyValueExtractor;
        this.pageClassifier = pageClassifier;
        this.graphBuilder = graphBuilder;
        this.feedbackLoop = feedbackLoop;
        this.keyConsolidationService = keyConsolidationService;
    }

    // ========== Domain Records for Action Chaining ==========

    /**
     * Result of document loading action.
     */
    public record LoadedDocument(
        String pdfPath,
        int totalPages,
        List<PageContent> pages
    ) {}

    /**
     * Result of table extraction action.
     */
    public record ExtractedTablesResult(
        String pdfPath,
        List<ExtractedTable> allTables,
        Map<Integer, List<ExtractedTable>> tablesByPage
    ) {}

    /**
     * Result of key-value extraction action.
     */
    public record ExtractedKeyValuesResult(
        List<ExtractedKeyValuePairs> pairsByPage,
        Map<String, String> globalMetadata
    ) {}

    /**
     * Result of page classification action.
     */
    public record ClassifiedPagesResult(
        Map<Integer, PageClassification> classifications
    ) {}

    /**
     * Result of key consolidation action.
     */
    public record ConsolidatedKeyValuesResult(
        ConsolidatedDocument consolidatedDocument,
        Map<String, String> consolidatedMetadata
    ) {}

    // ========== Agent Actions ==========

    /**
     * Action 1: Load and parse the PDF document.
     * Delegates to DocumentLoader component.
     */
    @Action
    public LoadedDocument loadDocument(DocumentRequest request) {
        log.info("Hey team, loading document: {}", request.pdfPath());

        List<PageContent> pages = documentLoader.loadDocument(request.pdfPath());

        return new LoadedDocument(
            request.pdfPath(),
            pages.size(),
            pages
        );
    }

    /**
     * Action 2: Extract all tables from the document.
     * Delegates to TableExtractor component.
     */
    @Action
    public ExtractedTablesResult extractTables(LoadedDocument document) {
        log.info("My turn — extracting tables from {} pages", document.totalPages());

        List<ExtractedTable> allTables = tableExtractor.extractAllTables(document.pdfPath());

        Map<Integer, List<ExtractedTable>> tablesByPage = allTables.stream()
            .collect(Collectors.groupingBy(ExtractedTable::pageNumber));

        log.info("Found {} tables across the document", allTables.size());

        return new ExtractedTablesResult(
            document.pdfPath(),
            allTables,
            tablesByPage
        );
    }

    /**
     * Action 3: Extract key-value pairs using LLM.
     * Delegates to KeyValueExtractor component.
     * Uses vision-based extraction when VLM service is available.
     */
    @Action
    public ExtractedKeyValuesResult extractKeyValues(
            LoadedDocument document,
            ExtractedTablesResult tablesResult) {

        log.info("Handing off to VLM for visual key-value extraction");

        // Calculate table count by page for context
        Map<Integer, Integer> tableCountByPage = new HashMap<>();
        for (var entry : tablesResult.tablesByPage().entrySet()) {
            tableCountByPage.put(entry.getKey(), entry.getValue().size());
        }

        // Extract key-value pairs using vision-based extraction (with PDF path)
        List<ExtractedKeyValuePairs> pairsByPage = keyValueExtractor.extractFromPdf(
            document.pdfPath(),
            document.pages(),
            tableCountByPage
        );

        // Identify global metadata (create mutable copy)
        Map<String, String> globalMetadata = new HashMap<>(
            keyValueExtractor.identifyGlobalMetadata(pairsByPage)
        );

        // Also add single-row table data as potential global values
        for (ExtractedTable table : tablesResult.allTables()) {
            if (table.isSingleRow()) {
                Map<String, String> kvMap = table.toKeyValueMap();
                globalMetadata.putAll(kvMap);
            }
        }

        return new ExtractedKeyValuesResult(pairsByPage, globalMetadata);
    }

    /**
     * Action 4: Classify pages by content type.
     * Delegates to PageClassifier component.
     */
    @Action
    public ClassifiedPagesResult classifyPages(
            LoadedDocument document,
            ExtractedTablesResult tablesResult) {

        log.info("Now classifying each page by content type");

        // Calculate table count by page
        Map<Integer, Integer> tableCountByPage = new HashMap<>();
        for (var entry : tablesResult.tablesByPage().entrySet()) {
            tableCountByPage.put(entry.getKey(), entry.getValue().size());
        }

        Map<Integer, PageClassification> classifications =
            pageClassifier.classifyAllPages(document.pages(), tableCountByPage);

        return new ClassifiedPagesResult(classifications);
    }

    /**
     * Action 5: Consolidate key-value pairs across pages.
     * Resolves conflicts and produces unified metadata.
     * Delegates to KeyConsolidationService component.
     */
    @Action
    public ConsolidatedKeyValuesResult consolidateKeyValues(
            LoadedDocument document,
            ExtractedKeyValuesResult keyValuesResult) {

        if (keyConsolidationService == null) {
            log.info("Key consolidation skipped — service not available");
            return new ConsolidatedKeyValuesResult(null, keyValuesResult.globalMetadata());
        }

        log.info("Consolidating key-value pairs across {} pages", document.totalPages());

        ConsolidatedDocument consolidated = keyConsolidationService.consolidate(
            document.pdfPath(),
            keyValuesResult.pairsByPage()
        );

        // Extract consolidated metadata as simple key-value map
        Map<String, String> consolidatedMetadata = new HashMap<>();
        consolidated.globalMetadata().forEach((key, value) ->
            consolidatedMetadata.put(key, value.bestValue())
        );

        log.info("Consolidation complete: {} keys, {} unanimous, {} need review",
            consolidated.stats().totalKeys(),
            consolidated.stats().unanimousKeys(),
            consolidated.stats().conflictingKeys());

        return new ConsolidatedKeyValuesResult(consolidated, consolidatedMetadata);
    }

    /**
     * Action 6: Build the final document graph.
     * This is the goal-achieving action.
     * Delegates to GraphBuilder and FeedbackLoop components.
     */
    @Action
    @AchievesGoal(description = "Create a comprehensive JSON graph from extracted document data")
    public DocumentGraph buildDocumentGraph(
            LoadedDocument document,
            ExtractedTablesResult tablesResult,
            ExtractedKeyValuesResult keyValuesResult,
            ClassifiedPagesResult classificationsResult,
            ConsolidatedKeyValuesResult consolidatedResult) {

        log.info("Final step — building the document graph with quality validation");

        // Use consolidated metadata if available, otherwise fall back to extracted metadata
        Map<String, String> finalMetadata = consolidatedResult != null
            ? consolidatedResult.consolidatedMetadata()
            : keyValuesResult.globalMetadata();

        // Build initial graph
        DocumentGraph initialGraph = graphBuilder.buildGraph(
            document.pdfPath(),
            document.pages(),
            tablesResult.tablesByPage(),
            keyValuesResult.pairsByPage(),
            classificationsResult.classifications(),
            finalMetadata
        );

        // Run feedback loop for refinement
        DocumentGraph refinedGraph = feedbackLoop.refine(initialGraph);

        // Regenerate JSON after refinement
        String finalJson = graphBuilder.toJson(refinedGraph);

        return new DocumentGraph(
            refinedGraph.documentPath(),
            refinedGraph.totalPages(),
            refinedGraph.pages(),
            refinedGraph.globalKeyValues(),
            finalJson
        );
    }

    // ========== Convenience Method for Direct Invocation ==========

    /**
     * Process a document through all actions.
     * Convenience method for programmatic invocation without agent framework.
     *
     * @param pdfPath Path to the PDF file
     * @return Complete document graph
     */
    public DocumentGraph processDocument(String pdfPath) {
        DocumentRequest request = new DocumentRequest(pdfPath);
        final int totalSteps = 6;

        // Execute action chain with step tracking
        ConversationLogger.startStep(1, totalSteps, "DocumentLoader");
        LoadedDocument loaded = loadDocument(request);
        ConversationLogger.endStep();

        ConversationLogger.startStep(2, totalSteps, "TableExtractor");
        ExtractedTablesResult tables = extractTables(loaded);
        ConversationLogger.endStep();

        ConversationLogger.startStep(3, totalSteps, "VLM-Extractor");
        ExtractedKeyValuesResult keyValues = extractKeyValues(loaded, tables);
        ConversationLogger.endStep();

        ConversationLogger.startStep(4, totalSteps, "Classifier");
        ClassifiedPagesResult classifications = classifyPages(loaded, tables);
        ConversationLogger.endStep();

        ConversationLogger.startStep(5, totalSteps, "Consolidator");
        ConsolidatedKeyValuesResult consolidated = consolidateKeyValues(loaded, keyValues);
        ConversationLogger.endStep();

        ConversationLogger.startStep(6, totalSteps, "GraphBuilder");
        DocumentGraph result = buildDocumentGraph(loaded, tables, keyValues, classifications, consolidated);
        ConversationLogger.endStep();

        return result;
    }

    /**
     * Process a document and return the consolidated document with full audit trail.
     * Use this when you need access to conflict reports and alternative values.
     *
     * @param pdfPath Path to the PDF file
     * @return Consolidated document with audit trail, or null if consolidation is not available
     */
    public ConsolidatedDocument processAndConsolidate(String pdfPath) {
        DocumentRequest request = new DocumentRequest(pdfPath);
        final int totalSteps = 4;

        ConversationLogger.startStep(1, totalSteps, "DocumentLoader");
        LoadedDocument loaded = loadDocument(request);
        ConversationLogger.endStep();

        ConversationLogger.startStep(2, totalSteps, "TableExtractor");
        ExtractedTablesResult tables = extractTables(loaded);
        ConversationLogger.endStep();

        ConversationLogger.startStep(3, totalSteps, "VLM-Extractor");
        ExtractedKeyValuesResult keyValues = extractKeyValues(loaded, tables);
        ConversationLogger.endStep();

        ConversationLogger.startStep(4, totalSteps, "Consolidator");
        ConsolidatedKeyValuesResult consolidated = consolidateKeyValues(loaded, keyValues);
        ConversationLogger.endStep();

        return consolidated.consolidatedDocument();
    }
}
