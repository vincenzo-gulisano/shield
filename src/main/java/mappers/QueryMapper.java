/*
 * Copyright 2026 eric
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package mappers;

import io.github.ericmedvet.jgea.core.InvertibleMapper;
import io.github.ericmedvet.jgea.core.representation.graph.Graph;
import io.github.ericmedvet.jgea.core.representation.graph.LinkedHashGraph;

import io.github.ericmedvet.jnb.datastructure.Tree;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import component.operator.in1.filter.FilterFunction;
import component.operator.in1.map.FlatMapFunction;
import component.operator.in1.map.MapFunction;
import mappers.QueryMapper.ArcType;
import mappers.QueryMapper.OperatorRepresentation;
import query.utils.NominalNoiseFunction;
import query.utils.NominalRandomReplacementFunction;
import query.utils.ProvenancePairwiseSwapFunction;
import query.utils.ProvenanceGroupShuffleFunction;
import query.utils.ConditionalTupleRouterOperator;
import query.utils.DiscreteNumericNoiseFunction;
import query.utils.DiscreteNumericRandomReplacementFunction;
import query.utils.MovingAggregateFunction;
import query.utils.DuplicationFunction;
import query.utils.ContinuousNumericNoiseFunction;
import query.utils.ContinuousNumericRandomReplacementFunction;
import query.utils.GroupShuffleFunction;
import query.utils.PairwiseSwapFunction;
import query.utils.TupleConditionSpec;
import usecase.common.FieldValueSampler;
import usecase.common.Tuple;

import static query.utils.OperatorUtils.requireFinite;

public class QueryMapper implements InvertibleMapper<Tree<String>, Graph<OperatorRepresentation, ArcType>> {

  private static final Logger logger = LoggerFactory.getLogger(QueryMapper.class);
  private static final String URIR = "urir";
  private static final String DRIR = "drir";

  private final FieldValueSampler fieldValueSampler;
  private final String conditionId;

  public QueryMapper(FieldValueSampler fieldValueSampler, String conditionId) {
    this.fieldValueSampler = fieldValueSampler;
    this.conditionId = conditionId == null || conditionId.isBlank() ? null : conditionId;
  }

  @Override
  public Tree<String> exampleFor(
      Graph<OperatorRepresentation, ArcType> exampleGraph) {
    return new Tree<>("<query>");
  }

  @Override
  public Function<Tree<String>, Graph<OperatorRepresentation, ArcType>> mapperFor(
      Graph<OperatorRepresentation, ArcType> exampleGraph) {
    return tree -> {

      Graph<OperatorRepresentation, ArcType> g = new LinkedHashGraph<>();
      Map<String, Integer> operatorCounters = new HashMap<>();
      OperatorRepresentation sourceNode = new Source("source");
      g.addNode(sourceNode);
      OperatorRepresentation finalNode = parsePipelineNode(tree, sourceNode, g, operatorCounters);
      OperatorRepresentation sinkNode = new Sink("sink");
      g.addNode(sinkNode);
      g.setArcValue(finalNode, sinkNode, ArcType.DEFAULT_ARC);
      if (logger.isDebugEnabled()) {
        logger.debug("Input tree:\n{}\n", prettyPrintTree(tree));
        logger.debug("Resulting graph:\n{}\n", prettyPrintGraph(g));
      }
      return g;
    };
  }

  private OperatorRepresentation parsePipelineNode(Tree<String> pipelineNode, OperatorRepresentation previousNode,
      Graph<OperatorRepresentation, ArcType> g, Map<String, Integer> operatorCounters) {
    if (previousNode == null) {
      throw new IllegalArgumentException("Previous node cannot be null when parsing a <query> node");
    }
    if (pipelineNode.children().size() == 1 && isPipelineNode(pipelineNode.child(0).label())) {
      return parsePipelineNode(pipelineNode.child(0), previousNode, g, operatorCounters);
    }

    if (pipelineNode.children().size() > 2) {
      throw new IllegalArgumentException(
          "A pipeline node can have at most 2 children: an operator and an optional pipeline");
    }

    Tree<String> operatorNode = pipelineNode.child(0);
    Tree<String> nextPipelineNode = pipelineNode.children().size() > 1 ? pipelineNode.child(1) : null;
    if (nextPipelineNode != null && !isPipelineNode(nextPipelineNode.label())) {
      throw new IllegalArgumentException("The second child of a pipeline node must be a pipeline node");
    }

    OperatorRepresentation step = parseOperatorNode(operatorNode, previousNode, g, operatorCounters);
    if (step == null) {
      throw new IllegalArgumentException("Failed to parse <op> node in the grammar tree");
    }
    if (nextPipelineNode != null) {
      return parsePipelineNode(nextPipelineNode, step, g, operatorCounters);
    }

    return step;

  }

  private OperatorRepresentation parseOperatorNode(Tree<String> operatorNode, OperatorRepresentation previousNode,
      Graph<OperatorRepresentation, ArcType> g, Map<String, Integer> operatorCounters) {
    Tree<String> specificOpNode = unwrapOperatorNode(operatorNode);

    switch (specificOpNode.label()) {
      case "<filter>", "<filter_discrete_numeric>", "<filter_continuous_numeric>", "<filter_nominal>" -> {
        String id = "F" + operatorCounters.merge("Filter", 1, Integer::sum);
        return addSimpleOperatorStepToGraph(
            parseFilterNode(specificOpNode, id),
            previousNode, g);
      }
      case "<provenance_filter>" -> {
        String id = "PF" + operatorCounters.merge("ProvenanceFilter", 1, Integer::sum);
        return addSimpleOperatorStepToGraph(
            parseProvenanceFilterNode(specificOpNode, id),
            previousNode, g);
      }
      case "<duplication>" -> {
        String id = "D" + operatorCounters.merge("Duplication", 1, Integer::sum);
        return addSimpleOperatorStepToGraph(
            parseDuplicationNode(specificOpNode, id),
            previousNode, g);
      }
      case "<noise>", "<noise_continuous_numeric>", "<noise_discrete_numeric>", "<noise_nominal>" -> {
        String id = "N" + operatorCounters.merge("Noise", 1, Integer::sum);
        return addSimpleOperatorStepToGraph(
            parseNoiseNode(specificOpNode, id, fieldTypeOf(specificOpNode.label())),
            previousNode, g);
      }
      case "<random_replacement_continuous_numeric>", "<random_replacement_discrete_numeric>",
          "<random_replacement_nominal>" -> {
        String id = "RR" + operatorCounters.merge("RandomReplacement", 1, Integer::sum);
        return addSimpleOperatorStepToGraph(
            parseRandomReplacementNode(specificOpNode, id, fieldTypeOf(specificOpNode.label())),
            previousNode, g);
      }
      case "<moving_aggregate>", "<moving_aggregate_discrete_numeric>", "<moving_aggregate_continuous_numeric>" -> {
        String id = "MA" + operatorCounters.merge("MovingAggregate", 1, Integer::sum);
        return addSimpleOperatorStepToGraph(
            parseMovingAggregateNode(specificOpNode, id),
            previousNode, g);
      }
      case "<pairwise_swap_nominal>",
          "<pairwise_swap_discrete_numeric>", "<pairwise_swap_continuous_numeric>" -> {
        String id = "PS" + operatorCounters.merge("PairwiseSwap", 1, Integer::sum);
        return addSimpleOperatorStepToGraph(
            parsePairwiseSwapNode(specificOpNode, id),
            previousNode, g);
      }
      case "<group_shuffle_nominal>",
          "<group_shuffle_discrete_numeric>", "<group_shuffle_continuous_numeric>" -> {
        String id = "GS" + operatorCounters.merge("GroupShuffle", 1, Integer::sum);
        return addSimpleOperatorStepToGraph(
            parseGroupShuffleNode(specificOpNode, id),
            previousNode, g);
      }
      case "<provenance_pairwise_swap_nominal>", "<provenance_pairwise_swap_discrete_numeric>",
          "<provenance_pairwise_swap_continuous_numeric>" -> {
        String id = "PPS" + operatorCounters.merge("ProvenancePairwiseSwap", 1, Integer::sum);
        return addSimpleOperatorStepToGraph(
            parseProvenancePairwiseSwapNode(specificOpNode, id),
            previousNode, g);
      }
      case "<provenance_group_shuffle_nominal>", "<provenance_group_shuffle_discrete_numeric>",
          "<provenance_group_shuffle_continuous_numeric>" -> {
        String id = "PGS" + operatorCounters.merge("ProvenanceGroupShuffle", 1, Integer::sum);
        return addSimpleOperatorStepToGraph(
            parseProvenanceGroupShuffleNode(specificOpNode, id),
            previousNode, g);
      }
      case "<provenance_fork_root>", "<provenance_fork_sorted>", "<provenance_fork_unsorted>" -> {
        return parseProvenanceForkJoinNode(specificOpNode, previousNode, g, operatorCounters);
      }
      case "<conditional_fork_discrete_numeric_sorted>", "<conditional_fork_continuous_numeric_sorted>", "<conditional_fork_nominal_sorted>",
          "<conditional_fork_discrete_numeric_unsorted>", "<conditional_fork_continuous_numeric_unsorted>", "<conditional_fork_nominal_unsorted>" -> {
        return parseConditionalForkJoinNode(specificOpNode, previousNode, g, operatorCounters);
      }
      default ->
        throw new IllegalArgumentException("Unknown operator type found in grammar tree: " + specificOpNode.label());
    }
  }

  // Field type encoded in a typed operator label (e.g., <noise_nominal>); untyped labels are continuous numeric.
  private static FieldSemanticType fieldTypeOf(String label) {
    if (label.endsWith("_nominal>")) {
      return FieldSemanticType.NOMINAL_CATEGORICAL;
    }
    if (label.endsWith("_discrete_numeric>")) {
      return FieldSemanticType.DISCRETE_NUMERIC;
    }
    return FieldSemanticType.CONTINUOUS_NUMERIC;
  }

  private OperatorRepresentation addSimpleOperatorStepToGraph(OperatorRepresentation step,
      OperatorRepresentation previousNode, Graph<OperatorRepresentation, ArcType> g) {
    g.addNode(step);
    if (previousNode == null) {
      throw new IllegalArgumentException(
          "Previous node cannot be null when adding a simple operator step to the graph");
    }
    g.setArcValue(previousNode, step, ArcType.DEFAULT_ARC);
    return step;
  }

  private OperatorRepresentation parseFilterNode(Tree<String> specificOpNode, String id) {
    String field = parseTokenNode(specificOpNode.child(0));
    String condition = parseTokenNode(specificOpNode.child(1));
    String value = parseValueNode(specificOpNode.child(2));
    if (isSampledValue(value)) {
      return new Filter(id, field, condition, sampleFilterValue(value, field));
    }

    return new Filter(id, field, condition, Double.parseDouble(value));
  }

  private OperatorRepresentation parseProvenanceFilterNode(Tree<String> specificOpNode, String id) {
    if (specificOpNode.children().size() != 1) {
      throw new IllegalArgumentException("<provenance_filter> must have a keep token");
    }
    return new ProvenanceFilter(
        id,
        requireConditionId(specificOpNode.label()),
        parseConditionKeepNode(specificOpNode.child(0)));
  }

  private static String parseTokenNode(Tree<String> node) {
    if (node.isLeaf()) {
      return node.label();
    }
    if (node.children().size() == 1 && node.child(0).isLeaf()) {
      return node.child(0).label();
    }
    throw new IllegalArgumentException("Expected terminal or unary token node, got: " + node.label());
  }

  private String parseValueNode(Tree<String> valueNode) {
    if (valueNode.isLeaf()) {
      return valueNode.label();
    }
    StringBuilder valueStringBuilder = new StringBuilder();
    valueNode.children().forEach(c -> {
      if (c.isLeaf()) {
        valueStringBuilder.append(c.label());
      } else {
        valueStringBuilder.append(c.child(0).label());
      }
    }); // value attribute
    return valueStringBuilder.toString();
  }

  private double sampleFilterValue(String value, String field) {
    if (fieldValueSampler == null) {
      throw new IllegalStateException(
          "Value token '" + value + "' requires a FieldValueSampler configured on QueryMapper");
    }
    return switch (value) {
      case URIR -> fieldValueSampler.urir(field);
      case DRIR -> fieldValueSampler.drir(field);
      default -> throw new IllegalArgumentException("Unknown sampled filter value: " + value);
    };
  }

  private static boolean isSampledValue(String value) {
    return value.equals(URIR) || value.equals(DRIR);
  }

  private OperatorRepresentation parseDuplicationNode(Tree<String> specificOpNode, String id) {
    return new Duplication(id, Double.parseDouble(specificOpNode.child(0).child(0).label()));
  }

  private OperatorRepresentation parseNoiseNode(Tree<String> specificOpNode, String id, FieldSemanticType fieldType) {
    return new Noise(id, specificOpNode.child(0).child(0).label(),
        Double.parseDouble(specificOpNode.child(1).child(0).label()), fieldType);

  }

  private OperatorRepresentation parseRandomReplacementNode(Tree<String> specificOpNode, String id, FieldSemanticType fieldType) {
    return new RandomReplacement(id, specificOpNode.child(0).child(0).label(), fieldType);
  }

  private OperatorRepresentation parseMovingAggregateNode(Tree<String> specificOpNode, String id) {
    return new MovingAggregate(id, specificOpNode.child(0).child(0).label(),
        AggregationFunction.valueOf(specificOpNode.child(1).child(0).label().toUpperCase()),
        Integer.parseInt(specificOpNode.child(2).child(0).label()));
  }

  private OperatorRepresentation parsePairwiseSwapNode(Tree<String> specificOpNode, String id) {
    return new PairwiseSwap(id, parseTokenNode(specificOpNode.child(0)).replace("'", ""));
  }

  private OperatorRepresentation parseGroupShuffleNode(Tree<String> specificOpNode, String id) {
    return new GroupShuffle(id, parseTokenNode(specificOpNode.child(0)).replace("'", ""));
  }

  private OperatorRepresentation parseProvenancePairwiseSwapNode(Tree<String> specificOpNode, String id) {
    if (specificOpNode.children().size() != 1) {
      throw new IllegalArgumentException(
          specificOpNode.label() + " must have a field child");
    }
    return new ProvenancePairwiseSwap(
        id,
        parseTokenNode(specificOpNode.child(0)).replace("'", ""),
        requireConditionId(specificOpNode.label()));
  }

  private OperatorRepresentation parseProvenanceGroupShuffleNode(Tree<String> specificOpNode, String id) {
    if (specificOpNode.children().size() != 1) {
      throw new IllegalArgumentException(
          specificOpNode.label() + " must have a field child");
    }
    return new ProvenanceGroupShuffle(
        id,
        parseTokenNode(specificOpNode.child(0)).replace("'", ""),
        requireConditionId(specificOpNode.label()));
  }

  private String requireConditionId(String operatorName) {
    if (conditionId == null) {
      throw new IllegalStateException(
          operatorName + " requires QueryMapper to be configured with a conditionId");
    }
    return conditionId;
  }

  private static boolean parseConditionKeepNode(Tree<String> keepNode) {
    return switch (parseTokenNode(keepNode)) {
      case "keep_true" -> true;
      case "keep_false" -> false;
      default -> throw new IllegalArgumentException("Unknown condition keep token: " + parseTokenNode(keepNode));
    };
  }

  private OperatorRepresentation parseConditionalForkJoinNode(Tree<String> specificOpNode,
      OperatorRepresentation previousNode, Graph<OperatorRepresentation, ArcType> g,
      Map<String, Integer> operatorCounters) {
    if (specificOpNode.children().size() != 5) {
      throw new IllegalArgumentException(
          specificOpNode.label() + " must have a field, condition, value, and two <query> children");
    }
    if (!isPipelineNode(specificOpNode.child(3).label())
        || !isPipelineNode(specificOpNode.child(4).label())) {
      throw new IllegalArgumentException("The last two children of " + specificOpNode.label()
          + " must be pipeline nodes");
    }

    String field = parseTokenNode(specificOpNode.child(0));
    String condition = parseTokenNode(specificOpNode.child(1));
    String valueToken = parseValueNode(specificOpNode.child(2));
    double value = isSampledValue(valueToken) ? sampleFilterValue(valueToken, field) : Double.parseDouble(valueToken);

    String forkId = "CF" + operatorCounters.merge("ConditionalFork", 1, Integer::sum);
    OperatorRepresentation forkOp = new ConditionalFork(forkId, field, condition, value);
    g.addNode(forkOp);
    g.setArcValue(previousNode, forkOp, ArcType.DEFAULT_ARC);

    return parseBranchPipelinesAndJoin(
        specificOpNode.child(3), specificOpNode.child(4), forkOp, g, operatorCounters);
  }

  private OperatorRepresentation parseProvenanceForkJoinNode(Tree<String> specificOpNode,
      OperatorRepresentation previousNode, Graph<OperatorRepresentation, ArcType> g,
      Map<String, Integer> operatorCounters) {
    if (specificOpNode.children().size() != 2) {
      throw new IllegalArgumentException(
          specificOpNode.label() + " must have two pipeline children");
    }
    if (!isPipelineNode(specificOpNode.child(0).label())
        || !isPipelineNode(specificOpNode.child(1).label())) {
      throw new IllegalArgumentException("The pipeline children of " + specificOpNode.label()
          + " must be pipeline nodes");
    }

    String forkId = "PFK" + operatorCounters.merge("ProvenanceFork", 1, Integer::sum);
    OperatorRepresentation forkOp = new ProvenanceFork(
        forkId,
        requireConditionId(specificOpNode.label()));
    g.addNode(forkOp);
    g.setArcValue(previousNode, forkOp, ArcType.DEFAULT_ARC);

    return parseBranchPipelinesAndJoin(
        specificOpNode.child(0), specificOpNode.child(1), forkOp, g, operatorCounters);
  }

  private OperatorRepresentation parseBranchPipelinesAndJoin(
      Tree<String> leftPipelineNode,
      Tree<String> rightPipelineNode,
      OperatorRepresentation forkOp,
      Graph<OperatorRepresentation, ArcType> g,
      Map<String, Integer> operatorCounters) {
    String mergeId = "M" + operatorCounters.merge("Merge", 1, Integer::sum);
    OperatorRepresentation mergeOp = new Merge(mergeId);
    g.addNode(mergeOp);

    OperatorRepresentation leftBranch = parsePipelineNode(leftPipelineNode, forkOp, g, operatorCounters);
    OperatorRepresentation rightBranch = parsePipelineNode(rightPipelineNode, forkOp, g, operatorCounters);
    g.setArcValue(leftBranch, mergeOp, ArcType.DEFAULT_ARC);
    g.setArcValue(rightBranch, mergeOp, ArcType.DEFAULT_ARC);

    return mergeOp;
  }

  public enum ArcType {
    DEFAULT_ARC
  }

  public static String prettyPrintTree(Tree<String> tree) {
    StringBuilder sb = new StringBuilder("\n");
    appendTreeOperators(sb, tree, 0);
    return sb.append('\n').toString();
  }

  private static void appendTreeOperators(StringBuilder sb, Tree<String> node, int level) {
    String content = node.label();
    if (isPipelineNode(content) || isOperatorWrapperNode(content)) {
      for (Tree<String> child : node.children()) {
        appendTreeOperators(sb, child, level);
      }
      return;
    }

    if (isOperatorNode(content)) {
      sb.append("\t".repeat(level)).append(operatorName(content)).append('\n');
      if (content.startsWith("<conditional_fork_") || content.startsWith("<provenance_fork")) {
        int printedPipelines = 0;
        for (int i = 0; i < node.children().size(); i++) {
          if (!isPipelineNode(node.child(i).label())) {
            continue;
          }
          if (printedPipelines > 0) {
            sb.append('\n');
          }
          appendTreeOperators(sb, node.child(i), level + 1);
          printedPipelines++;
        }
      }
    }
  }

  private static boolean isOperatorNode(String content) {
    return switch (content) {
      case "<filter>", "<filter_discrete_numeric>", "<filter_continuous_numeric>", "<filter_nominal>",
          "<provenance_filter>", "<duplication>", "<noise>", "<noise_nominal>",
          "<noise_discrete_numeric>", "<noise_continuous_numeric>",
          "<random_replacement_nominal>",
          "<random_replacement_discrete_numeric>", "<random_replacement_continuous_numeric>",
          "<moving_aggregate>", "<moving_aggregate_discrete_numeric>",
          "<moving_aggregate_continuous_numeric>",
          "<pairwise_swap_nominal>", "<pairwise_swap_discrete_numeric>",
          "<pairwise_swap_continuous_numeric>",
          "<group_shuffle_nominal>", "<group_shuffle_discrete_numeric>",
          "<group_shuffle_continuous_numeric>", "<provenance_pairwise_swap_nominal>",
          "<provenance_pairwise_swap_discrete_numeric>", "<provenance_pairwise_swap_continuous_numeric>",
          "<provenance_group_shuffle_nominal>", "<provenance_group_shuffle_discrete_numeric>",
          "<provenance_group_shuffle_continuous_numeric>", "<provenance_fork_root>", "<conditional_fork_discrete_numeric_sorted>",
          "<conditional_fork_continuous_numeric_sorted>", "<conditional_fork_nominal_sorted>", "<conditional_fork_discrete_numeric_unsorted>",
          "<conditional_fork_continuous_numeric_unsorted>", "<conditional_fork_nominal_unsorted>", "<provenance_fork_sorted>",
          "<provenance_fork_unsorted>" -> true;
      default -> false;
    };
  }

  private static boolean isPipelineNode(String content) {
    return content.equals("<query>")
        || content.equals("<sorted>")
        || content.equals("<unsorted>");
  }

  private static boolean isOperatorWrapperNode(String content) {
    return content.equals("<op>")
        || content.equals("<sorted_op>")
        || content.equals("<unsorted_op>")
        || content.equals("<order_op>")
        || content.equals("<sorted_fork>")
        || content.equals("<unsorted_fork>");
  }

  private static Tree<String> unwrapOperatorNode(Tree<String> operatorNode) {
    Tree<String> current = operatorNode;
    while (!isOperatorNode(current.label())) {
      if (current.children().size() != 1) {
        throw new IllegalArgumentException("Expected operator node or unary operator wrapper, got: "
            + current.label());
      }
      current = current.child(0);
    }
    return current;
  }

  private static String operatorName(String content) {
    return content.substring(1, content.length() - 1);
  }

  public static String prettyPrintGraph(Graph<OperatorRepresentation, ArcType> graph) {

    StringBuilder sb = new StringBuilder("\n");
    for (Graph.Arc<OperatorRepresentation> arc : graph.arcs()) {
      sb.append(arc).append('\n');
    }
    return sb.toString();
  }

  public enum AggregationFunction {
    MIN,
    AVG,
    MAX
  }

  public enum FieldSemanticType {
    CONTINUOUS_NUMERIC,
    DISCRETE_NUMERIC,
    NOMINAL_CATEGORICAL
  }

  private static long deterministicSeed(Object... parts) {
    long seed = 1125899906842597L;
    for (Object part : parts) {
      seed = 31L * seed + Objects.hashCode(part);
    }
    return seed;
  }

  public sealed interface OperatorRepresentation
      permits Filter, ProvenanceFilter, Duplication, Noise,
      RandomReplacement, MovingAggregate, PairwiseSwap, GroupShuffle,
      ProvenancePairwiseSwap, ProvenanceGroupShuffle, ConditionalFork, ProvenanceFork,
      Merge, Source, Sink {
    public String getID();
  }

  public record Filter(String id, String field, String condition, double value)
      implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }

    public FilterFunction<Tuple> createFilterFunction() {
      return createTupleCondition(field, condition, value);
    }
  }

  public record ProvenanceFilter(String id, String conditionId, boolean keepMatching)
      implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }

    public FilterFunction<Tuple> createFilterFunction() {
      TupleConditionSpec conditionSpec = TupleConditionSpec.fromId(conditionId);
      return tuple -> conditionSpec.test(tuple) == keepMatching;
    }
  }

  private static FilterFunction<Tuple> createTupleCondition(String field, String condition, double value) {
    double conditionValue = requireFinite(field, value);
    return switch (condition) {
      case "lt" -> t -> requireFinite(field, t.lookup(field)) < conditionValue;
      case "gt" -> t -> requireFinite(field, t.lookup(field)) > conditionValue;
      case "eq" -> t -> Double.compare(requireFinite(field, t.lookup(field)), conditionValue) == 0;
      case "neq" -> t -> Double.compare(requireFinite(field, t.lookup(field)), conditionValue) != 0;
      default -> throw new IllegalArgumentException("Unknown condition " + condition);
    };
  }

  public record Duplication(String id, double probability) implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }

    public FlatMapFunction<Tuple, Tuple> createMapFunction() {
      return new DuplicationFunction(probability, deterministicSeed("Duplication", id, probability));
    }
  }

  public record Noise(String id, String field, double probability, FieldSemanticType fieldType)
      implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }

    public MapFunction<Tuple, Tuple> createMapFunction() {
      long seed = deterministicSeed("Noise", id, field, probability, fieldType);
      return switch (fieldType) {
        case CONTINUOUS_NUMERIC -> new ContinuousNumericNoiseFunction(field, probability, seed);
        case DISCRETE_NUMERIC -> new DiscreteNumericNoiseFunction(field, probability, seed);
        case NOMINAL_CATEGORICAL -> new NominalNoiseFunction(field, probability, seed);
      };
    }
  }

  public record RandomReplacement(String id, String field, FieldSemanticType fieldType) implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }

    public MapFunction<Tuple, Tuple> createMapFunction() {
      long seed = deterministicSeed("RandomReplacement", id, field, fieldType);
      return switch (fieldType) {
        case CONTINUOUS_NUMERIC -> new ContinuousNumericRandomReplacementFunction(field, seed);
        case DISCRETE_NUMERIC -> new DiscreteNumericRandomReplacementFunction(field, seed);
        case NOMINAL_CATEGORICAL -> new NominalRandomReplacementFunction(field, seed);
      };
    }
  }

  public record MovingAggregate(String id, String field, AggregationFunction aggFunction, int windowSize)
      implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }

    public MovingAggregateFunction createMapFunction() {
      return new MovingAggregateFunction(field, aggFunction, windowSize);
    }
  }

  public record PairwiseSwap(String id, String field) implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }

    public PairwiseSwapFunction createMapFunction() {
      return new PairwiseSwapFunction(field);
    }
  }

  public record GroupShuffle(String id, String field) implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }

    public GroupShuffleFunction createMapFunction() {
      return new GroupShuffleFunction(
          field, deterministicSeed("GroupShuffle", id, field));
    }
  }

  public record ProvenancePairwiseSwap(String id, String field, String conditionId) implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }

    public ProvenancePairwiseSwapFunction createMapFunction() {
      return new ProvenancePairwiseSwapFunction(field, TupleConditionSpec.fromId(conditionId));
    }
  }

  public record ProvenanceGroupShuffle(String id, String field, String conditionId)
      implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }

    public ProvenanceGroupShuffleFunction createMapFunction() {
      return new ProvenanceGroupShuffleFunction(
          field,
          TupleConditionSpec.fromId(conditionId),
          deterministicSeed("ProvenanceGroupShuffle", id, field, conditionId));
    }
  }

  public record ConditionalFork(String id, String field, String condition, double value)
      implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }

    public ConditionalTupleRouterOperator createRouterOperator() {
      return new ConditionalTupleRouterOperator(id, createTupleCondition(field, condition, value));
    }
  }

  public record ProvenanceFork(String id, String conditionId)
      implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }

    public ConditionalTupleRouterOperator createRouterOperator() {
      TupleConditionSpec conditionSpec = TupleConditionSpec.fromId(conditionId);
      return new ConditionalTupleRouterOperator(id, conditionSpec::test);
    }
  }

  public record Merge(String id) implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }
  }

  public record Source(String id) implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }
  }

  public record Sink(String id) implements OperatorRepresentation {
    @Override
    public String getID() {
      return id;
    }
  }

  public static Graph<OperatorRepresentation, ArcType> parseGraphFromString(String representation) {
    String graphString = String.join(" ", representation.trim().split("\\s+"));
    int nodesStart = graphString.indexOf("nodes=[");
    int arcsStart = graphString.indexOf("], arcs={");
    if (nodesStart < 0 || arcsStart < 0) {
      throw new IllegalArgumentException("Expected graph string with nodes=[...] and arcs={...}: " + representation);
    }

    String nodesString = graphString.substring(nodesStart + "nodes=[".length(), arcsStart);
    int arcsContentStart = arcsStart + "], arcs={".length();
    int arcsContentEnd = graphString.endsWith("}}") ? graphString.length() - 2 : graphString.length() - 1;
    if (arcsContentEnd < arcsContentStart) {
      throw new IllegalArgumentException("Malformed arcs section in graph string: " + representation);
    }
    String arcsString = graphString.substring(arcsContentStart, arcsContentEnd);

    Graph<OperatorRepresentation, ArcType> graph = new LinkedHashGraph<>();
    Map<String, OperatorRepresentation> nodesByRepresentation = new HashMap<>();
    for (String nodeString : splitTopLevel(nodesString, ',')) {
      OperatorRepresentation node = parseOperatorRepresentationFromString(nodeString);
      nodesByRepresentation.put(nodeString, node);
      graph.addNode(node);
    }

    if (!arcsString.isBlank()) {
      for (String arcString : splitTopLevel(arcsString, ',')) {
        int arrowIndex = arcString.indexOf("->");
        int valueIndex = arcString.lastIndexOf('=');
        if (arrowIndex < 0 || valueIndex < 0 || valueIndex < arrowIndex) {
          throw new IllegalArgumentException("Malformed arc representation: " + arcString);
        }

        String sourceString = arcString.substring(0, arrowIndex).trim();
        String targetString = arcString.substring(arrowIndex + 2, valueIndex).trim();
        ArcType arcType = ArcType.valueOf(arcString.substring(valueIndex + 1).trim());

        OperatorRepresentation source = nodesByRepresentation.computeIfAbsent(sourceString,
            QueryMapper::parseOperatorRepresentationFromString);
        OperatorRepresentation target = nodesByRepresentation.computeIfAbsent(targetString,
            QueryMapper::parseOperatorRepresentationFromString);
        graph.addNode(source);
        graph.addNode(target);
        graph.setArcValue(source, target, arcType);
      }
    }

    return graph;
  }

  public static OperatorRepresentation parseOperatorRepresentationFromString(String representation) {
    String operatorName = representation.substring(0, representation.indexOf('['));
    return switch (operatorName) {
      case "Filter" -> parseFilterFromString(representation);
      case "ProvenanceFilter" -> parseProvenanceFilterFromString(representation);
      case "Duplication" -> parseDuplicationFromString(representation);
      case "Noise" -> parseNoiseFromString(representation);
      case "RandomReplacement" -> parseRandomReplacementFromString(representation);
      case "MovingAggregate" -> parseMovingAggregateFromString(representation);
      case "PairwiseSwap" -> parsePairwiseSwapFromString(representation);
      case "GroupShuffle" -> parseGroupShuffleFromString(representation);
      case "ProvenancePairwiseSwap" -> parseProvenancePairwiseSwapFromString(representation);
      case "ProvenanceGroupShuffle" -> parseProvenanceGroupShuffleFromString(representation);
      case "ConditionalFork" -> parseConditionalForkFromString(representation);
      case "ProvenanceFork" -> parseProvenanceForkFromString(representation);
      case "Merge" -> parseMergeFromString(representation);
      case "Source" -> parseSourceFromString(representation);
      case "Sink" -> parseSinkFromString(representation);
      default -> throw new IllegalArgumentException("Unknown operator representation: " + representation);
    };
  }

  public static Filter parseFilterFromString(String representation) {
    Map<String, String> params = parseOperatorParams(representation, "Filter");
    return new Filter(
        requiredParam(params, "id", representation),
        requiredParam(params, "field", representation),
        requiredParam(params, "condition", representation),
        Double.parseDouble(requiredParam(params, "value", representation)));
  }

  public static ProvenanceFilter parseProvenanceFilterFromString(String representation) {
    Map<String, String> params = parseOperatorParams(representation, "ProvenanceFilter");
    return new ProvenanceFilter(
        requiredParam(params, "id", representation),
        requiredParam(params, "conditionId", representation),
        Boolean.parseBoolean(requiredParam(params, "keepMatching", representation)));
  }

  public static Duplication parseDuplicationFromString(String representation) {
    Map<String, String> params = parseOperatorParams(representation, "Duplication");
    return new Duplication(
        requiredParam(params, "id", representation),
        Double.parseDouble(requiredParam(params, "probability", representation)));
  }

  public static Noise parseNoiseFromString(String representation) {
    Map<String, String> params = parseOperatorParams(representation, "Noise");
    return new Noise(
        requiredParam(params, "id", representation),
        requiredParam(params, "field", representation),
        Double.parseDouble(requiredParam(params, "probability", representation)),
        optionalFieldSemanticType(params, representation));
  }

  public static RandomReplacement parseRandomReplacementFromString(String representation) {
    Map<String, String> params = parseOperatorParams(representation, "RandomReplacement");
    return new RandomReplacement(
        requiredParam(params, "id", representation),
        requiredParam(params, "field", representation),
        optionalFieldSemanticType(params, representation));
  }

  public static MovingAggregate parseMovingAggregateFromString(String representation) {
    Map<String, String> params = parseOperatorParams(representation, "MovingAggregate");
    return new MovingAggregate(
        requiredParam(params, "id", representation),
        requiredParam(params, "field", representation),
        AggregationFunction.valueOf(requiredParam(params, "aggFunction", representation)),
        Integer.parseInt(requiredParam(params, "windowSize", representation)));
  }

  public static PairwiseSwap parsePairwiseSwapFromString(String representation) {
    Map<String, String> params = parseOperatorParams(representation, "PairwiseSwap");
    return new PairwiseSwap(
        requiredParam(params, "id", representation),
        requiredParam(params, "field", representation));
  }

  public static GroupShuffle parseGroupShuffleFromString(String representation) {
    Map<String, String> params = parseOperatorParams(representation, "GroupShuffle");
    return new GroupShuffle(
        requiredParam(params, "id", representation),
        requiredParam(params, "field", representation));
  }

  public static ProvenancePairwiseSwap parseProvenancePairwiseSwapFromString(String representation) {
    Map<String, String> params = parseOperatorParams(representation, "ProvenancePairwiseSwap");
    return new ProvenancePairwiseSwap(
        requiredParam(params, "id", representation),
        requiredParam(params, "field", representation),
        requiredParam(params, "conditionId", representation));
  }

  public static ProvenanceGroupShuffle parseProvenanceGroupShuffleFromString(String representation) {
    Map<String, String> params = parseOperatorParams(representation, "ProvenanceGroupShuffle");
    return new ProvenanceGroupShuffle(
        requiredParam(params, "id", representation),
        requiredParam(params, "field", representation),
        requiredParam(params, "conditionId", representation));
  }

  public static ConditionalFork parseConditionalForkFromString(String representation) {
    Map<String, String> params = parseOperatorParams(representation, "ConditionalFork");
    return new ConditionalFork(
        requiredParam(params, "id", representation),
        requiredParam(params, "field", representation),
        requiredParam(params, "condition", representation),
        Double.parseDouble(requiredParam(params, "value", representation)));
  }

  public static ProvenanceFork parseProvenanceForkFromString(String representation) {
    Map<String, String> params = parseOperatorParams(representation, "ProvenanceFork");
    return new ProvenanceFork(
        requiredParam(params, "id", representation),
        requiredParam(params, "conditionId", representation));
  }

  public static Merge parseMergeFromString(String representation) {
    return new Merge(requiredParam(parseOperatorParams(representation, "Merge"), "id", representation));
  }

  public static Source parseSourceFromString(String representation) {
    return new Source(requiredParam(parseOperatorParams(representation, "Source"), "id", representation));
  }

  public static Sink parseSinkFromString(String representation) {
    return new Sink(requiredParam(parseOperatorParams(representation, "Sink"), "id", representation));
  }

  private static Map<String, String> parseOperatorParams(String representation, String expectedOperatorName) {
    String prefix = expectedOperatorName + "[";
    if (!representation.startsWith(prefix) || !representation.endsWith("]")) {
      throw new IllegalArgumentException(
          "Expected " + expectedOperatorName + "[...] representation, found: " + representation);
    }

    Map<String, String> params = new HashMap<>();
    String paramsString = representation.substring(prefix.length(), representation.length() - 1);
    if (paramsString.isBlank()) {
      return params;
    }

    for (String param : paramsString.split(",")) {
      String[] keyValue = param.trim().split("=", 2);
      if (keyValue.length != 2) {
        throw new IllegalArgumentException("Malformed parameter '" + param + "' in: " + representation);
      }
      params.put(keyValue[0].trim(), keyValue[1].trim());
    }
    return params;
  }

  private static List<String> splitTopLevel(String text, char separator) {
    List<String> parts = new ArrayList<>();
    int start = 0;
    int depth = 0;
    for (int i = 0; i < text.length(); i++) {
      char c = text.charAt(i);
      if (c == '[' || c == '{' || c == '(') {
        depth++;
      } else if (c == ']' || c == '}' || c == ')') {
        depth--;
      } else if (c == separator && depth == 0) {
        addNonBlankPart(parts, text.substring(start, i));
        start = i + 1;
      }
    }
    addNonBlankPart(parts, text.substring(start));
    return parts;
  }

  private static void addNonBlankPart(List<String> parts, String part) {
    String trimmed = part.trim();
    if (!trimmed.isEmpty()) {
      parts.add(trimmed);
    }
  }

  private static String requiredParam(Map<String, String> params, String name, String representation) {
    String value = params.get(name);
    if (value == null) {
      throw new IllegalArgumentException("Missing parameter '" + name + "' in: " + representation);
    }
    return value;
  }

  private static FieldSemanticType optionalFieldSemanticType(Map<String, String> params, String representation) {
    String value = params.get("fieldType");
    if (value == null) {
      return FieldSemanticType.CONTINUOUS_NUMERIC;
    }
    try {
      return FieldSemanticType.valueOf(value);
    } catch (IllegalArgumentException e) {
      throw new IllegalArgumentException("Unknown fieldType '" + value + "' in: " + representation, e);
    }
  }

}