# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

## Project Overview

5ive is a Spring Boot AI agent application built on the Embabel Agent Framework (v0.3.1). It uses Anthropic's Claude as the default LLM provider.

## Quick Start

```bash
# Start the interactive shell
./run.sh

# Or with API key
ANTHROPIC_API_KEY="your-key" ./run.sh
```

## Build Commands

Requires Java 21. Set JAVA_HOME if needed: `export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64`

```bash
# Compile
mvn clean compile

# Build (skip tests)
mvn clean install -DskipTests

# Run the application (requires ANTHROPIC_API_KEY for LLM features)
ANTHROPIC_API_KEY="$ANTHROPIC_API_KEY" mvn spring-boot:run

# Run tests
mvn test

# Run a single test
mvn test -Dtest=TestClassName#methodName
```

## Shell Commands

Once the shell is running:

```
# Table extraction (Tabula - no LLM required)
extract-tables /path/to/document.pdf
extract-page /path/to/document.pdf 5
analyze-pages /path/to/document.pdf

# Full document processing (V2 SOLID agent)
process-v2 /path/to/document.pdf output.json
show-json /path/to/document.pdf
```

## Architecture

- **Entry Point**: `com.fiveive.FiveiveApplication` - Standard Spring Boot application
- **Framework**: Embabel Agent Framework with Spring Boot 3.5.9 autoconfiguration
- **LLM Integration**: Anthropic Claude via `embabel-agent-starter-anthropic`
- **Shell Support**: Interactive shell via `embabel-agent-starter-shell`

### SOLID Agent Structure (V2)

```
extraction/          # Interfaces for data extraction
├── DocumentLoader   → TabulaDocumentLoader
├── TableExtractor   → TabulaTableExtractor
└── KeyValueExtractor → ClaudeKeyValueExtractor

classification/      # Page classification
└── PageClassifier   → HeuristicPageClassifier, LlmEnhancedPageClassifier

graph/               # Graph building and refinement
├── GraphBuilder     → DocumentGraphBuilder
└── FeedbackLoop     → QualityValidationFeedbackLoop

agent/v2/            # Orchestrator
└── DocumentProcessorAgentV2  (uses all above via DI)
```

## Configuration

- `application.properties` configures Spring AI and Embabel settings
- Default LLM model: `claude-sonnet-4-5`
- API key via environment variable: `ANTHROPIC_API_KEY`

## Maven Profiles

- `anthropic-models`: Activates when `ANTHROPIC_API_KEY` env var is set
- `openai-models`: Activates when `OPENAI_API_KEY` env var is set (adds OpenAI support)
