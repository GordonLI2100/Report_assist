# Dummy Report Builder (self-contained)
# Mirrors the ExpressAnalyst report generation pipeline using only built-in
# datasets so it can run offline while respecting the original function layout.

# ---------------------------
# Minimal key-value store API to mimic readSet/saveSet
# ---------------------------
.save_env <- new.env(parent = emptyenv())
readSet <- function(x, key = deparse(substitute(x))) {
  if (exists(key, envir = .save_env, inherits = FALSE)) get(key, envir = .save_env) else NULL
}
saveSet <- function(obj, key = deparse(substitute(obj))) {
assign(key, obj, envir = .save_env); invisible(TRUE)
}

# ---------------------------
# Global state placeholders (mimic production signatures)
# ---------------------------
rmdFile <- NULL

# Static registry linking report keys to original plotting functions/modules.
# Keep helpers optional so AI hooks can surface extra context.
REPORT_KEY_TO_PLOT_FUNC <- list(
  volcano = list(func = "PlotDiffVolcano", module = "differential_expr", helpers = c("logFC", "FDR")),
  heatmap = list(func = "PlotOmicsHeatmap", module = "clustering", helpers = c("zscore", "palette")),
  gsea = list(func = "PlotGSEAEnrichment", module = "enrichment", helpers = c("barcode", "NES"))
)

getPlotFunc <- function(key) {
  REPORT_KEY_TO_PLOT_FUNC[[key]]
}

registerPlotFunc <- function(key, func, module, helpers = NULL) {
  REPORT_KEY_TO_PLOT_FUNC[[key]] <<- list(func = func, module = module, helpers = helpers)
  REPORT_KEY_TO_PLOT_FUNC[[key]]
}

expose_plot_metadata <- function(key, image, prompt_helpers = NULL) {
  meta <- getPlotFunc(key)
  if (is.null(meta) || is.null(image)) {
    return(invisible(NULL))
  }
  combined_helpers <- unique(c(meta$helpers, prompt_helpers))
  combined_helpers <- combined_helpers[!is.na(combined_helpers)]
  list(
    key = key,
    func = meta$func,
    module = meta$module,
    helpers = combined_helpers,
    image = image
  )
}

close_con <- function(conn) {
  if (!is.null(conn) && isOpen(conn)) {
    tryCatch(close.connection(conn, showWarnings = FALSE), error = function(e) {
      message("Error closing connection: ", e$message)
    })
  }
}

SetReportImgMap <- function(mapStr) {
  if (!requireNamespace("rjson", quietly = TRUE)) install.packages("rjson")
  imgSet <- readSet(imgSet, "imgSet")
  if (is.null(imgSet)) {
    imgSet <- list()
  }
  imgSet$reportSet <- rjson::fromJSON(mapStr)
  saveSet(imgSet, "imgSet")
  invisible(imgSet$reportSet)
}

# ---------------------------
# Globals & counters
# ---------------------------
fig.count <- 0
table.count <- 0
getFigCount <- function(){ fig.count <<- fig.count + 1; fig.count }
getTableCount <- function(){ table.count <<- table.count + 1; table.count }

getFigWidth <- function(width = "100%", widthPdf = "100%"){
  paramSet <- readSet(paramSet, "paramSet");
  if (is.null(paramSet) || is.null(paramSet$report.format)) return(width)
  if (paramSet$report.format %in% c("html","edit")) width else widthPdf
}

