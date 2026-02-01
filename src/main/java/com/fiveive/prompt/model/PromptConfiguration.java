package com.fiveive.prompt.model;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

/**
 * Domain model representing a prompt configuration.
 * Designed to be persistence-agnostic - can be stored in YAML, RDBMS, or other backends.
 *
 * <p>This class follows the Entity pattern and can be mapped to:
 * <ul>
 *   <li>YAML files via Jackson/SnakeYAML</li>
 *   <li>JPA entities for RDBMS storage</li>
 *   <li>NoSQL documents</li>
 * </ul>
 */
public class PromptConfiguration {

    /**
     * Unique identifier for the prompt.
     * Format: {usecase}.{action} e.g., "classification.page", "extraction.keyvalue"
     */
    private String id;

    /**
     * Human-readable name for the prompt.
     */
    private String name;

    /**
     * Description of what this prompt does.
     */
    private String description;

    /**
     * The use case category this prompt belongs to.
     * e.g., "classification", "extraction", "validation"
     */
    private String useCase;

    /**
     * The actual prompt template with placeholders.
     * Placeholders use {{variable}} syntax.
     */
    private String template;

    /**
     * Reference to the source code location that uses this prompt.
     * Format: "fully.qualified.ClassName#methodName"
     */
    private String codeReference;

    /**
     * The source file path relative to project root.
     */
    private String sourceFile;

    /**
     * Line number in the source file where this prompt is used.
     */
    private Integer sourceLine;

    /**
     * Expected output type from this prompt.
     * e.g., "String", "PageClassification", "ExtractedKeyValuePairs"
     */
    private String outputType;

    /**
     * Version of this prompt configuration.
     * Useful for A/B testing and rollback.
     */
    private String version;

    /**
     * Whether this prompt is currently active.
     */
    private boolean active = true;

    /**
     * Model-specific settings (temperature, max tokens, etc.)
     */
    private ModelSettings modelSettings;

    /**
     * Variable definitions with descriptions and default values.
     */
    private Map<String, VariableDefinition> variables = new HashMap<>();

    /**
     * Example inputs and expected outputs for testing.
     */
    private Map<String, String> examples = new HashMap<>();

    /**
     * Timestamp when this configuration was created.
     */
    private Instant createdAt;

    /**
     * Timestamp when this configuration was last modified.
     */
    private Instant updatedAt;

    /**
     * Tags for categorization and filtering.
     */
    private String[] tags;

    // Constructors

    public PromptConfiguration() {
        this.createdAt = Instant.now();
        this.updatedAt = Instant.now();
    }

    public PromptConfiguration(String id, String name, String template) {
        this();
        this.id = id;
        this.name = name;
        this.template = template;
    }

    // Builder pattern for fluent construction

    public static Builder builder() {
        return new Builder();
    }

    public static class Builder {
        private final PromptConfiguration config = new PromptConfiguration();

        public Builder id(String id) {
            config.id = id;
            return this;
        }

        public Builder name(String name) {
            config.name = name;
            return this;
        }

        public Builder description(String description) {
            config.description = description;
            return this;
        }

        public Builder useCase(String useCase) {
            config.useCase = useCase;
            return this;
        }

        public Builder template(String template) {
            config.template = template;
            return this;
        }

        public Builder codeReference(String codeReference) {
            config.codeReference = codeReference;
            return this;
        }

        public Builder sourceFile(String sourceFile) {
            config.sourceFile = sourceFile;
            return this;
        }

        public Builder sourceLine(Integer sourceLine) {
            config.sourceLine = sourceLine;
            return this;
        }

        public Builder outputType(String outputType) {
            config.outputType = outputType;
            return this;
        }

        public Builder version(String version) {
            config.version = version;
            return this;
        }

        public Builder active(boolean active) {
            config.active = active;
            return this;
        }

        public Builder modelSettings(ModelSettings modelSettings) {
            config.modelSettings = modelSettings;
            return this;
        }

        public Builder variable(String name, VariableDefinition definition) {
            config.variables.put(name, definition);
            return this;
        }

        public Builder example(String input, String output) {
            config.examples.put(input, output);
            return this;
        }

        public Builder tags(String... tags) {
            config.tags = tags;
            return this;
        }

