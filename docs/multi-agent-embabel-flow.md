# Multi-Agent Embabel Flow — Refactoring Design Note

**Date:** 2026-02-10
**Status:** Design
**Author:** Claude + jpvel
**Relates to:** Prompt 17 (conversation-prompts.md)

---

## 1. Executive Summary

The current `DocumentProcessorAgentV2` is a single `@Agent` with 6 `@Action` methods that are manually orchestrated via a `processDocument()` convenience method. While the SOLID interface layer is well-factored, the Embabel GOAP engine is annotated but effectively bypassed — actions are called imperatively in sequence, error handling is all-or-nothing, and the pipeline cannot be composed or run partially.

This refactoring promotes each pipeline stage into its own `@Agent`, each with a clear goal, independent error handling, quality self-assessment, and degraded-operation capability. A lightweight `DocumentPipelineOrchestrator` coordinates the agents with partial failure recovery and parallel execution of independent stages.

### What changes
- 6 new agents in `com.fiveive.agent.v3.agents`
- 1 new orchestrator in `com.fiveive.agent.v3.orchestrator`
- 5 inner record types promoted to `com.fiveive.agent.v3.domain`
- 3 new `Aggregation` types for multi-input actions

### What stays the same
- All SOLID interfaces (`DocumentLoader`, `TableExtractor`, `KeyValueExtractor`, `PageClassifier`, `GraphBuilder`, `FeedbackLoop`)
- All implementations (`TabulaDocumentLoader`, `VlmKeyValueExtractor`, `LlmEnhancedPageClassifier`, etc.)
- `KeyConsolidationService` and its full curation layer
- `ConversationLogger`, `logback-spring.xml`
- `ClaudeVlmAdapter` and VLM infrastructure
- All existing domain types in `com.fiveive.domain`
- Shell commands (`process-v2`)
- All 38 existing tests

---

## 2. Current Architecture Analysis

### What works well

The SOLID interface layer is the project's strongest asset:

```
extraction/
├── DocumentLoader       → TabulaDocumentLoader
├── TableExtractor       → TabulaTableExtractor
└── KeyValueExtractor    → VlmKeyValueExtractor (@Primary)
                         → ClaudeKeyValueExtractor (text fallback)

classification/
└── PageClassifier       → LlmEnhancedPageClassifier (@Primary, decorates HeuristicPageClassifier)

graph/
├── GraphBuilder         → DocumentGraphBuilder
└── FeedbackLoop         → QualityValidationFeedbackLoop

curation/
└── KeyConsolidationService → KeyNormalizer + StrategySelector + ConsolidationStrategies
```

Each interface has clean contracts, interchangeable implementations, and independent testability.

### What the refactoring addresses

**1. Manual orchestration bypasses GOAP**

The `processDocument()` method (line 323–353 of `DocumentProcessorAgentV2.java`) manually sequences all 6 actions:

```java
LoadedDocument loaded = loadDocument(request);       // Step 1
ExtractedTablesResult tables = extractTables(loaded); // Step 2
ExtractedKeyValuesResult kv = extractKeyValues(loaded, tables); // Step 3
ClassifiedPagesResult cls = classifyPages(loaded, tables);      // Step 4
ConsolidatedKeyValuesResult con = consolidateKeyValues(loaded, kv); // Step 5
DocumentGraph result = buildDocumentGraph(loaded, tables, kv, cls, con); // Step 6
```

The `@Action` annotations exist but the framework never plans or executes them — they're called as plain Java methods.

**2. Monolithic agent with no per-stage error recovery**

An exception in step 3 (VLM extraction) kills the entire pipeline. There's no way to:
- Continue with partial results (e.g., tables extracted but no KVPs)
- Retry a single stage independently
- Report which stages succeeded vs. failed

**3. No agent reuse or composition**

A standalone "just extract tables" or "just classify pages" use case requires calling the full agent and discarding results. The stages aren't independently addressable.

**4. Inner record types are invisible to the GOAP Blackboard**

The 5 intermediate records (`LoadedDocument`, `ExtractedTablesResult`, etc.) are defined as inner classes of `DocumentProcessorAgentV2`. This scoping prevents the GOAP planner from discovering them as shared domain types across agent boundaries.

**5. Steps 3 and 4 could run in parallel**

KVP extraction (step 3) and page classification (step 4) share the same prerequisites (`LoadedDocument` + `ExtractedTablesResult`) and have no interdependency, but are executed sequentially.

### Underutilized Embabel capabilities

| Feature | Current Status | Impact |
|---------|---------------|--------|
| `AgentPlatform.runAgentFrom()` | Not used | No process lifecycle management |
| `@Export` (REST exposure) | Not used | No remote agent invocation |
| `ProcessOptions` (budget, timeout) | Not used | No resource control |
| `OperationContext` | Not used | No access to execution context |
| `Ai.withLlmByRole()` | Not used | Same model for all stages |
| GOAP auto-chaining | Annotated but bypassed | Actions called imperatively |

---

## 3. Target Architecture

### Package structure

