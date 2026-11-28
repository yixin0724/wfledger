package org.workflowsim.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.cloudbus.cloudsim.CloudletSchedulerSpaceShared;
import org.junit.jupiter.api.Test;
import org.workflowsim.CondorVM;
import org.workflowsim.Task;
import org.workflowsim.platform.PlatformProfile;
import org.workflowsim.utils.Parameters;
import org.workflowsim.utils.SimulationConfig;

class SharedStorageTopcuogluZeroCommunicationGoldenTest {

    private static final double EPSILON = 1.0e-9;
    private static final long[] P1 = {14, 13, 11, 13, 12, 13, 7, 5, 18, 21};
    private static final int[][] EDGES = {
        {1, 2}, {1, 3}, {1, 4}, {1, 5}, {1, 6}, {2, 8}, {2, 9}, {3, 7}, {4, 8}, {4, 9}, {5, 9}, {6, 8}, {7, 10},
        {8, 10}, {9, 10}
    };
    private static final int[] VM = {1, 1, 0, 2, 3, 3, 2, 3, 1, 1};
    private static final double[] START = {0.21, 7.21, 7.21, 7.21, 7.21, 13.21, 18.21, 19.71, 13.71, 22.71};
    private static final double[] FINISH = {7.21, 13.71, 18.21, 13.71, 13.21, 19.71, 21.71, 22.21, 22.71, 33.21};
    private static final double[] UPWARD = {41.25, 32.5, 24.375, 32.5, 31.875, 24.375, 17.5, 16.25, 24.375, 13.125};

    @Test
    void sharedStorageHeftReproducesTheHandDerivedSchedule() {
        List<Task> tasks = graph();
        SharedStorageHeftPlanningAlgorithm planner =
                new SharedStorageHeftPlanningAlgorithm(context(Parameters.PlanningAlgorithm.SHARED_STORAGE_HEFT));
        planner.setTaskList(tasks);
        planner.setVmList(vms());
        planner.run();

        assertSchedule(planner.getLastPlanTrace());
    }

    @Test
    void sharedStorageCpopReproducesTheHandDerivedCriticalPathAndSchedule() {
        List<Task> tasks = graph();
        SharedStorageCpopPlanningAlgorithm planner =
                new SharedStorageCpopPlanningAlgorithm(context(Parameters.PlanningAlgorithm.SHARED_STORAGE_CPOP));
        planner.setTaskList(tasks);
        planner.setVmList(vms());
        planner.run();

        SharedStorageDagPlanTrace trace = planner.getLastPlanTrace();
        assertEquals(Arrays.asList(1, 2, 9, 10), trace.getCriticalPathTaskIds());
        assertEquals(Integer.valueOf(1), trace.getCriticalProcessorVmId());
        assertEquals(41.25, trace.getTaskPlan(1).getCpopPrioritySeconds(), EPSILON);
        assertEquals(40.625, trace.getTaskPlan(5).getCpopPrioritySeconds(), EPSILON);
        assertEquals(33.125, trace.getTaskPlan(3).getCpopPrioritySeconds(), EPSILON);
        assertSchedule(trace);
    }

