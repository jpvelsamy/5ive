package com.fiveive.agent.v3.domain;

import com.fiveive.curation.model.ConsolidatedDocument;

import java.util.Map;

/**
 * Result of key consolidation — unified metadata with conflict resolution.
 *
 * @param consolidatedDocument Full consolidated document with audit trail (null if service unavailable)
 * @param consolidatedMetadata Simple key-value map of best values for downstream use
 */
public record ConsolidatedKeyValuesResult(
    ConsolidatedDocument consolidatedDocument,
    Map<String, String> consolidatedMetadata
) {}