```
com.fiveive.agent.v3/
  domain/
    LoadedDocument.java              # Promoted from V2 inner class
    ExtractedTablesResult.java       # Promoted from V2 inner class
    ExtractedKeyValuesResult.java    # Promoted from V2 inner class
    ClassifiedPagesResult.java       # Promoted from V2 inner class
    ConsolidatedKeyValuesResult.java # Promoted from V2 inner class
    ExtractionContext.java           # Aggregation: LoadedDocument + ExtractedTablesResult
    ConsolidationContext.java        # Aggregation: LoadedDocument + ExtractedKeyValuesResult
    GraphBuildInputs.java            # Aggregation: all 5 results
    PipelineResult.java              # Output wrapper with quality report
    PipelineException.java           # Pipeline-specific exception
  agents/
    DocumentLoaderAgent.java
    TableExtractorAgent.java
    KeyValueExtractorAgent.java
    PageClassifierAgent.java
    KeyConsolidationAgent.java
    GraphBuilderAgent.java
  orchestrator/
    DocumentPipelineOrchestrator.java
```

### Agent dependency graph

```
DocumentRequest (input)
    │
    ▼
┌─────────────────────┐
│ DocumentLoaderAgent  │  Goal: LoadedDocument
└─────────┬───────────┘
          │
          ▼
┌─────────────────────┐
│ TableExtractorAgent  │  Goal: ExtractedTablesResult
└─────────┬───────────┘
          │
    ┌─────┴──────┐                    ← Parallel fork
    ▼            ▼
┌──────────┐ ┌──────────────┐
│ KVP      │ │ Classifier   │
│ Extractor│ │ Agent        │
│ Agent    │ │              │
└────┬─────┘ └──────┬───────┘
     │               │
     │  Goal:        │  Goal:
     │  Extracted    │  Classified
     │  KeyValues    │  PagesResult
     │  Result       │
     ▼               │              ← Parallel join
┌──────────────────┐ │
│ Consolidation    │ │
│ Agent            │ │
│                  │ │
│ Goal: Consoli-   │ │
│ datedKeyValues   │ │
└────────┬─────────┘ │
         │           │
         └─────┬─────┘
               ▼
┌─────────────────────┐
│ GraphBuilderAgent    │  Goal: DocumentGraph
└─────────────────────┘
```

Steps 3 (KVP extraction) and 4 (page classification) share the same inputs (`LoadedDocument` + `ExtractedTablesResult`) and have no interdependency — they execute in parallel.

---

## 4. Domain Type Changes

### Promoted records (extract from `DocumentProcessorAgentV2` inner classes)

These 5 records move from inner classes to `com.fiveive.agent.v3.domain` with identical fields:

| Record | Fields | Source (V2 inner class) |
|--------|--------|------------------------|
| `LoadedDocument` | `String pdfPath, int totalPages, List<PageContent> pages` | Line 89–93 |
| `ExtractedTablesResult` | `String pdfPath, List<ExtractedTable> allTables, Map<Integer, List<ExtractedTable>> tablesByPage` | Line 98–102 |
| `ExtractedKeyValuesResult` | `List<ExtractedKeyValuePairs> pairsByPage, Map<String, String> globalMetadata` | Line 107–110 |
| `ClassifiedPagesResult` | `Map<Integer, PageClassification> classifications` | Line 115–117 |
| `ConsolidatedKeyValuesResult` | `ConsolidatedDocument consolidatedDocument, Map<String, String> consolidatedMetadata` | Line 122–125 |

### New Aggregation types

Embabel's `Aggregation` interface enables the framework to auto-construct multi-input objects from the Blackboard. Three aggregation types bundle inputs for agents that need results from multiple prior stages.

**ExtractionContext** — Used by KeyValueExtractorAgent and PageClassifierAgent:
```java
public record ExtractionContext(
    LoadedDocument loadedDocument,
    ExtractedTablesResult extractedTables
) implements Aggregation {}
```

**ConsolidationContext** — Used by KeyConsolidationAgent:
```java
public record ConsolidationContext(
    LoadedDocument loadedDocument,
    ExtractedKeyValuesResult extractedKeyValues
) implements Aggregation {}
```

**GraphBuildInputs** — Used by GraphBuilderAgent:
```java
public record GraphBuildInputs(
    LoadedDocument loadedDocument,
    ExtractedTablesResult extractedTables,
    ExtractedKeyValuesResult extractedKeyValues,
    ClassifiedPagesResult classifiedPages,
    ConsolidatedKeyValuesResult consolidatedKeyValues
) implements Aggregation {}
```

### Pipeline output types

**PipelineResult** — Wraps the final output with quality metadata:
```java
public record PipelineResult(
    DocumentGraph documentGraph,
    List<String> qualityWarnings,
    Map<String, StageReport> stageReports,
    boolean hadPartialFailures
) {
    public record StageReport(
        String stageName,
        long durationMs,
        boolean succeeded,
        String qualityAssessment
    ) {}
}
```

**PipelineException** — Carries context about which stage failed:
```java
public class PipelineException extends RuntimeException {
    private final String failedStage;
    private final String lastCompletedStage;
    // constructor, getters
}
```

---

