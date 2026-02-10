package com.fiveive.agent.v3.agents;

import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.annotation.Agent;
import com.fiveive.agent.v3.domain.GraphBuildInputs;
import com.fiveive.domain.DocumentGraph;
import com.fiveive.graph.FeedbackLoop;
import com.fiveive.graph.GraphBuilder;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.Map;

/**
 * Agent responsible for assembling all extraction results into the final document graph.
 * Wraps {@link GraphBuilder} and {@link FeedbackLoop}.
 */
@Agent(
    name = "graph-builder",
    description = "Assembles all extraction results into a JSON document graph with quality validation"
)
@Component
public class GraphBuilderAgent {

    private static final Logger log = LoggerFactory.getLogger(GraphBuilderAgent.class);

    private final GraphBuilder graphBuilder;
    private final FeedbackLoop feedbackLoop;

    public GraphBuilderAgent(GraphBuilder graphBuilder, FeedbackLoop feedbackLoop) {
        this.graphBuilder = graphBuilder;
        this.feedbackLoop = feedbackLoop;
    }

    @Action
    @AchievesGoal(description = "Build the final DocumentGraph from all pipeline results")
    public DocumentGraph buildDocumentGraph(GraphBuildInputs inputs) {
        log.info("Building document graph with quality validation");

        // Use consolidated metadata if available, else extracted
        Map<String, String> finalMetadata =
            inputs.consolidatedKeyValues().consolidatedMetadata() != null
                ? inputs.consolidatedKeyValues().consolidatedMetadata()
                : inputs.extractedKeyValues().globalMetadata();

        DocumentGraph initialGraph = graphBuilder.buildGraph(
            inputs.loadedDocument().pdfPath(),
            inputs.loadedDocument().pages(),
            inputs.extractedTables().tablesByPage(),
            inputs.extractedKeyValues().pairsByPage(),
            inputs.classifiedPages().classifications(),
            finalMetadata);

        DocumentGraph refinedGraph = feedbackLoop.refine(initialGraph);
        String finalJson = graphBuilder.toJson(refinedGraph);

        log.info("Built graph: {} pages, {} global KV pairs, JSON length {}",
            refinedGraph.totalPages(), refinedGraph.globalKeyValues().size(),
            finalJson.length());

        return new DocumentGraph(
            refinedGraph.documentPath(),
            refinedGraph.totalPages(),
            refinedGraph.pages(),
            refinedGraph.globalKeyValues(),
            finalJson);
    }
}
