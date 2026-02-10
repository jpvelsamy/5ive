package com.fiveive.shell;

import com.fiveive.agent.v2.DocumentProcessorAgentV2;
import com.fiveive.vlm.adapter.ClaudeVlmAdapter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for DocumentProcessorCommandsV2 shell command,
 * specifically the --api-key parameter handling.
 */
@ExtendWith(MockitoExtension.class)
class DocumentProcessorCommandsV2Test {

    @Mock
    private DocumentProcessorAgentV2 agent;

    @Mock
    private ClaudeVlmAdapter vlmAdapter;

    private DocumentProcessorCommandsV2 commands;

    @BeforeEach
    void setUp() {
        commands = new DocumentProcessorCommandsV2(agent, vlmAdapter);
    }

    @Test
    void testApiKeyIsAppliedWhenProvided() {
        // Use a non-existent PDF to trigger early return (before processing)
        String result = commands.processDocument(
            "/nonexistent/test.pdf", "", "sk-test-key-123");

        // Verify the key was forwarded to the adapter
        verify(vlmAdapter).updateApiKey("sk-test-key-123");
        assertTrue(result.contains("Error: PDF file not found"));
    }

    @Test
    void testApiKeyIsNotAppliedWhenNull() {
        String result = commands.processDocument(
            "/nonexistent/test.pdf", "", null);

        verify(vlmAdapter, never()).updateApiKey(any());
        assertTrue(result.contains("Error: PDF file not found"));
    }

    @Test
    void testApiKeyIsNotAppliedWhenBlank() {
        String result = commands.processDocument(
            "/nonexistent/test.pdf", "", "   ");

        verify(vlmAdapter, never()).updateApiKey(any());
        assertTrue(result.contains("Error: PDF file not found"));
    }

    @Test
    void testBackwardCompatibilityWithoutApiKey() {
        // Simulate the original two-argument usage (apiKey defaults to null)
        String result = commands.processDocument(
            "/nonexistent/test.pdf", "", null);

        verify(vlmAdapter, never()).updateApiKey(any());
        assertTrue(result.contains("Error: PDF file not found"));
    }
}