## 5. Agent Specifications

Each agent wraps an existing SOLID interface implementation. No business logic moves — agents add goal semantics, error handling, quality self-assessment, and logging.

### 5.1 DocumentLoaderAgent

| Attribute | Value |
|-----------|-------|
| **File** | `src/main/java/com/fiveive/agent/v3/agents/DocumentLoaderAgent.java` |
| **@Agent name** | `"document-loader"` |
| **@Agent description** | `"Loads and parses PDF documents, extracting raw page content and table regions"` |
| **Constructor deps** | `DocumentLoader documentLoader` |
| **Input type** | `DocumentRequest` |
| **Output type** | `LoadedDocument` |

**Action method:**
```java
@Action
@AchievesGoal(description = "Load a PDF document and produce page contents")
public LoadedDocument loadDocument(DocumentRequest request) {
    log.info("Loading document: {}", request.pdfPath());
    List<PageContent> pages = documentLoader.loadDocument(request.pdfPath());
    log.info("Loaded {} pages ({} with text, {} with table regions)",
        pages.size(),
        pages.stream().filter(p -> !p.rawText().isBlank()).count(),
        pages.stream().filter(p -> !p.tables().isEmpty()).count());
    return new LoadedDocument(request.pdfPath(), pages.size(), pages);
}
```

**Error handling:** Catches `DocumentLoader.DocumentLoadException` → re-throws as `PipelineException("document-loader", null, cause)`. No retry — file I/O failures are deterministic.

**Quality criteria:**
- `totalPages > 0` (document not empty)
- All pages have non-null `rawText` (may be blank for image-only pages)

**Failure modes & degraded operation:**
- File not found / corrupted / password-protected → fatal, pipeline cannot proceed
- This is the foundational stage; no degraded operation possible

---

### 5.2 TableExtractorAgent

| Attribute | Value |
|-----------|-------|
| **File** | `src/main/java/com/fiveive/agent/v3/agents/TableExtractorAgent.java` |
| **@Agent name** | `"table-extractor"` |
| **@Agent description** | `"Extracts tables from loaded documents using multi-strategy Tabula extraction"` |
| **Constructor deps** | `TableExtractor tableExtractor` |
| **Input type** | `LoadedDocument` |
| **Output type** | `ExtractedTablesResult` |

**Action method:**
```java
@Action
@AchievesGoal(description = "Extract all tables from the document")
public ExtractedTablesResult extractTables(LoadedDocument document) {
    log.info("Extracting tables from {} pages", document.totalPages());
    List<ExtractedTable> allTables = tableExtractor.extractAllTables(document.pdfPath());
    Map<Integer, List<ExtractedTable>> tablesByPage = allTables.stream()
        .collect(Collectors.groupingBy(ExtractedTable::pageNumber));
    long singleRow = allTables.stream().filter(ExtractedTable::isSingleRow).count();
    log.info("Found {} tables across {} pages ({} single-row)",
        allTables.size(), tablesByPage.size(), singleRow);
    return new ExtractedTablesResult(document.pdfPath(), allTables, tablesByPage);
}
```

**Error handling:** Tabula extraction is per-page internally. If the aggregate call throws, wrap in `PipelineException`. Zero tables is a valid result (text-heavy documents).

**Quality criteria:**
- Each `ExtractedTable` has `pageNumber > 0` and non-null `rows`
- Self-assessment: "Found N tables across M pages (K single-row)"

**Failure modes & degraded operation:**
- Tabula native library issues → RuntimeException at init (not runtime)
- Per-page failures inside Tabula → the existing `TabulaTableExtractor` handles internally; partial results returned

---

### 5.3 KeyValueExtractorAgent

| Attribute | Value |
|-----------|-------|
| **File** | `src/main/java/com/fiveive/agent/v3/agents/KeyValueExtractorAgent.java` |
| **@Agent name** | `"key-value-extractor"` |
| **@Agent description** | `"Extracts key-value pairs from document pages using vision-based LLM analysis"` |
| **Constructor deps** | `KeyValueExtractor keyValueExtractor` |
| **Input type** | `ExtractionContext` (Aggregation) |
| **Output type** | `ExtractedKeyValuesResult` |

**Action method:**
```java
@Action
@AchievesGoal(description = "Extract key-value pairs from all pages")
public ExtractedKeyValuesResult extractKeyValues(ExtractionContext context) {
    LoadedDocument doc = context.loadedDocument();
    ExtractedTablesResult tables = context.extractedTables();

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
        .filter(p -> !p.pairs().isEmpty()).count();
    log.info("Extracted KVPs from {}/{} pages, {} global metadata keys",
        pagesWithData, doc.totalPages(), globalMetadata.size());

    return new ExtractedKeyValuesResult(pairsByPage, globalMetadata);
}
```

**Error handling:**
- VLM service unavailable (no API key) → returns empty results for all pages (existing `VlmKeyValueExtractor` behavior)
- Rate limiting (HTTP 429) → `ClaudeVlmAdapter` retries per its `maxRetries` config; if all retries fail, per-page empty fallback
- PDF-to-image conversion failure → `IOException` caught internally; empty results for all pages

