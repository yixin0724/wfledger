package org.workflowsim.failure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.workflowsim.Task;
import org.workflowsim.utils.DistributionGenerator;
import org.workflowsim.utils.DistributionGenerator.DistributionFamily;

class FailureParametersValidationTest {

    private static final FailureParameters.FTCluteringAlgorithm NOOP =
            FailureParameters.FTCluteringAlgorithm.FTCLUSTERING_NOOP;
    private static final FailureParameters.FTCMonitor NONE = FailureParameters.FTCMonitor.MONITOR_NONE;

    @AfterEach
    void resetFailureState() {
        FailureParameters.reset();
    }

    @Test
    void initRejectsNullConfigurationValues() {
        DistributionGenerator[][] dense = {{generator("v-null")}};
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureParameters.init(null, NONE, FailureParameters.FTCFailure.FAILURE_ALL, dense));
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureParameters.init(NOOP, null, FailureParameters.FTCFailure.FAILURE_ALL, dense));
        assertThrows(IllegalArgumentException.class, () -> FailureParameters.init(NOOP, NONE, null, dense));
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureParameters.init(
                        NOOP, NONE, FailureParameters.FTCFailure.FAILURE_ALL, dense, (DistributionFamily) null));
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureParameters.init(NOOP, NONE, FailureParameters.FTCFailure.FAILURE_ALL, dense, null, 1, 0L));
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureParameters.init(
                        NOOP, NONE, FailureParameters.FTCFailure.FAILURE_VM, keyedRow(0), null, 1, 0L));
        assertEquals(FailureParameters.FTCFailure.FAILURE_NONE, FailureParameters.getFailureGeneratorMode());
    }

    @Test
    void retryBudgetFollowsTheDocumentedDomain() {
        DistributionGenerator[][] dense = {{generator("v-budget")}};
        assertThrows(
                IllegalArgumentException.class, () -> initDense(FailureParameters.FTCFailure.FAILURE_ALL, dense, -2));
        assertThrows(
                IllegalArgumentException.class, () -> initDense(FailureParameters.FTCFailure.FAILURE_ALL, dense, 0));
        assertThrows(
                IllegalArgumentException.class, () -> initDense(FailureParameters.FTCFailure.FAILURE_NONE, null, 1));

        initDense(FailureParameters.FTCFailure.FAILURE_NONE, null, 0);
        assertEquals(0, FailureParameters.getMaxTotalRetryJobs());
        initDense(FailureParameters.FTCFailure.FAILURE_NONE, null, -1);
        assertEquals(-1, FailureParameters.getMaxTotalRetryJobs());
        initDense(FailureParameters.FTCFailure.FAILURE_ALL, dense, -1);
        assertEquals(-1, FailureParameters.getMaxTotalRetryJobs());
        initDense(FailureParameters.FTCFailure.FAILURE_ALL, dense, 1);
        assertEquals(1, FailureParameters.getMaxTotalRetryJobs());
    }

    @Test
    void successfulInitPublishesEveryConfiguredValue() {
        DistributionGenerator[][] dense = {{generator("v-publish")}};
        FailureParameters.init(
                FailureParameters.FTCluteringAlgorithm.FTCLUSTERING_CRCH,
                FailureParameters.FTCMonitor.MONITOR_VM,
                FailureParameters.FTCFailure.FAILURE_ALL,
                dense,
                DistributionFamily.GAMMA,
                7,
                99L);
        assertEquals(
                FailureParameters.FTCluteringAlgorithm.FTCLUSTERING_CRCH, FailureParameters.getFTCluteringAlgorithm());
        assertEquals(FailureParameters.FTCMonitor.MONITOR_VM, FailureParameters.getMonitorMode());
        assertEquals(DistributionFamily.GAMMA, FailureParameters.getFailureDistribution());
        assertEquals(7, FailureParameters.getMaxTotalRetryJobs());
        assertEquals(99L, FailureParameters.getRootSeed());
        assertSame(dense, FailureParameters.getFailureGenerators());

        FailureParameters.init(
                NOOP, NONE, FailureParameters.FTCFailure.FAILURE_ALL, dense, DistributionFamily.LOGNORMAL);
        assertEquals(DistributionFamily.LOGNORMAL, FailureParameters.getFailureDistribution());
        assertEquals(-1, FailureParameters.getMaxTotalRetryJobs());
    }

    @Test
    void disabledModeRejectsAnyDeclaredGeneratorsButAcceptsEmptyLayouts() {
        assertThrows(
                IllegalArgumentException.class,
                () -> initDense(
                        FailureParameters.FTCFailure.FAILURE_NONE,
                        new DistributionGenerator[][] {{generator("v-off")}},
                        0));
        assertThrows(
                IllegalArgumentException.class,
                () -> initKeyed(FailureParameters.FTCFailure.FAILURE_NONE, keyedRow(0), 0));
        initDense(FailureParameters.FTCFailure.FAILURE_NONE, new DistributionGenerator[0][], 0);
        initKeyed(
                FailureParameters.FTCFailure.FAILURE_NONE, Collections.<Integer, DistributionGenerator[]>emptyMap(), 0);
        assertThrows(IllegalStateException.class, () -> FailureParameters.getGenerator(0, 0));
        assertThrows(IllegalStateException.class, () -> FailureParameters.getGeneratorForFailureScope(0, 0));
    }

    @Test
    void enabledModeRequiresExactlyOneNonEmptyLayout() {
        assertThrows(
                IllegalArgumentException.class, () -> initDense(FailureParameters.FTCFailure.FAILURE_ALL, null, 1));
        assertThrows(
                IllegalArgumentException.class,
                () -> initDense(FailureParameters.FTCFailure.FAILURE_ALL, new DistributionGenerator[0][], 1));
        assertThrows(
                IllegalArgumentException.class,
                () -> initKeyed(
                        FailureParameters.FTCFailure.FAILURE_VM,
                        Collections.<Integer, DistributionGenerator[]>emptyMap(),
                        1));
    }

    @Test
    void denseMatrixRejectsEmptyOrNullCellsInAnyRow() {
        DistributionGenerator g = generator("v-dense");
        assertThrows(
                IllegalArgumentException.class,
                () -> initDense(FailureParameters.FTCFailure.FAILURE_VM, new DistributionGenerator[][] {{g}, null}, 1));
        assertThrows(
                IllegalArgumentException.class,
                () -> initDense(FailureParameters.FTCFailure.FAILURE_VM, new DistributionGenerator[][] {{g}, {}}, 1));
        assertThrows(
                IllegalArgumentException.class,
                () -> initDense(
                        FailureParameters.FTCFailure.FAILURE_VM_JOB,
                        new DistributionGenerator[][] {{g, g}, {g, null}},
                        1));
    }

    @Test
    void keyedRowsRequireVmScopeAndValidRows() {
        DistributionGenerator g = generator("v-keyed");
        assertThrows(
                IllegalArgumentException.class,
                () -> initKeyed(FailureParameters.FTCFailure.FAILURE_ALL, keyedRow(0), 1));
        assertThrows(
                IllegalArgumentException.class,
                () -> initKeyed(FailureParameters.FTCFailure.FAILURE_JOB, keyedRow(0), 1));
        initKeyed(FailureParameters.FTCFailure.FAILURE_VM, keyedRow(0), 1);
        initKeyed(FailureParameters.FTCFailure.FAILURE_VM_JOB, keyedRow(0), 1);

        Map<Integer, DistributionGenerator[]> negative = new LinkedHashMap<Integer, DistributionGenerator[]>();
        negative.put(Integer.valueOf(-1), new DistributionGenerator[] {g});
        assertThrows(
                IllegalArgumentException.class, () -> initKeyed(FailureParameters.FTCFailure.FAILURE_VM, negative, 1));

        Map<Integer, DistributionGenerator[]> nullKey = new LinkedHashMap<Integer, DistributionGenerator[]>();
        nullKey.put(null, new DistributionGenerator[] {g});
        assertThrows(
                IllegalArgumentException.class, () -> initKeyed(FailureParameters.FTCFailure.FAILURE_VM, nullKey, 1));

        Map<Integer, DistributionGenerator[]> nullRow = new LinkedHashMap<Integer, DistributionGenerator[]>();
        nullRow.put(Integer.valueOf(0), null);
        assertThrows(
                IllegalArgumentException.class, () -> initKeyed(FailureParameters.FTCFailure.FAILURE_VM, nullRow, 1));

        Map<Integer, DistributionGenerator[]> emptyRow = new LinkedHashMap<Integer, DistributionGenerator[]>();
        emptyRow.put(Integer.valueOf(0), new DistributionGenerator[0]);
        assertThrows(
                IllegalArgumentException.class, () -> initKeyed(FailureParameters.FTCFailure.FAILURE_VM, emptyRow, 1));

        Map<Integer, DistributionGenerator[]> nullCell = new LinkedHashMap<Integer, DistributionGenerator[]>();
        nullCell.put(Integer.valueOf(0), new DistributionGenerator[] {g, null});
        assertThrows(
                IllegalArgumentException.class,
                () -> initKeyed(FailureParameters.FTCFailure.FAILURE_VM_JOB, nullCell, 1));
    }

    @Test
    void denseAccessorsReportDimensionsAndRejectKeyedLayouts() {
        DistributionGenerator[][] dense = {
            {generator("v-d00"), generator("v-d01"), generator("v-d02")}, {generator("v-d10"), generator("v-d11")}
        };
        initDense(FailureParameters.FTCFailure.FAILURE_VM_JOB, dense, 1);
        assertEquals(2, FailureParameters.getFailureGeneratorsMaxFirstIndex());
        assertEquals(3, FailureParameters.getFailureGeneratorsMaxSecondIndex());

        initKeyed(FailureParameters.FTCFailure.FAILURE_VM, keyedRow(4), 1);
        assertThrows(IllegalStateException.class, FailureParameters::getFailureGeneratorsMaxFirstIndex);
        assertThrows(IllegalStateException.class, FailureParameters::getFailureGeneratorsMaxSecondIndex);
        FailureParameters.reset();
        assertThrows(IllegalStateException.class, () -> FailureParameters.getGenerator(0, 0));
        assertThrows(IllegalStateException.class, FailureParameters::getFailureGenerators);
        assertThrows(IllegalStateException.class, FailureParameters::getFailureGeneratorsMaxFirstIndex);
        assertThrows(IllegalStateException.class, FailureParameters::getFailureGeneratorsMaxSecondIndex);
    }

    @Test
    void denseLookupRejectsEveryOutOfRangeCoordinate() {
        DistributionGenerator d00 = generator("v-l00");
        DistributionGenerator d01 = generator("v-l01");
        DistributionGenerator d10 = generator("v-l10");
        initDense(FailureParameters.FTCFailure.FAILURE_VM_JOB, new DistributionGenerator[][] {{d00, d01}, {d10}}, 1);
        assertSame(d01, FailureParameters.getGenerator(0, 1));
        assertSame(d10, FailureParameters.getGenerator(1, 0));
        assertThrows(IllegalStateException.class, () -> FailureParameters.getGenerator(-1, 0));
        assertThrows(IllegalStateException.class, () -> FailureParameters.getGenerator(2, 0));
        assertThrows(IllegalStateException.class, () -> FailureParameters.getGenerator(0, -1));
        assertThrows(IllegalStateException.class, () -> FailureParameters.getGenerator(1, 1));
        IllegalStateException missing =
                assertThrows(IllegalStateException.class, () -> FailureParameters.getGenerator(1, 1));
        assertTrue(missing.getMessage().contains("dense VM-ID matrix"));
    }

    @Test
    void keyedLookupRejectsMissingRowsAndOutOfRangeDepths() {
        DistributionGenerator d0 = generator("v-k0");
        DistributionGenerator d1 = generator("v-k1");
        Map<Integer, DistributionGenerator[]> rows = new LinkedHashMap<Integer, DistributionGenerator[]>();
        rows.put(Integer.valueOf(5), new DistributionGenerator[] {d0, d1});
        initKeyed(FailureParameters.FTCFailure.FAILURE_VM_JOB, rows, 1);
        assertSame(d0, FailureParameters.getGenerator(5, 0));
        assertSame(d1, FailureParameters.getGenerator(5, 1));
        assertThrows(IllegalStateException.class, () -> FailureParameters.getGenerator(4, 0));
        assertThrows(IllegalStateException.class, () -> FailureParameters.getGenerator(5, -1));
        IllegalStateException missing =
                assertThrows(IllegalStateException.class, () -> FailureParameters.getGenerator(5, 2));
        assertTrue(missing.getMessage().contains("VM-ID-keyed rows"));
    }

    @Test
    void failureScopeSelectsTheDocumentedCoordinate() {
        DistributionGenerator d00 = generator("v-s00");
        DistributionGenerator d01 = generator("v-s01");
        DistributionGenerator d10 = generator("v-s10");
        DistributionGenerator d11 = generator("v-s11");
        DistributionGenerator[][] dense = {{d00, d01}, {d10, d11}};
        initDense(FailureParameters.FTCFailure.FAILURE_ALL, dense, 1);
        assertSame(d00, FailureParameters.getGeneratorForFailureScope(1, 1));
        initDense(FailureParameters.FTCFailure.FAILURE_JOB, dense, 1);
        assertSame(d01, FailureParameters.getGeneratorForFailureScope(1, 1));
        initDense(FailureParameters.FTCFailure.FAILURE_VM, dense, 1);
        assertSame(d10, FailureParameters.getGeneratorForFailureScope(1, 1));
        initDense(FailureParameters.FTCFailure.FAILURE_VM_JOB, dense, 1);
        assertSame(d11, FailureParameters.getGeneratorForFailureScope(1, 1));
    }

    @Test
    void runtimeCoverageIsSkippedWhenFailureIsDisabled() {
        FailureParameters.validateRuntimeCoverage(null, null);
        FailureParameters.validateRuntimeCoverage(Collections.singletonList(task(0)), Collections.singletonList(-1));
    }

    @Test
    void runtimeCoverageRejectsMissingInputsAndInvalidTasksOrVmIds() {
        initDense(FailureParameters.FTCFailure.FAILURE_ALL, new DistributionGenerator[][] {{generator("v-c")}}, 1);
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureParameters.validateRuntimeCoverage(null, Collections.singletonList(0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureParameters.validateRuntimeCoverage(Collections.singletonList(task(1)), null));
        assertThrows(
                IllegalStateException.class,
                () -> FailureParameters.validateRuntimeCoverage(
                        Collections.singletonList(task(0)), Collections.singletonList(0)));
        assertThrows(
                IllegalStateException.class,
                () -> FailureParameters.validateRuntimeCoverage(
                        Collections.<Task>singletonList(null), Collections.singletonList(0)));
        assertThrows(
                IllegalStateException.class,
                () -> FailureParameters.validateRuntimeCoverage(
                        Collections.singletonList(task(1)), Collections.singletonList(-1)));
        assertThrows(
                IllegalStateException.class,
                () -> FailureParameters.validateRuntimeCoverage(
                        Collections.singletonList(task(1)), Collections.<Integer>singletonList(null)));
        FailureParameters.validateRuntimeCoverage(Collections.singletonList(task(1)), Collections.singletonList(0));
        FailureParameters.validateRuntimeCoverage(Collections.<Task>emptyList(), Collections.<Integer>emptyList());
    }

    @Test
    void jobScopeCoverageRequiresTasksAndEveryObservedDepth() {
        initDense(
                FailureParameters.FTCFailure.FAILURE_JOB,
                new DistributionGenerator[][] {{generator("v-j0"), generator("v-j1")}},
                1);
        assertThrows(
                IllegalStateException.class,
                () -> FailureParameters.validateRuntimeCoverage(
                        Collections.<Task>emptyList(), Collections.singletonList(0)));
        FailureParameters.validateRuntimeCoverage(Collections.singletonList(task(1)), Collections.<Integer>emptyList());
        IllegalStateException missing = assertThrows(
                IllegalStateException.class,
                () -> FailureParameters.validateRuntimeCoverage(
                        Arrays.asList(task(1), task(2)), Collections.singletonList(0)));
        assertTrue(missing.getMessage().contains("required=[vm=0, depth=2]"));
    }

    @Test
    void vmScopeCoverageRequiresVmIdsAndEveryDeclaredVm() {
        initDense(
                FailureParameters.FTCFailure.FAILURE_VM,
                new DistributionGenerator[][] {{generator("v-m0")}, {generator("v-m1")}},
                1);
        assertThrows(
                IllegalStateException.class,
                () -> FailureParameters.validateRuntimeCoverage(
                        Collections.singletonList(task(1)), Collections.<Integer>emptyList()));
        FailureParameters.validateRuntimeCoverage(Collections.<Task>emptyList(), Arrays.asList(0, 1));
        IllegalStateException missing = assertThrows(
                IllegalStateException.class,
                () -> FailureParameters.validateRuntimeCoverage(
                        Collections.singletonList(task(3)), Arrays.asList(0, 2)));
        assertTrue(missing.getMessage().contains("required=[vm=2, depth=0]"));
    }

    @Test
    void vmJobScopeCoverageRequiresBothVmIdsAndTasks() {
        initDense(
                FailureParameters.FTCFailure.FAILURE_VM_JOB,
                new DistributionGenerator[][] {{generator("v-x00"), generator("v-x01")}},
                1);
        assertThrows(
                IllegalStateException.class,
                () -> FailureParameters.validateRuntimeCoverage(
                        Collections.singletonList(task(1)), Collections.<Integer>emptyList()));
        assertThrows(
                IllegalStateException.class,
                () -> FailureParameters.validateRuntimeCoverage(
                        Collections.<Task>emptyList(), Collections.singletonList(0)));
        FailureParameters.validateRuntimeCoverage(Collections.singletonList(task(1)), Collections.singletonList(0));
    }

    @Test
    void keyedVmScopeCoverageNamesTheUncoveredVm() {
        Map<Integer, DistributionGenerator[]> rows = new LinkedHashMap<Integer, DistributionGenerator[]>();
        rows.put(Integer.valueOf(3), new DistributionGenerator[] {generator("v-k3")});
        initKeyed(FailureParameters.FTCFailure.FAILURE_VM, rows, 1);
        IllegalStateException missing = assertThrows(
                IllegalStateException.class,
                () -> FailureParameters.validateRuntimeCoverage(
                        Collections.singletonList(task(1)), Arrays.asList(3, 4)));
        assertTrue(missing.getMessage().contains("required=[vm=4, depth=0]"));
    }

    private static void initDense(FailureParameters.FTCFailure mode, DistributionGenerator[][] dense, int budget) {
        FailureParameters.init(NOOP, NONE, mode, dense, DistributionFamily.WEIBULL, budget, 0L);
    }

    private static void initKeyed(
            FailureParameters.FTCFailure mode, Map<Integer, DistributionGenerator[]> rows, int budget) {
        FailureParameters.init(NOOP, NONE, mode, rows, DistributionFamily.WEIBULL, budget, 0L);
    }

    private static Map<Integer, DistributionGenerator[]> keyedRow(int vmId) {
        Map<Integer, DistributionGenerator[]> rows = new LinkedHashMap<Integer, DistributionGenerator[]>();
        rows.put(Integer.valueOf(vmId), new DistributionGenerator[] {generator("v-row" + vmId)});
        return rows;
    }

    private static Task task(int depth) {
        Task task = new Task(depth + 100, 1L);
        task.setDepth(depth);
        return task;
    }

    private static DistributionGenerator generator(String stream) {
        return new DistributionGenerator(DistributionFamily.WEIBULL, 10.0, 2.0, stream);
    }
}
