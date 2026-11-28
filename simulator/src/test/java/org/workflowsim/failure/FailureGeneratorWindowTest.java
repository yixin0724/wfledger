package org.workflowsim.failure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;

import org.cloudbus.cloudsim.Cloudlet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.workflowsim.Job;
import org.workflowsim.Task;
import org.workflowsim.utils.DistributionGenerator;

class FailureGeneratorWindowTest {

    @AfterEach
    void resetFailureState() {
        FailureGenerator.reset();
        FailureMonitor.reset();
        FailureParameters.reset();
    }

    @Test
    void disabledModelReportsNoFailureInstantAndNoFailureStatus() throws Exception {
        Task task = task(1, 1, 0.0, 10.0);
        assertTrue(Double.isNaN(FailureGenerator.failureInstant(task, 0, 0.0, 10.0)));
        assertFalse(FailureGenerator.checkFailureStatus(task, 0));
    }

    @Test
    void enabledModelReportsFailureStatusForAnArrivalInsideTheTaskWindow() throws Exception {
        ScriptedGenerator generator = enableAll(2.0);
        assertTrue(FailureGenerator.checkFailureStatus(task(1, 1, 1.0, 3.0), 0));
        assertEquals(1, generator.getConsumedSampleCount());
    }

    @Test
    void rejectsNonFiniteOrReversedObservationWindows() {
        enableAll(2.0);
        Task task = task(1, 1, 0.0, 1.0);
        assertThrows(IllegalStateException.class, () -> FailureGenerator.failureInstant(task, 0, Double.NaN, 1.0));
        assertThrows(
                IllegalStateException.class,
                () -> FailureGenerator.failureInstant(task, 0, 0.0, Double.POSITIVE_INFINITY));
        assertThrows(IllegalStateException.class, () -> FailureGenerator.failureInstant(task, 0, 2.0, 1.0));
    }

    @Test
    void emptyWindowIsLegalAndConsumesOnlyArrivalsBeforeItsStart() throws Exception {
        ScriptedGenerator generator = enableAll(2.0, 1.0, 2.0);
        assertTrue(Double.isNaN(FailureGenerator.failureInstant(task(1, 1, 3.0, 3.0), 0, 3.0, 3.0)));
        assertEquals(1, generator.getConsumedSampleCount());
    }

    @Test
    void arrivalExactlyAtTheWindowStartIsTheFailureInstant() throws Exception {
        ScriptedGenerator generator = enableAll(2.0, 3.0, 5.0);
        assertEquals(5.0, FailureGenerator.failureInstant(task(1, 1, 5.0, 6.0), 0, 5.0, 6.0), 0.0);
        assertEquals(2, generator.getConsumedSampleCount());
    }

    @Test
    void arrivalExactlyAtTheWindowFinishIsNotAFailureAndStaysUnconsumed() throws Exception {
        ScriptedGenerator generator = enableAll(2.0, 3.0);
        assertTrue(Double.isNaN(FailureGenerator.failureInstant(task(1, 1, 4.0, 5.0), 0, 4.0, 5.0)));
        assertEquals(1, generator.getConsumedSampleCount());
        assertEquals(5.0, FailureGenerator.failureInstant(task(2, 1, 5.0, 6.0), 0, 5.0, 6.0), 0.0);
        assertEquals(2, generator.getConsumedSampleCount());
    }

    @Test
    void coveredCacheIsNotExtendedWhenTheLastArrivalEqualsTheStart() throws Exception {
        ScriptedGenerator generator = enableAll(2.0, 3.0);
        assertEquals(5.0, FailureGenerator.failureInstant(task(1, 1, 5.0, 6.0), 0, 5.0, 6.0), 0.0);
        assertEquals(2, generator.getSamples().length);
        assertEquals(0, generator.extensions);
    }

    @Test
    void cacheIsExtendedWhenEveryArrivalPrecedesTheStart() throws Exception {
        ScriptedGenerator generator = enableAll(2.0, 3.0);
        generator.extension = new double[] {4.0};
        assertEquals(9.0, FailureGenerator.failureInstant(task(1, 1, 7.0, 10.0), 0, 7.0, 10.0), 0.0);
        assertEquals(3, generator.getConsumedSampleCount());
        assertEquals(1, generator.extensions);
    }

