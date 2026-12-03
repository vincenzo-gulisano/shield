package grammar.generator;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.StringJoiner;

/**
 * Generates a BNF grammar that exposes only operators compatible with field semantic types.
 *
 * <p>This class is intentionally independent from {@code QueryMapper}. Its job is only to produce
 * a grammar shape for typed operators, for example {@code <noise_nominal>} and
 * {@code <noise_continuous_numeric>}. The mapper can later decide how those new typed nodes
 * should be converted into executable operators.
 */
public final class TypedGrammarGenerator {

    private TypedGrammarGenerator() {
    }

    /**
     * Pipeline shape to generate.
     */
    public enum PipelineMode {
        /**
         * Legacy shape: every operator can appear anywhere in {@code <query>}.
         */
        FLAT,

        /**
         * Split shape: timestamp-sensitive operators can appear only in {@code <sorted>}.
         * After a fork rejoins, continuation uses {@code <unsorted>}.
         */
        TIMESTAMP_AWARE
    }

    /**
     * Ordering of generated operator alternatives.
     */
    public enum OperatorOrdering {
        /**
         * Group alternatives by field type. This preserves the older typed LCL grammars.
         */
        TYPE_GROUPED,

        /**
         * Group alternatives by operator family. This matches the query-aware LCL grammars.
         */
        CATEGORY_GROUPED
    }

    /**
     * Generation options for a typed grammar.
     *
     * @param includeConditionalForks whether to include typed value-based conditional forks
     * @param pipelineMode whether to generate a legacy flat pipeline or a timestamp-aware pipeline
     * @param operatorOrdering ordering policy for generated operator alternatives
     * @param useSortedOperatorWrappers whether timestamp-aware grammars should define
     *     {@code <sorted_op>} and {@code <unsorted_op>} wrapper rules
     * @param forceProvenanceForkRoot whether to force a Provenance fork at the root
     * @param includeProvenanceOperators whether to include Provenance filter and Provenance fork
     *     operators
     * @param includeDuplication whether to include {@code Duplication}
     * @param includeNoiseOperators whether to include {@code Noise} operators
     * @param includeRandomReplacementOperators whether to include Random replacement operators
     * @param includeMovingAggregateOperators whether to include {@code MovingAggregate} for numeric fields
     * @param includePairwiseSwap whether to include Pairwise swap operators
     * @param includeGroupShuffle whether to include Group shuffle operators
     * @param includeProvenanceOrderOperators whether to include provenance-conditioned
     *     timestamp-sensitive swaps/shuffles
     * @param minWindow minimum generated aggregate window size
     * @param maxWindow maximum generated aggregate window size
     * @param probabilities generated probability values for duplication and categorical
     *     randomized response
     * @param percentages generated percentage values for numeric noise
     * @param numericValues generated value tokens for numeric filters
     * @param nominalFallbackValues generated value tokens for nominal filters when a nominal field
     *     has no explicit domain values
     */
    public record Options(
            boolean includeConditionalForks,
            PipelineMode pipelineMode,
            OperatorOrdering operatorOrdering,
            boolean useSortedOperatorWrappers,
            boolean forceProvenanceForkRoot,
            boolean includeProvenanceOperators,
            boolean includeDuplication,
            boolean includeNoiseOperators,
            boolean includeRandomReplacementOperators,
            boolean includeMovingAggregateOperators,
            boolean includePairwiseSwap,
            boolean includeGroupShuffle,
            boolean includeProvenanceOrderOperators,
            int minWindow,
            int maxWindow,
            List<String> probabilities,
            List<String> percentages,
            List<String> numericValues,
            List<String> nominalFallbackValues) {

        public Options {
            pipelineMode = Objects.requireNonNull(pipelineMode, "pipelineMode cannot be null");
            operatorOrdering = Objects.requireNonNull(operatorOrdering, "operatorOrdering cannot be null");
            if (useSortedOperatorWrappers && pipelineMode != PipelineMode.TIMESTAMP_AWARE) {
                throw new IllegalArgumentException("Sorted operator wrappers require TIMESTAMP_AWARE pipeline mode");
            }
            if (forceProvenanceForkRoot && pipelineMode != PipelineMode.TIMESTAMP_AWARE) {
                throw new IllegalArgumentException("Provenance fork root grammars require TIMESTAMP_AWARE pipeline mode");
            }
            if (minWindow > maxWindow) {
                throw new IllegalArgumentException("minWindow cannot be greater than maxWindow");
            }
            probabilities = copyGrammarTokens(probabilities, "probability");
            percentages = copyGrammarTokens(percentages, "percentage");
            numericValues = copyGrammarTokens(numericValues, "numeric value");
            nominalFallbackValues = copyGrammarTokens(nominalFallbackValues, "nominal fallback value");
        }

        /**
         * Default operator set with timestamp-sensitive operators protected from post-merge
         * placement.
         */
        public static Options timestampAwareDefaults() {
            return new Options(
                    true,
                    PipelineMode.TIMESTAMP_AWARE,
                    OperatorOrdering.TYPE_GROUPED,
                    false,
                    false,
                    false,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    false,
                    3,
                    10,
                    List.of("0.1", "0.2", "0.3", "0.4", "0.5", "0.6", "0.7", "0.8", "0.9", "1.0"),
                    List.of("0.01", "0.05", "0.10", "0.25"),
                    List.of("urir", "drir"),
                    List.of("ucr", "dcr"));
        }

        /**
         * Timestamp-aware grammar with all operators, including the provenance-based ones.
         */
        public static Options provenanceAwareDefaults() {
            return new Options(
                    true,
                    PipelineMode.TIMESTAMP_AWARE,
                    OperatorOrdering.CATEGORY_GROUPED,
                    false,
                    false,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    true,
                    3,
                    10,
                    List.of("0.1", "0.2", "0.3", "0.4", "0.5", "0.6", "0.7", "0.8", "0.9", "1.0"),
                    List.of("0.01", "0.05", "0.10", "0.25"),
                    List.of("urir", "drir"),
                    List.of("ucr", "dcr"));
        }

        public Options withProvenanceForkRoot(boolean forceProvenanceForkRoot) {
            return new Options(
                    includeConditionalForks,
                    pipelineMode,
                    operatorOrdering,
                    useSortedOperatorWrappers,
                    forceProvenanceForkRoot,
                    includeProvenanceOperators,
                    includeDuplication,
                    includeNoiseOperators,
                    includeRandomReplacementOperators,
                    includeMovingAggregateOperators,
                    includePairwiseSwap,
                    includeGroupShuffle,
                    includeProvenanceOrderOperators,
                    minWindow,
                    maxWindow,
                    probabilities,
                    percentages,
                    numericValues,
                    nominalFallbackValues);
        }

        public Options withSortedOperatorWrappers(boolean useSortedOperatorWrappers) {
            return new Options(
                    includeConditionalForks,
                    pipelineMode,
                    operatorOrdering,
                    useSortedOperatorWrappers,
                    forceProvenanceForkRoot,
                    includeProvenanceOperators,
                    includeDuplication,
                    includeNoiseOperators,
                    includeRandomReplacementOperators,
                    includeMovingAggregateOperators,
                    includePairwiseSwap,
                    includeGroupShuffle,
                    includeProvenanceOrderOperators,
                    minWindow,
                    maxWindow,
                    probabilities,
                    percentages,
                    numericValues,
                    nominalFallbackValues);
        }

        public Options withProvenanceForkRoot() {
            return withProvenanceForkRoot(true);
        }
    }

