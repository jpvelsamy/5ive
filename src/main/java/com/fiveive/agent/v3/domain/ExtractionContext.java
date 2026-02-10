package com.fiveive.agent.v3.domain;

/**
 * Bundles the inputs needed by KeyValueExtractorAgent and PageClassifierAgent.
 * Both agents need a LoadedDocument and ExtractedTablesResult.
 *
 * @param loadedDocument   The loaded document with page contents
 * @param extractedTables  The extracted tables grouped by page
 */
public record ExtractionContext(
    LoadedDocument loadedDocument,
    ExtractedTablesResult extractedTables
) {}
