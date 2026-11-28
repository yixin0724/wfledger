package org.workflowsim.data;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.cloudbus.cloudsim.Log;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.workflowsim.experiment.SimulationReport;
import org.workflowsim.experiment.SimulationRunner;
import org.workflowsim.platform.PlatformProfile;
import org.workflowsim.platform.PlatformProfiles;
import org.workflowsim.utils.Parameters;
import org.workflowsim.utils.ReplicaCatalog;
import org.workflowsim.utils.SimulationConfig;

class FixedEndpointLocalStageInTest {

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
    void localExternalInputIsBoundByTheDeclaredSourceEndpoint() throws Exception {
        for (double sourceMbPerSecond : new double[] {1.0, 10.0}) {
            SimulationReport report = run(sourceMbPerSecond);
            double expectedReadSeconds = 100.0 / Math.min(sourceMbPerSecond, 1000.0);
            assertEquals(
                    expectedReadSeconds,
                    computeJob(report).getExecutionTime() - 1.0,
                    1.0e-6,
                    "SOURCE at " + sourceMbPerSecond + " MB/s");
        }
    }

    @Test
    void aReplicaStillBeingCopiedCannotServeAJobSubmittedAtTheSameInstant() throws Exception {
        for (DataMovementModel model : new DataMovementModel[] {
            DataMovementModel.fixedEndpointNoContention(1000.0, 0.0, 1.0), DataMovementModel.legacyWorkflowsimV1()
        }) {
            Path workflow = directory.resolve("shared-input-" + model.getKind() + ".dax");
            Files.write(
                    workflow,
                    ("<adag version=\"3.3\" count=\"2\">"
                                    + "<job id=\"a\" name=\"a\" runtime=\"1\">"
                                    + "<uses file=\"big\" link=\"input\" size=\"100000000\"/></job>"
                                    + "<job id=\"b\" name=\"b\" runtime=\"1\">"
                                    + "<uses file=\"big\" link=\"input\" size=\"100000000\"/></job></adag>")
                            .getBytes(StandardCharsets.UTF_8));
            SimulationConfig config = SimulationConfig.builder(workflow.toString(), 2)
                    .schedulingAlgorithm(Parameters.SchedulingAlgorithm.FCFS)
                    .fileSystem(ReplicaCatalog.FileSystem.LOCAL)
                    .dataMovementModel(model)
                    .runtimeReferenceMips(1000.0)
                    .randomSeed(7L)
                    .build();
            PlatformProfile platform = PlatformProfiles.homogeneousLocal("same-instant-replica", 2);

            SimulationReport report = new SimulationRunner().run(config, platform);

            double sourceRate = model.getKind() == DataMovementModel.Kind.LEGACY_WORKFLOWSIM_V1 ? 1000.0 : 1.0;
            for (SimulationReport.JobOutcome job : report.getJobs()) {
                if (job.getClassType() == 2) {
                    assertEquals(
                            100.0 / sourceRate + 1.0,
                            job.getExecutionTime(),
                            1.0e-6,
                            model.getKind() + " Job " + job.getJobId()
                                    + " must read from SOURCE, not a copy in flight");
                }
            }
        }
    }

    private SimulationReport run(double sourceMbPerSecond) throws Exception {
        Path workflow = directory.resolve("source-" + sourceMbPerSecond + ".dax");
        Files.write(
                workflow,
                ("<adag version=\"3.3\" count=\"1\"><job id=\"a\" name=\"a\" runtime=\"1\">"
                                + "<uses file=\"big\" link=\"input\" size=\"100000000\"/></job></adag>")
                        .getBytes(StandardCharsets.UTF_8));
        SimulationConfig config = SimulationConfig.builder(workflow.toString(), 1)
                .schedulingAlgorithm(Parameters.SchedulingAlgorithm.FCFS)
                .fileSystem(ReplicaCatalog.FileSystem.LOCAL)
                .dataMovementModel(DataMovementModel.fixedEndpointNoContention(1000.0, 0.0, sourceMbPerSecond))
                .runtimeReferenceMips(1000.0)
                .randomSeed(7L)
                .build();
        PlatformProfile platform = PlatformProfiles.homogeneousLocal("fixed-endpoint-local", 1);
        return new SimulationRunner().run(config, platform);
    }

    private static SimulationReport.JobOutcome computeJob(SimulationReport report) {
        for (SimulationReport.JobOutcome job : report.getJobs()) {
            if (job.getClassType() == 2) {
                return job;
            }
        }
        throw new AssertionError("no compute Job");
    }
}
