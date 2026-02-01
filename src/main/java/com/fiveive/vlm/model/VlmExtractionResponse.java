package com.fiveive.vlm.model;

/**
 * Response object from VLM extraction operations.
 * Contains the extracted data along with metadata about the extraction.
 *
 * @param <T> The type of the extracted data
 */
public record VlmExtractionResponse<T>(
    /**
     * The extracted and parsed data object.
     */
    T data,

    /**
     * Raw text response from the VLM.
     */
    String rawResponse,

    /**
     * Number of input tokens used (includes image tokens).
     */
    int inputTokensUsed,

    /**
     * Number of output tokens generated.
     */
    int outputTokensUsed,

    /**
     * Time taken for the extraction in milliseconds.
     */
    long latencyMs,

    /**
     * The model that was actually used for extraction.
     */
    String modelUsed,

    /**
     * Whether the extraction was successful.
     */
    boolean success,

    /**
     * Error message if extraction failed, null otherwise.
     */
    String errorMessage,

    /**
     * Page number from the request for correlation.
     */
    int pageNumber
) {
    /**
     * Create a successful response.
     */
    public static <T> VlmExtractionResponse<T> success(
            T data,
            String rawResponse,
            int inputTokensUsed,
            int outputTokensUsed,
            long latencyMs,
            String modelUsed,
            int pageNumber) {
        return new VlmExtractionResponse<>(
            data, rawResponse, inputTokensUsed, outputTokensUsed,
            latencyMs, modelUsed, true, null, pageNumber
        );
    }

    /**
     * Create a failed response.
     */
    public static <T> VlmExtractionResponse<T> failure(
            String errorMessage,
            long latencyMs,
            int pageNumber) {
        return new VlmExtractionResponse<>(
            null, null, 0, 0,
            latencyMs, null, false, errorMessage, pageNumber
        );
    }

    /**
     * Create a failed response with partial data.
     */
    public static <T> VlmExtractionResponse<T> partialFailure(
            String rawResponse,
            String errorMessage,
            int inputTokensUsed,
            int outputTokensUsed,
            long latencyMs,
            String modelUsed,
            int pageNumber) {
        return new VlmExtractionResponse<>(
            null, rawResponse, inputTokensUsed, outputTokensUsed,
            latencyMs, modelUsed, false, errorMessage, pageNumber
        );
    }
}
