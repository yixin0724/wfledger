package org.workflowsim.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.cloudbus.cloudsim.CloudletSchedulerSpaceShared;
import org.cloudbus.cloudsim.Vm;
import org.junit.jupiter.api.Test;
import org.workflowsim.CondorVM;
import org.workflowsim.Task;
import org.workflowsim.data.DataMovementModel;
import org.workflowsim.platform.PlatformProfile;
import org.workflowsim.utils.Parameters;
import org.workflowsim.utils.ReplicaCatalog;
import org.workflowsim.utils.SimulationConfig;

class SharedStorageDagPlannerGuardTest {

    private static final double EPSILON = 1.0e-12;

    @Test
    void rejectsMissingContextOrStrategy() {
        List<Task> tasks = Collections.singletonList(new Task(1, 1000));
        List<CondorVM> vms = Collections.singletonList(vm(0, 1000.0, 1));
        assertThrows(
                IllegalArgumentException.class,
                () -> SharedStorageDagPlanner.plan(tasks, vms, null, SharedStorageDagPlanner.Strategy.HEFT));
        assertThrows(IllegalArgumentException.class, () -> SharedStorageDagPlanner.plan(tasks, vms, context(), null));
    }

    @Test
    void rejectsANonSharedFileSystemBeforePlanning() {
        SimulationConfig config = SimulationConfig.builder("workflow.dax", 1)
                .planningAlgorithm(Parameters.PlanningAlgorithm.LOCAL_HEFT)
                .schedulingAlgorithm(Parameters.SchedulingAlgorithm.STATIC)
                .fileSystem(ReplicaCatalog.FileSystem.LOCAL)
                .dataMovementModel(DataMovementModel.preExecutionTransferDelayV1())
                .build();
        PlanningContext local = new PlanningContext(config, platform(1000.0, 1000.0));
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> SharedStorageDagPlanner.plan(
                        Collections.singletonList(new Task(1, 1000)),
                        Collections.singletonList(vm(0, 1000.0, 1)),
                        local,
                        SharedStorageDagPlanner.Strategy.HEFT));
        assertTrue(failure.getMessage().contains("FileSystem.SHARED"), failure.getMessage());
    }

    @Test
    void rejectsEmptyTaskAndVmListsAndNonCondorVms() {
        List<CondorVM> vms = Collections.singletonList(vm(0, 1000.0, 1));
        List<Task> tasks = Collections.singletonList(new Task(1, 1000));
        assertRejected(null, vms, "requires at least one task");
        assertRejected(Collections.<Task>emptyList(), vms, "requires at least one task");
        assertRejected(tasks, null, "requires at least one VM");
        assertRejected(tasks, Collections.emptyList(), "requires at least one VM");
        Vm plain = new Vm(0, 0, 1000.0, 1, 512, 1000L, 10_000L, "Xen", new CloudletSchedulerSpaceShared());
        assertRejected(tasks, Collections.singletonList(plain), "requires CondorVM instances");
    }

    @Test
    void rejectsZeroNanAndInfiniteVmMips() {
        List<Task> tasks = Collections.singletonList(new Task(1, 1000));
        for (double mips : new double[] {0.0, Double.NaN, Double.POSITIVE_INFINITY}) {
            assertRejected(tasks, Collections.singletonList(vm(0, mips, 1)), "finite positive VM MIPS");
        }
    }

    @Test
    void cpopPinsTheWholeCriticalPathEvenWhenAFasterVmCouldRunAPathTask() {
        Task wide = new Task(1, 1000);
        wide.setNumberOfPes(2);
        Task narrow = new Task(2, 1000);
        connect(wide, narrow);

        SharedStorageDagPlanTrace trace = SharedStorageDagPlanner.plan(
                Arrays.asList(wide, narrow),
                Arrays.asList(vm(0, 1000.0, 2), vm(1, 2000.0, 1)),
                context(),
                SharedStorageDagPlanner.Strategy.CPOP);

        assertEquals(Arrays.asList(1, 2), trace.getCriticalPathTaskIds());
        assertEquals(Integer.valueOf(0), trace.getCriticalProcessorVmId());
        assertEquals(1.75, trace.getTaskPlan(1).getCpopPrioritySeconds(), EPSILON);
        assertEquals(1.75, trace.getTaskPlan(2).getCpopPrioritySeconds(), EPSILON);
        assertEquals(0, trace.getTaskPlan(2).getVmId());
        assertEquals(1.21, trace.getTaskPlan(2).getPlannedStartSeconds(), EPSILON);
        assertEquals(2.21, trace.getTaskPlan(2).getPlannedFinishSeconds(), EPSILON);
    }

    @Test
    void cpopCriticalPathBreaksEqualChildRanksByTaskIdNotChildInsertionOrder() {
        Task entry = new Task(1, 1000);
        Task lowerId = new Task(2, 1000);
        Task higherId = new Task(3, 1000);
        connect(entry, higherId);
        connect(entry, lowerId);

        SharedStorageDagPlanTrace trace = SharedStorageDagPlanner.plan(
                Arrays.asList(entry, lowerId, higherId),
                Collections.singletonList(vm(0, 1000.0, 1)),
                context(),
                SharedStorageDagPlanner.Strategy.CPOP);

        assertEquals(Arrays.asList(1, 2), trace.getCriticalPathTaskIds());
    }

    @Test
    void cpopCriticalPathIsOneEdgeConnectedEntryToExitChainOfMaximalPriority() {
        Task entry = new Task(1, 1000);
        Task shortcut = new Task(2, 1000);
        Task longExit = new Task(3, 2000);
        Task relay = new Task(4, 1000);
        connect(entry, shortcut);
        connect(entry, longExit);
        connect(entry, relay);
        connect(relay, shortcut);

        SharedStorageDagPlanTrace trace = SharedStorageDagPlanner.plan(
                Arrays.asList(entry, shortcut, longExit, relay),
                Collections.singletonList(vm(0, 1000.0, 1)),
                context(),
                SharedStorageDagPlanner.Strategy.CPOP);

        for (int taskId = 1; taskId <= 4; taskId++) {
            assertEquals(3.0, trace.getTaskPlan(taskId).getCpopPrioritySeconds(), EPSILON, "task " + taskId);
        }
        assertEquals(1.0, trace.getTaskPlan(2).getUpwardRankSeconds(), EPSILON);
        assertEquals(2.0, trace.getTaskPlan(3).getUpwardRankSeconds(), EPSILON);
        assertEquals(2.0, trace.getTaskPlan(4).getUpwardRankSeconds(), EPSILON);
        List<Integer> path = trace.getCriticalPathTaskIds();
        assertEquals(Integer.valueOf(1), path.get(0));
        List<Task> byId = Arrays.asList(entry, shortcut, longExit, relay);
        for (int index = 1; index < path.size(); index++) {
            Task parent = byId.get(path.get(index - 1) - 1);
            Task child = byId.get(path.get(index) - 1);
            assertTrue(parent.getChildList().contains(child), "critical path follows a DAG edge");
            assertEquals(
                    trace.getTaskPlan(parent.getCloudletId()).getUpwardRankSeconds(),
                    parent.getCloudletLength() / 1000.0
                            + trace.getTaskPlan(child.getCloudletId()).getUpwardRankSeconds(),
                    EPSILON,
                    "critical edge satisfies r_u(parent) = w(parent) + r_u(child)");
        }
        assertTrue(byId.get(path.get(path.size() - 1) - 1).getChildList().isEmpty(), "critical path ends at an exit");
    }

    @Test
    void dlsRejectsATaskWithoutAnyCompatibleVm() {
        Task wide = new Task(1, 1000);
        wide.setNumberOfPes(3);
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> SharedStorageDagPlanner.plan(
                        Collections.singletonList(wide),
                        Arrays.asList(vm(0, 1000.0, 2), vm(1, 2000.0, 1)),
                        context(),
                        SharedStorageDagPlanner.Strategy.DLS));
        assertTrue(failure.getMessage().contains("no compatible VM"), failure.getMessage());
    }

    @Test
    void dlsSeesTheReservationOfThePreviouslySelectedIdenticalTask() {
        SharedStorageDagPlanTrace trace = SharedStorageDagPlanner.plan(
                Arrays.asList(new Task(1, 1000), new Task(2, 1000)),
                Collections.singletonList(vm(0, 1000.0, 1)),
                context(),
                SharedStorageDagPlanner.Strategy.DLS);

        assertEquals(0.79, trace.getTaskPlan(1).getDlsDynamicLevelAtSelection(), EPSILON);
        assertEquals(-0.21, trace.getTaskPlan(2).getDlsDynamicLevelAtSelection(), EPSILON);
        assertEquals(0.21, trace.getTaskPlan(1).getPlannedStartSeconds(), EPSILON);
        assertEquals(1.21, trace.getTaskPlan(2).getPlannedStartSeconds(), EPSILON);
        assertEquals(2.21, trace.getTaskPlan(2).getPlannedFinishSeconds(), EPSILON);
    }

    @Test
    void etfSeesTheReservationOfThePreviouslySelectedIdenticalTask() {
        SharedStorageDagPlanTrace trace = SharedStorageDagPlanner.plan(
                Arrays.asList(new Task(1, 1000), new Task(2, 1000)),
                Collections.singletonList(vm(0, 1000.0, 1)),
                context(),
                SharedStorageDagPlanner.Strategy.ETF);

        assertEquals(0.21, trace.getTaskPlan(1).getEtfEarliestStartAtSelection(), EPSILON);
        assertEquals(1.21, trace.getTaskPlan(2).getEtfEarliestStartAtSelection(), EPSILON);
        assertEquals(1.21, trace.getTaskPlan(2).getPlannedStartSeconds(), EPSILON);
        assertEquals(2.21, trace.getTaskPlan(2).getPlannedFinishSeconds(), EPSILON);
    }

    private static void assertRejected(List<Task> tasks, List<?> vms, String fragment) {
        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> SharedStorageDagPlanner.plan(tasks, vms, context(), SharedStorageDagPlanner.Strategy.HEFT));
        assertTrue(failure.getMessage().contains(fragment), failure.getMessage());
        assertTrue(failure.getMessage().startsWith("HEFT"), failure.getMessage());
    }

    private static void connect(Task parent, Task child) {
        parent.addChild(child);
        child.addParent(parent);
    }

    private static CondorVM vm(int id, double mips, int pes) {
        return new CondorVM(id, 0, mips, pes, 512, 1000, 10_000, "Xen", new CloudletSchedulerSpaceShared());
    }

    private static PlanningContext context() {
        SimulationConfig config = SimulationConfig.builder("workflow.dax", 2)
                .planningAlgorithm(Parameters.PlanningAlgorithm.SHARED_STORAGE_HEFT)
                .schedulingAlgorithm(Parameters.SchedulingAlgorithm.STATIC)
                .build();
        return new PlanningContext(config, platform(1000.0, 2000.0));
    }

    private static PlatformProfile platform(double firstMips, double secondMips) {
        List<double[]> specs = new ArrayList<double[]>();
        specs.add(new double[] {firstMips, 2});
        specs.add(new double[] {secondMips, 1});
        PlatformProfile.Builder builder = PlatformProfile.builder("shared-storage-guard-unit");
        for (int id = 0; id < specs.size(); id++) {
            int pes = (int) specs.get(id)[1];
            builder.addHost(new PlatformProfile.HostSpec(id, pes, 2000.0, 1024, 1000L, 100_000L))
                    .addVm(new PlatformProfile.VmSpec(
                            id,
                            specs.get(id)[0],
                            pes,
                            512,
                            1000L,
                            10_000L,
                            "Xen",
                            PlatformProfile.CloudletSchedulerMode.SPACE_SHARED))
                    .pinVmToHost(id, id);
        }
        return builder.storage(new PlatformProfile.StorageSpec(1_000_000L, 20)).build();
    }
}
