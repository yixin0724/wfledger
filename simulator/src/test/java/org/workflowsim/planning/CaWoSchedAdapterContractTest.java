package org.workflowsim.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.cloudbus.cloudsim.CloudletSchedulerSpaceShared;
import org.junit.jupiter.api.Test;
import org.workflowsim.CondorVM;
import org.workflowsim.Task;
import org.workflowsim.planning.cawosched.CaWoSchedAdapter;
import org.workflowsim.planning.cawosched.CaWoSchedPlan;
import org.workflowsim.planning.cawosched.CaWoSchedPlanner;
import org.workflowsim.planning.timed.TimedPlan;
import org.workflowsim.platform.PlatformProfile;

class CaWoSchedAdapterContractTest {

    private static final double EPSILON = 1.0e-9;
    private static final List<PlatformProfile.CarbonWindow> FLAT =
            Collections.singletonList(new PlatformProfile.CarbonWindow(0.0, 20.0, 0.0));

    private final Task first = new Task(1, 4L);
    private final Task second = new Task(2, 6L);
    private final Task third = new Task(3, 2L);
    private final Task fourth = new Task(4, 3L);
    private final List<CondorVM> vms = Arrays.asList(vm(3, 2.0), vm(8, 1.0));
    private final PlatformProfile platform = platform();

    CaWoSchedAdapterContractTest() {
        PlanningRegressionFixtures.connect(second, fourth);
        PlanningRegressionFixtures.connect(first, fourth);
    }

    @Test
    void perVmOrderFollowsPlannedStartsWithTaskIdTieBreak() {
        SharedStorageDagPlanTrace trace = trace(plan(3, 3, 5.0), plan(1, 3, 5.0), plan(2, 8, 0.0), plan(4, 3, 9.0));
        List<Task> tasks = Arrays.asList(fourth, third, second, first);

        TimedPlan timed = CaWoSchedAdapter.toTimedPlan(tasks, vms, platform, trace, FLAT, 20.0);

        assertEquals(0, timed.getActivity(1).getOrderOnResource());
        assertEquals(1, timed.getActivity(3).getOrderOnResource());
        assertEquals(2, timed.getActivity(4).getOrderOnResource());
        assertEquals(0, timed.getActivity(2).getOrderOnResource());
        assertEquals(Arrays.asList(1, 2), timed.getActivity(4).getPredecessorActivityIds());
        assertEquals(2.0, timed.getActivity(1).getDurationSeconds(), EPSILON);
        assertEquals(6.0, timed.getActivity(2).getDurationSeconds(), EPSILON);
        assertEquals(1.5, timed.getActivity(4).getDurationSeconds(), EPSILON);
        assertEquals(9.0, timed.getActivity(4).getStartSeconds(), EPSILON);
        assertEquals(1.0, timed.getActivity(1).getIdleWatts(), EPSILON);
        assertEquals(11.0, timed.getActivity(1).getActiveWatts(), EPSILON);
        assertEquals(2.0, timed.getActivity(2).getIdleWatts(), EPSILON);
        assertEquals(22.0, timed.getActivity(2).getActiveWatts(), EPSILON);
        assertEquals(4, timed.getActivity(4).getLogicalTaskId());
    }

