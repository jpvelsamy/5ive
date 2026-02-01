# Conversation Prompts History

This file captures the prompts used in conversations with Claude to build and evolve this project.

## Protocol (Auto-Save)

**Claude automatically saves ALL substantive prompts from the user.**

- **Save:** Immediately when prompt is received (before starting work)
- **Update:** After task completion (add outcome + files changed)
- **Skip:** Single-word responses, clarifications, meta-conversation

### Entry Format
```markdown
### Prompt N: [Brief Title]
**Date:** YYYY-MM-DD
**Status:** In Progress → Completed
**Outcome:** [What was generated/changed]

> [Exact prompt text]

**Files Changed:**
- file1.java
```

---

## Session 1: Initial Implementation

### Prompt 1: Core Architecture & Agent Design
**Date:** ~2025 (Initial Development)
**Outcome:** Created the complete SOLID architecture with Embabel agents, Tabula integration, Claude LLM extraction, and feedback loop

> Now can we how to use embabel to use tabula-java as a primary table data extraction agent, claude as key-value pair extraction agent. Go through each of the pages and extract key information from forms, paragraphs and tables that have only one row and create a json graph out of constantly running through the documents in a closed feedback loop built using embabel. Generate the embabel code and test agent flow using the document present under /home/jpvel/Workspace/tabula-java/src/test/resources/technology/tabula/Al Mazaya - 2024 .pdf

**Files Created:**
- `src/main/java/com/fiveive/agent/DocumentProcessorAgent.java` - Original monolithic agent
- `src/main/java/com/fiveive/agent/v2/DocumentProcessorAgentV2.java` - SOLID refactored version
- `src/main/java/com/fiveive/extraction/` - Extraction interfaces and implementations
- `src/main/java/com/fiveive/classification/` - Page classification logic
- `src/main/java/com/fiveive/graph/` - Graph building and feedback loop
- `src/main/java/com/fiveive/domain/` - Domain models
- `src/main/java/com/fiveive/service/TabulaExtractionService.java`
- `src/main/java/com/fiveive/shell/` - Shell commands
- `run.sh` - Launch script
- `pom.xml` - Maven configuration with dependencies

**Key Decisions:**
- Used Tabula-java for PDF table extraction (no LLM required)
- Used Claude for key-value pair extraction and page classification
- Implemented feedback loop with quality scoring
- Created both shell commands for testing and programmatic API

---

### Prompt 2: SOLID Refactoring
**Date:** ~2025 (Initial Development)
**Outcome:** Refactored monolithic agent into separate interfaces and implementations following SOLID principles

> Refactor the Document processor agent code that is currently a monolity into separate classes that follow SOLID principles

**Files Created:**
- `src/main/java/com/fiveive/extraction/DocumentLoader.java` - Interface (SRP)
- `src/main/java/com/fiveive/extraction/TableExtractor.java` - Interface (SRP)
- `src/main/java/com/fiveive/extraction/KeyValueExtractor.java` - Interface (SRP)
- `src/main/java/com/fiveive/extraction/impl/TabulaDocumentLoader.java` - Implementation
- `src/main/java/com/fiveive/extraction/impl/TabulaTableExtractor.java` - Implementation
- `src/main/java/com/fiveive/extraction/impl/ClaudeKeyValueExtractor.java` - Implementation
- `src/main/java/com/fiveive/classification/PageClassifier.java` - Interface (SRP)
- `src/main/java/com/fiveive/classification/impl/HeuristicPageClassifier.java` - Implementation
- `src/main/java/com/fiveive/classification/impl/LlmEnhancedPageClassifier.java` - Implementation
- `src/main/java/com/fiveive/graph/GraphBuilder.java` - Interface (SRP)
- `src/main/java/com/fiveive/graph/FeedbackLoop.java` - Interface (SRP)
- `src/main/java/com/fiveive/graph/impl/DocumentGraphBuilder.java` - Implementation
- `src/main/java/com/fiveive/graph/impl/QualityValidationFeedbackLoop.java` - Implementation
- `src/main/java/com/fiveive/agent/v2/DocumentProcessorAgentV2.java` - Orchestrator using DI

**SOLID Principles Applied:**
- **S**ingle Responsibility: Each interface handles one concern
- **O**pen/Closed: New extractors/classifiers can be added without modifying existing code
- **L**iskov Substitution: Implementations are interchangeable
- **I**nterface Segregation: Small, focused interfaces
- **D**ependency Inversion: Agent depends on abstractions, not concrete implementations

---

### Prompt 3: Extract Prompts to YAML Configuration
**Date:** ~2025 (Initial Development)
**Outcome:** Moved all hardcoded LLM prompts into separate YAML files organized by use case, with code references for traceability

> Ensure that you move all the prompts that are hardcoded inside the code into yaml files that are seperate for separate usecases and also ensure that the yaml file has necessary loopback references to the code

**Files Created:**
- `src/main/resources/prompts/extraction-prompts.yaml` - Key-value extraction prompts
- `src/main/resources/prompts/classification-prompts.yaml` - Page classification prompts
- `src/main/resources/prompts/validation-prompts.yaml` - Feedback loop validation prompts

**YAML Structure:**
```yaml
prompts:
  - id: extraction.keyvalue.page
    name: Page Key-Value Extraction
    description: ...
    codeReference: "com.fiveive.extraction.impl.ClaudeKeyValueExtractor#buildExtractionPrompt"
    sourceFile: "src/main/java/com/fiveive/extraction/impl/ClaudeKeyValueExtractor.java"
    sourceLine: 105
    template: |
      Extract key-value pairs...
    variables:
      pageNumber:
        type: Integer
        required: true
    modelSettings:
      temperature: 0.2
      maxTokens: 1000
```

**Key Features:**
- Prompts organized by use case (extraction, classification, validation)
- Code references point back to where prompts are used (`codeReference`, `sourceFile`, `sourceLine`)
- Variable definitions with types and requirements
- Model settings (temperature, maxTokens) per prompt
- Tags for categorization
- Version tracking per prompt

---

### Prompt 4: [Add next prompt here]
**Date:**
**Outcome:**

> [Prompt text]

**Files Changed:**
-

---

## Session 2: [Date]

### Prompt N: [Title]
**Date:**
**Outcome:**

> [Prompt text]

**Files Changed:**
-

---

## Quick Reference: Key Prompts by Feature

| Feature | Prompt # | Summary |
|---------|----------|---------|
| Core Agent Architecture | 1 | Tabula + Claude + Embabel feedback loop |
| SOLID Refactoring | 2 | Split monolith into interfaces + implementations |
| YAML Prompt Extraction | 3 | Extract hardcoded prompts into YAML with code references |
| | | |

