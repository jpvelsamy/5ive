# Key Consolidation Agent - Design Document

## Quick Summary

### Key Design Decisions

| Decision | Configuration |
|----------|---------------|
| Key Normalization | `defaultAdapter: "llm"` (with rule-based fallback) |
| Conflict Threshold | `conflictThreshold: 0.90` |
| Page Authority | COVER: 1.0 → TABLE_HEAVY: 0.8 → TEXT_HEAVY: 0.6 |
| Immutability | `preserveAllValues: true`, `storeAlternatives: true` |

### Architecture at a Glance

```
ExtractedKeyValuePairs (per page)
         │
         ▼
┌─────────────────────┐
│  Key Normalizer     │ ◄── LLM Adapter (default)
│  (semantic grouping)│ ◄── RuleBased Adapter (fallback)
└─────────────────────┘
         │
         ▼
┌─────────────────────┐
│  Value Clustering   │  Group all values by normalized key
└─────────────────────┘
         │
         ▼
┌─────────────────────┐
│  Confidence Scorer  │  5 weighted factors (frequency, authority, etc.)
└─────────────────────┘
         │
         ├── ≥90%: Auto-resolve
         ├── 70-90%: Flag for review
         └── <70%: LLM Arbitration
         │
         ▼
┌─────────────────────┐
│ ConsolidatedDocument│
│ ├── globalMetadata  │  (consolidated)
│ ├── alternatives    │  (preserved)
│ ├── conflicts       │  (for human review)
│ └── auditTrail      │  (immutable original)
└─────────────────────┘
```

### Confidence Scoring Weights

| Factor | Weight | Description |
|--------|--------|-------------|
| Frequency | 0.25 | More occurrences = higher score |
| Page Authority | 0.25 | Cover page wins |
| Value Completeness | 0.20 | Longer/detailed preferred |
| First Occurrence | 0.15 | Earlier pages authoritative |
| Consistency | 0.15 | Agrees with related fields |

---

## Overview

The Key Consolidation Agent is responsible for consolidating extracted key-value pairs across all pages of a document, resolving conflicts, and producing a unified view while preserving all original data.

## Configuration

All behavior is controlled via `src/main/resources/config/post_processing_curation.yaml`.

---

## Detailed Architecture

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                         Key Consolidation Agent                              │
│                                                                              │
│  Input: List<ExtractedKeyValuePairs> (from all pages)                       │
│                                                                              │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │                      1. KEY NORMALIZATION                            │   │
│  │  ┌─────────────────────┐    ┌─────────────────────┐                 │   │
│  │  │  KeyNormalizer      │◄───│ CurationConfig      │                 │   │
│  │  │  (Interface)        │    │ (YAML loader)       │                 │   │
│  │  └──────────┬──────────┘    └─────────────────────┘                 │   │
│  │             │                                                        │   │
│  │      ┌──────┴──────┐                                                │   │
│  │      ▼             ▼                                                │   │
│  │  ┌────────┐   ┌────────┐                                            │   │
│  │  │  LLM   │   │ Rule   │  ◄── Adapter Pattern                       │   │
│  │  │Adapter │   │ Based  │      (LLM default)                         │   │
│  │  └────────┘   └────────┘                                            │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                              │                                              │
│                              ▼                                              │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │                      2. VALUE CLUSTERING                             │   │
│  │                                                                      │   │
│  │  Group all values by normalized key                                  │   │
│  │  Track: value, pageNumber, pageType, extractionConfidence           │   │
│  │                                                                      │   │
│  │  NormalizedKey ──► List<ValueOccurrence>                            │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                              │                                              │
│                              ▼                                              │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │                      3. CONFIDENCE SCORING                           │   │
│  │                                                                      │   │
│  │  For each value in cluster, compute:                                │   │
│  │  score = Σ(weight_i × factor_i)                                     │   │
│  │                                                                      │   │
│  │  Factors: frequency, pageAuthority, completeness, position, etc.    │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                              │                                              │
│                              ▼                                              │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │                      4. CONSOLIDATION                                │   │
│  │                                                                      │   │
│  │  ┌─────────────┐  confidence >= 0.90  ┌─────────────────────────┐  │   │
│  │  │ Best Value  │ ───────────────────► │ Auto-resolve            │  │   │
│  │  └─────────────┘                      └─────────────────────────┘  │   │
│  │         │                                                           │   │
│  │         │ confidence < 0.70                                         │   │
│  │         ▼                                                           │   │
│  │  ┌─────────────────────────────────────────────────────────────┐   │   │
│  │  │              LLM Arbitration (optional)                      │   │   │
│  │  │  "Given these values for key X, which is most accurate?"    │   │   │
│  │  └─────────────────────────────────────────────────────────────┘   │   │
│  │         │                                                           │   │
│  │         │ 0.70 <= confidence < 0.90                                 │   │
│  │         ▼                                                           │   │
│  │  ┌─────────────────────────────────────────────────────────────┐   │   │
│  │  │              Flag for Human Review                           │   │   │
│  │  └─────────────────────────────────────────────────────────────┘   │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                              │                                              │
│                              ▼                                              │
│  ┌─────────────────────────────────────────────────────────────────────┐   │
│  │                      5. OUTPUT                                       │   │
│  │                                                                      │   │
│  │  ConsolidatedDocument:                                              │   │
│  │  ├── globalMetadata (consolidated, high-confidence)                 │   │
│  │  ├── pageSpecificData (not consolidated)                            │   │
│  │  ├── unresolvedConflicts (for human review)                         │   │
│  │  └── auditTrail (all original extractions - immutable)              │   │
│  └─────────────────────────────────────────────────────────────────────┘   │
│                                                                              │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