# ---------------------------
# Entry point
# ---------------------------
#' Create report of analyses
#' @description Generates an HTML report using dummy data while mimicking the
#'   production ExpressAnalyst workflow (readSet/saveSet, image maps, etc.).
#' @param usrName Friendly label for the report header.
#' @param dataName Placeholder dataset name (unused but kept for API parity).
#' @param reportUrl Base URL for live links.
#' @param outputDir Directory where to save the report and assets (default: current directory).
#' @export
PrepareHTMLReport <- function(usrName = "Demo User", dataName = "iris", reportUrl = "http://localhost", outputDir = ".") {
  # Store original working directory and change to output directory
  origWd <- getwd()
  setwd(outputDir)
  on.exit(setwd(origWd), add = TRUE)

  # Define parameters (kept similar to the original API)
  paramSet <- list(
    anal.type = "onedata",                 # pretend single dataset workflow
    report.format = "html",                # html | pdf | slides
    GSEAPathway = "Dummy Pathway",         # used in GSEA text
    upsetMode = "intersections",           # used in UpSet dummy text
    metadata = head(iris),                  # example meta table (species)
    metadata.summary = c(3, 1, "Species", 2, "(two numeric)", "Species", 3, "setosa/versicolor/virginica", 0),
    dataSet = list(meta.info = head(iris))
  )
  saveSet(paramSet)

  fig.count <<- 0
  table.count <<- 0

  # Build dummy assets under ./report_assets
  assets <- GenerateDummyAssets()
  saveSet(assets, "imgSet")

  # Create and open the Rmd file (global to match reference implementation)
  rmdFile <<- file("Analysis_Report.Rmd", "w")
  if (!isOpen(rmdFile, "w")) {
    stop("Failed to create or open Analysis_Report.Rmd for writing.")
  }
  on.exit(close_con(rmdFile), add = TRUE)

  # Write header and global opts
  CreateHeader(usrName)

  # Intro/overview
  InitAnalOverview()

  # Sections (mirror original style, but with local dummy assets)
  CreateVolcanoDoc(reportUrl)
  CreateHeatmapDoc(reportUrl)
  CreateScatterDoc(reportUrl)
  CreateGSEADoc(reportUrl)
  CreateUpSetDoc(reportUrl)
  CreateNetworkDoc(reportUrl)
  CreateRidgelineDoc(reportUrl)
  CreateMetaDataDoc(reportUrl)

  # Footer
  CreateFooter()

  close_con(rmdFile)
  rmdFile <<- NULL

  # Render (set RSTUDIO_PANDOC if needed)
  if (!requireNamespace("rmarkdown", quietly = TRUE)) install.packages("rmarkdown")
  if (!requireNamespace("knitr", quietly = TRUE)) install.packages("knitr")
  rmarkdown::render("Analysis_Report.Rmd")
  invisible(TRUE)
}

# ---------------------------
# Header / Overview / Footer
# ---------------------------
CreateHeader <- function(usrName){
  paramSet <- readSet(paramSet, "paramSet")
  css <- ""
  if (!dir.exists("report_assets")) dir.create("report_assets")
  css_path <- file.path("report_assets","rmd_style.css")
  # minimal CSS for spacing
  writeLines("body{line-height:1.5} .caption{font-style:italic;color:#555}", css_path)

  header <- c(
    "---",
    'title: "Transcriptomics Data Analysis (Dummy)"',
    sprintf('author: "ExpressAnalyst Pro User: %s"', usrName),
    sprintf('date: "%s"', Sys.Date()),
    'output:',
    '  html_document:',
    '    toc: true',
    '    toc_depth: 3',
    sprintf('    css: "%s"', css_path),
    '---',
    "",
    "**Completed**: `r date()`",
    "",
    "```{r setup, include=FALSE}",
    "knitr::opts_chunk$set(echo = FALSE, message = FALSE, warning = FALSE)",
    "```",
    ""
  )
  cat(header, file = rmdFile, sep = "\n")
}

InitAnalOverview <- function(){
  paramSet <- readSet(paramSet, "paramSet")
  descr <- c(
    if (paramSet$anal.type == "genelist") "## 3. Visual Analytics" else "## 4. Visual Analytics",
    "",
    "This dummy report mirrors the structure of the production report but uses only built-in datasets (iris, mtcars) to generate figures locally.",
    "",
    "- Volcano Plot (simulated)",
    "- Heatmap",
    "- Dimension Reduction (PCA)",
    "- GSEA Heatmap (simulated)",
    "- UpSet-style Intersections (simulated)",
    "- Enrichment Network (toy graph)",
    "- Ridgeline-style Distributions (faceted densities)",
    ""
  )
  cat(descr, file = rmdFile, sep = "\n")
}

CreateFooter <- function(){
  end <- c(
    "\n\n---\n\n",
    "The report was generated on `r date()` with OS: `r Sys.info()['sysname']`\n"
  )
  cat(end, file = rmdFile, sep = "\n")
}

