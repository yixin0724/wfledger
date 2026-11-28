package org.workflowsim.failure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.workflowsim.utils.DistributionGenerator;

class FailureMonitorRateTest {

    @AfterEach
    void resetFailureState() {
        FailureMonitor.reset();
        FailureParameters.reset();
    }

    @Test
    void uninitializedMonitorRejectsEveryOperation() {
        monitor(FailureParameters.FTCMonitor.MONITOR_VM_JOB);
        FailureMonitor.reset();
        assertThrows(IllegalStateException.class, () -> FailureMonitor.postFailureRecord(record(1, 2, 1, 0, 1)));
        assertThrows(IllegalStateException.class, () -> FailureMonitor.analyzeVmDepth(0, 0));
        assertThrows(IllegalStateException.class, () -> FailureMonitor.analyze(0, 0));
    }

    @Test
    void recordsMustIdentifyNonNegativeWorkflowJobAndVm() {
        monitor(FailureParameters.FTCMonitor.MONITOR_ALL);
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureMonitor.postFailureRecord(new FailureRecord(0, 1, 1, 1, 0, 0, -1)));
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureMonitor.postFailureRecord(new FailureRecord(0, 1, 1, 1, 0, -1, 0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> FailureMonitor.postFailureRecord(new FailureRecord(0, 1, 1, 1, -1, 0, 0)));
        FailureMonitor.postFailureRecord(new FailureRecord(0, 1, 1, 2, 0, 0, 0));
        assertEquals(0.5, FailureMonitor.analyze(0, 0), 0.0);
    }

    @Test
    void allMonitorRateIsTotalFailedOverTotalTasks() {
        monitor(FailureParameters.FTCMonitor.MONITOR_ALL);
        assertEquals(0.0, FailureMonitor.analyze(0, 0), 0.0);
        FailureMonitor.postFailureRecord(record(1, 4, 1, 0, 1));
        FailureMonitor.postFailureRecord(record(2, 4, 2, 3, 2));
        assertEquals(3.0 / 8.0, FailureMonitor.analyze(0, 99), 0.0);
    }

    @Test
    void jobMonitorRateIsGroupedByDepth() {
        monitor(FailureParameters.FTCMonitor.MONITOR_JOB);
        FailureMonitor.postFailureRecord(record(1, 4, 1, 0, 1));
        FailureMonitor.postFailureRecord(record(1, 2, 1, 5, 2));
        FailureMonitor.postFailureRecord(record(2, 5, 2, 0, 3));
        assertEquals(2.0 / 6.0, FailureMonitor.analyze(0, 1), 0.0);
        assertEquals(2.0 / 5.0, FailureMonitor.analyze(0, 2), 0.0);
        assertEquals(0.0, FailureMonitor.analyze(0, 3), 0.0);
    }

    @Test
    void vmMonitorRateIsGroupedByVm() {
        monitor(FailureParameters.FTCMonitor.MONITOR_VM);
        FailureMonitor.postFailureRecord(record(1, 4, 1, 3, 1));
        FailureMonitor.postFailureRecord(record(3, 6, 2, 3, 2));
        FailureMonitor.postFailureRecord(record(1, 9, 1, 4, 3));
        assertEquals(4.0 / 10.0, FailureMonitor.analyze(0, 3), 0.0);
        assertEquals(1.0 / 9.0, FailureMonitor.analyze(0, 4), 0.0);
        assertEquals(0.0, FailureMonitor.analyze(0, 5), 0.0);
    }

    @Test
    void noneMonitorAnalyzesToZeroAndVmJobMonitorRequiresTheCompositeQuery() {
        monitor(FailureParameters.FTCMonitor.MONITOR_NONE);
        FailureMonitor.postFailureRecord(record(1, 1, 1, 0, 1));
        assertEquals(0.0, FailureMonitor.analyze(0, 0), 0.0);
        assertThrows(IllegalStateException.class, () -> FailureMonitor.analyzeVmDepth(0, 1));

        monitor(FailureParameters.FTCMonitor.MONITOR_VM_JOB);
        assertThrows(IllegalStateException.class, () -> FailureMonitor.analyze(0, 0));
    }

    @Test
    void vmDepthQueryRejectsNegativeCoordinatesAndAcceptsZero() {
        monitor(FailureParameters.FTCMonitor.MONITOR_VM_JOB);
        FailureMonitor.postFailureRecord(record(1, 4, 0, 0, 1));
        assertThrows(IllegalArgumentException.class, () -> FailureMonitor.analyzeVmDepth(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> FailureMonitor.analyzeVmDepth(0, -1));
        assertEquals(0.25, FailureMonitor.analyzeVmDepth(0, 0), 0.0);
    }

    @Test
    void vmDepthQueryReturnsZeroWhenTheCoordinateHasRecordsButNoFailures() {
        monitor(FailureParameters.FTCMonitor.MONITOR_VM_JOB);
        FailureMonitor.postFailureRecord(record(0, 3, 1, 2, 1));
        FailureMonitor.postFailureRecord(record(0, 1, 1, 2, 2));
        assertEquals(0.0, FailureMonitor.analyzeVmDepth(2, 1), 0.0);
        FailureMonitor.postFailureRecord(record(1, 4, 1, 2, 3));
        assertEquals(1.0 / 8.0, FailureMonitor.analyzeVmDepth(2, 1), 0.0);
    }

    @Test
    void coordinateWithoutFailuresHasRateZeroEvenWhenItsRecordsCountNoTasks() {
        monitor(FailureParameters.FTCMonitor.MONITOR_VM_JOB);
        FailureMonitor.postFailureRecord(record(0, 0, 1, 2, 1));
        assertEquals(0.0, FailureMonitor.analyzeVmDepth(2, 1), 0.0);
    }

    private static void monitor(FailureParameters.FTCMonitor mode) {
        FailureParameters.init(
                FailureParameters.FTCluteringAlgorithm.FTCLUSTERING_NOOP,
                mode,
                FailureParameters.FTCFailure.FAILURE_NONE,
                (DistributionGenerator[][]) null);
        FailureMonitor.init();
    }

    private static FailureRecord record(int failed, int all, int depth, int vmId, int jobId) {
        return new FailureRecord(0, failed, depth, all, vmId, jobId, 0);
    }
}
