#' PlotOmicsHeatmap
#' @description Create a dummy omics heatmap using the iris dataset.
#' @param output Path to save the heatmap PNG file.
#' @return Invisibly returns the output path.
#' @examples
#' PlotOmicsHeatmap()
PlotOmicsHeatmap <- function(output = "report_assets/heatmap_example.png") {
  if (!requireNamespace("ggplot2", quietly = TRUE)) {
    install.packages("ggplot2")
  }
  if (!requireNamespace("reshape2", quietly = TRUE)) {
    install.packages("reshape2")
  }

  dir.create(dirname(output), showWarnings = FALSE, recursive = TRUE)

  mat <- scale(as.matrix(iris[, 1:4]))
  df <- reshape2::melt(mat)
  df$Species <- rep(iris$Species, times = ncol(mat))

  p <- ggplot2::ggplot(df, ggplot2::aes(Var2, Var1, fill = value)) +
    ggplot2::geom_tile() +
    ggplot2::facet_wrap(~Species, ncol = 1, scales = "free_y") +
    ggplot2::scale_fill_gradient2(low = "#4575b4", mid = "#ffffbf", high = "#d73027", midpoint = 0) +
    ggplot2::labs(
      title = "Iris Expression Heatmap",
      x = "Features",
      y = "Samples",
      fill = "Z-score"
    ) +
    ggplot2::theme_minimal() +
    ggplot2::theme(
      axis.text.y = ggplot2::element_blank(),
      axis.ticks.y = ggplot2::element_blank(),
      strip.text = ggplot2::element_text(face = "bold")
    )

  ggplot2::ggsave(output, p, width = 6, height = 8, dpi = 160)
  invisible(output)
}