    /**
     * Generate a typed BNF grammar with explicit options.
     */
    public static String generate(List<FieldDefinition> fields, Options options) {
        Objects.requireNonNull(options, "options cannot be null");
        Map<FieldType, List<FieldDefinition>> fieldsByType = groupAndValidate(fields);

        OperatorRuleSet operatorRules = operatorRules(fieldsByType, options);
        if (!operatorRules.hasAnyOperator()) {
            throw new IllegalArgumentException("No operators can be generated for the provided fields");
        }

        StringBuilder grammar = new StringBuilder();
        appendPipelineDefinitions(grammar, operatorRules, options);

        appendOperatorDefinitions(grammar, fieldsByType, options);
        appendAttributeDefinitions(grammar, fieldsByType);
        appendValueDefinitions(grammar, fieldsByType, options);

        return grammar.toString();
    }

    private record OperatorRuleSet(
            List<String> ordinaryOperators,
            List<String> timestampSensitiveOperators,
            List<String> flatForks,
            List<String> sortedForks,
            List<String> unsortedForks) {

        boolean hasAnyOperator() {
            return !ordinaryOperators.isEmpty()
                    || !timestampSensitiveOperators.isEmpty()
                    || !flatForks.isEmpty()
                    || !sortedForks.isEmpty()
                    || !unsortedForks.isEmpty();
        }

        List<String> flatOperators() {
            List<String> operators = new ArrayList<>();
            operators.addAll(ordinaryOperators);
            operators.addAll(timestampSensitiveOperators);
            operators.addAll(flatForks);
            return operators;
        }
    }

    private static OperatorRuleSet operatorRules(
            Map<FieldType, List<FieldDefinition>> fieldsByType,
            Options options) {
        if (options.operatorOrdering() == OperatorOrdering.CATEGORY_GROUPED) {
            return categoryGroupedOperatorRules(fieldsByType, options);
        }
        return typeGroupedOperatorRules(fieldsByType, options);
    }

