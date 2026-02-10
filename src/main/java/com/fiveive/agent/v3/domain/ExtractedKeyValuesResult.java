package com.fiveive.agent.v3.domain;

import com.fiveive.domain.ExtractedKeyValuePairs;

import java.util.List;
import java.util.Map;

/**
 * Result of key-value extraction — pairs from each page plus document-level metadata.
 *
 * @param pairsByPage    Per-page extraction results
 * @param globalMetadata Document-wide key-value pairs identified across pages
 */
public record ExtractedKeyValuesResult(
    List<ExtractedKeyValuePairs> pairsByPage,
    Map<String, String> globalMetadata
) {}
