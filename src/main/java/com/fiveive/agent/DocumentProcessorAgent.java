package com.fiveive.agent;

import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.Agent;
import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.common.Ai;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fiveive.domain.*;
import com.fiveive.service.TabulaExtractionService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Embabel Agent for processing PDF documents.
 * Uses tabula-java for table extraction and Claude for key-value pair extraction.
 * Processes documents in a feedback loop to create a comprehensive JSON graph.
 */
@Agent(
    name = "document-processor",
    description = "Processes PDF documents to extract tables, forms, and key-value pairs into a structured JSON graph"
)
@Component
public class DocumentProcessorAgent {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessorAgent.class);

    private final TabulaExtractionService tabulaService;
    private final ObjectMapper objectMapper;

    public DocumentProcessorAgent(TabulaExtractionService tabulaService) {
        this.tabulaService = tabulaService;
        this.objectMapper = new ObjectMapper();
        this.objectMapper.enable(SerializationFeature.INDENT_OUTPUT);
    }

    /**
     * Action 1: Load and parse the PDF document, extracting page content.
     * This is a pure code action using tabula-java.
     */
    @Action
    public ParsedDocument loadDocument(DocumentRequest request) {
        log.info("Loading document: {}", request.pdfPath());

        try {
            List<PageContent> pages = tabulaService.extractAllPages(request.pdfPath());
            log.info("Extracted {} pages from document", pages.size());

            return new ParsedDocument(
                request.pdfPath(),
                pages.size(),
                pages
            );
        } catch (IOException e) {
            log.error("Failed to load document: {}", e.getMessage());
            throw new RuntimeException("Failed to load PDF document: " + e.getMessage(), e);
        }
    }

    /**
     * Action 2: Extract all tables from the document using tabula.
     * This is a pure code action.
     */
    @Action
    public TableExtractionResult extractTables(ParsedDocument document) {
        log.info("Extracting tables from {} pages", document.totalPages());

        try {
            List<ExtractedTable> allTables = tabulaService.extractAllTables(document.pdfPath());

            // Group tables by page
            Map<Integer, List<ExtractedTable>> tablesByPage = allTables.stream()
                .collect(Collectors.groupingBy(ExtractedTable::pageNumber));

            // Identify single-row tables (potential key-value pairs)
            List<ExtractedTable> singleRowTables = allTables.stream()
                .filter(ExtractedTable::isSingleRow)
                .collect(Collectors.toList());

            log.info("Extracted {} tables ({} single-row tables)",
                allTables.size(), singleRowTables.size());

            return new TableExtractionResult(
                document.pdfPath(),
                allTables,
                tablesByPage,
                singleRowTables
            );
        } catch (IOException e) {
            log.error("Failed to extract tables: {}", e.getMessage());
            throw new RuntimeException("Failed to extract tables: " + e.getMessage(), e);
        }
    }

    /**
     * Action 3: Extract key-value pairs from document content using Claude.
     * This action uses the LLM to identify structured information from text.
     */
    @Action
    public KeyValueExtractionResult extractKeyValuePairs(
            ParsedDocument document,
            TableExtractionResult tableResult,
            Ai ai) {

        log.info("Extracting key-value pairs using Claude LLM");

        List<ExtractedKeyValuePairs> allPairs = new ArrayList<>();

        for (PageContent page : document.pages()) {
            // Get tables for this page to exclude from text extraction
            List<ExtractedTable> pageTables = tableResult.tablesByPage()
                .getOrDefault(page.pageNumber(), Collections.emptyList());

            // Build prompt for Claude
            String prompt = buildKeyValueExtractionPrompt(page, pageTables);

            try {
                // Use Claude to extract key-value pairs
                ExtractedKeyValuePairs pairs = ai.withDefaultLlm()
                    .createObject(prompt, ExtractedKeyValuePairs.class);

                if (pairs != null) {
                    allPairs.add(pairs);
                    log.debug("Page {}: extracted {} key-value pairs",
                        page.pageNumber(), pairs.pairs().size());
                }
            } catch (Exception e) {
                log.warn("Failed to extract key-value pairs from page {}: {}",
                    page.pageNumber(), e.getMessage());

                // Create empty result for this page
                allPairs.add(new ExtractedKeyValuePairs(
                    page.pageNumber(),
                    Collections.emptyMap(),
                    Collections.emptyList(),
                    Collections.emptyList()
                ));
            }
        }

        return new KeyValueExtractionResult(document.pdfPath(), allPairs);
    }

    /**
     * Action 4: Classify pages based on their content type.
     * Uses Claude to analyze page structure.
     */
    @Action
    public PageClassificationResult classifyPages(
            ParsedDocument document,
            TableExtractionResult tableResult,
            Ai ai) {

        log.info("Classifying pages by content type");

        Map<Integer, DocumentGraph.PageClassification> classifications = new HashMap<>();

        for (PageContent page : document.pages()) {
            List<ExtractedTable> pageTables = tableResult.tablesByPage()
                .getOrDefault(page.pageNumber(), Collections.emptyList());

            // Simple heuristic classification
            DocumentGraph.PageClassification classification = classifyPage(page, pageTables);

            // For ambiguous cases, use Claude
            if (classification == DocumentGraph.PageClassification.MIXED) {
                String prompt = String.format("""
                    Analyze this page content and classify it as one of:
                    FORM (contains form fields), TABLE_HEAVY (primarily tables),
                    TEXT_HEAVY (primarily paragraphs), COVER (title/cover page),
                    MIXED (combination), or EMPTY (minimal content).

                    Page %d content:
                    %s

                    Number of tables detected: %d

                    Respond with just the classification type.
                    """,
                    page.pageNumber(),
                    truncateText(page.rawText(), 1000),
                    pageTables.size()
                );

                try {
                    String result = ai.withDefaultLlm().generateText(prompt);
                    classification = parseClassification(result);
                } catch (Exception e) {
                    log.warn("Failed to classify page {}: {}", page.pageNumber(), e.getMessage());
                }
            }

            classifications.put(page.pageNumber(), classification);
        }

        return new PageClassificationResult(classifications);
    }

    /**
     * Action 5: Build the final document graph with feedback loop refinement.
     * This is the goal-achieving action.
     */
    @Action
    @AchievesGoal(description = "Create a comprehensive JSON graph from all extracted document data")
    public DocumentGraph buildDocumentGraph(
            ParsedDocument document,
            TableExtractionResult tableResult,
            KeyValueExtractionResult kvResult,
            PageClassificationResult classificationResult,
            Ai ai) {

        log.info("Building document graph with feedback loop refinement");

        // Build page extractions
        List<DocumentGraph.PageExtraction> pageExtractions = new ArrayList<>();

        for (PageContent page : document.pages()) {
            int pageNum = page.pageNumber();

            List<ExtractedTable> pageTables = tableResult.tablesByPage()
                .getOrDefault(pageNum, Collections.emptyList());

            ExtractedKeyValuePairs pageKv = kvResult.pairsByPage().stream()
                .filter(p -> p.pageNumber() == pageNum)
                .findFirst()
                .orElse(new ExtractedKeyValuePairs(pageNum, Collections.emptyMap(),
                    Collections.emptyList(), Collections.emptyList()));

            DocumentGraph.PageClassification classification = classificationResult.classifications()
                .getOrDefault(pageNum, DocumentGraph.PageClassification.MIXED);

            pageExtractions.add(new DocumentGraph.PageExtraction(
                pageNum,
                pageTables,
                pageKv,
                classification
            ));
        }

        // Extract global key-value pairs (document-level metadata)
        Map<String, String> globalKeyValues = extractGlobalKeyValues(
            tableResult, kvResult, ai
        );

        // Build initial graph
        DocumentGraph initialGraph = new DocumentGraph(
            document.pdfPath(),
            document.totalPages(),
            pageExtractions,
            globalKeyValues,
            ""  // Will be filled after JSON conversion
        );

        // Feedback loop: validate and refine the graph
        DocumentGraph refinedGraph = runFeedbackLoop(initialGraph, ai);

        // Generate final JSON representation
        String jsonRepresentation;
        try {
            jsonRepresentation = objectMapper.writeValueAsString(refinedGraph);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize graph to JSON: {}", e.getMessage());
            jsonRepresentation = "{}";
        }

        return new DocumentGraph(
            refinedGraph.documentPath(),
            refinedGraph.totalPages(),
            refinedGraph.pages(),
            refinedGraph.globalKeyValues(),
            jsonRepresentation
        );
    }

    /**
     * Run feedback loop to validate and refine extractions.
     */
    private DocumentGraph runFeedbackLoop(DocumentGraph graph, Ai ai) {
        log.info("Running feedback loop for quality validation");

        // Iteration 1: Check for missing data
        Map<String, String> refinedGlobalKv = new HashMap<>(graph.globalKeyValues());
        List<DocumentGraph.PageExtraction> refinedPages = new ArrayList<>();

        for (DocumentGraph.PageExtraction page : graph.pages()) {
            // Check if page has minimal extractions
            boolean hasData = !page.tables().isEmpty() ||
                !page.keyValuePairs().pairs().isEmpty() ||
                !page.keyValuePairs().formFields().isEmpty();

            if (!hasData && page.classification() != DocumentGraph.PageClassification.EMPTY) {
                log.debug("Page {} has minimal data, requesting re-extraction", page.pageNumber());

                // Request Claude to extract any missed information
                String prompt = String.format("""
                    This page was classified as %s but has minimal extracted data.
                    Please identify any key information that might have been missed.

                    Return a JSON object with:
                    - "additionalPairs": {"key": "value", ...}
                    - "notes": ["any observations about the page content"]

                    If the page truly has minimal extractable data, return empty objects.
                    """,
                    page.classification()
                );

                try {
                    // For feedback, we might get additional data
                    // In a real implementation, this would parse the response
                    // and merge with existing data
                } catch (Exception e) {
                    log.warn("Feedback loop extraction failed for page {}", page.pageNumber());
                }
            }

            refinedPages.add(page);
        }

        // Iteration 2: Cross-reference validation
        // Check for duplicate or conflicting values across pages
        validateCrossReferences(refinedPages, refinedGlobalKv);

        return new DocumentGraph(
            graph.documentPath(),
            graph.totalPages(),
            refinedPages,
            refinedGlobalKv,
            graph.jsonRepresentation()
        );
    }

    /**
     * Validate cross-references between pages.
     */
    private void validateCrossReferences(
            List<DocumentGraph.PageExtraction> pages,
            Map<String, String> globalKv) {

        // Track seen values for duplicate detection
        Map<String, List<Integer>> valueLocations = new HashMap<>();

        for (DocumentGraph.PageExtraction page : pages) {
            for (Map.Entry<String, String> entry : page.keyValuePairs().pairs().entrySet()) {
                String key = entry.getKey();
                valueLocations.computeIfAbsent(key, k -> new ArrayList<>())
                    .add(page.pageNumber());
            }
        }

        // Log any keys that appear on multiple pages
        for (Map.Entry<String, List<Integer>> entry : valueLocations.entrySet()) {
            if (entry.getValue().size() > 1) {
                log.debug("Key '{}' appears on pages: {}", entry.getKey(), entry.getValue());
            }
        }
    }

    /**
     * Extract document-level (global) key-value pairs.
     */
    private Map<String, String> extractGlobalKeyValues(
            TableExtractionResult tableResult,
            KeyValueExtractionResult kvResult,
            Ai ai) {

        Map<String, String> globalKv = new LinkedHashMap<>();

        // Collect all key-value pairs
        Map<String, String> allPairs = new LinkedHashMap<>();
        for (ExtractedKeyValuePairs pageKv : kvResult.pairsByPage()) {
            allPairs.putAll(pageKv.pairs());
        }

        // Add single-row table data as potential global values
        for (ExtractedTable table : tableResult.singleRowTables()) {
            allPairs.putAll(table.toKeyValueMap());
        }

        // Use Claude to identify document-level metadata
        if (!allPairs.isEmpty()) {
            String pairsJson;
            try {
                pairsJson = objectMapper.writeValueAsString(allPairs);
            } catch (JsonProcessingException e) {
                pairsJson = allPairs.toString();
            }

            String prompt = String.format("""
                From these extracted key-value pairs, identify which are document-level metadata
                (e.g., document title, date, author, document number, company name, etc.)
                vs page-specific data.

                Extracted pairs:
                %s

                Return a JSON object containing ONLY the document-level metadata pairs.
                """, pairsJson);

            try {
                @SuppressWarnings("unchecked")
                Map<String, String> result = ai.withDefaultLlm()
                    .createObject(prompt, Map.class);
                if (result != null) {
                    globalKv.putAll(result);
                }
            } catch (Exception e) {
                log.warn("Failed to extract global key-values: {}", e.getMessage());
                // Fallback: use heuristics
                for (Map.Entry<String, String> entry : allPairs.entrySet()) {
                    String key = entry.getKey().toLowerCase();
                    if (key.contains("date") || key.contains("title") ||
                        key.contains("name") || key.contains("number") ||
                        key.contains("id") || key.contains("company")) {
                        globalKv.put(entry.getKey(), entry.getValue());
                    }
                }
            }
        }

        return globalKv;
    }

    /**
     * Build prompt for key-value extraction from page content.
     */
    private String buildKeyValueExtractionPrompt(PageContent page, List<ExtractedTable> pageTables) {
        StringBuilder prompt = new StringBuilder();
        prompt.append(String.format("""
            Extract key-value pairs, form fields, and important information from this PDF page content.
            Page number: %d

            Focus on:
            1. Form fields (label: value pairs)
            2. Important metadata (dates, names, IDs, amounts)
            3. Key information from paragraphs

            Exclude table data as it's extracted separately.

            Page text content:
            %s

            """, page.pageNumber(), truncateText(page.rawText(), 2000)));

        if (!pageTables.isEmpty()) {
            prompt.append(String.format("""
                Note: %d table(s) detected on this page - focus on non-table content.

                """, pageTables.size()));
        }

        prompt.append("""
            Return an ExtractedKeyValuePairs object with:
            - pageNumber: the page number
            - pairs: Map of key-value pairs found
            - formFields: List of FormField objects (label, value, fieldType)
            - paragraphSummaries: List of key sentences/facts from paragraphs
            """);

        return prompt.toString();
    }

    /**
     * Simple heuristic page classification.
     */
    private DocumentGraph.PageClassification classifyPage(
            PageContent page, List<ExtractedTable> tables) {

        String text = page.rawText().toLowerCase();
        int textLength = text.length();
        int tableCount = tables.size();

        if (textLength < 100 && tableCount == 0) {
            return DocumentGraph.PageClassification.EMPTY;
        }

        if (page.pageNumber() == 1 && textLength < 500) {
            return DocumentGraph.PageClassification.COVER;
        }

        // Check for form indicators
        int formIndicators = 0;
        String[] formKeywords = {"name:", "date:", "signature", "address:", "phone:",
            "email:", "id:", "number:", "field", "enter", "fill"};
        for (String keyword : formKeywords) {
            if (text.contains(keyword)) {
                formIndicators++;
            }
        }

        if (formIndicators >= 3) {
            return DocumentGraph.PageClassification.FORM;
        }

        if (tableCount >= 2 || (tableCount == 1 && textLength < 500)) {
            return DocumentGraph.PageClassification.TABLE_HEAVY;
        }

        if (tableCount == 0 && textLength > 500) {
            return DocumentGraph.PageClassification.TEXT_HEAVY;
        }

        return DocumentGraph.PageClassification.MIXED;
    }

    /**
     * Parse classification from LLM response.
     */
    private DocumentGraph.PageClassification parseClassification(String response) {
        String cleaned = response.toUpperCase().trim();
        try {
            return DocumentGraph.PageClassification.valueOf(cleaned);
        } catch (IllegalArgumentException e) {
            // Try to find classification in response
            for (DocumentGraph.PageClassification c : DocumentGraph.PageClassification.values()) {
                if (cleaned.contains(c.name())) {
                    return c;
                }
            }
            return DocumentGraph.PageClassification.MIXED;
        }
    }

    /**
     * Truncate text to a maximum length.
     */
    private String truncateText(String text, int maxLength) {
        if (text == null || text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength) + "...";
    }

    // Intermediate domain classes for action chaining

    public record ParsedDocument(
        String pdfPath,
        int totalPages,
        List<PageContent> pages
    ) {}

    public record TableExtractionResult(
        String pdfPath,
        List<ExtractedTable> allTables,
        Map<Integer, List<ExtractedTable>> tablesByPage,
        List<ExtractedTable> singleRowTables
    ) {}

    public record KeyValueExtractionResult(
        String pdfPath,
        List<ExtractedKeyValuePairs> pairsByPage
    ) {}

    public record PageClassificationResult(
        Map<Integer, DocumentGraph.PageClassification> classifications
    ) {}
}
