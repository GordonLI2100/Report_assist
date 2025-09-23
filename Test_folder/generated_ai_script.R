```R
# Load necessary libraries
library(ggplot2)
library(dplyr)

# Simulate differential expression data
set.seed(123)
num_genes <- 1000
log2FoldChange <- rnorm(num_genes, mean = 0, sd = 2)
pvalue <- runif(num_genes, min = 0, max = 1)
padj <- p.adjust(pvalue, method = "BH") # Adjust p-values

# Create a data frame
diff_expression_data <- data.frame(
  Gene = paste0("Gene", 1:num_genes),
  log2FoldChange = log2FoldChange,
  pvalue = pvalue,
  padj = padj
)

# Filter significant genes (FDR < 0.05 and |log2FoldChange| > 1)
significant_genes <- diff_expression_data %>%
  filter(padj < 0.05, abs(log2FoldChange) > 1)

# Create a MA plot
ma_plot <- ggplot(diff_expression_data, aes(x = (log2FoldChange + (-log2FoldChange))/2, y = log2FoldChange)) +
  geom_point(alpha = 0.4, size = 1) +
  geom_point(data = significant_genes, aes(x = (log2FoldChange + (-log2FoldChange))/2, y = log2FoldChange), color = "red", size = 1) +
  geom_hline(yintercept = 0, linetype = "dashed", color = "black") +
  labs(x = "Average Expression", y = "log2 Fold Change", title = "MA Plot") +
  theme_minimal()

# Create a histogram of p-values
pvalue_histogram <- ggplot(diff_expression_data, aes(x = pvalue)) +
  geom_histogram(bins = 30, fill = "skyblue", color = "black") +
  labs(x = "P-value", y = "Frequency", title = "P-value Distribution") +
  theme_minimal()

# Print the plots
print(ma_plot)
print(pvalue_histogram)
```