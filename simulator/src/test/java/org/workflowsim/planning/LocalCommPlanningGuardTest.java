package org.workflowsim.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.workflowsim.planning.PlanningRegressionFixtures.EPSILON;
import static org.workflowsim.planning.PlanningRegressionFixtures.config;
import static org.workflowsim.planning.PlanningRegressionFixtures.connect;
import static org.workflowsim.planning.PlanningRegressionFixtures.file;
import static org.workflowsim.planning.PlanningRegressionFixtures.localPlanner;
import static org.workflowsim.planning.PlanningRegressionFixtures.platform;
import static org.workflowsim.planning.PlanningRegressionFixtures.vms;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.cloudbus.cloudsim.CloudletSchedulerSpaceShared;
import org.cloudbus.cloudsim.Vm;
import org.junit.jupiter.api.Test;
import org.workflowsim.CondorVM;
import org.workflowsim.Task;
import org.workflowsim.utils.Parameters.FileType;
import org.workflowsim.utils.Parameters.PlanningAlgorithm;

class LocalCommPlanningGuardTest {

    @Test
    void rejectsAMissingContext() {
        IllegalArgumentException failure =
                assertThrows(IllegalArgumentException.class, () -> new LocalHeftPlanningAlgorithm(null));
        assertTrue(failure.getMessage().startsWith("LOCAL_HEFT"), failure.getMessage());
    }

