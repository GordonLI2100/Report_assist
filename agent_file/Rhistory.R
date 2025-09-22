Init.Data(T, "data/" )
dataSets <- ReadTabExpressData("mouse_counts.csv","mouse_metadata.csv","false","default");
dataSets <- PerformDataAnnot("mouse_counts.csv", "mmu", "count", "symbol", "sum");
PlotDataBox("mouse_counts.csv", "qc_boxplot_0_", "72", "png");
PlotDataPCA("mouse_counts.csv", "qc_pca_0_","72", "png");
SetSelectedMetaInfo("mouse_counts.csv","Treatment", "NA", F)
SetSelectedMetaInfo("mouse_counts.csv","Treatment", "NA", F)
SetSelectedMetaInfo("mouse_counts.csv","Treatment", "NA", F)
SetSelectedMetaInfo("mouse_counts.csv","Treatment", "NA", F)
SetSelectedMetaInfo("mouse_counts.csv","Treatment", "NA", F)
LoadScripts("onedata");
dataSets <- PerformNormalization("mouse_counts.csv", "logcount", 15, 5,"true","false");
PlotDataBox("mouse_counts.csv", "qc_norm_boxplot_0_", "72", "png");
PlotDataPCA("mouse_counts.csv", "qc_norm_pca_0_","72", "png");
SetSelectedMetaInfo("mouse_counts.csv","Treatment", "NA", F)
SetSelectedMetaInfo("mouse_counts.csv","Treatment", "NA", F)
SetSelectedMetaInfo("mouse_counts.csv","Treatment", "NA", F)
SetSelectedMetaInfo("mouse_counts.csv","Treatment", "NA", F)
dataSets <- SetupDesignMatrix("mouse_counts.csv", "limma");
SetSelectedMetaInfo("mouse_counts.csv","Treatment", "NA", F)
dataSets <- SetSelectedMetaInfo("mouse_counts.csv","Treatment", "NA", F)
dataSets <- PerformDEAnal("mouse_counts.csv", "custom", "BPA vs. Control", "NA", "intonly", F);
GetSigGenes("mouse_counts.csv", "Result_1", 0.05, 0.0, 1,"true");
LoadSpecialFunctions("volcano");
Volcano.Anal("mouse_counts.csv","volcano_0",FALSE, 0.0 , 0.05 , "onedata", "1")
InitEnrichmentNetwork("mouse_counts.csv", "kegg");
GetRidgePlot("mouse_counts.csv", "ridgeline_0_",72,"png" ,"kegg", "ora", "teal", "fc",0.05,20,1);
LoadSpecialFunctions("pca");
SaveClusterJSON("mouse_counts.csv", "ExpressAnalyst_pca_0.json","pca", "all");
SaveClusterJSONLoading("mouse_counts.csv", "ExpressAnalyst_loading_pca_0.json","pca", "200");
doScatterJson("mouse_counts.csv", "ExpressAnalyst_pca_0.json")
SaveHeatmapJSON("mouse_counts.csv", "ExpressAnalyst_heatmap_1.json", "sig");
PerformGSEA("mouse_counts.csv", "gsea_kegg","kegg","enrichNet_kegg","heatmap", 1,"multi","fc")
SaveHeatmapJSON("mouse_counts.csv", "ExpressAnalyst_heatmap_3.json", "all");
PerformDefaultEnrichment("mouse_counts.csv","default_enrichment_0", "kegg");
GetEnrResLibrary("default")
PerformGSEA("mouse_counts.csv", "gsea_kegg","kegg","enrichNet_kegg","heatmap", 1,"multi","fc")
GetFeatureNum("EMPTY");
PrepareHTMLReport("gordon.li@xialab.ca", "mouse_counts.csv", "http://10.121.10.153:8080/ExpressAnalyst/faces/AjaxHandler.xhtml?funcNm=Share&tokenId=dbe116b0afac9e75ddc981382f798ec2b8e6609fe9c881fbe68032ce12c1b727")

