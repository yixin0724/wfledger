package org.workflowsim.planning.naco;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class NacoDncEvaluatorContractTest {

    private final NacoDncEvaluator evaluator = new NacoDncEvaluator();

    @Test
    void sameVmEdgeIsChargedAtDiskSpeedNotTheSlowerNetworkSpeed() {
        NacoTask parent = new NacoTask(1, 0.0, 0.0, vms(1.0, 1.0), none(), Collections.singletonMap(2, 100.0));
        NacoTask child = new NacoTask(2, 0.0, 0.0, vms(1.0, 1.0), Collections.singletonList(1), noEdges());
        NacoDncProblem problem = new NacoDncProblem(Arrays.asList(parent, child), both(100.0), both(1000.0));

        NacoSchedule sameVm = evaluator.evaluate(Arrays.asList(new NacoGene(1, 0), new NacoGene(2, 0)), problem);
        NacoSchedule crossVm = evaluator.evaluate(Arrays.asList(new NacoGene(1, 0), new NacoGene(2, 1)), problem);

        assertEquals(1.0, sameVm.getTaskPlan(2).getStartSeconds(), 1.0e-12);
        assertEquals(2.1, sameVm.getTaskPlan(2).getFinishSeconds(), 1.0e-12);
        assertEquals(3.0, crossVm.getTaskPlan(2).getFinishSeconds(), 1.0e-12);
    }

    @Test
    void childBeforeParentIsRejectedAsNonTopological() {
        NacoTask parent = new NacoTask(1, 0.0, 0.0, vms(1.0, 1.0), none(), Collections.singletonMap(2, 0.0));
        NacoTask child = new NacoTask(2, 0.0, 0.0, vms(1.0, 1.0), Collections.singletonList(1), noEdges());
        NacoDncProblem problem = new NacoDncProblem(Arrays.asList(parent, child), both(1.0), both(1.0));

        IllegalArgumentException error = assertThrows(
                IllegalArgumentException.class,
                () -> evaluator.evaluate(Arrays.asList(new NacoGene(2, 0), new NacoGene(1, 0)), problem));
        assertEquals("NACO chromosome is not topological at task 2", error.getMessage());
    }

    @Test
    void repeatedTaskIsRejectedEvenWhenTheLengthFits() {
        NacoTask first = new NacoTask(1, 0.0, 0.0, vms(1.0, 1.0), none(), noEdges());
        NacoTask second = new NacoTask(2, 0.0, 0.0, vms(1.0, 1.0), none(), noEdges());
        NacoDncProblem problem = new NacoDncProblem(Arrays.asList(first, second), both(1.0), both(1.0));

        IllegalArgumentException repeated = assertThrows(
                IllegalArgumentException.class,
                () -> evaluator.evaluate(Arrays.asList(new NacoGene(1, 0), new NacoGene(1, 1)), problem));
        assertEquals("NACO chromosome repeats a task", repeated.getMessage());
        IllegalArgumentException tooLong = assertThrows(
                IllegalArgumentException.class,
                () -> evaluator.evaluate(
                        Arrays.asList(new NacoGene(1, 0), new NacoGene(2, 0), new NacoGene(1, 1)), problem));
        assertEquals("NACO chromosome has an invalid length", tooLong.getMessage());
        assertThrows(IllegalArgumentException.class, () -> evaluator.evaluate(null, problem));
    }

    @Test
    void heftSeedFollowsUpwardRankWithMeanComputeAndMeanNetworkSpeed() {
        NacoTask t1 = new NacoTask(1, 0.0, 0.0, vms(1.0, 2.0), none(), Collections.singletonMap(3, 200.0));
        NacoTask t2 = new NacoTask(2, 0.0, 0.0, vms(4.0, 1.5), none(), Collections.singletonMap(4, 100.0));
        NacoTask t3 = new NacoTask(3, 0.0, 0.0, vms(3.0, 2.0), Collections.singletonList(1), noEdges());
        NacoTask t4 = new NacoTask(4, 0.0, 0.0, vms(6.0, 3.5), Collections.singletonList(2), noEdges());
        NacoDncProblem problem = new NacoDncProblem(Arrays.asList(t1, t2, t3, t4), both(100.0), both(1000.0));

        NacoSchedule schedule = evaluator.heft(problem);

        assertEquals(Arrays.asList(2, 1, 4, 3), taskOrder(schedule));
        assertEquals(1, schedule.getTaskPlan(2).getVmId());
        assertEquals(0, schedule.getTaskPlan(1).getVmId());
        assertEquals(1, schedule.getTaskPlan(4).getVmId());
        assertEquals(0, schedule.getTaskPlan(3).getVmId());
        assertEquals(1.5, schedule.getTaskPlan(2).getFinishSeconds(), 1.0e-12);
        assertEquals(1.0, schedule.getTaskPlan(1).getFinishSeconds(), 1.0e-12);
        assertEquals(5.1, schedule.getTaskPlan(4).getFinishSeconds(), 1.0e-12);
        assertEquals(4.2, schedule.getTaskPlan(3).getFinishSeconds(), 1.0e-12);
        assertEquals(5.1, schedule.getMakespanSeconds(), 1.0e-12);
    }

    @Test
    void heftPlacementBreaksEqualFinishTimesTowardTheLowerVmId() {
        Map<Integer, Double> highFirst = new LinkedHashMap<Integer, Double>();
        highFirst.put(5, 2.0);
        highFirst.put(2, 2.0);
        Map<Integer, Double> lowFirst = new LinkedHashMap<Integer, Double>();
        lowFirst.put(2, 2.0);
        lowFirst.put(5, 2.0);
        Map<Integer, Double> speeds = new LinkedHashMap<Integer, Double>();
        speeds.put(2, 1.0);
        speeds.put(5, 1.0);

        for (Map<Integer, Double> compute : Arrays.asList(highFirst, lowFirst)) {
            NacoDncProblem problem = new NacoDncProblem(
                    Collections.singletonList(new NacoTask(1, 0.0, 0.0, compute, none(), noEdges())), speeds, speeds);
            NacoSchedule schedule = evaluator.heft(problem);
            assertEquals(2, schedule.getTaskPlan(1).getVmId(), compute.keySet().toString());
            assertEquals(2.0, schedule.getMakespanSeconds(), 1.0e-12);
        }
    }

    @Test
    void heftRejectsUnknownChildrenAndCycles() {
        NacoTask dangling = new NacoTask(1, 0.0, 0.0, vms(1.0, 1.0), none(), Collections.singletonMap(9, 0.0));
        NacoDncProblem unknownChild = new NacoDncProblem(Collections.singletonList(dangling), both(1.0), both(1.0));
        NacoTask first = new NacoTask(
                1, 0.0, 0.0, vms(1.0, 1.0), Collections.singletonList(2), Collections.singletonMap(2, 0.0));
        NacoTask second = new NacoTask(
                2, 0.0, 0.0, vms(1.0, 1.0), Collections.singletonList(1), Collections.singletonMap(1, 0.0));
        NacoDncProblem cycle = new NacoDncProblem(Arrays.asList(first, second), both(1.0), both(1.0));

        IllegalArgumentException unknown =
                assertThrows(IllegalArgumentException.class, () -> evaluator.heft(unknownChild));
        assertEquals("NACO task graph references unknown child 9", unknown.getMessage());
        IllegalArgumentException cyclic = assertThrows(IllegalArgumentException.class, () -> evaluator.heft(cycle));
        assertEquals("NACO task graph contains a cycle", cyclic.getMessage());
    }

    private static List<Integer> taskOrder(NacoSchedule schedule) {
        List<Integer> order = new ArrayList<Integer>();
        for (NacoSchedule.Entry entry : schedule.getTaskPlans()) {
            order.add(entry.getTaskId());
        }
        return order;
    }

    private static Map<Integer, Double> vms(double first, double second) {
        Map<Integer, Double> result = new LinkedHashMap<Integer, Double>();
        result.put(0, first);
        result.put(1, second);
        return result;
    }

    private static Map<Integer, Double> both(double value) {
        return vms(value, value);
    }

    private static List<Integer> none() {
        return Collections.<Integer>emptyList();
    }

    private static Map<Integer, Double> noEdges() {
        return Collections.<Integer, Double>emptyMap();
    }
}
