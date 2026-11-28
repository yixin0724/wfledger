package org.workflowsim.planning.greenheft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.cloudbus.cloudsim.CloudletSchedulerSpaceShared;
import org.junit.jupiter.api.Test;
import org.workflowsim.CondorVM;
import org.workflowsim.Task;
import org.workflowsim.platform.PlatformProfile;

class GreenHeftAdapterTest {

    @Test
    void filtersIncompatibleVmsAndUsesParallelPeDuration() {
        Task task = new Task(1, 100L);
        task.setNumberOfPes(2);
        CondorVM incompatible = vm(0, 1, 1000.0);
        CondorVM compatible = vm(1, 2, 500.0);
        PlatformProfile platform = PlatformProfile.builder("green-pe")
                .addHost(new PlatformProfile.HostSpec(0, 1, 1000.0, 4096, 10000L, 100000L))
                .addHost(new PlatformProfile.HostSpec(1, 2, 500.0, 4096, 10000L, 100000L))
                .addVm(new PlatformProfile.VmSpec(
                        0,
                        1000.0,
                        1,
                        4096,
                        10000L,
                        1000L,
                        "Xen",
                        PlatformProfile.CloudletSchedulerMode.SPACE_SHARED,
                        null,
                        10.0,
                        50.0,
                        null,
                        Collections.emptyList()))
                .addVm(new PlatformProfile.VmSpec(
                        1,
                        500.0,
                        2,
                        4096,
                        10000L,
                        1000L,
                        "Xen",
                        PlatformProfile.CloudletSchedulerMode.SPACE_SHARED,
                        null,
                        10.0,
                        100.0,
                        null,
                        Collections.emptyList()))
                .build();

        GreenHeftTask converted = GreenHeftAdapter.toProblem(
                        Collections.singletonList(task), Arrays.asList(incompatible, compatible), platform, 20.0, 0.1)
                .getTask(1);

        assertFalse(converted.getComputeSecondsByVm().containsKey(0));
        assertEquals(0.2, converted.getComputeSecondsByVm().get(1), 1.0e-9);
        assertEquals(20.0, converted.getEnergyJoulesByVm().get(1), 1.0e-9);
    }

    @Test
    void sharedEnvelopeIncludesInputReadSecondsAndRootsWaitForStageIn() {
        Task task = new Task(1, 1000L);
        org.workflowsim.FileItem input = new org.workflowsim.FileItem("in", 3_000_000.0);
        input.setType(org.workflowsim.utils.Parameters.FileType.INPUT);
        task.addFile(input);
        CondorVM only = vm(0, 1, 1000.0);
        PlatformProfile platform = PlatformProfile.builder("green-envelope")
                .addHost(new PlatformProfile.HostSpec(0, 1, 1000.0, 4096, 10000L, 100000L))
                .addVm(new PlatformProfile.VmSpec(
                        0,
                        1000.0,
                        1,
                        4096,
                        10000L,
                        1000L,
                        "Xen",
                        PlatformProfile.CloudletSchedulerMode.SPACE_SHARED,
                        null,
                        10.0,
                        50.0,
                        null,
                        Collections.emptyList()))
                .build();

        GreenHeftProblem problem = GreenHeftAdapter.toProblem(
                Collections.singletonList(task), Collections.singletonList(only), platform, 20.0, 0.1);
        GreenHeftSchedule schedule = new GreenHeftPlanner().schedule(problem);

        assertEquals(1.15, problem.getTask(1).getComputeSecondsByVm().get(0), 1.0e-12);
        assertEquals(57.5, problem.getTask(1).getEnergyJoulesByVm().get(0), 1.0e-9);
        assertEquals(0.21, problem.getRootReleaseSeconds(), 1.0e-12);
        assertEquals(0.21, schedule.getTaskPlan(1).getStartSeconds(), 1.0e-12);
        assertEquals(1.36, schedule.getMakespanSeconds(), 1.0e-12);
    }

