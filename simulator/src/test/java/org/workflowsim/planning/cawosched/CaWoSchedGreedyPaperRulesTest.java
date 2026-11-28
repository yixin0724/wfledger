package org.workflowsim.planning.cawosched;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;
import org.workflowsim.platform.PlatformProfile;

class CaWoSchedGreedyPaperRulesTest {

    private static final double EPSILON = 1.0e-9;

    @Test
    void slackIsLatestMinusEarliestStart() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 0, 4.0, 10.0), task(2, 1, 0, 3.0, 10.0), task(3, 2, 0, 2.0, 10.0, 1)),
                windows(0.0, 8.0, 0.0),
                8.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.SLACK);

        assertEquals(Arrays.asList(1, 3, 2), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 0.0, 2, 0.0, 3, 4.0);
        assertEquals(90.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void pressureIsDurationOverSlackPlusDurationAndPlacedTasksConsumeBudget() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 0, 4.0, 50.0), task(2, 1, 0, 1.0, 20.0), task(3, 2, 0, 1.0, 40.0, 1)),
                windows(0.0, 8.0, 0.0),
                8.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.PRESSURE);

        assertEquals(Arrays.asList(1, 3, 2), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 0.0, 2, 5.0, 3, 4.0);
        assertEquals(260.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void weightedSlackUsesTheReciprocalPowerFactor() {
        CaWoSchedPlan plan = weightedInstance().plan(CaWoSchedPlanner.Score.SLACK, true, false, false);

        assertEquals(Arrays.asList(2, 1, 3), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 1.0, 2, 0.0, 3, 3.0);
        assertEquals(250.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void weightedPressureUsesThePowerFactor() {
        CaWoSchedPlan plan = weightedInstance().plan(CaWoSchedPlanner.Score.PRESSURE, true, false, false);

        assertEquals(Arrays.asList(1, 2, 3), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 0.0, 2, 2.0, 3, 3.0);
        assertEquals(250.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void weightingIsSkippedWhenNoTaskDrawsPower() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 0, 2.0, 0.0), task(2, 1, 0, 6.0, 0.0)), windows(0.0, 10.0, 0.0), 10.0);

        assertEquals(
                Arrays.asList(2, 1),
                planner.plan(CaWoSchedPlanner.Score.SLACK, true, false, false).getDecisionOrderTaskIds());
        assertEquals(
                Arrays.asList(2, 1),
                planner.plan(CaWoSchedPlanner.Score.PRESSURE, true, false, false)
                        .getDecisionOrderTaskIds());
    }

    @Test
    void asapKeepsTopologicalDecisionOrder() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 0, 1.0, 10.0), task(2, 1, 0, 4.0, 10.0, 1)), windows(0.0, 10.0, 0.0), 10.0);

        CaWoSchedPlan asap = planner.planAsap();

        assertEquals(Arrays.asList(1, 2), asap.getDecisionOrderTaskIds());
        assertStarts(asap, 1, 0.0, 2, 1.0);
        assertEquals(50.0, asap.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void boundsAreRecomputedAfterEveryPlacement() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 0, 1.0, 10.0), task(2, 0, 1, 4.0, 10.0)),
                windows(0.0, 1.0, 0.0, 5.0, 100.0, 10.0, 50.0),
                10.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.PRESSURE);

        assertEquals(Arrays.asList(2, 1), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 0.0, 2, 1.0);
        assertEquals(10.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void anUnplacedParentMustFinishBeforeItsAlreadyPlacedChild() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 0, 1.0, 10.0), task(2, 1, 0, 4.0, 10.0, 1)),
                windows(0.0, 3.0, 0.0, 10.0, 100.0),
                10.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.PRESSURE);

        assertEquals(Arrays.asList(2, 1), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 0.0, 2, 3.0);
        assertEquals(10.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void declaredIdlePowerReplacesTaskIdlePowerInTheObjective() {
        CaWoSchedTask task = new CaWoSchedTask(1, 0, 0, 4.0, 10.0, 30.0, Collections.<Integer>emptyList());
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Collections.singletonList(task),
                windows(0.0, 5.0, 0.0, 10.0, 100.0, 15.0, 0.0),
                15.0,
                Collections.singletonMap(0, 4.0));

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.SLACK);

        assertEquals(5.0, plan.getTaskPlan(1).getStartSeconds(), EPSILON);
        assertEquals(40.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void splitIntervalKeepsTheUntouchedPrefixBudget() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 1, 1, 4.0, 30.0), task(2, 0, 2, 1.0, 30.0), task(3, 0, 3, 4.0, 10.0)),
                windows(0.0, 6.0, 0.0, 9.0, 40.0),
                9.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.PRESSURE);

        assertEquals(Arrays.asList(3, 1, 2), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 0.0, 2, 0.0, 3, 1.0);
        assertEquals(190.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void anIntervalTouchedOnlyAtItsBoundaryKeepsItsBudget() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(
                        task(1, 0, 1, 2.0, 30.0),
                        task(2, 1, 2, 4.0, 10.0),
                        task(3, 0, 3, 4.0, 10.0),
                        task(4, 1, 4, 3.0, 30.0)),
                windows(0.0, 4.0, 40.0, 9.0, 20.0, 11.0, 0.0),
                11.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.PRESSURE);

        assertEquals(Arrays.asList(2, 3, 4, 1), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 0.0, 2, 0.0, 3, 4.0, 4, 8.0);
        assertEquals(70.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void refinedBlocksStartingAtAWindowStartStayInsideTheHorizon() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 1, 2.0, 10.0), task(2, 0, 2, 2.0, 20.0), task(3, 0, 3, 1.0, 10.0)),
                windows(0.0, 7.0, 30.0, 12.0, 40.0),
                12.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.SLACK, true, true, false);

        assertEquals(Arrays.asList(2, 1, 3), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 0.0, 2, 7.0, 3, 9.0);
        assertEquals(0.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void refinedIntervalsContainSingleTaskBlockStarts() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 1, 2.0, 30.0), task(2, 0, 2, 4.0, 30.0)),
                windows(0.0, 6.0, 20.0, 11.0, 20.0),
                11.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.PRESSURE, false, true, false);

        assertEquals(Arrays.asList(2, 1), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 0.0, 2, 2.0);
        assertEquals(60.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void refinedIntervalsContainBlocksEndingAtAWindowBoundary() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(
                        task(1, 1, 1, 4.0, 10.0),
                        task(2, 1, 2, 1.0, 20.0),
                        task(3, 1, 3, 1.0, 10.0),
                        task(4, 1, 4, 3.0, 20.0)),
                windows(0.0, 8.0, 20.0, 11.0, 0.0),
                11.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.PRESSURE, false, true, false);

        assertEquals(Arrays.asList(1, 4, 2, 3), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 0.0, 2, 4.0, 3, 5.0, 4, 6.0);
        assertEquals(20.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void backwardBlockStartsIncludeTheFirstTaskOfTheBlock() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(
                        task(1, 0, 3, 4.0, 10.0),
                        task(2, 0, 1, 2.0, 10.0),
                        task(3, 0, 0, 1.0, 20.0),
                        task(4, 0, 2, 3.0, 30.0)),
                windows(0.0, 2.0, 40.0, 12.0, 30.0),
                12.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.PRESSURE, false, true, false);

        assertEquals(Arrays.asList(1, 4, 2, 3), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 6.0, 2, 1.0, 3, 0.0, 4, 3.0);
        assertEquals(0.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void heuristicRefinementIsLimitedToBlocksOfThreeTasks() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(
                        task(1, 1, 1, 2.0, 30.0),
                        task(2, 1, 2, 2.0, 20.0),
                        task(3, 1, 3, 2.0, 20.0),
                        task(4, 1, 4, 4.0, 30.0)),
                windows(0.0, 9.0, 30.0, 11.0, 20.0),
                11.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.PRESSURE, false, true, false);

        assertEquals(Arrays.asList(4, 1, 2, 3), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 0.0, 2, 2.0, 3, 4.0, 4, 7.0);
        assertEquals(20.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void refinedBlocksFollowPerVmOrderRatherThanTaskIds() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 1, 1, 3.0, 30.0), task(2, 1, 0, 2.0, 10.0)),
                windows(0.0, 9.0, 10.0, 10.0, 30.0),
                10.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.PRESSURE, false, true, false);

        assertEquals(Arrays.asList(1, 2), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 2.0, 2, 0.0);
        assertEquals(60.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void refinedBlocksAreAnchoredAtWindowEndsAsWellAsStarts() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(
                        task(1, 1, 3, 3.0, 10.0),
                        task(2, 1, 0, 1.0, 10.0),
                        task(3, 1, 2, 1.0, 20.0),
                        task(4, 1, 1, 3.0, 10.0)),
                windows(0.0, 3.0, 0.0, 9.0, 10.0),
                9.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.SLACK, false, true, false);

        assertEquals(Arrays.asList(1, 2, 3, 4), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 5.0, 2, 0.0, 3, 4.0, 4, 1.0);
        assertEquals(40.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void refinedSplitDoesNotChargeAnIntervalTheTaskOnlyTouches() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 1, 0, 2.0, 30.0), task(2, 1, 1, 2.0, 30.0)),
                windows(0.0, 2.0, 0.0, 3.0, 20.0, 5.0, 40.0),
                5.0);

        CaWoSchedPlan plan = planner.plan(CaWoSchedPlanner.Score.PRESSURE, false, true, false);

        assertEquals(Arrays.asList(1, 2), plan.getDecisionOrderTaskIds());
        assertStarts(plan, 1, 0.0, 2, 3.0);
        assertEquals(60.0, plan.getCarbonExcessWattSeconds(), EPSILON);
    }

    private static CaWoSchedPlanner weightedInstance() {
        return new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 0, 2.0, 50.0), task(2, 1, 0, 1.0, 100.0), task(3, 2, 0, 5.0, 10.0, 1)),
                windows(0.0, 16.0, 0.0),
                16.0);
    }

    static CaWoSchedTask task(int id, int vm, int order, double duration, double active, Integer... parents) {
        return new CaWoSchedTask(id, vm, order, duration, 0.0, active, Arrays.asList(parents));
    }

    static List<PlatformProfile.CarbonWindow> windows(double start, double... endsAndGreen) {
        List<PlatformProfile.CarbonWindow> result = new ArrayList<PlatformProfile.CarbonWindow>();
        double cursor = start;
        for (int index = 0; index < endsAndGreen.length; index += 2) {
            result.add(new PlatformProfile.CarbonWindow(cursor, endsAndGreen[index], endsAndGreen[index + 1]));
            cursor = endsAndGreen[index];
        }
        return result;
    }

    static void assertStarts(CaWoSchedPlan plan, double... idsAndStarts) {
        Map<Integer, Double> expected = new TreeMap<Integer, Double>();
        Map<Integer, Double> actual = new TreeMap<Integer, Double>();
        for (int index = 0; index < idsAndStarts.length; index += 2) {
            int id = (int) idsAndStarts[index];
            expected.put(id, idsAndStarts[index + 1]);
            actual.put(id, plan.getTaskPlan(id).getStartSeconds());
        }
        assertEquals(expected, actual);
    }
}
