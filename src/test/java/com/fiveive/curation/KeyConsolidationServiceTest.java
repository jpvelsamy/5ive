package com.fiveive.curation;

import com.fiveive.curation.config.CurationConfiguration;
import com.fiveive.curation.model.*;
import com.fiveive.curation.normalizer.KeyNormalizer;
import com.fiveive.curation.normalizer.RuleBasedKeyNormalizer;
import com.fiveive.curation.scorer.ConfidenceScorer;
import com.fiveive.curation.scorer.WeightedConfidenceScorer;
import com.fiveive.curation.service.KeyConsolidationService;
import com.fiveive.curation.strategy.*;
import com.fiveive.domain.ExtractedKeyValuePairs;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for the Key Consolidation Service.
 */
class KeyConsolidationServiceTest {

    private static final Logger log = LoggerFactory.getLogger(KeyConsolidationServiceTest.class);

    private KeyConsolidationService consolidationService;
    private CurationConfiguration config;

    @BeforeEach
    void setUp() {
        config = new CurationConfiguration();
        KeyNormalizer keyNormalizer = new RuleBasedKeyNormalizer(config);
        ConfidenceScorer scorer = new WeightedConfidenceScorer(config);

        List<ConsolidationStrategy> strategies = List.of(
            new UnanimousStrategy(),
            new MajorityVoteStrategy(scorer),
            new AuthorityBasedStrategy(scorer),
            new LongestValueStrategy(scorer),
            new FirstOccurrenceStrategy(scorer)
        );

        StrategySelector strategySelector = new StrategySelector(strategies, config);
        consolidationService = new KeyConsolidationService(keyNormalizer, strategySelector, config);
    }

    @Test
    void testUnanimousValues() {
        List<ExtractedKeyValuePairs> extractions = List.of(
            createExtraction(1, Map.of("Company Name", "Acme Corp")),
            createExtraction(2, Map.of("Company Name", "Acme Corp")),
            createExtraction(3, Map.of("Company Name", "Acme Corp"))
        );

        ConsolidatedDocument result = consolidationService.consolidate("/test/doc.pdf", extractions);

        assertNotNull(result);
        assertEquals(1, result.globalMetadata().size());

        ConsolidatedValue companyName = result.getValue("company_name");
        assertNotNull(companyName);
        assertEquals("Acme Corp", companyName.bestValue());
        assertEquals(1.0, companyName.confidenceScore());
        assertEquals(ConsolidationMethod.UNANIMOUS, companyName.method());
        assertTrue(companyName.autoResolved());

        log.info("Unanimous test passed: {}", companyName);
    }

    @Test
    void testConflictingValues() {
        List<ExtractedKeyValuePairs> extractions = List.of(
            createExtraction(1, Map.of("Total Amount", "$1,000.00")),
            createExtraction(2, Map.of("Total Amount", "$1,000")),
            createExtraction(3, Map.of("Total Amount", "$1,000.00"))
        );

        ConsolidatedDocument result = consolidationService.consolidate("/test/doc.pdf", extractions);

        assertNotNull(result);
        ConsolidatedValue totalAmount = result.getValue("total_amount");
        assertNotNull(totalAmount);
        // The longer/more complete value or majority should be selected
        assertNotNull(totalAmount.bestValue());
        assertTrue(totalAmount.confidenceScore() > 0.5);

        log.info("Conflict resolution test: {} with confidence {}",
            totalAmount.bestValue(), totalAmount.confidenceScore());
    }

    @Test
    void testMultipleKeys() {
        List<ExtractedKeyValuePairs> extractions = List.of(
            createExtraction(1, Map.of(
                "Company", "Test Corp",
                "Date", "2024-01-15",
                "Amount", "$500"
            )),
            createExtraction(2, Map.of(
                "Company", "Test Corp",
                "Invoice Date", "2024-01-15",  // Different key name, same value
                "Total", "$500"  // Different key name, same value
            ))
        );

        ConsolidatedDocument result = consolidationService.consolidate("/test/doc.pdf", extractions);

        assertNotNull(result);
        assertFalse(result.globalMetadata().isEmpty());

        log.info("Multi-key test - consolidated {} keys:", result.globalMetadata().size());
        result.globalMetadata().forEach((key, value) ->
            log.info("  {}: {} ({})", key, value.bestValue(), value.method())
        );
    }

    @Test
    void testStatistics() {
        List<ExtractedKeyValuePairs> extractions = List.of(
            createExtraction(1, Map.of(
                "Name", "John Doe",
                "Address", "123 Main St"
            )),
            createExtraction(2, Map.of(
                "Name", "John Doe",
                "Address", "123 Main Street"  // Slight variation
            ))
        );

        ConsolidatedDocument result = consolidationService.consolidate("/test/doc.pdf", extractions);

        assertNotNull(result.stats());
        assertTrue(result.stats().totalKeys() > 0);
        log.info("Stats: {}", result.stats());
    }

    @Test
    void testEmptyExtractions() {
        List<ExtractedKeyValuePairs> extractions = List.of(
            createExtraction(1, Map.of()),
            createExtraction(2, Map.of())
        );

        ConsolidatedDocument result = consolidationService.consolidate("/test/doc.pdf", extractions);

        assertNotNull(result);
        assertTrue(result.globalMetadata().isEmpty());
        assertEquals(0, result.stats().totalKeys());
    }

    private ExtractedKeyValuePairs createExtraction(int pageNumber, Map<String, String> pairs) {
        return new ExtractedKeyValuePairs(
            pageNumber,
            pairs,
            List.of(),
            List.of()
        );
    }
}
