package com.fiveive.curation.normalizer;

import com.fiveive.curation.config.CurationConfiguration;
import com.fiveive.curation.config.CurationConfiguration.RuleBasedConfig;
import com.fiveive.curation.config.CurationConfiguration.SynonymMapping;
import com.fiveive.curation.model.KeyCategory;
import com.fiveive.curation.model.NormalizedKey;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Rule-based key normalizer using pattern matching and synonym mappings.
 * Fast and deterministic, good as fallback when LLM is unavailable.
 */
@Component
public class RuleBasedKeyNormalizer implements KeyNormalizer {

    private static final Logger log = LoggerFactory.getLogger(RuleBasedKeyNormalizer.class);

    private final RuleBasedConfig config;
    private final Map<String, String> synonymToCanonical;
    private final Map<KeyCategory, List<Pattern>> categoryPatterns;

    public RuleBasedKeyNormalizer(CurationConfiguration curationConfig) {
        this.config = curationConfig.getKeyNormalization().getRuleBased();
        this.synonymToCanonical = buildSynonymMap();
        this.categoryPatterns = buildCategoryPatterns();
        log.info("RuleBasedKeyNormalizer initialized with {} synonyms and {} category patterns",
            synonymToCanonical.size(), categoryPatterns.size());
    }

    @Override
    public NormalizedKey normalize(String key) {
        if (key == null || key.isBlank()) {
            return NormalizedKey.unknown("");
        }

        String normalized = normalizeString(key);

        // Check for synonym match
        String canonical = findCanonical(normalized);
        if (canonical != null) {
            KeyCategory category = detectCategory(canonical);
            return new NormalizedKey(canonical, key, category, 0.9);
        }

        // No synonym match - use normalized form
        KeyCategory category = detectCategory(normalized);
        double confidence = category != KeyCategory.UNKNOWN ? 0.7 : 0.5;

        return new NormalizedKey(normalized, key, category, confidence);
    }

    @Override
    public List<NormalizedKey> normalizeBatch(List<String> keys) {
        return keys.stream()
            .map(this::normalize)
            .collect(Collectors.toList());
    }

    @Override
    public boolean areEquivalent(String key1, String key2) {
        NormalizedKey n1 = normalize(key1);
        NormalizedKey n2 = normalize(key2);
        return n1.canonicalKey().equals(n2.canonicalKey());
    }

    @Override
    public String getAdapterName() {
        return "rule-based";
    }

    @Override
    public boolean isAvailable() {
        return config.isEnabled();
    }

    // =========================================================================
    // Private methods
    // =========================================================================

    private String normalizeString(String key) {
        String result = key;

        if (config.isLowercaseKeys()) {
            result = result.toLowerCase();
        }

        if (config.isRemoveSpecialChars()) {
            // Replace non-alphanumeric with underscore, collapse multiples
            result = result.replaceAll("[^a-z0-9]+", "_");
            // Remove leading/trailing underscores
            result = result.replaceAll("^_|_$", "");
        }

        return result;
    }

    private String findCanonical(String normalized) {
        // Direct match
        if (synonymToCanonical.containsKey(normalized)) {
            return synonymToCanonical.get(normalized);
        }

        // Check if any synonym is contained in the key
        for (Map.Entry<String, String> entry : synonymToCanonical.entrySet()) {
            if (normalized.contains(entry.getKey()) || entry.getKey().contains(normalized)) {
                return entry.getValue();
            }
        }

        return null;
    }

    private KeyCategory detectCategory(String key) {
        for (Map.Entry<KeyCategory, List<Pattern>> entry : categoryPatterns.entrySet()) {
            for (Pattern pattern : entry.getValue()) {
                if (pattern.matcher(key).find()) {
                    return entry.getKey();
                }
            }
        }
        return KeyCategory.UNKNOWN;
    }

    private Map<String, String> buildSynonymMap() {
        Map<String, String> map = new HashMap<>();

        for (SynonymMapping mapping : config.getSynonyms()) {
            String canonical = mapping.getCanonical();
            map.put(canonical, canonical); // Canonical maps to itself

            for (String variant : mapping.getVariants()) {
                String normalizedVariant = normalizeString(variant);
                map.put(normalizedVariant, canonical);
            }
        }

        return map;
    }

    private Map<KeyCategory, List<Pattern>> buildCategoryPatterns() {
        Map<KeyCategory, List<Pattern>> patterns = new EnumMap<>(KeyCategory.class);

        for (Map.Entry<String, List<String>> entry : config.getCategoryPatterns().entrySet()) {
            try {
                KeyCategory category = KeyCategory.valueOf(entry.getKey());
                List<Pattern> categoryPatternList = entry.getValue().stream()
                    .map(p -> Pattern.compile(p, Pattern.CASE_INSENSITIVE))
                    .collect(Collectors.toList());
                patterns.put(category, categoryPatternList);
            } catch (IllegalArgumentException e) {
                log.warn("Unknown category in config: {}", entry.getKey());
            }
        }

        return patterns;
    }
}
