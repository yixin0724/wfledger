package org.workflowsim.verification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Random;

import org.cloudbus.cloudsim.Log;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.workflowsim.data.DataMovementModel;
import org.workflowsim.experiment.SimulationReport;
import org.workflowsim.experiment.SimulationRunner;
import org.workflowsim.platform.PlatformProfile;
import org.workflowsim.utils.Parameters.PlanningAlgorithm;
import org.workflowsim.utils.Parameters.SchedulingAlgorithm;
import org.workflowsim.utils.ReplicaCatalog;
import org.workflowsim.utils.SimulationConfig;

class RandomizedScheduleInvariantsTest {

    private static final int CASES = 40;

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
    void sharedStoragePlannersProduceValidSchedulesOnRandomDags() throws Exception {
        PlanningAlgorithm[] planners = {
            PlanningAlgorithm.SHARED_STORAGE_HEFT,
            PlanningAlgorithm.SHARED_STORAGE_CPOP,
            PlanningAlgorithm.SHARED_STORAGE_PEFT,
            PlanningAlgorithm.SHARED_STORAGE_DLS,
            PlanningAlgorithm.SHARED_STORAGE_ETF,
            PlanningAlgorithm.GREEN_HEFT,
            PlanningAlgorithm.MO_HEFT
        };
        Random cases = new Random(1L);
        int[] runs = {0};
        int[] tasks = {0};
        for (int index = 0; index < CASES; index++) {
            long seed = cases.nextLong();
            RandomCase dag = RandomCase.generate(seed);
            Path workflow = dag.write(directory.resolve("shared-" + index + ".dax"));
            PlatformProfile platform = dag.platform(true);
            for (PlanningAlgorithm planner : planners) {
                SimulationConfig config = SimulationConfig.builder(workflow.toString(), dag.vmCount)
                        .planningAlgorithm(planner)
                        .schedulingAlgorithm(SchedulingAlgorithm.STATIC)
                        .fileSystem(ReplicaCatalog.FileSystem.SHARED)
                        .dataMovementModel(DataMovementModel.legacyWorkflowsimV1())
                        .runtimeReferenceMips(1000.0)
                        .cloudSimMinEventIntervalSeconds(0.001)
                        .randomSeed(seed)
                        .build();
                SimulationReport report = new SimulationRunner().run(config, platform);
                String context = planner + " case " + index + " seed " + seed;
                assertTrue(report.isWorkflowCompletedSuccessfully(), context);
                ScheduleInvariants.assertValid(report, context);
                assertPlanMirrorsRuntime(report, planner, context);
                runs[0]++;
                tasks[0] += report.getTasks().size();
                assertTrue(
                        report.getMakespan() + 1.0e-9 >= dag.criticalPathLowerBound(),
                        context + ": makespan " + report.getMakespan() + " below the critical-path bound "
                                + dag.criticalPathLowerBound());
            }
        }
        assertEquals(CASES * planners.length, runs[0], "every planner ran on every case");
        assertTrue(tasks[0] >= CASES * planners.length * 2, "each run reports its tasks: " + tasks[0]);
    }

    @Test
    void onlineSchedulersProduceValidSchedulesOnRandomDags() throws Exception {
        SchedulingAlgorithm[] schedulers = {
            SchedulingAlgorithm.FCFS,
            SchedulingAlgorithm.READY_BATCH_MINMIN,
            SchedulingAlgorithm.READY_BATCH_MAXMIN,
            SchedulingAlgorithm.READY_BATCH_MCT,
            SchedulingAlgorithm.READY_BATCH_ROUNDROBIN
        };
        Random cases = new Random(2L);
        for (int index = 0; index < CASES; index++) {
            long seed = cases.nextLong();
            RandomCase dag = RandomCase.generate(seed);
            Path workflow = dag.write(directory.resolve("online-" + index + ".dax"));
            PlatformProfile platform = dag.platform(true);
            for (ReplicaCatalog.FileSystem fileSystem : ReplicaCatalog.FileSystem.values()) {
                for (SchedulingAlgorithm scheduler : schedulers) {
                    SimulationConfig config = SimulationConfig.builder(workflow.toString(), dag.vmCount)
                            .schedulingAlgorithm(scheduler)
                            .fileSystem(fileSystem)
                            .dataMovementModel(DataMovementModel.legacyWorkflowsimV1())
                            .runtimeReferenceMips(1000.0)
                            .cloudSimMinEventIntervalSeconds(0.001)
                            .randomSeed(seed)
                            .build();
                    SimulationReport report = new SimulationRunner().run(config, platform);
                    String context = scheduler + "/" + fileSystem + " case " + index + " seed " + seed;
                    assertTrue(report.isWorkflowCompletedSuccessfully(), context);
                    ScheduleInvariants.assertValid(report, context);
                }
            }
        }
    }

