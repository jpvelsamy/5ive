package com.fiveive.shell;

import com.fiveive.agent.v2.DocumentProcessorAgentV2;
import com.fiveive.domain.DocumentGraph;
import com.fiveive.domain.DocumentGraph.PageExtraction;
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

    private final DocumentProcessorAgentV2 agent;

    public DocumentProcessorCommandsV2(DocumentProcessorAgentV2 agent) {
        this.agent = agent;
    }

    @ShellMethod(value = "Process a PDF document using V2 SOLID agent", key = "process-v2")
    public String processDocument(
            @ShellOption(help = "Path to the PDF file") String pdfPath,
            @ShellOption(help = "Output JSON file path", defaultValue = "") String outputPath) {

        File pdfFile = new File(pdfPath);
        if (!pdfFile.exists()) {
            return "Error: PDF file not found: " + pdfPath;
        }

        try {
            System.out.println("Processing document with V2 agent: " + pdfPath);
            System.out.println("This may take a while for large documents...\n");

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
            return "Error processing document: " + e.getMessage();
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
