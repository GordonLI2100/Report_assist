#' PlotDiffVolcano
#' @description Generate a dummy volcano plot using simulated statistics.
#' @param output Path to save the generated PNG file.
#' @return Invisibly returns the output path.
#' @examples
#' PlotDiffVolcano()
PlotDiffVolcano <- function(output = "report_assets/volcano_example.png") {
  if (!requireNamespace("ggplot2", quietly = TRUE)) {
    install.packages("ggplot2")
  }
  dir.create(dirname(output), showWarnings = FALSE, recursive = TRUE)

  set.seed(123)
  n <- 500
  df <- data.frame(
    logFC = rnorm(n, sd = 1.2),
    negLogP = -log10(runif(n, min = 1e-6, max = 1))
  )
  df$sig <- with(df, negLogP > 1.3 & abs(logFC) > 1)

  p <- ggplot2::ggplot(df, ggplot2::aes(logFC, negLogP)) +
    ggplot2::geom_point(ggplot2::aes(colour = sig), alpha = 0.7, size = 1.3) +
    ggplot2::scale_colour_manual(values = c(`TRUE` = "#d73027", `FALSE` = "#1f78b4")) +
    ggplot2::geom_vline(xintercept = c(-1, 1), linetype = 2, colour = "grey50") +
    ggplot2::geom_hline(yintercept = 1.3, linetype = 2, colour = "grey50") +
    ggplot2::labs(
      title = "Dummy Volcano Plot",
      x = "log2 Fold Change",
      y = "-log10(p-value)",
      colour = "Significant"
    ) +
    ggplot2::theme_minimal()

  ggplot2::ggsave(output, p, width = 6, height = 4.5, dpi = 160)
  invisible(output)
}