**Quality criteria:**
- Track `pagesWithData / totalPages` ratio
- Flag if ratio < 0.5 (more than half failed)
- Self-assessment: "Extracted KVPs from N/M pages, G global metadata keys"

**Failure modes & degraded operation:**
- VLM unavailable → all pages empty; orchestrator flags quality warning but continues pipeline
- Rate limit → partial results; quality warning
- This agent already degrades gracefully by design

---

### 5.4 PageClassifierAgent

| Attribute | Value |
|-----------|-------|
| **File** | `src/main/java/com/fiveive/agent/v3/agents/PageClassifierAgent.java` |
| **@Agent name** | `"page-classifier"` |
| **@Agent description** | `"Classifies document pages by content type using heuristics with LLM enhancement"` |
| **Constructor deps** | `PageClassifier pageClassifier` |
| **Input type** | `ExtractionContext` (Aggregation) |
| **Output type** | `ClassifiedPagesResult` |

**Action method:**
```java
@Action
@AchievesGoal(description = "Classify all pages by content type")
public ClassifiedPagesResult classifyPages(ExtractionContext context) {
    LoadedDocument doc = context.loadedDocument();
    ExtractedTablesResult tables = context.extractedTables();

    Map<Integer, Integer> tableCountByPage = new HashMap<>();
    tables.tablesByPage().forEach((page, list) -> tableCountByPage.put(page, list.size()));

    Map<Integer, PageClassification> classifications =
        pageClassifier.classifyAllPages(doc.pages(), tableCountByPage);

    log.info("Classified {} pages: {}", classifications.size(),
        classifications.values().stream()
            .collect(Collectors.groupingBy(c -> c, Collectors.counting())));

    return new ClassifiedPagesResult(classifications);
}
```

**Error handling:**
- LLM failures → `LlmEnhancedPageClassifier` catches internally, falls back to heuristic result
- Complete failure is extremely unlikely (heuristic classifier is pure Java with no external deps)

**Quality criteria:**
- All pages have classifications (no nulls)
- Track percentage classified as MIXED (high MIXED rate may indicate issues)

**Failure modes & degraded operation:**
- Complete LLM outage → all ambiguous pages stay MIXED (heuristic fallback always available)
- Most resilient agent — two tiers of fallback (LLM → heuristic → MIXED default)

---

### 5.5 KeyConsolidationAgent

| Attribute | Value |
|-----------|-------|
| **File** | `src/main/java/com/fiveive/agent/v3/agents/KeyConsolidationAgent.java` |
| **@Agent name** | `"key-consolidation"` |
| **@Agent description** | `"Consolidates key-value pairs across pages, resolving conflicts and producing unified metadata"` |
| **Constructor deps** | `@Nullable KeyConsolidationService keyConsolidationService` |
| **Input type** | `ConsolidationContext` (Aggregation) |
| **Output type** | `ConsolidatedKeyValuesResult` |

**Action method:**
```java
@Action
@AchievesGoal(description = "Consolidate extracted key-value pairs into unified metadata")
public ConsolidatedKeyValuesResult consolidateKeyValues(ConsolidationContext context) {
    LoadedDocument doc = context.loadedDocument();
    ExtractedKeyValuesResult kvResult = context.extractedKeyValues();

    if (keyConsolidationService == null) {
        log.info("Key consolidation skipped — service not available");
        return new ConsolidatedKeyValuesResult(null, kvResult.globalMetadata());
    }

    ConsolidatedDocument consolidated = keyConsolidationService.consolidate(
        doc.pdfPath(), kvResult.pairsByPage());

    Map<String, String> consolidatedMetadata = new HashMap<>();
    consolidated.globalMetadata().forEach((key, value) ->
        consolidatedMetadata.put(key, value.bestValue()));

    log.info("Consolidated {} keys: {} unanimous, {} auto-resolved, {} need review",
        consolidated.stats().totalKeys(),
        consolidated.stats().unanimousKeys(),
        consolidated.stats().consolidatedKeys() - consolidated.stats().unanimousKeys(),
        consolidated.stats().conflictingKeys());

    return new ConsolidatedKeyValuesResult(consolidated, consolidatedMetadata);
}
```

**Error handling:**
- Service null → passthrough with extracted global metadata (existing behavior)
- LLM normalizer rate limiting → `KeyConsolidationService` falls back to `RuleBasedKeyNormalizer` (existing behavior)
- Consolidation throws → catch, return passthrough result with warning

**Quality criteria:**
- Track `unanimousKeys / totalKeys` ratio
- Flag if `conflictingKeys > 20%` of total

**Failure modes & degraded operation:**
- Passthrough mode: if consolidation fails entirely, orchestrator continues with raw extracted metadata

---

### 5.6 GraphBuilderAgent

| Attribute | Value |
|-----------|-------|
| **File** | `src/main/java/com/fiveive/agent/v3/agents/GraphBuilderAgent.java` |
| **@Agent name** | `"graph-builder"` |
| **@Agent description** | `"Assembles all extraction results into a JSON document graph with quality validation"` |
| **Constructor deps** | `GraphBuilder graphBuilder`, `FeedbackLoop feedbackLoop` |
| **Input type** | `GraphBuildInputs` (Aggregation) |
| **Output type** | `DocumentGraph` |

