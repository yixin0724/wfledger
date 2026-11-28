package org.workflowsim.failure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.workflowsim.utils.DistributionGenerator.DistributionFamily;
import org.workflowsim.utils.DistributionSpec;

class FailureModelConfigValidationTest {

    @AfterEach
    void resetFailureState() {
        FailureParameters.reset();
    }

    @Test
    void builderRejectsEveryRequiredNullValue() {
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureModelConfig.builder().clusteringAlgorithm(null).build());
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureModelConfig.builder().monitorMode(null).build());
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureModelConfig.builder().generatorMode(null).build());
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureModelConfig.builder().distributionFamily(null).build());
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureModelConfig.builder().generatorSpecs(null).build());
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureModelConfig.builder().generatorSpecsByVmId(null).build());
    }

    @Test
    void disabledModelNormalisesItsBudgetToZeroAndRejectsGeneratorsOrPositiveBudgets() {
        FailureModelConfig legacy = FailureModelConfig.builder().build();
        assertFalse(legacy.isEnabled());
        assertEquals(0, legacy.getMaxTotalRetryJobs());
        assertEquals(
                0, FailureModelConfig.builder().maxTotalRetryJobs(0).build().getMaxTotalRetryJobs());
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureModelConfig.builder().maxTotalRetryJobs(2).build());
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureModelConfig.builder().maxTotalRetryJobs(-2).build());
        assertThrows(IllegalArgumentException.class, () -> FailureModelConfig.builder()
                .generatorSpecs(new DistributionSpec[][] {{spec(DistributionFamily.WEIBULL)}})
                .build());
        assertThrows(IllegalArgumentException.class, () -> FailureModelConfig.builder()
                .generatorSpecsByVmId(rows(0, spec(DistributionFamily.WEIBULL)))
                .build());
    }

    @Test
    void disabledModelAppliesAsFailureNoneWithZeroBudget() {
        FailureModelConfig.builder()
                .monitorMode(FailureParameters.FTCMonitor.MONITOR_ALL)
                .build()
                .applyToFailureParameters(11L);
        assertEquals(FailureParameters.FTCFailure.FAILURE_NONE, FailureParameters.getFailureGeneratorMode());
        assertEquals(FailureParameters.FTCMonitor.MONITOR_ALL, FailureParameters.getMonitorMode());
        assertEquals(0, FailureParameters.getMaxTotalRetryJobs());
        assertEquals(11L, FailureParameters.getRootSeed());
    }

    @Test
    void enabledModelKeepsItsPositiveBudget() {
        FailureModelConfig model = FailureModelConfig.builder()
                .generatorMode(FailureParameters.FTCFailure.FAILURE_ALL)
                .generatorSpecs(new DistributionSpec[][] {{spec(DistributionFamily.WEIBULL)}})
                .maxTotalRetryJobs(4)
                .build();
        assertTrue(model.isEnabled());
        assertEquals(4, model.getMaxTotalRetryJobs());
        assertThrows(IllegalArgumentException.class, () -> FailureModelConfig.builder()
                .generatorMode(FailureParameters.FTCFailure.FAILURE_ALL)
                .generatorSpecs(new DistributionSpec[][] {{spec(DistributionFamily.WEIBULL)}})
                .maxTotalRetryJobs(-1)
                .build());
    }

    @Test
    void denseMatrixRejectsEmptyRowsNullCellsAndFamilyMismatchesInLaterRows() {
        DistributionSpec w = spec(DistributionFamily.WEIBULL);
        assertThrows(IllegalArgumentException.class, () -> dense(new DistributionSpec[][] {{w}, null}));
        assertThrows(IllegalArgumentException.class, () -> dense(new DistributionSpec[][] {{w}, {}}));
        assertThrows(IllegalArgumentException.class, () -> dense(new DistributionSpec[][] {{w, w}, {w, null}}));
        assertThrows(
                IllegalArgumentException.class,
                () -> dense(new DistributionSpec[][] {{w, w}, {w, spec(DistributionFamily.GAMMA)}}));
        assertEquals(2, dense(new DistributionSpec[][] {{w, w}, {w}}).getGeneratorSpecs().length);
    }

    @Test
    void keyedRowsRejectInvalidVmIdsRowsCellsAndFamilies() {
        DistributionSpec w = spec(DistributionFamily.WEIBULL);
        assertThrows(IllegalArgumentException.class, () -> keyed(FailureParameters.FTCFailure.FAILURE_JOB, rows(0, w)));
        assertThrows(IllegalArgumentException.class, () -> keyed(FailureParameters.FTCFailure.FAILURE_VM, rows(-1, w)));
        Map<Integer, DistributionSpec[]> nullKey = new LinkedHashMap<Integer, DistributionSpec[]>();
        nullKey.put(null, new DistributionSpec[] {w});
        assertThrows(IllegalArgumentException.class, () -> keyed(FailureParameters.FTCFailure.FAILURE_VM, nullKey));
        Map<Integer, DistributionSpec[]> nullRow = new LinkedHashMap<Integer, DistributionSpec[]>();
        nullRow.put(Integer.valueOf(0), null);
        assertThrows(IllegalArgumentException.class, () -> keyed(FailureParameters.FTCFailure.FAILURE_VM, nullRow));
        assertThrows(IllegalArgumentException.class, () -> keyed(FailureParameters.FTCFailure.FAILURE_VM, rows(0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> keyed(FailureParameters.FTCFailure.FAILURE_VM_JOB, rows(0, w, null)));
        assertThrows(
                IllegalArgumentException.class,
                () -> keyed(FailureParameters.FTCFailure.FAILURE_VM_JOB, rows(0, w, spec(DistributionFamily.GAMMA))));
        assertThrows(IllegalArgumentException.class, () -> FailureModelConfig.builder()
                .distributionFamily(DistributionFamily.NORMAL)
                .generatorMode(FailureParameters.FTCFailure.FAILURE_VM)
                .generatorSpecsByVmId(rows(0, spec(DistributionFamily.NORMAL)))
                .maxTotalRetryJobs(1)
                .build());
        FailureModelConfig model = keyed(FailureParameters.FTCFailure.FAILURE_VM_JOB, rows(3, w, w));
        assertTrue(model.usesVmIdKeyedGeneratorRows());
        model.applyToFailureParameters(5L);
        assertEquals(FailureParameters.FTCFailure.FAILURE_VM_JOB, FailureParameters.getFailureGeneratorMode());
        FailureParameters.getGenerator(3, 1);
        assertThrows(IllegalStateException.class, () -> FailureParameters.getGenerator(0, 0));
    }

    @Test
    void denseMatrixRejectsNormalInterArrivalsEvenWithAValidBudget() {
        assertThrows(IllegalArgumentException.class, () -> FailureModelConfig.builder()
                .distributionFamily(DistributionFamily.NORMAL)
                .generatorMode(FailureParameters.FTCFailure.FAILURE_ALL)
                .generatorSpecs(new DistributionSpec[][] {{spec(DistributionFamily.NORMAL)}})
                .maxTotalRetryJobs(1)
                .build());
    }

    @Test
    void enabledModelWithNeitherLayoutIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> FailureModelConfig.builder()
                .generatorMode(FailureParameters.FTCFailure.FAILURE_VM)
                .maxTotalRetryJobs(1)
                .build());
    }

    private static FailureModelConfig dense(DistributionSpec[][] matrix) {
        return FailureModelConfig.builder()
                .generatorMode(FailureParameters.FTCFailure.FAILURE_VM_JOB)
                .generatorSpecs(matrix)
                .maxTotalRetryJobs(1)
                .build();
    }

    private static FailureModelConfig keyed(FailureParameters.FTCFailure mode, Map<Integer, DistributionSpec[]> rows) {
        return FailureModelConfig.builder()
                .generatorMode(mode)
                .generatorSpecsByVmId(rows)
                .maxTotalRetryJobs(1)
                .build();
    }

    private static Map<Integer, DistributionSpec[]> rows(int vmId, DistributionSpec... specs) {
        Map<Integer, DistributionSpec[]> rows = new LinkedHashMap<Integer, DistributionSpec[]>();
        rows.put(Integer.valueOf(vmId), specs);
        return rows;
    }

    private static DistributionSpec spec(DistributionFamily family) {
        return DistributionSpec.of(family, 10.0, 2.0);
    }
}
