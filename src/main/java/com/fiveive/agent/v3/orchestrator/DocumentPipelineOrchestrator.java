package com.fiveive.agent.v3.orchestrator;

import com.fiveive.agent.v3.agents.*;
import com.fiveive.agent.v3.domain.*;
import com.fiveive.domain.DocumentGraph;
import com.fiveive.domain.DocumentGraph.PageClassification;
import com.fiveive.domain.DocumentRequest;
import com.fiveive.domain.ExtractedKeyValuePairs;
import com.fiveive.logging.ConversationLogger;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.util.*;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Coordinates the multi-agent document processing pipeline.
 *
 * <p>Execution order:
 * <ol>
 *   <li>DocumentLoaderAgent (fatal)</li>
 *   <li>TableExtractorAgent (fatal)</li>
 *   <li>KeyValueExtractorAgent + PageClassifierAgent (parallel, non-fatal)</li>
 *   <li>KeyConsolidationAgent (non-fatal)</li>
 *   <li>GraphBuilderAgent (fatal)</li>
 * </ol>
 */
@Component
public class DocumentPipelineOrchestrator {

    private static final Logger log = LoggerFactory.getLogger(DocumentPipelineOrchestrator.class);

    private final DocumentLoaderAgent loaderAgent;
    private final TableExtractorAgent tableAgent;
    private final KeyValueExtractorAgent kvAgent;
    private final PageClassifierAgent classifierAgent;
    private final KeyConsolidationAgent consolidationAgent;
    private final GraphBuilderAgent graphAgent;

    public DocumentPipelineOrchestrator(
            DocumentLoaderAgent loaderAgent,
            TableExtractorAgent tableAgent,
            KeyValueExtractorAgent kvAgent,
            PageClassifierAgent classifierAgent,
            KeyConsolidationAgent consolidationAgent,
            GraphBuilderAgent graphAgent) {
        this.loaderAgent = loaderAgent;
        this.tableAgent = tableAgent;
        this.kvAgent = kvAgent;
        this.classifierAgent = classifierAgent;
        this.consolidationAgent = consolidationAgent;
        this.graphAgent = graphAgent;
    }

    /**
     * Process a document through the full multi-agent pipeline.
     *
     * @param pdfPath Path to the PDF file
     * @return PipelineResult containing the document graph and quality metadata
     */
    public PipelineResult processDocument(String pdfPath) {
        // If a session is already active (started by shell command), reuse it
        boolean ownSession = !ConversationLogger.hasActiveSession();
        if (ownSession) {
            ConversationLogger.startSession(pdfPath);
        }
        final int totalSteps = 6;
        List<String> warnings = new ArrayList<>();
        Map<String, PipelineResult.StageReport> reports = new LinkedHashMap<>();

        try {
            // === Step 1: Load Document (FATAL) ===
            ConversationLogger.startStep(1, totalSteps, "DocumentLoader");
            long t0 = System.currentTimeMillis();
            LoadedDocument loaded = loaderAgent.loadDocument(new DocumentRequest(pdfPath));
            reports.put("document-loader", new PipelineResult.StageReport(
                "DocumentLoader", System.currentTimeMillis() - t0, true,
                "Loaded " + loaded.totalPages() + " pages"));
            ConversationLogger.endStep();

            // === Step 2: Extract Tables (FATAL) ===
            ConversationLogger.startStep(2, totalSteps, "TableExtractor");
            t0 = System.currentTimeMillis();
            ExtractedTablesResult tables = tableAgent.extractTables(loaded);
            reports.put("table-extractor", new PipelineResult.StageReport(
                "TableExtractor", System.currentTimeMillis() - t0, true,
                "Found " + tables.allTables().size() + " tables"));
            ConversationLogger.endStep();

            // === Steps 3 & 4: Parallel — KVP Extraction + Classification (NON-FATAL) ===
            ExtractionContext extractionCtx = new ExtractionContext(loaded, tables);

            ConversationLogger.startStep(3, totalSteps, "VLM-Extractor");
            t0 = System.currentTimeMillis();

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

            ExtractedKeyValuesResult keyValues;
            try {
                keyValues = kvFuture.get(5, TimeUnit.MINUTES);
            } catch (Exception e) {
                log.warn("KVP extraction timed out or failed: {}", e.getMessage());
                warnings.add("KVP extraction failed: " + e.getMessage());
                keyValues = emptyKvResult();
            }
            long parallelDuration = System.currentTimeMillis() - t0;
            boolean kvSucceeded = warnings.isEmpty();
            reports.put("kv-extractor", new PipelineResult.StageReport(
                "VLM-Extractor", parallelDuration, kvSucceeded,
                kvSucceeded ? "KVP extraction complete" : "KVP extraction failed — using empty results"));
            ConversationLogger.endStep();

            ConversationLogger.startStep(4, totalSteps, "Classifier");
            ClassifiedPagesResult classifications;
            try {
                classifications = classifyFuture.get(2, TimeUnit.MINUTES);
            } catch (Exception e) {
                log.warn("Classification timed out or failed: {}", e.getMessage());
                warnings.add("Classification failed: " + e.getMessage());
                classifications = defaultClassifications(loaded);
            }
            boolean classifySucceeded = !warnings.stream().anyMatch(w -> w.startsWith("Classification"));
            reports.put("page-classifier", new PipelineResult.StageReport(
                "Classifier", System.currentTimeMillis() - t0, classifySucceeded,
                classifySucceeded ? "Classification complete" : "Classification failed — using MIXED defaults"));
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
            boolean conSucceeded = !warnings.stream().anyMatch(w -> w.startsWith("Consolidation"));
            reports.put("consolidation", new PipelineResult.StageReport(
                "Consolidator", System.currentTimeMillis() - t0, conSucceeded,
                conSucceeded ? "Consolidation complete" : "Consolidation failed — using raw metadata"));
            ConversationLogger.endStep();

            // === Step 6: Build Graph (FATAL) ===
            ConversationLogger.startStep(6, totalSteps, "GraphBuilder");
            t0 = System.currentTimeMillis();
            GraphBuildInputs graphInputs = new GraphBuildInputs(
                loaded, tables, keyValues, classifications, consolidated);
            DocumentGraph graph = graphAgent.buildDocumentGraph(graphInputs);
            reports.put("graph-builder", new PipelineResult.StageReport(
                "GraphBuilder", System.currentTimeMillis() - t0, true,
                "Built graph with " + graph.totalPages() + " pages"));
            ConversationLogger.endStep();

            return new PipelineResult(graph, warnings, reports, !warnings.isEmpty());

        } catch (Exception e) {
            log.error("Pipeline failed: {}", e.getMessage(), e);
            throw new PipelineException("pipeline", e);
        } finally {
            if (ownSession) {
                ConversationLogger.endSession();
            }
        }
    }

    private ExtractedKeyValuesResult emptyKvResult() {
        return new ExtractedKeyValuesResult(List.of(), Map.of());
    }

    private ClassifiedPagesResult defaultClassifications(LoadedDocument loaded) {
        Map<Integer, PageClassification> defaults = loaded.pages().stream()
            .collect(Collectors.toMap(
                p -> p.pageNumber(),
                p -> PageClassification.MIXED));
        return new ClassifiedPagesResult(defaults);
    }
}