    @Test
    void localPlannersProduceValidSchedulesOnRandomDags() throws Exception {
        PlanningAlgorithm[] planners = {
            PlanningAlgorithm.LOCAL_HEFT,
            PlanningAlgorithm.LOCAL_CPOP,
            PlanningAlgorithm.LOCAL_PEFT,
            PlanningAlgorithm.DHEFT,
            PlanningAlgorithm.NACO_GA_HEFT
        };
        Random cases = new Random(3L);
        for (int index = 0; index < CASES; index++) {
            long seed = cases.nextLong();
            RandomCase dag = RandomCase.generate(seed);
            Path workflow = dag.write(directory.resolve("local-" + index + ".dax"));
            PlatformProfile platform = dag.platform(false);
            for (PlanningAlgorithm planner : planners) {
                SimulationConfig config = SimulationConfig.builder(workflow.toString(), dag.vmCount)
                        .planningAlgorithm(planner)
                        .schedulingAlgorithm(SchedulingAlgorithm.STATIC)
                        .fileSystem(ReplicaCatalog.FileSystem.LOCAL)
                        .dataMovementModel(DataMovementModel.preExecutionTransferDelayV1())
                        .runtimeReferenceMips(1000.0)
                        .cloudSimMinEventIntervalSeconds(0.001)
                        .randomSeed(seed)
                        .build();
                SimulationReport report = new SimulationRunner().run(config, platform);
                String context = planner + " case " + index + " seed " + seed;
                assertTrue(report.isWorkflowCompletedSuccessfully(), context);
                ScheduleInvariants.assertValid(report, context);
            }
        }
    }

    @Test
    void contentionAndCoherentDataModelsKeepSchedulesValid() throws Exception {
        Random cases = new Random(6L);
        int runs = 0;
        for (int index = 0; index < CASES; index++) {
            long seed = cases.nextLong();
            RandomCase dag = RandomCase.generate(seed);
            Path workflow = dag.write(directory.resolve("data-" + index + ".dax"));
            for (DataMovementModel model : new DataMovementModel[] {
                DataMovementModel.preExecutionTransferDelayV1(),
                DataMovementModel.preExecutionTransferDelayWithContentionV1(),
                DataMovementModel.fatTreeContentionV1()
            }) {
                for (PlanningAlgorithm planner :
                        new PlanningAlgorithm[] {PlanningAlgorithm.LOCAL_HEFT, PlanningAlgorithm.LOCAL_PEFT}) {
                    SimulationConfig config = SimulationConfig.builder(workflow.toString(), dag.vmCount)
                            .planningAlgorithm(planner)
                            .schedulingAlgorithm(SchedulingAlgorithm.STATIC)
                            .fileSystem(ReplicaCatalog.FileSystem.LOCAL)
                            .dataMovementModel(model)
                            .runtimeReferenceMips(1000.0)
                            .cloudSimMinEventIntervalSeconds(0.001)
                            .randomSeed(seed)
                            .build();
                    SimulationReport report = new SimulationRunner().run(config, dag.localPlatform(model));
                    String context = planner + "/" + model.getKind() + " case " + index + " seed " + seed;
                    assertTrue(report.isWorkflowCompletedSuccessfully(), context);
                    ScheduleInvariants.assertValid(report, context);
                    runs++;
                }
            }
            for (DataMovementModel model : new DataMovementModel[] {
                DataMovementModel.coherentFileDataflowV2(),
                DataMovementModel.coherentFileDataflowNoContentionV2(),
                DataMovementModel.coherentStorageDataflowV3(),
                DataMovementModel.coherentStorageDataflowNoContentionV3()
            }) {
                boolean storage = model.getKind().name().contains("STORAGE");
                SimulationConfig config = SimulationConfig.builder(workflow.toString(), dag.vmCount)
                        .planningAlgorithm(PlanningAlgorithm.INVALID)
                        .schedulingAlgorithm(SchedulingAlgorithm.STATIC)
                        .fileSystem(storage ? ReplicaCatalog.FileSystem.SHARED : ReplicaCatalog.FileSystem.LOCAL)
                        .dataflowAssignment(org.workflowsim.data.v2.DataflowAssignmentConfig.onlineNominal())
                        .dataMovementModel(model)
                        .runtimeReferenceMips(1000.0)
                        .cloudSimMinEventIntervalSeconds(0.001)
                        .randomSeed(seed)
                        .build();
                SimulationReport report = new SimulationRunner().run(config, dag.coherentPlatform(storage));
                String context = model.getKind() + " case " + index + " seed " + seed;
                assertTrue(report.isWorkflowCompletedSuccessfully(), context);
                ScheduleInvariants.assertValid(report, context);
                runs++;
            }
        }
        assertEquals(CASES * 10, runs);
    }

