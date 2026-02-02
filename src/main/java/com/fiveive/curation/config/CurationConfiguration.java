package com.fiveive.curation.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

import java.util.List;
import java.util.Map;

/**
 * Configuration properties for the Key Consolidation Agent.
 * Loaded from config/post_processing_curation.yaml
 */
@Configuration
@ConfigurationProperties(prefix = "curation")
public class CurationConfiguration {

    private KeyNormalizationConfig keyNormalization = new KeyNormalizationConfig();
    private ConfidenceScoringConfig confidenceScoring = new ConfidenceScoringConfig();
    private ConsolidationConfig consolidation = new ConsolidationConfig();
    private ImmutabilityConfig immutability = new ImmutabilityConfig();
    private OutputConfig output = new OutputConfig();
    private HumanReviewConfig humanReview = new HumanReviewConfig();

    // Getters and setters
    public KeyNormalizationConfig getKeyNormalization() { return keyNormalization; }
    public void setKeyNormalization(KeyNormalizationConfig keyNormalization) { this.keyNormalization = keyNormalization; }

    public ConfidenceScoringConfig getConfidenceScoring() { return confidenceScoring; }
    public void setConfidenceScoring(ConfidenceScoringConfig confidenceScoring) { this.confidenceScoring = confidenceScoring; }

    public ConsolidationConfig getConsolidation() { return consolidation; }
    public void setConsolidation(ConsolidationConfig consolidation) { this.consolidation = consolidation; }

    public ImmutabilityConfig getImmutability() { return immutability; }
    public void setImmutability(ImmutabilityConfig immutability) { this.immutability = immutability; }

    public OutputConfig getOutput() { return output; }
    public void setOutput(OutputConfig output) { this.output = output; }

    public HumanReviewConfig getHumanReview() { return humanReview; }
    public void setHumanReview(HumanReviewConfig humanReview) { this.humanReview = humanReview; }

    // =========================================================================
    // Nested Configuration Classes
    // =========================================================================

    public static class KeyNormalizationConfig {
        private String defaultAdapter = "llm";
        private LlmConfig llm = new LlmConfig();
        private RuleBasedConfig ruleBased = new RuleBasedConfig();

        public String getDefaultAdapter() { return defaultAdapter; }
        public void setDefaultAdapter(String defaultAdapter) { this.defaultAdapter = defaultAdapter; }

        public LlmConfig getLlm() { return llm; }
        public void setLlm(LlmConfig llm) { this.llm = llm; }

        public RuleBasedConfig getRuleBased() { return ruleBased; }
        public void setRuleBased(RuleBasedConfig ruleBased) { this.ruleBased = ruleBased; }

        public boolean isLlmDefault() {
            return "llm".equalsIgnoreCase(defaultAdapter);
        }
    }

