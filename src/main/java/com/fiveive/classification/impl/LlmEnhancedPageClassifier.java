package com.fiveive.classification.impl;

import com.embabel.agent.api.common.Ai;
import com.fiveive.classification.PageClassifier;
import com.fiveive.domain.DocumentGraph.PageClassification;
import com.fiveive.domain.PageContent;
import com.fiveive.prompt.service.PromptService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Page classifier that uses heuristics first, then LLM for ambiguous cases.
 * Decorates HeuristicPageClassifier following Open/Closed Principle.
 *
 * <p>Prompt configuration: classification-prompts.yaml#classification.page
 */
@Component
@Primary
public class LlmEnhancedPageClassifier implements PageClassifier {

    private static final Logger log = LoggerFactory.getLogger(LlmEnhancedPageClassifier.class);
    private static final int MAX_TEXT_FOR_LLM = 1000;
    private static final String PROMPT_ID = "classification.page";

    private final HeuristicPageClassifier heuristicClassifier;
    private final Ai ai;
    private final PromptService promptService;

    public LlmEnhancedPageClassifier(
            HeuristicPageClassifier heuristicClassifier,
            Ai ai,
            PromptService promptService) {
        this.heuristicClassifier = heuristicClassifier;
        this.ai = ai;
        this.promptService = promptService;
    }

    @Override
    public PageClassification classifyPage(PageContent page, int tableCount) {
        // First, try heuristic classification
        PageClassification heuristicResult = heuristicClassifier.classifyPage(page, tableCount);

        // If the result is MIXED (ambiguous), use LLM for better classification
        if (heuristicResult == PageClassification.MIXED) {
            return classifyWithLlm(page, tableCount, heuristicResult);
        }

        return heuristicResult;
    }

    @Override
    public Map<Integer, PageClassification> classifyAllPages(
            List<PageContent> pages,
            Map<Integer, Integer> tableCountByPage) {

        log.info("Classifying {} pages (heuristic first, LLM for ambiguous)", pages.size());

        Map<Integer, PageClassification> classifications = new HashMap<>();

        for (PageContent page : pages) {
            int tableCount = tableCountByPage.getOrDefault(page.pageNumber(), 0);
            PageClassification classification = classifyPage(page, tableCount);
            classifications.put(page.pageNumber(), classification);
        }

        // Log summary
        Map<PageClassification, Long> summary = new HashMap<>();
        for (PageClassification c : classifications.values()) {
            summary.merge(c, 1L, Long::sum);
        }
        log.info("Classification done: {}", summary);

        return classifications;
    }

    private PageClassification classifyWithLlm(
            PageContent page,
            int tableCount,
            PageClassification fallback) {

        String truncatedText = truncateText(page.rawText(), MAX_TEXT_FOR_LLM);

        // Build prompt from configuration
        String prompt = buildPrompt(page.pageNumber(), truncatedText, tableCount);

        try {
            String result = ai.withDefaultLlm().generateText(prompt);
            PageClassification classification = parseClassification(result);
            log.debug("LLM classified page {} as {} (was MIXED)", page.pageNumber(), classification);
            return classification;
        } catch (Exception e) {
            log.warn("LLM classification failed for page {}: {}", page.pageNumber(), e.getMessage());
            return fallback;
        }
    }

    private String buildPrompt(int pageNumber, String pageContent, int tableCount) {
        // Try to use prompt from configuration
        if (promptService.hasPrompt(PROMPT_ID)) {
            Map<String, Object> variables = Map.of(
                "pageNumber", pageNumber,
                "pageContent", pageContent,
                "tableCount", tableCount
            );
            return promptService.getRenderedPrompt(PROMPT_ID, variables);
        }

        // Fallback to hardcoded prompt
        log.warn("Prompt {} not found, using fallback", PROMPT_ID);
        return String.format("""
            Analyze this page content and classify it as one of:
            FORM (contains form fields), TABLE_HEAVY (primarily tables),
            TEXT_HEAVY (primarily paragraphs), COVER (title/cover page),
            MIXED (combination), or EMPTY (minimal content).

            Page %d content:
            %s

            Number of tables detected: %d

            Respond with just the classification type (e.g., "FORM" or "TEXT_HEAVY").
            """,
            pageNumber,
            pageContent,
            tableCount
        );
    }

    private PageClassification parseClassification(String response) {
        if (response == null || response.isBlank()) {
            return PageClassification.MIXED;
        }

        String cleaned = response.toUpperCase().trim();

        // Direct match
        try {
            return PageClassification.valueOf(cleaned);
        } catch (IllegalArgumentException e) {
            // Try to find classification in response
            for (PageClassification c : PageClassification.values()) {
                if (cleaned.contains(c.name())) {
                    return c;
                }
            }
            return PageClassification.MIXED;
        }
    }

    private String truncateText(String text, int maxLength) {
        if (text == null || text.length() <= maxLength) {
            return text;
        }
        return text.substring(0, maxLength) + "...";
    }
}
