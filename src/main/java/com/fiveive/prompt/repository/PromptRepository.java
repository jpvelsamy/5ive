package com.fiveive.prompt.repository;

import com.fiveive.prompt.model.PromptConfiguration;

import java.util.List;
import java.util.Optional;

/**
 * Repository interface for prompt configuration persistence.
 * Provides abstraction layer for different storage backends (YAML, RDBMS, etc.)
 *
 * <p>Implementations:
 * <ul>
 *   <li>{@link com.fiveive.prompt.repository.impl.YamlPromptRepository} - YAML file storage</li>
 *   <li>Future: JpaPromptRepository - Database storage</li>
 * </ul>
 */
public interface PromptRepository {

    /**
     * Find a prompt configuration by its unique ID.
     *
     * @param id The prompt ID (e.g., "classification.page")
     * @return Optional containing the prompt if found
     */
    Optional<PromptConfiguration> findById(String id);

    /**
     * Find all prompts for a specific use case.
     *
     * @param useCase The use case category (e.g., "classification", "extraction")
     * @return List of matching prompt configurations
     */
    List<PromptConfiguration> findByUseCase(String useCase);

    /**
     * Find all active prompts.
     *
     * @return List of active prompt configurations
     */
    List<PromptConfiguration> findAllActive();

    /**
     * Find all prompts (including inactive).
     *
     * @return List of all prompt configurations
     */
    List<PromptConfiguration> findAll();

    /**
     * Find prompts by tag.
     *
     * @param tag The tag to search for
     * @return List of prompts with the specified tag
     */
    List<PromptConfiguration> findByTag(String tag);

    /**
     * Save a prompt configuration.
     *
     * @param prompt The prompt configuration to save
     * @return The saved prompt configuration
     */
    PromptConfiguration save(PromptConfiguration prompt);

    /**
     * Delete a prompt configuration by ID.
     *
     * @param id The prompt ID to delete
     */
    void deleteById(String id);

    /**
     * Check if a prompt exists by ID.
     *
     * @param id The prompt ID
     * @return true if the prompt exists
     */
    boolean existsById(String id);

    /**
     * Reload prompts from the underlying storage.
     * Useful for hot-reloading configurations.
     */
    void refresh();
}
