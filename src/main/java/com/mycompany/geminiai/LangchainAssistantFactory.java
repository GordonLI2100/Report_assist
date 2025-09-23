package com.mycompany.geminiai;

import dev.langchain4j.memory.chat.MessageWindowChatMemory;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import dev.langchain4j.service.AiServices;
import dev.langchain4j.service.Result;

/**
 * Builds {@link ChatAssistant} instances backed by LangChain4j.
 */
public class LangchainAssistantFactory implements ChatAssistantFactory {

    private static final String DEFAULT_SYSTEM_PROMPT =
            "You are an AI assistant supporting the Gemini AI chat demo. Provide helpful, concise answers.";
    private static final String DEFAULT_MODEL = "gemini-2.0-flash";
    private static final int DEFAULT_MEMORY_MESSAGES = 10;

    private final String systemPrompt;
    private final String modelName;
    private final int memoryMessages;

    public LangchainAssistantFactory() {
        this(DEFAULT_SYSTEM_PROMPT, DEFAULT_MODEL, DEFAULT_MEMORY_MESSAGES);
    }

    public LangchainAssistantFactory(String systemPrompt, String modelName, int memoryMessages) {
        this.systemPrompt = systemPrompt;
        this.modelName = modelName;
        this.memoryMessages = memoryMessages;
    }

    @Override
    public ChatAssistant createAssistant() {
        String apiKey = System.getenv("GEMINI_API_KEY");
        if (apiKey == null || apiKey.isBlank()) {
            throw new IllegalStateException("Set GEMINI_API_KEY environment variable (from Google AI Studio).");
        }

        ChatModel model = GoogleAiGeminiChatModel.builder()
                .apiKey(apiKey)
                .modelName(modelName)
                .build();

        LangchainService service = AiServices.builder(LangchainService.class)
                .chatModel(model)
                .systemMessageProvider(memoryId -> systemPrompt)
                .chatMemory(MessageWindowChatMemory.withMaxMessages(memoryMessages))
                .build();

        return userMessage -> mapResult(service.chat(userMessage));
    }

    private AssistantResponse mapResult(Result<String> result) {
        if (result == null) {
            return new AssistantResponse(null, null, 0, null, null);
        }

        String finishReason = result.finishReason() == null ? null : result.finishReason().toString();
        int intermediateCount = result.intermediateResponses() == null ? 0 : result.intermediateResponses().size();
        String tokenUsageSummary = result.tokenUsage() == null ? null : result.tokenUsage().toString();
        String finalResponseDebug = result.finalResponse() == null ? null : result.finalResponse().toString();

        return new AssistantResponse(
                result.content(),
                finishReason,
                intermediateCount,
                tokenUsageSummary,
                finalResponseDebug
        );
    }

    private interface LangchainService {
        Result<String> chat(String userMessage);
    }
}