    private static OperatorRuleSet typeGroupedOperatorRules(
            Map<FieldType, List<FieldDefinition>> fieldsByType,
            Options options) {
        List<String> ordinaryOperators = new ArrayList<>();
        List<String> timestampSensitiveOperators = new ArrayList<>();
        List<String> flatForks = new ArrayList<>();
        List<String> sortedForks = new ArrayList<>();
        List<String> unsortedForks = new ArrayList<>();

        if (has(fieldsByType, FieldType.DISCRETE_NUMERIC)) {
            ordinaryOperators.add("<filter_discrete_numeric>");
        }
        if (has(fieldsByType, FieldType.CONTINUOUS_NUMERIC)) {
            ordinaryOperators.add("<filter_continuous_numeric>");
        }
        if (has(fieldsByType, FieldType.NOMINAL_CATEGORICAL)) {
            ordinaryOperators.add("<filter_nominal>");
        }
        if (options.includeProvenanceOperators()) {
            ordinaryOperators.add("<provenance_filter>");
        }
        if (options.includeDuplication()) {
            ordinaryOperators.add("<duplication>");
        }
        if (has(fieldsByType, FieldType.NOMINAL_CATEGORICAL)) {
            if (options.includeNoiseOperators()) {
                ordinaryOperators.add("<noise_nominal>");
            }
            if (options.includeRandomReplacementOperators()) {
                ordinaryOperators.add("<random_replacement_nominal>");
            }
            addTimestampSensitiveOperator(timestampOperatorTarget(ordinaryOperators, timestampSensitiveOperators, options),
                    options,
                    "<pairwise_swap_nominal>",
                    "<group_shuffle_nominal>",
                    "<provenance_pairwise_swap_nominal>",
                    "<provenance_group_shuffle_nominal>");
        }
        if (has(fieldsByType, FieldType.DISCRETE_NUMERIC)) {
            if (options.includeNoiseOperators()) {
                ordinaryOperators.add("<noise_discrete_numeric>");
            }
            if (options.includeRandomReplacementOperators()) {
                ordinaryOperators.add("<random_replacement_discrete_numeric>");
            }
            if (options.includeMovingAggregateOperators()) {
                ordinaryOperators.add("<moving_aggregate_discrete_numeric>");
            }
            addTimestampSensitiveOperator(timestampOperatorTarget(ordinaryOperators, timestampSensitiveOperators, options),
                    options,
                    "<pairwise_swap_discrete_numeric>",
                    "<group_shuffle_discrete_numeric>",
                    "<provenance_pairwise_swap_discrete_numeric>",
                    "<provenance_group_shuffle_discrete_numeric>");
        }
        if (has(fieldsByType, FieldType.CONTINUOUS_NUMERIC)) {
            if (options.includeNoiseOperators()) {
                ordinaryOperators.add("<noise_continuous_numeric>");
            }
            if (options.includeRandomReplacementOperators()) {
                ordinaryOperators.add("<random_replacement_continuous_numeric>");
            }
            if (options.includeMovingAggregateOperators()) {
                ordinaryOperators.add("<moving_aggregate_continuous_numeric>");
            }
            addTimestampSensitiveOperator(timestampOperatorTarget(ordinaryOperators, timestampSensitiveOperators, options),
                    options,
                    "<pairwise_swap_continuous_numeric>",
                    "<group_shuffle_continuous_numeric>",
                    "<provenance_pairwise_swap_continuous_numeric>",
                    "<provenance_group_shuffle_continuous_numeric>");
        }
        if (options.includeConditionalForks()) {
            if (has(fieldsByType, FieldType.DISCRETE_NUMERIC)) {
                flatForks.add("<conditional_fork_discrete_numeric>");
                sortedForks.add("<conditional_fork_discrete_numeric_sorted>");
                unsortedForks.add("<conditional_fork_discrete_numeric_unsorted>");
            }
            if (has(fieldsByType, FieldType.CONTINUOUS_NUMERIC)) {
                flatForks.add("<conditional_fork_continuous_numeric>");
                sortedForks.add("<conditional_fork_continuous_numeric_sorted>");
                unsortedForks.add("<conditional_fork_continuous_numeric_unsorted>");
            }
            if (has(fieldsByType, FieldType.NOMINAL_CATEGORICAL)) {
                flatForks.add("<conditional_fork_nominal>");
                sortedForks.add("<conditional_fork_nominal_sorted>");
                unsortedForks.add("<conditional_fork_nominal_unsorted>");
            }
        }
        if (options.pipelineMode() == PipelineMode.TIMESTAMP_AWARE && options.includeProvenanceOperators()) {
            sortedForks.add("<provenance_fork_sorted>");
            unsortedForks.add("<provenance_fork_unsorted>");
        }
        return new OperatorRuleSet(
                List.copyOf(ordinaryOperators),
                List.copyOf(timestampSensitiveOperators),
                List.copyOf(flatForks),
                List.copyOf(sortedForks),
                List.copyOf(unsortedForks));
    }

    private static List<String> timestampOperatorTarget(
            List<String> ordinaryOperators,
            List<String> timestampSensitiveOperators,
            Options options) {
        return options.pipelineMode() == PipelineMode.FLAT ? ordinaryOperators : timestampSensitiveOperators;
    }

    private static OperatorRuleSet categoryGroupedOperatorRules(
            Map<FieldType, List<FieldDefinition>> fieldsByType,
            Options options) {
        List<String> ordinaryOperators = new ArrayList<>();
        List<String> timestampSensitiveOperators = new ArrayList<>();
        List<String> flatForks = new ArrayList<>();
        List<String> sortedForks = new ArrayList<>();
        List<String> unsortedForks = new ArrayList<>();

        if (has(fieldsByType, FieldType.DISCRETE_NUMERIC)) {
            ordinaryOperators.add("<filter_discrete_numeric>");
        }
        if (has(fieldsByType, FieldType.CONTINUOUS_NUMERIC)) {
            ordinaryOperators.add("<filter_continuous_numeric>");
        }
        if (has(fieldsByType, FieldType.NOMINAL_CATEGORICAL)) {
            ordinaryOperators.add("<filter_nominal>");
        }
        if (options.includeProvenanceOperators()) {
            ordinaryOperators.add("<provenance_filter>");
        }
        if (options.includeDuplication()) {
            ordinaryOperators.add("<duplication>");
        }
        if (options.includeNoiseOperators()) {
            addByType(ordinaryOperators, fieldsByType,
                    "<noise_nominal>",
                    "<noise_discrete_numeric>",
                    "<noise_continuous_numeric>");
        }
        if (options.includeRandomReplacementOperators()) {
            addByType(ordinaryOperators, fieldsByType,
                    "<random_replacement_nominal>",
                    "<random_replacement_discrete_numeric>",
                    "<random_replacement_continuous_numeric>");
        }
        if (options.includeMovingAggregateOperators()) {
            addNumericByType(ordinaryOperators, fieldsByType,
                    "<moving_aggregate_discrete_numeric>",
                    "<moving_aggregate_continuous_numeric>");
        }

        if (options.includePairwiseSwap()) {
            addByType(timestampSensitiveOperators, fieldsByType,
                    "<pairwise_swap_nominal>",
                    "<pairwise_swap_discrete_numeric>",
                    "<pairwise_swap_continuous_numeric>");
        }
        if (options.includeGroupShuffle()) {
            addByType(timestampSensitiveOperators, fieldsByType,
                    "<group_shuffle_nominal>",
                    "<group_shuffle_discrete_numeric>",
                    "<group_shuffle_continuous_numeric>");
        }
        if (options.includeProvenanceOrderOperators()) {
            addByType(timestampSensitiveOperators, fieldsByType,
                    "<provenance_pairwise_swap_nominal>",
                    "<provenance_pairwise_swap_discrete_numeric>",
                    "<provenance_pairwise_swap_continuous_numeric>");
            addByType(timestampSensitiveOperators, fieldsByType,
                    "<provenance_group_shuffle_nominal>",
                    "<provenance_group_shuffle_discrete_numeric>",
                    "<provenance_group_shuffle_continuous_numeric>");
        }

        addForkRules(fieldsByType, options, flatForks, sortedForks, unsortedForks);
        return new OperatorRuleSet(
                List.copyOf(ordinaryOperators),
                List.copyOf(timestampSensitiveOperators),
                List.copyOf(flatForks),
                List.copyOf(sortedForks),
                List.copyOf(unsortedForks));
    }

