package org.workflowsim.planning.cawosched;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.workflowsim.planning.cawosched.CaWoSchedGreedyPaperRulesTest.assertStarts;
import static org.workflowsim.planning.cawosched.CaWoSchedGreedyPaperRulesTest.task;
import static org.workflowsim.planning.cawosched.CaWoSchedGreedyPaperRulesTest.windows;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.jupiter.api.Test;

class CaWoSchedLocalSearchAndExactTest {

    private static final double EPSILON = 1.0e-9;

    @Test
    void localSearchMovesOnlyToLegalStartsThatRespectDependenciesAndTheDeadline() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 1, 1, 1.0, 10.0), task(2, 0, 2, 2.0, 30.0), task(3, 1, 3, 3.0, 30.0)),
                windows(0.0, 6.0, 10.0, 7.0, 0.0),
                7.0);

        CaWoSchedPlan greedy = planner.plan(CaWoSchedPlanner.Score.PRESSURE);
        CaWoSchedPlan improved = planner.plan(CaWoSchedPlanner.Score.PRESSURE, false, false, true);

        assertStarts(greedy, 1, 0.0, 2, 0.0, 3, 1.0);
        assertEquals(120.0, greedy.getCarbonExcessWattSeconds(), EPSILON);
        assertStarts(improved, 1, 0.0, 2, 4.0, 3, 1.0);
        assertEquals(100.0, improved.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void localSearchAcceptsAStrictlyBetterMoveAfterADependentTask() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 1, 1.0, 30.0), task(2, 1, 2, 2.0, 30.0), task(3, 0, 3, 2.0, 10.0, 1)),
                windows(0.0, 1.0, 30.0, 2.0, 30.0, 8.0, 10.0),
                8.0);

        CaWoSchedPlan greedy = planner.plan(CaWoSchedPlanner.Score.PRESSURE);
        CaWoSchedPlan improved = planner.plan(CaWoSchedPlanner.Score.PRESSURE, false, false, true);

        assertStarts(greedy, 1, 0.0, 2, 0.0, 3, 1.0);
        assertEquals(40.0, greedy.getCarbonExcessWattSeconds(), EPSILON);
        assertStarts(improved, 1, 0.0, 2, 0.0, 3, 2.0);
        assertEquals(30.0, improved.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void localSearchRejectsMovesThatStartBeforeAParentFinishes() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 1, 3.0, 20.0), task(2, 0, 2, 2.0, 30.0), task(3, 0, 3, 2.0, 20.0, 1)),
                windows(0.0, 2.0, 0.0, 3.0, 20.0, 5.0, 0.0, 8.0, 30.0),
                8.0);

        CaWoSchedPlan improved = planner.plan(CaWoSchedPlanner.Score.SLACK, false, false, true);

        assertStarts(improved, 1, 0.0, 2, 3.0, 3, 5.0);
        assertEquals(100.0, improved.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void localSearchKeepsCrossVmDependenciesWhenAnEarlierStartWouldBeGreener() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 0, 3.0, 20.0), task(2, 1, 0, 1.0, 30.0, 1)),
                windows(0.0, 3.0, 40.0, 6.0, 10.0),
                6.0);

        CaWoSchedPlan improved = planner.plan(CaWoSchedPlanner.Score.SLACK, false, false, true);

        assertStarts(improved, 1, 0.0, 2, 3.0);
        assertEquals(20.0, improved.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void localSearchPrefersTheEarliestOfEquallyCheapStarts() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 0, 2.0, 10.0), task(2, 1, 0, 1.0, 10.0), task(3, 1, 1, 2.0, 20.0)),
                windows(0.0, 1.0, 0.0, 2.0, 20.0, 4.0, 0.0, 7.0, 30.0),
                7.0);

        CaWoSchedPlan greedy = planner.plan(CaWoSchedPlanner.Score.SLACK);
        CaWoSchedPlan improved = planner.plan(CaWoSchedPlanner.Score.SLACK, false, false, true);

        assertStarts(greedy, 1, 1.0, 2, 4.0, 3, 5.0);
        assertEquals(10.0, greedy.getCarbonExcessWattSeconds(), EPSILON);
        assertStarts(improved, 1, 4.0, 2, 4.0, 3, 5.0);
        assertEquals(0.0, improved.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void localSearchKeepsTheGreedyStartWhenAMoveOnlyTiesTheCost() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 1, 1, 1.0, 10.0), task(2, 0, 2, 2.0, 20.0)),
                windows(0.0, 2.0, 20.0, 4.0, 10.0, 5.0, 20.0, 6.0, 0.0),
                6.0);

        CaWoSchedPlan improved = planner.plan(CaWoSchedPlanner.Score.PRESSURE, false, false, true);

        assertStarts(improved, 1, 4.0, 2, 0.0);
        assertEquals(0.0, improved.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void localSearchVisitsProcessorsByPowerAndTasksLeftToRight() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 1, 2.0, 30.0), task(2, 0, 2, 1.0, 30.0), task(3, 1, 3, 2.0, 30.0)),
                windows(0.0, 1.0, 20.0, 2.0, 20.0, 3.0, 20.0, 5.0, 30.0),
                5.0);

        CaWoSchedPlan greedy = planner.plan(CaWoSchedPlanner.Score.SLACK);
        CaWoSchedPlan improved = planner.plan(CaWoSchedPlanner.Score.SLACK, false, false, true);

        assertStarts(greedy, 1, 0.0, 2, 3.0, 3, 2.0);
        assertEquals(60.0, greedy.getCarbonExcessWattSeconds(), EPSILON);
        assertStarts(improved, 1, 0.0, 2, 4.0, 3, 2.0);
        assertEquals(30.0, improved.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void localSearchTakesTheFirstImprovingUnitStepAndReachesTheOptimum() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 0, 1.0, 20.0), task(2, 1, 0, 3.0, 20.0)),
                windows(0.0, 2.0, 10.0, 4.0, 20.0, 5.0, 40.0, 6.0, 10.0, 7.0, 0.0),
                7.0);

        CaWoSchedPlan greedy = planner.plan(CaWoSchedPlanner.Score.SLACK);
        CaWoSchedPlan improved = planner.plan(CaWoSchedPlanner.Score.SLACK, false, false, true);

        assertStarts(greedy, 1, 2.0, 2, 4.0);
        assertEquals(30.0, greedy.getCarbonExcessWattSeconds(), EPSILON);
        assertStarts(improved, 1, 4.0, 2, 2.0);
        assertEquals(
                0.0,
                improved.getCarbonExcessWattSeconds(),
                EPSILON,
                "paper 5.3: (2,4) -> (2,2) at 20 -> (0,2) at 10 -> (4,2) at 0; best-interval-start search stops at 10");
    }

    @Test
    void exactPlanKeepsTheCheapestPrefixForEachFinishTime() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 0, 2.0, 10.0), task(2, 0, 1, 2.0, 10.0)),
                windows(0.0, 3.0, 0.0, 4.0, 10.0, 6.0, 10.0),
                6.0);

        assertEquals(10.0, planner.planExactSingleProcessor().getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void exactPlanFollowsTheFixedOrderRatherThanTaskIds() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 1, 1.0, 10.0), task(2, 0, 0, 2.0, 10.0)),
                windows(0.0, 2.0, 10.0, 4.0, 0.0, 5.0, 10.0),
                5.0);

        CaWoSchedPlan exact = planner.planExactSingleProcessor();

        assertEquals(Arrays.asList(2, 1), exact.getDecisionOrderTaskIds());
        assertStarts(exact, 1, 4.0, 2, 0.0);
        assertEquals(0.0, exact.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void exactPlanUsesRefinedCandidatesForNonIntegralInstances() {
        CaWoSchedPlanner planner = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 0, 0.5, 10.0), task(2, 0, 1, 0.5, 10.0)),
                windows(0.0, 1.5, 0.0, 2.5, 100.0, 3.0, 0.0),
                3.0);

        CaWoSchedPlan exact = planner.planExactSingleProcessor();

        assertStarts(exact, 1, 1.5, 2, 2.0);
        assertEquals(0.0, exact.getCarbonExcessWattSeconds(), EPSILON);
    }

    @Test
    void exactPlanRejectsUnsupportedOrInfeasibleInstances() {
        List<CaWoSchedTask> seven = new ArrayList<CaWoSchedTask>();
        for (int index = 0; index < 7; index++) {
            seven.add(task(index + 1, 0, index, 1.0, 10.0));
        }
        CaWoSchedPlanner tooMany = new CaWoSchedPlanner(seven, windows(0.0, 10.0, 0.0), 10.0);
        assertThrows(IllegalArgumentException.class, tooMany::planExactSingleProcessor);

        List<CaWoSchedTask> six = new ArrayList<CaWoSchedTask>(seven.subList(0, 6));
        CaWoSchedPlan exactSix = new CaWoSchedPlanner(six, windows(0.0, 10.0, 0.0), 10.0).planExactSingleProcessor();
        assertEquals(60.0, exactSix.getCarbonExcessWattSeconds(), EPSILON);

        CaWoSchedPlanner twoVms = new CaWoSchedPlanner(
                Arrays.asList(task(1, 0, 0, 1.0, 10.0), task(2, 1, 0, 1.0, 10.0)), windows(0.0, 5.0, 0.0), 5.0);
        assertThrows(IllegalArgumentException.class, twoVms::planExactSingleProcessor);

        CaWoSchedPlanner tooLong =
                new CaWoSchedPlanner(Collections.singletonList(task(1, 0, 0, 6.0, 10.0)), windows(0.0, 5.0, 0.0), 5.0);
        assertThrows(IllegalArgumentException.class, tooLong::planExactSingleProcessor);
    }
}
