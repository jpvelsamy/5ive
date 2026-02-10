# Prompt #15 — Add API Key Parameter to process-v2 Command

**Date**: 2026-02-10

## User Prompt

> I would like to revise the process v2 command to accept the claude api key part of the command in addition to the current capability it has. Can you please change the code and also run unit tests before signing off from your side. and please store this prompt under docs folder in the project

## Changes Made

### `ClaudeVlmAdapter.java`
- Added `updateApiKey(String newApiKey)` method for runtime API key override
- Reinitializes the HTTP client when a valid key is provided
- Ignores null/blank values with warning log

### `DocumentProcessorCommandsV2.java`
- Added `ClaudeVlmAdapter` as constructor dependency
- Added `--api-key` / `-k` optional parameter to `process-v2` command
- Changed `pdfPath` and `outputPath` to named options (`--path`/`-p`, `--output`/`-o`) for Spring Shell compatibility
- Calls `vlmAdapter.updateApiKey()` before processing when key is provided
- Key persists for the shell session (subsequent commands reuse it)

### `application.properties`
- Added `ANTHROPIC_API_KEY=` empty fallback property so the app starts without the env var
- Embabel's `AnthropicModelsConfig` requires `@Value("${ANTHROPIC_API_KEY}")` without a default; the empty property satisfies this while the env var takes priority when set

### New Test Files
- `ClaudeVlmAdapterUpdateApiKeyTest.java` — Unit tests for `updateApiKey()` behavior
- `DocumentProcessorCommandsV2Test.java` — Unit tests for shell command parameter handling

## Usage

```shell
# With named options (all named params)
process-v2 --api-key sk-ant-api03-... --path /path/to/doc.pdf --output output.json

# Short forms
process-v2 -k sk-ant-api03-... -p /path/to/doc.pdf -o output.json

# Without API key (existing behavior, uses env var)
process-v2 --path /path/to/doc.pdf --output output.json

# Positional args still work without --api-key
process-v2 /path/to/doc.pdf output.json
```

## Known Limitation

The `--api-key` parameter updates the VLM adapter (primary API consumer). Spring AI components (LLM-enhanced page classifier, LLM key normalizer) still rely on the `ANTHROPIC_API_KEY` environment variable set at startup. These components have graceful fallbacks (heuristic classification, rule-based normalization).

## Outcome

- All 48 tests pass (0 failures)
- 10 new test cases added (6 adapter + 4 shell command)
- App starts without `ANTHROPIC_API_KEY` env var (fixed startup crash)
