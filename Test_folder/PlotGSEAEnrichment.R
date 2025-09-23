#' PlotGSEAEnrichment
#' @description Generate dummy GSEA heatmap and barcode plots using simulated ranks.
#' @param heatmap_output Path for the heatmap PNG file.
#' @param barcode_output Path for the barcode PNG file.
#' @return Invisibly returns a list containing both output paths.
#' @examples
#' PlotGSEAEnrichment()
PlotGSEAEnrichment <- function(
  heatmap_output = "report_assets/gsea_heatmap_example.png",
  barcode_output = "report_assets/gsea_barcode_example.png"
) {
  if (!requireNamespace("ggplot2", quietly = TRUE)) {
    install.packages("ggplot2")
  }
  if (!requireNamespace("reshape2", quietly = TRUE)) {
    install.packages("reshape2")
  }

  dir.create(dirname(heatmap_output), showWarnings = FALSE, recursive = TRUE)
  dir.create(dirname(barcode_output), showWarnings = FALSE, recursive = TRUE)

  set.seed(42)
  mat <- matrix(rnorm(40 * 12), nrow = 40,
                dimnames = list(paste0("Gene", seq_len(40)), paste0("Sample", seq_len(12))))
  ranks <- sort(runif(200))

  df <- reshape2::melt(mat)
  df$Pathway <- rep(rep(c("Hallmark", "KEGG"), each = 20), times = ncol(mat))

  heatmap <- ggplot2::ggplot(df, ggplot2::aes(Var2, Var1, fill = value)) +
    ggplot2::geom_tile() +
    ggplot2::facet_wrap(~Pathway, ncol = 1, scales = "free_y") +
    ggplot2::scale_fill_gradient2(low = "#2166ac", mid = "#f7f7f7", high = "#b2182b", midpoint = 0) +
    ggplot2::labs(
      title = "Dummy GSEA Enrichment Heatmap",
      x = "Samples",
      y = "Genes",
      fill = "NES"
    ) +
    ggplot2::theme_minimal() +
    ggplot2::theme(
      axis.text.y = ggplot2::element_blank(),
      axis.ticks = ggplot2::element_blank(),
      strip.text = ggplot2::element_text(face = "bold")
    )

  ggplot2::ggsave(heatmap_output, heatmap, width = 7, height = 8, dpi = 160)

  png(filename = barcode_output, width = 1400, height = 220, res = 160)
  par(mar = c(1, 4, 1, 1))
  plot(NA, xlim = c(0, 1), ylim = c(0, 1), axes = FALSE, xlab = "", ylab = "")
  segments(ranks, 0, ranks, 1, col = "#444444")
  mtext("Ranked Gene Positions", side = 2, line = 2.5)
  box()
  dev.off()

  invisible(list(heatmap = heatmap_output, barcode = barcode_output))
}
