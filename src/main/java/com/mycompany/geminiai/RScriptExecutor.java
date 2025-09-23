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
    private static final Duration TIMEOUT = Duration.ofMinutes(3);

    private RScriptExecutor() {
    }

    public static ExecutionResult execute(String scriptContent) {
        String sanitizedScript = sanitizeScript(scriptContent);
        if (sanitizedScript == null || sanitizedScript.isBlank()) {
            return ExecutionResult.failure("Script content is empty");
        }

        try {
            Files.createDirectories(WORK_DIR);
            Files.writeString(GENERATED_SCRIPT, sanitizedScript, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE);
        } catch (IOException e) {
            return ExecutionResult.failure("Failed to write script: " + e.getMessage());
        }

        ProcessBuilder builder = new ProcessBuilder(List.of("Rscript", GENERATED_SCRIPT.toAbsolutePath().toString()));
        builder.directory(WORK_DIR.toFile());
        builder.redirectErrorStream(true);

        Process process;
        try {
            process = builder.start();
        } catch (IOException e) {
            return ExecutionResult.failure("Failed to start Rscript: " + e.getMessage());
        }

        boolean finished;
        try {
            finished = process.waitFor(TIMEOUT.toMillis(), TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return ExecutionResult.failure("Rscript execution interrupted: " + e.getMessage());
        }

        if (!finished) {
            process.destroyForcibly();
            return ExecutionResult.failure("Rscript timed out after " + TIMEOUT.toSeconds() + " seconds");
        }

        String output;
        try (InputStream is = process.getInputStream()) {
            output = new String(is.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            output = "";
        }

        int exit = process.exitValue();
        if (exit == 0) {
            Path reportPath = postProcessOutputs();
            return ExecutionResult.success(output, exit, reportPath);
        }
        return ExecutionResult.failure("Rscript exited with code " + exit, output, exit);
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
            Path renamed = WORK_DIR.resolve("Analysis_Report_ai.html");
            try {
                Files.move(html, renamed, StandardCopyOption.REPLACE_EXISTING);
                return renamed;
            } catch (IOException ex) {
                System.err.println("[RScriptExecutor] Failed to rename report to _ai suffix: " + ex.getMessage());
            }
        }
        return null;
    }

    public record ExecutionResult(boolean success, String errorMessage, String output, int exitCode, Path generatedReport) {
        public static ExecutionResult success(String output, int exitCode, Path reportPath) {
            return new ExecutionResult(true, "", output == null ? "" : output, exitCode, reportPath);
        }

        public static ExecutionResult failure(String errorMessage) {
            return new ExecutionResult(false, errorMessage == null ? "" : errorMessage, "", -1, null);
        }

        public static ExecutionResult failure(String errorMessage, String output, int exitCode) {
            return new ExecutionResult(false, errorMessage == null ? "" : errorMessage,
                    output == null ? "" : output, exitCode, null);
        }
    }
}
