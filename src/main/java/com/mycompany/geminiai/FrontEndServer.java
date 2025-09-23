package com.mycompany.geminiai;
import com.mycompany.geminiai.AgentTools.ListDirectory;
import com.mycompany.geminiai.AgentTools.SeeImage;
import com.mycompany.geminiai.AgentTools.ExecR;
import com.mycompany.geminiai.AgentTools.ReadReportScript;
import com.mycompany.geminiai.AgentTools.WriteReportScript;
import com.mycompany.geminiai.AgentTools.RunReportScript;
import com.mycompany.geminiai.AgentTools.ReportScriptManager;
import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import dev.langchain4j.model.output.FinishReason;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.Result;

import java.io.*;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpExchange;

public class FrontEndServer {

    private static final int PORT = 8081;
    private static HttpServer server;
    private static Assistant assistant;
    private static void log(String message) {
        System.out.println("[FrontEndServer] " + java.time.LocalTime.now() + " " + message);
    }

    interface Assistant {
        Result<String> chat(String userMessage);
    }

    public static void start() throws IOException {
        // Initialize the AI assistant
        initializeAssistant();

        // Create HTTP server
        server = HttpServer.create(new InetSocketAddress(PORT), 0);

        // Set up routes
        server.createContext("/", new StaticFileHandler());
        server.createContext("/styles.css", new StaticFileHandler());
        server.createContext("/app.js", new StaticFileHandler());
        server.createContext("/api/chat", new ChatHandler());
        server.createContext("/api/reset", new ResetHandler());

        // Use a thread pool for better performance
        ThreadPoolExecutor threadPoolExecutor = (ThreadPoolExecutor) Executors.newFixedThreadPool(10);
        server.setExecutor(threadPoolExecutor);

        server.start();
        log("HTTP server started on port " + PORT);
        log("Routes: /, /styles.css, /app.js, /api/chat, /api/reset");
        log("Open http://localhost:" + PORT + " in your browser");
    }

    private static void initializeAssistant() {
        String apiKey = System.getenv("GEMINI_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            System.err.println("Set GEMINI_API_KEY environment variable (from Google AI Studio).");
            System.exit(1);
        }

        // Pick a Gemini model served by Google AI Studio (non-Vertex).
        log("Initializing assistant with model=gemini-2.0-flash");
        ChatModel model = GoogleAiGeminiChatModel.builder()
                .apiKey(apiKey)
                .modelName("gemini-2.0-flash")
                .build();

        String systemPrompt = buildSystemPrompt();

        assistant = AiServices.builder(Assistant.class)
                .chatModel(model)
                .tools(new ListDirectory(), new SeeImage(), new ExecR(),
                        new ReadReportScript(), new WriteReportScript(), new RunReportScript())
                .systemMessageProvider(memoryId -> systemPrompt)
                .chatMemory(MessageWindowChatMemory.withMaxMessages(10))
                .build();
        log("Assistant initialized");
    }

    private static String buildSystemPrompt() {
        String scriptBody;
        try {
            scriptBody = ReportScriptManager.loadScriptText();
        } catch (IOException e) {
            scriptBody = "# Unable to load script.R: " + e.getMessage();
        }

        var prompt = new StringBuilder();
        prompt.append("You are an AI assistant responsible for maintaining the R report generator.\n\n")
                .append("Paths of interest:\n")
                .append("- script: ").append(AgentTools.REPORT_SCRIPT.toAbsolutePath()).append('\n')
                .append("- rendered html: ").append(AgentTools.REPORT_HTML.toAbsolutePath()).append("\n\n")
                .append("Workflow expectations:\n")
                .append("- Use `read_report_script` to inspect the current R source.\n")
                .append("- Use `write_report_script` to replace the file with new content (no partial patches).\n")
                .append("- Use `run_report_script` to regenerate the report instead of generic R tooling.\n")
                .append("- After a successful run, include the token ")
                .append(ReportScriptManager.REFRESH_SENTINEL)
                .append(" in your reply so the UI refreshes the iframe.\n")
                .append("- If the run fails, return diagnostics and do not emit the token.\n\n")
                .append("Current Test_folder/script.R contents:\n```r\n")
                .append(scriptBody)
                .append("\n```");
        return prompt.toString();
    }

    public static void stop() {
        if (server != null) {
            server.stop(0);
            log("HTTP server stopped");
        }
    }

    public static Assistant getAssistant() {
        return assistant;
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

                if (path.startsWith("/static/")) {
                    String rel = path.substring("/static/".length());
                    Path candidate = AgentTools.STATIC_BASE.resolve(rel).normalize();
                    if (candidate.startsWith(AgentTools.STATIC_BASE) && Files.isRegularFile(candidate)) {
                        bytes = Files.readAllBytes(candidate);
                        contentType = getContentType(candidate.getFileName().toString());
                        logLabel = "agent-static/" + AgentTools.STATIC_BASE.relativize(candidate).toString().replace('\\', '/');
                    } else {
                        log("Static request under /static not found: " + candidate);
                    }
                }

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
                String userMessage = null;

                // Parse JSON to get user message
                if (requestBody.contains("\"message\":")) {
                    int start = requestBody.indexOf("\"message\":\"") + 11;
                    int end = requestBody.indexOf("\"", start);
                    if (end > start) {
                        userMessage = requestBody.substring(start, end);
                    }
                }

                if (userMessage == null || userMessage.isBlank()) {
                    exchange.sendResponseHeaders(400, -1);
                    log("/api/chat missing or empty 'message' field");
                    return;
                }
                log("/api/chat parsed message length=" + userMessage.length());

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
                    Result<String> aiResult = assistant.chat(userMessage);
                    long t1 = System.nanoTime();
                    long elapsedMs = (t1 - t0) / 1_000_000L;

                    String aiResponse = null;
                    if (aiResult != null) {
                        aiResponse = aiResult.content();
                        logResultMetadata(aiResult);
                    } else {
                        log("/api/chat assistant returned null Result object");
                    }

                    if (aiResponse == null || aiResponse.isBlank()) {
                        aiResponse = buildEmptyResponseMessage(aiResult);
                    }

                    log("/api/chat assistant.chat completed in " + elapsedMs + " ms, response length=" + aiResponse.length());
                    log("/api/chat assistant raw response=" + aiResponse);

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

    private static void logResultMetadata(Result<String> result) {
        if (result == null) {
            log("/api/chat result metadata: <null>");
            return;
        }

        FinishReason finish = result.finishReason();
        var usage = result.tokenUsage();
        int toolCount = result.toolExecutions() == null ? 0 : result.toolExecutions().size();
        int intermediateCount = result.intermediateResponses() == null ? 0 : result.intermediateResponses().size();

        log(String.format(
                "/api/chat result metadata -> finish=%s, toolExecutions=%d, intermediateResponses=%d, tokenUsage=%s",
                finish, toolCount, intermediateCount, usage));

        ChatResponse finalResponse = result.finalResponse();
        if (finalResponse != null) {
            log("/api/chat final response=" + finalResponse);
        }
    }

    private static String buildEmptyResponseMessage(Result<String> result) {
        StringBuilder sb = new StringBuilder("The assistant did not return any text.");
        if (result != null) {
            FinishReason finish = result.finishReason();
            if (finish != null) {
                sb.append(" Finish reason: ").append(finish);
            }
            if (result.toolExecutions() != null && !result.toolExecutions().isEmpty()) {
                sb.append(" Tool executions attempted: ").append(result.toolExecutions().size());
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
}
