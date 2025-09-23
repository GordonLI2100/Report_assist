package com.mycompany.geminiai;

import java.util.Objects;

/**
 * Wrapper for a chat request that optionally carries plot customisation context.
 */
public record ChatRequest(String message, PlotCustomizationContext plotContext) {

    public ChatRequest {
        if (message == null || message.isBlank()) {
            throw new IllegalArgumentException("message must not be null or blank");
        }
    }

    public static ChatRequest of(String message) {
        return new ChatRequest(message, null);
    }

    public ChatRequest withPlotContext(PlotCustomizationContext context) {
        if (Objects.equals(plotContext, context)) {
            return this;
        }
        return new ChatRequest(message, context);
    }

    public boolean hasPlotContext() {
        return plotContext != null;
    }
}
