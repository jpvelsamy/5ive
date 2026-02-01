package com.fiveive.vlm.model;

import java.util.List;
import java.util.Objects;

/**
 * Request object for batch VLM extraction operations.
 * Contains multiple images to process with shared configuration.
 */
public record VlmBatchExtractionRequest(
    /**
     * List of image data with their page numbers.
     */
    List<ImagePage> images,

    /**
     * The extraction prompt (shared across all images).
     */
    String prompt,

    /**
     * Optional system prompt for additional instructions.
     */
    String systemPrompt,

    /**
     * Maximum tokens for each output response.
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
     * Source document path for reference.
     */
    String sourceDocument
) {
    public VlmBatchExtractionRequest {
        Objects.requireNonNull(images, "images cannot be null");
        Objects.requireNonNull(prompt, "prompt cannot be null");
        if (images.isEmpty()) {
            throw new IllegalArgumentException("images cannot be empty");
        }
    }

    /**
     * Represents a single image page in a batch.
     */
    public record ImagePage(
        byte[] imageData,
        String mediaType,
        int pageNumber
    ) {
        public ImagePage {
            Objects.requireNonNull(imageData, "imageData cannot be null");
            Objects.requireNonNull(mediaType, "mediaType cannot be null");
        }
    }

    /**
     * Create a builder for VlmBatchExtractionRequest.
     */
    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private List<ImagePage> images;
        private String prompt;
        private String systemPrompt;
        private int maxOutputTokens = 4096;
        private double temperature = 0.2;
        private String modelId = "claude-sonnet-4-5-20250929";
        private String sourceDocument;

        public Builder images(List<ImagePage> images) {
            this.images = images;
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

        public Builder sourceDocument(String sourceDocument) {
            this.sourceDocument = sourceDocument;
            return this;
        }

        public VlmBatchExtractionRequest build() {
            return new VlmBatchExtractionRequest(
                images, prompt, systemPrompt,
                maxOutputTokens, temperature, modelId, sourceDocument
            );
        }
    }
}