## Package Structure

```
com.fiveive.curation/
├── KeyConsolidationAgent.java          # Main orchestrator
├── config/
│   └── CurationConfiguration.java      # YAML config loader
├── model/
│   ├── NormalizedKey.java              # Canonical key with category
│   ├── ValueOccurrence.java            # Single value with metadata
│   ├── ValueCluster.java               # All values for a key
│   ├── ConsolidatedValue.java          # Winning value with confidence
│   ├── ConflictReport.java             # Unresolved conflict details
│   └── ConsolidatedDocument.java       # Final output
├── normalizer/
│   ├── KeyNormalizer.java              # Interface
│   ├── LlmKeyNormalizer.java           # LLM-based implementation
│   └── RuleBasedKeyNormalizer.java     # Rule-based implementation
├── scorer/
│   ├── ConfidenceScorer.java           # Interface
│   └── WeightedConfidenceScorer.java   # Weighted scoring implementation
├── strategy/
│   ├── ConsolidationStrategy.java      # Interface
│   ├── MajorityVoteStrategy.java
│   ├── AuthorityBasedStrategy.java
│   ├── LongestValueStrategy.java
│   └── LlmArbitrationStrategy.java
└── service/
    └── KeyConsolidationService.java    # Spring service wrapper
```

---

## Domain Models

### 1. NormalizedKey

```java
public record NormalizedKey(
    String canonicalKey,      // "company_name" (normalized)
    String originalKey,       // "Company Name" (as extracted)
    KeyCategory category,     // METADATA, FINANCIAL, DATE, IDENTIFIER
    double normalizationConfidence  // How confident in the normalization
) {}

public enum KeyCategory {
    METADATA,    // Company name, document type, etc.
    FINANCIAL,   // Amounts, totals, balances
    DATE,        // Dates, periods, fiscal years
    IDENTIFIER,  // IDs, codes, references
    UNKNOWN      // Uncategorized
}
```

### 2. ValueOccurrence

```java
public record ValueOccurrence(
    String value,
    int pageNumber,
    PageClassification pageType,  // COVER, TABLE_HEAVY, TEXT_HEAVY
    double extractionConfidence,  // From VLM if available
    Instant extractedAt           // Timestamp for audit
) {}
```

### 3. ValueCluster

