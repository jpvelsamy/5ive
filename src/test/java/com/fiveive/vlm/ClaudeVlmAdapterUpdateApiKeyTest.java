package com.fiveive.vlm;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fiveive.vlm.adapter.ClaudeVlmAdapter;
import com.fiveive.vlm.config.VlmConfiguration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Unit tests for ClaudeVlmAdapter.updateApiKey() runtime key override.
 * Does not require ANTHROPIC_API_KEY environment variable.
 */
class ClaudeVlmAdapterUpdateApiKeyTest {

    private ClaudeVlmAdapter adapter;

    @BeforeEach
    void setUp() {
        VlmConfiguration config = new VlmConfiguration();
        // Leave API key null in config to simulate missing key scenario
        adapter = new ClaudeVlmAdapter(config, new ObjectMapper());
        adapter.init();
    }

    @Test
    void testAdapterNotAvailableWithoutKey() {
        assertFalse(adapter.isAvailable(),
            "Adapter should not be available without an API key");
    }

    @Test
    void testUpdateApiKeyMakesAdapterAvailable() {
        assertFalse(adapter.isAvailable());

        adapter.updateApiKey("sk-ant-test-key");

        assertTrue(adapter.isAvailable(),
            "Adapter should be available after setting a valid API key");
    }

    @Test
    void testUpdateApiKeyWithNullIsIgnored() {
        assertFalse(adapter.isAvailable());

        adapter.updateApiKey(null);

        assertFalse(adapter.isAvailable(),
            "Adapter should remain unavailable after null key update");
    }

    @Test
    void testUpdateApiKeyWithBlankIsIgnored() {
        assertFalse(adapter.isAvailable());

        adapter.updateApiKey("   ");

        assertFalse(adapter.isAvailable(),
            "Adapter should remain unavailable after blank key update");
    }

    @Test
    void testUpdateApiKeyWithEmptyStringIsIgnored() {
        assertFalse(adapter.isAvailable());

        adapter.updateApiKey("");

        assertFalse(adapter.isAvailable(),
            "Adapter should remain unavailable after empty string key update");
    }

    @Test
    void testUpdateApiKeyCanBeCalledMultipleTimes() {
        adapter.updateApiKey("key-1");
        assertTrue(adapter.isAvailable());

        adapter.updateApiKey("key-2");
        assertTrue(adapter.isAvailable(),
            "Adapter should remain available after updating to a different key");
    }
}
