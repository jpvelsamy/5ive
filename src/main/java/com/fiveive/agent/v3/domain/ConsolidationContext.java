package com.fiveive.agent.v3.domain;

/**
 * Bundles the inputs needed by KeyConsolidationAgent.
 *
 * @param loadedDocument    The loaded document (for document path and page count)
 * @param extractedKeyValues The extracted key-value pairs to consolidate
 */
public record ConsolidationContext(
    LoadedDocument loadedDocument,
    ExtractedKeyValuesResult extractedKeyValues
) {}
