package com.mycompany.geminiai;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import com.mycompany.geminiai.ChatRequest.PlotCustomizationContext;

/**
 * Provides lookups between report keys, image sources, and the R functions that produced them.
 * Mirrors the structure described in reference_docs.txt so the Java backend can align with the
 * R-side metadata registry established in Test_folder/script.R.
 */
public final class PlotMetadataRegistry {

    private final Map<String, PlotFunctionInfo> reportKeyIndex;
    private final Map<String, PlotFunctionInfo> plotTypeIndex;
    private final Map<String, String> imageSourceToPlotType;
    private final Map<String, List<String>> helperLookup;

    private PlotMetadataRegistry(Map<String, PlotFunctionInfo> reportKeyIndex,
                                 Map<String, PlotFunctionInfo> plotTypeIndex,
                                 Map<String, String> imageSourceToPlotType,
                                 Map<String, List<String>> helperLookup) {
        this.reportKeyIndex = Collections.unmodifiableMap(reportKeyIndex);
        this.plotTypeIndex = Collections.unmodifiableMap(plotTypeIndex);
        this.imageSourceToPlotType = Collections.unmodifiableMap(imageSourceToPlotType);
        this.helperLookup = Collections.unmodifiableMap(helperLookup);
    }

    public static PlotMetadataRegistry defaultRegistry() {
        Map<String, PlotFunctionInfo> plotTypeIndex = new HashMap<>();
        Map<String, PlotFunctionInfo> reportKeyIndex = new HashMap<>();

        register(plotTypeIndex, reportKeyIndex,
                new PlotFunctionInfo("PlotDiffVolcano", "PlotDiffVolcano", "differential_expr", List.of("logFC", "FDR")),
                "volcano");

        register(plotTypeIndex, reportKeyIndex,
                new PlotFunctionInfo("PlotOmicsHeatmap", "PlotOmicsHeatmap", "clustering", List.of("zscore", "palette")),
                "heatmap");

        register(plotTypeIndex, reportKeyIndex,
                new PlotFunctionInfo("PlotGSEAEnrichment", "PlotGSEAEnrichment", "enrichment", List.of("barcode", "NES")),
                "gsea");

        // Fallback entries for QC graphics (mirrors GRAPHICS_CMD_TO_R_FUNC in reference docs)
        register(plotTypeIndex, null,
                new PlotFunctionInfo("PlotDataBox", "PlotDataBox", "qc", List.of()),
                null);
        register(plotTypeIndex, null,
                new PlotFunctionInfo("PlotDataPCA", "PlotDataPCA", "qc", List.of()),
                null);
        register(plotTypeIndex, null,
                new PlotFunctionInfo("PlotDataDensity", "PlotDataDensity", "qc", List.of()),
                null);
        register(plotTypeIndex, null,
                new PlotFunctionInfo("PlotDataMeanStd", "PlotDataMeanStd", "qc", List.of()),
                null);
        register(plotTypeIndex, null,
                new PlotFunctionInfo("PlotLibSizeView", "PlotLibSizeView", "qc", List.of()),
                null);
        register(plotTypeIndex, null,
                new PlotFunctionInfo("PlotMetaPCA", "PlotMetaPCA", "metadata", List.of()),
                null);
        register(plotTypeIndex, null,
                new PlotFunctionInfo("PlotMetaDensity", "PlotMetaDensity", "metadata", List.of()),
                null);
        register(plotTypeIndex, null,
                new PlotFunctionInfo("PlotDRHistogram", "PlotDRHistogram", "qc", List.of()),
                null);
        register(plotTypeIndex, null,
                new PlotFunctionInfo("PlotDRModelBars", "PlotDRModelBars", "qc", List.of()),
                null);
        register(plotTypeIndex, null,
                new PlotFunctionInfo("PlotCEMiTreatmentHeatmap", "PlotCEMiTreatmentHeatmap", "coexpression", List.of()),
                null);
        register(plotTypeIndex, null,
                new PlotFunctionInfo("PlotCEMiDendro", "PlotCEMiDendro", "coexpression", List.of()),
                null);
        register(plotTypeIndex, null,
                new PlotFunctionInfo("PlotCEMiScaleFree", "PlotCEMiScaleFree", "coexpression", List.of()),
                null);

        Map<String, String> graphicsCmdToPlotType = Map.ofEntries(
                Map.entry("dr_histogram", "PlotDRHistogram"),
                Map.entry("dr_barplot", "PlotDRModelBars"),
                Map.entry("qc_norm_boxplot", "PlotDataBox"),
                Map.entry("qc_norm_pca", "PlotDataPCA"),
                Map.entry("qc_norm_density", "PlotDataDensity"),
                Map.entry("qc_boxplot", "PlotDataBox"),
                Map.entry("qc_pca", "PlotDataPCA"),
                Map.entry("qc_density", "PlotDataDensity"),
                Map.entry("libsize", "PlotLibSizeView"),
                Map.entry("qc_meta_pca", "PlotMetaPCA"),
                Map.entry("qc_meta_density", "PlotMetaDensity"),
                Map.entry("qc_norm_meanstd", "PlotDataMeanStd"),
                Map.entry("coexp_traitheat", "PlotCEMiTreatmentHeatmap"),
                Map.entry("coexp_dendrogram", "PlotCEMiDendro"),
                Map.entry("coexp_scalefree", "PlotCEMiScaleFree")
        );

        Map<String, List<String>> helpers = Map.ofEntries(
                Map.entry("PlotDataMeanStd", List.of("qc.meanstd", "meanSdPlot")),
                Map.entry("PlotDataPCA", List.of("qc.pcaplot")),
                Map.entry("PlotDataBox", List.of("qc.boxplot")),
                Map.entry("PlotDataDensity", List.of("qc.density"))
        );

        return new PlotMetadataRegistry(reportKeyIndex, plotTypeIndex, graphicsCmdToPlotType, helpers);
    }