    @Test
    void plannerAdapterKeepsTheSameOrderAndPower() {
        SharedStorageDagPlanTrace trace = trace(plan(3, 3, 5.0), plan(1, 3, 5.0), plan(2, 8, 0.0), plan(4, 3, 9.0));
        CaWoSchedPlanner planner = CaWoSchedAdapter.fromSharedStoragePlan(
                Arrays.asList(fourth, third, second, first), vms, platform, trace, FLAT, 20.0);

        CaWoSchedPlan asap = planner.planAsap();

        assertEquals(0.0, asap.getTaskPlan(1).getStartSeconds(), EPSILON);
        assertEquals(2.0, asap.getTaskPlan(3).getStartSeconds(), EPSILON);
        assertEquals(6.0, asap.getTaskPlan(4).getStartSeconds(), EPSILON);
        assertEquals(0.0, asap.getTaskPlan(2).getStartSeconds(), EPSILON);
        assertEquals(7.5, asap.getMakespanSeconds(), EPSILON);
        assertEquals(10.0, asap.getTaskPlan(1).getDynamicWatts(), EPSILON);
        assertEquals(20.0, asap.getTaskPlan(2).getDynamicWatts(), EPSILON);
        assertEquals(3.0 * 20.0 + 10.0 * 4.5 + 20.0 * 6.0, asap.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void anEarlierPlannedStartComesFirstEvenWithALargerTaskId() {
        SharedStorageDagPlanTrace trace = trace(plan(3, 3, 5.0), plan(1, 3, 5.0), plan(2, 3, 0.0), plan(4, 3, 9.0));

        TimedPlan timed = CaWoSchedAdapter.toTimedPlan(
                Arrays.asList(first, second, third, fourth), vms, platform, trace, FLAT, 20.0);

        assertEquals(0, timed.getActivity(2).getOrderOnResource());
        assertEquals(1, timed.getActivity(1).getOrderOnResource());
        assertEquals(2, timed.getActivity(3).getOrderOnResource());
        assertEquals(3, timed.getActivity(4).getOrderOnResource());
    }

    @Test
    void missingInputsTraceEntriesAndUndeclaredVmsFailFast() {
        SharedStorageDagPlanTrace trace = trace(plan(1, 3, 0.0), plan(2, 8, 0.0));
        List<Task> pair = Arrays.asList(new Task(1, 4L), new Task(2, 6L));
        assertAllAdaptersReject(null, vms, platform, trace);
        assertAllAdaptersReject(pair, null, platform, trace);
        assertAllAdaptersReject(pair, vms, null, trace);
        assertAllAdaptersReject(pair, vms, platform, null);
        assertAllAdaptersReject(Arrays.asList(new Task(1, 4L), new Task(5, 6L)), vms, platform, trace);
        assertAllAdaptersReject(pair, vms, platform, trace(plan(1, 3, 0.0), plan(2, 9, 0.0)));
        assertAllAdaptersReject(pair, Collections.singletonList(vm(3, 2.0)), platform, trace);
        assertAllAdaptersReject(
                pair,
                Arrays.asList(vm(3, 2.0), vm(8, 1.0), vm(9, 1.0)),
                platform,
                trace(plan(1, 3, 0.0), plan(2, 9, 0.0)));
    }

    private void assertAllAdaptersReject(
            List<Task> tasks, List<CondorVM> vmList, PlatformProfile profile, SharedStorageDagPlanTrace trace) {
        assertThrows(
                IllegalArgumentException.class,
                () -> CaWoSchedAdapter.fromSharedStoragePlan(tasks, vmList, profile, trace, FLAT, 20.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> CaWoSchedAdapter.toTimedPlan(tasks, vmList, profile, trace, FLAT, 20.0));
    }

    private static SharedStorageDagPlanTrace trace(SharedStorageDagPlanTrace.TaskPlan... plans) {
        Map<Integer, SharedStorageDagPlanTrace.TaskPlan> byId =
                new LinkedHashMap<Integer, SharedStorageDagPlanTrace.TaskPlan>();
        for (SharedStorageDagPlanTrace.TaskPlan plan : plans) {
            byId.put(plan.getTaskId(), plan);
        }
        return new SharedStorageDagPlanTrace("HEFT", 0.0, byId, Collections.<Integer>emptyList(), null);
    }

    private static SharedStorageDagPlanTrace.TaskPlan plan(int taskId, int vmId, double start) {
        return new SharedStorageDagPlanTrace.TaskPlan(
                taskId, vmId, 0.0, null, null, null, null, null, null, null, null, null, null, start, start, 0.0);
    }

    private static CondorVM vm(int id, double mips) {
        return new CondorVM(id, 0, mips, 1, 512, 1L, 10_000L, "Xen", new CloudletSchedulerSpaceShared());
    }

    private static PlatformProfile platform() {
        PlatformProfile.Builder builder = PlatformProfile.builder("cawosched-adapter-contract");
        builder.addHost(new PlatformProfile.HostSpec(0, 1, 2.0, 2048, 10000L, 1000000L));
        builder.addHost(new PlatformProfile.HostSpec(1, 1, 1.0, 2048, 10000L, 1000000L));
        builder.addVm(new PlatformProfile.VmSpec(
                3,
                2.0,
                1,
                512,
                1L,
                10000L,
                "Xen",
                PlatformProfile.CloudletSchedulerMode.SPACE_SHARED,
                null,
                1.0,
                11.0,
                null));
        builder.addVm(new PlatformProfile.VmSpec(
                8,
                1.0,
                1,
                512,
                1L,
                10000L,
                "Xen",
                PlatformProfile.CloudletSchedulerMode.SPACE_SHARED,
                null,
                2.0,
                22.0,
                null));
        builder.pinVmToHost(3, 0);
        builder.pinVmToHost(8, 1);
        return builder.build();
    }
}
