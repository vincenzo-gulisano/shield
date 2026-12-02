package usecase.lcl.flow;

import java.util.List;
import usecase.common.Tuple;
import usecase.common.provenance.SourceContributorLinkageCondition;

/**
 * Provenance-backed LCL-flow condition used by the contributor-fork experiment.
 *
 * <p>A tuple is marked as a contributor if the provenance-transformed baseline LCL-flow query shows
 * that the tuple contributes to any final semantic output. The condition is keyed by tuple linkage
 * id, so it identifies original input records independently of later anonymization copies.
 */
public final class LclFlowContributorCondition {

    public static final String CONDITION_ID = "c_lcl_flow_contributor";

    private static final SourceContributorLinkageCondition CONDITION =
            new SourceContributorLinkageCondition(CONDITION_ID);

    private LclFlowContributorCondition() {
    }

    public static void initializeFromProvenance(
            List<Tuple> inputTuples,
            LclFlowAllFieldsMainQuery.Settings querySettings) {
        if (inputTuples == null || inputTuples.isEmpty()) {
            throw new IllegalArgumentException("inputTuples cannot be null or empty");
        }
        List<Tuple> provenanceInput = inputTuples.stream().map(Tuple::new).toList();
        LclFlowAllFieldsMainQuery.ProvenanceQueryResult provenance =
                LclFlowAllFieldsMainQuery.processWithProvenance(
                        provenanceInput,
                        "lcl-flow-contributor-condition",
                        querySettings);
        CONDITION.initializeFromProvenanceOutputs(provenance.outputTuples());
    }
}
