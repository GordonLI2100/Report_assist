package com.mycompany.geminiai;

import dev.langchain4j.agent.tool.Tool;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.List;
import java.util.Base64;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Minimal tool implementations and shared static directory config.
 */
public final class AgentTools {

    public static final String STATIC_DIR = "agent-static";
    public static final Path STATIC_BASE = resolveStaticBase();
    public static final String REPORT_DIR_NAME = "Test_folder";
    public static final Path REPORT_DIR = resolveReportDir();
    public static final Path REPORT_SCRIPT = REPORT_DIR.resolve("script.R");
    public static final Path REPORT_HTML = REPORT_DIR.resolve("Analysis_Report.html");
    private static final String[] ALLOWED_SUFFIXES = new String[] {
            ".csv", ".r", ".png", ".jpg", ".jpeg", ".gif", ".webp", ".svg"
    };

    private AgentTools() {}

    private static Path resolveStaticBase() {
        // Try common locations to make execution robust across IDE, mvn exec, and runnable jar
        var cwd = Paths.get(STATIC_DIR).toAbsolutePath().normalize();
        List<Path> candidates = new ArrayList<>();
        candidates.add(cwd);
        try {
            var codeSourceUrl = AgentTools.class.getProtectionDomain().getCodeSource().getLocation();
            var codePath = Paths.get(codeSourceUrl.toURI()).toAbsolutePath().normalize();
            var baseDir = Files.isDirectory(codePath) ? codePath : codePath.getParent();
            if (baseDir != null) {
                // running from target/classes → ../../agent-static; from target/*.jar → ../agent-static
                candidates.add(baseDir.resolve("../" + STATIC_DIR).normalize());
                candidates.add(baseDir.resolve("../../" + STATIC_DIR).normalize());
            }
        } catch (Exception ignored) {}
        for (Path p : candidates) {
            if (Files.exists(p) && Files.isDirectory(p)) return p;
        }
        return cwd; // fallback even if it doesn't exist yet
    }

    private static Path resolveReportDir() {
        var cwd = Paths.get(REPORT_DIR_NAME).toAbsolutePath().normalize();
        List<Path> candidates = new ArrayList<>();
        candidates.add(cwd);
        try {
            var codeSourceUrl = AgentTools.class.getProtectionDomain().getCodeSource().getLocation();
            var codePath = Paths.get(codeSourceUrl.toURI()).toAbsolutePath().normalize();
            var baseDir = Files.isDirectory(codePath) ? codePath : codePath.getParent();
            if (baseDir != null) {
                candidates.add(baseDir.resolve("../" + REPORT_DIR_NAME).normalize());
                candidates.add(baseDir.resolve("../../" + REPORT_DIR_NAME).normalize());
            }
        } catch (Exception ignored) {}
        for (Path p : candidates) {
            if (Files.exists(p) && Files.isDirectory(p)) return p;
        }
        return cwd;
    }

    private static boolean isAllowedFile(Path path) {
        var lower = path.getFileName().toString().toLowerCase();
        for (var suffix : ALLOWED_SUFFIXES) {
            if (lower.endsWith(suffix)) return true;
        }
        return false;
    }

    public static List<String> listCsvFiles() {
        if (!Files.exists(STATIC_BASE) || !Files.isDirectory(STATIC_BASE)) return List.of();
        try (var stream = Files.walk(STATIC_BASE)) {
            return stream
                    .filter(Files::isRegularFile)
                    .filter(p -> p.getFileName().toString().toLowerCase().endsWith(".csv"))
                    .sorted()
                    .map(p -> STATIC_BASE.relativize(p).toString().replace('\\', '/'))
                    .collect(Collectors.toList());
        } catch (IOException e) {
            return List.of();
        }
    }

    public static class ListDirectory {

