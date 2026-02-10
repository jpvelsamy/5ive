package com.fiveive.agent.v3.domain;

/**
 * Bundles all pipeline results needed by GraphBuilderAgent to produce the final DocumentGraph.
 *
 * @param loadedDocument      The loaded document with page contents
 * @param extractedTables     All extracted tables
 * @param extractedKeyValues  All extracted key-value pairs
 * @param classifiedPages     Page classifications
 * @param consolidatedKeyValues Consolidated metadata
 */
public record GraphBuildInputs(
    LoadedDocument loadedDocument,
    ExtractedTablesResult extractedTables,
    ExtractedKeyValuesResult extractedKeyValues,
    ClassifiedPagesResult classifiedPages,
    ConsolidatedKeyValuesResult consolidatedKeyValues
) {}
