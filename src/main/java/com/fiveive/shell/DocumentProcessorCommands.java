package com.fiveive.shell;

import com.fiveive.domain.ExtractedTable;
import com.fiveive.service.TabulaExtractionService;
import org.springframework.shell.standard.ShellComponent;
import org.springframework.shell.standard.ShellMethod;
import org.springframework.shell.standard.ShellOption;

import java.io.File;
import java.util.List;

/**
 * Shell commands for document processing operations.
 * Provides CLI access to table extraction and document analysis.
 */
@ShellComponent
public class DocumentProcessorCommands {

    private final TabulaExtractionService tabulaService;

    public DocumentProcessorCommands(TabulaExtractionService tabulaService) {
        this.tabulaService = tabulaService;
    }

    @ShellMethod(value = "Extract tables from a PDF document using tabula", key = "extract-tables")
    public String extractTables(
            @ShellOption(help = "Path to the PDF file") String pdfPath) {

        File pdfFile = new File(pdfPath);
        if (!pdfFile.exists()) {
            return "Error: PDF file not found: " + pdfPath;
        }

        try {
            List<ExtractedTable> tables = tabulaService.extractAllTables(pdfPath);

            StringBuilder output = new StringBuilder();
            output.append(String.format("Extracted %d tables from %s\n\n", tables.size(), pdfPath));

            for (ExtractedTable table : tables) {
                output.append(String.format("--- Table %d on Page %d ---\n",
                    table.tableIndex() + 1, table.pageNumber()));

                if (!table.headers().isEmpty()) {
                    output.append("Headers: ").append(String.join(" | ", table.headers())).append("\n");
                }

                output.append(String.format("Rows: %d (single-row: %s)\n",
                    table.rows().size(), table.isSingleRow()));

                // Show first few rows
                int rowsToShow = Math.min(3, table.rows().size());
                for (int i = 0; i < rowsToShow; i++) {
                    output.append("  ").append(String.join(" | ", table.rows().get(i))).append("\n");
                }
                if (table.rows().size() > 3) {
                    output.append("  ... and ").append(table.rows().size() - 3).append(" more rows\n");
                }
                output.append("\n");
            }

            return output.toString();

        } catch (Exception e) {
            return "Error extracting tables: " + e.getMessage();
        }
    }

    @ShellMethod(value = "Analyze PDF pages and show content summary", key = "analyze-pages")
    public String analyzePages(
            @ShellOption(help = "Path to the PDF file") String pdfPath) {

        File pdfFile = new File(pdfPath);
        if (!pdfFile.exists()) {
            return "Error: PDF file not found: " + pdfPath;
        }

        try {
            var pages = tabulaService.extractAllPages(pdfPath);

            StringBuilder output = new StringBuilder();
            output.append(String.format("Analyzing %d pages from %s\n\n", pages.size(), pdfPath));

            for (var page : pages) {
                int textLength = page.rawText().length();
                int tableCount = page.tables().size();

                String classification = classifyPage(textLength, tableCount, page.pageNumber());

                output.append(String.format("Page %2d: [%s] - %d chars, %d table regions\n",
                    page.pageNumber(), classification, textLength, tableCount));
            }

            return output.toString();

        } catch (Exception e) {
            return "Error analyzing pages: " + e.getMessage();
        }
    }

    @ShellMethod(value = "Extract tables from a specific page", key = "extract-page")
    public String extractPage(
            @ShellOption(help = "Path to the PDF file") String pdfPath,
            @ShellOption(help = "Page number (1-indexed)") int pageNumber) {

        File pdfFile = new File(pdfPath);
        if (!pdfFile.exists()) {
            return "Error: PDF file not found: " + pdfPath;
        }

        try {
            List<ExtractedTable> tables = tabulaService.extractTablesFromPage(pdfPath, pageNumber);

            StringBuilder output = new StringBuilder();
            output.append(String.format("Page %d: Found %d tables\n\n", pageNumber, tables.size()));

            for (ExtractedTable table : tables) {
                output.append(String.format("--- Table %d ---\n", table.tableIndex() + 1));

                if (!table.headers().isEmpty()) {
                    output.append("Headers: ").append(String.join(" | ", table.headers())).append("\n");
                }

                output.append("Data:\n");
                for (List<String> row : table.rows()) {
                    output.append("  ").append(String.join(" | ", row)).append("\n");
                }

                if (table.isSingleRow()) {
                    output.append("\nAs key-value pairs:\n");
                    table.toKeyValueMap().forEach((key, value) ->
                        output.append(String.format("  %s: %s\n", key, value)));
                }

                output.append("\n");
            }

            return output.toString();

        } catch (Exception e) {
            return "Error extracting page: " + e.getMessage();
        }
    }

    private String classifyPage(int textLength, int tableCount, int pageNumber) {
        if (textLength < 100 && tableCount == 0) {
            return "EMPTY      ";
        } else if (pageNumber == 1 && textLength < 500) {
            return "COVER      ";
        } else if (tableCount >= 2) {
            return "TABLE_HEAVY";
        } else if (tableCount == 0 && textLength > 500) {
            return "TEXT_HEAVY ";
        } else {
            return "MIXED      ";
        }
    }
}