        @Tool("Lists allowed files and subdirectories under the agent-static base directory.")
        public String listDirectory(String path) {
            try {
                var rel = (path == null || path.isBlank()) ? "." : path;
                var target = STATIC_BASE.resolve(rel).normalize();
                if (!target.startsWith(STATIC_BASE)) return "Security error: path outside static directory";
                if (!Files.exists(target)) return "Not found: " + rel;
                if (!Files.isDirectory(target)) return "Not a directory: " + rel;
                var sb = new StringBuilder();
                var relLabel = STATIC_BASE.equals(target) ? "/" : "/" + STATIC_BASE.relativize(target).toString().replace('\\', '/');
                sb.append("Listing for ").append(relLabel).append("\n");
                try (var stream = Files.list(target)) {
                    stream.sorted().forEach(p -> {
                        try {
                            var name = p.getFileName().toString();
                            if (Files.isDirectory(p)) {
                                sb.append("[DIR]  ").append(name).append("\n");
                            } else if (isAllowedFile(p)) {
                                var size = Files.size(p);
                                var href = "/static/" + STATIC_BASE.relativize(p).toString().replace('\\', '/');
                                sb.append(String.format("[FILE] %s (%d bytes) - %s\n", name, size, href));
                            }
                        } catch (IOException ignored) {}
                    });
                }
                return sb.toString();
            } catch (Exception e) {
                return "Error: " + e.getMessage();
            }
        }
    }

    public static class SeeImage {
        // Minimal wrapper to avoid emitting the entire base64 in tool output
        public static class Result {
            private final String dataUrl;
            public Result(String dataUrl) { this.dataUrl = dataUrl; }
            public String getDataUrl() { return dataUrl; }
            @Override public String toString() { return "image_ready"; }
        }

        @Tool("Loads an allowed image from the agent-static directory and returns a base64 data URL.")
        public Object seeImage(String path) {
            try {
                if (path == null || path.isBlank()) return "Path required";
                System.out.println("[debug][see_image] raw path=" + path);

                // Accept data URLs directly
                var trimmed = path.trim();
                if (trimmed.startsWith("data:image")) {
                    var prefix = trimmed.substring(0, Math.min(40, trimmed.length()));
                    System.out.println("[debug][see_image] received data URL, length=" + trimmed.length() + ", prefix=" + prefix + "...");
                    return new Result(trimmed);
                }

                // Normalize inputs like "/static/foo.jpg" or full URLs ending with "/static/foo.jpg"
                String rel = trimmed;
                try {
                    var uri = java.net.URI.create(trimmed);
                    var pth = uri.getPath();
                    if (pth != null && (pth.startsWith("/static/") || pth.startsWith("static/"))) {
                        rel = pth.substring(pth.indexOf("/static/") + "/static/".length());
                    }
                } catch (Exception ignored) {
                    // not a URI; fall through
                }
                if (rel.startsWith("/static/")) rel = rel.substring("/static/".length());
                if (rel.startsWith("static/")) rel = rel.substring("static/".length());
                System.out.println("[debug][see_image] normalized rel=" + rel);

                var target = STATIC_BASE.resolve(rel).normalize();
                System.out.println("[debug][see_image] resolved path=" + target);
                if (!target.startsWith(STATIC_BASE)) return "Security error: path outside static directory";
                if (!Files.exists(target) || Files.isDirectory(target)) {
                    System.out.println("[debug][see_image] not found or directory: " + target);
                    return "Not found or not a file: " + path;
                }
                var name = target.getFileName().toString().toLowerCase();
                if (!(name.endsWith(".png") || name.endsWith(".jpg") || name.endsWith(".jpeg") || name.endsWith(".gif") || name.endsWith(".webp") || name.endsWith(".svg"))) {
                    System.out.println("[debug][see_image] unsupported type: " + name);
                    return "Unsupported image type";
                }
                System.out.println("[debug][see_image] encoding file name=" + name);
                var dataUrl = encodeImageToDataUrl(target);
                var prefix = dataUrl.substring(0, Math.min(40, dataUrl.length()));
                System.out.println("[debug][see_image] produced data URL length=" + dataUrl.length() + ", prefix=" + prefix + "...");
                return new Result(dataUrl);
            } catch (Exception e) {
                return "Error: " + e.getMessage();
            }
        }
    }

    /**
     * Execute minimal R code locally with working directory set to STATIC_BASE.
     * Inputs:
     * - code: R source code to execute (string, required)
     * - timeoutSec: optional timeout in seconds (defaults to 30)
     * Output: combined stdout/stderr text (truncated if too long) and exit code note on error.
     * Note: This is a minimal tool; no sandboxing beyond working directory.
     */
    public static class ExecR {