    private static void addByType(
            List<String> operators,
            Map<FieldType, List<FieldDefinition>> fieldsByType,
            String nominalOperator,
            String discreteNumericOperator,
            String continuousNumericOperator) {
        if (has(fieldsByType, FieldType.NOMINAL_CATEGORICAL)) {
            operators.add(nominalOperator);
        }
        addNumericByType(operators, fieldsByType, discreteNumericOperator, continuousNumericOperator);
    }

    private static void addNumericByType(
            List<String> operators,
            Map<FieldType, List<FieldDefinition>> fieldsByType,
            String discreteNumericOperator,
            String continuousNumericOperator) {
        if (has(fieldsByType, FieldType.DISCRETE_NUMERIC)) {
            operators.add(discreteNumericOperator);
        }
        if (has(fieldsByType, FieldType.CONTINUOUS_NUMERIC)) {
            operators.add(continuousNumericOperator);
        }
    }

    private static void addForkRules(
            Map<FieldType, List<FieldDefinition>> fieldsByType,
            Options options,
            List<String> flatForks,
            List<String> sortedForks,
            List<String> unsortedForks) {
        if (options.includeConditionalForks()) {
            if (has(fieldsByType, FieldType.DISCRETE_NUMERIC)) {
                flatForks.add("<conditional_fork_discrete_numeric>");
                sortedForks.add("<conditional_fork_discrete_numeric_sorted>");
                unsortedForks.add("<conditional_fork_discrete_numeric_unsorted>");
            }
            if (has(fieldsByType, FieldType.CONTINUOUS_NUMERIC)) {
                flatForks.add("<conditional_fork_continuous_numeric>");
                sortedForks.add("<conditional_fork_continuous_numeric_sorted>");
                unsortedForks.add("<conditional_fork_continuous_numeric_unsorted>");
            }
            if (has(fieldsByType, FieldType.NOMINAL_CATEGORICAL)) {
                flatForks.add("<conditional_fork_nominal>");
                sortedForks.add("<conditional_fork_nominal_sorted>");
                unsortedForks.add("<conditional_fork_nominal_unsorted>");
            }
        }
        if (options.pipelineMode() == PipelineMode.TIMESTAMP_AWARE && options.includeProvenanceOperators()) {
            sortedForks.add("<provenance_fork_sorted>");
            unsortedForks.add("<provenance_fork_unsorted>");
        }
    }

    private static void addTimestampSensitiveOperator(
            List<String> timestampSensitiveOperators,
            Options options,
            String pairwiseSwap,
            String groupShuffle,
            String conditionPairwiseSwap,
            String conditionGroupShuffle) {
        if (options.includePairwiseSwap()) {
            timestampSensitiveOperators.add(pairwiseSwap);
        }
        if (options.includeGroupShuffle()) {
            timestampSensitiveOperators.add(groupShuffle);
        }
        if (options.includeProvenanceOrderOperators()) {
            timestampSensitiveOperators.add(conditionPairwiseSwap);
            timestampSensitiveOperators.add(conditionGroupShuffle);
        }
    }

    private static void appendPipelineDefinitions(
            StringBuilder grammar,
            OperatorRuleSet operatorRules,
            Options options) {
        if (options.pipelineMode() == PipelineMode.FLAT) {
            List<String> flatOperators = operatorRules.flatOperators();
            if (flatOperators.isEmpty()) {
                throw new IllegalArgumentException("Flat pipeline mode requires at least one generated operator");
            }
            grammar.append("<query> ::= <op> | <op> <query>\n");
            grammar.append("<op> ::= ").append(joinAlternatives(flatOperators)).append("\n");
            return;
        }

        if (operatorRules.ordinaryOperators().isEmpty() && !operatorRules.sortedForks().isEmpty()) {
            throw new IllegalArgumentException(
                    "Timestamp-aware fork grammars require at least one ordinary operator for unsorted continuations");
        }

        if (options.forceProvenanceForkRoot()) {
            grammar.append("<query> ::= <provenance_fork_root>\n");
            grammar.append("<provenance_fork_root> ::= <sorted> <sorted>\n");
        } else {
            grammar.append("<query> ::= <sorted>\n");
        }
        if (options.useSortedOperatorWrappers()) {
            appendTimestampAwarePipelineRule(
                    grammar,
                    "<sorted>",
                    "<sorted>",
                    "<unsorted>",
                    operatorRules.ordinaryOperators(),
                    operatorRules.timestampSensitiveOperators(),
                    operatorRules.sortedForks(),
                    true);
            if (!operatorRules.sortedForks().isEmpty()) {
                appendTimestampAwarePipelineRule(
                        grammar,
                        "<unsorted>",
                        "<unsorted>",
                        "<unsorted>",
                        operatorRules.ordinaryOperators(),
                        List.of(),
                        operatorRules.unsortedForks(),
                        true);
            }
            grammar.append("<sorted_op> ::= <op>");
            if (!operatorRules.timestampSensitiveOperators().isEmpty()) {
                grammar.append(" | <order_op>");
            }
            grammar.append("\n");
            grammar.append("<unsorted_op> ::= <op>\n");
            appendOperatorWrapperDefinition(grammar, "<op>", operatorRules.ordinaryOperators());
            appendOperatorWrapperDefinition(grammar, "<order_op>",
                    operatorRules.timestampSensitiveOperators());
            appendOperatorWrapperDefinition(grammar, "<sorted_fork>", operatorRules.sortedForks());
            appendOperatorWrapperDefinition(grammar, "<unsorted_fork>", operatorRules.unsortedForks());
            return;
        }
        appendTimestampAwarePipelineRule(
                grammar,
                "<sorted>",
                "<sorted>",
                "<unsorted>",
                operatorRules.ordinaryOperators(),
                operatorRules.timestampSensitiveOperators(),
                operatorRules.sortedForks(),
                false);
        if (!operatorRules.sortedForks().isEmpty()) {
            appendTimestampAwarePipelineRule(
                    grammar,
                    "<unsorted>",
                    "<unsorted>",
                    "<unsorted>",
                    operatorRules.ordinaryOperators(),
                    List.of(),
                    operatorRules.unsortedForks(),
                    false);
        }
        appendOperatorWrapperDefinition(grammar, "<op>", operatorRules.ordinaryOperators());
        appendOperatorWrapperDefinition(grammar, "<order_op>",
                operatorRules.timestampSensitiveOperators());
        appendOperatorWrapperDefinition(grammar, "<sorted_fork>", operatorRules.sortedForks());
        appendOperatorWrapperDefinition(grammar, "<unsorted_fork>", operatorRules.unsortedForks());
    }