```java
public record ValueCluster(
    NormalizedKey key,
    List<ValueOccurrence> occurrences,
    Map<String, Long> valueCounts    // Frequency map
) {
    public boolean isUnanimous() {
        return valueCounts.size() == 1;
    }

    public String mostFrequentValue() {
        return valueCounts.entrySet().stream()
            .max(Map.Entry.comparingByValue())
            .map(Map.Entry::getKey)
            .orElse(null);
    }
}
```

### 4. ConsolidatedValue

```java
public record ConsolidatedValue(
    String bestValue,
    double confidenceScore,           // 0.0 - 1.0
    ConsolidationMethod method,       // How it was resolved
    List<AlternativeValue> alternatives,
    List<Integer> sourcePages,
    boolean autoResolved,             // true if confidence >= threshold
    String reasoning                  // LLM explanation if arbitrated
) {}

public record AlternativeValue(
    String value,
    double score,
    List<Integer> sourcePages
) {}

public enum ConsolidationMethod {
    UNANIMOUS,           // All pages agree
    MAJORITY_VOTE,       // Most common value
    AUTHORITY_BASED,     // Cover/first page priority
    LONGEST_VALUE,       // Most complete
    LLM_ARBITRATION,     // Claude decided
    MANUAL_OVERRIDE      // Human selected
}
```

### 5. ConsolidatedDocument

```java
public record ConsolidatedDocument(
    String documentPath,
    int totalPages,
    Instant consolidatedAt,

    // Consolidated global metadata
    Map<String, ConsolidatedValue> globalMetadata,

    // Page-specific data (not consolidated)
    Map<Integer, Map<String, String>> pageSpecificData,

    // Conflicts needing human review
    List<ConflictReport> unresolvedConflicts,

    // Full audit trail (immutable)
    List<ExtractedKeyValuePairs> originalExtractions,

    // Statistics
    ConsolidationStats stats
) {}

public record ConsolidationStats(
    int totalKeys,
    int unanimousKeys,
    int consolidatedKeys,
    int conflictingKeys,
    double avgConfidence
) {}
```

---

## Key Normalizer Interface

```java
public interface KeyNormalizer {

    /**
     * Normalize a single key to its canonical form.
     */
    NormalizedKey normalize(String key);

    /**
     * Normalize multiple keys (batch operation for efficiency).
     */
    List<NormalizedKey> normalizeBatch(List<String> keys);

    /**
     * Check if two keys are semantically equivalent.
     */
    boolean areEquivalent(String key1, String key2);

    /**
     * Get the adapter name.
     */
    String getAdapterName();
}
```

### LLM Normalizer Prompt

```
You are a key normalization assistant. Given a list of keys extracted from
a financial document, normalize them to canonical forms and categorize them.

Input keys:
{{keys}}

For each key, return:
1. canonical_key: lowercase, underscore-separated, no special chars
2. category: METADATA | FINANCIAL | DATE | IDENTIFIER
3. confidence: 0.0 - 1.0

Also identify keys that are semantically equivalent (synonyms).

Return JSON:
{
  "normalizations": [
    {"original": "Company Name", "canonical": "company_name", "category": "METADATA", "confidence": 0.95}
  ],
  "synonymGroups": [
    ["company_name", "organization", "entity"]
  ]
}
```

---

## Confidence Scoring Algorithm

```java
public class WeightedConfidenceScorer implements ConfidenceScorer {

    public double score(ValueCluster cluster, ValueOccurrence candidate) {
        double score = 0.0;

        // 1. Frequency score (0.25 weight)
        double frequency = cluster.valueCounts().get(candidate.value());
        double maxFrequency = cluster.valueCounts().values().stream()
            .max(Long::compare).orElse(1L);
        score += 0.25 * (frequency / maxFrequency);

        // 2. Page authority score (0.25 weight)
        double authorityScore = getAuthorityScore(candidate.pageType());
        score += 0.25 * authorityScore;

        // 3. Value completeness score (0.20 weight)
        double completeness = scoreCompleteness(candidate.value());
        score += 0.20 * completeness;

        // 4. First occurrence bonus (0.15 weight)
        boolean isFirst = cluster.occurrences().get(0).equals(candidate);
        score += 0.15 * (isFirst ? 1.0 : 0.5);

        // 5. Consistency score (0.15 weight)
        double consistency = scoreConsistency(candidate, cluster);
        score += 0.15 * consistency;

        return Math.min(1.0, score);
    }
}
```

