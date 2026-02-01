package com.fiveive.vlm.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Configuration properties for VLM extraction services.
 * Loaded from application.properties with prefix "vlm".
 */
@Configuration
@ConfigurationProperties(prefix = "vlm")
public class VlmConfiguration {

    /**
     * Claude-specific configuration.
     */
    private ClaudeConfig claude = new ClaudeConfig();

    /**
     * Batch processing configuration.
     */
    private BatchConfig batch = new BatchConfig();

    public ClaudeConfig getClaude() {
        return claude;
    }

    public void setClaude(ClaudeConfig claude) {
        this.claude = claude;
    }

    public BatchConfig getBatch() {
        return batch;
    }

    public void setBatch(BatchConfig batch) {
        this.batch = batch;
    }

    /**
     * Claude-specific configuration.
     */
    public static class ClaudeConfig {
        /**
         * API key for Claude. Can also use ANTHROPIC_API_KEY env var.
         */
        private String apiKey;

        /**
         * Default model to use for vision extraction.
         */
        private String defaultModel = "claude-sonnet-4-5-20250929";

        /**
         * Default maximum output tokens.
         */
        private int defaultMaxOutputTokens = 4096;

        /**
         * Default temperature for generation.
         */
        private double defaultTemperature = 0.2;

        /**
         * Request timeout in seconds.
         */
        private int timeoutSeconds = 120;

        /**
         * Maximum retries on transient failures.
         */
        private int maxRetries = 3;

        public String getApiKey() {
            return apiKey;
        }

        public void setApiKey(String apiKey) {
            this.apiKey = apiKey;
        }

        public String getDefaultModel() {
            return defaultModel;
        }

        public void setDefaultModel(String defaultModel) {
            this.defaultModel = defaultModel;
        }

        public int getDefaultMaxOutputTokens() {
            return defaultMaxOutputTokens;
        }

        public void setDefaultMaxOutputTokens(int defaultMaxOutputTokens) {
            this.defaultMaxOutputTokens = defaultMaxOutputTokens;
        }

        public double getDefaultTemperature() {
            return defaultTemperature;
        }

        public void setDefaultTemperature(double defaultTemperature) {
            this.defaultTemperature = defaultTemperature;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds = timeoutSeconds;
        }

        public int getMaxRetries() {
            return maxRetries;
        }

        public void setMaxRetries(int maxRetries) {
            this.maxRetries = maxRetries;
        }
    }

    /**
     * Batch processing configuration.
     */
    public static class BatchConfig {
        /**
         * Number of images to process in parallel.
         * Default is 1 (sequential processing).
         */
        private int batchSize = 1;

        public int getBatchSize() {
            return batchSize;
        }

        public void setBatchSize(int batchSize) {
            this.batchSize = batchSize;
        }
    }
}
