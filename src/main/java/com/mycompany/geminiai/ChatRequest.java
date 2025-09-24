package com.mycompany.geminiai;

import java.util.LinkedHashSet;
import java.util.List;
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
    public enum ChatStage {
        SUMMARY,
        CODE
    }

    public static record PlotCustomizationContext(
            String plotKey,
            String plotType,
            String rFunction,
            String module,
            List<String> helpers,
            String imageSource
    ) {

        public PlotCustomizationContext {
            helpers = helpers == null ? List.of() : List.copyOf(helpers);
        }

        public boolean hasModule() {
            return module != null && !module.isBlank();
        }

        public String toPromptFragment() {
            StringBuilder sb = new StringBuilder();
            sb.append("Plot customization context:\n");
            if (plotKey != null && !plotKey.isBlank()) {
                sb.append("- reportKey: ").append(plotKey).append('\n');
            }
            if (plotType != null && !plotType.isBlank()) {
                sb.append("- plotType: ").append(plotType).append('\n');
            }
            if (rFunction != null && !rFunction.isBlank()) {
                sb.append("- rFunction: ").append(rFunction).append('\n');
            }
            if (hasModule()) {
                sb.append("- module: ").append(module).append('\n');
            }
            if (!helpers().isEmpty()) {
                sb.append("- helpers: ").append(String.join(", ", helpers())).append('\n');
            }
            if (imageSource != null && !imageSource.isBlank()) {
                sb.append("- imageSource: ").append(imageSource).append('\n');
            }
            return sb.toString();
        }

        public PlotCustomizationContext withHelpers(List<String> extraHelpers) {
            if (extraHelpers == null || extraHelpers.isEmpty()) {
                return this;
            }
            LinkedHashSet<String> merged = new LinkedHashSet<>(helpers());
            for (String helper : extraHelpers) {
                if (helper != null && !helper.isBlank()) {
                    merged.add(helper);
                }
            }
            return new PlotCustomizationContext(plotKey, plotType, rFunction, module, List.copyOf(merged), imageSource);
        }

        public PlotCustomizationContext withPlotKey(String key) {
            if (Objects.equals(this.plotKey, key)) {
                return this;
            }
            return new PlotCustomizationContext(key, plotType, rFunction, module, helpers(), imageSource);
        }
    }
}
