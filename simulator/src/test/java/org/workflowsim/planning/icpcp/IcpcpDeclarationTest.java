package org.workflowsim.planning.icpcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class IcpcpDeclarationTest {

    @Test
    void taskAcceptsTheZeroBoundariesItDeclaresLegal() {
        IcpcpTask task = new IcpcpTask(0, one(1.0), none(), Collections.singletonMap(1, 0.0));

        assertEquals(0, task.getTaskId());
        assertEquals(0.0, task.getCommunicationSecondsByChild().get(1), 0.0);
    }

    @Test
    void taskRejectsNegativeIdsMissingMapsAndNonPositiveOrNonFiniteTimes() {
        assertThrows(IllegalArgumentException.class, () -> new IcpcpTask(-1, one(1.0), none(), edges()));
        assertThrows(IllegalArgumentException.class, () -> new IcpcpTask(1, null, none(), edges()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new IcpcpTask(1, Collections.<Integer, Double>emptyMap(), none(), edges()));
        assertThrows(IllegalArgumentException.class, () -> new IcpcpTask(1, one(1.0), null, edges()));
        assertThrows(IllegalArgumentException.class, () -> new IcpcpTask(1, one(1.0), none(), null));
        assertThrows(IllegalArgumentException.class, () -> new IcpcpTask(1, one(0.0), none(), edges()));
        assertThrows(
                IllegalArgumentException.class, () -> new IcpcpTask(1, one(Double.POSITIVE_INFINITY), none(), edges()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new IcpcpTask(1, one(1.0), none(), Collections.singletonMap(2, -1.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new IcpcpTask(1, one(1.0), none(), Collections.singletonMap(2, Double.NaN)));
    }

    @Test
    void problemAcceptsAZeroVmRateAndAZeroWorkflowStart() {
        IcpcpProblem problem = new IcpcpProblem(single(), 1.0, 1.0, Collections.singletonMap(0, 0.0), 0.0);

        assertEquals(0.0, problem.getVmCostPerSecond(0), 0.0);
        assertEquals(0.0, problem.getWorkflowStartSeconds(), 0.0);
    }

    @Test
    void problemRejectsEveryInvalidDeadlineBillingRateOrStartDeclaration() {
        Map<Integer, Double> rate = Collections.singletonMap(0, 1.0);
        assertThrows(IllegalArgumentException.class, () -> new IcpcpProblem(null, 1.0, 1.0, rate));
        assertThrows(
                IllegalArgumentException.class,
                () -> new IcpcpProblem(Collections.<IcpcpTask>emptyList(), 1.0, 1.0, rate));
        assertThrows(IllegalArgumentException.class, () -> new IcpcpProblem(single(), 0.0, 1.0, rate));
        assertThrows(
                IllegalArgumentException.class, () -> new IcpcpProblem(single(), Double.POSITIVE_INFINITY, 1.0, rate));
        assertThrows(IllegalArgumentException.class, () -> new IcpcpProblem(single(), 1.0, 0.0, rate));
        assertThrows(
                IllegalArgumentException.class, () -> new IcpcpProblem(single(), 1.0, Double.POSITIVE_INFINITY, rate));
        assertThrows(IllegalArgumentException.class, () -> new IcpcpProblem(single(), 1.0, 1.0, null));
        assertThrows(
                IllegalArgumentException.class,
                () -> new IcpcpProblem(single(), 1.0, 1.0, Collections.<Integer, Double>emptyMap()));
        assertThrows(IllegalArgumentException.class, () -> new IcpcpProblem(single(), 1.0, 1.0, rate, -1.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new IcpcpProblem(single(), 1.0, 1.0, rate, Double.POSITIVE_INFINITY));
        assertThrows(
                IllegalArgumentException.class,
                () -> new IcpcpProblem(single(), 1.0, 1.0, Collections.singletonMap(1, 1.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new IcpcpProblem(single(), 1.0, 1.0, Collections.singletonMap(0, -1.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new IcpcpProblem(single(), 1.0, 1.0, Collections.singletonMap(0, Double.NaN)));
    }

    @Test
    void problemRejectsDuplicateTaskIdsAndUnknownLookups() {
        List<IcpcpTask> duplicate =
                Arrays.asList(new IcpcpTask(1, one(1.0), none(), edges()), new IcpcpTask(1, one(2.0), none(), edges()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new IcpcpProblem(duplicate, 1.0, 1.0, Collections.singletonMap(0, 1.0)));

        IcpcpProblem problem = new IcpcpProblem(single(), 1.0, 1.0, Collections.singletonMap(0, 1.0));
        assertThrows(IllegalArgumentException.class, () -> problem.getTask(2));
    }

    @Test
    void problemListsTasksAndVmsInAscendingIdOrderWhateverTheDeclarationOrder() {
        Map<Integer, Double> rates = new LinkedHashMap<Integer, Double>();
        rates.put(1, 1.0);
        rates.put(0, 1.0);
        IcpcpProblem problem = new IcpcpProblem(
                Arrays.asList(new IcpcpTask(2, one(1.0), none(), edges()), new IcpcpTask(1, one(1.0), none(), edges())),
                5.0,
                1.0,
                rates);

        assertEquals(2, problem.getTasks().size());
        assertEquals(1, problem.getTasks().get(0).getTaskId());
        assertEquals(2, problem.getTasks().get(1).getTaskId());
        assertEquals(Arrays.asList(0, 1), problem.getVmIds());
    }

    @Test
    void equalIncrementalCostChoosesTheLowerVmIdEvenWhenItIsDeclaredLast() {
        Map<Integer, Double> compute = new LinkedHashMap<Integer, Double>();
        compute.put(1, 2.0);
        compute.put(0, 2.0);
        Map<Integer, Double> rates = new LinkedHashMap<Integer, Double>();
        rates.put(1, 1.0);
        rates.put(0, 1.0);

        IcpcpSchedule schedule = new IcpcpPlanner(new IcpcpProblem(
                        Collections.singletonList(new IcpcpTask(1, compute, none(), edges())), 5.0, 1.0, rates))
                .schedule();

        assertEquals(0, schedule.getTaskPlan(1).getVmId());
        assertThrows(IllegalArgumentException.class, () -> schedule.getTaskPlan(2));
    }

    @Test
    void plannerRejectsAMissingProblemAndAnUnknownParent() {
        assertThrows(IllegalArgumentException.class, () -> new IcpcpPlanner(null));
        IcpcpTask orphan = new IcpcpTask(1, one(1.0), Collections.singletonList(9), edges());
        assertThrows(
                IllegalArgumentException.class,
                () -> new IcpcpPlanner(new IcpcpProblem(
                        Collections.singletonList(orphan), 5.0, 1.0, Collections.singletonMap(0, 1.0))));
    }

    private static List<IcpcpTask> single() {
        return Collections.singletonList(new IcpcpTask(1, one(1.0), none(), edges()));
    }

    private static Map<Integer, Double> one(double seconds) {
        return Collections.singletonMap(0, seconds);
    }

    private static List<Integer> none() {
        return Collections.<Integer>emptyList();
    }

    private static Map<Integer, Double> edges() {
        return Collections.<Integer, Double>emptyMap();
    }
}
