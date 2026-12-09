#!/usr/bin/env bash
# Runs all the experiments of the paper, from the repository root:
#   bash bash/run_lcl_geolife_experiments.sh
# Results and plots are written to outputs/.
set -euo pipefail

seeds=30           # seeds per configuration (paper: 30)
evaluations=20000  # quality evaluations per seed (paper: 20000)
threads=32

base_folder=outputs
jar=target/Shield-1.0-SNAPSHOT-jar-with-dependencies.jar

mvn -q clean package -DskipTests

# Copy the configurations with the chosen number of seeds and evaluations
mkdir -p $base_folder/configs
sed -e "s/seed = \[1:1:30\]/seed = [1:1:$seeds]/" -e "s/n = 20000/n = $evaluations/" src/main/resources/configs/lcl.flow.B.nsga2.txt > $base_folder/configs/lcl.flow.B.nsga2.txt
sed -e "s/seed = \[1:1:30\]/seed = [1:1:$seeds]/" -e "s/n = 20000/n = $evaluations/" src/main/resources/configs/lcl.flow.K.nsga2.txt > $base_folder/configs/lcl.flow.K.nsga2.txt
sed -e "s/seed = \[1:1:30\]/seed = [1:1:$seeds]/" -e "s/n = 20000/n = $evaluations/" src/main/resources/configs/lcl.flow.KG.nsga2.txt > $base_folder/configs/lcl.flow.KG.nsga2.txt
sed -e "s/seed = \[1:1:30\]/seed = [1:1:$seeds]/" -e "s/n = 20000/n = $evaluations/" src/main/resources/configs/lcl.flow.KGP.nsga2.txt > $base_folder/configs/lcl.flow.KGP.nsga2.txt
sed -e "s/seed = \[1:1:30\]/seed = [1:1:$seeds]/" -e "s/n = 20000/n = $evaluations/" src/main/resources/configs/geolife.mobility.B.nsga2.txt > $base_folder/configs/geolife.mobility.B.nsga2.txt
sed -e "s/seed = \[1:1:30\]/seed = [1:1:$seeds]/" -e "s/n = 20000/n = $evaluations/" src/main/resources/configs/geolife.mobility.K.nsga2.txt > $base_folder/configs/geolife.mobility.K.nsga2.txt
sed -e "s/seed = \[1:1:30\]/seed = [1:1:$seeds]/" -e "s/n = 20000/n = $evaluations/" src/main/resources/configs/geolife.mobility.KG.nsga2.txt > $base_folder/configs/geolife.mobility.KG.nsga2.txt
sed -e "s/seed = \[1:1:30\]/seed = [1:1:$seeds]/" -e "s/n = 20000/n = $evaluations/" src/main/resources/configs/geolife.mobility.KGP.nsga2.txt > $base_folder/configs/geolife.mobility.KGP.nsga2.txt

# Evolutionary searches; each configuration writes to outputs/<use case>_<configuration>/
java -Djava.awt.headless=true -jar $jar -v -nt $threads -nr 1 -f $base_folder/configs/lcl.flow.B.nsga2.txt
java -Djava.awt.headless=true -jar $jar -v -nt $threads -nr 1 -f $base_folder/configs/lcl.flow.K.nsga2.txt
java -Djava.awt.headless=true -jar $jar -v -nt $threads -nr 1 -f $base_folder/configs/lcl.flow.KG.nsga2.txt
java -Djava.awt.headless=true -jar $jar -v -nt $threads -nr 1 -f $base_folder/configs/lcl.flow.KGP.nsga2.txt
java -Djava.awt.headless=true -jar $jar -v -nt $threads -nr 1 -f $base_folder/configs/geolife.mobility.B.nsga2.txt
java -Djava.awt.headless=true -jar $jar -v -nt $threads -nr 1 -f $base_folder/configs/geolife.mobility.K.nsga2.txt
java -Djava.awt.headless=true -jar $jar -v -nt $threads -nr 1 -f $base_folder/configs/geolife.mobility.KG.nsga2.txt
java -Djava.awt.headless=true -jar $jar -v -nt $threads -nr 1 -f $base_folder/configs/geolife.mobility.KGP.nsga2.txt

