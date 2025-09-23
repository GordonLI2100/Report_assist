package com.mycompany.geminiai;

import java.util.Objects;

/**
 * Wrapper for a chat request that optionally carries plot customisation context and stage metadata.
 */
public record ChatRequest(String message,
                          PlotCustomizationContext plotContext,
                          ChatStage stage,
                          String summary) {

    public ChatRequest {
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("message must not be null or blank");
        }
        stage = stage == null ? ChatStage.CODE : stage;
    }

    public static ChatRequest of(String message) {
        return new ChatRequest(message, null, ChatStage.CODE, null);
    }

    public ChatRequest withPlotContext(PlotCustomizationContext context) {
        if (Objects.equals(plotContext, context)) {
            return this;
        }
        return new ChatRequest(message, context, stage, summary);
    }

    public ChatRequest withSummary(String newSummary) {
        if (Objects.equals(summary, newSummary)) {
            return this;
        }
        return new ChatRequest(message, plotContext, stage, newSummary);
    }

    public ChatRequest withStage(ChatStage newStage) {
        if (stage == newStage || newStage == null) {
            return this;
        }
        return new ChatRequest(message, plotContext, newStage, summary);
    }

    public boolean hasPlotContext() {
        return plotContext != null;
    }
}
