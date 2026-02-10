package com.fiveive.logging;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * Conversational logging utility that manages MDC state for pipeline sessions.
 *
 * <p>Provides session and step lifecycle management so that log output reads like
 * a human conversation between collaborating agents. Each log line carries context
 * about which session, which pipeline step, and which component is speaking.
 *
 * <p>MDC keys managed:
 * <ul>
 *   <li>{@code sessionId} — short 8-char hex session identifier</li>
 *   <li>{@code document} — filename of the document being processed</li>
 *   <li>{@code step} — current step in format "N/T" (e.g. "1/6")</li>
 *   <li>{@code component} — human-readable component name (e.g. "DocumentLoader")</li>
 * </ul>
 */
public final class ConversationLogger {

    private static final Logger log = LoggerFactory.getLogger(ConversationLogger.class);

    public static final String MDC_SESSION_ID = "sessionId";
    public static final String MDC_DOCUMENT = "document";
    public static final String MDC_STEP = "step";
    public static final String MDC_COMPONENT = "component";

    private static final ThreadLocal<Instant> sessionStart = new ThreadLocal<>();

    private ConversationLogger() {
        // Static utility — no instantiation
    }

    /**
     * Start a new processing session. Sets session ID and document name in MDC.
     *
     * @param documentPath full path to the document being processed
     * @return the generated session ID
     */
    public static String startSession(String documentPath) {
        String sessionId = UUID.randomUUID().toString().replace("-", "").substring(0, 8);
        String documentName = Path.of(documentPath).getFileName().toString();

        MDC.put(MDC_SESSION_ID, sessionId);
        MDC.put(MDC_DOCUMENT, documentName);
        sessionStart.set(Instant.now());

        log.info("Session started for document: {}", documentName);
        return sessionId;
    }

    /**
     * End the current session. Logs a summary and clears all MDC keys.
     */
    public static void endSession() {
        Instant start = sessionStart.get();
        if (start != null) {
            Duration elapsed = Duration.between(start, Instant.now());
            log.info("Session complete — took {}m {}s",
                elapsed.toMinutes(), elapsed.toSecondsPart());
        } else {
            log.info("Session complete");
        }

        MDC.remove(MDC_SESSION_ID);
        MDC.remove(MDC_DOCUMENT);
        MDC.remove(MDC_STEP);
        MDC.remove(MDC_COMPONENT);
        sessionStart.remove();
    }

    /**
     * Mark the start of a pipeline step. Sets step number and component name in MDC.
     *
     * @param stepNumber current step (1-based)
     * @param totalSteps total steps in the pipeline
     * @param componentName human-readable component name
     */
    public static void startStep(int stepNumber, int totalSteps, String componentName) {
        MDC.put(MDC_STEP, stepNumber + "/" + totalSteps);
        MDC.put(MDC_COMPONENT, componentName);
    }

    /**
     * Mark the end of the current pipeline step. Clears step and component MDC keys.
     */
    public static void endStep() {
        MDC.remove(MDC_STEP);
        MDC.remove(MDC_COMPONENT);
    }

    /**
     * Set just the component name in MDC (useful for sub-components within a step).
     *
     * @param componentName human-readable component name
     */
    public static void setComponent(String componentName) {
        MDC.put(MDC_COMPONENT, componentName);
    }
}
