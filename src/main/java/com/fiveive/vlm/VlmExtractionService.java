package com.fiveive.vlm;

import com.fiveive.vlm.model.VlmExtractionRequest;
import com.fiveive.vlm.model.VlmExtractionResponse;
import com.fiveive.vlm.model.VlmBatchExtractionRequest;
import com.fiveive.vlm.model.VlmBatchExtractionResponse;

/**
 * Vision Language Model (VLM) extraction service interface.
 * Provides abstraction for extracting structured data from images using vision-capable LLMs.
 *
 * <p>Implementations:
 * <ul>
 *   <li>{@link com.fiveive.vlm.adapter.ClaudeVlmAdapter} - Claude SDK implementation</li>
 * </ul>
 */
public interface VlmExtractionService {

    /**
     * Extract structured data from a single image.
     *
     * @param request The extraction request containing image and prompt
     * @param responseType The expected response type class
     * @param <T> The type of the extracted data
     * @return Extraction response with parsed data and metadata
     */
    <T> VlmExtractionResponse<T> extract(VlmExtractionRequest request, Class<T> responseType);

    /**
     * Extract raw text response from an image.
     *
     * @param request The extraction request containing image and prompt
     * @return Extraction response with raw text
     */
    VlmExtractionResponse<String> extractText(VlmExtractionRequest request);

    /**
     * Extract data from multiple images in batch.
     * Respects the configured batch size for parallel processing.
     *
     * @param request The batch extraction request
     * @param responseType The expected response type class for each extraction
     * @param <T> The type of the extracted data
     * @return Batch response containing results for all images
     */
    <T> VlmBatchExtractionResponse<T> extractBatch(VlmBatchExtractionRequest request, Class<T> responseType);

    /**
     * Check if the VLM service is properly configured and available.
     *
     * @return true if the service can accept requests
     */
    boolean isAvailable();

    /**
     * Get the name of the underlying VLM provider.
     *
     * @return Provider name (e.g., "Claude", "GPT-4V")
     */
    String getProviderName();
}
