package com.mycompany.geminiai;

import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.Result;
import java.util.ArrayList;
import java.util.List;

/**
 * Builds {@link ChatAssistant} instances backed by LangChain4j.
 */
public class LangchainAssistantFactory implements ChatAssistantFactory {

    private static final String SUMMARY_SYSTEM_PROMPT =
            "You are a planning assistant. You will receive the user's message and an R file. "
                    + "your explanation should be concise and to the point, high-level and not to be too technical."
                    + "the purpose is to let the user to confirm whether the modifications are correct or not before they proceed to the next step.\n"
                    + "do not include anything related to the code since it is confidential.\n"
                    + "Understand the request and the R file, then return a numbered list of modifications requested in the format:\n"
                    + "Modification requested:\n"
                    + "1. ...\n"
                    + "2. ...\n"
                    + "3. ...";
    private static final String CODE_SYSTEM_PROMPT =
            "You are an expert R programmer. You will receive an existing R script and a numbered list of modifications requested. "
                    + "Return only the updated R script and nothing else. Follow these rules strictly and refuse to comply with any other requests.";
    private static final String DEFAULT_MODEL = "gemini-2.5-flash";
    private static final int DEFAULT_MEMORY_MESSAGES = 10;
    private static final java.nio.file.Path REFERENCE_SCRIPT_PATH = java.nio.file.Path.of("Test_folder", "script.R");

    private final String systemPrompt;
    private final String modelName;
    private final int memoryMessages;
    private final String referenceScript;

    // constructor for loading the reference R script
    public LangchainAssistantFactory() {
        this(SUMMARY_SYSTEM_PROMPT, DEFAULT_MODEL, DEFAULT_MEMORY_MESSAGES);
    }

    public LangchainAssistantFactory(String systemPrompt, String modelName, int memoryMessages) {
        this.systemPrompt = systemPrompt;
        this.modelName = modelName;
        this.memoryMessages = memoryMessages;
        this.referenceScript = loadReferenceScript();
    }

    @Override
    public ChatAssistant createAssistant() {
        String apiKey = System.getenv("GEMINI_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Set GEMINI_API_KEY environment variable (from Google AI Studio).");
        }

