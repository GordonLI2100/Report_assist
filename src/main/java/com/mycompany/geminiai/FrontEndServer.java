package com.mycompany.geminiai;

import java.io.*;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.Comparator;
import java.util.Locale;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpExchange;

public class FrontEndServer {

    private static final int PORT = 8081;
    private static HttpServer server;
    private static ChatAssistantFactory assistantFactory;
    private static ChatAssistant assistant;
    private static final PlotMetadataRegistry PLOT_REGISTRY = PlotMetadataRegistry.defaultRegistry();
    private static final Path WORK_DIR = Path.of("Test_folder");
    private static final Path GENERATED_SCRIPT_PATH = WORK_DIR.resolve("generated_ai_script.R");
    private static final Path SCRIPT_REFERENCE = WORK_DIR.resolve("script.R");
    private static final Path GENERATED_RMD_PATH = WORK_DIR.resolve("Analysis_Report.Rmd");
    private static final Path REPORT_ASSETS_DIR = WORK_DIR.resolve("report_assets");
    private static void log(String message) {
        System.out.println("[FrontEndServer] " + java.time.LocalTime.now() + " " + message);
    }

    private static ThreadPoolExecutor executor;

    public static void start(ChatAssistantFactory factory) throws IOException {
        if (factory == null) {
            throw new IllegalArgumentException("ChatAssistantFactory must not be null");
        }
        assistantFactory = factory;

        ensureReferenceArtifacts();

        // Create HTTP server
        server = HttpServer.create(new InetSocketAddress(PORT), 0);

        // Set up routes
        server.createContext("/", new StaticFileHandler());
        server.createContext("/styles.css", new StaticFileHandler());
        server.createContext("/app.js", new StaticFileHandler());
        server.createContext("/api/chat", new ChatHandler());
        server.createContext("/api/reset", new ResetHandler());
        server.createContext("/api/run-script", new RunScriptHandler());
        server.createContext("/api/generated-script", new GeneratedScriptHandler());

        // Use a thread pool for better performance
        ThreadPoolExecutor threadPoolExecutor = (ThreadPoolExecutor) Executors.newFixedThreadPool(10);
        executor = threadPoolExecutor;
        server.setExecutor(executor);

        server.start();
        log("HTTP server started on port " + PORT);
        log("Routes: /, /styles.css, /app.js, /api/chat, /api/reset, /api/run-script, /api/generated-script");
        log("Open http://localhost:" + PORT + " in your browser");
        initializeAssistant();
    }

    private static void initializeAssistant() {
        if (assistantFactory == null) {
            throw new IllegalStateException("Assistant factory not configured");
        }
        assistant = assistantFactory.createAssistant();
        if (assistant == null) {
            throw new IllegalStateException("Assistant factory produced null instance");
        }
        log("Assistant initialized");
    }

    public static void stop() {
        log("Stopping server");
        if (server != null) {
            server.stop(0);
            log("HTTP server stopped");
            server = null;
        }
        shutdownExecutor();
        cleanupGeneratedArtifacts();
    }

    private static void shutdownExecutor() {
        if (executor == null) {
            return;
        }
        executor.shutdown();
        try {
            if (!executor.awaitTermination(5, TimeUnit.SECONDS)) {
                executor.shutdownNow();
                executor.awaitTermination(5, TimeUnit.SECONDS);
            }
        } catch (InterruptedException ex) {
            executor.shutdownNow();
            Thread.currentThread().interrupt();
        } finally {
            executor = null;
        }
    }

    private static void cleanupGeneratedArtifacts() {
        if (Files.notExists(WORK_DIR)) {
            return;
        }

        try (Stream<Path> files = Files.walk(WORK_DIR)) {
            files.sorted(Comparator.reverseOrder())
                    .forEach(path -> {
                        if (Files.isRegularFile(path) && shouldDeleteFile(path)) {
                            deleteQuietly(path);
                        } else if (Files.isDirectory(path) && shouldDeleteDirectory(path)) {
                            deleteQuietly(path);
                        }
                    });
        } catch (IOException ex) {
            log("Failed to clean Test_folder: " + ex.getMessage());
        }
    }