# Unique solutions of each search
python python/extract_unique_percentile_solutions.py $base_folder/lcl_flow_B/solutions-percentile.csv $base_folder/lcl_flow_B/individuals --png-limit 0
python python/extract_unique_percentile_solutions.py $base_folder/lcl_flow_K/solutions-percentile.csv $base_folder/lcl_flow_K/individuals --png-limit 0
python python/extract_unique_percentile_solutions.py $base_folder/lcl_flow_KG/solutions-percentile.csv $base_folder/lcl_flow_KG/individuals --png-limit 0
python python/extract_unique_percentile_solutions.py $base_folder/lcl_flow_KGP/solutions-percentile.csv $base_folder/lcl_flow_KGP/individuals --png-limit 0
python python/extract_unique_percentile_solutions.py $base_folder/geolife_B/solutions-percentile.csv $base_folder/geolife_B/individuals --png-limit 0
python python/extract_unique_percentile_solutions.py $base_folder/geolife_K/solutions-percentile.csv $base_folder/geolife_K/individuals --png-limit 0
python python/extract_unique_percentile_solutions.py $base_folder/geolife_KG/solutions-percentile.csv $base_folder/geolife_KG/individuals --png-limit 0
python python/extract_unique_percentile_solutions.py $base_folder/geolife_KGP/solutions-percentile.csv $base_folder/geolife_KGP/individuals --png-limit 0

# Rescoring B solutions with top-k containment
python python/extract_ranked_solution_queries.py --csvs $base_folder/lcl_flow_B/individuals/unique_solutions.csv --ids B -i $seeds --top-one-per-seed -o $base_folder/lcl_flow_B_top_queries.csv
bash bash/rescore_ranked_solution_queries.sh lcl-flow $base_folder/lcl_flow_B_top_queries.csv $base_folder/lcl_flow_B_top_k.csv
python python/plot_rescored_ranked_solution_scores.py --write-csv --csvs $base_folder/lcl_flow_B_top_k.csv -o $base_folder/lcl_flow_B_top_k_plot.pdf

python python/extract_ranked_solution_queries.py --csvs $base_folder/geolife_B/individuals/unique_solutions.csv --ids B -i $seeds --top-one-per-seed -o $base_folder/geolife_B_top_queries.csv
bash bash/rescore_ranked_solution_queries.sh geolife-mobility $base_folder/geolife_B_top_queries.csv $base_folder/geolife_B_top_k.csv
python python/plot_rescored_ranked_solution_scores.py --write-csv --csvs $base_folder/geolife_B_top_k.csv -o $base_folder/geolife_B_top_k_plot.pdf

# Comparing K, KG and KGP
python python/plot_ranked_solution_scores.py --write-csv --top-one-per-seed --csvs $base_folder/lcl_flow_K/individuals/unique_solutions.csv $base_folder/lcl_flow_KG/individuals/unique_solutions.csv $base_folder/lcl_flow_KGP/individuals/unique_solutions.csv --ids K KG KGP -i $seeds -o $base_folder/lcl_flow_all.pdf
python python/plot_ranked_solution_scores.py --write-csv --top-one-per-seed --csvs $base_folder/geolife_K/individuals/unique_solutions.csv $base_folder/geolife_KG/individuals/unique_solutions.csv $base_folder/geolife_KGP/individuals/unique_solutions.csv --ids K KG KGP -i $seeds -o $base_folder/geolife_all.pdf

