package com.fiveive.logging;

import ch.qos.logback.classic.LoggerContext;
import ch.qos.logback.classic.encoder.PatternLayoutEncoder;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.FileAppender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;

import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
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

    private static final String CONVERSATION_PATTERN =
        "%d{HH:mm:ss.SSS} [%X{sessionId:-system}|%X{step:--}|%X{component:-5ive}] %-5level %logger{20} - %msg%n";
    private static final String SESSION_APPENDER_NAME = "SESSION_FILE";

    private static final ThreadLocal<Instant> sessionStart = new ThreadLocal<>();
    private static final ThreadLocal<String> sessionLogPath = new ThreadLocal<>();

    private ConversationLogger() {
        // Static utility — no instantiation
    }

    /**
     * Check if a session is already active on the current thread.
     *
     * @return true if a session is active
     */
    public static boolean hasActiveSession() {
        return MDC.get(MDC_SESSION_ID) != null;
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

    /**
     * Start a session-specific log file in the given directory.
     * All log output will be duplicated to this file until {@link #stopSessionLogFile()} is called.
     *
     * @param outputDir directory where the log file will be created
     * @param sessionId the session ID to include in the filename
     * @return the absolute path to the created log file
     */
    public static String startSessionLogFile(String outputDir, String sessionId) {
        String timestamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
        String logFileName = String.format("session-%s-%s.log", sessionId, timestamp);
        String logFilePath = Path.of(outputDir, logFileName).toAbsolutePath().toString();

        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();

        PatternLayoutEncoder encoder = new PatternLayoutEncoder();
        encoder.setContext(context);
        encoder.setPattern(CONVERSATION_PATTERN);
        encoder.start();

        FileAppender<ILoggingEvent> fileAppender = new FileAppender<>();
        fileAppender.setContext(context);
        fileAppender.setName(SESSION_APPENDER_NAME);
        fileAppender.setFile(logFilePath);
        fileAppender.setEncoder(encoder);
        fileAppender.start();

        ch.qos.logback.classic.Logger rootLogger = context.getLogger(ch.qos.logback.classic.Logger.ROOT_LOGGER_NAME);
        rootLogger.addAppender(fileAppender);

        sessionLogPath.set(logFilePath);
        log.info("Session log file started: {}", logFilePath);
        return logFilePath;
    }

    /**
     * Stop the session-specific log file appender and flush output.
     *
     * @return the path to the log file that was written, or null if none was active
     */
    public static String stopSessionLogFile() {
        String logPath = sessionLogPath.get();
        if (logPath == null) {
            return null;
        }

        LoggerContext context = (LoggerContext) LoggerFactory.getILoggerFactory();
        ch.qos.logback.classic.Logger rootLogger = context.getLogger(ch.qos.logback.classic.Logger.ROOT_LOGGER_NAME);

        FileAppender<ILoggingEvent> appender =
            (FileAppender<ILoggingEvent>) rootLogger.getAppender(SESSION_APPENDER_NAME);
        if (appender != null) {
            log.info("Session log file saved: {}", logPath);
            rootLogger.detachAppender(appender);
            appender.stop();
        }

        sessionLogPath.remove();
        return logPath;
    }
}
