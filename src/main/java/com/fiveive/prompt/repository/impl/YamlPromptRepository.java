package com.fiveive.prompt.repository.impl;

import com.fiveive.prompt.model.PromptConfiguration;
import com.fiveive.prompt.model.PromptFile;
import com.fiveive.prompt.repository.PromptRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
import org.springframework.stereotype.Repository;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.constructor.Constructor;

import jakarta.annotation.PostConstruct;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;

/**
 * YAML-based implementation of PromptRepository.
 * Loads prompt configurations from YAML files in the classpath.
 *
 * <p>File location: classpath:prompts/*.yaml
 *
 * <p>This implementation:
 * <ul>
 *   <li>Loads all YAML files from the prompts directory on startup</li>
 *   <li>Caches configurations in memory for fast access</li>
 *   <li>Supports hot-reload via {@link #refresh()}</li>
 *   <li>Write operations update the cache (not persisted to files)</li>
 * </ul>
 */
@Repository
public class YamlPromptRepository implements PromptRepository {

    private static final Logger log = LoggerFactory.getLogger(YamlPromptRepository.class);
    private static final String PROMPTS_LOCATION = "classpath:prompts/*.yaml";

    private final Map<String, PromptConfiguration> promptCache = new ConcurrentHashMap<>();
    private final PathMatchingResourcePatternResolver resourceResolver = new PathMatchingResourcePatternResolver();

    @PostConstruct
    public void init() {
        refresh();
    }

    @Override
    public void refresh() {
        log.info("Loading prompt configurations from YAML files...");
        promptCache.clear();

        try {
            Resource[] resources = resourceResolver.getResources(PROMPTS_LOCATION);
            log.info("Found {} prompt files", resources.length);

            for (Resource resource : resources) {
                loadPromptFile(resource);
            }

            log.info("Loaded {} prompt configurations total", promptCache.size());
        } catch (IOException e) {
            log.error("Failed to load prompt files: {}", e.getMessage());
            throw new RuntimeException("Failed to load prompt configurations", e);
        }
    }

    private void loadPromptFile(Resource resource) {
        try (InputStream inputStream = resource.getInputStream()) {
            LoaderOptions loaderOptions = new LoaderOptions();
            Yaml yaml = new Yaml(new Constructor(PromptFile.class, loaderOptions));
            PromptFile promptFile = yaml.load(inputStream);

            if (promptFile != null && promptFile.getPrompts() != null) {
                for (PromptConfiguration prompt : promptFile.getPrompts()) {
                    // Set use case from file if not set on prompt
                    if (prompt.getUseCase() == null) {
                        prompt.setUseCase(promptFile.getUseCase());
                    }
                    promptCache.put(prompt.getId(), prompt);
                    log.debug("Loaded prompt: {} from {}", prompt.getId(), resource.getFilename());
                }
                log.info("Loaded {} prompts from {}", promptFile.getPrompts().size(), resource.getFilename());
            }
        } catch (IOException e) {
            log.error("Failed to load prompt file {}: {}", resource.getFilename(), e.getMessage());
        }
    }

    @Override
    public Optional<PromptConfiguration> findById(String id) {
        return Optional.ofNullable(promptCache.get(id));
    }

    @Override
    public List<PromptConfiguration> findByUseCase(String useCase) {
        return promptCache.values().stream()
            .filter(p -> useCase.equals(p.getUseCase()))
            .collect(Collectors.toList());
    }

    @Override
    public List<PromptConfiguration> findAllActive() {
        return promptCache.values().stream()
            .filter(PromptConfiguration::isActive)
            .collect(Collectors.toList());
    }

    @Override
    public List<PromptConfiguration> findAll() {
        return new ArrayList<>(promptCache.values());
    }

    @Override
    public List<PromptConfiguration> findByTag(String tag) {
        return promptCache.values().stream()
            .filter(p -> p.getTags() != null && Arrays.asList(p.getTags()).contains(tag))
            .collect(Collectors.toList());
    }

    @Override
    public PromptConfiguration save(PromptConfiguration prompt) {
        prompt.setUpdatedAt(Instant.now());
        if (prompt.getCreatedAt() == null) {
            prompt.setCreatedAt(Instant.now());
        }
        promptCache.put(prompt.getId(), prompt);
        log.info("Saved prompt: {} (note: changes are in-memory only)", prompt.getId());
        return prompt;
    }

    @Override
    public void deleteById(String id) {
        promptCache.remove(id);
        log.info("Deleted prompt: {} (note: changes are in-memory only)", id);
    }

    @Override
    public boolean existsById(String id) {
        return promptCache.containsKey(id);
    }
}
