# java -jar target/Shield-1.0-SNAPSHOT-jar-with-dependencies.jar -v -nt 32 -f src/main/resources/configs/lcl.flow.B.nsga2.txt
# java -jar target/Shield-1.0-SNAPSHOT-jar-with-dependencies.jar -v -nt 32 -f src/main/resources/configs/lcl.flow.K.nsga2.txt
# java -jar target/Shield-1.0-SNAPSHOT-jar-with-dependencies.jar -v -nt 32 -f src/main/resources/configs/lcl.flow.KG.nsga2.txt
# java -jar target/Shield-1.0-SNAPSHOT-jar-with-dependencies.jar -v -nt 32 -f src/main/resources/configs/lcl.flow.KGP.nsga2.txt
# java -jar target/Shield-1.0-SNAPSHOT-jar-with-dependencies.jar -v -nt 32 -f src/main/resources/configs/geolife.mobility.B.nsga2.txt
# java -jar target/Shield-1.0-SNAPSHOT-jar-with-dependencies.jar -v -nt 32 -f src/main/resources/configs/geolife.mobility.K.nsga2.txt
# java -jar target/Shield-1.0-SNAPSHOT-jar-with-dependencies.jar -v -nt 32 -f src/main/resources/configs/geolife.mobility.KG.nsga2.txt
# java -jar target/Shield-1.0-SNAPSHOT-jar-with-dependencies.jar -v -nt 32 -f src/main/resources/configs/geolife.mobility.KGP.nsga2.txt

# each configuration writes to outputs/<use case>_<configuration>/, e.g. outputs/lcl_flow_KGP/

base_folder=outputs

# python python/extract_unique_percentile_solutions.py $base_folder/geolife_B/solutions-percentile.csv $base_folder/geolife_B/individuals
# python python/extract_unique_percentile_solutions.py $base_folder/geolife_K/solutions-percentile.csv $base_folder/geolife_K/individuals
# python python/extract_unique_percentile_solutions.py $base_folder/geolife_KG/solutions-percentile.csv $base_folder/geolife_KG/individuals
# python python/extract_unique_percentile_solutions.py $base_folder/geolife_KGP/solutions-percentile.csv $base_folder/geolife_KGP/individuals

# python python/extract_unique_percentile_solutions.py $base_folder/lcl_flow_B/solutions-percentile.csv $base_folder/lcl_flow_B/individuals
# python python/extract_unique_percentile_solutions.py $base_folder/lcl_flow_K/solutions-percentile.csv $base_folder/lcl_flow_K/individuals
# python python/extract_unique_percentile_solutions.py $base_folder/lcl_flow_KG/solutions-percentile.csv $base_folder/lcl_flow_KG/individuals
# python python/extract_unique_percentile_solutions.py $base_folder/lcl_flow_KGP/solutions-percentile.csv $base_folder/lcl_flow_KGP/individuals

# python python/extract_ranked_solution_queries.py --csvs $base_folder/geolife_B/individuals/unique_solutions.csv --ids B -i 30 --top-one-per-seed -o $base_folder/geolife_B_top30_queries.csv

# bash bash/rescore_ranked_solution_queries.sh geolife-mobility $base_folder/geolife_B_top30_queries.csv $base_folder/geolife_B_top30_top_k.csv

# python python/plot_rescored_ranked_solution_scores.py --write-csv --csvs $base_folder/geolife_B_top30_top_k.csv -o $base_folder/geolife_B_top30_top_k_plot.pdf

# python python/extract_ranked_solution_queries.py --csvs $base_folder/lcl_flow_B/individuals/unique_solutions.csv --ids B -i 30 --top-one-per-seed -o $base_folder/lcl_flow_B_top30_queries.csv

# bash bash/rescore_ranked_solution_queries.sh lcl-flow $base_folder/lcl_flow_B_top30_queries.csv $base_folder/lcl_flow_B_top30_top_k.csv

# python python/plot_rescored_ranked_solution_scores.py --write-csv --csvs $base_folder/lcl_flow_B_top30_top_k.csv -o $base_folder/lcl_flow_B_top30_top_k_plot.pdf

