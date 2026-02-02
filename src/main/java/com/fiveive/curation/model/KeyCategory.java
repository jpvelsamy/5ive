package com.fiveive.curation.model;

/**
 * Categories for classifying extracted keys.
 * Used for applying category-specific consolidation strategies.
 */
public enum KeyCategory {
    /**
     * Document-level metadata: company name, document type, title, etc.
     */
    METADATA,

    /**
     * Financial data: amounts, totals, balances, reserves, etc.
     */
    FINANCIAL,

    /**
     * Date-related: dates, periods, fiscal years, quarters, etc.
     */
    DATE,

    /**
     * Identifiers: IDs, codes, references, account numbers, etc.
     */
    IDENTIFIER,

    /**
     * Uncategorized keys.
     */
    UNKNOWN
}
