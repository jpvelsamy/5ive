package com.fiveive.shell;

import com.fiveive.agent.v3.domain.PipelineResult;
import com.fiveive.agent.v3.orchestrator.DocumentPipelineOrchestrator;
import com.fiveive.domain.DocumentGraph;
import com.fiveive.domain.DocumentGraph.PageExtraction;
import com.fiveive.logging.ConversationLogger;
import com.fiveive.vlm.adapter.ClaudeVlmAdapter;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.shell.standard.ShellComponent;
import org.springframework.shell.standard.ShellMethod;
import org.springframework.shell.standard.ShellOption;

import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.stream.Collectors;

/**
 * Shell commands for the V3 multi-agent document processing pipeline.
 */
@ShellComponent
public class DocumentProcessorCommandsV3 {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessorCommandsV3.class);

    private final DocumentPipelineOrchestrator orchestrator;
    private final ClaudeVlmAdapter vlmAdapter;

    public DocumentProcessorCommandsV3(DocumentPipelineOrchestrator orchestrator,
                                        ClaudeVlmAdapter vlmAdapter) {
        this.orchestrator = orchestrator;
        this.vlmAdapter = vlmAdapter;
    }

    @ShellMethod(value = "Process a PDF document using V3 multi-agent pipeline", key = "process-v3")
    public String processDocument(
            @ShellOption(value = {"--path", "-p"}, help = "Path to the PDF file") String pdfPath,
            @ShellOption(value = {"--output", "-o"}, help = "Output JSON file path", defaultValue = "") String outputPath,
            @ShellOption(value = {"--api-key", "-k"},
                help = "Anthropic API key (overrides env var for this invocation)",
                defaultValue = ShellOption.NULL) String apiKey) {

        if (apiKey != null && !apiKey.isBlank()) {
            log.info("Using provided API key for this invocation");
            vlmAdapter.updateApiKey(apiKey);
        }

        File pdfFile = new File(pdfPath);
        if (!pdfFile.exists()) {
            return "Error: PDF file not found: " + pdfPath;
        }

        // Determine output directory for session log file
        String logDir;
        if (!outputPath.isEmpty()) {
            logDir = new File(outputPath).getAbsoluteFile().getParent();
        } else {
            logDir = pdfFile.getAbsoluteFile().getParent();
        }

        // Start session log file before pipeline runs
        String sessionId = ConversationLogger.startSession(pdfPath);
        String logFilePath = ConversationLogger.startSessionLogFile(logDir, sessionId);

        try {
            log.info("Starting V3 multi-agent pipeline for: {}", pdfPath);

            PipelineResult result = orchestrator.processDocument(pdfPath);
            DocumentGraph graph = result.documentGraph();

            StringBuilder output = new StringBuilder();
            output.append("=== Document Processing Complete (V3 Multi-Agent) ===\n\n");
            output.append(String.format("Document: %s\n", graph.documentPath()));
            output.append(String.format("Total Pages: %d\n", graph.totalPages()));
            output.append(String.format("Partial Failures: %s\n\n", result.hadPartialFailures()));

            // Stage reports
            output.append("--- Pipeline Stages ---\n");
            for (var entry : result.stageReports().entrySet()) {
                var report = entry.getValue();
                output.append(String.format("  [%s] %s — %s (%dms)\n",
                    report.succeeded() ? "OK" : "WARN",
                    report.stageName(),
                    report.qualityAssessment(),
                    report.durationMs()));
            }

            // Quality warnings
            if (!result.qualityWarnings().isEmpty()) {
                output.append("\n--- Quality Warnings ---\n");
                for (String warning : result.qualityWarnings()) {
                    output.append("  ! ").append(warning).append("\n");
                }
            }

            // Global metadata
            output.append("\n--- Global Metadata ---\n");
            if (graph.globalKeyValues().isEmpty()) {
                output.append("  (none extracted)\n");
            } else {
                graph.globalKeyValues().forEach((key, value) ->
                    output.append(String.format("  %s: %s\n", key, value)));
            }

            // Page summary
            output.append("\n--- Page Summary ---\n");
            for (PageExtraction page : graph.pages()) {
                output.append(String.format("Page %2d [%-11s]: %d tables, %d key-value pairs\n",
                    page.pageNumber(),
                    page.classification(),
                    page.tables().size(),
                    page.keyValuePairs().pairs().size()));
            }

            // Classification summary
            output.append("\n--- Classification Summary ---\n");
            var summary = graph.pages().stream()
                .collect(Collectors.groupingBy(
                    PageExtraction::classification,
                    Collectors.counting()));
            summary.forEach((c, count) ->
                output.append(String.format("  %s: %d pages\n", c, count)));

            // Save JSON
            if (!outputPath.isEmpty()) {
                try (FileWriter writer = new FileWriter(outputPath)) {
                    writer.write(graph.jsonRepresentation());
                    output.append(String.format("\nJSON saved to: %s\n", outputPath));
                } catch (IOException e) {
                    output.append(String.format("\nFailed to save JSON: %s\n", e.getMessage()));
                }
            }

            // Stop session log file and include path in output
            String savedLogPath = ConversationLogger.stopSessionLogFile();
            ConversationLogger.endSession();
            if (savedLogPath != null) {
                output.append(String.format("Session log saved to: %s\n", savedLogPath));
            }

            return output.toString();

        } catch (Exception e) {
            log.error("V3 pipeline failed: {}", e.getMessage(), e);
            ConversationLogger.stopSessionLogFile();
            ConversationLogger.endSession();
            return "Error processing document: " + e.getMessage();
        }
    }
}
