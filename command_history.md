# 5ive Project - Development History

This document captures the key decisions, commands, and implementation details from the development session.

## Session Overview

**Goal:** Build a document processing pipeline using Embabel Agent Framework with:
- Tabula-java for table extraction
- Claude LLM for key-value pair extraction
- Feedback loop for quality validation
- JSON graph output

**Test Document:** `/home/jpvel/Workspace/tabula-java/src/test/resources/technology/tabula/Al Mazaya - 2024 .pdf`

---

## Phase 1: Research & Understanding

### Embabel Framework Research

```bash
# Explored Embabel API via jar inspection
jar -tf ~/.m2/repository/com/embabel/agent/embabel-agent-api/0.3.1/embabel-agent-api-0.3.1.jar | grep "\.class$"

# Checked Ai interface methods
javap -classpath ~/.m2/repository/com/embabel/agent/embabel-agent-api/0.3.1/embabel-agent-api-0.3.1.jar com.embabel.agent.api.common.Ai

# Checked PromptRunner methods
javap -classpath ~/.m2/repository/com/embabel/agent/embabel-agent-api/0.3.1/embabel-agent-api-0.3.1.jar com.embabel.agent.api.common.PromptRunnerOperations
```

### Key Embabel API Discoveries

- `@Agent` - Marks class as an agent
- `@Action` - Defines individual actions
- `@AchievesGoal` - Marks terminal action
- `Ai.withDefaultLlm()` - Returns `PromptRunner`
- `PromptRunner.generateText(prompt)` - Generate text
- `PromptRunner.createObject(prompt, Class)` - Generate typed object
- `PromptRunner.createObjectIfPossible(prompt, Class)` - Generate or return null

---

## Phase 2: Initial Implementation

### Build Commands

```bash
# Set Java 21
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk-amd64

# Compile
mvn clean compile

# Run tests
mvn test -Dtest=DocumentProcessorAgentTest

# Run specific test
mvn test -Dtest=DocumentProcessorAgentV2Test
```

### Initial Agent Structure

Created monolithic `DocumentProcessorAgent.java` with 5 actions:
1. `loadDocument` - Load PDF using Tabula
2. `extractTables` - Extract tables using Tabula
3. `extractKeyValuePairs` - Extract KV pairs using Claude
4. `classifyPages` - Classify page content types
5. `buildDocumentGraph` - Build final JSON graph (@AchievesGoal)

---

## Phase 3: SOLID Refactoring

### Interfaces Created

| Interface | Responsibility |
|-----------|----------------|
| `DocumentLoader` | Load and parse PDF documents |
| `TableExtractor` | Extract tables from PDFs |
| `KeyValueExtractor` | Extract key-value pairs (LLM) |
| `PageClassifier` | Classify pages by content type |
| `GraphBuilder` | Assemble final document graph |
| `FeedbackLoop` | Validate and refine extractions |

### Implementations Created

| Implementation | Interface | Technology |
|----------------|-----------|------------|
| `TabulaDocumentLoader` | DocumentLoader | PDFBox + Tabula |
| `TabulaTableExtractor` | TableExtractor | Tabula-java |
| `ClaudeKeyValueExtractor` | KeyValueExtractor | Claude LLM |
| `HeuristicPageClassifier` | PageClassifier | Rule-based |
| `LlmEnhancedPageClassifier` | PageClassifier | Heuristic + Claude |
| `DocumentGraphBuilder` | GraphBuilder | Jackson JSON |
| `QualityValidationFeedbackLoop` | FeedbackLoop | Quality scoring |

### V2 Agent

`DocumentProcessorAgentV2` - Orchestrator that uses dependency injection for all components.

---

## Phase 4: Shell & Launch Scripts

### Shell Commands Created

```
extract-tables <pdf>        # Extract tables using Tabula
extract-page <pdf> <n>      # Extract from specific page
analyze-pages <pdf>         # Show page analysis
process-v2 <pdf> [out.json] # Full V2 pipeline
show-json <pdf>             # Display JSON graph
```

### Run Script

```bash
# Created run.sh with:
# - Auto Java 21 detection
# - .env file loading for API key
# - Banner and status messages

./run.sh  # Start the shell
```

### Java 21 Detection Logic

```bash
# Script searches these locations in order:
/usr/lib/jvm/java-21-openjdk-amd64
/usr/lib/jvm/java-21
/usr/lib/jvm/temurin-21-jdk-amd64
/usr/lib/jvm/zulu-21
$JAVA_HOME (if version >= 21)
```