**Action method:**
```java
@Action
@AchievesGoal(description = "Build the final DocumentGraph from all pipeline results")
public DocumentGraph buildDocumentGraph(GraphBuildInputs inputs) {
    // Use consolidated metadata if available, else extracted
    Map<String, String> finalMetadata =
        inputs.consolidatedKeyValues().consolidatedMetadata() != null
            ? inputs.consolidatedKeyValues().consolidatedMetadata()
            : inputs.extractedKeyValues().globalMetadata();

    DocumentGraph initialGraph = graphBuilder.buildGraph(
        inputs.loadedDocument().pdfPath(),
        inputs.loadedDocument().pages(),
        inputs.extractedTables().tablesByPage(),
        inputs.extractedKeyValues().pairsByPage(),
        inputs.classifiedPages().classifications(),
        finalMetadata);

    DocumentGraph refinedGraph = feedbackLoop.refine(initialGraph);
    String finalJson = graphBuilder.toJson(refinedGraph);

    log.info("Built graph: {} pages, {} global KV pairs, JSON length {}",
        refinedGraph.totalPages(), refinedGraph.globalKeyValues().size(),
        finalJson.length());

    return new DocumentGraph(
        refinedGraph.documentPath(),
        refinedGraph.totalPages(),
        refinedGraph.pages(),
        refinedGraph.globalKeyValues(),
        finalJson);
}
```

**Error handling:**
- JSON serialization failure → returns graph with `"{}"` (existing `DocumentGraphBuilder` behavior)
- Feedback loop bounded by `Config.maxIterations` (default 3) — no infinite loop risk

**Quality criteria:**
- Non-empty JSON representation
- Page count matches input
- Quality score from `feedbackLoop.needsRefinement()` check

**Failure modes & degraded operation:**
- Terminal agent. If it fails, pipeline result is lost.
- If feedback loop fails mid-iteration, last stable graph version is returned.

---

## 6. Orchestrator Design

### Design decision: Explicit sequencing, not GOAP

The Embabel GOAP planner excels for dynamic, branching workflows where the execution path isn't known upfront. In this pipeline, the order is fixed and deterministic — the only variation is whether consolidation is available and whether steps 3+4 run in parallel.

An explicit orchestrator provides:
1. Deterministic execution with clear logging
2. Parallel execution of independent steps (3+4)
3. Per-stage partial failure recovery
4. ConversationLogger session lifecycle management

Each individual agent still has `@AchievesGoal`, so they can be driven by the GOAP planner independently for future composition scenarios.

### Orchestrator: `DocumentPipelineOrchestrator`

**File:** `src/main/java/com/fiveive/agent/v3/orchestrator/DocumentPipelineOrchestrator.java`