# python python/plot_ranked_solution_scores.py --write-csv --top-one-per-seed --csvs $base_folder/geolife_K/individuals/unique_solutions.csv $base_folder/geolife_KG/individuals/unique_solutions.csv $base_folder/geolife_KGP/individuals/unique_solutions.csv --ids K KG KGP -i 30 -o $base_folder/geolife_all.pdf
# python python/plot_ranked_solution_scores.py --write-csv --top-one-per-seed --csvs $base_folder/lcl_flow_K/individuals/unique_solutions.csv $base_folder/lcl_flow_KG/individuals/unique_solutions.csv $base_folder/lcl_flow_KGP/individuals/unique_solutions.csv --ids K KG KGP -i 30 -o $base_folder/lcl_flow_all.pdf

# python python/plot_ranked_solution_operator_counts.py --write-csv --top-one-per-seed --csvs $base_folder/geolife_K/individuals/unique_solutions.csv $base_folder/geolife_KG/individuals/unique_solutions.csv $base_folder/geolife_KGP/individuals/unique_solutions.csv --ids K KG KGP -i 30 -o $base_folder/geolife_all_ops.pdf
# python python/plot_ranked_solution_operator_counts.py --write-csv --top-one-per-seed --csvs $base_folder/lcl_flow_K/individuals/unique_solutions.csv $base_folder/lcl_flow_KG/individuals/unique_solutions.csv $base_folder/lcl_flow_KGP/individuals/unique_solutions.csv --ids K KG KGP -i 30 -o $base_folder/lcl_flow_all_ops.pdf

# python python/plot_solutions_percentile_convergence.py $base_folder/geolife_KGP/solutions-percentile.csv --write-csv --title geolife-KGP -o $base_folder/geolife_KGP_convergence.pdf --max-mode actual

# python python/plot_solutions_percentile_convergence.py $base_folder/lcl_flow_KGP/solutions-percentile.csv --write-csv --title lcl-flow-KGP -o $base_folder/lcl_flow_KGP_convergence.pdf --max-mode actual

# # Extracting queries to run throughput/latency benchmarks

# python python/extract_ranked_solution_queries.py --csvs $base_folder/geolife_B/individuals/unique_solutions.csv $base_folder/geolife_K/individuals/unique_solutions.csv $base_folder/geolife_KG/individuals/unique_solutions.csv $base_folder/geolife_KGP/individuals/unique_solutions.csv --ids B K KG KGP -i 30 --top-one-per-seed -o $base_folder/geolife_benchmark_queries.csv

# python python/extract_ranked_solution_queries.py --csvs $base_folder/lcl_flow_B/individuals/unique_solutions.csv $base_folder/lcl_flow_K/individuals/unique_solutions.csv $base_folder/lcl_flow_KG/individuals/unique_solutions.csv $base_folder/lcl_flow_KGP/individuals/unique_solutions.csv --ids B K KG KGP -i 30 --top-one-per-seed -o $base_folder/lcl_flow_benchmark_queries.csv

# To run the queries for performance, on the server - something like that
# ./bash/benchmark_ranked_solution_queries_stepped.sh lcl-flow lcl_flow_benchmark_queries.csv suggested_rate_lcl_flow.csv outputs/perf_lcl_flow_steps/ 3 20000 20000 30
# there is also a script to find reasonable rates for the queries: suggest_performance_rate_steps.py

# Once you get the performance data, first you enrich the index.csv file
# python python/enrich_stepped_performance_index.py $base_folder/perf_lcl_flow_steps/index.csv -o $base_folder/perf_lcl_flow_steps/index_enriched.csv
# python python/enrich_stepped_performance_index.py $base_folder/perf_geolife_steps/index.csv -o $base_folder/perf_geolife_steps/index_enriched.csv

# And then you can create the graphs
python python/plot_performance_summary.py $base_folder/perf_lcl_flow_steps/index_enriched.csv -o $base_folder/perf_lcl_flow_steps/lcl_performance_summary.pdf --selection max-throughput
python python/plot_performance_summary.py $base_folder/perf_geolife_steps/index_enriched.csv -o $base_folder/perf_geolife_steps/geolife_performance_summary.pdf --selection max-throughput
python python/plot_performance_graph_metrics.py $base_folder/perf_lcl_flow_steps/index_enriched.csv -o $base_folder/perf_lcl_flow_steps/lcl_performance_graph_metrics.pdf --selection max-throughput
python python/plot_performance_graph_metrics.py $base_folder/perf_geolife_steps/index_enriched.csv -o $base_folder/perf_geolife_steps/geolife_performance_graph_metrics.pdf --selection max-throughput