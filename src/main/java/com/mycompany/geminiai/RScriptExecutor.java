package com.mycompany.geminiai;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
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
        if (scriptContent == null || scriptContent.isBlank()) {
            return ExecutionResult.failure("Script content is empty");
        }

        try {
            Files.createDirectories(WORK_DIR);
            Files.writeString(GENERATED_SCRIPT, scriptContent, StandardCharsets.UTF_8,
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
            return ExecutionResult.success(output, exit);
        }
        return ExecutionResult.failure("Rscript exited with code " + exit, output, exit);
    }

    public record ExecutionResult(boolean success, String errorMessage, String output, int exitCode) {
        public static ExecutionResult success(String output, int exitCode) {
            return new ExecutionResult(true, "", output == null ? "" : output, exitCode);
        }

        public static ExecutionResult failure(String errorMessage) {
            return new ExecutionResult(false, errorMessage == null ? "" : errorMessage, "", -1);
        }

        public static ExecutionResult failure(String errorMessage, String output, int exitCode) {
            return new ExecutionResult(false, errorMessage == null ? "" : errorMessage,
                    output == null ? "" : output, exitCode);
        }
    }
}
