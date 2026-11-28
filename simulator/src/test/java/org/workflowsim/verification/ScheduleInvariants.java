package org.workflowsim.verification;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.cloudbus.cloudsim.Cloudlet;
import org.workflowsim.experiment.SimulationReport;
import org.workflowsim.platform.PlatformProfile;

/**
 * Checks a finished run against rules every correct schedule obeys, using only the report and the platform
 * declaration. It does not call production helpers, so an error in the code that computes metrics cannot hide
 * the same error here.
 */
public final class ScheduleInvariants {

    private static final double TOLERANCE = 1.0e-6;

    private ScheduleInvariants() {}

    public static List<String> violations(SimulationReport report) {
        List<String> problems = new ArrayList<String>();
        Map<Integer, SimulationReport.TaskOutcome> successful = successfulTasks(report, problems);
        everyTaskCompletesExactlyOnce(report, successful, problems);
        precedenceHolds(report, successful, problems);
        noOverlapOnASpaceSharedVm(report, problems);
        timesAreOrderedAndFinite(report, problems);
        makespanCoversEveryJob(report, problems);
        if (report.isWorkflowCompletedSuccessfully()) {
            computeWindowsAreLongEnough(report, successful, problems);
        }
        energyIsConserved(report, problems);
        return problems;
    }

    public static void assertValid(SimulationReport report, String context) {
        List<String> problems = violations(report);
        if (!problems.isEmpty()) {
            throw new AssertionError(context + ": " + problems.size() + " schedule invariant violation(s): "
                    + problems.subList(0, Math.min(8, problems.size())));
        }
    }

    private static Map<Integer, SimulationReport.TaskOutcome> successfulTasks(
            SimulationReport report, List<String> problems) {
        Map<Integer, SimulationReport.TaskOutcome> result = new TreeMap<Integer, SimulationReport.TaskOutcome>();
        for (SimulationReport.TaskOutcome task : report.getTasks()) {
            if (task.getTaskStatus() != Cloudlet.SUCCESS) {
                continue;
            }
            if (result.put(task.getTaskId(), task) != null) {
                problems.add("task " + task.getTaskId() + " succeeded more than once");
            }
        }
        return result;
    }

    private static void everyTaskCompletesExactlyOnce(
            SimulationReport report, Map<Integer, SimulationReport.TaskOutcome> successful, List<String> problems) {
        if (!report.isWorkflowCompletedSuccessfully()) {
            return;
        }
        for (SimulationReport.TaskNode node : report.getWorkflowGraph()) {
            if (!successful.containsKey(node.getTaskId())) {
                problems.add("task " + node.getTaskId() + " never succeeded in a completed workflow");
            }
        }
        if (successful.size() != report.getWorkflowGraph().size()) {
            problems.add("successful task count " + successful.size() + " differs from graph size "
                    + report.getWorkflowGraph().size());
        }
    }

    private static void precedenceHolds(
            SimulationReport report, Map<Integer, SimulationReport.TaskOutcome> successful, List<String> problems) {
        Map<Integer, SimulationReport.JobOutcome> jobs = new HashMap<Integer, SimulationReport.JobOutcome>();
        for (SimulationReport.JobOutcome job : report.getJobs()) {
            if (job.getStatus() == Cloudlet.SUCCESS) {
                jobs.put(job.getJobId(), job);
            }
        }
        for (SimulationReport.TaskNode node : report.getWorkflowGraph()) {
            SimulationReport.TaskOutcome child = successful.get(node.getTaskId());
            if (child == null) {
                continue;
            }
            SimulationReport.JobOutcome childJob = jobs.get(child.getJobId());
            for (Integer parentId : node.getParentIds()) {
                SimulationReport.TaskOutcome parent = successful.get(parentId);
                if (parent == null) {
                    problems.add("task " + node.getTaskId() + " succeeded although parent " + parentId + " did not");
                    continue;
                }
                SimulationReport.JobOutcome parentJob = jobs.get(parent.getJobId());
                if (childJob != null
                        && parentJob != null
                        && childJob != parentJob
                        && childJob.getStartTime() < parentJob.getFinishTime() - TOLERANCE) {
                    problems.add("job of task " + node.getTaskId() + " starts at " + childJob.getStartTime()
                            + " before the job of parent " + parentId + " returns at " + parentJob.getFinishTime());
                }
                double slack = oneMiSeconds(report, parent.getVmId()) + oneMiSeconds(report, child.getVmId());
                if (child.getStartTime() < parent.getFinishTime() - slack - TOLERANCE) {
                    problems.add("task " + node.getTaskId() + " computes from " + child.getStartTime()
                            + ", more than one MI before parent " + parentId + " finishes at "
                            + parent.getFinishTime());
                }
            }
        }
    }