    private static boolean shouldDeleteFile(Path path) {
        if (path.equals(GENERATED_SCRIPT_PATH) || path.equals(GENERATED_RMD_PATH)) {
            return true;
        }
        String fileName = path.getFileName().toString();
        String lowerName = fileName.toLowerCase(Locale.ROOT);
        if (".ds_store".equals(lowerName)) {
            return true;
        }
        return lowerName.endsWith(".html")
                || lowerName.endsWith(".htm")
                || lowerName.endsWith(".rmd")
                || lowerName.endsWith(".png")
                || lowerName.endsWith(".jpg")
                || lowerName.endsWith(".jpeg")
                || lowerName.endsWith(".svg")
                || lowerName.endsWith(".pdf")
                || lowerName.endsWith(".css")
                || lowerName.endsWith(".log")
                || lowerName.endsWith(".txt")
                || lowerName.endsWith(".json")
                || lowerName.endsWith(".rdata")
                || lowerName.endsWith(".rds")
                || lowerName.endsWith(".csv")
                || lowerName.endsWith(".tsv")
                || lowerName.endsWith(".xlsx");
    }

    private static boolean shouldDeleteDirectory(Path path) {
        return path.startsWith(REPORT_ASSETS_DIR) && !path.equals(WORK_DIR);
    }

