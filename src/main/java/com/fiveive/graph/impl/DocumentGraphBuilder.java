package com.fiveive.graph.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fiveive.domain.*;
import com.fiveive.domain.DocumentGraph.PageClassification;
import com.fiveive.domain.DocumentGraph.PageExtraction;
import com.fiveive.graph.GraphBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;

/**
 * Document graph builder implementation.
 * Implements GraphBuilder following Single Responsibility Principle.
 */
@Component
public class DocumentGraphBuilder implements GraphBuilder {

    private static final Logger log = LoggerFactory.getLogger(DocumentGraphBuilder.class);

    private final ObjectMapper objectMapper;

    public DocumentGraphBuilder() {
        this.objectMapper = new ObjectMapper();
        this.objectMapper.enable(SerializationFeature.INDENT_OUTPUT);
    }

    @Override
    public DocumentGraph buildGraph(
            String pdfPath,
            List<PageContent> pages,
            Map<Integer, List<ExtractedTable>> tablesByPage,
            List<ExtractedKeyValuePairs> keyValuesByPage,
            Map<Integer, PageClassification> classifications,
            Map<String, String> globalMetadata) {

        log.info("Building the final document graph for {} pages", pages.size());

        // Build page extractions
        List<PageExtraction> pageExtractions = new ArrayList<>();

        for (PageContent page : pages) {
            int pageNum = page.pageNumber();

            List<ExtractedTable> pageTables = tablesByPage.getOrDefault(
                pageNum, Collections.emptyList());

            ExtractedKeyValuePairs pageKv = findKeyValuePairsForPage(
                keyValuesByPage, pageNum);

            PageClassification classification = classifications.getOrDefault(
                pageNum, PageClassification.MIXED);

            pageExtractions.add(new PageExtraction(
                pageNum,
                pageTables,
                pageKv,
                classification
            ));
        }

        // Build initial graph
        DocumentGraph graph = new DocumentGraph(
            pdfPath,
            pages.size(),
            pageExtractions,
            globalMetadata != null ? globalMetadata : Collections.emptyMap(),
            ""  // JSON will be set later
        );

        // Generate JSON representation
        String json = toJson(graph);

        // Return graph with JSON
        return new DocumentGraph(
            graph.documentPath(),
            graph.totalPages(),
            graph.pages(),
            graph.globalKeyValues(),
            json
        );
    }

    @Override
    public String toJson(DocumentGraph graph) {
        try {
            // Create a version without the jsonRepresentation to avoid circular reference
            Map<String, Object> jsonMap = new LinkedHashMap<>();
            jsonMap.put("documentPath", graph.documentPath());
            jsonMap.put("totalPages", graph.totalPages());
            jsonMap.put("globalKeyValues", graph.globalKeyValues());
            jsonMap.put("pages", buildPagesJson(graph.pages()));

            return objectMapper.writeValueAsString(jsonMap);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize graph to JSON: {}", e.getMessage());
            return "{}";
        }
    }

    private List<Map<String, Object>> buildPagesJson(List<PageExtraction> pages) {
        List<Map<String, Object>> pagesJson = new ArrayList<>();

        for (PageExtraction page : pages) {
            Map<String, Object> pageJson = new LinkedHashMap<>();
            pageJson.put("pageNumber", page.pageNumber());
            pageJson.put("classification", page.classification().name());
            pageJson.put("tables", buildTablesJson(page.tables()));
            pageJson.put("keyValuePairs", buildKeyValuePairsJson(page.keyValuePairs()));
            pagesJson.add(pageJson);
        }

        return pagesJson;
    }

    private List<Map<String, Object>> buildTablesJson(List<ExtractedTable> tables) {
        List<Map<String, Object>> tablesJson = new ArrayList<>();

        for (ExtractedTable table : tables) {
            Map<String, Object> tableJson = new LinkedHashMap<>();
            tableJson.put("tableIndex", table.tableIndex());
            tableJson.put("isSingleRow", table.isSingleRow());

            if (!table.headers().isEmpty()) {
                tableJson.put("headers", table.headers());
            }

            tableJson.put("rowCount", table.rows().size());

            // For single-row tables, include as key-value pairs
            if (table.isSingleRow()) {
                tableJson.put("asKeyValuePairs", table.toKeyValueMap());
            } else if (!table.rows().isEmpty()) {
                // Include first few rows for multi-row tables
                int maxRows = Math.min(5, table.rows().size());
                tableJson.put("sampleRows", table.rows().subList(0, maxRows));
            }

            tablesJson.add(tableJson);
        }

        return tablesJson;
    }

    private Map<String, Object> buildKeyValuePairsJson(ExtractedKeyValuePairs kvPairs) {
        Map<String, Object> kvJson = new LinkedHashMap<>();

        if (kvPairs != null) {
            if (kvPairs.pairs() != null && !kvPairs.pairs().isEmpty()) {
                kvJson.put("pairs", kvPairs.pairs());
            }

            if (kvPairs.formFields() != null && !kvPairs.formFields().isEmpty()) {
                List<Map<String, String>> formFieldsJson = new ArrayList<>();
                for (ExtractedKeyValuePairs.FormField field : kvPairs.formFields()) {
                    Map<String, String> fieldJson = new LinkedHashMap<>();
                    fieldJson.put("label", field.label());
                    fieldJson.put("value", field.value());
                    fieldJson.put("fieldType", field.fieldType());
                    formFieldsJson.add(fieldJson);
                }
                kvJson.put("formFields", formFieldsJson);
            }

            if (kvPairs.paragraphSummaries() != null && !kvPairs.paragraphSummaries().isEmpty()) {
                kvJson.put("paragraphSummaries", kvPairs.paragraphSummaries());
            }
        }

        return kvJson;
    }

    private ExtractedKeyValuePairs findKeyValuePairsForPage(
            List<ExtractedKeyValuePairs> allPairs, int pageNumber) {

        if (allPairs == null) {
            return emptyKeyValuePairs(pageNumber);
        }

        return allPairs.stream()
            .filter(p -> p.pageNumber() == pageNumber)
            .findFirst()
            .orElse(emptyKeyValuePairs(pageNumber));
    }

    private ExtractedKeyValuePairs emptyKeyValuePairs(int pageNumber) {
        return new ExtractedKeyValuePairs(
            pageNumber,
            Collections.emptyMap(),
            Collections.emptyList(),
            Collections.emptyList()
        );
    }
}