```java
@Component
public class DocumentPipelineOrchestrator {

    private final DocumentLoaderAgent loaderAgent;
    private final TableExtractorAgent tableAgent;
    private final KeyValueExtractorAgent kvAgent;
    private final PageClassifierAgent classifierAgent;
    private final KeyConsolidationAgent consolidationAgent;
    private final GraphBuilderAgent graphAgent;

    // Constructor injects all 6 agents

    public PipelineResult processDocument(String pdfPath) {
        String sessionId = ConversationLogger.startSession(pdfPath);
        final int totalSteps = 6;
        List<String> warnings = new ArrayList<>();
        Map<String, PipelineResult.StageReport> reports = new LinkedHashMap<>();

        try {
            // === Step 1: Load Document (FATAL if fails) ===
            ConversationLogger.startStep(1, totalSteps, "DocumentLoader");
            long t0 = System.currentTimeMillis();
            LoadedDocument loaded = loaderAgent.loadDocument(new DocumentRequest(pdfPath));
            reports.put("document-loader", new StageReport("DocumentLoader",
                System.currentTimeMillis() - t0, true,
                "Loaded " + loaded.totalPages() + " pages"));
            ConversationLogger.endStep();

            // === Step 2: Extract Tables (FATAL if fails) ===
            ConversationLogger.startStep(2, totalSteps, "TableExtractor");
            t0 = System.currentTimeMillis();
            ExtractedTablesResult tables = tableAgent.extractTables(loaded);
            reports.put("table-extractor", new StageReport("TableExtractor",
                System.currentTimeMillis() - t0, true,
                "Found " + tables.allTables().size() + " tables"));
            ConversationLogger.endStep();

            // === Steps 3 & 4: Parallel — KVP Extraction + Classification ===
            ConversationLogger.startStep(3, totalSteps, "VLM-Extractor");
            t0 = System.currentTimeMillis();
            ExtractionContext extractionCtx = new ExtractionContext(loaded, tables);

            CompletableFuture<ExtractedKeyValuesResult> kvFuture =
                CompletableFuture.supplyAsync(() -> {
                    try {
                        return kvAgent.extractKeyValues(extractionCtx);
                    } catch (Exception e) {
                        log.warn("KVP extraction failed, using empty results: {}", e.getMessage());
                        return emptyKvResult();
                    }
                });

            CompletableFuture<ClassifiedPagesResult> classifyFuture =
                CompletableFuture.supplyAsync(() -> {
                    try {
                        return classifierAgent.classifyPages(extractionCtx);
                    } catch (Exception e) {
                        log.warn("Classification failed, using MIXED for all: {}", e.getMessage());
                        return defaultClassifications(loaded);
                    }
                });

            ExtractedKeyValuesResult keyValues = kvFuture.get(5, TimeUnit.MINUTES);
            ConversationLogger.endStep();

            ConversationLogger.startStep(4, totalSteps, "Classifier");
            ClassifiedPagesResult classifications = classifyFuture.get(2, TimeUnit.MINUTES);
            long parallelDuration = System.currentTimeMillis() - t0;
            reports.put("kv-extractor", new StageReport("VLM-Extractor",
                parallelDuration, true, "KVP extraction complete"));
            reports.put("page-classifier", new StageReport("Classifier",
                parallelDuration, true, "Classification complete"));
            ConversationLogger.endStep();

            // === Step 5: Consolidate (NON-FATAL) ===
            ConversationLogger.startStep(5, totalSteps, "Consolidator");
            t0 = System.currentTimeMillis();
            ConsolidatedKeyValuesResult consolidated;
            try {
                ConsolidationContext conCtx = new ConsolidationContext(loaded, keyValues);
                consolidated = consolidationAgent.consolidateKeyValues(conCtx);
            } catch (Exception e) {
                log.warn("Consolidation failed, using raw metadata: {}", e.getMessage());
                warnings.add("Consolidation failed: " + e.getMessage());
                consolidated = new ConsolidatedKeyValuesResult(null, keyValues.globalMetadata());
            }
            reports.put("consolidation", new StageReport("Consolidator",
                System.currentTimeMillis() - t0, true, "Consolidation complete"));
            ConversationLogger.endStep();

            // === Step 6: Build Graph (FATAL) ===
            ConversationLogger.startStep(6, totalSteps, "GraphBuilder");
            t0 = System.currentTimeMillis();
            GraphBuildInputs graphInputs = new GraphBuildInputs(
                loaded, tables, keyValues, classifications, consolidated);
            DocumentGraph graph = graphAgent.buildDocumentGraph(graphInputs);
            reports.put("graph-builder", new StageReport("GraphBuilder",
                System.currentTimeMillis() - t0, true, "Graph built"));
            ConversationLogger.endStep();

            return new PipelineResult(graph, warnings, reports, !warnings.isEmpty());

        } catch (Exception e) {
            throw new PipelineException("Pipeline failed", e);
        } finally {
            ConversationLogger.endSession();
        }
    }
}
```

### Partial failure handling summary

| Stage | Fatal? | On Failure |
|-------|--------|------------|
| 1. Document Loader | Yes | Pipeline stops — no document to process |
| 2. Table Extractor | Yes | Pipeline stops — downstream agents need table context |
| 3. KVP Extractor | No | Empty `ExtractedKeyValuesResult`; quality warning added |
| 4. Page Classifier | No | All pages classified as `MIXED`; quality warning added |
| 5. Consolidation | No | Passthrough with extracted metadata; quality warning added |
| 6. Graph Builder | Yes | Pipeline stops — no output to return |

---

## 7. ConversationLogger Adaptation

No changes needed to `ConversationLogger.java` or `logback-spring.xml`.

The existing API maps perfectly to the orchestrator's control flow:
- `ConversationLogger.startSession(pdfPath)` → called once by orchestrator
- `ConversationLogger.startStep(n, total, component)` → called before each agent invocation
- `ConversationLogger.endStep()` → called after each agent completes
- `ConversationLogger.endSession()` → called in finally block

MDC context (`sessionId`, `document`, `step`, `component`) propagates naturally because the orchestrator runs on the calling thread (direct method calls). The parallel steps 3+4 run in separate threads, but their MDC context is set by the orchestrator before and after the `CompletableFuture.get()` calls.

**Note for future AgentPlatform integration (Option B):** If agents are driven via `AgentPlatform.runAgentFrom()`, MDC will not propagate to the agent process threads automatically. At that point, a custom `ProcessOptions.listener` would need to copy MDC into child threads. This is a Phase 3 concern.

---

## 8. Configuration Changes

### New properties (additive, all optional with defaults)

```properties
# Multi-agent pipeline configuration
pipeline.parallel-extraction=true        # Run steps 3+4 in parallel
pipeline.kv-extraction-timeout-minutes=5 # Timeout for KVP extraction
pipeline.classification-timeout-minutes=2 # Timeout for classification
```

No changes to existing properties. The new properties are optional with sensible defaults.

### Future configuration (Phase 3)

```properties
# LLM role assignments for per-agent model selection
# embabel.models.roles.extraction=claude-sonnet-4-5
# embabel.models.roles.classification=claude-haiku-3-5
# embabel.models.roles.consolidation=claude-sonnet-4-5
```

---

## 9. Test Strategy