    private static double oneMiSeconds(SimulationReport report, int vmId) {
        for (PlatformProfile.VmSpec vm : report.getPlatform().getVms()) {
            if (vm.getId() == vmId) {
                double slowest = vm.getMips();
                if (vm.hasFrequencyTiers()) {
                    for (PlatformProfile.FrequencyTier tier : vm.getFrequencyTiers()) {
                        slowest = Math.min(slowest, tier.getMips());
                    }
                }
                return 1.0 / slowest;
            }
        }
        return 0.0;
    }

    private static void noOverlapOnASpaceSharedVm(SimulationReport report, List<String> problems) {
        Map<Integer, Integer> pesByVm = new HashMap<Integer, Integer>();
        Map<Integer, Boolean> spaceShared = new HashMap<Integer, Boolean>();
        for (PlatformProfile.VmSpec vm : report.getPlatform().getVms()) {
            pesByVm.put(vm.getId(), vm.getPes());
            spaceShared.put(vm.getId(), vm.getSchedulerMode() == PlatformProfile.CloudletSchedulerMode.SPACE_SHARED);
        }
        Map<Integer, List<SimulationReport.JobOutcome>> byVm =
                new TreeMap<Integer, List<SimulationReport.JobOutcome>>();
        for (SimulationReport.JobOutcome job : report.getJobs()) {
            if (job.getFinishTime() > job.getStartTime() + TOLERANCE) {
                byVm.computeIfAbsent(job.getVmId(), key -> new ArrayList<SimulationReport.JobOutcome>())
                        .add(job);
            }
        }
        for (Map.Entry<Integer, List<SimulationReport.JobOutcome>> entry : byVm.entrySet()) {
            Integer pes = pesByVm.get(entry.getKey());
            if (pes == null) {
                problems.add("job ran on undeclared VM " + entry.getKey());
                continue;
            }
            if (!Boolean.TRUE.equals(spaceShared.get(entry.getKey())) || pes.intValue() != 1) {
                continue;
            }
            List<SimulationReport.JobOutcome> jobs = entry.getValue();
            Collections.sort(jobs, Comparator.comparingDouble(SimulationReport.JobOutcome::getStartTime));
            for (int index = 1; index < jobs.size(); index++) {
                SimulationReport.JobOutcome previous = jobs.get(index - 1);
                SimulationReport.JobOutcome current = jobs.get(index);
                if (current.getStartTime() < previous.getFinishTime() - TOLERANCE) {
                    problems.add("VM " + entry.getKey() + " runs job " + current.getJobId() + " from "
                            + current.getStartTime() + " while job " + previous.getJobId() + " runs until "
                            + previous.getFinishTime());
                }
            }
        }
    }

    private static void timesAreOrderedAndFinite(SimulationReport report, List<String> problems) {
        for (SimulationReport.JobOutcome job : report.getJobs()) {
            double[] times = {job.getSubmissionTime(), job.getStartTime(), job.getFinishTime()};
            for (double time : times) {
                if (!Double.isFinite(time) || time < -TOLERANCE) {
                    problems.add("job " + job.getJobId() + " has a non-finite or negative time " + time);
                }
            }
            if (job.getFinishTime() < job.getStartTime() - TOLERANCE) {
                problems.add("job " + job.getJobId() + " finishes before it starts");
            }
            if (job.getStartTime() < job.getSubmissionTime() - TOLERANCE) {
                problems.add("job " + job.getJobId() + " starts before it is submitted");
            }
        }
        for (SimulationReport.TaskOutcome task : report.getTasks()) {
            if (task.getFinishTime() < task.getStartTime() - TOLERANCE) {
                problems.add("task " + task.getTaskId() + " finishes before it starts");
            }
        }
    }

    private static void makespanCoversEveryJob(SimulationReport report, List<String> problems) {
        double last = 0.0;
        for (SimulationReport.JobOutcome job : report.getJobs()) {
            last = Math.max(last, job.getFinishTime());
        }
        if (report.getMakespan() < last - TOLERANCE) {
            problems.add("makespan " + report.getMakespan() + " ends before the last job at " + last);
        }
    }