    @Test
    void cacheIsExtendedWhenEveryArrivalIsAlreadyConsumed() throws Exception {
        ScriptedGenerator generator = enableAll(2.0, 3.0);
        generator.extension = new double[] {4.0};
        assertEquals(5.0, FailureGenerator.failureInstant(task(1, 1, 4.0, 6.0), 0, 4.0, 6.0), 0.0);
        assertEquals(2, generator.getConsumedSampleCount());
        assertTrue(Double.isNaN(FailureGenerator.failureInstant(task(2, 1, 5.0, 6.0), 0, 5.0, 6.0)));
        assertEquals(1, generator.extensions);
        assertEquals(2, generator.getConsumedSampleCount());
    }

    @Test
    void extensionLimitFailsExplicitlyAtItsFiftiethExtension() throws Exception {
        ScriptedGenerator generator = enableAll(1.0);
        generator.extension = new double[] {1.0};
        assertTrue(Double.isNaN(FailureGenerator.failureInstant(task(1, 1, 50.0, 50.0), 0, 50.0, 50.0)));
        assertEquals(49, generator.extensions);

        FailureGenerator.reset();
        ScriptedGenerator limited = enableAll(1.0);
        limited.extension = new double[] {1.0};
        Exception exception = assertThrows(
                Exception.class, () -> FailureGenerator.failureInstant(task(2, 1, 51.0, 51.0), 0, 51.0, 51.0));
        assertTrue(exception.getMessage().contains("extension limit 50"));
        assertEquals(50, limited.extensions);
    }

    @Test
    void initAndResetStartAFreshExtensionBudget() throws Exception {
        ScriptedGenerator generator = enableAll(1.0);
        generator.extension = new double[] {1.0};
        FailureGenerator.failureInstant(task(1, 1, 40.0, 40.0), 0, 40.0, 40.0);
        FailureGenerator.reset();
        FailureGenerator.failureInstant(task(2, 1, 80.0, 80.0), 0, 80.0, 80.0);
        FailureGenerator.init();
        FailureGenerator.failureInstant(task(3, 1, 120.0, 120.0), 0, 120.0, 120.0);
        assertEquals(119, generator.extensions);
    }

    @Test
    void disabledGenerateMarksEveryTaskAndTheJobSuccessful() throws Exception {
        Task first = task(1, 1, 0.0, 1.0);
        Task second = task(2, 1, 0.0, 1.0);
        first.setCloudletStatus(Cloudlet.FAILED);
        second.setCloudletStatus(Cloudlet.FAILED);
        Job job = job(10, 0, first, second);
        job.setCloudletStatus(Cloudlet.FAILED);
        assertFalse(FailureGenerator.generate(job));
        assertEquals(Cloudlet.SUCCESS, first.getCloudletStatus());
        assertEquals(Cloudlet.SUCCESS, second.getCloudletStatus());
        assertEquals(Cloudlet.SUCCESS, job.getCloudletStatus());
    }

    @Test
    void generateMarksOnlyTheTaskWhoseWindowHoldsAnArrivalAndRecordsOneFailurePerFailedTask() throws Exception {
        enableAll(5.0);
        Task safe = task(1, 1, 0.0, 2.0);
        Task hit = task(2, 1, 4.0, 6.0);
        Job job = job(10, 0, safe, hit);
        assertTrue(FailureGenerator.generate(job));
        assertEquals(Cloudlet.SUCCESS, safe.getCloudletStatus());
        assertEquals(Cloudlet.FAILED, hit.getCloudletStatus());
        assertEquals(Cloudlet.FAILED, job.getCloudletStatus());
        assertEquals(2, FailureMonitor.recordList.size());
        assertEquals(0.5, FailureMonitor.analyze(0, 0), 0.0);
    }

    @Test
    void generateMarksTheJobSuccessfulWhenNoTaskWindowHoldsAnArrival() throws Exception {
        enableAll(5.0);
        Task task = task(1, 1, 0.0, 2.0);
        task.setCloudletStatus(Cloudlet.FAILED);
        Job job = job(10, 0, task);
        job.setCloudletStatus(Cloudlet.FAILED);
        assertFalse(FailureGenerator.generate(job));
        assertEquals(Cloudlet.SUCCESS, task.getCloudletStatus());
        assertEquals(Cloudlet.SUCCESS, job.getCloudletStatus());
        assertEquals(1, FailureMonitor.recordList.size());
        assertEquals(0.0, FailureMonitor.analyze(0, 0), 0.0);
    }