### Existing tests (38 total) — preservation plan

| Test Class | Tests | Impact | Action |
|-----------|-------|--------|--------|
| `DocumentProcessorAgentV2Test` | 8 | None in Phase 1 | Keep unchanged |
| `KeyConsolidationServiceTest` | 10 | None | Keep unchanged — tests service directly |
| `RuleBasedKeyNormalizerTest` | 4 | None | Keep unchanged |
| `DocumentProcessorCommandsV2Test` | 4 | Modify in Phase 2 | Keep in Phase 1 |
| `TabulaDocumentLoaderTest` | 2 | None | Keep unchanged |
| `HeuristicPageClassifierTest` | 5 | None | Keep unchanged |
| Integration tests (various) | 5 | None | Keep unchanged (skipped without API key) |

### New tests

#### Per-agent unit tests (6 files)

Each follows the existing manual-stub pattern (no Mockito, matching `DocumentProcessorAgentV2Test` conventions):

| Test File | What It Tests |
|-----------|--------------|
| `DocumentLoaderAgentTest` | Agent wraps `DocumentLoader` correctly; handles `DocumentLoadException`; quality assessment |
| `TableExtractorAgentTest` | Agent wraps `TableExtractor`; handles zero tables; groups by page correctly |
| `KeyValueExtractorAgentTest` | Agent wraps `KeyValueExtractor`; VLM unavailable fallback; global metadata merging; single-row table promotion |
| `PageClassifierAgentTest` | Agent wraps `PageClassifier`; all pages classified; no nulls in result |
| `KeyConsolidationAgentTest` | Null service passthrough; normal consolidation; failure fallback to passthrough |
| `GraphBuilderAgentTest` | Graph assembly with all inputs; feedback loop; JSON generation; null consolidated handling |

**Stub pattern (matching existing conventions):**
```java
static class StubDocumentLoader implements DocumentLoader {
    private final List<PageContent> pages;
    StubDocumentLoader(List<PageContent> pages) { this.pages = pages; }
    @Override public List<PageContent> loadDocument(String path) { return pages; }
    @Override public int getPageCount(String path) { return pages.size(); }
}
```

#### Orchestrator test (1 file)

`DocumentPipelineOrchestratorTest` — Uses stub agents, tests:
- Full pipeline with all stages succeeding
- Partial failure: KVP extraction fails → empty results, pipeline continues
- Partial failure: Classification fails → MIXED defaults, pipeline continues
- Partial failure: Consolidation fails → passthrough, pipeline continues
- ConversationLogger step count (6 steps tracked)
- PipelineResult quality warnings populated correctly

#### Integration test (1 file)

`MultiAgentPipelineIntegrationTest` — Full integration with real PDF using `HeuristicPageClassifier` and `MockKeyValueExtractor` (no LLM needed):
- Verifies end-to-end pipeline produces valid `DocumentGraph`
- Compares output structure to V2 agent output for equivalence

### Total new test files: 8

---

## 10. Migration Strategy

### Phase 1: Parallel structure (low risk)

Create the entire v3 package alongside v2. No existing code is deleted or modified.

1. Create `com.fiveive.agent.v3.domain` — 10 files (5 promoted records + 3 aggregations + PipelineResult + PipelineException)
2. Create `com.fiveive.agent.v3.agents` — 6 agent files
3. Create `com.fiveive.agent.v3.orchestrator` — 1 orchestrator file
4. Add `process-v3` shell command (new `@ShellMethod` in existing `DocumentProcessorCommandsV2` or separate shell component)
5. Write all 8 new test files
6. Verify: all 38 existing tests still pass, new tests pass, `process-v2` and `process-v3` produce identical output for same PDF

### Phase 2: Cutover

1. Modify `DocumentProcessorCommandsV2.processDocument()` to call `DocumentPipelineOrchestrator` instead of `DocumentProcessorAgentV2`
2. Add `@Deprecated` to `DocumentProcessorAgentV2`
3. Update `DocumentProcessorCommandsV2Test` to inject orchestrator
4. Remove `process-v3` shell command (v2 now uses the new architecture)

### Phase 3: Cleanup (optional, future)

1. Delete `DocumentProcessorAgentV2.java`
2. Delete `DocumentProcessorAgent.java` (V1)
3. Delete corresponding V1/V2 test files
4. Consider switching orchestrator to `AgentPlatform.runAgentFrom()` (Option B)
5. Consider adding `@Export` to agents for REST API exposure
6. Consider `Ai.withLlmByRole()` for per-agent model selection

---

## 11. File Inventory

### New files — Phase 1 (25 total: 17 main + 8 test)

