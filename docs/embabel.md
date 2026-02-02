# Embabel Agent Framework Patterns

This document summarizes the key patterns and concepts of the Embabel Agent Framework (v0.3.1) based on research from official documentation and community resources.

## Overview

Embabel (pronounced Em-BAY-bel /ɛmˈbeɪbəl/) is a framework for authoring agentic flows on the JVM. Created by Spring Framework founder Rod Johnson, it provides a higher level of abstraction on top of Spring AI for building AI agents.

**Key Philosophy**: Goals, actions, and plans are independent of the underlying planning algorithm, allowing flexible composition of agentic flows.

## Core Annotations

### @Agent

Marks a class as an agent definition with metadata.

```java
@Agent(
    name = "document-processor-agent",
    description = "Processes PDF documents and extracts structured data",
    version = "1.0.0",
    beanName = "documentProcessorAgent"
)
public class DocumentProcessorAgent {
    // Agent implementation
}
```

**Attributes:**
- `name` - Unique identifier for the agent
- `description` - Human-readable description of what the agent does
- `version` - Semantic version string
- `beanName` - Spring bean name (optional)

### @Action

Defines individual capabilities/tasks that an agent can perform. Actions are normal methods that can use any libraries or frameworks.

```java
@Action
public ExtractedData extractData(InputDocument document, Ai ai) {
    return ai.withDefaultLlm()
        .createObjectIfPossible("Extract key information...", ExtractedData.class);
}
```

**Key Points:**
- Actions can accept domain objects as parameters
- Actions can inject `Ai ai` or `OperationContext context` for LLM access
- Actions return domain objects that flow to other actions
- The framework automatically determines execution order via GOAP

**Action with Tool Groups:**
```java
@Action(toolGroups = {CoreToolGroups.WEB})
public SearchResults searchWeb(Query query, Ai ai) {
    // Implementation using web tools
}
```

### @AchievesGoal

Marks an action as the terminal action that fulfills the agent's primary objective.

```java
@Action
@AchievesGoal(
    description = "Produce final structured output from processed data",
    export = @Export(
        remote = true,
        name = "processDocument",
        startingInputTypes = {DocumentRequest.class}
    )
)
public ProcessedDocument finalizeProcessing(
        ExtractedTables tables,
        ExtractedKeyValues keyValues,
        Ai ai) {
    // Combine results into final output
}
```

**Attributes:**
- `description` - What goal this action achieves
- `export` - Optional export configuration for remote invocation

## Domain Classes

Use Java records (or POJOs) to structure data flow between actions.

```java
// Input request
public record DocumentRequest(String pdfPath) {}

// Intermediate results
public record ExtractedTables(List<TableData> tables) {}
public record ExtractedKeyValues(Map<String, String> pairs) {}

// Final output
public record ProcessedDocument(
    List<TableData> tables,
    Map<String, String> keyValues,
    String jsonGraph
) {}
```

## LLM Interaction Patterns

### Using Ai Interface

The `Ai` interface provides access to LLM capabilities. Key methods on `PromptRunner` (returned by `withDefaultLlm()` etc.):

```java
@Action
public KeyPoints extractKeyPoints(Document doc, Ai ai) {
    // Get PromptRunner with default LLM
    PromptRunner runner = ai.withDefaultLlm();

    // Generate text response
    String textResult = runner.generateText("Summarize: " + doc.content());

    // Create typed object from prompt
    return runner.createObject("Extract key points from: " + doc.content(), KeyPoints.class);

    // Create object if possible (returns null on failure)
    KeyPoints optional = runner.createObjectIfPossible(prompt, KeyPoints.class);
}
```

### PromptRunner Methods (from PromptRunnerOperations)

```java
// Generate plain text
String generateText(String prompt);

// Create typed object from prompt (throws on failure)
<T> T createObject(String prompt, Class<T> type);

// Create typed object from prompt (returns null on failure)
<T> T createObjectIfPossible(String prompt, Class<T> type);

// Respond with AssistantMessage
AssistantMessage respond(List<Message> messages);
```

### LLM Selection Methods

```java
ai.withDefaultLlm()           // Use configured default LLM
ai.withLlm("model-name")      // Use specific model by name
ai.withLlmByRole("role")      // Use model by role
ai.withAutoLlm()              // Auto-select appropriate LLM
ai.withFirstAvailableLlmOf("m1", "m2")  // First available from list
```

## Action Chaining (GOAP - Goal-Oriented Action Planning)

The framework uses GOAP to automatically determine execution order based on type dependencies:

```
UserInput → Action1 → IntermediateResult1 → Action2 → IntermediateResult2 → FinalAction → Goal
```

**Example Flow:**
```java
@Action
public ParsedDocument parseDocument(DocumentRequest request) {
    // Step 1: Parse the document
}

@Action
public ExtractedTables extractTables(ParsedDocument doc) {
    // Step 2: Extract tables (depends on ParsedDocument)
}

@Action
public ExtractedKeyValues extractKeyValues(ParsedDocument doc, Ai ai) {
    // Step 3: Extract key-values using LLM (depends on ParsedDocument)
}

@Action
@AchievesGoal(description = "Combine all extractions into final output")
public ProcessedDocument combine(ExtractedTables tables, ExtractedKeyValues keyValues) {
    // Final step: Combine results (depends on both intermediate results)
}
```

## Non-LLM Actions

Actions don't require LLM - they can be pure code:

```java
@Action
public TableData extractWithTabula(ParsedPage page) {
    // Pure Java code using tabula-java library
    BasicExtractionAlgorithm extractor = new BasicExtractionAlgorithm();
    return extractor.extract(page);
}
```

## Spring Boot Integration

### Main Application

The shell is auto-configured when `embabel-agent-starter-shell` is on the classpath:

```java
@SpringBootApplication
public class MyAgentApplication {
    public static void main(String[] args) {
        SpringApplication.run(MyAgentApplication.class, args);
    }
}
```

### Shell Commands

Use Spring Shell annotations to create interactive commands:

```java
@ShellComponent
public class MyCommands {
    private final TabulaService tabulaService;

    @ShellMethod(value = "Extract tables from PDF", key = "extract-tables")
    public String extractTables(@ShellOption(help = "PDF path") String path) {
        return tabulaService.extract(path).toString();
    }
}
```

### AgentPlatform API

The `AgentPlatform` interface provides methods to run agents:

```java
// Key methods on AgentPlatform
AgentProcess runAgentFrom(Agent agent, ProcessOptions options, Map<String, Object> inputs);
AgentProcess createAgentProcess(Agent agent, ProcessOptions options, Map<String, Object> inputs);
CompletableFuture<AgentProcess> start(AgentProcess process);
List<Agent> agents();
AgentPlatform deploy(Agent agent);
```

### Direct Action Invocation

For simpler use cases, you can inject and call agent beans directly:

```java
@Service
public class DocumentService {
    private final DocumentProcessorAgent agent;
    private final Ai ai;

    public DocumentGraph process(String pdfPath) {
        var request = new DocumentRequest(pdfPath);
        var parsed = agent.loadDocument(request);
        var tables = agent.extractTables(parsed);
        var kvResult = agent.extractKeyValuePairs(parsed, tables, ai);
        // ... continue action chain
        return agent.buildDocumentGraph(parsed, tables, kvResult, classifications, ai);
    }
}
```

## Configuration

### application.properties

```properties
# Default LLM model
embabel.models.default-llm=claude-sonnet-4-5

# API key (via environment variable)
spring.ai.anthropic.api-key=${ANTHROPIC_API_KEY}
```

## Dependency Injection

Agents are Spring beans and support constructor injection:

```java
@Agent(description = "Document processor")
public class DocumentAgent {
    private final TabulaService tabulaService;
    private final int maxPages;

    public DocumentAgent(
            TabulaService tabulaService,
            @Value("${processor.max-pages:100}") int maxPages) {
        this.tabulaService = tabulaService;
        this.maxPages = maxPages;
    }
}
```

## Feedback Loop Pattern

For iterative processing with refinement:

```java
@Action
public RefinedOutput refineOutput(InitialOutput initial, Ai ai) {
    // Check quality
    if (needsRefinement(initial)) {
        return ai.withDefaultLlm()
            .createObject("Refine this output: " + initial);
    }
    return new RefinedOutput(initial);
}
```

## Sources

- [GitHub - embabel/embabel-agent](https://github.com/embabel/embabel-agent)
- [Embabel Agent Framework User Guide](https://docs.embabel.com/embabel-agent/guide/0.1.3/)
- [BootcampToProd - Embabel REST API Agent](https://bootcamptoprod.com/embabel-framework-rest-api-agent/)
- [Rod Johnson - Embabel: A New Agent Platform For the JVM](https://medium.com/@springrod/embabel-a-new-agent-platform-for-the-jvm-1c83402e0014)
- [Luminis - Building Agents with Embabel](https://www.luminis.eu/blog/building-agents-with-embabel-a-hands%E2%80%91on-introduction/)