    private static void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
            log("Deleted " + path.toAbsolutePath());
        } catch (IOException ex) {
            log("Unable to delete " + path.toAbsolutePath() + ": " + ex.getMessage());
        }
    }

    private static void ensureReferenceArtifacts() {
        try {
            Path scriptPath = SCRIPT_REFERENCE.toAbsolutePath().normalize();
            Path workDirPath = WORK_DIR.toAbsolutePath().normalize();

            if (Files.notExists(scriptPath)) {
                log("Skipping reference script generation: script.R not found");
                return;
            }

            Files.createDirectories(workDirPath);

            log("Running script.R to materialise reference assets");
            ProcessBuilder builder = new ProcessBuilder("Rscript", scriptPath.toString());
            builder.directory(workDirPath.toFile());
            builder.redirectErrorStream(true);

            Process process = builder.start();
            boolean finished = process.waitFor(5, TimeUnit.MINUTES);
            if (!finished) {
                process.destroyForcibly();
                throw new IllegalStateException("script.R timed out after 5 minutes");
            }

            if (process.exitValue() != 0) {
                String output = new String(process.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
                throw new IllegalStateException("script.R exited with code " + process.exitValue() + ":\n" + output);
            }

            log("script.R completed successfully");
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while running script.R", ex);
        } catch (IOException ex) {
            throw new IllegalStateException("Failed to run script.R: " + ex.getMessage(), ex);
        }
    }

    // Handler for serving static files
    static class StaticFileHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            try {
                String method = exchange.getRequestMethod();
                String path = exchange.getRequestURI().getPath();
                log("Static request: " + method + " " + path);
                String filePath;
                if ("/".equals(path)) {
                    filePath = "index.html";
                } else {
                    filePath = path.substring(1); // Remove leading slash
                }

                byte[] bytes = null;
                String contentType = "application/octet-stream";
                String logLabel = filePath;

                if (bytes == null) {
                    // Try classpath first
                    try (InputStream resourceStream = getClass().getClassLoader().getResourceAsStream("com/mycompany/resources/" + filePath)) {
                        if (resourceStream != null) {
                            bytes = resourceStream.readAllBytes();
                            contentType = getContentType(filePath);
                            logLabel = "classpath:com/mycompany/resources/" + filePath;
                        }
                    }
                }

                if (bytes == null) {
                    // Try working directory fallback
                    Path filePathObj = Paths.get(filePath);
                    if (Files.exists(filePathObj) && Files.isRegularFile(filePathObj)) {
                        bytes = Files.readAllBytes(filePathObj);
                        contentType = getContentType(filePathObj.getFileName().toString());
                        logLabel = filePathObj.toAbsolutePath().toString();
                    }
                }

                if (bytes != null) {
                    // Set headers
                    exchange.getResponseHeaders().set("Content-Type", contentType);
                    exchange.getResponseHeaders().set("Cache-Control", "no-cache");

                    exchange.sendResponseHeaders(200, bytes.length);

                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(bytes);
                    }
                    log("Served static file: " + logLabel + " (" + bytes.length + " bytes, contentType=" + contentType + ")");
                } else {
                    // File not found
                    String response = "File not found: " + filePath;
                    exchange.sendResponseHeaders(404, response.length());
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write(response.getBytes());
                    }
                    log("Static file NOT FOUND: " + filePath);
                }
            } catch (Exception e) {
                String response = "Error: " + e.getMessage();
                exchange.sendResponseHeaders(500, response.length());
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response.getBytes());
                }
                log("Static handler error: " + e.getMessage());
            }
        }

        private String getContentType(String filePath) {
            if (filePath.endsWith(".html")) return "text/html";
            if (filePath.endsWith(".css")) return "text/css";
            if (filePath.endsWith(".js")) return "application/javascript";
            return "application/octet-stream";
        }
    }

    // Handler for chat endpoint
    static class ChatHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equals(exchange.getRequestMethod())) {
                // Allow GET for health check
                if ("GET".equals(exchange.getRequestMethod())) {
                    exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
                    exchange.sendResponseHeaders(200, 0);
                    try (OutputStream os = exchange.getResponseBody()) {
                        os.write("ok".getBytes(StandardCharsets.UTF_8));
                    }
                    log("Health check GET /api/chat -> 200 ok");
                    return;
                }
                exchange.getResponseHeaders().set("Allow", "POST, GET");
                exchange.sendResponseHeaders(405, -1);
                log("/api/chat -> 405 method not allowed: " + exchange.getRequestMethod());
                return;
            }

            try {
                log("/api/chat POST received");
                // Read request body
                InputStreamReader isr = new InputStreamReader(exchange.getRequestBody(), StandardCharsets.UTF_8);
                BufferedReader br = new BufferedReader(isr);
                StringBuilder body = new StringBuilder();
                String line;
                while ((line = br.readLine()) != null) {
                    body.append(line);
                }
                br.close();

                String requestBody = body.toString();
                log("/api/chat request body length=" + requestBody.length());
                if (!requestBody.isEmpty()) {
                    log("/api/chat request body raw=" + requestBody);
                }
                String userMessage = extractJsonString(requestBody, "message");

                if (userMessage == null || userMessage.isBlank()) {
                    exchange.sendResponseHeaders(400, -1);
                    log("/api/chat missing or empty 'message' field");
                    return;
                }
                log("/api/chat parsed message length=" + userMessage.length());
                ChatRequest chatRequest = buildChatRequest(userMessage, requestBody);
                log("/api/chat stage=" + chatRequest.stage());
                if (chatRequest.hasPlotContext()) {
                    log("/api/chat resolved plot context=" + chatRequest.plotContext());
                }

                // Set response headers for streaming
                exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
                exchange.getResponseHeaders().set("Cache-Control", "no-cache");
                exchange.getResponseHeaders().set("Connection", "keep-alive");
                exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
                // Disable proxies from buffering the response to allow incremental streaming
                exchange.getResponseHeaders().set("Cache-Control", "no-cache, no-transform");
                exchange.getResponseHeaders().set("X-Accel-Buffering", "no");

                // Send 200 status
                exchange.sendResponseHeaders(200, 0);

                try (OutputStream os = exchange.getResponseBody();
                     PrintWriter writer = new PrintWriter(os, true)) {

                    // Get AI response
                    long t0 = System.nanoTime();
                    log("/api/chat invoking assistant with message=" + userMessage);
                    AssistantResponse aiResult = assistant.chat(chatRequest);
                    long t1 = System.nanoTime();
                    long elapsedMs = (t1 - t0) / 1_000_000L;

                    String aiResponse = null;
                    if (aiResult != null) {
                        aiResponse = aiResult.content();
                        logResultMetadata(aiResult);
                    } else {
                        log("/api/chat assistant returned null response");
                    }

                    if (aiResponse == null || aiResponse.isBlank()) {
                        aiResponse = buildEmptyResponseMessage(aiResult);
                    }

                    log("/api/chat assistant.chat completed in " + elapsedMs + " ms, response length=" + aiResponse.length());
                    log("/api/chat assistant raw response=" + aiResponse);
                    if (aiResult != null && aiResult.finalResponseDebug() != null) {
                        SessionLogger.logSession("chat-response", userMessage, null, aiResponse, null, aiResult.finalResponseDebug(), null);
                    }

                    // Stream the response back character by character with small delays
                    // This simulates streaming for a better user experience
                    for (char c : aiResponse.toCharArray()) {
                        writer.write(c);
                        writer.flush();
                        // Small delay between characters (adjust as needed)
                        try {
                            Thread.sleep(10); // 10ms delay between characters
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            break;
                        }
                    }
                    log("/api/chat stream completed");
                }

            } catch (Exception e) {
                System.err.println("Error in chat handler: " + e.getMessage());
                e.printStackTrace();
                String response = "Error: " + e.getMessage();
                exchange.sendResponseHeaders(500, response.length());
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response.getBytes());
                }
                log("/api/chat error: " + e.toString());
            }
        }
    }

    private static ChatRequest buildChatRequest(String userMessage, String requestBody) {
        if (requestBody == null || requestBody.isBlank()) {
            return ChatRequest.of(userMessage);
        }
        String plotKey = extractJsonString(requestBody, "plotKey");
        String imageSource = extractJsonString(requestBody, "imageSource");
        String stageToken = extractJsonString(requestBody, "stage");
        ChatRequest.ChatStage stage = ChatRequest.ChatStage.CODE;
        if (stageToken != null) {
            try {
                stage = ChatRequest.ChatStage.valueOf(stageToken.trim().toUpperCase());
            } catch (IllegalArgumentException ex) {
                log("/api/chat unrecognised stage='" + stageToken + "', defaulting to CODE");
            }
        }
        String summaryText = extractJsonString(requestBody, "summary");
        ChatRequest.PlotCustomizationContext context = null;
        if ((plotKey != null && !plotKey.isBlank()) || (imageSource != null && !imageSource.isBlank())) {
            context = PLOT_REGISTRY.resolve(plotKey, imageSource).orElse(null);
            if (context != null && context.plotKey() == null && plotKey != null && !plotKey.isBlank()) {
                context = context.withPlotKey(plotKey);
            }
        }
        return new ChatRequest(userMessage, context, stage, summaryText);
    }

    private static String extractJsonString(String json, String fieldName) {
        if (json == null || json.isBlank() || fieldName == null || fieldName.isBlank()) {
            return null;
        }
        String needle = "\"" + fieldName + "\"";
        int idx = json.indexOf(needle);
        if (idx < 0) {
            return null;
        }
        idx += needle.length();
        while (idx < json.length() && Character.isWhitespace(json.charAt(idx))) {
            idx++;
        }
        if (idx >= json.length() || json.charAt(idx) != ':') {
            return null;
        }
        idx++;
        while (idx < json.length() && Character.isWhitespace(json.charAt(idx))) {
            idx++;
        }
        if (idx >= json.length() || json.charAt(idx) != '"') {
            return null;
        }
        idx++;
        StringBuilder sb = new StringBuilder();
        boolean escaped = false;
        while (idx < json.length()) {
            char ch = json.charAt(idx);
            if (escaped) {
                sb.append(ch);
                escaped = false;
            } else if (ch == '\\') {
                escaped = true;
            } else if (ch == '"') {
                break;
            } else {
                sb.append(ch);
            }
            idx++;
        }
        return sb.length() == 0 ? null : sb.toString();
    }

    private static void logResultMetadata(AssistantResponse result) {
        if (result == null) {
            log("/api/chat result metadata: <null>");
            return;
        }

        log(String.format(
                "/api/chat result metadata -> finish=%s, intermediateResponses=%d, tokenUsage=%s",
                result.finishReason(), result.intermediateResponseCount(), result.tokenUsageSummary()));

        if (result.finalResponseDebug() != null) {
            log("/api/chat final response=" + result.finalResponseDebug());
        }
    }

    private static String buildEmptyResponseMessage(AssistantResponse result) {
        StringBuilder sb = new StringBuilder("The assistant did not return any text.");
        if (result != null) {
            if (result.finishReason() != null) {
                sb.append(" Finish reason: ").append(result.finishReason());
            }
        }
        sb.append(" Please restate your request or try again.");
        return sb.toString();
    }

    // Handler for reset endpoint
    static class ResetHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equals(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(405, -1);
                log("/api/reset -> 405 method not allowed: " + exchange.getRequestMethod());
                return;
            }

            try {
                // Reset the chat memory by reinitializing the assistant
                initializeAssistant();

                // Send success response
                String response = "{\"status\":\"success\",\"message\":\"Chat has been reset\"}";
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
                exchange.sendResponseHeaders(200, response.length());

                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response.getBytes());
                }
                log("/api/reset completed");

            } catch (Exception e) {
                String response = "{\"status\":\"error\",\"message\":\"" + e.getMessage() + "\"}";
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
                exchange.sendResponseHeaders(500, response.length());

                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response.getBytes());
                }
                log("/api/reset error: " + e.toString());
            }
        }
    }

    // Handler for executing generated R scripts
    static class RunScriptHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"POST".equals(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(405, -1);
                log("/api/run-script -> 405 method not allowed: " + exchange.getRequestMethod());
                return;
            }

            try (InputStream is = exchange.getRequestBody()) {
                String payload = new String(is.readAllBytes(), StandardCharsets.UTF_8);
                String script;
                String summary;
                String requestSummary;

                if (payload.trim().startsWith("{")) {
                    String scriptBase64 = extractJsonString(payload, "scriptBase64");
                    String summaryBase64 = extractJsonString(payload, "summaryBase64");
                    String requestBase64 = extractJsonString(payload, "requestBase64");
                    script = decodeBase64(scriptBase64);
                    summary = decodeBase64(summaryBase64);
                    requestSummary = decodeBase64(requestBase64);
                } else {
                    script = payload;
                    summary = null;
                    requestSummary = null;
                }

                if (script == null || script.isBlank()) {
                    sendRunScriptResponse(exchange, false, "Script payload is empty", "", null, null, null);
                    return;
                }

                RScriptExecutor.ExecutionResult result = RScriptExecutor.execute(script);
                Path logPath = SessionLogger.logSession("execution", requestSummary, summary, script, null, null, result);
                Path reportPath = result.generatedReport();
                Path scriptPath = result.scriptPath();
                if (result.success()) {
                    log("/api/run-script executed successfully (exit=" + result.exitCode() + ")");
                } else {
                    log("/api/run-script failed (exit=" + result.exitCode() + "): " + result.errorMessage());
                }
                sendRunScriptResponse(exchange,
                        result.success(),
                        result.errorMessage(),
                        result.output(),
                        logPath,
                        reportPath,
                        scriptPath);
            } catch (Exception e) {
                log("/api/run-script error: " + e.toString());
                sendRunScriptResponse(exchange, false, e.getMessage(), "", null, null, null);
            }
        }

        private void sendRunScriptResponse(HttpExchange exchange,
                                           boolean success,
                                           String message,
                                           String output,
                                           Path logPath,
                                           Path reportPath,
                                           Path scriptPath) throws IOException {
            String clientReportPath = toClientPath(reportPath);
            String clientScriptPath = toClientPath(scriptPath);
            String json = String.format(
                    "{\"status\":\"%s\",\"message\":\"%s\",\"output\":\"%s\",\"logFile\":\"%s\",\"reportPath\":\"%s\",\"scriptPath\":\"%s\"}",
                    success ? "success" : "error",
                    escapeJson(message == null ? "" : message),
                    escapeJson(output == null ? "" : output),
                    escapeJson(logPath == null ? "" : logPath.toAbsolutePath().toString()),
                    escapeJson(clientReportPath),
                    escapeJson(clientScriptPath)
            );
            byte[] bytes = json.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
            exchange.sendResponseHeaders(success ? 200 : 500, bytes.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(bytes);
            }
        }

        private String escapeJson(String value) {
            return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n");
        }

        private String toClientPath(Path path) {
            if (path == null) {
                return "";
            }
            Path absolute = path.toAbsolutePath();
            Path cwd = Path.of("").toAbsolutePath();
            Path relative;
            try {
                relative = cwd.relativize(absolute);
            } catch (IllegalArgumentException ex) {
                return absolute.toString().replace('\\', '/');
            }
            return relative.toString().replace('\\', '/');
        }

        private String decodeBase64(String base64) {
            if (base64 == null || base64.isBlank()) {
                return "";
            }
            try {
                byte[] decoded = java.util.Base64.getDecoder().decode(base64);
                return new String(decoded, StandardCharsets.UTF_8);
            } catch (IllegalArgumentException ex) {
                log("/api/run-script invalid base64 payload: " + ex.getMessage());
                return "";
            }
        }
    }

    // Handler for serving the latest generated R script
    static class GeneratedScriptHandler implements HttpHandler {
        @Override
        public void handle(HttpExchange exchange) throws IOException {
            if (!"GET".equals(exchange.getRequestMethod())) {
                exchange.getResponseHeaders().set("Allow", "GET");
                exchange.sendResponseHeaders(405, -1);
                log("/api/generated-script -> 405 method not allowed: " + exchange.getRequestMethod());
                return;
            }

            try {
                if (!Files.exists(GENERATED_SCRIPT_PATH)) {
                    exchange.sendResponseHeaders(404, -1);
                    log("/api/generated-script -> 404 not found");
                    return;
                }
                byte[] bytes = Files.readAllBytes(GENERATED_SCRIPT_PATH);
                exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
                exchange.getResponseHeaders().set("Access-Control-Allow-Origin", "*");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(bytes);
                }
                log("/api/generated-script served " + GENERATED_SCRIPT_PATH.toAbsolutePath());
            } catch (Exception ex) {
                String response = "Error: " + ex.getMessage();
                exchange.sendResponseHeaders(500, response.length());
                try (OutputStream os = exchange.getResponseBody()) {
                    os.write(response.getBytes(StandardCharsets.UTF_8));
                }
                log("/api/generated-script error: " + ex);
            }
        }
    }
}

interface ChatAssistant {

    AssistantResponse chat(ChatRequest request);

    default AssistantResponse chat(String userMessage) {
        return chat(ChatRequest.of(userMessage));
    }
}

interface ChatAssistantFactory {

    ChatAssistant createAssistant();
}

record AssistantResponse(
        String content,
        String finishReason,
        int intermediateResponseCount,
        String tokenUsageSummary,
        String finalResponseDebug
) {

    boolean hasContent() {
        return content != null && !content.isBlank();
    }
}
