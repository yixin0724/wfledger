package org.workflowsim.planning.icpcp;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.workflowsim.CondorVM;
import org.workflowsim.FileItem;
import org.workflowsim.Task;
import org.workflowsim.platform.PlatformProfile;
import org.workflowsim.utils.SimulationConstants;
import org.workflowsim.utils.SimulationTiming;

/** Converts WorkflowSim tasks into an IC-PCP problem under the SHARED compute-envelope model. */
public final class IcpcpAdapter {

    private IcpcpAdapter() {}

    public static IcpcpProblem toProblem(
            List<Task> tasks, List<CondorVM> vms, PlatformProfile platform, double deadlineSeconds) {
        return toProblem(tasks, vms, platform, deadlineSeconds, 0.1);
    }

    public static IcpcpProblem toProblem(
            List<Task> tasks,
            List<CondorVM> vms,
            PlatformProfile platform,
            double deadlineSeconds,
            double minimumEventIntervalSeconds) {
        if (tasks == null
                || vms == null
                || platform == null
                || !(deadlineSeconds > 0.0)
                || !(minimumEventIntervalSeconds > 0.0)
                || !Double.isFinite(minimumEventIntervalSeconds)) {
            throw new IllegalArgumentException(
                    "IC-PCP requires tasks, VMs, platform, a positive deadline, and a positive event interval");
        }
        Map<Integer, Double> costs = new LinkedHashMap<Integer, Double>();
        for (CondorVM vm : vms) {
            PlatformProfile.VmSpec spec = findVm(platform, vm.getId());
            PlatformProfile.CostSpec cost = spec.hasCosts() ? spec.getCosts() : platform.getCosts();
            if (cost == null) {
                throw new IllegalArgumentException("IC-PCP requires a declared VM cost for VM " + vm.getId());
            }
            costs.put(vm.getId(), cost.getCpuPerSecond());
        }
        double workflowStart = sharedBootstrapFinish(vms, minimumEventIntervalSeconds);
        double storageRate = platform.getStorage().getMaxTransferRateMbPerSecond();
        List<IcpcpTask> converted = new ArrayList<IcpcpTask>();
        for (Task task : tasks) {
            double inputBytes = 0.0;
            for (FileItem input : task.getFileList()) {
                if (input.isRealInputFile(task.getFileList())) {
                    inputBytes += input.getSize();
                }
            }
            double inputSeconds = inputBytes / 1.0e6 / storageRate;
            Map<Integer, Double> compute = new LinkedHashMap<Integer, Double>();
            for (CondorVM vm : vms) {
                if (task.getNumberOfPes() <= vm.getNumberOfPes()) {
                    long transferMi = (long) (vm.getMips() * inputSeconds);
                    compute.put(vm.getId(), (task.getCloudletLength() + transferMi) / vm.getMips());
                }
            }
            if (compute.isEmpty()) {
                throw new IllegalArgumentException(
                        "IC-PCP cannot map task " + task.getCloudletId() + "; no PE-compatible VM");
            }

            Map<Integer, Double> children = new LinkedHashMap<Integer, Double>();
            for (Task child : task.getChildList()) {
                children.put(child.getCloudletId(), 0.0);
            }
            List<Integer> parents = new ArrayList<Integer>();
            for (Task parent : task.getParentList()) {
                parents.add(parent.getCloudletId());
            }
            converted.add(new IcpcpTask(task.getCloudletId(), compute, parents, children));
        }
        return new IcpcpProblem(converted, deadlineSeconds, 1.0, costs, workflowStart);
    }

    private static double sharedBootstrapFinish(List<CondorVM> vms, double minimumEventIntervalSeconds) {
        CondorVM fallback = null;
        for (CondorVM vm : vms) {
            if (fallback == null || vm.getId() < fallback.getId()) {
                fallback = vm;
            }
        }
        if (fallback == null) {
            throw new IllegalArgumentException("IC-PCP requires at least one VM");
        }
        return SimulationTiming.earliestCloudletCompletionTime(
                        0.0,
                        SimulationConstants.STAGE_IN_JOB_LENGTH_MI / fallback.getMips(),
                        minimumEventIntervalSeconds)
                + minimumEventIntervalSeconds;
    }

    private static PlatformProfile.VmSpec findVm(PlatformProfile platform, int vmId) {
        for (PlatformProfile.VmSpec spec : platform.getVms()) {
            if (spec.getId() == vmId) {
                return spec;
            }
        }
        throw new IllegalArgumentException("No IC-PCP platform declaration for VM " + vmId);
    }
}