    private static void appendTimestampAwarePipelineRule(
            StringBuilder grammar,
            String ruleName,
            String nextPipelineRule,
            String forkContinuationRule,
            List<String> ordinaryOperators,
            List<String> timestampSensitiveOperators,
            List<String> forkOperators,
            boolean useSortedOperatorWrappers) {
        List<String> alternatives = new ArrayList<>();
        if (useSortedOperatorWrappers) {
            String operatorRule = ruleName.equals("<sorted>") ? "<sorted_op>" : "<unsorted_op>";
            if (!ordinaryOperators.isEmpty() || !timestampSensitiveOperators.isEmpty()) {
                alternatives.add(operatorRule);
                alternatives.add(operatorRule + " " + nextPipelineRule);
            }
        } else {
            if (!ordinaryOperators.isEmpty()) {
                alternatives.add("<op>");
                alternatives.add("<op> " + nextPipelineRule);
            }
            if (!timestampSensitiveOperators.isEmpty()) {
                alternatives.add("<order_op>");
                alternatives.add("<order_op> " + nextPipelineRule);
            }
        }
        if (!forkOperators.isEmpty()) {
            alternatives.add(ruleName.equals("<sorted>") ? "<sorted_fork>" : "<unsorted_fork>");
            alternatives.add((ruleName.equals("<sorted>") ? "<sorted_fork>" : "<unsorted_fork>")
                    + " " + forkContinuationRule);
        }
        if (alternatives.isEmpty()) {
            throw new IllegalArgumentException("Cannot generate empty pipeline rule " + ruleName);
        }
        grammar.append(ruleName).append(" ::= ").append(joinAlternatives(alternatives)).append("\n");
    }

    private static void appendOperatorWrapperDefinition(
            StringBuilder grammar,
            String ruleName,
            List<String> alternatives) {
        if (!alternatives.isEmpty()) {
            grammar.append(ruleName).append(" ::= ").append(joinAlternatives(alternatives)).append("\n");
        }
    }