# ---------------------------
# Dummy assets generation
# ---------------------------
GenerateDummyAssets <- function(){
  if (!requireNamespace("ggplot2", quietly = TRUE)) install.packages("ggplot2")
  if (!requireNamespace("gridExtra", quietly = TRUE)) install.packages("gridExtra")

  dir.create("report_assets", showWarnings = FALSE)
  p <- function(name) file.path("report_assets", name)

  # 1) Volcano (simulated)
  set.seed(1)
  n <- 400
  df_vol <- data.frame(
    logFC = rnorm(n, sd = 1.2),
    negLogP = -log10(runif(n, min = 1e-6, max = 1))
  )
  df_vol$sig <- with(df_vol, negLogP > 1.3 & abs(logFC) > 1)
  g_vol <- ggplot2::ggplot(df_vol, ggplot2::aes(logFC, negLogP)) +
    ggplot2::geom_point(ggplot2::aes(alpha = sig), size = 1.2) +
    ggplot2::geom_vline(xintercept = c(-1,1), linetype = 2) +
    ggplot2::geom_hline(yintercept = 1.3, linetype = 2) +
    ggplot2::labs(title = "Dummy Volcano", x = "log2 Fold Change", y = "-log10 p-value") +
    ggplot2::theme_minimal()
  ggplot2::ggsave(p("volcano.png"), g_vol, width = 6, height = 4, dpi = 150)

  # 2) Heatmap (iris measurements)
  mat <- as.matrix(scale(iris[,1:4]))
  png(p("heatmap.png"), width = 1200, height = 900, res = 150)
  heatmap(mat, Rowv = NA, Colv = NA, scale = "none", col = heat.colors(50))
  dev.off()

  # 3) PCA scatter (iris)
  pc <- prcomp(iris[,1:4], center = TRUE, scale. = TRUE)
  df_pca <- data.frame(pc$x[,1:2], Species = iris$Species)
  g_pca <- ggplot2::ggplot(df_pca, ggplot2::aes(PC1, PC2, color = Species)) +
    ggplot2::geom_point(size = 1.8, alpha = 0.8) +
    ggplot2::labs(title = "PCA on iris", x = "PC1", y = "PC2") +
    ggplot2::theme_minimal()
  ggplot2::ggsave(p("pca.png"), g_pca, width = 6, height = 4, dpi = 150)

  # 4) GSEA heatmap + barcode (simulated)
  set.seed(2)
  mat_gsea <- matrix(rnorm(30*10), nrow = 30, dimnames = list(paste0("Gene",1:30), paste0("S",1:10)))
  if (!requireNamespace("reshape2", quietly = TRUE)) install.packages("reshape2")
  df_g <- reshape2::melt(mat_gsea)
  g_gsea <- ggplot2::ggplot(df_g, ggplot2::aes(Var2, Var1, fill = value)) +
    ggplot2::geom_tile() + ggplot2::theme_minimal() + ggplot2::labs(title = "Dummy GSEA Heatmap", x = "Samples", y = "Genes") +
    ggplot2::theme(axis.text.y = ggplot2::element_text(size = 6))
  ggplot2::ggsave(p("gsea.png"), g_gsea, width = 6, height = 6, dpi = 150)
  # barcode: draw vertical lines at top-ranked positions
  set.seed(3)
  ranks <- sort(runif(100))
  png(p("barcode.png"), width = 1000, height = 150, res = 150)
  par(mar = c(1,4,1,1))
  plot(NA, xlim = c(0,1), ylim = c(0,1), axes = FALSE, xlab = "", ylab = "")
  segments(ranks, 0, ranks, 1, col = "black")
  box()
  dev.off()

  # 5) UpSet-style intersections (simulate as bar plot)
  set.seed(4)
  sets <- data.frame(
    set = c("A","B","C","A∩B","A∩C","B∩C","A∩B∩C"),
    size = c(40, 35, 30, 15, 12, 10, 6)
  )
  g_up <- ggplot2::ggplot(sets, ggplot2::aes(reorder(set, size), size)) +
    ggplot2::geom_col() + ggplot2::coord_flip() + ggplot2::theme_minimal() + ggplot2::labs(title = "Dummy UpSet-like Intersections", x = "Set / Intersection", y = "Size")
  ggplot2::ggsave(p("upset.png"), g_up, width = 6, height = 4, dpi = 150)

  # 6) Network (toy)
  if (!requireNamespace("igraph", quietly = TRUE)) install.packages("igraph")
  set.seed(5)
  g <- igraph::sample_pa(20, directed = FALSE)
  png(p("network.png"), width = 1000, height = 800, res = 150)
  plot(g, vertex.size = 8, vertex.label = NA)
  dev.off()

  # 7) Ridgeline-style distributions (faceted densities to avoid extra deps)
  g_ridge <- ggplot2::ggplot(iris, ggplot2::aes(Sepal.Length)) +
    ggplot2::geom_density(fill = "grey80") +
    ggplot2::facet_wrap(~Species, ncol = 1, scales = "free_y") +
    ggplot2::theme_minimal() + ggplot2::labs(title = "Faceted Densities (Ridgeline-style)")
  ggplot2::ggsave(p("ridgeline.png"), g_ridge, width = 6, height = 6, dpi = 150)

  list(
    reportSet = list(
      volcano = p("volcano.png"),
      heatmap = p("heatmap.png"),
      scatter = p("pca.png"),
      gsea = p("gsea.png"),
      barcode = p("barcode.png"),
      upset = p("upset.png"),
      network = p("network.png"),
      ridgeline = p("ridgeline.png")
    ),
    enrTables = list(
      volcano = list(table = head(data.frame(Pathway = paste0("Path",1:10), p.adjust = signif(runif(10),3), Overlap = sample(1:20,10))), library = "DummyLib"),
      heatmap = list(table = head(data.frame(Pathway = paste0("HPath",1:10), NES = signif(rnorm(10),3))), library = "DummyLib")
    ),
    featureList = setNames(list(p("pca.png"), p("volcano.png")), c("PCA Example", "Volcano Example"))
  )
}

