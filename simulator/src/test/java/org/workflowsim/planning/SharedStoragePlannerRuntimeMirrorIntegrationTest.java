package org.workflowsim.planning;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import org.cloudbus.cloudsim.Log;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.workflowsim.Task;
import org.workflowsim.data.DataMovementModel;
import org.workflowsim.experiment.SimulationReport;
import org.workflowsim.experiment.SimulationRunner;
import org.workflowsim.platform.PlatformProfile;
import org.workflowsim.utils.Parameters.PlanningAlgorithm;
import org.workflowsim.utils.Parameters.SchedulingAlgorithm;
import org.workflowsim.utils.ReplicaCatalog;
import org.workflowsim.utils.SimulationConfig;

class SharedStoragePlannerRuntimeMirrorIntegrationTest {

    private static final double ZERO_TOLERANCE = 0.0;

    private boolean logWasDisabled;

    @TempDir
    Path tempDir;

    @BeforeEach
    void disableSimulationLog() {
        logWasDisabled = Log.isDisabled();
        Log.disable();
    }

    @AfterEach
    void restoreSimulationLog() {
        Log.setDisabled(logWasDisabled);
    }

    @Test
    void sharedStorageHeftPlannedWindowsMirrorActualRuntimeWindowsExactly() throws Exception {
        mirrorPlannedWindowsAgainstActualRuntime(PlanningAlgorithm.SHARED_STORAGE_HEFT);
    }

    @Test
    void sharedStorageCpopPlannedWindowsMirrorActualRuntimeWindowsExactly() throws Exception {
        mirrorPlannedWindowsAgainstActualRuntime(PlanningAlgorithm.SHARED_STORAGE_CPOP);
    }

    @Test
    void sharedStorageDlsPlannedWindowsMirrorActualRuntimeWindowsExactly() throws Exception {
        mirrorPlannedWindowsAgainstActualRuntime(PlanningAlgorithm.SHARED_STORAGE_DLS);
    }

    @Test
    void sharedStorageEtfPlannedWindowsMirrorActualRuntimeWindowsExactly() throws Exception {
        mirrorPlannedWindowsAgainstActualRuntime(PlanningAlgorithm.SHARED_STORAGE_ETF);
    }

    @Test
    void sharedStoragePeftPlannedWindowsMirrorActualRuntimeWindowsExactly() throws Exception {
        mirrorPlannedWindowsAgainstActualRuntime(PlanningAlgorithm.SHARED_STORAGE_PEFT);
    }