    private static void appendOperatorDefinitions(
            StringBuilder grammar,
            Map<FieldType, List<FieldDefinition>> fieldsByType,
            Options options) {
        if (options.operatorOrdering() == OperatorOrdering.CATEGORY_GROUPED) {
            appendCategoryGroupedOperatorDefinitions(grammar, fieldsByType, options);
            return;
        }
        if (has(fieldsByType, FieldType.DISCRETE_NUMERIC)) {
            grammar.append("<filter_discrete_numeric> ::= <discrete_numeric_attribute> <numeric_condition> <numeric_value>\n");
        }
        if (has(fieldsByType, FieldType.CONTINUOUS_NUMERIC)) {
            grammar.append("<filter_continuous_numeric> ::= <continuous_numeric_attribute> <numeric_condition> <numeric_value>\n");
        }
        if (has(fieldsByType, FieldType.NOMINAL_CATEGORICAL)) {
            grammar.append("<filter_nominal> ::= ")
                    .append(nominalConditionAlternatives(fieldsByType.get(FieldType.NOMINAL_CATEGORICAL), ""))
                    .append("\n");
        }

        if (options.includeProvenanceOperators()) {
            grammar.append("<provenance_filter> ::= <condition_keep>\n");
        }

        if (options.includeDuplication()) {
            grammar.append("<duplication> ::= <probability>\n");
        }

        if (has(fieldsByType, FieldType.NOMINAL_CATEGORICAL)) {
            if (options.includeNoiseOperators()) {
                grammar.append("<noise_nominal> ::= <nominal_attribute> <probability>\n");
            }
            if (options.includeRandomReplacementOperators()) {
                grammar.append("<random_replacement_nominal> ::= <nominal_attribute>\n");
            }
            appendTimestampSensitiveDefinitions(
                    grammar,
                    options,
                    "<nominal_attribute>",
                    "<pairwise_swap_nominal>",
                    "<group_shuffle_nominal>",
                    "<provenance_pairwise_swap_nominal>",
                    "<provenance_group_shuffle_nominal>");
        }
        if (has(fieldsByType, FieldType.DISCRETE_NUMERIC)) {
            if (options.includeNoiseOperators()) {
                grammar.append("<noise_discrete_numeric> ::= <discrete_numeric_attribute> <percentage>\n");
            }
            if (options.includeRandomReplacementOperators()) {
                grammar.append("<random_replacement_discrete_numeric> ::= <discrete_numeric_attribute>\n");
            }
            if (options.includeMovingAggregateOperators()) {
                grammar.append("<moving_aggregate_discrete_numeric> ::= <discrete_numeric_attribute> <numeric_agg_fun> <window_size>\n");
            }
            appendTimestampSensitiveDefinitions(
                    grammar,
                    options,
                    "<discrete_numeric_attribute>",
                    "<pairwise_swap_discrete_numeric>",
                    "<group_shuffle_discrete_numeric>",
                    "<provenance_pairwise_swap_discrete_numeric>",
                    "<provenance_group_shuffle_discrete_numeric>");
        }
        if (has(fieldsByType, FieldType.CONTINUOUS_NUMERIC)) {
            if (options.includeNoiseOperators()) {
                grammar.append("<noise_continuous_numeric> ::= <continuous_numeric_attribute> <percentage>\n");
            }
            if (options.includeRandomReplacementOperators()) {
                grammar.append("<random_replacement_continuous_numeric> ::= <continuous_numeric_attribute>\n");
            }
            if (options.includeMovingAggregateOperators()) {
                grammar.append("<moving_aggregate_continuous_numeric> ::= <continuous_numeric_attribute> <numeric_agg_fun> <window_size>\n");
            }
            appendTimestampSensitiveDefinitions(
                    grammar,
                    options,
                    "<continuous_numeric_attribute>",
                    "<pairwise_swap_continuous_numeric>",
                    "<group_shuffle_continuous_numeric>",
                    "<provenance_pairwise_swap_continuous_numeric>",
                    "<provenance_group_shuffle_continuous_numeric>");
        }
        if (options.includeConditionalForks()
                || (options.pipelineMode() == PipelineMode.TIMESTAMP_AWARE && options.includeProvenanceOperators())) {
            appendForkDefinitions(grammar, fieldsByType, options);
        }
        if (options.includeProvenanceOperators()) {
            grammar.append("<condition_keep> ::= keep_true | keep_false\n");
        }
    }

    private static void appendCategoryGroupedOperatorDefinitions(
            StringBuilder grammar,
            Map<FieldType, List<FieldDefinition>> fieldsByType,
            Options options) {
        if (has(fieldsByType, FieldType.DISCRETE_NUMERIC)) {
            grammar.append("<filter_discrete_numeric> ::= <discrete_numeric_attribute> <numeric_condition> <numeric_value>\n");
        }
        if (has(fieldsByType, FieldType.CONTINUOUS_NUMERIC)) {
            grammar.append("<filter_continuous_numeric> ::= <continuous_numeric_attribute> <numeric_condition> <numeric_value>\n");
        }
        if (has(fieldsByType, FieldType.NOMINAL_CATEGORICAL)) {
            grammar.append("<filter_nominal> ::= ")
                    .append(nominalConditionAlternatives(fieldsByType.get(FieldType.NOMINAL_CATEGORICAL), ""))
                    .append("\n");
        }
        if (options.includeProvenanceOperators()) {
            grammar.append("<provenance_filter> ::= <condition_keep>\n");
        }
        if (options.includeDuplication()) {
            grammar.append("<duplication> ::= <probability>\n");
        }

        if (options.includeNoiseOperators()) {
            appendMapDefinitionByType(grammar, fieldsByType,
                    "<noise_nominal>", "<nominal_attribute> <probability>",
                    "<noise_discrete_numeric>", "<discrete_numeric_attribute> <percentage>",
                    "<noise_continuous_numeric>", "<continuous_numeric_attribute> <percentage>");
        }
        if (options.includeRandomReplacementOperators()) {
            appendMapDefinitionByType(grammar, fieldsByType,
                    "<random_replacement_nominal>", "<nominal_attribute>",
                    "<random_replacement_discrete_numeric>", "<discrete_numeric_attribute>",
                    "<random_replacement_continuous_numeric>", "<continuous_numeric_attribute>");
        }
        if (options.includeMovingAggregateOperators()) {
            appendNumericDefinitionByType(grammar, fieldsByType,
                    "<moving_aggregate_discrete_numeric>", "<discrete_numeric_attribute> <numeric_agg_fun> <window_size>",
                    "<moving_aggregate_continuous_numeric>", "<continuous_numeric_attribute> <numeric_agg_fun> <window_size>");
        }

        if (options.includePairwiseSwap()) {
            appendMapDefinitionByType(grammar, fieldsByType,
                    "<pairwise_swap_nominal>", "<nominal_attribute>",
                    "<pairwise_swap_discrete_numeric>", "<discrete_numeric_attribute>",
                    "<pairwise_swap_continuous_numeric>", "<continuous_numeric_attribute>");
        }
        if (options.includeGroupShuffle()) {
            appendMapDefinitionByType(grammar, fieldsByType,
                    "<group_shuffle_nominal>", "<nominal_attribute>",
                    "<group_shuffle_discrete_numeric>", "<discrete_numeric_attribute>",
                    "<group_shuffle_continuous_numeric>", "<continuous_numeric_attribute>");
        }
        if (options.includeProvenanceOrderOperators()) {
            appendMapDefinitionByType(grammar, fieldsByType,
                    "<provenance_pairwise_swap_nominal>", "<nominal_attribute>",
                    "<provenance_pairwise_swap_discrete_numeric>", "<discrete_numeric_attribute>",
                    "<provenance_pairwise_swap_continuous_numeric>", "<continuous_numeric_attribute>");
            appendMapDefinitionByType(grammar, fieldsByType,
                    "<provenance_group_shuffle_nominal>", "<nominal_attribute>",
                    "<provenance_group_shuffle_discrete_numeric>", "<discrete_numeric_attribute>",
                    "<provenance_group_shuffle_continuous_numeric>", "<continuous_numeric_attribute>");
        }

        if (options.includeConditionalForks()
                || (options.pipelineMode() == PipelineMode.TIMESTAMP_AWARE && options.includeProvenanceOperators())) {
            appendForkDefinitions(grammar, fieldsByType, options);
        }
        if (options.includeProvenanceOperators()) {
            grammar.append("<condition_keep> ::= keep_true | keep_false\n");
        }
    }