    @Test
    void failuresWithRetryOrCheckpointRecoveryKeepSchedulesValid() throws Exception {
        Random cases = new Random(5L);
        int failed = 0;
        for (int index = 0; index < CASES; index++) {
            long seed = cases.nextLong();
            RandomCase dag = RandomCase.generate(seed);
            Path workflow = dag.write(directory.resolve("failure-" + index + ".dax"));
            java.util.Map<Integer, org.workflowsim.utils.DistributionSpec[]> specs =
                    new java.util.HashMap<Integer, org.workflowsim.utils.DistributionSpec[]>();
            for (int vm = 0; vm < dag.vmCount; vm++) {
                specs.put(vm, new org.workflowsim.utils.DistributionSpec[] {
                    org.workflowsim.utils.DistributionSpec.of(
                            org.workflowsim.utils.DistributionGenerator.DistributionFamily.WEIBULL, 8.0, 0.78)
                });
            }
            boolean crch = index % 2 == 0;
            org.workflowsim.failure.FailureModelConfig failure = org.workflowsim.failure.FailureModelConfig.builder()
                    .clusteringAlgorithm(
                            crch
                                    ? org.workflowsim.failure.FailureParameters.FTCluteringAlgorithm.FTCLUSTERING_CRCH
                                    : org.workflowsim.failure.FailureParameters.FTCluteringAlgorithm.FTCLUSTERING_NOOP)
                    .monitorMode(
                            crch
                                    ? org.workflowsim.failure.FailureParameters.FTCMonitor.MONITOR_ALL
                                    : org.workflowsim.failure.FailureParameters.FTCMonitor.MONITOR_NONE)
                    .generatorMode(org.workflowsim.failure.FailureParameters.FTCFailure.FAILURE_VM)
                    .distributionFamily(org.workflowsim.utils.DistributionGenerator.DistributionFamily.WEIBULL)
                    .generatorSpecsByVmId(specs)
                    .maxTotalRetryJobs(500)
                    .build();
            SimulationConfig.Builder builder = SimulationConfig.builder(workflow.toString(), dag.vmCount)
                    .schedulingAlgorithm(crch ? SchedulingAlgorithm.CRCH : SchedulingAlgorithm.FCFS)
                    .fileSystem(ReplicaCatalog.FileSystem.SHARED)
                    .dataMovementModel(DataMovementModel.legacyWorkflowsimV1())
                    .failureModel(failure)
                    .runtimeReferenceMips(1000.0)
                    .cloudSimMinEventIntervalSeconds(0.001)
                    .randomSeed(seed);
            if (crch) {
                builder.crchConfig(new org.workflowsim.utils.CrchConfig(1.0, 0.1));
            }
            SimulationReport report = new SimulationRunner().run(builder.build(), dag.platform(true));
            String context = (crch ? "CRCH" : "NOOP") + " case " + index + " seed " + seed;
            assertTrue(report.isWorkflowCompletedSuccessfully(), context);
            ScheduleInvariants.assertValid(report, context);
            failed += report.getFailedJobs();
        }
        assertTrue(failed > CASES, "failures must actually occur, got " + failed);
    }

    @Test
    void scalingEveryVmSpeedAndBandwidthScalesComputeAndTransferTime() throws Exception {
        Random cases = new Random(4L);
        for (int index = 0; index < CASES / 2; index++) {
            long seed = cases.nextLong();
            RandomCase dag = RandomCase.generate(seed);
            Path workflow = dag.write(directory.resolve("scale-" + index + ".dax"));
            for (PlanningAlgorithm planner : new PlanningAlgorithm[] {
                PlanningAlgorithm.SHARED_STORAGE_HEFT, PlanningAlgorithm.SHARED_STORAGE_PEFT
            }) {
                double base = makespanFor(workflow, dag, planner, 1.0);
                double doubled = makespanFor(workflow, dag, planner, 2.0);
                String context = planner + " case " + index + " seed " + seed;
                assertTrue(doubled <= base + 1.0e-6, context + ": doubling every speed made the run slower");
            }
        }
    }

