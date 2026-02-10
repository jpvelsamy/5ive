package com.fiveive.agent.v3.domain;

/**
 * Exception thrown when the document processing pipeline fails at a specific stage.
 */
public class PipelineException extends RuntimeException {

    private final String failedStage;

    public PipelineException(String failedStage, Throwable cause) {
        super("Pipeline failed at stage: " + failedStage, cause);
        this.failedStage = failedStage;
    }

    public PipelineException(String failedStage, String message, Throwable cause) {
        super("Pipeline failed at stage " + failedStage + ": " + message, cause);
        this.failedStage = failedStage;
    }

    public String getFailedStage() {
        return failedStage;
    }
}