# ---------------------------
# Section writers (use include_graphics)
# ---------------------------
CreateVolcanoDoc <- function(link){
  imgSet <- readSet(imgSet, "imgSet")
  if (is.null(imgSet$reportSet$volcano)) return()
  ai_payload <- expose_plot_metadata("volcano", imgSet$reportSet$volcano)
  if (!is.null(ai_payload)) {
    # Placeholder: forward ai_payload to external AI customization service.
    if (is.null(imgSet$aiMetadata)) {
      imgSet$aiMetadata <- list()
    }
    imgSet$aiMetadata[["volcano"]] <- ai_payload
    saveSet(imgSet, "imgSet")
  }
  descr <- c(
    getLiveLinks(link, name = "Volcano Plot", analNavi = "volcano"),
    "",
    "Volcano plot (simulated with random data) shows effect size vs significance.",
    "",
    sprintf("```{r fig.align='center', fig.cap='Figure %d: Volcano Plot', out.width='%s'}", getFigCount(), getFigWidth("90%")),
    sprintf("knitr::include_graphics('%s')", imgSet$reportSet$volcano),
    # Add code to highlight significant features
    "```",
    "",
    "```{r highlight_volcano, fig.height=6, fig.width=8, fig.cap='Highlighted Volcano Plot'}",
    "library(ggplot2)",
    "df_vol <- data.frame(",
    "  logFC = rnorm(400, sd = 1.2),",
    "  negLogP = -log10(runif(400, min = 1e-6, max = 1))",
    ")",
    "df_vol$sig <- with(df_vol, negLogP > 1.3 & abs(logFC) > 1)",
    "significant_genes <- subset(df_vol, sig == TRUE)",
    "ggplot(df_vol, aes(logFC, negLogP)) +",
    "  geom_point(aes(alpha = sig), size = 1.2) +",
    "  geom_vline(xintercept = c(-1,1), linetype = 2) +",
    "  geom_hline(yintercept = 1.3, linetype = 2) +",
    "  geom_point(data = significant_genes, aes(logFC, negLogP), color = 'red', size = 2) +", # Highlight significant genes
    "  labs(title = 'Volcano Plot with Highlighted Significant Features', x = 'log2 Fold Change', y = '-log10 p-value') +",
    "  theme_minimal()",
    "```",
    ""
  )
  cat(descr, file = rmdFile, sep = "\n")
  createEnrichmentTable(imgSet, "volcano")
}

