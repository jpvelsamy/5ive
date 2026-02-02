package com.fiveive.curation.model;

/**
 * Methods used to consolidate conflicting values.
 */
public enum ConsolidationMethod {
    /**
     * All pages agree on the same value - highest confidence.
     */
    UNANIMOUS,

    /**
     * Selected the most frequently occurring value.
     */
    MAJORITY_VOTE,

    /**
     * Selected based on page authority (cover page > table heavy > text heavy).
     */
    AUTHORITY_BASED,

    /**
     * Selected the longest/most complete value.
     */
    LONGEST_VALUE,

    /**
     * Selected the first occurrence in the document.
     */
    FIRST_OCCURRENCE,

    /**
     * Claude LLM was used to arbitrate between conflicting values.
     */
    LLM_ARBITRATION,

    /**
     * A human manually selected the value.
     */
    MANUAL_OVERRIDE
}
