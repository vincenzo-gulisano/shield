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

package builders;

import io.github.ericmedvet.jnb.core.Cacheable;
import io.github.ericmedvet.jnb.core.Discoverable;
import io.github.ericmedvet.jnb.core.Param;
import problem.utils.PrivacyMetricChoice;
import usecase.geolife.mobility.GeoLifeMobilityStreamAnonymizationProblem;
import usecase.lcl.flow.LclFlowStreamAnonymizationProblem;

@Discoverable(prefixTemplate = "anonym.problem")
public class Problems {

    private Problems() {
    }

    @Cacheable
    public static LclFlowStreamAnonymizationProblem lclFlowStreamAnonymizationProblem(
            @Param("inputCsvPath") String inputCsvPath,
            @Param(value = "privacyMetric", dS = "LINKAGE_ATTACK_TOP_K_CONTAINMENT") PrivacyMetricChoice privacyMetric,
            @Param(value = "semanticsF1Threshold", dD = 0.05) double semanticsF1Threshold,
            @Param(value = "k", dI = 10) int k,
            @Param(value = "name", iS = "{inputCsvPath}") String name) {

        return new LclFlowStreamAnonymizationProblem(
                inputCsvPath,
                privacyMetric,
                semanticsF1Threshold,
                k);
    }

    @Cacheable
    public static GeoLifeMobilityStreamAnonymizationProblem geoLifeMobilityStreamAnonymizationProblem(
            @Param("inputCsvPath") String inputCsvPath,
            @Param(value = "privacyMetric", dS = "LINKAGE_ATTACK_TOP_K_CONTAINMENT") PrivacyMetricChoice privacyMetric,
            @Param(value = "semanticsF1Threshold", dD = 0.05) double semanticsF1Threshold,
            @Param(value = "k", dI = 10) int k,
            @Param(value = "name", iS = "{inputCsvPath}") String name) {

        return new GeoLifeMobilityStreamAnonymizationProblem(
                inputCsvPath,
                privacyMetric,
                semanticsF1Threshold,
                k);
    }
}
