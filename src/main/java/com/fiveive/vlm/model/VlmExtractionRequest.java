package com.fiveive.vlm.model;

import java.util.Objects;

/**
 * Request object for VLM extraction operations.
 * Contains all necessary parameters for a single image extraction.
 */
public record VlmExtractionRequest(
    /**
     * Raw image bytes (PNG, JPEG, GIF, or WebP).
     */
    byte[] imageData,

    /**
     * MIME type of the image (e.g., "image/png", "image/jpeg").
     */
    String mediaType,

    /**
     * The extraction prompt describing what to extract from the image.
     */
    String prompt,

    /**
     * Optional system prompt for additional instructions.
     */
    String systemPrompt,

    /**
     * Maximum tokens for the output response.
     */
    int maxOutputTokens,

    /**
     * Temperature for response generation (0.0 - 1.0).
     */
    double temperature,

    /**
     * Model identifier (e.g., "claude-sonnet-4-5").
     */
    String modelId,

    /**
     * Page number for tracking (1-indexed).
     */
    int pageNumber,

    /**
     * Source document path for reference.
     */
    String sourceDocument
) {
    public VlmExtractionRequest {
        Objects.requireNonNull(imageData, "imageData cannot be null");
        Objects.requireNonNull(mediaType, "mediaType cannot be null");
        Objects.requireNonNull(prompt, "prompt cannot be null");
        if (maxOutputTokens <= 0) {
            throw new IllegalArgumentException("maxOutputTokens must be positive");
        }
        if (temperature < 0.0 || temperature > 1.0) {
            throw new IllegalArgumentException("temperature must be between 0.0 and 1.0");
        }
    }

    /**
     * Create a builder for VlmExtractionRequest.
     */
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private byte[] imageData;
        private String mediaType = "image/png";
        private String prompt;
        private String systemPrompt;
        private int maxOutputTokens = 4096;
        private double temperature = 0.2;
        private String modelId = "claude-sonnet-4-5-20250929";
        private int pageNumber = 1;
        private String sourceDocument;

        public Builder imageData(byte[] imageData) {
            this.imageData = imageData;
            return this;
        }

        public Builder mediaType(String mediaType) {
            this.mediaType = mediaType;
            return this;
        }

        public Builder prompt(String prompt) {
            this.prompt = prompt;
            return this;
        }

        public Builder systemPrompt(String systemPrompt) {
            this.systemPrompt = systemPrompt;
            return this;
        }

        public Builder maxOutputTokens(int maxOutputTokens) {
            this.maxOutputTokens = maxOutputTokens;
            return this;
        }

        public Builder temperature(double temperature) {
            this.temperature = temperature;
            return this;
        }

        public Builder modelId(String modelId) {
            this.modelId = modelId;
            return this;
        }

        public Builder pageNumber(int pageNumber) {
            this.pageNumber = pageNumber;
            return this;
        }

        public Builder sourceDocument(String sourceDocument) {
            this.sourceDocument = sourceDocument;
            return this;
        }

        public VlmExtractionRequest build() {
            return new VlmExtractionRequest(
                imageData, mediaType, prompt, systemPrompt,
                maxOutputTokens, temperature, modelId,
                pageNumber, sourceDocument
            );
        }
    }
}