    private static void assertPlanMirrorsRuntime(SimulationReport report, PlanningAlgorithm planner, String context) {
        if (planner == PlanningAlgorithm.GREEN_HEFT || planner == PlanningAlgorithm.MO_HEFT) {
            return;
        }
        org.workflowsim.planning.SharedStorageDagPlanTrace trace = report.getSharedStorageDagPlanTrace();
        assertTrue(trace != null, context + ": SHARED planner left no plan trace");
        double tick = report.getConfig().getCloudSimMinEventIntervalSeconds();
        double bound = (tick + tick / 10.0) * report.getTasks().size();
        for (SimulationReport.TaskOutcome outcome : report.getTasks()) {
            org.workflowsim.planning.SharedStorageDagPlanTrace.TaskPlan plan = trace.getTaskPlan(outcome.getTaskId());
            String task = context + " task " + outcome.getTaskId();
            assertEquals(plan.getVmId(), outcome.getVmId(), task + " VM");
            assertEquals(plan.getPlannedComputeStartSeconds(), outcome.getStartTime(), bound, task + " start");
            assertEquals(plan.getPlannedFinishSeconds(), outcome.getFinishTime(), bound, task + " finish");
        }
    }

    private double makespanFor(Path workflow, RandomCase dag, PlanningAlgorithm planner, double factor)
            throws Exception {
        SimulationConfig config = SimulationConfig.builder(workflow.toString(), dag.vmCount)
                .planningAlgorithm(planner)
                .schedulingAlgorithm(SchedulingAlgorithm.STATIC)
                .fileSystem(ReplicaCatalog.FileSystem.SHARED)
                .dataMovementModel(DataMovementModel.legacyWorkflowsimV1())
                .runtimeReferenceMips(1000.0)
                .cloudSimMinEventIntervalSeconds(0.001)
                .randomSeed(7L)
                .build();
        SimulationReport report = new SimulationRunner().run(config, dag.scaledPlatform(factor));
        ScheduleInvariants.assertValid(report, planner + " factor " + factor);
        return report.getMakespan();
    }

    static final class RandomCase {
        final int taskCount;
        final int vmCount;
        final double[] runtimes;
        final List<int[]> edges = new ArrayList<int[]>();
        final double[] edgeBytes;
        final double[] externalBytes;
        final double[] vmMips;
        final double[] idleWatts;
        final double[] maxWatts;

        private RandomCase(Random random) {
            taskCount = 2 + random.nextInt(9);
            vmCount = 1 + random.nextInt(4);
            runtimes = new double[taskCount];
            externalBytes = new double[taskCount];
            for (int task = 0; task < taskCount; task++) {
                runtimes[task] = 1 + random.nextInt(20);
                externalBytes[task] = random.nextInt(3) == 0 ? 1_000_000.0 * (1 + random.nextInt(5)) : 0.0;
            }
            for (int child = 1; child < taskCount; child++) {
                for (int parent = 0; parent < child; parent++) {
                    if (random.nextInt(3) == 0) {
                        edges.add(new int[] {parent, child});
                    }
                }
            }
            edgeBytes = new double[edges.size()];
            for (int edge = 0; edge < edges.size(); edge++) {
                edgeBytes[edge] = 1_000_000.0 * (1 + random.nextInt(10));
            }
            vmMips = new double[vmCount];
            idleWatts = new double[vmCount];
            maxWatts = new double[vmCount];
            for (int vm = 0; vm < vmCount; vm++) {
                vmMips[vm] = 500.0 * (1 + random.nextInt(4));
                idleWatts[vm] = 10.0 * (1 + random.nextInt(3));
                maxWatts[vm] = idleWatts[vm] + 50.0 * (1 + random.nextInt(4));
            }
        }

        static RandomCase generate(long seed) {
            return new RandomCase(new Random(seed));
        }

        Path write(Path target) throws Exception {
            StringBuilder xml = new StringBuilder();
            xml.append("<adag version=\"3.3\" count=\"").append(taskCount).append("\">");
            for (int task = 0; task < taskCount; task++) {
                xml.append("<job id=\"t")
                        .append(task)
                        .append("\" name=\"t")
                        .append(task)
                        .append("\" runtime=\"")
                        .append(format(runtimes[task]))
                        .append("\">");
                if (externalBytes[task] > 0.0) {
                    file(xml, "in" + task, "input", externalBytes[task]);
                }
                for (int edge = 0; edge < edges.size(); edge++) {
                    int[] pair = edges.get(edge);
                    if (pair[0] == task) {
                        file(xml, "e" + edge, "output", edgeBytes[edge]);
                    }
                    if (pair[1] == task) {
                        file(xml, "e" + edge, "input", edgeBytes[edge]);
                    }
                }
                xml.append("</job>");
            }
            for (int child = 0; child < taskCount; child++) {
                StringBuilder parents = new StringBuilder();
                for (int[] pair : edges) {
                    if (pair[1] == child) {
                        parents.append("<parent ref=\"t").append(pair[0]).append("\"/>");
                    }
                }
                if (parents.length() > 0) {
                    xml.append("<child ref=\"t")
                            .append(child)
                            .append("\">")
                            .append(parents)
                            .append("</child>");
                }
            }
            xml.append("</adag>");
            Files.write(target, xml.toString().getBytes(StandardCharsets.UTF_8));
            return target;
        }