CreateHeatmapDoc <- function(link){
  imgSet <- readSet(imgSet, "imgSet")
  if (is.null(imgSet$reportSet$heatmap)) return()
  ai_payload <- expose_plot_metadata("heatmap", imgSet$reportSet$heatmap)
  if (!is.null(ai_payload)) {
    # Placeholder: forward ai_payload to external AI customization service.
    if (is.null(imgSet$aiMetadata)) {
      imgSet$aiMetadata <- list()
    }
    imgSet$aiMetadata[["heatmap"]] <- ai_payload
    saveSet(imgSet, "imgSet")
  }
  descr <- c(
    getLiveLinks(link, name = "Heatmap", analNavi = "heatmap"),
    "",
    "Heatmap of standardized iris features (rows: samples, cols: features).",
    "",
    sprintf("```{r fig.align='center', fig.cap='Figure %d: Heatmap', out.width='%s' }", getFigCount(), getFigWidth("85%")),
    sprintf("knitr::include_graphics('%s')", imgSet$reportSet$heatmap),
    "```",
    ""
  )
  cat(descr, file = rmdFile, sep = "\n")
  createEnrichmentTable(imgSet, "heatmap")
}

CreateScatterDoc <- function(link){
  imgSet <- readSet(imgSet, "imgSet")
  if (is.null(imgSet$reportSet$scatter)) return()
  descr <- c(
    getLiveLinks(link, name = "Linear Dimensionality Reduction (PCA)", analNavi = "scatter"),
    "",
    "PCA of iris dataset.",
    "",
    sprintf("```{r fig.align='center', fig.cap='Figure %d: PCA Scatter', out.width='%s' }", getFigCount(), getFigWidth("90%")),
    sprintf("knitr::include_graphics('%s')", imgSet$reportSet$scatter),
    "```",
    ""
  )
  cat(descr, file = rmdFile, sep = "\n")
}

CreateGSEADoc <- function(link){
  paramSet <- readSet(paramSet, "paramSet")
  imgSet <- readSet(imgSet, "imgSet")
  if (is.null(imgSet$reportSet$gsea)) return()
  ai_payload <- expose_plot_metadata("gsea", imgSet$reportSet$gsea)
  if (!is.null(ai_payload)) {
    # Placeholder: forward ai_payload to external AI customization service.
    if (is.null(imgSet$aiMetadata)) {
      imgSet$aiMetadata <- list()
    }
    imgSet$aiMetadata[["gsea"]] <- ai_payload
    saveSet(imgSet, "imgSet")
  }
  descr <- c(
    getLiveLinks(link, name = "GSEA Heatmap", analNavi = "gsea"),
    "",
    sprintf("The barcode and heatmap below are simulated for: `%s`.", paramSet$GSEAPathway),
    "",
    # side-by-side via HTML container
    "<div style='display:flex; gap:10px; align-items:stretch'>",
    sprintf("<div style='flex:1'><img src='%s' style='width:100%%'/></div>", imgSet$reportSet$barcode),
    sprintf("<div style='flex:2'><img src='%s' style='width:100%%'/></div>", imgSet$reportSet$gsea),
    "</div>",
    sprintf("<p class='caption'>Figure %d: Barcode and GSEA Heatmap</p>", getFigCount()),
    ""
  )
  cat(descr, file = rmdFile, sep = "\n")
}

CreateUpSetDoc <- function(link){
  imgSet <- readSet(imgSet, "imgSet")
  if (is.null(imgSet$reportSet$upset)) return()
  descr <- c(
    getLiveLinks(link, name = "UpSet Diagram (simulated)", analNavi = "upset"),
    "",
    "A simple intersection-size chart is used as a placeholder for an UpSet diagram.",
    sprintf("```{r fig.align='center', fig.cap='Figure %d: Intersections', out.width='%s' }", getFigCount(), getFigWidth("90%")),
    sprintf("knitr::include_graphics('%s')", imgSet$reportSet$upset),
    "```",
    ""
  )
  cat(descr, file = rmdFile, sep = "\n")
}

