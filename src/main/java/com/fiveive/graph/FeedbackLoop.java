package com.fiveive.graph;

import com.fiveive.domain.DocumentGraph;

/**
 * Interface for feedback loop processing to validate and refine extractions.
 * Single Responsibility: Quality validation and iterative refinement.
 */
public interface FeedbackLoop {

    /**
     * Run feedback loop to validate and potentially refine the document graph.
     *
     * @param graph The initial document graph
     * @return Refined document graph
     */
    DocumentGraph refine(DocumentGraph graph);

    /**
     * Check if refinement is needed for the given graph.
     *
     * @param graph The document graph to check
     * @return true if refinement would improve the graph
     */
    boolean needsRefinement(DocumentGraph graph);

    /**
     * Configuration for feedback loop behavior.
     */
    record Config(
        int maxIterations,
        double qualityThreshold,
        boolean enableCrossReferenceValidation
    ) {
        public static Config defaults() {
            return new Config(3, 0.8, true);
        }
    }
}