    @Test
    void sharedStorageDlsReproducesTheHandDerivedMedianLevelSchedule() {
        SharedStorageDlsPlanningAlgorithm planner =
                new SharedStorageDlsPlanningAlgorithm(context(Parameters.PlanningAlgorithm.SHARED_STORAGE_DLS));
        planner.setTaskList(graph());
        planner.setVmList(vms());
        planner.run();

        SharedStorageDagPlanTrace trace = planner.getLastPlanTrace();
        double[] staticLevel = {33.0, 26.0, 19.5, 26.0, 25.5, 19.5, 14.0, 13.0, 19.5, 10.5};
        int[] order = {1, 2, 5, 3, 4, 6, 8, 9, 7, 10};
        double[] dynamicLevel = {32.79, 18.79, 6.79, 18.79, 18.29, 6.29, -4.21, -6.71, 5.79, -12.21};
        for (int index = 0; index < P1.length; index++) {
            SharedStorageDagPlanTrace.TaskPlan plan = trace.getTaskPlan(index + 1);
            String subject = "task " + (index + 1);
            assertEquals(staticLevel[index], plan.getUpwardRankSeconds(), EPSILON, subject + " static level");
            assertEquals(Integer.valueOf(order[index]), plan.getDlsSelectionOrder(), subject + " order");
            assertEquals(dynamicLevel[index], plan.getDlsDynamicLevelAtSelection(), EPSILON, subject + " level");
        }
        assertWindows(
                trace,
                new int[] {1, 1, 0, 2, 3, 3, 2, 3, 1, 1},
                new double[] {0.21, 7.21, 7.21, 7.21, 7.21, 13.21, 18.21, 19.71, 13.71, 22.71},
                new double[] {7.21, 13.71, 18.21, 13.71, 13.21, 19.71, 21.71, 22.21, 22.71, 33.21},
                33.21);
    }

    @Test
    void sharedStorageEtfReproducesTheHandDerivedEarliestStartSchedule() {
        SharedStorageEtfPlanningAlgorithm planner =
                new SharedStorageEtfPlanningAlgorithm(context(Parameters.PlanningAlgorithm.SHARED_STORAGE_ETF));
        planner.setTaskList(graph());
        planner.setVmList(vms());
        planner.run();

        SharedStorageDagPlanTrace trace = planner.getLastPlanTrace();
        int[] order = {1, 2, 5, 3, 4, 6, 7, 9, 8, 10};
        double[] start = {0.21, 14.21, 14.21, 14.21, 14.21, 19.71, 20.21, 27.21, 27.21, 45.21};
        for (int index = 0; index < P1.length; index++) {
            SharedStorageDagPlanTrace.TaskPlan plan = trace.getTaskPlan(index + 1);
            String subject = "task " + (index + 1);
            assertEquals(UPWARD[index], plan.getUpwardRankSeconds(), EPSILON, subject + " b-level");
            assertEquals(Integer.valueOf(order[index]), plan.getEtfSelectionOrder(), subject + " order");
            assertEquals(start[index], plan.getEtfEarliestStartAtSelection(), EPSILON, subject + " selection start");
        }
        assertWindows(
                trace,
                new int[] {0, 0, 3, 1, 2, 3, 2, 1, 0, 0},
                start,
                new double[] {14.21, 27.21, 19.71, 20.71, 20.21, 26.21, 23.71, 29.71, 45.21, 66.21},
                66.21);
    }

    @Test
    void sharedStoragePeftReproducesTheHandDerivedOptimisticCostSchedule() {
        SharedStoragePeftPlanningAlgorithm planner =
                new SharedStoragePeftPlanningAlgorithm(context(Parameters.PlanningAlgorithm.SHARED_STORAGE_PEFT));
        planner.setTaskList(graph());
        planner.setVmList(vms());
        planner.run();

        SharedStorageDagPlanTrace trace = planner.getLastPlanTrace();
        double[] rankOct = {26.0, 19.5, 14.0, 19.5, 19.5, 13.0, 10.5, 10.5, 10.5, 0.0};
        int[] order = {1, 2, 5, 3, 4, 6, 7, 8, 9, 10};
        double[] score = {33.21, 33.21, 32.21, 33.21, 32.71, 32.71, 32.21, 32.71, 39.21, 39.21};
        for (int index = 0; index < P1.length; index++) {
            SharedStorageDagPlanTrace.TaskPlan plan = trace.getTaskPlan(index + 1);
            String subject = "task " + (index + 1);
            assertEquals(rankOct[index], plan.getPeftRankOctSeconds(), EPSILON, subject + " rank_oct");
            assertEquals(rankOct[index], plan.getPeftOptimisticCostAtSelectedVmSeconds(), EPSILON, subject + " OCT");
            assertEquals(Integer.valueOf(order[index]), plan.getPeftSelectionOrder(), subject + " order");
            assertEquals(score[index], plan.getPeftEftPlusOptimisticCostSeconds(), EPSILON, subject + " OEFT");
        }
        assertWindows(
                trace,
                new int[] {1, 1, 0, 2, 3, 3, 1, 2, 3, 1},
                new double[] {0.21, 7.21, 7.21, 7.21, 7.21, 13.21, 18.21, 19.71, 19.71, 28.71},
                new double[] {7.21, 13.71, 18.21, 13.71, 13.21, 19.71, 21.71, 22.21, 28.71, 39.21},
                39.21);
    }