python python/plot_ranked_solution_operator_counts.py --write-csv --top-one-per-seed --csvs $base_folder/lcl_flow_K/individuals/unique_solutions.csv $base_folder/lcl_flow_KG/individuals/unique_solutions.csv $base_folder/lcl_flow_KGP/individuals/unique_solutions.csv --ids K KG KGP -i $seeds -o $base_folder/lcl_flow_all_ops.pdf
python python/plot_ranked_solution_operator_counts.py --write-csv --top-one-per-seed --csvs $base_folder/geolife_K/individuals/unique_solutions.csv $base_folder/geolife_KG/individuals/unique_solutions.csv $base_folder/geolife_KGP/individuals/unique_solutions.csv --ids K KG KGP -i $seeds -o $base_folder/geolife_all_ops.pdf

# KGP convergence
python python/plot_solutions_percentile_convergence.py $base_folder/lcl_flow_KGP/solutions-percentile.csv --write-csv -o $base_folder/lcl_flow_KGP_convergence.pdf --max-mode actual
python python/plot_solutions_percentile_convergence.py $base_folder/geolife_KGP/solutions-percentile.csv --write-csv -o $base_folder/geolife_KGP_convergence.pdf --max-mode actual

# Fidelity of the best KGP solutions over parallel variants of the target query
# Variants: up to twice the sequential threads, only where hash partitioning balances the tuples (python/generate_parallel_variants.py)
python python/generate_parallel_variants.py specs --use-case lcl-flow -o $base_folder/lcl_flow_variant_specs.txt
java -cp $jar usecase.analysis.ProfileParallelVariants --use-case lcl-flow --specs $base_folder/lcl_flow_variant_specs.txt --output $base_folder/lcl_flow_variant_profiles.txt
python python/generate_parallel_variants.py variants --use-case lcl-flow --profiles $base_folder/lcl_flow_variant_profiles.txt -o src/main/resources/configs/lcl.flow.variants.txt
python python/extract_ranked_solution_queries.py --csvs $base_folder/lcl_flow_KGP/individuals/unique_solutions.csv --ids KGP -i $seeds --top-one-per-seed -o $base_folder/lcl_flow_KGP_top_queries.csv
java -cp $jar usecase.analysis.ScoreFidelityVariants --use-case lcl-flow --manifest $base_folder/lcl_flow_KGP_top_queries.csv --variants src/main/resources/configs/lcl.flow.variants.txt --output $base_folder/lcl_flow_KGP_variants_fidelity.csv
python python/plot_parallel_variants_fidelity.py --write-csv --csv $base_folder/lcl_flow_KGP_variants_fidelity.csv -o $base_folder/lcl_flow_KGP_variants_fidelity_plot.pdf

python python/generate_parallel_variants.py specs --use-case geolife-mobility -o $base_folder/geolife_variant_specs.txt
java -cp $jar usecase.analysis.ProfileParallelVariants --use-case geolife-mobility --specs $base_folder/geolife_variant_specs.txt --output $base_folder/geolife_variant_profiles.txt
python python/generate_parallel_variants.py variants --use-case geolife-mobility --profiles $base_folder/geolife_variant_profiles.txt -o src/main/resources/configs/geolife.mobility.variants.txt
python python/extract_ranked_solution_queries.py --csvs $base_folder/geolife_KGP/individuals/unique_solutions.csv --ids KGP -i $seeds --top-one-per-seed -o $base_folder/geolife_KGP_top_queries.csv
java -cp $jar usecase.analysis.ScoreFidelityVariants --use-case geolife-mobility --manifest $base_folder/geolife_KGP_top_queries.csv --variants src/main/resources/configs/geolife.mobility.variants.txt --output $base_folder/geolife_KGP_variants_fidelity.csv
python python/plot_parallel_variants_fidelity.py --write-csv --csv $base_folder/geolife_KGP_variants_fidelity.csv -o $base_folder/geolife_KGP_variants_fidelity_plot.pdf

