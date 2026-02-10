package com.fiveive.shell;

import com.fiveive.agent.v2.DocumentProcessorAgentV2;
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

/**
 * Shell commands for the SOLID-compliant V2 document processor.
 */
@ShellComponent
public class DocumentProcessorCommandsV2 {

    private static final Logger log = LoggerFactory.getLogger(DocumentProcessorCommandsV2.class);

    private final DocumentProcessorAgentV2 agent;
    private final ClaudeVlmAdapter vlmAdapter;

    public DocumentProcessorCommandsV2(DocumentProcessorAgentV2 agent, ClaudeVlmAdapter vlmAdapter) {
        this.agent = agent;
        this.vlmAdapter = vlmAdapter;
    }

    @ShellMethod(value = "Process a PDF document using V2 SOLID agent", key = "process-v2")
    public String processDocument(
            @ShellOption(value = {"--path", "-p"}, help = "Path to the PDF file") String pdfPath,
            @ShellOption(value = {"--output", "-o"}, help = "Output JSON file path", defaultValue = "") String outputPath,
            @ShellOption(value = {"--api-key", "-k"},
                help = "Anthropic API key (overrides env var for this invocation)",
                defaultValue = ShellOption.NULL) String apiKey) {

        // Apply runtime API key override before anything else (persists for session)
        if (apiKey != null && !apiKey.isBlank()) {
            log.info("Using provided API key for this invocation");
            vlmAdapter.updateApiKey(apiKey);
        }

        File pdfFile = new File(pdfPath);
        if (!pdfFile.exists()) {
            return "Error: PDF file not found: " + pdfPath;
        }

        String sessionId = ConversationLogger.startSession(pdfPath);
        try {
            log.info("Starting document processing pipeline for: {}", pdfPath);

            // Process the document
            DocumentGraph result = agent.processDocument(pdfPath);

            // Build output
            StringBuilder output = new StringBuilder();
            output.append("=== Document Processing Complete (V2 Agent) ===\n\n");
            output.append(String.format("Document: %s\n", result.documentPath()));
            output.append(String.format("Total Pages: %d\n\n", result.totalPages()));

            output.append("--- Global Metadata ---\n");
            if (result.globalKeyValues().isEmpty()) {
                output.append("  (none extracted)\n");
            } else {
                result.globalKeyValues().forEach((key, value) ->
                    output.append(String.format("  %s: %s\n", key, value)));
            }

            output.append("\n--- Page Summary ---\n");
            for (PageExtraction page : result.pages()) {
                output.append(String.format("Page %2d [%-11s]: %d tables, %d key-value pairs\n",
                    page.pageNumber(),
                    page.classification(),
                    page.tables().size(),
                    page.keyValuePairs().pairs().size()));
            }

            // Classification summary
            output.append("\n--- Classification Summary ---\n");
            java.util.Map<DocumentGraph.PageClassification, Long> summary =
                result.pages().stream()
                    .collect(java.util.stream.Collectors.groupingBy(
                        PageExtraction::classification,
                        java.util.stream.Collectors.counting()));
            summary.forEach((c, count) ->
                output.append(String.format("  %s: %d pages\n", c, count)));

            // Save JSON if output path specified
            if (!outputPath.isEmpty()) {
                try (FileWriter writer = new FileWriter(outputPath)) {
                    writer.write(result.jsonRepresentation());
                    output.append(String.format("\nJSON saved to: %s\n", outputPath));
                } catch (IOException e) {
                    output.append(String.format("\nFailed to save JSON: %s\n", e.getMessage()));
                }
            }

            return output.toString();

        } catch (Exception e) {
            log.error("Pipeline failed: {}", e.getMessage(), e);
            return "Error processing document: " + e.getMessage();
        } finally {
            ConversationLogger.endSession();
        }
    }

    @ShellMethod(value = "Show the JSON graph for a document", key = "show-json")
    public String showJson(
            @ShellOption(help = "Path to the PDF file") String pdfPath,
            @ShellOption(help = "Max characters to show", defaultValue = "2000") int maxChars) {

        File pdfFile = new File(pdfPath);
        if (!pdfFile.exists()) {
            return "Error: PDF file not found: " + pdfPath;
        }

        try {
            DocumentGraph result = agent.processDocument(pdfPath);
            String json = result.jsonRepresentation();

            if (json.length() > maxChars) {
                return json.substring(0, maxChars) + "\n\n... (truncated, " +
                    (json.length() - maxChars) + " more characters)";
            }

            return json;

        } catch (Exception e) {
            return "Error: " + e.getMessage();
        }
    }
}
