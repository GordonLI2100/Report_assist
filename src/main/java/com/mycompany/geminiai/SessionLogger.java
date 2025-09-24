package com.mycompany.geminiai;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * Simple file-based logger that stores summaries, generated scripts, and execution results per session.
 */
public final class SessionLogger {

    private static final Path LOG_DIRECTORY = Path.of("logs");
    private static final Path LOG_FILE = LOG_DIRECTORY.resolve("session_logs.txt");
    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int MAX_LOG_LINES = 20;
    private static final int MAX_LOG_CHARS = 2000;
    private static boolean fileCleared = false;

    private SessionLogger() {
    }

    public static synchronized Path logSession(String request,
                                               String summary,
                                               String script,
                                               RScriptExecutor.ExecutionResult result) {
        return logSession(null, request, summary, script, null, null, result);
    }

    public static synchronized Path logSession(String request,
                                               String summary,
                                               String script,
                                               String llmPrompt,
                                               String llmRawResponse,
                                               RScriptExecutor.ExecutionResult result) {
        return logSession(null, request, summary, script, llmPrompt, llmRawResponse, result);
    }

    public static synchronized Path logSession(String stageLabel,
                                               String request,
                                               String summary,
                                               String script,
                                               RScriptExecutor.ExecutionResult result) {
        return logSession(stageLabel, request, summary, script, null, null, result);
    }

    public static synchronized Path logSession(String stageLabel,
                                               String request,
                                               String summary,
                                               String script,
                                               String llmPrompt,
                                               String llmRawResponse,
                                               RScriptExecutor.ExecutionResult result) {
        try {
            Files.createDirectories(LOG_DIRECTORY);
            StringBuilder entry = new StringBuilder();
            entry.append("=== Session " ).append(LocalDateTime.now().format(FORMATTER)).append(" ===\n");
            if (stageLabel != null && !stageLabel.isBlank()) {
                entry.append("Stage: ").append(stageLabel).append('\n');
            }
            if (request != null && !request.isBlank()) {
                entry.append("Request:\n").append(request.trim()).append('\n');
            }
            if (summary != null && !summary.isBlank()) {
                entry.append("Summary:\n").append(summary.trim()).append('\n');
            }
            if (script != null && !script.isBlank()) {
                entry.append("Generated Script:\n").append(script.trim()).append('\n');
            }
            if (llmPrompt != null && !llmPrompt.isBlank()) {
                entry.append("LLM Prompt:\n").append(llmPrompt.trim()).append('\n');
            }
            if (llmRawResponse != null && !llmRawResponse.isBlank()) {
                entry.append("LLM Raw Response:\n").append(llmRawResponse.trim()).append('\n');
            }
            if (result != null) {
                entry.append("Execution Status: ").append(result.success() ? "SUCCESS" : "FAILED");
                entry.append(" (exit=").append(result.exitCode()).append(")\n");
                if (result.errorMessage() != null && !result.errorMessage().isBlank()) {
                    entry.append("Message:\n").append(result.errorMessage().trim()).append('\n');
                }
                if (result.output() != null && !result.output().isBlank()) {
                    entry.append("Output:\n").append(result.output().trim()).append('\n');
                }
                if (result.generatedReport() != null) {
                    entry.append("Report:\n").append(result.generatedReport().toAbsolutePath()).append('\n');
                }
            }
            entry.append("\n");
            StandardOpenOption[] options;
            if (!fileCleared) {
                options = new StandardOpenOption[] {
                        StandardOpenOption.CREATE,
                        StandardOpenOption.TRUNCATE_EXISTING,
                        StandardOpenOption.WRITE
                };
                fileCleared = true;
            } else {
                options = new StandardOpenOption[] {
                        StandardOpenOption.CREATE,
                        StandardOpenOption.APPEND
                };
            }
            Files.writeString(LOG_FILE, entry.toString(), StandardCharsets.UTF_8, options);
            return LOG_FILE;
        } catch (IOException ex) {
            System.err.println("[SessionLogger] Failed to write session log: " + ex.getMessage());
            return LOG_FILE;
        }
    }
}
