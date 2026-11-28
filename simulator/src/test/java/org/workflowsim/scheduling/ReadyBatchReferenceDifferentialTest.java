package org.workflowsim.scheduling;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.cloudbus.cloudsim.Cloudlet;
import org.cloudbus.cloudsim.CloudletSchedulerSpaceShared;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.workflowsim.CondorVM;
import org.workflowsim.Task;

class ReadyBatchReferenceDifferentialTest {

    @ParameterizedTest
    @ValueSource(strings = {"MINMIN", "MAXMIN", "MCT"})
    void idlePoolBatchesMatchTheLiteratureDefinitionWithLateBinding(String algorithm) throws Exception {
        Random random = new Random(7L);
        for (int trial = 0; trial < 1500; trial++) {
            int jobs = 1 + random.nextInt(7);
            int vmCount = 1 + random.nextInt(4);
            long[] lengths = new long[jobs];
            double[] mips = new double[vmCount];
            for (int job = 0; job < jobs; job++) {
                lengths[job] = 100L * (1 + random.nextInt(40));
            }
            for (int vm = 0; vm < vmCount; vm++) {
                mips[vm] = 250.0 * (1 + random.nextInt(6));
            }
            BaseSchedulingAlgorithm scheduler = algorithm.equals("MINMIN")
                    ? new ReadyBatchMinMinSchedulingAlgorithm()
                    : algorithm.equals("MAXMIN")
                            ? new ReadyBatchMaxMinSchedulingAlgorithm()
                            : new ReadyBatchMCTSchedulingAlgorithm();
            List<Cloudlet> cloudlets = new ArrayList<Cloudlet>();
            for (int job = 0; job < jobs; job++) {
                cloudlets.add(new Task(job + 1, lengths[job]));
            }
            List<CondorVM> vms = new ArrayList<CondorVM>();
            for (int vm = 0; vm < vmCount; vm++) {
                vms.add(new CondorVM(vm, 0, mips[vm], 1, 512, 1000, 10000, "Xen", new CloudletSchedulerSpaceShared()));
            }
            scheduler.setCloudletList(cloudlets);
            scheduler.setVmList(vms);
            scheduler.run();

            Map<Integer, Integer> actual = new LinkedHashMap<Integer, Integer>();
            for (Object item : scheduler.getScheduledList()) {
                Cloudlet cloudlet = (Cloudlet) item;
                actual.put(cloudlet.getCloudletId(), cloudlet.getVmId());
            }
            assertEquals(reference(algorithm, lengths, mips), actual, algorithm + " trial " + trial);
        }
    }

    private static Map<Integer, Integer> reference(String algorithm, long[] lengths, double[] mips) {
        double[] ready = new double[mips.length];
        List<Integer> unassigned = new ArrayList<Integer>();
        for (int job = 0; job < lengths.length; job++) {
            unassigned.add(job);
        }
        List<int[]> sequence = new ArrayList<int[]>();
        while (!unassigned.isEmpty()) {
            int chosenJob = -1;
            int chosenVm = -1;
            double chosenCompletion = 0.0;
            for (int job : algorithm.equals("MCT") ? Collections.singletonList(unassigned.get(0)) : unassigned) {
                int bestVm = 0;
                double best = ready[0] + lengths[job] / mips[0];
                for (int vm = 1; vm < mips.length; vm++) {
                    double completion = ready[vm] + lengths[job] / mips[vm];
                    if (completion < best) {
                        best = completion;
                        bestVm = vm;
                    }
                }
                boolean better = chosenJob < 0
                        || (algorithm.equals("MAXMIN") ? best > chosenCompletion : best < chosenCompletion);
                if (better) {
                    chosenJob = job;
                    chosenVm = bestVm;
                    chosenCompletion = best;
                }
            }
            sequence.add(new int[] {chosenJob, chosenVm});
            ready[chosenVm] = chosenCompletion;
            unassigned.remove(Integer.valueOf(chosenJob));
        }
        Map<Integer, Integer> firstOnVm = new LinkedHashMap<Integer, Integer>();
        Map<Integer, Integer> dispatched = new LinkedHashMap<Integer, Integer>();
        for (int[] step : sequence) {
            if (!firstOnVm.containsKey(step[1])) {
                firstOnVm.put(step[1], step[0]);
                dispatched.put(step[0] + 1, step[1]);
            }
        }
        return dispatched;
    }
}