CreateNetworkDoc <- function(link){
  imgSet <- readSet(imgSet, "imgSet")
  if (is.null(imgSet$reportSet$network)) return()
  descr <- c(
    getLiveLinks(link, name = "Enrichment Network (toy)", analNavi = "network"),
    "",
    "Toy preferential-attachment graph plotted with igraph.",
    sprintf("```{r fig.align='center', fig.cap='Figure %d: Toy Network', out.width='%s' }", getFigCount(), getFigWidth("90%")),
    sprintf("knitr::include_graphics('%s')", imgSet$reportSet$network),
    "```",
    ""
  )
  cat(descr, file = rmdFile, sep = "\n")
}

CreateRidgelineDoc <- function(link){
  imgSet <- readSet(imgSet, "imgSet")
  if (is.null(imgSet$reportSet$ridgeline)) return()
  descr <- c(
    getLiveLinks(link, name = "Ridgeline-style", analNavi = "ridgeline"),
    "",
    "Faceted density plots emulate ridgeline visualization using only ggplot2.",
    sprintf("```{r fig.align='center', fig.cap='Figure %d: Faceted Densities', out.width='%s' }", getFigCount(), getFigWidth("90%")),
    sprintf("knitr::include_graphics('%s')", imgSet$reportSet$ridgeline),
    "```",
    ""
  )
  cat(descr, file = rmdFile, sep = "\n")
}

CreateMetaDataDoc <- function(link){
  paramSet <- readSet(paramSet, "paramSet")
  if (is.null(paramSet$dataSet$meta.info)) return()
  df <- paramSet$dataSet$meta.info
  msg <- c(
    "## Metadata",
    "",
    sprintf("- Total rows shown: `%d`", nrow(df)),
    sprintf("- Columns: `%s`", paste(colnames(df), collapse = ", ")),
    ""
  )
  cat(msg, file = rmdFile, sep = "\n")
  # Minimal table output that works both in HTML and PDF
  cat("```{r}\n", file = rmdFile)
  cat("paramSet <- readSet(paramSet, \"paramSet\")\n", file = rmdFile)
  cat("meta_df <- paramSet$dataSet$meta.info\n", file = rmdFile)
  cat("knitr::kable(head(meta_df, 10), caption = 'Table 1: Example Metadata')\n", file = rmdFile)
  cat("```\n", file = rmdFile)
}

# ---------------------------
# Enrichment table helper (lightweight)
# ---------------------------
createEnrichmentTable <- function(imgSet, type){
  if (is.null(imgSet$enrTables[[type]])) return()
  dt <- imgSet$enrTables[[type]]$table
  caption <- sprintf("Table %d: Dummy enrichment results (%s)", getTableCount(), imgSet$enrTables[[type]]$library)
  cat("```{r}\n", file = rmdFile)
  cat("imgSet <- readSet(imgSet, \"imgSet\")\n", file = rmdFile)
  cat(sprintf("knitr::kable(imgSet$enrTables[[\"%s\"]][[\"table\"]], caption = '%s')\n", type, caption), file = rmdFile)
  cat("```\n\n", file = rmdFile)
}

# ---------------------------
# Link helpers (HTML only for simplicity)
# ---------------------------
escapeHTML <- function(x) {
  x <- gsub("&", "&amp;", x, fixed = TRUE)
  x <- gsub("<", "&lt;", x, fixed = TRUE)
  x <- gsub(">", "&gt;", x, fixed = TRUE)
  x
}

getLiveLinks <- function(link, name = "Live Link", analNavi = "", imgCmd = ""){
  link <- escapeHTML(link)
  sprintf("### %s\n<div style='text-align:right'><a href='%s&analNavi=%s' target='_top'>Live Link</a></div>", name, link, analNavi)
}

# ---------------------------
# Convenience runner when sourcing this file
# ---------------------------
if (sys.nframe() == 0) {
  # If the script is run directly: build the report in current directory
  PrepareHTMLReport()
}