        PlatformProfile localPlatform(DataMovementModel model) {
            PlatformProfile.Builder builder = PlatformProfile.builder("random-local-" + vmCount);
            for (int vm = 0; vm < vmCount; vm++) {
                builder.addHost(new PlatformProfile.HostSpec(vm, 1, vmMips[vm], 2048, 10_000L, 1_000_000L));
                builder.addVm(new PlatformProfile.VmSpec(
                        vm,
                        vmMips[vm],
                        1,
                        512,
                        100L,
                        10_000L,
                        "Xen",
                        PlatformProfile.CloudletSchedulerMode.SPACE_SHARED));
                builder.pinVmToHost(vm, vm);
            }
            if (model.isFatTreeContentionV1()) {
                builder.networkTopology(org.workflowsim.network.NetworkTopologySpec.fatTree(4, 100.0));
            }
            return builder.build();
        }

        PlatformProfile coherentPlatform(boolean storage) {
            PlatformProfile.Builder builder = PlatformProfile.builder("random-coherent-" + vmCount);
            for (int vm = 0; vm < vmCount; vm++) {
                builder.addHost(new PlatformProfile.HostSpec(vm, 1, vmMips[vm], 2048, 10_000L, 1_000_000L));
                builder.addVm(new PlatformProfile.VmSpec(
                        vm,
                        vmMips[vm],
                        1,
                        512,
                        100L,
                        10_000L,
                        "Xen",
                        PlatformProfile.CloudletSchedulerMode.SPACE_SHARED));
                builder.pinVmToHost(vm, vm);
            }
            builder.addHost(new PlatformProfile.HostSpec(100, 1, 1000.0, 2048, 10_000L, 1_000_000L));
            if (storage) {
                builder.sourceStorage(org.workflowsim.data.v2.DataflowStorageSpec.of(100, 1, 0.5, 2));
            }
            return builder.build();
        }

        PlatformProfile platform(boolean powered) {
            return build(1.0, powered);
        }

        PlatformProfile scaledPlatform(double factor) {
            return build(factor, false);
        }

        private PlatformProfile build(double factor, boolean powered) {
            PlatformProfile.Builder builder = PlatformProfile.builder("random-" + vmCount);
            for (int vm = 0; vm < vmCount; vm++) {
                double mips = vmMips[vm] * factor;
                builder.addHost(new PlatformProfile.HostSpec(vm, 1, mips, 2048, 10_000L, 1_000_000L));
                builder.addVm(new PlatformProfile.VmSpec(
                        vm,
                        mips,
                        1,
                        512,
                        (long) Math.round(100.0 * factor),
                        10_000L,
                        "Xen",
                        PlatformProfile.CloudletSchedulerMode.SPACE_SHARED,
                        null,
                        powered ? idleWatts[vm] : 0.0,
                        powered ? maxWatts[vm] : 0.0,
                        null));
                builder.pinVmToHost(vm, vm);
            }
            builder.storage(new PlatformProfile.StorageSpec(1_000_000_000_000L, 15.0 * factor));
            return builder.build();
        }

        double criticalPathLowerBound() {
            double fastest = 0.0;
            for (double mips : vmMips) {
                fastest = Math.max(fastest, mips);
            }
            double[] finish = new double[taskCount];
            double longest = 0.0;
            for (int task = 0; task < taskCount; task++) {
                double ready = 0.0;
                for (int[] pair : edges) {
                    if (pair[1] == task) {
                        ready = Math.max(ready, finish[pair[0]]);
                    }
                }
                finish[task] = ready + Math.max(100.0, runtimes[task] * 1000.0) / fastest;
                longest = Math.max(longest, finish[task]);
            }
            return longest;
        }

        private static void file(StringBuilder xml, String name, String link, double bytes) {
            xml.append("<uses file=\"")
                    .append(name)
                    .append("\" link=\"")
                    .append(link)
                    .append("\" size=\"")
                    .append(format(bytes))
                    .append("\"/>");
        }

        private static String format(double value) {
            return String.format(Locale.ROOT, "%.0f", value);
        }
    }
}
