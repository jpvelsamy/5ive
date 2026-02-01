# Claude KVP (Key-Value Pair) Extraction API Documentation

This document details how key-value pairs are extracted from PDF documents using Claude's vision capabilities.

## Two Extraction Approaches

| Approach | Implementation | Status |
|----------|---------------|--------|
| **VLM (Vision)** | `ClaudeVlmAdapter` | **Working** (API verified) |
| Text-based (Legacy) | `ClaudeKeyValueExtractor` + Embabel Ai | Deprecated |

---

## Implementation Status

| Component | Status | Notes |
|-----------|--------|-------|
| `ClaudeVlmAdapter` | **Working** | Direct HTTP to Claude API |
| `PdfToImageConverter` | **Working** | PDFBox-based, 150 DPI |
| `VlmExtractionRequest/Response` | **Working** | Builder pattern, validated |
| `VlmConfiguration` | **Working** | Spring Boot properties binding |
| `ExtractedKeyValuePairs` | **Fixed** | Added `ParagraphSummary` record |
| `VlmKeyValueExtractor` | **Not Integrated** | Exists but not wired into pipeline |
| Batch Processing | **Implemented** | Sequential only (batch-size=1) |

### Known Issues

1. ~~**Schema Mismatch**: Claude returns `paragraphSummaries` as objects `{section, summary}` but `ExtractedKeyValuePairs` expects `List<String>`.~~ **FIXED** - Added `ParagraphSummary` record.

2. ~~**Pipeline Integration**: `VlmKeyValueExtractor` is not yet integrated into `DocumentProcessorAgentV2`.~~ **FIXED** - Added `extractFromPdf()` to interface, wired into pipeline.

---

## Test Results (2026-02-01)

**Test File:** `Al_Mazaya_2024_10pages.pdf` (10 pages from source document)

| Test | Status | Latency | Input Tokens | Output Tokens |
|------|--------|---------|--------------|---------------|
| testServiceAvailable | PASSED | - | - | - |
| testSinglePageTextExtraction | PASSED | 4,017 ms | 1,582 | 80 |
| testKvpExtraction | PASSED* | 22,327 ms | 1,667 | 887 |

*KVP extraction returns correct data but JSON deserialization to `ExtractedKeyValuePairs` fails due to schema mismatch.

---

# VLM Extraction (Recommended)

## Architecture Overview

```
┌─────────────────────────────────────────────────────────────────────────────┐
│                    VLM-Based KVP Extraction Flow                            │
├─────────────────────────────────────────────────────────────────────────────┤
│                                                                              │
│  PDF Document                                                                │
│        │                                                                     │
│        ▼                                                                     │
│  ┌─────────────────────────┐                                                │
│  │  PdfToImageConverter    │  ← Converts PDF pages to PNG images            │
│  │  convertPage()          │     using PDFBox (150 DPI default)             │
│  └───────────┬─────────────┘                                                │
│              │                                                              │
│              ▼                                                              │
│  ┌─────────────────────────┐                                                │
│  │  VlmExtractionRequest   │  ← Contains: imageData, prompt, maxTokens,    │
│  │  (Builder Pattern)      │     temperature, modelId, pageNumber          │
│  └───────────┬─────────────┘                                                │
│              │                                                              │
│              ▼                                                              │
│  ┌─────────────────────────┐                                                │
│  │  ClaudeVlmAdapter       │  ← Direct HTTP to Claude API                  │
│  │  extract()              │     (bypasses Embabel framework)              │
│  └───────────┬─────────────┘                                                │
│              │                                                              │
│              ▼                                                              │
│  ┌─────────────────────────┐                                                │
│  │  POST api.anthropic.com │  ← Request body with base64 image             │
│  │  /v1/messages           │     + extraction prompt                        │
│  └───────────┬─────────────┘                                                │
│              │                                                              │
│              ▼                                                              │
│  ┌─────────────────────────┐                                                │
│  │  VlmExtractionResponse  │  ← Contains: data, rawResponse,               │
│  │                         │     inputTokensUsed, outputTokensUsed,        │
│  │                         │     latencyMs, success/error                  │
│  └─────────────────────────┘                                                │
│                                                                              │
└─────────────────────────────────────────────────────────────────────────────┘
```

---

## Component Details

### 1. VlmExtractionService (Interface)

**File:** `src/main/java/com/fiveive/vlm/VlmExtractionService.java`