    private static void appendMapDefinitionByType(
            StringBuilder grammar,
            Map<FieldType, List<FieldDefinition>> fieldsByType,
            String nominalRule,
            String nominalDefinition,
            String discreteNumericRule,
            String discreteNumericDefinition,
            String continuousNumericRule,
            String continuousNumericDefinition) {
        if (has(fieldsByType, FieldType.NOMINAL_CATEGORICAL)) {
            grammar.append(nominalRule).append(" ::= ").append(nominalDefinition).append("\n");
        }
        appendNumericDefinitionByType(
                grammar,
                fieldsByType,
                discreteNumericRule,
                discreteNumericDefinition,
                continuousNumericRule,
                continuousNumericDefinition);
    }

    private static void appendNumericDefinitionByType(
            StringBuilder grammar,
            Map<FieldType, List<FieldDefinition>> fieldsByType,
            String discreteNumericRule,
            String discreteNumericDefinition,
            String continuousNumericRule,
            String continuousNumericDefinition) {
        if (has(fieldsByType, FieldType.DISCRETE_NUMERIC)) {
            grammar.append(discreteNumericRule).append(" ::= ").append(discreteNumericDefinition).append("\n");
        }
        if (has(fieldsByType, FieldType.CONTINUOUS_NUMERIC)) {
            grammar.append(continuousNumericRule).append(" ::= ").append(continuousNumericDefinition).append("\n");
        }
    }

    private static void appendTimestampSensitiveDefinitions(
            StringBuilder grammar,
            Options options,
            String attributeRule,
            String pairwiseSwapRule,
            String groupShuffleRule,
            String conditionPairwiseSwapRule,
            String conditionGroupShuffleRule) {
        if (options.includePairwiseSwap()) {
            grammar.append(pairwiseSwapRule).append(" ::= ").append(attributeRule).append("\n");
        }
        if (options.includeGroupShuffle()) {
            grammar.append(groupShuffleRule).append(" ::= ").append(attributeRule).append("\n");
        }
        if (options.includeProvenanceOrderOperators()) {
            grammar.append(conditionPairwiseSwapRule).append(" ::= ").append(attributeRule).append("\n");
            grammar.append(conditionGroupShuffleRule).append(" ::= ").append(attributeRule).append("\n");
        }
    }

    private static void appendForkDefinitions(
            StringBuilder grammar,
            Map<FieldType, List<FieldDefinition>> fieldsByType,
            Options options) {
        if (options.pipelineMode() == PipelineMode.FLAT) {
            if (has(fieldsByType, FieldType.DISCRETE_NUMERIC)) {
                grammar.append("<conditional_fork_discrete_numeric> ::= <discrete_numeric_attribute> <numeric_condition> <numeric_value> <query> <query>\n");
            }
            if (has(fieldsByType, FieldType.CONTINUOUS_NUMERIC)) {
                grammar.append("<conditional_fork_continuous_numeric> ::= <continuous_numeric_attribute> <numeric_condition> <numeric_value> <query> <query>\n");
            }
            if (has(fieldsByType, FieldType.NOMINAL_CATEGORICAL)) {
                grammar.append("<conditional_fork_nominal> ::= ")
                        .append(nominalConditionAlternatives(
                                fieldsByType.get(FieldType.NOMINAL_CATEGORICAL), " <query> <query>"))
                        .append("\n");
            }
            return;
        }

        if (has(fieldsByType, FieldType.DISCRETE_NUMERIC)) {
            grammar.append("<conditional_fork_discrete_numeric_sorted> ::= <discrete_numeric_attribute> <numeric_condition> <numeric_value> <sorted> <sorted>\n");
        }
        if (has(fieldsByType, FieldType.CONTINUOUS_NUMERIC)) {
            grammar.append("<conditional_fork_continuous_numeric_sorted> ::= <continuous_numeric_attribute> <numeric_condition> <numeric_value> <sorted> <sorted>\n");
        }
        if (has(fieldsByType, FieldType.NOMINAL_CATEGORICAL)) {
            grammar.append("<conditional_fork_nominal_sorted> ::= ")
                    .append(nominalConditionAlternatives(
                            fieldsByType.get(FieldType.NOMINAL_CATEGORICAL), " <sorted> <sorted>"))
                    .append("\n");
        }
        if (options.includeProvenanceOperators()) {
            grammar.append("<provenance_fork_sorted> ::= <sorted> <sorted>\n");
        }
        if (has(fieldsByType, FieldType.DISCRETE_NUMERIC)) {
            grammar.append("<conditional_fork_discrete_numeric_unsorted> ::= <discrete_numeric_attribute> <numeric_condition> <numeric_value> <unsorted> <unsorted>\n");
        }
        if (has(fieldsByType, FieldType.CONTINUOUS_NUMERIC)) {
            grammar.append("<conditional_fork_continuous_numeric_unsorted> ::= <continuous_numeric_attribute> <numeric_condition> <numeric_value> <unsorted> <unsorted>\n");
        }
        if (has(fieldsByType, FieldType.NOMINAL_CATEGORICAL)) {
            grammar.append("<conditional_fork_nominal_unsorted> ::= ")
                    .append(nominalConditionAlternatives(
                            fieldsByType.get(FieldType.NOMINAL_CATEGORICAL), " <unsorted> <unsorted>"))
                    .append("\n");
        }
        if (options.includeProvenanceOperators()) {
            grammar.append("<provenance_fork_unsorted> ::= <unsorted> <unsorted>\n");
        }
    }

