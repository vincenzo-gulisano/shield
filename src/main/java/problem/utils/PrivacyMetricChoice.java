package problem.utils;

// Defines the set of available privacy metrics that can be used in the optimization problem
public enum PrivacyMetricChoice {

    // The k-anonymity metric with cardinality penalty, the privacy score is calculated with the q99 stddev
    K_ANONYMITY_CARDINALITY_Q99,

    // Top-k shortlist linkage attack: true id in the top-k nearest candidates contributes full risk
    LINKAGE_ATTACK_TOP_K_CONTAINMENT
}