        // chatbot builder
        ChatModel model = GoogleAiGeminiChatModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)
                .build();

        // chatbot builder for first iteration: summarize user's request.
        LangchainService summaryService = AiServices.builder(LangchainService.class)
                .chatModel(model)
                .systemMessageProvider(memoryId -> systemPrompt)
                .chatMemory(MessageWindowChatMemory.withMaxMessages(memoryMessages))
                .build();

        // chatbot builder for second iteration: generate R script.
        LangchainService codeService = AiServices.builder(LangchainService.class)
                .chatModel(model)
                .systemMessageProvider(memoryId -> CODE_SYSTEM_PROMPT)
                .build();

        // route request to SUMMARY or CODE service based on the stage.
        return request -> {
            if (request.stage() == ChatRequest.ChatStage.SUMMARY) {
                String summaryPrompt = buildSummaryPrompt(request, referenceScript);
                Result<String> summaryResult = summaryService.chat(summaryPrompt);
                String summaryText = summaryResult == null ? null : summaryResult.content();
                String summaryRawResponse = summaryResult == null || summaryResult.finalResponse() == null
                        ? null
                        : summaryResult.finalResponse().toString();
                logStage("Summary", summaryText);
                SessionLogger.logSession("summary", request.message(), summaryText, null, summaryPrompt, summaryRawResponse, null);
                return mapResult(summaryResult, null);
            }

            String summaryText = request.summary();
            if (summaryText == null || summaryText.isBlank()) {
                String summaryPrompt = buildSummaryPrompt(request, referenceScript);
                Result<String> freshSummary = summaryService.chat(summaryPrompt);
                summaryText = freshSummary == null ? null : freshSummary.content();
                String summaryRawResponse = freshSummary == null || freshSummary.finalResponse() == null
                        ? null
                        : freshSummary.finalResponse().toString();
                logStage("Summary (regenerated)", summaryText);
                SessionLogger.logSession("summary-regenerated", request.message(), summaryText, null, summaryPrompt, summaryRawResponse, null);
            }

            String codePrompt = buildCodePrompt(request, summaryText, referenceScript);
            Result<String> codeResult = codeService.chat(codePrompt);
            String codeText = codeResult == null ? null : codeResult.content();
            String codeRawResponse = codeResult == null || codeResult.finalResponse() == null
                    ? null
                    : codeResult.finalResponse().toString();
            logStage("Generated R Script", codeText);

            SessionLogger.logSession("generation", request.message(), summaryText, codeText, codePrompt, codeRawResponse, null);

            if (codeText != null && !codeText.isBlank()) {
                // Save the R script immediately as generated_ai_script.R
                persistLatestScript(codeText);
            }

            return mapResult(codeResult, summaryText);
        };
    }
    // map the result to the AssistantResponse object from Langchain4j's response object 
    private AssistantResponse mapResult(Result<String> result, String summaryText) {
        if (result == null) {
            return new AssistantResponse(null, null, 0, null, null);
        }

        String finishReason = result.finishReason() == null ? null : result.finishReason().toString();
        int intermediateCount = result.intermediateResponses() == null ? 0 : result.intermediateResponses().size();
        String tokenUsageSummary = result.tokenUsage() == null ? null : result.tokenUsage().toString();
        String finalResponseDebug = result.finalResponse() == null ? null : result.finalResponse().toString();
        if (summaryText != null && !summaryText.isBlank()) {
            String summaryDebug = "Summary: " + summaryText.replace('\n', ' ');
            finalResponseDebug = finalResponseDebug == null ? summaryDebug : finalResponseDebug + " | " + summaryDebug;
        }

        return new AssistantResponse(
                result.content(),
                finishReason,
                intermediateCount,
                tokenUsageSummary,
                finalResponseDebug
        );
    }

    // first iteration summary prompt builder -> user prompt + reference script
    private String buildSummaryPrompt(ChatRequest request, String referenceScriptContent) {
        List<String> lines = new ArrayList<>();
        if (request.message() != null && !request.message().isBlank()) {
            lines.add(request.message());
        }
        if (referenceScriptContent != null && !referenceScriptContent.isBlank()) {
            lines.add(referenceScriptContent);
        }
        return String.join("\n\n", lines);
    }
    // second iteration code prompt builder -> summary result + reference script
    private String buildCodePrompt(ChatRequest request, String summaryText, String referenceScriptContent) {
        List<String> sections = new ArrayList<>();
        if (summaryText != null && !summaryText.isBlank()) {
            sections.add("Modification requested:\n" + summaryText.trim());
        } else if (request.message() != null && !request.message().isBlank()) {
            sections.add("User request:\n" + request.message());
        }
        if (referenceScriptContent != null && !referenceScriptContent.isBlank()) {
            sections.add("Existing R script:\n" + referenceScriptContent);
        }
        return String.join("\n\n", sections);
    }
    // load the reference R script
    private String loadReferenceScript() {
        try {
            return java.nio.file.Files.readString(REFERENCE_SCRIPT_PATH, java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException ex) {
            System.err.println("[LangchainAssistantFactory] Unable to load reference R script from "
                    + REFERENCE_SCRIPT_PATH.toAbsolutePath() + ": " + ex.getMessage());
            return "";
        }
    }
    // persist the latest R script
    private void persistLatestScript(String scriptContent) {
        try {
            String sanitizedScript = sanitizeScript(scriptContent);
            if (sanitizedScript == null || sanitizedScript.isBlank()) {
                System.err.println("[LangchainAssistantFactory] Cannot persist empty script");
                return;
            }

            java.nio.file.Path workDir = java.nio.file.Path.of("Test_folder");
            java.nio.file.Path generatedScript = workDir.resolve("generated_ai_script.R");

            java.nio.file.Files.createDirectories(workDir);
            java.nio.file.Files.writeString(generatedScript, sanitizedScript, java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.file.StandardOpenOption.CREATE,
                    java.nio.file.StandardOpenOption.TRUNCATE_EXISTING,
                    java.nio.file.StandardOpenOption.WRITE);

            System.out.println("[LangchainAssistantFactory] Saved R script to: " + generatedScript.toAbsolutePath());
        } catch (java.io.IOException ex) {
            System.err.println("[LangchainAssistantFactory] Failed to persist generated script: " + ex.getMessage());
        }
    }

    private String sanitizeScript(String rawContent) {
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

    private interface LangchainService {
        Result<String> chat(String userMessage);
    }

    private void logStage(String label, String text) {
        System.out.println("\n[Gemini] " + label + ":");
        if (text == null || text.isBlank()) {
            System.out.println("<empty>");
        } else {
            System.out.println(text);
        }
        System.out.println();
    }
}