    @Test
    void rejectsASharedFileSystemContextBeforePlanning() {
        List<CondorVM> machines = vms(1.0, 1, 1.0, 1);
        LocalHeftPlanningAlgorithm planner = new LocalHeftPlanningAlgorithm(new PlanningContext(
                config("shared.dax", PlanningAlgorithm.SHARED_STORAGE_HEFT, null, false), platform(machines)));
        planner.setTaskList(Collections.singletonList(new Task(1, 1L)));
        planner.setVmList(machines);
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, planner::run);
        assertTrue(failure.getMessage().contains("FileSystem.LOCAL"), failure.getMessage());
    }

    @Test
    void rejectsEmptyTaskAndVmListsAndNonCondorVmsWithThePlannerLabel() {
        assertRejected(Collections.<Task>emptyList(), vms(1.0, 1, 1.0, 1), "LOCAL_PEFT requires at least one task");
        assertRejected(
                Collections.singletonList(new Task(1, 1L)),
                Collections.emptyList(),
                "LOCAL_PEFT requires at least one VM");
        Vm plain = new Vm(3, 0, 1.0, 1, 512, 1L, 10_000L, "Xen", new CloudletSchedulerSpaceShared());
        assertRejected(
                Collections.singletonList(new Task(1, 1L)),
                Collections.singletonList(plain),
                "LOCAL_PEFT requires CondorVM instances");
    }

    @Test
    void heftInsertsATaskIntoAGapItExactlyFills() throws Exception {
        Task predecessor = new Task(1, 1L);
        Task delayed = new Task(2, 3L);
        Task filler = new Task(3, 2L);
        connect(predecessor, delayed);
        delayed.addFile(file("external", 2_000_000.0, FileType.INPUT));
        List<CondorVM> single = Collections.singletonList(vms(1.0, 1, 1.0, 1).get(0));
        AbstractLocalCommPlanningAlgorithm planner =
                localPlanner(PlanningAlgorithm.LOCAL_HEFT, Arrays.asList(predecessor, delayed, filler), single);

        planner.run();

        assertEquals(110.1, predecessor.getStaticScheduleStartTime(), EPSILON);
        assertEquals(4.0, planner.upwardRankOf(predecessor), EPSILON);
        assertEquals(3.0, planner.upwardRankOf(delayed), EPSILON);
        assertEquals(2.0, planner.upwardRankOf(filler), EPSILON);
        assertEquals(113.1, delayed.getStaticScheduleStartTime(), EPSILON);
        assertEquals(116.1, planner.plannedFinishOf(delayed).doubleValue(), EPSILON);
        assertEquals(111.1, filler.getStaticScheduleStartTime(), EPSILON);
        assertEquals(113.1, planner.plannedFinishOf(filler).doubleValue(), EPSILON);
    }

    @Test
    void anEarlierInputReadOnTheSameVmLowersTheReplicaAvailabilityInstant() throws Exception {
        Task longParent = new Task(1, 20L);
        Task lateReader = new Task(2, 5L);
        Task earlyReader = new Task(3, 1L);
        Task follower = new Task(4, 1L);
        connect(longParent, lateReader);
        connect(earlyReader, follower);
        for (Task reader : Arrays.asList(lateReader, earlyReader, follower)) {
            reader.setNumberOfPes(2);
            reader.addFile(file("shared-input", 1_000_000.0, FileType.INPUT));
        }
        AbstractLocalCommPlanningAlgorithm planner = localPlanner(
                PlanningAlgorithm.LOCAL_HEFT,
                Arrays.asList(longParent, lateReader, earlyReader, follower),
                vms(1.0, 2, 2.0, 1));

        planner.run();

        assertEquals(8, longParent.getVmId());
        assertEquals(120.1, planner.plannedFinishOf(longParent).doubleValue(), EPSILON);
        assertEquals(121.1, lateReader.getStaticScheduleStartTime(), EPSILON);
        assertEquals(111.1, earlyReader.getStaticScheduleStartTime(), EPSILON);
        assertEquals(3, follower.getVmId());
        assertEquals(
                112.1,
                follower.getStaticScheduleStartTime(),
                EPSILON,
                "the copy read by the early reader is on VM 3 from 111.1, before the follower is ready");
    }

    @Test
    void rerunAfterLengtheningAParentDoesNotReuseReplicasFromThePreviousPlan() throws Exception {
        Task parent = new Task(1, 1L);
        Task reader = new Task(2, 1L);
        connect(parent, reader);
        reader.addFile(file("external", 2_000_000.0, FileType.INPUT));
        List<CondorVM> single = Collections.singletonList(vms(1.0, 1, 1.0, 1).get(0));
        AbstractLocalCommPlanningAlgorithm planner =
                localPlanner(PlanningAlgorithm.LOCAL_HEFT, Arrays.asList(parent, reader), single);
        planner.run();
        assertEquals(113.1, reader.getStaticScheduleStartTime(), EPSILON);

        parent.setCloudletLength(10L);
        planner.run();

        assertEquals(120.1, planner.plannedFinishOf(parent).doubleValue(), EPSILON);
        assertEquals(122.1, reader.getStaticScheduleStartTime(), EPSILON);
    }

    @Test
    void rerunOnFewerVmsForgetsTheRemovedVmInMeanCommunication() throws Exception {
        Task parent = new Task(1, 1L);
        Task child = new Task(2, 1L);
        connect(parent, child);
        parent.addFile(file("edge", 1_000_000.0, FileType.OUTPUT));
        child.addFile(file("edge", 1_000_000.0, FileType.INPUT));
        List<CondorVM> machines = vms(1.0, 1, 1.0, 1);
        AbstractLocalCommPlanningAlgorithm planner =
                localPlanner(PlanningAlgorithm.LOCAL_HEFT, Arrays.asList(parent, child), machines);
        planner.run();
        assertEquals(1.0, planner.meanCommunicationSeconds(parent, child), EPSILON);
        assertEquals(3.0, planner.upwardRankOf(parent), EPSILON);

        planner.setVmList(Collections.singletonList(machines.get(0)));
        planner.run();

        assertEquals(0.0, planner.meanCommunicationSeconds(parent, child), EPSILON);
        assertEquals(2.0, planner.upwardRankOf(parent), EPSILON);
    }

    @Test
    void cpopBreaksEqualEntryPrioritiesByTheLowerTaskId() throws Exception {
        Task lowEntry = new Task(1, 2L);
        Task lowExit = new Task(2, 3L);
        Task highEntry = new Task(3, 2L);
        Task highExit = new Task(4, 3L);
        connect(lowEntry, lowExit);
        connect(highEntry, highExit);
        LocalCpopPlanningAlgorithm planner = (LocalCpopPlanningAlgorithm) localPlanner(
                PlanningAlgorithm.LOCAL_CPOP,
                Arrays.asList(highExit, highEntry, lowExit, lowEntry),
                vms(1.0, 1, 1.0, 1));

        planner.run();

        assertEquals(5.0, planner.priorityOf(lowEntry), EPSILON);
        assertEquals(5.0, planner.priorityOf(highEntry), EPSILON);
        assertEquals(Arrays.asList(1, 2), planner.getCriticalPathTaskIds());
    }

    @Test
    void cpopCriticalPathToleratesAssociativityRoundingAtLargeRanks() throws Exception {
        Task entry = new Task(1, 5_000_000L);
        Task exit = new Task(2, 1L);
        connect(entry, exit);
        entry.addFile(file("edge", 100_000.0, FileType.OUTPUT));
        exit.addFile(file("edge", 100_000.0, FileType.INPUT));
        LocalCpopPlanningAlgorithm planner = (LocalCpopPlanningAlgorithm)
                localPlanner(PlanningAlgorithm.LOCAL_CPOP, Arrays.asList(entry, exit), vms(5.0, 1, 5.0, 1));

        planner.run();

        assertEquals(1_000_000.3, planner.upwardRankOf(entry), 1.0e-6);
        assertTrue(
                1_000_000.0 + 0.1 + 0.2 != 1_000_000.0 + (0.1 + 0.2),
                "the fixture must exercise binary64 non-associativity");
        assertEquals(Arrays.asList(1, 2), planner.getCriticalPathTaskIds());
    }

    @Test
    void peftRejectsAnOptimisticCostQueryForAVmOutsideThePlan() {
        Task task = new Task(1, 1L);
        LocalPeftPlanningAlgorithm planner = (LocalPeftPlanningAlgorithm)
                localPlanner(PlanningAlgorithm.LOCAL_PEFT, Collections.singletonList(task), vms(1.0, 1, 1.0, 1));
        planner.run();
        CondorVM foreign = new CondorVM(99, 0, 1.0, 1, 512, 1L, 10_000L, "Xen", new CloudletSchedulerSpaceShared());

        IllegalStateException failure =
                assertThrows(IllegalStateException.class, () -> planner.optimisticCostOf(task, foreign));
        assertTrue(failure.getMessage().contains("VM 99"), failure.getMessage());
    }

    private static void assertRejected(List<Task> tasks, List<?> machines, String message) {
        LocalPeftPlanningAlgorithm planner =
                (LocalPeftPlanningAlgorithm) localPlanner(PlanningAlgorithm.LOCAL_PEFT, tasks, vms(1.0, 1, 1.0, 1));
        planner.setVmList(machines);
        IllegalArgumentException failure = assertThrows(IllegalArgumentException.class, planner::run);
        assertEquals(message, failure.getMessage());
    }
}