    private static void assertWindows(
            SharedStorageDagPlanTrace trace, int[] vm, double[] start, double[] finish, double expectedMakespan) {
        double makespan = 0.0;
        for (int index = 0; index < P1.length; index++) {
            SharedStorageDagPlanTrace.TaskPlan plan = trace.getTaskPlan(index + 1);
            String subject = "task " + (index + 1);
            assertEquals(vm[index], plan.getVmId(), subject + " VM");
            assertEquals(start[index], plan.getPlannedStartSeconds(), EPSILON, subject + " start");
            assertEquals(finish[index], plan.getPlannedFinishSeconds(), EPSILON, subject + " finish");
            makespan = Math.max(makespan, plan.getPlannedFinishSeconds());
        }
        assertEquals(expectedMakespan, makespan, EPSILON);
    }

    private static void assertSchedule(SharedStorageDagPlanTrace trace) {
        double makespan = 0.0;
        for (int index = 0; index < P1.length; index++) {
            SharedStorageDagPlanTrace.TaskPlan plan = trace.getTaskPlan(index + 1);
            String subject = "task " + (index + 1);
            assertEquals(UPWARD[index], plan.getUpwardRankSeconds(), EPSILON, subject + " upward rank");
            assertEquals(VM[index], plan.getVmId(), subject + " VM");
            assertEquals(START[index], plan.getPlannedStartSeconds(), EPSILON, subject + " start");
            assertEquals(FINISH[index], plan.getPlannedFinishSeconds(), EPSILON, subject + " finish");
            makespan = Math.max(makespan, plan.getPlannedFinishSeconds());
        }
        assertEquals(33.21, makespan, EPSILON);
    }

    private static List<Task> graph() {
        List<Task> tasks = new ArrayList<Task>();
        for (int index = 0; index < P1.length; index++) {
            tasks.add(new Task(index + 1, P1[index] * 1000L));
        }
        for (int[] edge : EDGES) {
            Task parent = tasks.get(edge[0] - 1);
            Task child = tasks.get(edge[1] - 1);
            parent.addChild(child);
            child.addParent(parent);
        }
        return tasks;
    }

    private static List<CondorVM> vms() {
        List<CondorVM> result = new ArrayList<CondorVM>();
        double[] mips = {1000.0, 2000.0, 2000.0, 2000.0};
        for (int id = 0; id < mips.length; id++) {
            result.add(new CondorVM(id, 0, mips[id], 1, 512, 1000, 10_000, "Xen", new CloudletSchedulerSpaceShared()));
        }
        return result;
    }

    private static PlanningContext context(Parameters.PlanningAlgorithm algorithm) {
        SimulationConfig config = SimulationConfig.builder("topcuoglu.dax", 4)
                .planningAlgorithm(algorithm)
                .schedulingAlgorithm(Parameters.SchedulingAlgorithm.STATIC)
                .build();
        PlatformProfile.Builder builder = PlatformProfile.builder("topcuoglu-zero-communication");
        double[] mips = {1000.0, 2000.0, 2000.0, 2000.0};
        for (int id = 0; id < mips.length; id++) {
            builder.addHost(new PlatformProfile.HostSpec(id, 1, 2000.0, 1024, 1000L, 100_000L))
                    .addVm(new PlatformProfile.VmSpec(
                            id,
                            mips[id],
                            1,
                            512,
                            1000L,
                            10_000L,
                            "Xen",
                            PlatformProfile.CloudletSchedulerMode.SPACE_SHARED))
                    .pinVmToHost(id, id);
        }
        return new PlanningContext(config, builder.build());
    }
}
