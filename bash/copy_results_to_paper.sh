#!/usr/bin/env bash
# Copies the files used by the paper's figures from outputs/ into the paper's plots/ folder.
# Run from the Shield repository root:  bash bash/copy_results_to_paper.sh
set -euo pipefail

paper=../2026-TELO-ImprovedShield/plots

# Rescore boxplots (TikZ)
cp outputs/lcl_flow_B_top_k_plot.csv $paper/lcl_flow_B_top_k_plot.csv
cp outputs/geolife_B_top_k_plot.csv $paper/geolife_B_top_k_plot.csv

# Quality scatter (TikZ) -- same file names as before
cp outputs/lcl_flow_all.csv $paper/lcl_flow_all.csv
cp outputs/geolife_all.csv $paper/geolife_all.csv

# Operator counts (TikZ) -- same file names as before
cp outputs/lcl_flow_all_ops.csv $paper/lcl_flow_all_ops.csv
cp outputs/geolife_all_ops.csv $paper/geolife_all_ops.csv

# Fidelity degradation over parallel variants (TikZ)
cp outputs/lcl_flow_KGP_variants_fidelity_plot.csv $paper/lcl_flow_KGP_variants_fidelity_plot.csv
cp outputs/geolife_KGP_variants_fidelity_plot.csv $paper/geolife_KGP_variants_fidelity_plot.csv

# Progression (TikZ)
mkdir -p $paper/lcl_flow_KGP $paper/geolife_KGP
cp outputs/lcl_flow_KGP/p75*.svg.tsv $paper/lcl_flow_KGP/
cp outputs/geolife_KGP/p75*.svg.tsv $paper/geolife_KGP/

# Convergence (PDF + CSV)
cp outputs/lcl_flow_KGP_convergence.pdf $paper/lcl_flow_KGP_convergence.pdf
cp outputs/lcl_flow_KGP_convergence.csv $paper/lcl_flow_KGP_convergence.csv
cp outputs/geolife_KGP_convergence.pdf $paper/geolife_KGP_convergence.pdf
cp outputs/geolife_KGP_convergence.csv $paper/geolife_KGP_convergence.csv

# Performance (PDF + CSV)
cp outputs/perf_lcl_flow_steps/lcl_flow_performance_summary.pdf $paper/lcl_flow_performance_summary.pdf
cp outputs/perf_lcl_flow_steps/lcl_flow_performance_summary_input_throughput.csv $paper/lcl_flow_performance_summary_input_throughput.csv
cp outputs/perf_lcl_flow_steps/lcl_flow_performance_summary_latency.csv $paper/lcl_flow_performance_summary_latency.csv
cp outputs/perf_lcl_flow_steps/lcl_flow_performance_graph_metrics.pdf $paper/lcl_flow_performance_graph_metrics.pdf
cp outputs/perf_lcl_flow_steps/lcl_flow_performance_graph_metrics_total_operators.csv $paper/lcl_flow_performance_graph_metrics_total_operators.csv
cp outputs/perf_lcl_flow_steps/lcl_flow_performance_graph_metrics_stateful_operators.csv $paper/lcl_flow_performance_graph_metrics_stateful_operators.csv
cp outputs/perf_lcl_flow_steps/lcl_flow_performance_graph_metrics_branches_merges.csv $paper/lcl_flow_performance_graph_metrics_branches_merges.csv
cp outputs/perf_lcl_flow_steps/lcl_flow_performance_graph_metrics_selectivity.csv $paper/lcl_flow_performance_graph_metrics_selectivity.csv

cp outputs/perf_geolife_steps/geolife_performance_summary.pdf $paper/geolife_performance_summary.pdf
cp outputs/perf_geolife_steps/geolife_performance_summary_input_throughput.csv $paper/geolife_performance_summary_input_throughput.csv
cp outputs/perf_geolife_steps/geolife_performance_summary_latency.csv $paper/geolife_performance_summary_latency.csv
cp outputs/perf_geolife_steps/geolife_performance_graph_metrics.pdf $paper/geolife_performance_graph_metrics.pdf
cp outputs/perf_geolife_steps/geolife_performance_graph_metrics_total_operators.csv $paper/geolife_performance_graph_metrics_total_operators.csv
cp outputs/perf_geolife_steps/geolife_performance_graph_metrics_stateful_operators.csv $paper/geolife_performance_graph_metrics_stateful_operators.csv
cp outputs/perf_geolife_steps/geolife_performance_graph_metrics_branches_merges.csv $paper/geolife_performance_graph_metrics_branches_merges.csv
cp outputs/perf_geolife_steps/geolife_performance_graph_metrics_selectivity.csv $paper/geolife_performance_graph_metrics_selectivity.csv