```java
public interface VlmExtractionService {
    // Single image extraction
    <T> VlmExtractionResponse<T> extract(VlmExtractionRequest request, Class<T> responseType);

    // Raw text extraction
    VlmExtractionResponse<String> extractText(VlmExtractionRequest request);

    // Batch extraction (respects batch size config)
    <T> VlmBatchExtractionResponse<T> extractBatch(VlmBatchExtractionRequest request, Class<T> responseType);

    boolean isAvailable();
    String getProviderName();
}
```

---

### 2. ClaudeVlmAdapter (Implementation)

**File:** `src/main/java/com/fiveive/vlm/adapter/ClaudeVlmAdapter.java`

**Responsibilities:**
- Direct HTTP calls to Claude API (no Embabel dependency)
- Base64 encoding of images
- JSON request/response handling
- Token usage tracking
- Batch processing with configurable parallelism

**Key Method: `extract()`**

```java
@Override
public <T> VlmExtractionResponse<T> extract(VlmExtractionRequest request, Class<T> responseType) {
    // 1. Build JSON request body with base64 image
    String requestBody = buildRequestBody(request);

    // 2. Send HTTP POST to Claude API
    HttpRequest httpRequest = HttpRequest.newBuilder()
        .uri(URI.create("https://api.anthropic.com/v1/messages"))
        .header("x-api-key", apiKey)
        .header("anthropic-version", "2023-06-01")
        .POST(HttpRequest.BodyPublishers.ofString(requestBody))
        .build();

    HttpResponse<String> response = httpClient.send(httpRequest, ...);

    // 3. Parse response and extract text content
    JsonNode responseJson = objectMapper.readTree(response.body());
    String rawResponse = extractTextFromResponse(responseJson);

    // 4. Deserialize to target type
    T data = objectMapper.readValue(extractJsonFromResponse(rawResponse), responseType);

    return VlmExtractionResponse.success(data, rawResponse, inputTokens, outputTokens, ...);
}
```

---

### 3. Request/Response Models

**VlmExtractionRequest** (`src/main/java/com/fiveive/vlm/model/VlmExtractionRequest.java`)

```java
public record VlmExtractionRequest(
    byte[] imageData,           // PNG/JPEG image bytes
    String mediaType,           // "image/png", "image/jpeg"
    String prompt,              // Full extraction prompt
    String systemPrompt,        // Optional system instructions
    int maxOutputTokens,        // Max response tokens (default: 4096)
    double temperature,         // 0.0-1.0 (default: 0.2)
    String modelId,             // "claude-sonnet-4-5-20250929"
    int pageNumber,             // For tracking
    String sourceDocument       // PDF path reference
) {}
```

**VlmExtractionResponse** (`src/main/java/com/fiveive/vlm/model/VlmExtractionResponse.java`)

```java
public record VlmExtractionResponse<T>(
    T data,                     // Parsed response object
    String rawResponse,         // Raw text from Claude
    int inputTokensUsed,        // Includes image tokens
    int outputTokensUsed,       // Response tokens
    long latencyMs,             // Request duration
    String modelUsed,           // Actual model used
    boolean success,            // Success/failure flag
    String errorMessage,        // Error details if failed
    int pageNumber              // For correlation
) {}
```

---

### 4. PDF to Image Conversion

**File:** `src/main/java/com/fiveive/vlm/util/PdfToImageConverter.java`

```java
@Component
public class PdfToImageConverter {
    private static final float DEFAULT_DPI = 150f;
    private static final String DEFAULT_FORMAT = "PNG";

    // Convert single page
    public PageImage convertPage(String pdfPath, int pageNumber) throws IOException;

    // Convert all pages
    public List<PageImage> convertAllPages(String pdfPath) throws IOException;

    // Convert page range
    public List<PageImage> convertPageRange(String pdfPath, int start, int end) throws IOException;

    public record PageImage(
        int pageNumber,
        byte[] imageData,
        String mediaType,
        int width,
        int height
    ) {}
}
```

---

### 5. Configuration

**File:** `src/main/resources/application.properties`

```properties
# VLM Claude Settings
vlm.claude.api-key=${ANTHROPIC_API_KEY}
vlm.claude.default-model=claude-sonnet-4-5-20250929
vlm.claude.default-max-output-tokens=4096
vlm.claude.default-temperature=0.2
vlm.claude.timeout-seconds=120
vlm.claude.max-retries=3

# Batch Processing
vlm.batch.batch-size=1    # Number of parallel requests (1 = sequential)
```

