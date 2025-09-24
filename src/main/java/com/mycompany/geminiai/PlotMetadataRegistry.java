package com.mycompany.geminiai;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.mycompany.geminiai.ChatRequest.PlotCustomizationContext;

public final class PlotMetadataRegistry {

    private final Map<String, PlotFunctionInfo> reportKeyIndex;
    private final Map<String, PlotFunctionInfo> plotTypeIndex;

    private PlotMetadataRegistry(Map<String, PlotFunctionInfo> reportKeyIndex,
                                 Map<String, PlotFunctionInfo> plotTypeIndex) {
        this.reportKeyIndex = Collections.unmodifiableMap(reportKeyIndex);
        this.plotTypeIndex = Collections.unmodifiableMap(plotTypeIndex);
    }

    public static PlotMetadataRegistry defaultRegistry() {
        Map<String, PlotFunctionInfo> reportKeyIndex = new HashMap<>();
        Map<String, PlotFunctionInfo> plotTypeIndex = new HashMap<>();

        register(reportKeyIndex, plotTypeIndex,
                "volcano",
                new PlotFunctionInfo("PlotDiffVolcano", "PlotDiffVolcano", "differential_expr", List.of("logFC", "FDR")));

        register(reportKeyIndex, plotTypeIndex,
                "heatmap",
                new PlotFunctionInfo("PlotOmicsHeatmap", "PlotOmicsHeatmap", "clustering", List.of("zscore", "palette")));

        register(reportKeyIndex, plotTypeIndex,
                "gsea",
                new PlotFunctionInfo("PlotGSEAEnrichment", "PlotGSEAEnrichment", "enrichment", List.of("barcode", "NES")));

        return new PlotMetadataRegistry(reportKeyIndex, plotTypeIndex);
    }

    private static void register(Map<String, PlotFunctionInfo> reportKeyIndex,
                                 Map<String, PlotFunctionInfo> plotTypeIndex,
                                 String reportKey,
                                 PlotFunctionInfo info) {
        reportKeyIndex.put(reportKey, info);
        plotTypeIndex.put(info.plotType(), info);
    }

    public Optional<PlotCustomizationContext> resolve(String reportKey, String imageSource) {
        String trimmedKey = reportKey == null ? null : reportKey.trim();
        PlotFunctionInfo info = null;

        if (trimmedKey != null && !trimmedKey.isEmpty()) {
            info = reportKeyIndex.get(trimmedKey);
        }

        if (info == null && imageSource != null && !imageSource.isBlank()) {
            info = reportKeyIndex.entrySet().stream()
                    .filter(entry -> imageSource.contains(entry.getKey()))
                    .map(Map.Entry::getValue)
                    .findFirst()
                    .orElse(null);
            if (info == null) {
                info = plotTypeIndex.values().stream()
                        .filter(candidate -> imageSource.contains(candidate.plotType()))
                        .findFirst()
                        .orElse(null);
            }
            if (info != null && (trimmedKey == null || trimmedKey.isEmpty())) {
                trimmedKey = lookupReportKey(info);
            }
        }

        if (info == null) {
            return Optional.empty();
        }

        return Optional.of(new PlotCustomizationContext(
                trimmedKey,
                info.plotType(),
                info.rFunction(),
                info.module(),
                info.helpers(),
                imageSource
        ));
    }

    private String lookupReportKey(PlotFunctionInfo info) {
        return reportKeyIndex.entrySet().stream()
                .filter(entry -> entry.getValue().equals(info))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElse(null);
    }

    public record PlotFunctionInfo(String plotType, String rFunction, String module, List<String> helpers) {
        public PlotFunctionInfo {
            helpers = helpers == null ? List.of() : List.copyOf(helpers);
        }
    }
}