    private static void appendAttributeDefinitions(
            StringBuilder grammar,
            Map<FieldType, List<FieldDefinition>> fieldsByType) {
        appendAttributeDefinition(grammar, "<nominal_attribute>", fieldsByType.get(FieldType.NOMINAL_CATEGORICAL));
        appendAttributeDefinition(grammar, "<discrete_numeric_attribute>", fieldsByType.get(FieldType.DISCRETE_NUMERIC));
        appendAttributeDefinition(grammar, "<continuous_numeric_attribute>", fieldsByType.get(FieldType.CONTINUOUS_NUMERIC));
    }

    private static void appendValueDefinitions(
            StringBuilder grammar,
            Map<FieldType, List<FieldDefinition>> fieldsByType,
            Options options) {
        if (has(fieldsByType, FieldType.NOMINAL_CATEGORICAL)) {
            boolean hasFallback = false;
            for (FieldDefinition field : fieldsByType.get(FieldType.NOMINAL_CATEGORICAL)) {
                if (field.values().isEmpty()) {
                    hasFallback = true;
                } else {
                    grammar.append(fieldValueRule(field)).append(" ::= ")
                            .append(joinAlternatives(field.values()))
                            .append("\n");
                }
            }
            if (hasFallback) {
                grammar.append("<nominal_value> ::= ")
                        .append(joinAlternatives(options.nominalFallbackValues()))
                        .append("\n");
            }
            grammar.append("<nominal_condition> ::= eq | neq\n");
        }

        if (has(fieldsByType, FieldType.DISCRETE_NUMERIC)
                || has(fieldsByType, FieldType.CONTINUOUS_NUMERIC)) {
            grammar.append("<numeric_condition> ::= lt | gt\n");
            grammar.append("<numeric_value> ::= ").append(joinAlternatives(options.numericValues())).append("\n");
            grammar.append("<numeric_agg_fun> ::= min | avg | max\n");
            grammar.append("<window_size> ::= ").append(windowAlternatives(options.minWindow(), options.maxWindow())).append("\n");
            grammar.append("<percentage> ::= ").append(joinAlternatives(options.percentages())).append("\n");
        }
        grammar.append("<probability> ::= ").append(joinAlternatives(options.probabilities())).append("\n");
    }

    private static void appendAttributeDefinition(
            StringBuilder grammar,
            String ruleName,
            List<FieldDefinition> fields) {
        if (fields == null || fields.isEmpty()) {
            return;
        }
        grammar.append(ruleName).append(" ::= ")
                .append(joinAlternatives(fields.stream().map(FieldDefinition::name).toList()))
                .append("\n");
    }

    private static String nominalConditionAlternatives(List<FieldDefinition> fields, String suffix) {
        StringJoiner joiner = new StringJoiner(" | ");
        for (FieldDefinition field : fields) {
            String valueRule = field.values().isEmpty() ? "<nominal_value>" : fieldValueRule(field);
            joiner.add(field.name() + " <nominal_condition> " + valueRule + suffix);
        }
        return joiner.toString();
    }

    private static String fieldValueRule(FieldDefinition field) {
        return "<" + toRuleName(field.name()) + "_value>";
    }

    private static String toRuleName(String token) {
        StringBuilder sanitized = new StringBuilder();
        for (char c : token.toCharArray()) {
            sanitized.append(Character.isLetterOrDigit(c) ? c : '_');
        }
        return sanitized.toString();
    }

    private static Map<FieldType, List<FieldDefinition>> groupAndValidate(List<FieldDefinition> fields) {
        Objects.requireNonNull(fields, "fields cannot be null");
        if (fields.isEmpty()) {
            throw new IllegalArgumentException("At least one field is required");
        }

        Map<FieldType, List<FieldDefinition>> fieldsByType = new EnumMap<>(FieldType.class);
        Set<String> seenNames = new HashSet<>();
        for (FieldDefinition field : fields) {
            Objects.requireNonNull(field, "field definition cannot be null");
            if (!seenNames.add(field.name())) {
                throw new IllegalArgumentException("Duplicate field name: " + field.name());
            }
            fieldsByType.computeIfAbsent(field.type(), ignored -> new ArrayList<>()).add(field);
        }
        return fieldsByType;
    }

    private static boolean has(Map<FieldType, List<FieldDefinition>> fieldsByType, FieldType type) {
        return fieldsByType.containsKey(type) && !fieldsByType.get(type).isEmpty();
    }

    private static String windowAlternatives(int minWindow, int maxWindow) {
        StringJoiner joiner = new StringJoiner(" | ");
        for (int i = minWindow; i <= maxWindow; i++) {
            joiner.add(Integer.toString(i));
        }
        return joiner.toString();
    }

    private static String joinAlternatives(List<String> alternatives) {
        if (alternatives.isEmpty()) {
            throw new IllegalArgumentException("Cannot join an empty alternative list");
        }
        return String.join(" | ", alternatives);
    }

    private static List<String> copyGrammarTokens(List<String> tokens, String description) {
        Objects.requireNonNull(tokens, description + " list cannot be null");
        if (tokens.isEmpty()) {
            throw new IllegalArgumentException(description + " list cannot be empty");
        }
        for (String token : tokens) {
            FieldDefinition.requireGrammarToken(token, description);
        }
        return List.copyOf(tokens);
    }
}