**Configuration Class:** `src/main/java/com/fiveive/vlm/config/VlmConfiguration.java`

---

### 6. Claude API Request Format

```json
{
  "model": "claude-sonnet-4-5-20250929",
  "max_tokens": 4096,
  "system": "You are a document analysis assistant...",
  "messages": [
    {
      "role": "user",
      "content": [
        {
          "type": "image",
          "source": {
            "type": "base64",
            "media_type": "image/png",
            "data": "<base64-encoded-image>"
          }
        },
        {
          "type": "text",
          "text": "Analyze this PDF page and extract key-value pairs..."
        }
      ]
    }
  ]
}
```

---

### 7. Vision Extraction Prompt

```
Analyze this PDF page image and extract all key-value pairs, form fields, and important information.

Focus on:
1. Form fields (label: value pairs) - look for fields with labels and filled values
2. Important metadata (dates, names, IDs, amounts, account numbers)
3. Key information from text paragraphs
4. Header/footer information that appears consistent

Return a JSON object with this exact structure:
{
  "pageNumber": <page number>,
  "pairs": {
    "key1": "value1",
    "key2": "value2"
  },
  "formFields": [
    {"label": "Field Name", "value": "Field Value", "fieldType": "text|date|number|checkbox"}
  ],
  "paragraphSummaries": [
    "Key fact or sentence from the page"
  ]
}

Important:
- Extract actual values you see in the image, not placeholders
- Use the exact text/numbers as they appear
- Include currency symbols and units where present
- For dates, preserve the original format
- Return valid JSON only, no markdown formatting
```

---

## Usage Examples

### Single Page Extraction

```java
@Autowired
private VlmExtractionService vlmService;

@Autowired
private PdfToImageConverter pdfConverter;

public ExtractedKeyValuePairs extractFromPage(String pdfPath, int pageNumber) {
    // Convert PDF page to image
    PageImage pageImage = pdfConverter.convertPage(pdfPath, pageNumber);

    // Build request
    VlmExtractionRequest request = VlmExtractionRequest.builder()
        .imageData(pageImage.imageData())
        .mediaType(pageImage.mediaType())
        .prompt(EXTRACTION_PROMPT)
        .maxOutputTokens(4096)
        .temperature(0.2)
        .pageNumber(pageNumber)
        .sourceDocument(pdfPath)
        .build();

    // Extract
    VlmExtractionResponse<ExtractedKeyValuePairs> response =
        vlmService.extract(request, ExtractedKeyValuePairs.class);

    if (response.success()) {
        log.info("Extracted {} pairs in {}ms using {} tokens",
            response.data().pairs().size(),
            response.latencyMs(),
            response.inputTokensUsed() + response.outputTokensUsed());
        return response.data();
    } else {
        log.error("Extraction failed: {}", response.errorMessage());
        return emptyResult(pageNumber);
    }
}
```

### Batch Extraction

```java
public List<ExtractedKeyValuePairs> extractFromPdf(String pdfPath) {
    // Convert all pages to images
    List<PageImage> pageImages = pdfConverter.convertAllPages(pdfPath);

    // Build batch request
    List<VlmBatchExtractionRequest.ImagePage> images = pageImages.stream()
        .map(img -> new VlmBatchExtractionRequest.ImagePage(
            img.imageData(), img.mediaType(), img.pageNumber()))
        .toList();

    VlmBatchExtractionRequest batchRequest = VlmBatchExtractionRequest.builder()
        .images(images)
        .prompt(EXTRACTION_PROMPT)
        .maxOutputTokens(4096)
        .sourceDocument(pdfPath)
        .build();

    // Execute batch (respects vlm.batch.batch-size config)
    VlmBatchExtractionResponse<ExtractedKeyValuePairs> response =
        vlmService.extractBatch(batchRequest, ExtractedKeyValuePairs.class);

    log.info("Batch complete: {}/{} successful, {} total tokens",
        response.successCount(), response.totalProcessed(),
        response.totalInputTokens() + response.totalOutputTokens());

    return response.getSuccessfulResponses().stream()
        .map(VlmExtractionResponse::data)
        .toList();
}
```

---

## Token Usage Estimates