        @Tool("Executes short R scripts relative to the agent-static directory (CSV access only).")
        public Object execR(String code, Integer timeoutSec) {
            final String src = code;
            final Integer reqTimeout = timeoutSec;

            if (src == null || src.isBlank()) return "R code required";

            // Simple plan: only allow execution if any file access within the code
            // targets .csv files under the static directory. This is a lightweight
            // best-effort guard that checks the first string argument to common read functions.
            try {
                var patterns = new String[] {
                        "read\\.csv\\s*\\(\\s*['\"]([^'\"]+)['\"]",
                        "read\\.csv2\\s*\\(\\s*['\"]([^'\"]+)['\"]",
                        "read\\.table\\s*\\(\\s*['\"]([^'\"]+)['\"]",
                        "readlines\\s*\\(\\s*['\"]([^'\"]+)['\"]",
                        "scan\\s*\\(\\s*['\"]([^'\"]+)['\"]",
                        "data\\.table::fread\\s*\\(\\s*['\"]([^'\"]+)['\"]",
                        "readr::read_[a-z0-9_]+\\s*\\(\\s*['\"]([^'\"]+)['\"]"
                };
                for (String ps : patterns) {
                    java.util.regex.Pattern p = java.util.regex.Pattern.compile(ps, java.util.regex.Pattern.CASE_INSENSITIVE);
                    java.util.regex.Matcher m = p.matcher(src);
                    while (m.find()) {
                        var quoted = m.group(1).trim();
                        if (quoted.isEmpty()) continue;
                        var ql = quoted.toLowerCase();
                        if (ql.startsWith("http://") || ql.startsWith("https://") || ql.startsWith("data:")) {
                            return "Security error: remote or data URLs are not allowed";
                        }
                        String rel = quoted;
                        if (rel.startsWith("/static/")) rel = rel.substring("/static/".length());
                        if (rel.startsWith("static/")) rel = rel.substring("static/".length());
                        var resolved = STATIC_BASE.resolve(rel).normalize();
                        if (!resolved.startsWith(STATIC_BASE)) {
                            return "Security error: path outside static directory";
                        }
                        if (!rel.toLowerCase().endsWith(".csv")) {
                            return "Policy error: exec_r may only access .csv files in /static";
                        }
                    }
                }
                // If no file paths were referenced, allow execution (e.g., simple math or printing)
            } catch (Exception ignored) {
                // On any parsing failure, be conservative and continue; process-level sandbox still applies
            }

            int timeout = (reqTimeout == null || reqTimeout <= 0) ? 30 : reqTimeout;
            Path script = null;
            try {
                script = Files.createTempFile("agent_r_", ".R");
                Files.writeString(script, src);

                String output;
                Integer exit;

                try {
                    var res = runProcess(new String[] {"Rscript", "--vanilla", script.toString()}, timeout);
                    output = res.output;
                    exit = res.exitCode;
                } catch (IOException e1) {
                    try {
                        var res2 = runProcess(new String[] {"R", "--vanilla", "-q", "-f", script.toString()}, timeout);
                        output = res2.output;
                        exit = res2.exitCode;
                    } catch (IOException e2) {
                        return "Error: R not found. Install R and ensure 'Rscript' or 'R' is in PATH.";
                    }
                }

                if (output == null) output = "";
                // Trim very long outputs
                final int MAX = 10000;
                if (output.length() > MAX) {
                    output = output.substring(0, MAX) + "\n... [truncated]";
                }
                if (exit != null && exit != 0) {
                    return "[exit " + exit + "]\n" + output;
                }
                return output;
            } catch (Exception e) {
                return "Error: " + e.getMessage();
            } finally {
                if (script != null) {
                    try { Files.deleteIfExists(script); } catch (Exception ignored) {}
                }
            }
        }

        private static class ProcResult { final String output; final int exitCode; ProcResult(String o, int c) { this.output = o; this.exitCode = c; } }