**Domain types (10 files):**
| File | Purpose |
|------|---------|
| `src/main/java/com/fiveive/agent/v3/domain/LoadedDocument.java` | Promoted record |
| `src/main/java/com/fiveive/agent/v3/domain/ExtractedTablesResult.java` | Promoted record |
| `src/main/java/com/fiveive/agent/v3/domain/ExtractedKeyValuesResult.java` | Promoted record |
| `src/main/java/com/fiveive/agent/v3/domain/ClassifiedPagesResult.java` | Promoted record |
| `src/main/java/com/fiveive/agent/v3/domain/ConsolidatedKeyValuesResult.java` | Promoted record |
| `src/main/java/com/fiveive/agent/v3/domain/ExtractionContext.java` | Aggregation |
| `src/main/java/com/fiveive/agent/v3/domain/ConsolidationContext.java` | Aggregation |
| `src/main/java/com/fiveive/agent/v3/domain/GraphBuildInputs.java` | Aggregation |
| `src/main/java/com/fiveive/agent/v3/domain/PipelineResult.java` | Output wrapper |
| `src/main/java/com/fiveive/agent/v3/domain/PipelineException.java` | Exception |

**Agents (6 files):**
| File | Purpose |
|------|---------|
| `src/main/java/com/fiveive/agent/v3/agents/DocumentLoaderAgent.java` | Agent |
| `src/main/java/com/fiveive/agent/v3/agents/TableExtractorAgent.java` | Agent |
| `src/main/java/com/fiveive/agent/v3/agents/KeyValueExtractorAgent.java` | Agent |
| `src/main/java/com/fiveive/agent/v3/agents/PageClassifierAgent.java` | Agent |
| `src/main/java/com/fiveive/agent/v3/agents/KeyConsolidationAgent.java` | Agent |
| `src/main/java/com/fiveive/agent/v3/agents/GraphBuilderAgent.java` | Agent |

**Orchestrator (1 file):**
| File | Purpose |
|------|---------|
| `src/main/java/com/fiveive/agent/v3/orchestrator/DocumentPipelineOrchestrator.java` | Pipeline coordinator |

**Tests (8 files):**
| File | Purpose |
|------|---------|
| `src/test/java/com/fiveive/agent/v3/agents/DocumentLoaderAgentTest.java` | Unit test |
| `src/test/java/com/fiveive/agent/v3/agents/TableExtractorAgentTest.java` | Unit test |
| `src/test/java/com/fiveive/agent/v3/agents/KeyValueExtractorAgentTest.java` | Unit test |
| `src/test/java/com/fiveive/agent/v3/agents/PageClassifierAgentTest.java` | Unit test |
| `src/test/java/com/fiveive/agent/v3/agents/KeyConsolidationAgentTest.java` | Unit test |
| `src/test/java/com/fiveive/agent/v3/agents/GraphBuilderAgentTest.java` | Unit test |
| `src/test/java/com/fiveive/agent/v3/orchestrator/DocumentPipelineOrchestratorTest.java` | Orchestrator test |
| `src/test/java/com/fiveive/integration/MultiAgentPipelineIntegrationTest.java` | Integration test |

### Modified files — Phase 2

| File | Change |
|------|--------|
| `src/main/java/com/fiveive/shell/DocumentProcessorCommandsV2.java` | Inject orchestrator; switch `processDocument` to use it |
| `src/main/java/com/fiveive/agent/v2/DocumentProcessorAgentV2.java` | Add `@Deprecated` |
| `src/test/java/com/fiveive/shell/DocumentProcessorCommandsV2Test.java` | Update mocks |

### Deleted files — Phase 3 (optional)

| File | Reason |
|------|--------|
| `src/main/java/com/fiveive/agent/v2/DocumentProcessorAgentV2.java` | Replaced by multi-agent architecture |
| `src/main/java/com/fiveive/agent/DocumentProcessorAgent.java` | V1 agent, already superseded |
| `src/test/java/com/fiveive/agent/v2/DocumentProcessorAgentV2Test.java` | Replaced by per-agent tests |
| `src/test/java/com/fiveive/agent/DocumentProcessorAgentTest.java` | V1 test, already superseded |

---

## Appendix A: Key Reference Files

| File | Relevance |
|------|-----------|
| `src/main/java/com/fiveive/agent/v2/DocumentProcessorAgentV2.java` | Source of all business logic to extract; inner records to promote; orchestration to replicate |
| `src/main/java/com/fiveive/extraction/KeyValueExtractor.java` | Most complex interface — `extractFromPdf()` requires pdfPath + pages + tableCountByPage |
| `src/main/java/com/fiveive/extraction/impl/VlmKeyValueExtractor.java` | @Primary KVP extractor; graceful degradation patterns to preserve |
| `src/main/java/com/fiveive/classification/impl/LlmEnhancedPageClassifier.java` | @Primary classifier; decorator pattern over HeuristicPageClassifier |
| `src/main/java/com/fiveive/curation/service/KeyConsolidationService.java` | @Nullable pattern; LLM + rule-based fallback |
| `src/main/java/com/fiveive/logging/ConversationLogger.java` | Session/step lifecycle API the orchestrator must preserve |
| `src/main/java/com/fiveive/shell/DocumentProcessorCommandsV2.java` | Shell integration point; backward compatibility contract |
| `src/test/java/com/fiveive/agent/v2/DocumentProcessorAgentV2Test.java` | Test patterns to follow (manual stubs, real PDF path) |
| `docs/embabel.md` | Embabel framework API reference |
| `docs/key-consolidation-agent-design.md` | Curation layer architecture |
