package org.workflowsim.planning.cawosched;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.workflowsim.planning.cawosched.CaWoSchedGreedyPaperRulesTest.assertStarts;
import static org.workflowsim.planning.cawosched.CaWoSchedGreedyPaperRulesTest.task;
import static org.workflowsim.planning.cawosched.CaWoSchedGreedyPaperRulesTest.windows;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.workflowsim.planning.timed.PostPlanningOptimizer;
import org.workflowsim.platform.PlatformProfile;

class CaWoSchedInputContractTest {

    private static final double EPSILON = 1.0e-9;
    private static final List<PlatformProfile.CarbonWindow> FLAT = windows(0.0, 10.0, 0.0);

    @Test
    void taskRejectsInvalidIdentifiersDurationsPowerAndParents() {
        List<Integer> none = Collections.<Integer>emptyList();
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedTask(-1, 0, 0, 1.0, 0.0, 1.0, none));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedTask(0, -1, 0, 1.0, 0.0, 1.0, none));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedTask(0, 0, -1, 1.0, 0.0, 1.0, none));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedTask(0, 0, 0, 0.0, 0.0, 1.0, none));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedTask(0, 0, 0, Double.NaN, 0.0, 1.0, none));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedTask(0, 0, 0, Double.POSITIVE_INFINITY, 0.0, 1.0, none));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedTask(0, 0, 0, 1.0, -1.0, 1.0, none));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedTask(0, 0, 0, 1.0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, none));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedTask(0, 0, 0, 1.0, 2.0, 1.0, none));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedTask(0, 0, 0, 1.0, 0.0, Double.POSITIVE_INFINITY, none));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedTask(0, 0, 0, 1.0, 0.0, 1.0, null));
    }

    @Test
    void taskAcceptsZeroIdentifiersAndEqualIdleAndActivePower() {
        CaWoSchedTask task = new CaWoSchedTask(0, 0, 0, 0.5, 7.0, 7.0, Collections.<Integer>emptyList());
        assertEquals(0.0, task.getDynamicWatts(), EPSILON);
        CaWoSchedTask other = new CaWoSchedTask(3, 1, 2, 2.0, 10.0, 25.0, Collections.singletonList(0));
        assertEquals(15.0, other.getDynamicWatts(), EPSILON);
        assertEquals(Collections.singletonList(0), other.getParentTaskIds());
    }

    @Test
    void plannerRejectsMissingTasksAndInvalidDeadlines() {
        List<CaWoSchedTask> one = Collections.singletonList(task(1, 0, 0, 1.0, 10.0));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedPlanner(null, FLAT, 10.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedPlanner(Collections.<CaWoSchedTask>emptyList(), FLAT, 10.0));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedPlanner(one, FLAT, 0.0));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedPlanner(one, FLAT, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedPlanner(one, FLAT, Double.POSITIVE_INFINITY));
        CaWoSchedPlanner planner = new CaWoSchedPlanner(one, FLAT, 10.0);
        assertThrows(IllegalArgumentException.class, () -> planner.plan(null));
        assertThrows(IllegalArgumentException.class, () -> planner.plan(null, false, false, false));
    }

    @Test
    void plannerRejectsIncompleteOrMisalignedWindows() {
        List<CaWoSchedTask> one = Collections.singletonList(task(1, 0, 0, 1.0, 10.0));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedPlanner(one, null, 10.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedPlanner(one, Collections.<PlatformProfile.CarbonWindow>emptyList(), 10.0));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedPlanner(one, windows(1.0, 10.0, 0.0), 10.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedPlanner(
                        one,
                        Arrays.asList(
                                new PlatformProfile.CarbonWindow(0.0, 4.0, 0.0),
                                new PlatformProfile.CarbonWindow(5.0, 10.0, 0.0)),
                        10.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedPlanner(
                        one,
                        Arrays.asList(
                                new PlatformProfile.CarbonWindow(0.0, 6.0, 0.0),
                                new PlatformProfile.CarbonWindow(5.0, 10.0, 0.0)),
                        10.0));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedPlanner(one, FLAT, 9.0));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedPlanner(one, FLAT, 11.0));
    }

    @Test
    void plannerRejectsMalformedFixedPlans() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedPlanner(
                        Arrays.asList(task(1, 0, 0, 1.0, 10.0), task(1, 1, 0, 1.0, 10.0)), FLAT, 10.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedPlanner(Collections.singletonList(task(1, 0, 0, 1.0, 10.0, 1)), FLAT, 10.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedPlanner(Collections.singletonList(task(1, 0, 0, 1.0, 10.0, 7)), FLAT, 10.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedPlanner(
                        Arrays.asList(task(1, 0, 0, 1.0, 10.0), task(2, 0, 0, 1.0, 10.0)), FLAT, 10.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedPlanner(
                        Arrays.asList(
                                new CaWoSchedTask(1, 0, 0, 1.0, 5.0, 10.0, Collections.<Integer>emptyList()),
                                new CaWoSchedTask(2, 0, 1, 1.0, 6.0, 10.0, Collections.<Integer>emptyList())),
                        FLAT,
                        10.0));
    }

    @Test
    void plannerRejectsInvalidDeclaredIdlePower() {
        List<CaWoSchedTask> one = Collections.singletonList(task(1, 0, 0, 1.0, 10.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedPlanner(one, FLAT, 10.0, Collections.singletonMap(-1, 1.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedPlanner(one, FLAT, 10.0, Collections.<Integer, Double>singletonMap(0, null)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedPlanner(one, FLAT, 10.0, Collections.singletonMap(0, -1.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedPlanner(one, FLAT, 10.0, Collections.singletonMap(0, Double.NaN)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedPlanner(one, FLAT, 10.0, Collections.singletonMap(0, Double.POSITIVE_INFINITY)));
        CaWoSchedPlan nullDeclared = new CaWoSchedPlanner(
                        Collections.singletonList(
                                new CaWoSchedTask(1, 0, 0, 1.0, 3.0, 10.0, Collections.<Integer>emptyList())),
                        FLAT,
                        10.0,
                        null)
                .planAsap();
        assertEquals(37.0, nullDeclared.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void idlePowerIsCountedOncePerVmEvenWithSeveralTasks() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(
                        new CaWoSchedTask(1, 0, 0, 1.0, 2.0, 2.0, Collections.<Integer>emptyList()),
                        new CaWoSchedTask(2, 0, 1, 1.0, 2.0, 2.0, Collections.<Integer>emptyList()),
                        new CaWoSchedTask(3, 1, 0, 1.0, 3.0, 3.0, Collections.<Integer>emptyList())),
                FLAT,
                10.0);

        assertEquals(50.0, planner.planAsap().getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void tightDeadlineWithZeroSlackIsFeasible() {
        CaWoSchedPlanner planner =
                new CaWoSchedPlanner(Arrays.asList(task(1, 0, 0, 4.0, 10.0), task(2, 1, 0, 6.0, 10.0, 1)), FLAT, 10.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.SLACK, false, true, true);

        assertStarts(plan, 1, 0.0, 2, 4.0);
        assertEquals(10.0, plan.getMakespanSeconds(), EPSILON);
        assertEquals(100.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void asapDecisionOrderIsTheTopologicalOrderNotAScoreOrder() {
        CaWoSchedPlanner planner =
                new CaWoSchedPlanner(Arrays.asList(task(1, 0, 0, 4.0, 10.0), task(2, 1, 0, 1.0, 10.0, 1)), FLAT, 10.0);

        CaWoSchedPlan asap = planner.planAsap();

        assertEquals(Arrays.asList(1, 2), asap.getDecisionOrderTaskIds());
        assertStarts(asap, 1, 0.0, 2, 4.0);
    }

    @Test
    void planExposesEveryTaskPlanAndRejectsUnknownTasks() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(
                        new CaWoSchedTask(4, 2, 0, 3.0, 1.5, 9.5, Collections.<Integer>emptyList()),
                        new CaWoSchedTask(2, 1, 0, 1.0, 2.0, 5.0, Collections.<Integer>emptyList())),
                FLAT,
                10.0);

        CaWoSchedPlan plan = planner.planAsap();

        assertEquals(10.0, plan.getDeadlineSeconds(), EPSILON);
        assertEquals(2, plan.getTaskPlans().size());
        CaWoSchedPlan.TaskPlan first = plan.getTaskPlans().get(0);
        assertEquals(2, first.getTaskId());
        assertEquals(1, first.getVmId());
        assertEquals(2.0, first.getIdleWatts(), EPSILON);
        assertEquals(5.0, first.getActiveWatts(), EPSILON);
        assertEquals(3.0, first.getDynamicWatts(), EPSILON);
        CaWoSchedPlan.TaskPlan second = plan.getTaskPlans().get(1);
        assertEquals(4, second.getTaskId());
        assertEquals(8.0, second.getDynamicWatts(), EPSILON);
        assertThrows(IllegalArgumentException.class, () -> plan.getTaskPlan(3));
    }

    @Test
    void variantFlagsFollowTheirPaperNames() {
        for (CaWoSchedVariant variant : CaWoSchedVariant.values()) {
            String name = variant.name();
            assertEquals(name.startsWith("SLACK"), variant.getScore() == CaWoSchedPlanner.Score.SLACK, name);
            assertEquals(name.contains("_W"), variant.isWeighted(), name);
            assertEquals(name.matches(".*_W?R(_.*)?"), variant.isRefined(), name);
            assertEquals(name.endsWith("_LS"), variant.isLocalSearch(), name);
        }
        assertTrue(CaWoSchedVariant.PRESSURE_WR_LS.isRefined());
        assertFalse(CaWoSchedVariant.PRESSURE_W_LS.isRefined());
    }

    @Test
    void optimizerRequiresAVariantAndAnInitialPlan() {
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedOptimizer(null));
        PostPlanningOptimizer optimizer = CaWoSchedVariant.SLACK.optimizer();
        assertThrows(IllegalArgumentException.class, () -> optimizer.optimize(null));
    }

    @Test
    void declaredIdlePowerCoversVmsWithoutTasks() {
        Map<Integer, Double> declared = new LinkedHashMap<Integer, Double>();
        declared.put(0, 1.0);
        declared.put(5, 2.0);
        CaWoSchedPlanner planner =
                new CaWoSchedPlanner(Collections.singletonList(task(1, 0, 0, 1.0, 10.0)), FLAT, 10.0, declared);

        assertEquals(40.0, planner.planAsap().getCarbonExcessWattSeconds(), EPSILON);
    }
}