---

## Phase 5: Security & Configuration

### API Key Management

```bash
# Created .env file (gitignored)
echo 'ANTHROPIC_API_KEY=sk-ant-...' > .env

# Created .gitignore to exclude secrets
cat > .gitignore << 'EOF'
.env
.env.local
*.env
target/
*.log
EOF
```

### Run script loads .env automatically:
```bash
if [ -f ".env" ]; then
    export $(grep -v '^#' .env | xargs)
fi
```

---

## Test Results

### Al Mazaya 2024 PDF Analysis

```
Total Pages: 61
Tables Extracted: 65
Single-row Tables: 3

Page Classifications:
- MIXED: 54 pages
- TABLE_HEAVY: 5 pages
- COVER: 1 page
- EMPTY: 1 page
```

### Test Commands

```bash
# Unit tests (no LLM required)
mvn test -Dtest=DocumentProcessorAgentTest
mvn test -Dtest=DocumentProcessorAgentV2Test

# Integration tests (requires ANTHROPIC_API_KEY)
ANTHROPIC_API_KEY="..." mvn test -Dtest=DocumentProcessorAgentIntegrationTest
```

---

## Git History

```bash
# Initial commit (pre-existing)
93bf82f Add CLAUDE.md with project guidance for Claude Code

# Implementation commit
git add CLAUDE.md .gitignore 5ive embabel.md pom.xml run.sh src/
git commit -m "Add SOLID document processor with Embabel Agent Framework"
# Result: 1cbaa27
```

---

## Project Structure (Final)

```
5ive/
├── run.sh                    # Launch script
├── 5ive                      # Quick launcher (symlink-able)
├── .env                      # API key (gitignored)
├── .gitignore
├── pom.xml
├── CLAUDE.md                 # Project guidance
├── embabel.md                # Embabel patterns documentation
├── command_history.md        # This file
└── src/
    ├── main/java/com/fiveive/
    │   ├── FiveiveApplication.java
    │   ├── agent/
    │   │   ├── DocumentProcessorAgent.java      # Original
    │   │   └── v2/DocumentProcessorAgentV2.java # SOLID version
    │   ├── extraction/
    │   │   ├── DocumentLoader.java
    │   │   ├── TableExtractor.java
    │   │   ├── KeyValueExtractor.java
    │   │   └── impl/
    │   │       ├── TabulaDocumentLoader.java
    │   │       ├── TabulaTableExtractor.java
    │   │       └── ClaudeKeyValueExtractor.java
    │   ├── classification/
    │   │   ├── PageClassifier.java
    │   │   └── impl/
    │   │       ├── HeuristicPageClassifier.java
    │   │       └── LlmEnhancedPageClassifier.java
    │   ├── graph/
    │   │   ├── GraphBuilder.java
    │   │   ├── FeedbackLoop.java
    │   │   └── impl/
    │   │       ├── DocumentGraphBuilder.java
    │   │       └── QualityValidationFeedbackLoop.java
    │   ├── domain/
    │   │   ├── DocumentRequest.java
    │   │   ├── PageContent.java
    │   │   ├── ExtractedTable.java
    │   │   ├── ExtractedKeyValuePairs.java
    │   │   └── DocumentGraph.java
    │   ├── service/
    │   │   └── TabulaExtractionService.java
    │   └── shell/
    │       ├── DocumentProcessorCommands.java
    │       └── DocumentProcessorCommandsV2.java
    └── test/java/com/fiveive/agent/
        ├── DocumentProcessorAgentTest.java
        ├── DocumentProcessorAgentIntegrationTest.java
        └── v2/DocumentProcessorAgentV2Test.java
```

---

## Key Dependencies

| Dependency | Version | Purpose |
|------------|---------|---------|
| Spring Boot | 3.5.9 | Application framework |
| Embabel Agent | 0.3.1 | AI agent framework |
| Tabula | 1.0.6-SNAPSHOT | PDF table extraction |
| PDFBox | 3.0.4 | PDF processing |
| Spring AI (Anthropic) | 1.1.1 | Claude integration |

---

## Useful Commands Reference

```bash
# Start interactive shell
./run.sh

# Build without tests
mvn clean install -DskipTests

# Run all tests
mvn test

# Check Java version
java -version

# Find Java installations
ls -la /usr/lib/jvm/

# View git log
git log --oneline

# Check staged files
git status
```