    private static void computeWindowsAreLongEnough(
            SimulationReport report, Map<Integer, SimulationReport.TaskOutcome> successful, List<String> problems) {
        Map<Integer, Double> mipsByVm = new HashMap<Integer, Double>();
        for (PlatformProfile.VmSpec vm : report.getPlatform().getVms()) {
            mipsByVm.put(vm.getId(), vm.getMips());
        }
        double tick = report.getConfig().getCloudSimMinEventIntervalSeconds();
        for (SimulationReport.TaskOutcome task : successful.values()) {
            Double mips = mipsByVm.get(task.getVmId());
            if (mips == null || task.getEffectiveExecutionLengthMi() <= 0) {
                continue;
            }
            double fastestPossible = task.getEffectiveExecutionLengthMi() / maxTierMips(report, task.getVmId(), mips);
            double window = task.getFinishTime() - task.getStartTime();
            if (window < fastestPossible - tick - TOLERANCE) {
                problems.add(
                        "task " + task.getTaskId() + " computes " + task.getEffectiveExecutionLengthMi() + " MI in "
                                + window + " s, faster than the VM's peak speed allows (" + fastestPossible + " s)");
            }
        }
    }

    private static double maxTierMips(SimulationReport report, int vmId, double nominal) {
        for (PlatformProfile.VmSpec vm : report.getPlatform().getVms()) {
            if (vm.getId() == vmId && vm.hasFrequencyTiers()) {
                double best = nominal;
                for (PlatformProfile.FrequencyTier tier : vm.getFrequencyTiers()) {
                    best = Math.max(best, tier.getMips());
                }
                return best;
            }
        }
        return nominal;
    }

    private static void energyIsConserved(SimulationReport report, List<String> problems) {
        if (report.getEnergyAccounting() == null) {
            return;
        }
        double makespan = report.getMakespan();
        double total = 0.0;
        for (Double joules : report.getEnergyAccounting().getVmEnergyJoules().values()) {
            if (joules == null || !Double.isFinite(joules.doubleValue()) || joules.doubleValue() < -TOLERANCE) {
                problems.add("VM energy " + joules + " is not a finite non-negative number");
            } else {
                total += joules.doubleValue();
            }
        }
        if (Math.abs(total - report.getEnergyAccounting().getTotalEnergyJoules()) > 1.0e-6 * Math.max(1.0, total)) {
            problems.add("total energy " + report.getEnergyAccounting().getTotalEnergyJoules()
                    + " differs from the sum of VM energies " + total);
        }
        for (PlatformProfile.VmSpec vm : report.getPlatform().getVms()) {
            if (!vm.hasPowerModel() || vm.hasFrequencyTiers()) {
                continue;
            }
            Double joules = report.getEnergyAccounting().getVmEnergyJoules().get(vm.getId());
            if (joules == null) {
                continue;
            }
            double floor = vm.getIdlePowerWatts() * makespan;
            double ceiling = vm.getMaxPowerWatts() * makespan;
            if (joules.doubleValue() < floor - TOLERANCE || joules.doubleValue() > ceiling + TOLERANCE) {
                problems.add("VM " + vm.getId() + " energy " + joules + " lies outside [P_idle*T, P_max*T] = [" + floor
                        + ", " + ceiling + "]");
            }
            double busy = unionBusySeconds(report, vm.getId());
            double expected = floor + (vm.getMaxPowerWatts() - vm.getIdlePowerWatts()) * busy;
            if (Math.abs(joules.doubleValue() - expected) > 1.0e-6 * Math.max(1.0, expected)) {
                problems.add("VM " + vm.getId() + " energy " + joules
                        + " differs from P_idle*T + (P_max-P_idle)*busy = " + expected + " with busy " + busy + " s");
            }
        }
    }

    private static double unionBusySeconds(SimulationReport report, int vmId) {
        List<double[]> intervals = new ArrayList<double[]>();
        for (SimulationReport.JobOutcome job : report.getJobs()) {
            if (job.getVmId() == vmId && job.getFinishTime() > job.getStartTime()) {
                intervals.add(new double[] {job.getStartTime(), job.getFinishTime()});
            }
        }
        Collections.sort(intervals, Comparator.comparingDouble(interval -> interval[0]));
        double busy = 0.0;
        double coveredUntil = Double.NEGATIVE_INFINITY;
        for (double[] interval : intervals) {
            double start = Math.max(interval[0], coveredUntil);
            if (interval[1] > start) {
                busy += interval[1] - start;
                coveredUntil = interval[1];
            }
        }
        return busy;
    }
}
