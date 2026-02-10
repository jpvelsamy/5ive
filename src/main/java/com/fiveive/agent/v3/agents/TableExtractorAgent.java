package com.fiveive.agent.v3.agents;

import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.annotation.Agent;
import com.fiveive.agent.v3.domain.ExtractedTablesResult;
import com.fiveive.agent.v3.domain.LoadedDocument;
import com.fiveive.agent.v3.domain.PipelineException;
import com.fiveive.domain.ExtractedTable;
import com.fiveive.extraction.TableExtractor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Agent responsible for extracting tables from loaded documents.
 * Wraps the {@link TableExtractor} interface.
 */
@Agent(
    name = "table-extractor",
    description = "Extracts tables from loaded documents using multi-strategy Tabula extraction"
)
@Component
public class TableExtractorAgent {

    private static final Logger log = LoggerFactory.getLogger(TableExtractorAgent.class);

    private final TableExtractor tableExtractor;

    public TableExtractorAgent(TableExtractor tableExtractor) {
        this.tableExtractor = tableExtractor;
    }

    @Action
    @AchievesGoal(description = "Extract all tables from the document")
    public ExtractedTablesResult extractTables(LoadedDocument document) {
        log.info("Extracting tables from {} pages", document.totalPages());

        try {
            List<ExtractedTable> allTables = tableExtractor.extractAllTables(document.pdfPath());

            Map<Integer, List<ExtractedTable>> tablesByPage = allTables.stream()
                .collect(Collectors.groupingBy(ExtractedTable::pageNumber));

            long singleRow = allTables.stream().filter(ExtractedTable::isSingleRow).count();

            log.info("Found {} tables across {} pages ({} single-row)",
                allTables.size(), tablesByPage.size(), singleRow);

            return new ExtractedTablesResult(document.pdfPath(), allTables, tablesByPage);
        } catch (Exception e) {
            log.error("Table extraction failed: {}", e.getMessage());
            throw new PipelineException("table-extractor", e);
        }
    }
}
