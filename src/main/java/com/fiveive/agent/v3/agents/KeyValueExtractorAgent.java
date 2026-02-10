package com.fiveive.agent.v3.agents;

import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.annotation.Agent;
import com.fiveive.agent.v3.domain.ExtractionContext;
import com.fiveive.agent.v3.domain.ExtractedKeyValuesResult;
import com.fiveive.agent.v3.domain.ExtractedTablesResult;
import com.fiveive.agent.v3.domain.LoadedDocument;
import com.fiveive.domain.ExtractedKeyValuePairs;
import com.fiveive.domain.ExtractedTable;
import com.fiveive.extraction.KeyValueExtractor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Agent responsible for extracting key-value pairs from document pages.
 * Wraps the {@link KeyValueExtractor} interface (VLM-based by default).
 */
@Agent(
    name = "key-value-extractor",
    description = "Extracts key-value pairs from document pages using vision-based LLM analysis"
)
@Component
public class KeyValueExtractorAgent {

    private static final Logger log = LoggerFactory.getLogger(KeyValueExtractorAgent.class);

    private final KeyValueExtractor keyValueExtractor;

    public KeyValueExtractorAgent(KeyValueExtractor keyValueExtractor) {
        this.keyValueExtractor = keyValueExtractor;
    }

    @Action
    @AchievesGoal(description = "Extract key-value pairs from all pages")
    public ExtractedKeyValuesResult extractKeyValues(ExtractionContext context) {
        LoadedDocument doc = context.loadedDocument();
        ExtractedTablesResult tables = context.extractedTables();

        log.info("Extracting key-value pairs from {} pages", doc.totalPages());

        Map<Integer, Integer> tableCountByPage = new HashMap<>();
        tables.tablesByPage().forEach((page, list) -> tableCountByPage.put(page, list.size()));

        List<ExtractedKeyValuePairs> pairsByPage = keyValueExtractor.extractFromPdf(
            doc.pdfPath(), doc.pages(), tableCountByPage);

        Map<String, String> globalMetadata = new HashMap<>(
            keyValueExtractor.identifyGlobalMetadata(pairsByPage));

        // Promote single-row table data to global metadata
        for (ExtractedTable table : tables.allTables()) {
            if (table.isSingleRow()) {
                globalMetadata.putAll(table.toKeyValueMap());
            }
        }

        long pagesWithData = pairsByPage.stream()
            .filter(p -> !p.pairs().isEmpty())
            .count();

        log.info("Extracted KVPs from {}/{} pages, {} global metadata keys",
            pagesWithData, doc.totalPages(), globalMetadata.size());

        return new ExtractedKeyValuesResult(pairsByPage, globalMetadata);
    }
}