    public static class LlmConfig {
        private boolean enabled = true;
        private String model = "claude-sonnet-4-5-20250929";
        private int maxTokens = 1024;
        private double temperature = 0.1;
        private int batchSize = 20;
        private boolean cacheEnabled = true;
        private int cacheTtlMinutes = 60;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }

        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }

        public int getMaxTokens() { return maxTokens; }
        public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }

        public double getTemperature() { return temperature; }
        public void setTemperature(double temperature) { this.temperature = temperature; }

        public int getBatchSize() { return batchSize; }
        public void setBatchSize(int batchSize) { this.batchSize = batchSize; }

        public boolean isCacheEnabled() { return cacheEnabled; }
        public void setCacheEnabled(boolean cacheEnabled) { this.cacheEnabled = cacheEnabled; }

        public int getCacheTtlMinutes() { return cacheTtlMinutes; }
        public void setCacheTtlMinutes(int cacheTtlMinutes) { this.cacheTtlMinutes = cacheTtlMinutes; }
    }

    public static class RuleBasedConfig {
        private boolean enabled = true;
        private boolean lowercaseKeys = true;
        private boolean removeSpecialChars = true;
        private List<SynonymMapping> synonyms = List.of();
        private Map<String, List<String>> categoryPatterns = Map.of();

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }

        public boolean isLowercaseKeys() { return lowercaseKeys; }
        public void setLowercaseKeys(boolean lowercaseKeys) { this.lowercaseKeys = lowercaseKeys; }

        public boolean isRemoveSpecialChars() { return removeSpecialChars; }
        public void setRemoveSpecialChars(boolean removeSpecialChars) { this.removeSpecialChars = removeSpecialChars; }

        public List<SynonymMapping> getSynonyms() { return synonyms; }
        public void setSynonyms(List<SynonymMapping> synonyms) { this.synonyms = synonyms; }

        public Map<String, List<String>> getCategoryPatterns() { return categoryPatterns; }
        public void setCategoryPatterns(Map<String, List<String>> categoryPatterns) { this.categoryPatterns = categoryPatterns; }
    }

    public static class SynonymMapping {
        private String canonical;
        private List<String> variants = List.of();

        public String getCanonical() { return canonical; }
        public void setCanonical(String canonical) { this.canonical = canonical; }

        public List<String> getVariants() { return variants; }
        public void setVariants(List<String> variants) { this.variants = variants; }
    }

    public static class ConfidenceScoringConfig {
        private double conflictThreshold = 0.90;
        private ScoringWeights weights = new ScoringWeights();
        private Map<String, Double> pageAuthorityScores = Map.of(
            "COVER", 1.0,
            "TABLE_HEAVY", 0.8,
            "TEXT_HEAVY", 0.6,
            "FORM", 0.7,
            "UNKNOWN", 0.3
        );
        private ValueCompletenessConfig valueCompleteness = new ValueCompletenessConfig();

        public double getConflictThreshold() { return conflictThreshold; }
        public void setConflictThreshold(double conflictThreshold) { this.conflictThreshold = conflictThreshold; }

        public ScoringWeights getWeights() { return weights; }
        public void setWeights(ScoringWeights weights) { this.weights = weights; }

        public Map<String, Double> getPageAuthorityScores() { return pageAuthorityScores; }
        public void setPageAuthorityScores(Map<String, Double> pageAuthorityScores) { this.pageAuthorityScores = pageAuthorityScores; }

        public ValueCompletenessConfig getValueCompleteness() { return valueCompleteness; }
        public void setValueCompleteness(ValueCompletenessConfig valueCompleteness) { this.valueCompleteness = valueCompleteness; }

        public double getPageAuthorityScore(String pageType) {
            return pageAuthorityScores.getOrDefault(pageType, 0.3);
        }
    }

    public static class ScoringWeights {
        private double frequency = 0.25;
        private double pageAuthority = 0.25;
        private double valueCompleteness = 0.20;
        private double firstOccurrence = 0.15;
        private double consistency = 0.15;

        public double getFrequency() { return frequency; }
        public void setFrequency(double frequency) { this.frequency = frequency; }

        public double getPageAuthority() { return pageAuthority; }
        public void setPageAuthority(double pageAuthority) { this.pageAuthority = pageAuthority; }

        public double getValueCompleteness() { return valueCompleteness; }
        public void setValueCompleteness(double valueCompleteness) { this.valueCompleteness = valueCompleteness; }

        public double getFirstOccurrence() { return firstOccurrence; }
        public void setFirstOccurrence(double firstOccurrence) { this.firstOccurrence = firstOccurrence; }

        public double getConsistency() { return consistency; }
        public void setConsistency(double consistency) { this.consistency = consistency; }
    }

    public static class ValueCompletenessConfig {
        private int minCompleteLength = 10;
        private List<BonusPattern> bonusPatterns = List.of();

        public int getMinCompleteLength() { return minCompleteLength; }
        public void setMinCompleteLength(int minCompleteLength) { this.minCompleteLength = minCompleteLength; }

        public List<BonusPattern> getBonusPatterns() { return bonusPatterns; }
        public void setBonusPatterns(List<BonusPattern> bonusPatterns) { this.bonusPatterns = bonusPatterns; }
    }

    public static class BonusPattern {
        private String pattern;
        private double bonus;

        public String getPattern() { return pattern; }
        public void setPattern(String pattern) { this.pattern = pattern; }

        public double getBonus() { return bonus; }
        public void setBonus(double bonus) { this.bonus = bonus; }
    }

    public static class ConsolidationConfig {
        private String defaultStrategy = "AUTHORITY_BASED";
        private List<String> strategyOrder = List.of(
            "AUTHORITY_BASED", "MAJORITY_VOTE", "LONGEST_VALUE", "FIRST_OCCURRENCE", "LLM_ARBITRATION"
        );
        private LlmArbitrationConfig llmArbitration = new LlmArbitrationConfig();
        private Map<String, String> categoryStrategies = Map.of(
            "METADATA", "AUTHORITY_BASED",
            "FINANCIAL", "LONGEST_VALUE",
            "DATE", "FIRST_OCCURRENCE",
            "IDENTIFIER", "MAJORITY_VOTE"
        );

        public String getDefaultStrategy() { return defaultStrategy; }
        public void setDefaultStrategy(String defaultStrategy) { this.defaultStrategy = defaultStrategy; }

        public List<String> getStrategyOrder() { return strategyOrder; }
        public void setStrategyOrder(List<String> strategyOrder) { this.strategyOrder = strategyOrder; }

        public LlmArbitrationConfig getLlmArbitration() { return llmArbitration; }
        public void setLlmArbitration(LlmArbitrationConfig llmArbitration) { this.llmArbitration = llmArbitration; }

        public Map<String, String> getCategoryStrategies() { return categoryStrategies; }
        public void setCategoryStrategies(Map<String, String> categoryStrategies) { this.categoryStrategies = categoryStrategies; }

        public String getStrategyForCategory(String category) {
            return categoryStrategies.getOrDefault(category, defaultStrategy);
        }
    }

    public static class LlmArbitrationConfig {
        private boolean enabled = true;
        private double triggerThreshold = 0.70;
        private String model = "claude-sonnet-4-5-20250929";
        private int maxTokens = 512;
        private double temperature = 0.2;

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }

        public double getTriggerThreshold() { return triggerThreshold; }
        public void setTriggerThreshold(double triggerThreshold) { this.triggerThreshold = triggerThreshold; }

        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }

        public int getMaxTokens() { return maxTokens; }
        public void setMaxTokens(int maxTokens) { this.maxTokens = maxTokens; }

        public double getTemperature() { return temperature; }
        public void setTemperature(double temperature) { this.temperature = temperature; }
    }

    public static class ImmutabilityConfig {
        private boolean preserveAllValues = true;
        private boolean storeAlternatives = true;
        private int maxAlternatives = 5;
        private boolean includeSourcePages = true;
        private boolean includeTimestamps = true;

        public boolean isPreserveAllValues() { return preserveAllValues; }
        public void setPreserveAllValues(boolean preserveAllValues) { this.preserveAllValues = preserveAllValues; }

        public boolean isStoreAlternatives() { return storeAlternatives; }
        public void setStoreAlternatives(boolean storeAlternatives) { this.storeAlternatives = storeAlternatives; }

        public int getMaxAlternatives() { return maxAlternatives; }
        public void setMaxAlternatives(int maxAlternatives) { this.maxAlternatives = maxAlternatives; }

        public boolean isIncludeSourcePages() { return includeSourcePages; }
        public void setIncludeSourcePages(boolean includeSourcePages) { this.includeSourcePages = includeSourcePages; }

        public boolean isIncludeTimestamps() { return includeTimestamps; }
        public void setIncludeTimestamps(boolean includeTimestamps) { this.includeTimestamps = includeTimestamps; }
    }

    public static class OutputConfig {
        private boolean includeConflicts = true;
        private boolean includeAuditTrail = true;
        private boolean groupByCategory = true;
        private boolean sortKeys = true;

        public boolean isIncludeConflicts() { return includeConflicts; }
        public void setIncludeConflicts(boolean includeConflicts) { this.includeConflicts = includeConflicts; }

        public boolean isIncludeAuditTrail() { return includeAuditTrail; }
        public void setIncludeAuditTrail(boolean includeAuditTrail) { this.includeAuditTrail = includeAuditTrail; }

        public boolean isGroupByCategory() { return groupByCategory; }
        public void setGroupByCategory(boolean groupByCategory) { this.groupByCategory = groupByCategory; }

        public boolean isSortKeys() { return sortKeys; }
        public void setSortKeys(boolean sortKeys) { this.sortKeys = sortKeys; }
    }

    public static class HumanReviewConfig {
        private boolean enabled = true;
        private int maxFlagged = 50;
        private List<String> priorityOrder = List.of("FINANCIAL", "METADATA", "IDENTIFIER", "DATE");

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }

        public int getMaxFlagged() { return maxFlagged; }
        public void setMaxFlagged(int maxFlagged) { this.maxFlagged = maxFlagged; }

        public List<String> getPriorityOrder() { return priorityOrder; }
        public void setPriorityOrder(List<String> priorityOrder) { this.priorityOrder = priorityOrder; }
    }
}
