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

class NacoModelValidationTest {

    @Test
    void geneAcceptsZeroIdentifiersAndRejectsNegativeOnes() {
        NacoGene gene = new NacoGene(0, 0);
        assertEquals(0, gene.getTaskId());
        assertEquals(0, gene.getVmId());
        assertThrows(IllegalArgumentException.class, () -> new NacoGene(-1, 0));
        assertThrows(IllegalArgumentException.class, () -> new NacoGene(0, -1));
    }

    @Test
    void taskAcceptsZeroDataAndRejectsNegativeOrNonFiniteDeclarations() {
        NacoTask task = new NacoTask(0, 0.0, 0.0, compute(1.0), none(), noEdges());
        assertEquals(0, task.getTaskId());
        assertEquals(0.0, task.getInputMegabytes(), 0.0);
        assertEquals(0.0, task.getOutputMegabytes(), 0.0);

        assertThrows(IllegalArgumentException.class, () -> new NacoTask(-1, 0.0, 0.0, compute(1.0), none(), noEdges()));
        assertThrows(IllegalArgumentException.class, () -> new NacoTask(1, -1.0, 0.0, compute(1.0), none(), noEdges()));
        assertThrows(IllegalArgumentException.class, () -> new NacoTask(1, 0.0, -1.0, compute(1.0), none(), noEdges()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new NacoTask(1, Double.POSITIVE_INFINITY, 0.0, compute(1.0), none(), noEdges()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new NacoTask(1, 0.0, Double.NaN, compute(1.0), none(), noEdges()));
        assertThrows(IllegalArgumentException.class, () -> new NacoTask(1, 0.0, 0.0, null, none(), noEdges()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new NacoTask(1, 0.0, 0.0, new LinkedHashMap<Integer, Double>(), none(), noEdges()));
        assertThrows(IllegalArgumentException.class, () -> new NacoTask(1, 0.0, 0.0, compute(1.0), null, noEdges()));
        assertThrows(IllegalArgumentException.class, () -> new NacoTask(1, 0.0, 0.0, compute(1.0), none(), null));
        assertThrows(IllegalArgumentException.class, () -> new NacoTask(1, 0.0, 0.0, compute(0.0), none(), noEdges()));
        assertThrows(IllegalArgumentException.class, () -> new NacoTask(1, 0.0, 0.0, compute(-1.0), none(), noEdges()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new NacoTask(1, 0.0, 0.0, compute(Double.POSITIVE_INFINITY), none(), noEdges()));
    }

    @Test
    void problemListsTasksInAscendingIdOrderAndRejectsDuplicates() {
        NacoTask three = new NacoTask(3, 0.0, 0.0, compute(1.0), none(), noEdges());
        NacoTask one = new NacoTask(1, 0.0, 0.0, compute(1.0), none(), noEdges());
        NacoTask two = new NacoTask(2, 0.0, 0.0, compute(1.0), none(), noEdges());

        NacoDncProblem problem = new NacoDncProblem(Arrays.asList(three, one, two), speed(1.0), speed(1.0));

        List<Integer> ids = new ArrayList<Integer>();
        for (NacoTask task : problem.getTasks()) {
            ids.add(task.getTaskId());
        }
        assertEquals(Arrays.asList(1, 2, 3), ids);
        assertThrows(IllegalArgumentException.class, () -> problem.getTask(4));
        assertThrows(
                IllegalArgumentException.class,
                () -> new NacoDncProblem(Arrays.asList(one, one), speed(1.0), speed(1.0)));
        assertThrows(IllegalArgumentException.class, () -> new NacoDncProblem(null, speed(1.0), speed(1.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new NacoDncProblem(Collections.<NacoTask>emptyList(), speed(1.0), speed(1.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new NacoDncProblem(Collections.singletonList(one), null, speed(1.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new NacoDncProblem(Collections.singletonList(one), speed(1.0), null));
    }

    @Test
    void everyCompatibleVmNeedsAPositiveFiniteNetworkAndDiskSpeed() {
        List<NacoTask> tasks = Collections.singletonList(new NacoTask(1, 0.0, 0.0, compute(1.0), none(), noEdges()));
        Map<Integer, Double> otherVm = Collections.singletonMap(9, 1.0);

        assertThrows(IllegalArgumentException.class, () -> new NacoDncProblem(tasks, otherVm, speed(1.0)));
        assertThrows(IllegalArgumentException.class, () -> new NacoDncProblem(tasks, speed(1.0), otherVm));
        assertThrows(IllegalArgumentException.class, () -> new NacoDncProblem(tasks, speed(0.0), speed(1.0)));
        assertThrows(IllegalArgumentException.class, () -> new NacoDncProblem(tasks, speed(1.0), speed(-1.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new NacoDncProblem(tasks, speed(Double.POSITIVE_INFINITY), speed(1.0)));
        assertThrows(IllegalArgumentException.class, () -> new NacoDncProblem(tasks, speed(1.0), speed(Double.NaN)));
    }

    @Test
    void scheduleLookupOfAnUnplannedTaskFails() {
        NacoDncProblem problem = new NacoDncProblem(
                Collections.singletonList(new NacoTask(1, 0.0, 0.0, compute(1.0), none(), noEdges())),
                speed(1.0),
                speed(1.0));
        NacoSchedule schedule = new NacoDncEvaluator().evaluate(Collections.singletonList(new NacoGene(1, 0)), problem);

        assertThrows(IllegalArgumentException.class, () -> schedule.getTaskPlan(2));
    }

    private static Map<Integer, Double> compute(double seconds) {
        Map<Integer, Double> result = new LinkedHashMap<Integer, Double>();
        result.put(0, seconds);
        return result;
    }

    private static Map<Integer, Double> speed(double value) {
        return Collections.singletonMap(0, value);
    }

    private static List<Integer> none() {
        return Collections.<Integer>emptyList();
    }

    private static Map<Integer, Double> noEdges() {
        return Collections.<Integer, Double>emptyMap();
    }
}
