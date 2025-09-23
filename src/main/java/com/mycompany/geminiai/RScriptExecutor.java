package com.mycompany.geminiai;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.TimeUnit;

/**
 * Utility for writing AI-generated R scripts to disk and executing them via Rscript.
 */
public final class RScriptExecutor {

    private static final Path WORK_DIR = Path.of("Test_folder");
    private static final Path GENERATED_SCRIPT = WORK_DIR.resolve("generated_ai_script.R");
    private static final String TEMP_SCRIPT_PREFIX = "tmp_ai_script_";
    private static final Duration TIMEOUT = Duration.ofMinutes(5);

    private RScriptExecutor() {
    }

    public static ExecutionResult execute(String scriptContent) {
        String sanitizedScript = sanitizeScript(scriptContent);
        if (sanitizedScript == null || sanitizedScript.isBlank()) {
            return ExecutionResult.failure("Script content is empty");
        }

        Path tempScript = null;
        try {
            Files.createDirectories(WORK_DIR);
            tempScript = Files.createTempFile(WORK_DIR, TEMP_SCRIPT_PREFIX, ".R");
            Files.writeString(tempScript, sanitizedScript, StandardCharsets.UTF_8,
                    StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            persistLatestScript(sanitizedScript);
        } catch (IOException e) {
            deleteTempScript(tempScript);
            return ExecutionResult.failure("Failed to write script: " + e.getMessage());
        }

        ProcessBuilder builder = new ProcessBuilder(List.of("Rscript", tempScript.toAbsolutePath().toString()));
        builder.directory(WORK_DIR.toFile());
        builder.redirectErrorStream(true);

        Process process;
        try {
            process = builder.start();
        } catch (IOException e) {
            persistLatestScript(sanitizedScript);
            deleteTempScript(tempScript);
            return ExecutionResult.failure("Failed to start Rscript: " + e.getMessage());
        }

        boolean finished;
        try {
            finished = process.waitFor(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            persistLatestScript(sanitizedScript);
            deleteTempScript(tempScript);
            return ExecutionResult.failure("Rscript execution interrupted: " + e.getMessage());
        }

        if (!finished) {
            process.destroyForcibly();
            persistLatestScript(sanitizedScript);
            deleteTempScript(tempScript);
            return ExecutionResult.failure("Rscript timed out after " + TIMEOUT.toSeconds() + " seconds");
        }

        String output;
        try (InputStream is = process.getInputStream()) {
            output = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            output = "";
        }

        int exit = process.exitValue();
        Path latestScript = persistLatestScript(sanitizedScript);
        deleteTempScript(tempScript);
        if (exit == 0) {
            Path reportPath = postProcessOutputs();
            return ExecutionResult.success(output, exit, reportPath, latestScript);
        }
        return ExecutionResult.failure("Rscript exited with code " + exit, output, exit, latestScript);
    }

    private static String sanitizeScript(String rawContent) {
        if (rawContent == null) {
            return null;
        }
        String trimmed = rawContent.trim();
        if (trimmed.startsWith("```")) {
            int newline = trimmed.indexOf('\n');
            if (newline >= 0) {
                trimmed = trimmed.substring(newline + 1);
            } else {
                trimmed = "";
            }
        }
        if (trimmed.endsWith("```")) {
            trimmed = trimmed.substring(0, trimmed.length() - 3);
        }
        return trimmed.trim();
    }

    private static Path postProcessOutputs() {
        Path html = WORK_DIR.resolve("Analysis_Report.html");
        if (Files.exists(html)) {
            Path aiPath = WORK_DIR.resolve("Analysis_Report_ai.html");
            try {
                Files.copy(html, aiPath, StandardCopyOption.REPLACE_EXISTING);
                return aiPath;
            } catch (IOException ex) {
                System.err.println("[RScriptExecutor] Failed to copy report to _ai suffix: " + ex.getMessage());
                return html;
            }
        }
        return null;
    }

    private static Path persistLatestScript(String scriptContent) {
        try {
            Files.createDirectories(WORK_DIR);
            Files.writeString(GENERATED_SCRIPT, scriptContent, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
            return GENERATED_SCRIPT.toAbsolutePath();
        } catch (IOException ex) {
            System.err.println("[RScriptExecutor] Failed to persist generated script: " + ex.getMessage());
            return null;
        }
    }

    private static void deleteTempScript(Path tempScript) {
        if (tempScript == null) {
            return;
        }
        try {
            Files.deleteIfExists(tempScript);
        } catch (IOException ex) {
            System.err.println("[RScriptExecutor] Unable to delete temporary script: " + ex.getMessage());
        }
    }

    public record ExecutionResult(boolean success,
                                  String errorMessage,
                                  String output,
                                  int exitCode,
                                  Path generatedReport,
                                  Path scriptPath) {
        public static ExecutionResult success(String output, int exitCode, Path reportPath, Path scriptPath) {
            return new ExecutionResult(true,
                    "",
                    output == null ? "" : output,
                    exitCode,
                    reportPath,
                    scriptPath);
        }

        public static ExecutionResult failure(String errorMessage) {
            return new ExecutionResult(false,
                    errorMessage == null ? "" : errorMessage,
                    "",
                    -1,
                    null,
                    null);
        }

        public static ExecutionResult failure(String errorMessage, String output, int exitCode, Path scriptPath) {
            return new ExecutionResult(false,
                    errorMessage == null ? "" : errorMessage,
                    output == null ? "" : output,
                    exitCode,
                    null,
                    scriptPath);
        }
    }
}