# Queries for the throughput/latency benchmarks
python python/extract_ranked_solution_queries.py --csvs $base_folder/lcl_flow_B/individuals/unique_solutions.csv $base_folder/lcl_flow_K/individuals/unique_solutions.csv $base_folder/lcl_flow_KG/individuals/unique_solutions.csv $base_folder/lcl_flow_KGP/individuals/unique_solutions.csv --ids B K KG KGP -i $seeds --top-one-per-seed -o $base_folder/lcl_flow_benchmark_queries.csv
python python/extract_ranked_solution_queries.py --csvs $base_folder/geolife_B/individuals/unique_solutions.csv $base_folder/geolife_K/individuals/unique_solutions.csv $base_folder/geolife_KG/individuals/unique_solutions.csv $base_folder/geolife_KGP/individuals/unique_solutions.csv --ids B K KG KGP -i $seeds --top-one-per-seed -o $base_folder/geolife_benchmark_queries.csv

# Calibration run to find the input rates (1 repetition, 60 s, 20 s warm-up and cool-down)
bash bash/benchmark_ranked_solution_queries.sh lcl-flow $base_folder/lcl_flow_benchmark_queries.csv $base_folder/perf_lcl_flow_calibration 1 60 20000 20000
python python/suggest_performance_rate_steps.py $base_folder/perf_lcl_flow_calibration/index.csv -o $base_folder/lcl_flow_rate_plan.csv --steps 6 --step-seconds 30 --bucket-millis 50
bash bash/benchmark_ranked_solution_queries.sh geolife-mobility $base_folder/geolife_benchmark_queries.csv $base_folder/perf_geolife_calibration 1 60 20000 20000
python python/suggest_performance_rate_steps.py $base_folder/perf_geolife_calibration/index.csv -o $base_folder/geolife_rate_plan.csv --steps 6 --step-seconds 30 --bucket-millis 50

# Stepped benchmarks (3 repetitions, 20 s warm-up and cool-down, 30 s extra timeout)
bash bash/benchmark_ranked_solution_queries_stepped.sh lcl-flow $base_folder/lcl_flow_benchmark_queries.csv $base_folder/lcl_flow_rate_plan.csv $base_folder/perf_lcl_flow_steps 3 20000 20000 30
bash bash/benchmark_ranked_solution_queries_stepped.sh geolife-mobility $base_folder/geolife_benchmark_queries.csv $base_folder/geolife_rate_plan.csv $base_folder/perf_geolife_steps 3 20000 20000 30

# Throughput/latency plots
python python/enrich_stepped_performance_index.py $base_folder/perf_lcl_flow_steps/index.csv -o $base_folder/perf_lcl_flow_steps/index_enriched.csv
python python/enrich_stepped_performance_index.py $base_folder/perf_geolife_steps/index.csv -o $base_folder/perf_geolife_steps/index_enriched.csv
python python/plot_performance_summary.py $base_folder/perf_lcl_flow_steps/index_enriched.csv -o $base_folder/perf_lcl_flow_steps/lcl_flow_performance_summary.pdf --selection max-throughput
python python/plot_performance_summary.py $base_folder/perf_geolife_steps/index_enriched.csv -o $base_folder/perf_geolife_steps/geolife_performance_summary.pdf --selection max-throughput
python python/plot_performance_graph_metrics.py $base_folder/perf_lcl_flow_steps/index_enriched.csv -o $base_folder/perf_lcl_flow_steps/lcl_flow_performance_graph_metrics.pdf --selection max-throughput
python python/plot_performance_graph_metrics.py $base_folder/perf_geolife_steps/index_enriched.csv -o $base_folder/perf_geolife_steps/geolife_performance_graph_metrics.pdf --selection max-throughput

# All plots and their CSVs in one archive to copy back
tar -czf $base_folder/plots.tar.gz $base_folder/*.pdf $base_folder/*.csv $base_folder/perf_*_steps/*.pdf $base_folder/perf_*_steps/*_performance_*.csv
