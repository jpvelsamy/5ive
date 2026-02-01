package com.fiveive.prompt.service;

import com.fiveive.prompt.model.PromptConfiguration;
import com.fiveive.prompt.repository.PromptRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.util.Map;

/**
 * Service layer for prompt management.
 * Provides high-level operations for working with prompts.
 */
@Service
public class PromptService {

    private static final Logger log = LoggerFactory.getLogger(PromptService.class);

    private final PromptRepository promptRepository;

    public PromptService(PromptRepository promptRepository) {
        this.promptRepository = promptRepository;
    }

    /**
     * Get a prompt by ID and render it with the provided values.
     *
     * @param promptId The prompt ID
     * @param values Variable values to substitute in the template
     * @return The rendered prompt string
     * @throws PromptNotFoundException if the prompt is not found
     */
    public String getRenderedPrompt(String promptId, Map<String, Object> values) {
        PromptConfiguration config = promptRepository.findById(promptId)
            .orElseThrow(() -> new PromptNotFoundException(promptId));

        if (!config.isActive()) {
            log.warn("Using inactive prompt: {}", promptId);
        }

        return config.render(values);
    }

    /**
     * Get a prompt configuration by ID.
     *
     * @param promptId The prompt ID
     * @return The prompt configuration
     * @throws PromptNotFoundException if the prompt is not found
     */
    public PromptConfiguration getPrompt(String promptId) {
        return promptRepository.findById(promptId)
            .orElseThrow(() -> new PromptNotFoundException(promptId));
    }

    /**
     * Check if a prompt exists.
     *
     * @param promptId The prompt ID
     * @return true if the prompt exists
     */
    public boolean hasPrompt(String promptId) {
        return promptRepository.existsById(promptId);
    }

    /**
     * Reload all prompts from storage.
     */
    public void reloadPrompts() {
        log.info("Reloading prompts...");
        promptRepository.refresh();
    }

    /**
     * Exception thrown when a prompt is not found.
     */
    public static class PromptNotFoundException extends RuntimeException {
        public PromptNotFoundException(String promptId) {
            super("Prompt not found: " + promptId);
        }
    }
}