    @Test
    void inputSecondsJustBelowAnIntegerMiDoNotSplitPlanFromRuntime() throws Exception {
        Path workflow = tempDir.resolve("rounding-edge.dax");
        StringBuilder xml =
                new StringBuilder("<adag version=\"3.3\" count=\"1\"><job id=\"t\" name=\"t\" runtime=\"22\">");
        for (String[] input : new String[][] {
            {"a", "6000000"}, {"b", "7000000"}, {"c", "8000000"}, {"d", "2000000"}, {"e", "5000000"}, {"f", "2000000"}
        }) {
            xml.append("<uses file=\"")
                    .append(input[0])
                    .append("\" link=\"input\" size=\"")
                    .append(input[1])
                    .append("\"/>");
        }
        xml.append("</job></adag>");
        java.nio.file.Files.write(workflow, xml.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
        PlatformProfile.Builder builder = PlatformProfile.builder("rounding-edge");
        builder.addHost(new PlatformProfile.HostSpec(0, 1, 500.0, 2048, 10_000L, 1_000_000L));
        builder.addVm(new PlatformProfile.VmSpec(
                0, 500.0, 1, 512, 1_000L, 10_000L, "Xen", PlatformProfile.CloudletSchedulerMode.SPACE_SHARED));
        builder.storage(new PlatformProfile.StorageSpec(1_000_000_000_000L, 15.0));
        SimulationConfig config = SimulationConfig.builder(workflow.toString(), 1)
                .planningAlgorithm(PlanningAlgorithm.SHARED_STORAGE_HEFT)
                .schedulingAlgorithm(SchedulingAlgorithm.STATIC)
                .fileSystem(ReplicaCatalog.FileSystem.SHARED)
                .dataMovementModel(DataMovementModel.legacyWorkflowsimV1())
                .runtimeReferenceMips(500.0)
                .randomSeed(1L)
                .build();

        SimulationReport report = new SimulationRunner().run(config, builder.build());

        SharedStorageDagPlanTrace.TaskPlan plan =
                report.getSharedStorageDagPlanTrace().getTaskPlan(1);
        SimulationReport.TaskOutcome outcome = report.getTasks().get(0);
        double computeMi = 11000.0;
        double inputMi = 500.0 * (30.0 / 15.0);
        assertEquals(
                inputMi / 500.0,
                plan.getPlannedComputeStartSeconds() - (0.1 + 0.22),
                1.0e-9,
                "30 MB at 15 MB/s is exactly 2 s, i.e. 1000 MI at 500 MIPS");
        assertEquals(
                (computeMi + inputMi) / 500.0,
                outcome.getFinishTime() - outcome.getStartTime() + inputMi / 500.0,
                1.0e-9);
        assertEquals(plan.getPlannedComputeStartSeconds(), outcome.getStartTime(), ZERO_TOLERANCE);
        assertEquals(plan.getPlannedFinishSeconds(), outcome.getFinishTime(), ZERO_TOLERANCE);
    }

    private void mirrorPlannedWindowsAgainstActualRuntime(PlanningAlgorithm algorithm) throws Exception {
        Path workflow = sharedDax();
        PlatformProfile platform = sharedPlatform();
        SimulationConfig config = SimulationConfig.builder(workflow.toString(), 2)
                .planningAlgorithm(algorithm)
                .schedulingAlgorithm(SchedulingAlgorithm.STATIC)
                .fileSystem(ReplicaCatalog.FileSystem.SHARED)
                .dataMovementModel(DataMovementModel.legacyWorkflowsimV1())
                .randomSeed(20261023L)
                .build();

        SimulationReport report = new SimulationRunner().run(config, platform);
        assertTrue(
                report.getMetrics().isAllLogicalTasksCompletedSuccessfully(),
                "mirror baseline requires every logical task to complete: " + algorithm);

        List<Task> reparsed = reparse(workflow);
        BasePlanningAlgorithm planner = createPlanner(algorithm, new PlanningContext(config, platform));
        planner.setTaskList(reparsed);
        List<org.workflowsim.CondorVM> vms = new ArrayList<org.workflowsim.CondorVM>();
        for (PlatformProfile.VmSpec spec : platform.getVms()) {
            vms.add(new org.workflowsim.CondorVM(
                    spec.getId(),
                    0,
                    spec.getMips(),
                    1,
                    512,
                    spec.getBandwidth(),
                    10_000L,
                    "Xen",
                    new org.cloudbus.cloudsim.CloudletSchedulerSpaceShared()));
        }
        planner.setVmList(vms);
        planner.run();

        List<SimulationReport.TaskOutcome> outcomes = report.getTasks();
        assertEquals(reparsed.size(), outcomes.size(), "task count must match (same DAX): " + algorithm);
        SharedStorageDagPlanTrace trace = lastPlanTrace(planner);
        for (SimulationReport.TaskOutcome outcome : outcomes) {
            SharedStorageDagPlanTrace.TaskPlan plan = trace.getTaskPlan(outcome.getTaskId());
            assertEquals(
                    plan.getVmId(),
                    outcome.getVmId(),
                    0,
                    algorithm + " task " + outcome.getTaskId() + " VM binding must mirror");
            assertEquals(
                    plan.getPlannedComputeStartSeconds(),
                    outcome.getStartTime(),
                    ZERO_TOLERANCE,
                    algorithm + " task " + outcome.getTaskId() + " planned compute start must mirror bit-exactly");
            assertEquals(
                    plan.getPlannedFinishSeconds(),
                    outcome.getFinishTime(),
                    ZERO_TOLERANCE,
                    algorithm + " task " + outcome.getTaskId() + " planned envelope finish must mirror bit-exactly");
        }
    }

    private static SharedStorageDagPlanTrace lastPlanTrace(BasePlanningAlgorithm planner) {
        if (planner instanceof SharedStorageDlsPlanningAlgorithm) {
            return ((SharedStorageDlsPlanningAlgorithm) planner).getLastPlanTrace();
        }
        if (planner instanceof SharedStorageEtfPlanningAlgorithm) {
            return ((SharedStorageEtfPlanningAlgorithm) planner).getLastPlanTrace();
        }
        if (planner instanceof SharedStorageHeftPlanningAlgorithm) {
            return ((SharedStorageHeftPlanningAlgorithm) planner).getLastPlanTrace();
        }
        if (planner instanceof SharedStorageCpopPlanningAlgorithm) {
            return ((SharedStorageCpopPlanningAlgorithm) planner).getLastPlanTrace();
        }
        if (planner instanceof SharedStoragePeftPlanningAlgorithm) {
            return ((SharedStoragePeftPlanningAlgorithm) planner).getLastPlanTrace();
        }
        throw new IllegalArgumentException(
                "planner exposes no plan trace: " + planner.getClass().getSimpleName());
    }

    private static BasePlanningAlgorithm createPlanner(PlanningAlgorithm algorithm, PlanningContext context) {
        switch (algorithm) {
            case SHARED_STORAGE_HEFT:
                return new SharedStorageHeftPlanningAlgorithm(context);
            case SHARED_STORAGE_CPOP:
                return new SharedStorageCpopPlanningAlgorithm(context);
            case SHARED_STORAGE_DLS:
                return new SharedStorageDlsPlanningAlgorithm(context);
            case SHARED_STORAGE_ETF:
                return new SharedStorageEtfPlanningAlgorithm(context);
            case SHARED_STORAGE_PEFT:
                return new SharedStoragePeftPlanningAlgorithm(context);
            default:
                throw new IllegalArgumentException("mirror driver does not support planning algorithm " + algorithm);
        }
    }

    private List<Task> reparse(Path workflow) {
        ReplicaCatalog.reset();
        ReplicaCatalog.init(ReplicaCatalog.FileSystem.SHARED);
        org.workflowsim.utils.Parameters.reset();
        org.workflowsim.utils.Parameters.init(
                2, workflow.toString(), null, null, null, null, SchedulingAlgorithm.STATIC, null, null, 0L);
        org.workflowsim.WorkflowParser parser = new org.workflowsim.WorkflowParser(0);
        parser.parse();
        return parser.getTaskList();
    }

    private static Task findById(List<Task> tasks, int taskId) {
        for (Task task : tasks) {
            if (task.getCloudletId() == taskId) {
                return task;
            }
        }
        throw new IllegalArgumentException("no task with id " + taskId);
    }

    private Path sharedDax() throws Exception {
        StringBuilder dax = new StringBuilder();
        dax.append("<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n");
        dax.append("<adag version=\"3.3\" count=\"4\">\n");
        dax.append("  <job id=\"t1\" name=\"a\" runtime=\"60\">\n");
        dax.append("    <uses name=\"out-1.bin\" link=\"output\" size=\"8000000\"/>\n");
        dax.append("  </job>\n");
        dax.append("  <job id=\"t2\" name=\"b\" runtime=\"50\">\n");
        dax.append("    <uses name=\"out-2.bin\" link=\"output\" size=\"6000000\"/>\n");
        dax.append("  </job>\n");
        dax.append("  <job id=\"t3\" name=\"c\" runtime=\"40\">\n");
        dax.append("    <uses name=\"out-1.bin\" link=\"input\" size=\"8000000\"/>\n");
        dax.append("    <uses name=\"out-3.bin\" link=\"output\" size=\"7000000\"/>\n");
        dax.append("  </job>\n");
        dax.append("  <job id=\"t4\" name=\"d\" runtime=\"30\">\n");
        dax.append("    <uses name=\"out-1.bin\" link=\"input\" size=\"8000000\"/>\n");
        dax.append("    <uses name=\"out-2.bin\" link=\"input\" size=\"6000000\"/>\n");
        dax.append("  </job>\n");
        dax.append("  <child ref=\"t3\"><parent ref=\"t1\"/></child>\n");
        dax.append("  <child ref=\"t4\"><parent ref=\"t1\"/></child>\n");
        dax.append("  <child ref=\"t4\"><parent ref=\"t2\"/></child>\n");
        dax.append("</adag>\n");
        Path path = Paths.get(tempDir.toFile().getAbsolutePath(), "shared-mirror.dax");
        Files.write(path, dax.toString().getBytes(StandardCharsets.UTF_8));
        return path;
    }

    private static PlatformProfile sharedPlatform() {
        PlatformProfile.Builder builder = PlatformProfile.builder("shared-mirror-platform");
        builder.addHost(new PlatformProfile.HostSpec(0, 2, 2000.0, 2048, 10_000L, 1_000_000L));
        builder.addVm(new PlatformProfile.VmSpec(
                0, 1000.0, 1, 512, 1_000L, 10_000L, "Xen", PlatformProfile.CloudletSchedulerMode.SPACE_SHARED));
        builder.addHost(new PlatformProfile.HostSpec(1, 2, 2000.0, 2048, 10_000L, 1_000_000L));
        builder.addVm(new PlatformProfile.VmSpec(
                1, 1000.0, 1, 512, 1_000L, 10_000L, "Xen", PlatformProfile.CloudletSchedulerMode.SPACE_SHARED));
        return builder.build();
    }
}
