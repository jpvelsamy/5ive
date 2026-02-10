package com.fiveive.agent.v3.domain;

import com.fiveive.domain.DocumentGraph;

import java.util.List;
import java.util.Map;

/**
 * Wraps the pipeline output with quality metadata and per-stage reports.
 *
 * @param documentGraph      The final document graph
 * @param qualityWarnings    Warnings from stages that degraded gracefully
 * @param stageReports       Per-stage execution reports
 * @param hadPartialFailures True if any non-fatal stage failed and used fallback
 */
public record PipelineResult(
    DocumentGraph documentGraph,
    List<String> qualityWarnings,
    Map<String, StageReport> stageReports,
    boolean hadPartialFailures
) {
    /**
     * Execution report for a single pipeline stage.
     *
     * @param stageName         Human-readable stage name
     * @param durationMs        Execution time in milliseconds
     * @param succeeded         Whether the stage completed without fallback
     * @param qualityAssessment Brief quality summary
     */
    public record StageReport(
        String stageName,
        long durationMs,
        boolean succeeded,
        String qualityAssessment
    ) {}
}