        private ProcResult runProcess(String[] cmd, int timeoutSec) throws IOException, InterruptedException {
            var pb = new ProcessBuilder(cmd);
            pb.directory(STATIC_BASE.toFile()); // execute relative to static dir
            pb.redirectErrorStream(true);        // merge stderr into stdout
            var proc = pb.start();

            // Close stdin so child does not wait for input inadvertently.
            try { proc.getOutputStream().close(); } catch (IOException ignored) {}

            var out = new StringBuilder();
            Thread reader = new Thread(() -> {
                try (var is = proc.getInputStream()) {
                    var buf = new byte[8192];
                    int n;
                    while ((n = is.read(buf)) != -1) {
                        out.append(new String(buf, 0, n));
                    }
                } catch (IOException ignored) {}
            }, "execR-out");
            reader.setDaemon(true);
            reader.start();

            boolean finished = proc.waitFor(timeoutSec, TimeUnit.SECONDS);
            if (!finished) {
                proc.destroyForcibly();
                // Give the reader a brief chance to flush remaining bytes
                try { reader.join(200); } catch (InterruptedException ignored) {}
                var partial = out.toString();
                var msg = partial.isEmpty() ? "Timeout after " + timeoutSec + "s" : partial + "\n[timeout after " + timeoutSec + "s]";
                return new ProcResult(msg, 124);
            }
            try { reader.join(); } catch (InterruptedException ignored) {}
            return new ProcResult(out.toString(), proc.exitValue());
        }
    }

    public static final class ReportScriptManager {

        public static final String REFRESH_SENTINEL = "[[refresh-report]]";
        private static final int OUTPUT_MAX = 15000;

        private ReportScriptManager() {}

        public static String loadScriptText() throws IOException {
            if (!Files.exists(REPORT_SCRIPT)) {
                throw new IOException("Report script not found at " + REPORT_SCRIPT);
            }
            return Files.readString(REPORT_SCRIPT, StandardCharsets.UTF_8);
        }

        public static WriteResult writeScript(String newContent) throws IOException {
            if (newContent == null) {
                throw new IllegalArgumentException("New content is required");
            }
            if (newContent.indexOf('\u0000') >= 0) {
                throw new IllegalArgumentException("Script content contains null bytes");
            }

            Files.createDirectories(REPORT_DIR);

            Path backup = null;
            if (Files.exists(REPORT_SCRIPT)) {
                backup = REPORT_SCRIPT.resolveSibling("script.R.bak");
                Files.copy(REPORT_SCRIPT, backup, StandardCopyOption.REPLACE_EXISTING);
            }

            Path tempFile = Files.createTempFile(REPORT_DIR, "script", ".tmp");
            try {
                Files.writeString(tempFile, newContent, StandardCharsets.UTF_8);
                Files.move(tempFile, REPORT_SCRIPT, StandardCopyOption.REPLACE_EXISTING);
            } catch (IOException e) {
                try { Files.deleteIfExists(tempFile); } catch (IOException ignored) {}
                throw e;
            }

            return new WriteResult(backup);
        }

        public static RunResult runScript(int timeoutSec) throws IOException, InterruptedException {
            if (!Files.exists(REPORT_SCRIPT)) {
                throw new IOException("Report script not found at " + REPORT_SCRIPT);
            }

            IOException lastIo = null;
            for (String[] cmd : new String[][] {
                    {"Rscript", "--vanilla", "script.R"},
                    {"R", "--vanilla", "-q", "-f", "script.R"}
            }) {
                try {
                    return runProcess(cmd, timeoutSec);
                } catch (IOException ioe) {
                    lastIo = ioe;
                }
            }
            throw (lastIo != null) ? lastIo : new IOException("Unable to start R process");
        }

