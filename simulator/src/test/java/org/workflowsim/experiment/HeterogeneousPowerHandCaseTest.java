package org.workflowsim.experiment;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.cloudbus.cloudsim.Log;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.workflowsim.data.DataMovementModel;
import org.workflowsim.platform.PlatformProfile;
import org.workflowsim.utils.Parameters.SchedulingAlgorithm;
import org.workflowsim.utils.ReplicaCatalog;
import org.workflowsim.utils.SimulationConfig;
import org.workflowsim.verification.ScheduleInvariants;

class HeterogeneousPowerHandCaseTest {

    @TempDir
    Path directory;

    @BeforeEach
    void quiet() {
        Log.disable();
    }

    @AfterEach
    void restore() {
        Log.enable();
    }

    @Test
    void energyAndIntensityCarbonFollowEachVmsOwnPowerAndIntensity() throws Exception {
        SimulationReport report = run();
        ScheduleInvariants.assertValid(report, "heterogeneous power hand case");

        double start = 0.11 + 0.1;
        double makespan = start + 10.0;
        double busy0 = 0.11 + 10.0;
        double busy1 = 10.0;
        double energy0 = 100.0 * makespan + 300.0 * busy0;
        double energy1 = 50.0 * makespan + 400.0 * busy1;

        assertEquals(makespan, report.getMakespan(), 1.0e-9);
        assertEquals(energy0, report.getEnergyAccounting().getVmEnergyJoules().get(0), 1.0e-6);
        assertEquals(energy1, report.getEnergyAccounting().getVmEnergyJoules().get(1), 1.0e-6);
        assertEquals(energy0 + energy1, report.getEnergyAccounting().getTotalEnergyJoules(), 1.0e-6);
        assertEquals(400.0 + 450.0, report.getEnergyAccounting().getPeakPowerWatts(), 1.0e-9);

        CarbonAccounting carbon = report.getCarbonAccounting();
        assertEquals(energy0 / 3.6e6 * 100.0, carbon.getPerVmCarbonGrams().get(0), 1.0e-12);
        assertEquals(energy1 / 3.6e6 * 400.0, carbon.getPerVmCarbonGrams().get(1), 1.0e-12);
        assertEquals(energy0 / 3.6e6 * 100.0 + energy1 / 3.6e6 * 400.0, carbon.getTotalCarbonGrams(), 1.0e-12);
    }

    private SimulationReport run() throws Exception {
        Path workflow = directory.resolve("two-independent.dax");
        Files.write(
                workflow,
                ("<adag version=\"3.3\" count=\"2\"><job id=\"a\" name=\"a\" runtime=\"10\"/>"
                                + "<job id=\"b\" name=\"b\" runtime=\"20\"/></adag>")
                        .getBytes(StandardCharsets.UTF_8));
        SimulationConfig config = SimulationConfig.builder(workflow.toString(), 2)
                .schedulingAlgorithm(SchedulingAlgorithm.FCFS)
                .fileSystem(ReplicaCatalog.FileSystem.SHARED)
                .dataMovementModel(DataMovementModel.legacyWorkflowsimV1())
                .runtimeReferenceMips(1000.0)
                .randomSeed(1L)
                .build();
        PlatformProfile.Builder builder = PlatformProfile.builder("heterogeneous-power");
        builder.addHost(new PlatformProfile.HostSpec(0, 1, 1000.0, 2048, 10_000L, 1_000_000L));
        builder.addVm(vm(0, 1000.0, 100.0, 400.0, 100.0)).pinVmToHost(0, 0);
        builder.addHost(new PlatformProfile.HostSpec(1, 1, 2000.0, 2048, 10_000L, 1_000_000L));
        builder.addVm(vm(1, 2000.0, 50.0, 450.0, 400.0)).pinVmToHost(1, 1);
        return new SimulationRunner().run(config, builder.build());
    }

    private static PlatformProfile.VmSpec vm(int id, double mips, double idle, double max, double intensity) {
        return new PlatformProfile.VmSpec(
                id,
                mips,
                1,
                512,
                1000L,
                10_000L,
                "Xen",
                PlatformProfile.CloudletSchedulerMode.SPACE_SHARED,
                null,
                idle,
                max,
                intensity);
    }
}