---

## Consolidation Flow

```java
@Service
public class KeyConsolidationService {

    public ConsolidatedDocument consolidate(List<ExtractedKeyValuePairs> pages) {
        // 1. Extract all key-value pairs
        List<RawKeyValue> allPairs = extractAllPairs(pages);

        // 2. Normalize keys
        Map<String, NormalizedKey> normalizedKeys = normalizeKeys(allPairs);

        // 3. Cluster values by normalized key
        Map<NormalizedKey, ValueCluster> clusters = clusterValues(allPairs, normalizedKeys);

        // 4. Score and consolidate each cluster
        Map<String, ConsolidatedValue> consolidated = new LinkedHashMap<>();
        List<ConflictReport> conflicts = new ArrayList<>();

        for (ValueCluster cluster : clusters.values()) {
            if (cluster.isUnanimous()) {
                // All agree - highest confidence
                consolidated.put(cluster.key().canonicalKey(),
                    createUnanimousResult(cluster));
            } else {
                // Conflict - apply strategy
                ConsolidationResult result = resolveConflict(cluster);

                if (result.confidence() >= config.getConflictThreshold()) {
                    consolidated.put(cluster.key().canonicalKey(), result.value());
                } else {
                    conflicts.add(createConflictReport(cluster, result));
                }
            }
        }

        // 5. Build output
        return new ConsolidatedDocument(
            documentPath,
            pages.size(),
            Instant.now(),
            consolidated,
            extractPageSpecificData(pages),
            conflicts,
            pages,  // Immutable original data
            computeStats(consolidated, conflicts)
        );
    }
}
```

---

## Integration with Pipeline

```java
// In DocumentProcessorAgentV2

@Action
@AchievesGoal(description = "Create consolidated document with resolved KVP conflicts")
public ConsolidatedDocument consolidateDocument(
        DocumentGraph initialGraph) {

    // Extract KVPs from all pages
    List<ExtractedKeyValuePairs> allKvps = initialGraph.pages().stream()
        .map(PageExtraction::keyValuePairs)
        .toList();

    // Consolidate using the agent
    return keyConsolidationService.consolidate(allKvps);
}
```

---

## Configuration Binding

```java
@Configuration
@ConfigurationProperties(prefix = "curation")
public class CurationConfiguration {

    private KeyNormalizationConfig keyNormalization;
    private ConfidenceScoringConfig confidenceScoring;
    private ConsolidationConfig consolidation;
    private ImmutabilityConfig immutability;
    private OutputConfig output;
    private HumanReviewConfig humanReview;

    // Nested config classes...
}
```

---

## Next Steps (Implementation Order)

1. **Phase 1: Core Models**
   - Create all record types in `model/` package
   - Create `KeyCategory` enum

2. **Phase 2: Configuration**
   - Create `CurationConfiguration` class
   - Load YAML configuration

3. **Phase 3: Key Normalizers**
   - Implement `KeyNormalizer` interface
   - Create `RuleBasedKeyNormalizer`
   - Create `LlmKeyNormalizer`

4. **Phase 4: Scoring**
   - Implement `ConfidenceScorer` interface
   - Create `WeightedConfidenceScorer`

5. **Phase 5: Strategies**
   - Implement consolidation strategies
   - Create `LlmArbitrationStrategy`

6. **Phase 6: Service & Integration**
   - Create `KeyConsolidationService`
   - Integrate with `DocumentProcessorAgentV2`

7. **Phase 7: Testing**
   - Unit tests for each component
   - Integration test with test PDF
