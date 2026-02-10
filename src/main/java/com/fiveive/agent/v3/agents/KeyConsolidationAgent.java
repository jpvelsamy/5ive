package com.fiveive.agent.v3.agents;

import com.embabel.agent.api.annotation.Action;
import com.embabel.agent.api.annotation.AchievesGoal;
import com.embabel.agent.api.annotation.Agent;
import com.fiveive.agent.v3.domain.ConsolidatedKeyValuesResult;
import com.fiveive.agent.v3.domain.ConsolidationContext;
import com.fiveive.agent.v3.domain.ExtractedKeyValuesResult;
import com.fiveive.agent.v3.domain.LoadedDocument;
import com.fiveive.curation.model.ConsolidatedDocument;
import com.fiveive.curation.service.KeyConsolidationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.lang.Nullable;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.Map;

/**
 * Agent responsible for consolidating key-value pairs across pages.
 * Wraps the {@link KeyConsolidationService} (nullable — gracefully degrades if unavailable).
 */
@Agent(
    name = "key-consolidation",
    description = "Consolidates key-value pairs across pages, resolving conflicts and producing unified metadata"
)
@Component
public class KeyConsolidationAgent {

    private static final Logger log = LoggerFactory.getLogger(KeyConsolidationAgent.class);

    private final KeyConsolidationService keyConsolidationService;

    public KeyConsolidationAgent(@Nullable KeyConsolidationService keyConsolidationService) {
        this.keyConsolidationService = keyConsolidationService;
    }

    @Action
    @AchievesGoal(description = "Consolidate extracted key-value pairs into unified metadata")
    public ConsolidatedKeyValuesResult consolidateKeyValues(ConsolidationContext context) {
        LoadedDocument doc = context.loadedDocument();
        ExtractedKeyValuesResult kvResult = context.extractedKeyValues();

        if (keyConsolidationService == null) {
            log.info("Key consolidation skipped — service not available");
            return new ConsolidatedKeyValuesResult(null, kvResult.globalMetadata());
        }

        log.info("Consolidating key-value pairs across {} pages", doc.totalPages());

        ConsolidatedDocument consolidated = keyConsolidationService.consolidate(
            doc.pdfPath(), kvResult.pairsByPage());

        Map<String, String> consolidatedMetadata = new HashMap<>();
        consolidated.globalMetadata().forEach((key, value) ->
            consolidatedMetadata.put(key, value.bestValue()));

        log.info("Consolidated {} keys: {} unanimous, {} need review",
            consolidated.stats().totalKeys(),
            consolidated.stats().unanimousKeys(),
            consolidated.stats().conflictingKeys());

        return new ConsolidatedKeyValuesResult(consolidated, consolidatedMetadata);
    }
}
