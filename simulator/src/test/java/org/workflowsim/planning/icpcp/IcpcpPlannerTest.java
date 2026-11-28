package org.workflowsim.planning.icpcp;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class IcpcpPlannerTest {

    @Test
    void choosesLowestCostFeasibleResourceForTheCriticalPath() {
        IcpcpTask first =
                new IcpcpTask(1, values(1.0, 2.0), Collections.<Integer>emptyList(), Collections.singletonMap(2, 0.0));
        IcpcpTask second = new IcpcpTask(2, values(2.0, 1.0), Collections.singletonList(1), Collections.emptyMap());
        Map<Integer, Double> costs = new LinkedHashMap<Integer, Double>();
        costs.put(0, 10.0);
        costs.put(1, 1.0);

        IcpcpSchedule schedule =
                new IcpcpPlanner(new IcpcpProblem(Arrays.asList(first, second), 3.0, 1.0, costs)).schedule();

        assertEquals(1, schedule.getTaskPlan(1).getVmId());
        assertEquals(1, schedule.getTaskPlan(2).getVmId());
        assertEquals(3.0, schedule.getMakespanSeconds(), 1.0e-9);
        assertEquals(3.0, schedule.getTotalCost(), 1.0e-9);
        assertEquals(1, schedule.getAssignedPaths().size());
        assertEquals(Arrays.asList(1, 2), schedule.getAssignedPaths().get(0));
        assertEquals(0.0, schedule.getMinimumSlackSeconds(), 1.0e-9);
    }

    @Test
    void criticalParentIsTheLatestDataArrivalNotTheSmallestSlack() {
        IcpcpTask t1 = task(1, values(3.0, 3.0), none(), edges(5, 3.0));
        IcpcpTask t2 = task(2, values(2.0, 2.0), none(), edges(3, 2.0, 5, 0.0));
        IcpcpTask t3 = task(3, values(3.0, 3.0), Collections.singletonList(2), edges());
        IcpcpTask t4 = task(4, values(2.0, 2.0), none(), edges(5, 1.0));
        IcpcpTask t5 = task(5, values(3.0, 3.0), Arrays.asList(1, 2, 4), edges());

        IcpcpSchedule schedule = new IcpcpPlanner(
                        new IcpcpProblem(Arrays.asList(t1, t2, t3, t4, t5), 8.0, 1.0, costs(2.0, 1.0)))
                .schedule();

        assertEquals(
                Arrays.asList(Arrays.asList(1, 5), Arrays.asList(4), Arrays.asList(2), Arrays.asList(3)),
                schedule.getAssignedPaths());
        assertPlan(schedule, 1, 1, 2.0, 5.0);
        assertPlan(schedule, 2, 0, 0.0, 2.0);
        assertPlan(schedule, 3, 0, 2.0, 5.0);
        assertPlan(schedule, 4, 1, 0.0, 2.0);
        assertPlan(schedule, 5, 1, 5.0, 8.0);
        assertEquals(8.0, schedule.getMakespanSeconds(), 1.0e-9);
        assertEquals(18.0, schedule.getTotalCost(), 1.0e-9);
        assertEquals(0.0, schedule.getMinimumSlackSeconds(), 1.0e-9);
    }

    @Test
    void equalDataArrivalsChooseTheLowerParentIdAndEqualCostsTheEarlierPosition() {
        IcpcpTask t1 = task(1, values(1.0), none(), edges(3, 0.0));
        IcpcpTask t2 = task(2, values(1.0), none(), edges(3, 0.0));
        IcpcpTask t3 = task(3, values(1.0), Arrays.asList(2, 1), edges());

        IcpcpSchedule schedule = new IcpcpPlanner(
                        new IcpcpProblem(Arrays.asList(t1, t2, t3), 10.0, 1.0, Collections.singletonMap(0, 1.0)))
                .schedule();

        assertEquals(Arrays.asList(Arrays.asList(1, 3), Arrays.asList(2)), schedule.getAssignedPaths());
        assertPlan(schedule, 2, 0, 0.0, 1.0);
        assertPlan(schedule, 1, 0, 1.0, 2.0);
        assertPlan(schedule, 3, 0, 2.0, 3.0);
        assertEquals(3.0, schedule.getTotalCost(), 1.0e-9);
        assertEquals(7.0, schedule.getMinimumSlackSeconds(), 1.0e-9);
    }

    @Test
    void latestFinishTimeRejectsACheaperPathPlacementThatWouldStarveAnUnassignedChild() {
        IcpcpTask t1 = task(1, values(1.0, 3.0), none(), edges(2, 2.0, 3, 3.0));
        IcpcpTask t2 = task(2, values(2.0, 1.0), Collections.singletonList(1), edges());
        IcpcpTask t3 = task(3, values(1.0, 1.0), Collections.singletonList(1), edges());

        IcpcpSchedule schedule =
                new IcpcpPlanner(new IcpcpProblem(Arrays.asList(t1, t2, t3), 5.0, 1.0, costs(3.0, 1.0))).schedule();

        assertEquals(Arrays.asList(Arrays.asList(1, 3), Arrays.asList(2)), schedule.getAssignedPaths());
        assertPlan(schedule, 1, 0, 0.0, 1.0);
        assertPlan(schedule, 3, 0, 1.0, 2.0);
        assertPlan(schedule, 2, 1, 3.0, 4.0);
        assertEquals(4.0, schedule.getMakespanSeconds(), 1.0e-9);
        assertEquals(7.0, schedule.getTotalCost(), 1.0e-9);
        assertEquals(1.0, schedule.getMinimumSlackSeconds(), 1.0e-9);
    }

    @Test
    void sameVmEdgesDropTransferAndCostBillsFromTheFirstStartOnEachVm() {
        IcpcpTask t1 = task(1, values(3.0, 2.0), none(), edges(3, 3.0, 4, 1.0));
        IcpcpTask t2 = task(2, values(3.0, 2.0), none(), edges(3, 1.0));
        IcpcpTask t3 = task(3, values(3.0, 1.0), Arrays.asList(1, 2), edges());
        IcpcpTask t4 = task(4, values(2.0, 2.0), Collections.singletonList(1), edges());

        IcpcpSchedule schedule =
                new IcpcpPlanner(new IcpcpProblem(Arrays.asList(t1, t2, t3, t4), 5.0, 1.0, costs(1.0, 1.0))).schedule();

        assertEquals(
                Arrays.asList(Arrays.asList(1, 3), Arrays.asList(2), Arrays.asList(4)), schedule.getAssignedPaths());
        assertPlan(schedule, 1, 1, 0.0, 2.0);
        assertPlan(schedule, 2, 1, 2.0, 4.0);
        assertPlan(schedule, 3, 1, 4.0, 5.0);
        assertPlan(schedule, 4, 0, 3.0, 5.0);
        assertEquals(5.0, schedule.getMakespanSeconds(), 1.0e-9);
        assertEquals(7.0, schedule.getTotalCost(), 1.0e-9);
        assertEquals(0.0, schedule.getMinimumSlackSeconds(), 1.0e-9);
    }

    @Test
    void failsExplicitlyWhenNoResourceCanMeetTheDeadline() {
        IcpcpTask first =
                new IcpcpTask(1, values(1.0, 2.0), Collections.<Integer>emptyList(), Collections.singletonMap(2, 0.0));
        IcpcpTask second = new IcpcpTask(2, values(2.0, 1.0), Collections.singletonList(1), Collections.emptyMap());
        Map<Integer, Double> costs = new LinkedHashMap<Integer, Double>();
        costs.put(0, 10.0);
        costs.put(1, 1.0);

        assertThrows(
                IllegalArgumentException.class,
                () -> new IcpcpPlanner(new IcpcpProblem(Arrays.asList(first, second), 2.0, 1.0, costs)).schedule());
    }

    @Test
    void schedulesForkJoinAsMultipleCriticalPaths() {
        IcpcpTask first =
                new IcpcpTask(1, values(1.0), Collections.<Integer>emptyList(), new LinkedHashMap<Integer, Double>() {
                    {
                        put(2, 0.0);
                        put(3, 0.0);
                    }
                });
        IcpcpTask second =
                new IcpcpTask(2, values(2.0), Collections.singletonList(1), Collections.singletonMap(4, 0.0));
        IcpcpTask third = new IcpcpTask(3, values(1.0), Collections.singletonList(1), Collections.singletonMap(4, 0.0));
        IcpcpTask fourth = new IcpcpTask(4, values(1.0), Arrays.asList(2, 3), Collections.emptyMap());
        Map<Integer, Double> costs = new LinkedHashMap<Integer, Double>();
        costs.put(0, 1.0);

        IcpcpSchedule schedule = new IcpcpPlanner(
                        new IcpcpProblem(Arrays.asList(first, second, third, fourth), 6.0, 1.0, costs))
                .schedule();

        assertEquals(5.0, schedule.getMakespanSeconds(), 1.0e-9);
        assertEquals(5.0, schedule.getTotalCost(), 1.0e-9);
        assertEquals(Arrays.asList(Arrays.asList(1, 2, 4), Arrays.asList(3)), schedule.getAssignedPaths());
        assertPlan(schedule, 1, 0, 0.0, 1.0);
        assertPlan(schedule, 3, 0, 1.0, 2.0);
        assertPlan(schedule, 2, 0, 2.0, 4.0);
        assertPlan(schedule, 4, 0, 4.0, 5.0);
        assertEquals(1.0, schedule.getMinimumSlackSeconds(), 1.0e-9);
    }

    @Test
    void fanInWithSharedParentInputRemainsFeasible() {
        Map<Integer, Double> childrenA = new LinkedHashMap<Integer, Double>();
        childrenA.put(2, 0.0133333333333);
        childrenA.put(3, 0.0133333333333);
        IcpcpTask first = new IcpcpTask(1, values(1.0, 2.0), Collections.<Integer>emptyList(), childrenA);
        IcpcpTask second = new IcpcpTask(
                2,
                values(2.0666666667, 4.0666666667),
                Collections.singletonList(1),
                Collections.singletonMap(4, 0.0133333333333));
        IcpcpTask third = new IcpcpTask(
                3,
                values(3.0666666667, 6.0666666667),
                Collections.singletonList(1),
                Collections.singletonMap(4, 0.0133333333333));
        IcpcpTask fourth =
                new IcpcpTask(4, values(1.0666666667, 2.0666666667), Arrays.asList(2, 3), Collections.emptyMap());
        Map<Integer, Double> costs = new LinkedHashMap<Integer, Double>();
        costs.put(0, 1.0);
        costs.put(1, 1.0);

        IcpcpSchedule schedule = new IcpcpPlanner(
                        new IcpcpProblem(Arrays.asList(first, second, third, fourth), 1000.0, 1.0, costs, 0.21))
                .schedule();

        assertEquals(Arrays.asList(Arrays.asList(1, 3, 4), Arrays.asList(2)), schedule.getAssignedPaths());
        assertPlan(schedule, 1, 0, 0.21, 1.21);
        assertPlan(schedule, 2, 0, 1.21, 3.2766666667);
        assertPlan(schedule, 3, 0, 3.2766666667, 6.3433333334);
        assertPlan(schedule, 4, 0, 6.3433333334, 7.4100000001);
        assertEquals(8.0, schedule.getTotalCost(), 1.0e-9);
        assertEquals(1000.0 - 7.4100000001, schedule.getMinimumSlackSeconds(), 1.0e-9);
    }

    @Test
    void billingPeriodCostUsesTheDeclaredRatePerSecondForTheWholeRoundedPeriod() {
        IcpcpTask only = new IcpcpTask(
                1,
                Collections.singletonMap(0, 2.0),
                Collections.<Integer>emptyList(),
                Collections.<Integer, Double>emptyMap());

        IcpcpSchedule schedule = new IcpcpPlanner(
                        new IcpcpProblem(Collections.singletonList(only), 2.0, 10.0, Collections.singletonMap(0, 3.0)))
                .schedule();

        assertEquals(30.0, schedule.getTotalCost(), 1.0e-9);
    }

    @Test
    void rejectsCycleInsteadOfReturningPartialSchedule() {
        IcpcpTask first = new IcpcpTask(1, values(1.0), Collections.singletonList(2), Collections.singletonMap(2, 0.0));
        IcpcpTask second =
                new IcpcpTask(2, values(1.0), Collections.singletonList(1), Collections.singletonMap(1, 0.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new IcpcpPlanner(
                        new IcpcpProblem(Arrays.asList(first, second), 5.0, 1.0, Collections.singletonMap(0, 1.0))));
    }

    @Test
    void latestFinishTimesAcceptAPathThatAMakespanCheckWouldReject() {
        Map<Integer, Double> t1 = costs(6.0, 4.0);
        Map<Integer, Double> t2 = costs(4.0, 1.0);
        Map<Integer, Double> t3 = costs(2.0, 3.0);
        Map<Integer, Double> t4 = costs(4.0, 3.0);
        Map<Integer, Double> t5 = costs(3.0, 3.0);
        List<IcpcpTask> tasks = Arrays.asList(
                task(1, t1, none(), edges(2, 2.0)),
                task(2, t2, Collections.singletonList(1), edges(3, 1.0)),
                task(3, t3, Collections.singletonList(2), edges()),
                task(4, t4, none(), edges(5, 3.0)),
                task(5, t5, Collections.singletonList(4), edges()));

        IcpcpSchedule schedule = new IcpcpPlanner(new IcpcpProblem(tasks, 8.0, 1.0, costs(2.0, 1.0))).schedule();

        assertPlan(schedule, 1, 1, 0.0, 4.0);
        assertPlan(schedule, 2, 1, 4.0, 5.0);
        assertPlan(schedule, 3, 1, 5.0, 8.0);
        assertPlan(schedule, 4, 0, 0.0, 4.0);
        assertPlan(schedule, 5, 0, 4.0, 7.0);
        assertEquals(22.0, schedule.getTotalCost(), 1.0e-9);
    }

    private static IcpcpTask task(
            int id, Map<Integer, Double> compute, List<Integer> parents, Map<Integer, Double> tt) {
        return new IcpcpTask(id, compute, parents, tt);
    }

    private static List<Integer> none() {
        return Collections.<Integer>emptyList();
    }

    private static Map<Integer, Double> edges(double... childAndSeconds) {
        Map<Integer, Double> result = new LinkedHashMap<Integer, Double>();
        for (int index = 0; index < childAndSeconds.length; index += 2) {
            result.put((int) childAndSeconds[index], childAndSeconds[index + 1]);
        }
        return result;
    }

    private static Map<Integer, Double> costs(double vm0, double vm1) {
        Map<Integer, Double> result = new LinkedHashMap<Integer, Double>();
        result.put(0, vm0);
        result.put(1, vm1);
        return result;
    }

    private static void assertPlan(IcpcpSchedule schedule, int taskId, int vmId, double start, double finish) {
        IcpcpSchedule.Entry entry = schedule.getTaskPlan(taskId);
        assertEquals(taskId, entry.getTaskId());
        assertEquals(vmId, entry.getVmId());
        assertEquals(start, entry.getStartSeconds(), 1.0e-9);
        assertEquals(finish, entry.getFinishSeconds(), 1.0e-9);
    }

    private static Map<Integer, Double> values(double... numbers) {
        Map<Integer, Double> result = new LinkedHashMap<Integer, Double>();
        for (int index = 0; index < numbers.length; index++) {
            result.put(index, numbers[index]);
        }
        return result;
    }
}
