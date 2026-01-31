package com.fiveive.graph;

import com.fiveive.domain.*;
import com.fiveive.domain.DocumentGraph.PageClassification;

import java.util.List;
import java.util.Map;

/**
 * Interface for building the final document graph.
 * Single Responsibility: Assembling extracted data into a coherent graph structure.
 */
public interface GraphBuilder {

    /**
     * Build a document graph from all extracted components.
     *
     * @param pdfPath Original PDF path
     * @param pages List of page contents
     * @param tablesByPage Tables grouped by page
     * @param keyValuesByPage Key-value pairs by page
     * @param classifications Page classifications
     * @param globalMetadata Document-level metadata
     * @return The assembled document graph
     */
    DocumentGraph buildGraph(
        String pdfPath,
        List<PageContent> pages,
        Map<Integer, List<ExtractedTable>> tablesByPage,
        List<ExtractedKeyValuePairs> keyValuesByPage,
        Map<Integer, PageClassification> classifications,
        Map<String, String> globalMetadata
    );

    /**
     * Convert the graph to JSON representation.
     *
     * @param graph The document graph
     * @return JSON string representation
     */
    String toJson(DocumentGraph graph);
}