    private static void register(Map<String, PlotFunctionInfo> plotTypeIndex,
                                 Map<String, PlotFunctionInfo> reportKeyIndex,
                                 PlotFunctionInfo info,
                                 String reportKey) {
        plotTypeIndex.put(info.plotType(), info);
        if (reportKeyIndex != null && reportKey != null) {
            reportKeyIndex.put(reportKey, info);
        }
    }

    public Optional<PlotFunctionInfo> findByReportKey(String key) {
        if (key == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(reportKeyIndex.get(key));
    }

    public Optional<PlotFunctionInfo> findByPlotType(String plotType) {
        if (plotType == null) {
            return Optional.empty();
        }
        return Optional.ofNullable(plotTypeIndex.get(plotType));
    }

    public Optional<PlotCustomizationContext> resolve(String reportKey, String imageSource) {
        PlotFunctionInfo info = null;
        String plotType = null;

        if (reportKey != null) {
            info = reportKeyIndex.get(reportKey);
            if (info != null) {
                plotType = info.plotType();
            }
        }

        if (plotType == null) {
            plotType = resolvePlotTypeFromImage(imageSource);
            if (plotType != null) {
                info = plotTypeIndex.get(plotType);
            }
        }

        if (plotType == null) {
            return Optional.empty();
        }

        List<String> helpers = helperLookup.getOrDefault(plotType, info != null ? info.helpers() : List.of());
        PlotFunctionInfo effectiveInfo = info;
        if (effectiveInfo == null) {
            effectiveInfo = new PlotFunctionInfo(plotType, plotType, null, helpers);
        } else if (!Objects.equals(effectiveInfo.helpers(), helpers)) {
            effectiveInfo = effectiveInfo.withHelpers(helpers);
        }

        String resolvedKey = reportKey;
        if (resolvedKey == null) {
            final String plotTypeForKeySearch = plotType;
            resolvedKey = reportKeyIndex.entrySet().stream()
                    .filter(e -> e.getValue().plotType().equals(plotTypeForKeySearch))
                    .map(Map.Entry::getKey)
                    .findFirst()
                    .orElse(null);
        }

        PlotCustomizationContext context = new PlotCustomizationContext(
                resolvedKey,
                plotType,
                effectiveInfo.rFunction(),
                effectiveInfo.module(),
                helpers,
                imageSource
        );

        return Optional.of(context);
    }

    public Map<String, PlotFunctionInfo> reportKeyIndex() {
        return reportKeyIndex;
    }

    public Map<String, PlotFunctionInfo> plotTypeIndex() {
        return plotTypeIndex;
    }

    private String resolvePlotTypeFromImage(String imageSource) {
        if (imageSource == null || imageSource.isBlank()) {
            return null;
        }
        if (imageSource.contains("Gene_")) {
            return "PlotSelectedGene";
        }
        if (imageSource.contains("GeneRaw_")) {
            return "PlotSelectedGeneRaw";
        }
        if (imageSource.contains("GeneMulti_")) {
            return "UpdateMultifacPlot";
        }
        return imageSourceToPlotType.get(imageSource);
    }

    /**
     * Simple immutable data holder for plot metadata.
     */
    public record PlotFunctionInfo(String plotType, String rFunction, String module, List<String> helpers) {
        public PlotFunctionInfo {
            helpers = helpers == null ? List.of() : List.copyOf(helpers);
        }

        public PlotFunctionInfo withHelpers(List<String> extra) {
            if (extra == null || extra.isEmpty()) {
                return this;
            }
            LinkedHashMap<String, Boolean> merged = new LinkedHashMap<>();
            helpers.forEach(h -> merged.put(h, Boolean.TRUE));
            for (String helper : extra) {
                if (helper != null && !helper.isBlank()) {
                    merged.put(helper, Boolean.TRUE);
                }
            }
            return new PlotFunctionInfo(plotType, rFunction, module, List.copyOf(merged.keySet()));
        }
    }
}
