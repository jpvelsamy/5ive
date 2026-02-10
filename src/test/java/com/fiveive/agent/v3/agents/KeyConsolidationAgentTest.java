package com.fiveive.agent.v3.agents;

import com.fiveive.agent.v3.domain.ConsolidatedKeyValuesResult;
import com.fiveive.agent.v3.domain.ConsolidationContext;
import com.fiveive.agent.v3.domain.ExtractedKeyValuesResult;
import com.fiveive.agent.v3.domain.LoadedDocument;
import com.fiveive.domain.PageContent;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class KeyConsolidationAgentTest {

    private static final Logger log = LoggerFactory.getLogger(KeyConsolidationAgentTest.class);

    @Test
    void testConsolidateWithNullService() {
        var agent = new KeyConsolidationAgent(null);

        Map<String, String> globalMetadata = Map.of("Company", "Test Corp");
        ConsolidationContext ctx = createContext(globalMetadata);

        ConsolidatedKeyValuesResult result = agent.consolidateKeyValues(ctx);

        assertNotNull(result);
        assertNull(result.consolidatedDocument(), "Should be null when service unavailable");
        assertEquals(globalMetadata, result.consolidatedMetadata(),
            "Should pass through extracted metadata");

        log.info("Null service passthrough: metadata={}", result.consolidatedMetadata());
    }

    @Test
    void testConsolidateWithEmptyMetadata() {
        var agent = new KeyConsolidationAgent(null);

        ConsolidationContext ctx = createContext(Collections.emptyMap());
        ConsolidatedKeyValuesResult result = agent.consolidateKeyValues(ctx);

        assertNotNull(result);
        assertTrue(result.consolidatedMetadata().isEmpty());
    }

    @Test
    void testConsolidatePreservesAllMetadata() {
        var agent = new KeyConsolidationAgent(null);

        Map<String, String> metadata = Map.of(
            "Company", "Acme Corp",
            "Date", "2024-12-31",
            "Report Type", "Annual"
        );
        ConsolidationContext ctx = createContext(metadata);

        ConsolidatedKeyValuesResult result = agent.consolidateKeyValues(ctx);

        assertEquals(3, result.consolidatedMetadata().size());
        assertEquals("Acme Corp", result.consolidatedMetadata().get("Company"));
        assertEquals("2024-12-31", result.consolidatedMetadata().get("Date"));
        assertEquals("Annual", result.consolidatedMetadata().get("Report Type"));
    }

    private ConsolidationContext createContext(Map<String, String> globalMetadata) {
        LoadedDocument loaded = new LoadedDocument("/fake.pdf", 2,
            List.of(
                new PageContent(1, "text", Collections.emptyList()),
                new PageContent(2, "text", Collections.emptyList())
            ));
        ExtractedKeyValuesResult kvResult = new ExtractedKeyValuesResult(
            Collections.emptyList(), globalMetadata);
        return new ConsolidationContext(loaded, kvResult);
    }
}
