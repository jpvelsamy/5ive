package com.fiveive.agent.v3.domain;

import com.fiveive.domain.DocumentGraph.PageClassification;

import java.util.Map;

/**
 * Result of page classification — each page categorized by content type.
 *
 * @param classifications Map from page number to its classification
 */
public record ClassifiedPagesResult(
    Map<Integer, PageClassification> classifications
) {}
