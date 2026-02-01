package com.fiveive.vlm.model;

import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Response object for batch VLM extraction operations.
 * Contains results for all images in the batch along with aggregate statistics.
 *
 * @param <T> The type of the extracted data
 */
public record VlmBatchExtractionResponse<T>(
    /**
     * Individual responses for each image, keyed by page number.
     */
    Map<Integer, VlmExtractionResponse<T>> responses,

    /**
     * Total number of images processed.
     */
    int totalProcessed,

    /**
     * Number of successful extractions.
     */
    int successCount,

    /**
     * Number of failed extractions.
     */
    int failureCount,

    /**
     * Total input tokens used across all extractions.
     */
    int totalInputTokens,

    /**
     * Total output tokens used across all extractions.
     */
    int totalOutputTokens,

    /**
     * Total time taken for all extractions in milliseconds.
     */
    long totalLatencyMs,

    /**
     * Source document path.
     */
    String sourceDocument
) {
    /**
     * Get all successful responses.
     */
    public List<VlmExtractionResponse<T>> getSuccessfulResponses() {
        return responses.values().stream()
            .filter(VlmExtractionResponse::success)
            .collect(Collectors.toList());
    }

    /**
     * Get all failed responses.
     */
    public List<VlmExtractionResponse<T>> getFailedResponses() {
        return responses.values().stream()
            .filter(r -> !r.success())
            .collect(Collectors.toList());
    }

    /**
     * Get response for a specific page.
     */
    public VlmExtractionResponse<T> getResponseForPage(int pageNumber) {
        return responses.get(pageNumber);
    }

    /**
     * Check if all extractions were successful.
     */
    public boolean isAllSuccessful() {
        return failureCount == 0;
    }

    /**
     * Get average latency per image.
     */
    public long getAverageLatencyMs() {
        return totalProcessed > 0 ? totalLatencyMs / totalProcessed : 0;
    }

    /**
     * Create a batch response from individual responses.
     */
    public static <T> VlmBatchExtractionResponse<T> fromResponses(
            List<VlmExtractionResponse<T>> responseList,
            String sourceDocument) {

        Map<Integer, VlmExtractionResponse<T>> responseMap = responseList.stream()
            .collect(Collectors.toMap(
                VlmExtractionResponse::pageNumber,
                r -> r,
                (a, b) -> b // Keep last in case of duplicates
            ));

        int successCount = (int) responseList.stream().filter(VlmExtractionResponse::success).count();
        int failureCount = responseList.size() - successCount;

        int totalInputTokens = responseList.stream()
            .mapToInt(VlmExtractionResponse::inputTokensUsed)
            .sum();

        int totalOutputTokens = responseList.stream()
            .mapToInt(VlmExtractionResponse::outputTokensUsed)
            .sum();

        long totalLatencyMs = responseList.stream()
            .mapToLong(VlmExtractionResponse::latencyMs)
            .sum();

        return new VlmBatchExtractionResponse<>(
            responseMap,
            responseList.size(),
            successCount,
            failureCount,
            totalInputTokens,
            totalOutputTokens,
            totalLatencyMs,
            sourceDocument
        );
    }
}