    @Test
    void rootReleaseUsesTheLowestVmIdWhateverTheDeclarationOrder() {
        Task task = new Task(1, 100L);
        CondorVM slow = vm(8, 1, 1.0);
        CondorVM fast = vm(3, 1, 2.0);
        PlatformProfile platform = PlatformProfile.builder("green-bootstrap")
                .addHost(new PlatformProfile.HostSpec(0, 1, 2.0, 4096, 10000L, 100000L))
                .addHost(new PlatformProfile.HostSpec(1, 1, 1.0, 4096, 10000L, 100000L))
                .addVm(powered(3, 2.0, 1))
                .addVm(powered(8, 1.0, 1))
                .build();

        GreenHeftProblem problem = GreenHeftAdapter.toProblem(
                Collections.singletonList(task), Arrays.asList(slow, fast), platform, 20.0, 0.1);

        assertEquals(55.1, problem.getRootReleaseSeconds(), 1.0e-9);
    }

    @Test
    void rejectsMissingInputsInvalidRatesUnpoweredOrUnmappableVms() {
        Task task = new Task(1, 100L);
        List<Task> tasks = Collections.singletonList(task);
        List<CondorVM> vms = Collections.singletonList(vm(0, 1, 1000.0));
        PlatformProfile platform = PlatformProfile.builder("green-validation")
                .addHost(new PlatformProfile.HostSpec(0, 1, 1000.0, 4096, 10000L, 100000L))
                .addVm(powered(0, 1000.0, 1))
                .build();

        assertThrows(IllegalArgumentException.class, () -> GreenHeftAdapter.toProblem(null, vms, platform, 20.0, 0.1));
        assertThrows(
                IllegalArgumentException.class, () -> GreenHeftAdapter.toProblem(tasks, null, platform, 20.0, 0.1));
        assertThrows(
                IllegalArgumentException.class,
                () -> GreenHeftAdapter.toProblem(tasks, Collections.<CondorVM>emptyList(), platform, 20.0, 0.1));
        assertThrows(IllegalArgumentException.class, () -> GreenHeftAdapter.toProblem(tasks, vms, null, 20.0, 0.1));
        assertThrows(IllegalArgumentException.class, () -> GreenHeftAdapter.toProblem(tasks, vms, platform, 0.0, 0.1));
        assertThrows(
                IllegalArgumentException.class,
                () -> GreenHeftAdapter.toProblem(tasks, vms, platform, Double.POSITIVE_INFINITY, 0.1));
        assertThrows(IllegalArgumentException.class, () -> GreenHeftAdapter.toProblem(tasks, vms, platform, 20.0, 0.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> GreenHeftAdapter.toProblem(tasks, vms, platform, 20.0, Double.POSITIVE_INFINITY));
        assertThrows(
                IllegalArgumentException.class,
                () -> GreenHeftAdapter.toProblem(
                        tasks, Collections.singletonList(vm(5, 1, 1000.0)), platform, 20.0, 0.1));
        Task twoPe = new Task(2, 100L);
        twoPe.setNumberOfPes(2);
        assertThrows(
                IllegalArgumentException.class,
                () -> GreenHeftAdapter.toProblem(Collections.singletonList(twoPe), vms, platform, 20.0, 0.1));
        PlatformProfile unpowered = PlatformProfile.builder("green-unpowered")
                .addHost(new PlatformProfile.HostSpec(0, 1, 1000.0, 4096, 10000L, 100000L))
                .addVm(new PlatformProfile.VmSpec(
                        0, 1000.0, 1, 4096, 10000L, 1000L, "Xen", PlatformProfile.CloudletSchedulerMode.SPACE_SHARED))
                .build();
        assertThrows(
                IllegalArgumentException.class, () -> GreenHeftAdapter.toProblem(tasks, vms, unpowered, 20.0, 0.1));
    }

    private static PlatformProfile.VmSpec powered(int id, double mips, int pes) {
        return new PlatformProfile.VmSpec(
                id,
                mips,
                pes,
                4096,
                10000L,
                1000L,
                "Xen",
                PlatformProfile.CloudletSchedulerMode.SPACE_SHARED,
                null,
                10.0,
                50.0,
                null,
                Collections.emptyList());
    }

    private static CondorVM vm(int id, int pes, double mips) {
        return new CondorVM(id, 0, mips, pes, 4096, 10000L, 1000L, "Xen", new CloudletSchedulerSpaceShared());
    }
}