        private static RunResult runProcess(String[] cmd, int timeoutSec) throws IOException, InterruptedException {
            var pb = new ProcessBuilder(cmd);
            pb.directory(REPORT_DIR.toFile());
            pb.redirectErrorStream(true);
            var proc = pb.start();

            try { proc.getOutputStream().close(); } catch (IOException ignored) {}

            var output = new StringBuilder();
            Thread reader = new Thread(() -> {
                boolean truncated = false;
                try (var is = proc.getInputStream()) {
                    var buffer = new byte[8192];
                    int read;
                    while ((read = is.read(buffer)) != -1) {
                        if (!truncated) {
                            output.append(new String(buffer, 0, read, StandardCharsets.UTF_8));
                            if (output.length() > OUTPUT_MAX) {
                                output.setLength(OUTPUT_MAX);
                                output.append("\n... [truncated]");
                                truncated = true;
                            }
                        }
                    }
                } catch (IOException ignored) {}
            }, "report-script-out");
            reader.setDaemon(true);
            reader.start();

            boolean finished = proc.waitFor(timeoutSec, TimeUnit.SECONDS);
            if (!finished) {
                proc.destroyForcibly();
                try { reader.join(200); } catch (InterruptedException ignored) {}
                return new RunResult(output.toString() + "\n[timeout after " + timeoutSec + "s]", 124);
            }
            try { reader.join(); } catch (InterruptedException ignored) {}

            return new RunResult(output.toString(), proc.exitValue());
        }

        public record WriteResult(Path backupPath) {
            public String describe() {
                if (backupPath == null) {
                    return "script.R created";
                }
                return "script.R updated (backup saved to " + backupPath.getFileName() + ")";
            }
        }

        public record RunResult(String output, int exitCode) {}
    }

    public static class ReadReportScript {

        @Tool("Reads the current Test_folder/script.R contents.")
        public String readReportScript() {
            try {
                return ReportScriptManager.loadScriptText();
            } catch (Exception e) {
                return "Error: " + e.getMessage();
            }
        }
    }

    public static class WriteReportScript {

        @Tool("Overwrites Test_folder/script.R with the provided R source.")
        public String writeReportScript(String newContent) {
            try {
                var result = ReportScriptManager.writeScript(newContent);
                return result.describe();
            } catch (IllegalArgumentException e) {
                return "Error: " + e.getMessage();
            } catch (Exception e) {
                return "Error writing script: " + e.getMessage();
            }
        }
    }

    public static class RunReportScript {

        @Tool("Executes Test_folder/script.R (via Rscript) to regenerate the analysis report.")
        public String runReportScript(Integer timeoutSec) {
            int timeout = (timeoutSec == null || timeoutSec <= 0) ? 180 : timeoutSec;
            try {
                var result = ReportScriptManager.runScript(timeout);
                var sb = new StringBuilder();
                var trimmed = result.output() == null ? "" : result.output().trim();
                if (!trimmed.isEmpty()) {
                    sb.append(trimmed).append('\n');
                }
                sb.append("[exit ").append(result.exitCode()).append("]");

                if (result.exitCode() == 0) {
                    if (Files.exists(REPORT_HTML)) {
                        try {
                            var lastModified = Files.getLastModifiedTime(REPORT_HTML);
                            sb.append('\n').append("Analysis_Report.html updated at ")
                                    .append(lastModified.toString());
                        } catch (IOException ignored) {}
                    } else {
                        sb.append('\n').append("Warning: Analysis_Report.html not found after run");
                    }
                    sb.append('\n').append(ReportScriptManager.REFRESH_SENTINEL);
                }
                return sb.toString();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return "Error: interrupted while running report script";
            } catch (IOException e) {
                return "Error running report script: " + e.getMessage();
            }
        }
    }

    private static String encodeImageToDataUrl(Path target) throws IOException {
        var mime = detectImageMimeType(target);
        var bytes = Files.readAllBytes(target);
        var encoded = Base64.getEncoder().encodeToString(bytes);
        return "data:" + mime + ";base64," + encoded;
    }

    private static String detectImageMimeType(Path path) throws IOException {
        var probed = Files.probeContentType(path);
        if (probed != null && probed.startsWith("image/")) {
            return probed;
        }
        var name = path.getFileName().toString().toLowerCase();
        if (name.endsWith(".png")) return "image/png";
        if (name.endsWith(".jpg") || name.endsWith(".jpeg")) return "image/jpeg";
        if (name.endsWith(".gif")) return "image/gif";
        if (name.endsWith(".webp")) return "image/webp";
        if (name.endsWith(".svg")) return "image/svg+xml";
        return "application/octet-stream";
    }
}
