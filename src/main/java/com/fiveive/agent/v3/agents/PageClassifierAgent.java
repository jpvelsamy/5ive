package com.fiveive.agent.v3.agents;

import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.annotation.Agent;
import com.fiveive.agent.v3.domain.ClassifiedPagesResult;
import com.fiveive.agent.v3.domain.ExtractionContext;
import com.fiveive.agent.v3.domain.ExtractedTablesResult;
import com.fiveive.agent.v3.domain.LoadedDocument;
import com.fiveive.classification.PageClassifier;
import com.fiveive.domain.DocumentGraph.PageClassification;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Agent responsible for classifying document pages by content type.
 * Wraps the {@link PageClassifier} interface (LLM-enhanced by default).
 */
@Agent(
    name = "page-classifier",
    description = "Classifies document pages by content type using heuristics with LLM enhancement"
)
@Component
public class PageClassifierAgent {

    private static final Logger log = LoggerFactory.getLogger(PageClassifierAgent.class);

    private final PageClassifier pageClassifier;

    public PageClassifierAgent(PageClassifier pageClassifier) {
        this.pageClassifier = pageClassifier;
    }

    @Action
    @AchievesGoal(description = "Classify all pages by content type")
    public ClassifiedPagesResult classifyPages(ExtractionContext context) {
        LoadedDocument doc = context.loadedDocument();
        ExtractedTablesResult tables = context.extractedTables();

        log.info("Classifying {} pages by content type", doc.totalPages());

        Map<Integer, Integer> tableCountByPage = new HashMap<>();
        tables.tablesByPage().forEach((page, list) -> tableCountByPage.put(page, list.size()));

        Map<Integer, PageClassification> classifications =
            pageClassifier.classifyAllPages(doc.pages(), tableCountByPage);

        Map<PageClassification, Long> summary = classifications.values().stream()
            .collect(Collectors.groupingBy(c -> c, Collectors.counting()));

        log.info("Classified {} pages: {}", classifications.size(), summary);

        return new ClassifiedPagesResult(classifications);
    }
}