| Content | Approximate Tokens |
|---------|-------------------|
| PNG image (A4 @ 150 DPI) | ~1,500-3,000 |
| Extraction prompt | ~200 |
| System prompt | ~100 |
| **Typical input total** | **~2,000-3,500** |
| Typical output (per page) | ~300-800 |

---

## Error Handling

The adapter handles these scenarios:

1. **API Key Missing** → `isAvailable()` returns false
2. **HTTP Error** → Returns `VlmExtractionResponse.failure()` with error message
3. **JSON Parse Error** → Returns `partialFailure()` with raw response preserved
4. **Timeout** → Configurable via `vlm.claude.timeout-seconds`

---

## Files Summary

| Component | File |
|-----------|------|
| Interface | `src/main/java/com/fiveive/vlm/VlmExtractionService.java` |
| Adapter | `src/main/java/com/fiveive/vlm/adapter/ClaudeVlmAdapter.java` |
| Request | `src/main/java/com/fiveive/vlm/model/VlmExtractionRequest.java` |
| Response | `src/main/java/com/fiveive/vlm/model/VlmExtractionResponse.java` |
| Batch Request | `src/main/java/com/fiveive/vlm/model/VlmBatchExtractionRequest.java` |
| Batch Response | `src/main/java/com/fiveive/vlm/model/VlmBatchExtractionResponse.java` |
| Config | `src/main/java/com/fiveive/vlm/config/VlmConfiguration.java` |
| PDF Converter | `src/main/java/com/fiveive/vlm/util/PdfToImageConverter.java` |
| KVP Extractor | `src/main/java/com/fiveive/extraction/impl/VlmKeyValueExtractor.java` |
| Tests (Standalone) | `src/test/java/com/fiveive/vlm/ClaudeVlmStandaloneTest.java` |
| Tests (Spring) | `src/test/java/com/fiveive/vlm/ClaudeVlmAdapterTest.java` |

---

# Legacy Text-Based Extraction (Deprecated)

The original implementation used Embabel's `Ai` interface with raw text extraction. This approach has been deprecated in favor of VLM extraction because:

1. **Text extraction loses formatting** - Table layouts, spatial relationships lost
2. **Embabel abstraction limits control** - Can't set temperature, max tokens directly
3. **No vision capabilities** - Can't read scanned documents or images embedded in PDFs

See the legacy implementation in:
- `src/main/java/com/fiveive/extraction/impl/ClaudeKeyValueExtractor.java`

---

# TODO: Pending Implementation Tasks

## High Priority

1. ~~**Fix `ExtractedKeyValuePairs` Schema**~~ **DONE**
   - Added `ParagraphSummary` record with `section` and `summary` fields
   - **File:** `src/main/java/com/fiveive/domain/ExtractedKeyValuePairs.java`

2. ~~**Integrate VLM into Document Processing Pipeline**~~ **DONE**
   - Added `extractFromPdf()` default method to `KeyValueExtractor` interface
   - `VlmKeyValueExtractor` overrides with vision-based extraction
   - `DocumentProcessorAgentV2` now calls `extractFromPdf()` with PDF path
   - Integration test verified: 10/10 pages extracted successfully

## Medium Priority

3. **Add Parallel Batch Processing**
   - Current: `vlm.batch.batch-size=1` (sequential)
   - Implement concurrent extraction with configurable parallelism
   - Add rate limiting to avoid API throttling

4. **Improve Prompt Engineering**
   - Current prompt works but returns richer structure than expected
   - Consider moving prompts to YAML configuration (like other prompts)

## Low Priority

5. **Add Caching Layer**
   - Cache extracted results by PDF hash + page number
   - Avoid re-extraction of unchanged documents

6. **Add Metrics/Observability**
   - Track token usage per document
   - Log extraction success rates
   - Expose metrics for monitoring

---

# Changelog

| Date | Change |
|------|--------|
| 2026-02-01 | Initial VLM implementation with `ClaudeVlmAdapter` |
| 2026-02-01 | Fixed model ID: `claude-sonnet-4-5-20250929` |
| 2026-02-01 | Verified API connectivity and extraction (tests passing) |
| 2026-02-01 | Documented schema mismatch issue with `paragraphSummaries` |
| 2026-02-01 | Fixed schema: Added `ParagraphSummary` record to `ExtractedKeyValuePairs` |
| 2026-02-01 | Integrated VLM into pipeline: Added `extractFromPdf()` to interface |
| 2026-02-01 | Integration test verified: 10/10 pages, 18K input + 9K output tokens |