    @Test
    void submittedOutcomeFailsEveryTaskOfAJobCarryingAFailureInstant() throws Exception {
        enableAll(5.0);
        Task first = task(1, 1, 0.0, 6.0);
        Task second = task(2, 1, 0.0, 6.0);
        Job job = job(10, 0, first, second);
        job.setFailureInstantSeconds(5.0);
        assertTrue(FailureGenerator.applySubmittedOutcome(job));
        assertEquals(Cloudlet.FAILED, first.getCloudletStatus());
        assertEquals(Cloudlet.FAILED, second.getCloudletStatus());
        assertEquals(Cloudlet.FAILED, job.getCloudletStatus());
        assertEquals(2, FailureMonitor.recordList.size());
        assertEquals(1.0, FailureMonitor.analyze(0, 0), 0.0);
    }

    @Test
    void submittedOutcomeWithoutFailureInstantSucceedsAndRecordsZeroFailures() throws Exception {
        enableAll(5.0);
        Task task = task(1, 1, 0.0, 2.0);
        task.setCloudletStatus(Cloudlet.FAILED);
        Job job = job(10, 0, task);
        job.setCloudletStatus(Cloudlet.FAILED);
        assertFalse(FailureGenerator.applySubmittedOutcome(job));
        assertEquals(Cloudlet.SUCCESS, task.getCloudletStatus());
        assertEquals(Cloudlet.SUCCESS, job.getCloudletStatus());
        assertEquals(1, FailureMonitor.recordList.size());
        assertEquals(0, FailureMonitor.recordList.get(0).failedTasksNum);
    }

    @Test
    void disabledModelRejectsAFailureInstantAndPostsNoRecordForASuccess() throws Exception {
        Job failed = job(10, 0, task(1, 1, 0.0, 2.0));
        failed.setFailureInstantSeconds(1.0);
        assertThrows(IllegalStateException.class, () -> FailureGenerator.applySubmittedOutcome(failed));

        Task task = task(2, 1, 0.0, 2.0);
        Job job = job(11, 0, task);
        assertFalse(FailureGenerator.applySubmittedOutcome(job));
        assertEquals(Cloudlet.SUCCESS, task.getCloudletStatus());
        assertEquals(Cloudlet.SUCCESS, job.getCloudletStatus());
    }

    private static ScriptedGenerator enableAll(double... interArrivals) {
        ScriptedGenerator generator = new ScriptedGenerator(interArrivals);
        FailureParameters.init(
                FailureParameters.FTCluteringAlgorithm.FTCLUSTERING_NOOP,
                FailureParameters.FTCMonitor.MONITOR_ALL,
                FailureParameters.FTCFailure.FAILURE_ALL,
                new DistributionGenerator[][] {{generator}});
        FailureMonitor.init();
        FailureGenerator.init();
        return generator;
    }

    private static Task task(int id, int depth, double start, double finish) {
        Task task = new Task(id, 1L);
        task.setDepth(depth);
        task.setExecStartTime(start);
        task.setTaskFinishTime(finish);
        return task;
    }

    private static Job job(int id, int vmId, Task... tasks) {
        Job job = new Job(id, 1L);
        job.setUserId(0);
        job.setVmId(vmId);
        job.addTaskList(Arrays.asList(tasks));
        return job;
    }

    private static final class ScriptedGenerator extends DistributionGenerator {

        private double[] extension = new double[0];

        private int extensions;

        private ScriptedGenerator(double... values) {
            super(DistributionFamily.WEIBULL, 1.0, 1.0, "failure-generator-window-test");
            this.samples = values.clone();
            updateCumulativeSamples();
            this.cursor = 0;
        }

        @Override
        public void extendSamples() {
            if (extension.length == 0) {
                throw new IllegalStateException("Scripted generator has no extension values");
            }
            extensions++;
            samples = concat(samples, extension.clone());
            updateCumulativeSamples();
        }
    }
}
