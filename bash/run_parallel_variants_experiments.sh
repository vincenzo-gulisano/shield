#!/usr/bin/env bash
# Scores the best KGP solution of each seed on parallel variants of the target query, from the
# repository root, after run_lcl_geolife_experiments.sh. The variants (up to twice the sequential
# threads, with replicas only where hash partitioning balances the tuples on the original input) are
# regenerated into src/main/resources/configs/*.variants.txt; see python/generate_parallel_variants.py.
#   bash bash/run_parallel_variants_experiments.sh
# Results are written to outputs/.
set -euo pipefail

seeds=30

base_folder=outputs
jar=target/Shield-1.0-SNAPSHOT-jar-with-dependencies.jar

mvn -q clean package -DskipTests

# Parallel variants
python python/generate_parallel_variants.py specs --use-case lcl-flow -o $base_folder/lcl_flow_variant_specs.txt
java -cp $jar usecase.analysis.ProfileParallelVariants --use-case lcl-flow --specs $base_folder/lcl_flow_variant_specs.txt --output $base_folder/lcl_flow_variant_profiles.txt
python python/generate_parallel_variants.py variants --use-case lcl-flow --profiles $base_folder/lcl_flow_variant_profiles.txt -o src/main/resources/configs/lcl.flow.variants.txt
python python/generate_parallel_variants.py specs --use-case geolife-mobility -o $base_folder/geolife_variant_specs.txt
java -cp $jar usecase.analysis.ProfileParallelVariants --use-case geolife-mobility --specs $base_folder/geolife_variant_specs.txt --output $base_folder/geolife_variant_profiles.txt
python python/generate_parallel_variants.py variants --use-case geolife-mobility --profiles $base_folder/geolife_variant_profiles.txt -o src/main/resources/configs/geolife.mobility.variants.txt

# Fidelity of the best KGP solutions over the variants
python python/extract_ranked_solution_queries.py --csvs $base_folder/lcl_flow_KGP/individuals/unique_solutions.csv --ids KGP -i $seeds --top-one-per-seed -o $base_folder/lcl_flow_KGP_top_queries.csv
java -cp $jar usecase.analysis.ScoreFidelityVariants --use-case lcl-flow --manifest $base_folder/lcl_flow_KGP_top_queries.csv --variants src/main/resources/configs/lcl.flow.variants.txt --output $base_folder/lcl_flow_KGP_variants_fidelity.csv

python python/extract_ranked_solution_queries.py --csvs $base_folder/geolife_KGP/individuals/unique_solutions.csv --ids KGP -i $seeds --top-one-per-seed -o $base_folder/geolife_KGP_top_queries.csv
java -cp $jar usecase.analysis.ScoreFidelityVariants --use-case geolife-mobility --manifest $base_folder/geolife_KGP_top_queries.csv --variants src/main/resources/configs/geolife.mobility.variants.txt --output $base_folder/geolife_KGP_variants_fidelity.csv