        public PromptConfiguration build() {
            return config;
        }
    }

    /**
     * Render the template by replacing placeholders with actual values.
     *
     * @param values Map of variable names to their values
     * @return The rendered prompt string
     */
    public String render(Map<String, Object> values) {
        String result = template;
        for (Map.Entry<String, Object> entry : values.entrySet()) {
            String placeholder = "{{" + entry.getKey() + "}}";
            String value = entry.getValue() != null ? entry.getValue().toString() : "";
            result = result.replace(placeholder, value);
        }
        return result;
    }

    // Getters and Setters

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getUseCase() {
        return useCase;
    }

    public void setUseCase(String useCase) {
        this.useCase = useCase;
    }

    public String getTemplate() {
        return template;
    }

    public void setTemplate(String template) {
        this.template = template;
    }

    public String getCodeReference() {
        return codeReference;
    }

    public void setCodeReference(String codeReference) {
        this.codeReference = codeReference;
    }

    public String getSourceFile() {
        return sourceFile;
    }

    public void setSourceFile(String sourceFile) {
        this.sourceFile = sourceFile;
    }

    public Integer getSourceLine() {
        return sourceLine;
    }

    public void setSourceLine(Integer sourceLine) {
        this.sourceLine = sourceLine;
    }

    public String getOutputType() {
        return outputType;
    }

    public void setOutputType(String outputType) {
        this.outputType = outputType;
    }

    public String getVersion() {
        return version;
    }

    public void setVersion(String version) {
        this.version = version;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public ModelSettings getModelSettings() {
        return modelSettings;
    }

    public void setModelSettings(ModelSettings modelSettings) {
        this.modelSettings = modelSettings;
    }

    public Map<String, VariableDefinition> getVariables() {
        return variables;
    }

    public void setVariables(Map<String, VariableDefinition> variables) {
        this.variables = variables;
    }

    public Map<String, String> getExamples() {
        return examples;
    }

    public void setExamples(Map<String, String> examples) {
        this.examples = examples;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = updatedAt;
    }

    public String[] getTags() {
        return tags;
    }

    public void setTags(String[] tags) {
        this.tags = tags;
    }

    /**
     * Model-specific settings for prompt execution.
     */
    public static class ModelSettings {
        private String modelName;
        private Double temperature;
        private Integer maxTokens;
        private Double topP;
        private String[] stopSequences;

        public ModelSettings() {}

        public ModelSettings(String modelName, Double temperature, Integer maxTokens) {
            this.modelName = modelName;
            this.temperature = temperature;
            this.maxTokens = maxTokens;
        }

        // Getters and Setters

        public String getModelName() {
            return modelName;
        }

        public void setModelName(String modelName) {
            this.modelName = modelName;
        }

        public Double getTemperature() {
            return temperature;
        }

        public void setTemperature(Double temperature) {
            this.temperature = temperature;
        }

        public Integer getMaxTokens() {
            return maxTokens;
        }

        public void setMaxTokens(Integer maxTokens) {
            this.maxTokens = maxTokens;
        }

        public Double getTopP() {
            return topP;
        }

        public void setTopP(Double topP) {
            this.topP = topP;
        }

        public String[] getStopSequences() {
            return stopSequences;
        }

        public void setStopSequences(String[] stopSequences) {
            this.stopSequences = stopSequences;
        }
    }

    /**
     * Definition of a template variable.
     */
    public static class VariableDefinition {
        private String name;
        private String description;
        private String type;
        private String defaultValue;
        private boolean required = true;

        public VariableDefinition() {}

        public VariableDefinition(String name, String description, String type) {
            this.name = name;
            this.description = description;
            this.type = type;
        }

        // Getters and Setters

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getDescription() {
            return description;
        }

        public void setDescription(String description) {
            this.description = description;
        }

        public String getType() {
            return type;
        }

        public void setType(String type) {
            this.type = type;
        }

        public String getDefaultValue() {
            return defaultValue;
        }

        public void setDefaultValue(String defaultValue) {
            this.defaultValue = defaultValue;
        }

        public boolean isRequired() {
            return required;
        }

        public void setRequired(boolean required) {
            this.required = required;
        }
    }
}
