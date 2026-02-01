package com.fiveive.prompt.model;

import java.util.ArrayList;
import java.util.List;

/**
 * Root object for YAML prompt files.
 * Contains metadata about the file and a list of prompt configurations.
 */
public class PromptFile {

    /**
     * The use case this file covers.
     */
    private String useCase;

    /**
     * Description of this prompt file.
     */
    private String description;

    /**
     * Version of the prompt file schema.
     */
    private String schemaVersion = "1.0";

    /**
     * List of prompt configurations in this file.
     */
    private List<PromptConfiguration> prompts = new ArrayList<>();

    public PromptFile() {}

    public PromptFile(String useCase, String description) {
        this.useCase = useCase;
        this.description = description;
    }

    // Getters and Setters

    public String getUseCase() {
        return useCase;
    }

    public void setUseCase(String useCase) {
        this.useCase = useCase;
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public String getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(String schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public List<PromptConfiguration> getPrompts() {
        return prompts;
    }

    public void setPrompts(List<PromptConfiguration> prompts) {
        this.prompts = prompts;
    }

    public void addPrompt(PromptConfiguration prompt) {
        this.prompts.add(prompt);
    }
}
