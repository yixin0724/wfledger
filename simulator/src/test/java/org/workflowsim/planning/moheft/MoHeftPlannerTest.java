package org.workflowsim.planning.moheft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.workflowsim.planning.greenheft.GreenHeftProblem;
import org.workflowsim.planning.greenheft.GreenHeftTask;

class MoHeftPlannerTest {

    @Test
    void removesDominatedCandidateAndKeepsBothParetoExtremes() {
        GreenHeftTask task = new GreenHeftTask(
                1,
                values(2.0, 4.0, 3.0),
                values(10.0, 8.0, 12.0),
                Collections.<Integer>emptyList(),
                Collections.emptyMap());

        MoHeftResult result = new MoHeftPlanner(4).schedule(new GreenHeftProblem(Collections.singletonList(task)));

        assertEquals(2, result.getParetoFront().size());
        assertEquals(0, result.getBalancedSchedule().getTaskPlan(1).getVmId());
        assertEquals(10.0, result.getBalancedSchedule().getTotalEnergyJoules(), 1.0e-9);
    }

    @Test
    void crowdingTruncationKeepsMakespanAndEnergyExtremes() {
        GreenHeftTask task = new GreenHeftTask(
                1,
                values(1.0, 2.0, 3.0),
                values(3.0, 2.0, 1.0),
                Collections.<Integer>emptyList(),
                Collections.emptyMap());

        MoHeftResult result = new MoHeftPlanner(2).schedule(new GreenHeftProblem(Collections.singletonList(task)));

        assertEquals(2, result.getParetoFront().size());
        assertEquals(0, result.getParetoFront().get(0).getTaskPlan(1).getVmId());
        assertEquals(2, result.getParetoFront().get(1).getTaskPlan(1).getVmId());
        assertEquals(0, result.getBalancedSchedule().getTaskPlan(1).getVmId());
    }

    @Test
    void paretoExpansionIncludesEarlierGapInsertion() {
        GreenHeftTask parent = new GreenHeftTask(
                1,
                values(5.0, 5.0),
                values(50.0, 5.0),
                Collections.<Integer>emptyList(),
                Collections.singletonMap(2, 5.0));
        GreenHeftTask child = new GreenHeftTask(
                2, values(5.0, 5.0), values(1.0, 100.0), Collections.singletonList(1), Collections.emptyMap());
        GreenHeftTask independent = new GreenHeftTask(
                3, values(2.0, 2.0), values(1.0, 100.0), Collections.<Integer>emptyList(), Collections.emptyMap());

        MoHeftResult result =
                new MoHeftPlanner(8).schedule(new GreenHeftProblem(Arrays.asList(parent, child, independent)));

        boolean found = false;
        for (MoHeftSchedule schedule : result.getParetoFront()) {
            if (Math.abs(schedule.getTotalEnergyJoules() - 7.0) < 1.0e-9
                    && Math.abs(schedule.getMakespanSeconds() - 15.0) < 1.0e-9) {
                found = true;
            }
        }
        assertTrue(found, "The unique 7 J candidate must use the legal earlier gap");
    }

    @Test
    void beamIsRefilledFromLaterFrontsWhenTheFirstFrontIsSmallerThanTheBeam() {
        GreenHeftTask first = new GreenHeftTask(
                1, values(1.0, 1.5), values(1.0, 1.5), Collections.<Integer>emptyList(), Collections.emptyMap());
        GreenHeftTask second = new GreenHeftTask(
                2, values(1.0, 1.5), values(1.0, 5.0), Collections.<Integer>emptyList(), Collections.emptyMap());

        MoHeftResult result = new MoHeftPlanner(2).schedule(new GreenHeftProblem(Arrays.asList(first, second)));

        assertEquals(2, result.getParetoFront().size());
        boolean hasA = false;
        boolean hasC = false;
        for (MoHeftSchedule schedule : result.getParetoFront()) {
            hasA |= schedule.getMakespanSeconds() == 2.0 && schedule.getTotalEnergyJoules() == 2.0;
            hasC |= schedule.getMakespanSeconds() == 1.5 && schedule.getTotalEnergyJoules() == 2.5;
        }
        assertTrue(hasA && hasC, "front must be {(2 s, 2 J), (1.5 s, 2.5 J)}");
        assertEquals(1, result.getBalancedSchedule().getTaskPlan(1).getVmId());
        assertEquals(0, result.getBalancedSchedule().getTaskPlan(2).getVmId());
    }

    @Test
    void insertionDoesNotAdmitATaskThatOverrunsTheGapByLessThanTheOldTolerance() {
        double overrun = 10.0 + 5.0e-10;
        GreenHeftTask parent = new GreenHeftTask(
                1,
                values(5.0, 5.0),
                values(50.0, 5.0),
                Collections.<Integer>emptyList(),
                Collections.singletonMap(2, 5.0));
        GreenHeftTask child = new GreenHeftTask(
                2, values(12.0, 12.0), values(1.0, 100.0), Collections.singletonList(1), Collections.emptyMap());
        GreenHeftTask independent = new GreenHeftTask(
                3,
                values(overrun, overrun),
                values(1.0, 100.0),
                Collections.<Integer>emptyList(),
                Collections.emptyMap());

        MoHeftResult result =
                new MoHeftPlanner(8).schedule(new GreenHeftProblem(Arrays.asList(parent, child, independent)));

        MoHeftSchedule minimumEnergy = null;
        for (MoHeftSchedule schedule : result.getParetoFront()) {
            if (minimumEnergy == null || schedule.getTotalEnergyJoules() < minimumEnergy.getTotalEnergyJoules()) {
                minimumEnergy = schedule;
            }
        }
        assertEquals(7.0, minimumEnergy.getTotalEnergyJoules(), 0.0);
        assertEquals(22.0, minimumEnergy.getTaskPlan(3).getStartSeconds(), 0.0);
    }

    @Test
    void crowdingSumsBothObjectivesAndBreaksDistanceTiesByCandidateId() {
        GreenHeftTask task = new GreenHeftTask(
                1,
                values(1.0, 2.0, 3.0, 9.0, 10.0),
                values(10.0, 9.0, 8.0, 2.0, 1.0),
                Collections.<Integer>emptyList(),
                Collections.emptyMap());

        MoHeftResult result = new MoHeftPlanner(3).schedule(new GreenHeftProblem(Collections.singletonList(task)));

        assertEquals(3, result.getParetoFront().size());
        assertPoint(result.getParetoFront().get(0), 1.0, 10.0, 0);
        assertPoint(result.getParetoFront().get(1), 10.0, 1.0, 4);
        assertPoint(result.getParetoFront().get(2), 3.0, 8.0, 2);
        assertPoint(result.getBalancedSchedule(), 3.0, 8.0, 2);
    }

    @Test
    void equalMakespanWithHigherEnergyIsDominatedAndEqualDistanceFavoursShorterMakespan() {
        GreenHeftTask task = new GreenHeftTask(
                1,
                values(2.0, 2.0, 3.0),
                values(10.0, 8.0, 1.0),
                Collections.<Integer>emptyList(),
                Collections.emptyMap());

        MoHeftResult result = new MoHeftPlanner(4).schedule(new GreenHeftProblem(Collections.singletonList(task)));

        assertEquals(2, result.getParetoFront().size());
        assertPoint(result.getParetoFront().get(0), 2.0, 8.0, 1);
        assertPoint(result.getParetoFront().get(1), 3.0, 1.0, 2);
        assertPoint(result.getBalancedSchedule(), 2.0, 8.0, 1);
    }

    @Test
    void identicalObjectivePointsDoNotDominateEachOtherAndTheLowerCandidateIdIsBalanced() {
        GreenHeftTask task = new GreenHeftTask(
                1,
                values(2.0, 2.0, 3.0),
                values(8.0, 8.0, 1.0),
                Collections.<Integer>emptyList(),
                Collections.emptyMap());

        MoHeftResult result = new MoHeftPlanner(4).schedule(new GreenHeftProblem(Collections.singletonList(task)));

        assertEquals(3, result.getParetoFront().size());
        assertPoint(result.getBalancedSchedule(), 2.0, 8.0, 0);
    }

    @Test
    void rootsWaitForTheReleaseAndSameVmChildrenSkipTheTransfer() {
        GreenHeftTask parent = new GreenHeftTask(
                1,
                values(1.0, 1.0),
                values(1.0, 2.0),
                Collections.<Integer>emptyList(),
                Collections.singletonMap(2, 5.0));
        GreenHeftTask child = new GreenHeftTask(
                2, values(1.0, 1.0), values(1.0, 2.0), Collections.singletonList(1), Collections.emptyMap());

        MoHeftResult result = new MoHeftPlanner(8).schedule(new GreenHeftProblem(Arrays.asList(parent, child), 2.0));

        assertEquals(1, result.getParetoFront().size());
        MoHeftSchedule only = result.getBalancedSchedule();
        assertEquals(4.0, only.getMakespanSeconds(), 1.0e-9);
        assertEquals(2.0, only.getTotalEnergyJoules(), 1.0e-9);
        assertEntry(only, 1, 0, 2.0, 3.0, 1.0);
        assertEntry(only, 2, 0, 3.0, 4.0, 1.0);
        assertThrows(IllegalArgumentException.class, () -> only.getTaskPlan(3));
    }

    @Test
    void insertionScansEachCandidateReservationsInStartOrder() {
        GreenHeftTask parent = new GreenHeftTask(
                1,
                values(5.0, 5.0),
                values(50.0, 5.0),
                Collections.<Integer>emptyList(),
                Collections.singletonMap(2, 5.0));
        GreenHeftTask child = new GreenHeftTask(
                2, values(12.0, 12.0), values(1.0, 100.0), Collections.singletonList(1), Collections.emptyMap());
        GreenHeftTask filler = new GreenHeftTask(
                3, values(10.0, 10.0), values(1.0, 100.0), Collections.<Integer>emptyList(), Collections.emptyMap());
        GreenHeftTask tail = new GreenHeftTask(
                4, values(3.0, 3.0), values(1.0, 100.0), Collections.<Integer>emptyList(), Collections.emptyMap());

        MoHeftResult result =
                new MoHeftPlanner(64).schedule(new GreenHeftProblem(Arrays.asList(parent, child, filler, tail)));

        assertEquals(2, result.getParetoFront().size());
        MoHeftSchedule greenest = result.getParetoFront().get(0);
        assertEquals(25.0, greenest.getMakespanSeconds(), 1.0e-9);
        assertEquals(8.0, greenest.getTotalEnergyJoules(), 1.0e-9);
        assertEntry(greenest, 3, 0, 0.0, 10.0, 1.0);
        assertEntry(greenest, 2, 0, 10.0, 22.0, 1.0);
        assertEntry(greenest, 4, 0, 22.0, 25.0, 1.0);
        MoHeftSchedule fastest = result.getParetoFront().get(1);
        assertEquals(17.0, fastest.getMakespanSeconds(), 1.0e-9);
        assertEquals(107.0, fastest.getTotalEnergyJoules(), 1.0e-9);
        assertEntry(fastest, 2, 1, 5.0, 17.0, 100.0);
        assertEntry(fastest, 4, 0, 10.0, 13.0, 1.0);
    }

    @Test
    void crowdingTruncationKeepsTheInteriorPointWithTheLargestNormalizedNeighbourGap() {
        GreenHeftTask task = new GreenHeftTask(
                1,
                values(14.0, 6.0, 12.0, 13.0, 8.0),
                values(1.0, 19.0, 15.0, 9.0, 17.0),
                Collections.<Integer>emptyList(),
                Collections.emptyMap());

        MoHeftResult result = new MoHeftPlanner(3).schedule(new GreenHeftProblem(Collections.singletonList(task)));

        assertEquals(3, result.getParetoFront().size());
        assertPoint(result.getParetoFront().get(0), 14.0, 1.0, 0);
        assertPoint(result.getParetoFront().get(1), 6.0, 19.0, 1);
        assertPoint(result.getParetoFront().get(2), 12.0, 15.0, 2);
        assertPoint(result.getBalancedSchedule(), 6.0, 19.0, 1);
    }

    @Test
    void balancedScheduleIsTheNormalizedClosestPointToTheIdeal() {
        GreenHeftTask task = new GreenHeftTask(
                1,
                values(10.0, 4.0, 1.0),
                values(1.0, 4.0, 10.0),
                Collections.<Integer>emptyList(),
                Collections.emptyMap());

        MoHeftResult result = new MoHeftPlanner(3).schedule(new GreenHeftProblem(Collections.singletonList(task)));

        assertEquals(3, result.getParetoFront().size());
        assertPoint(result.getBalancedSchedule(), 4.0, 4.0, 1);
    }

    @Test
    void equidistantExtremesChooseTheShorterMakespanEvenWhenDeclaredSecond() {
        GreenHeftTask task = new GreenHeftTask(
                1, values(3.0, 1.0), values(1.0, 3.0), Collections.<Integer>emptyList(), Collections.emptyMap());

        MoHeftResult result = new MoHeftPlanner(2).schedule(new GreenHeftProblem(Collections.singletonList(task)));

        assertPoint(result.getBalancedSchedule(), 1.0, 3.0, 1);
    }

    @Test
    void balancedDistanceNormalizesEachObjectiveByItsOwnRangeFromTheMinimum() {
        GreenHeftTask task = new GreenHeftTask(
                1,
                values(16.0, 18.0, 19.0),
                values(13.0, 8.0, 5.0),
                Collections.<Integer>emptyList(),
                Collections.emptyMap());

        MoHeftResult result = new MoHeftPlanner(3).schedule(new GreenHeftProblem(Collections.singletonList(task)));

        assertEquals(3, result.getParetoFront().size());
        assertPoint(result.getBalancedSchedule(), 18.0, 8.0, 1);
    }

    @Test
    void duplicatedExtremePointsAreBoundariesInBothSortsAndDisplaceTheInteriorPoint() {
        GreenHeftTask task = new GreenHeftTask(
                1,
                values(1.0, 5.0, 9.0, 9.0),
                values(9.0, 5.0, 1.0, 1.0),
                Collections.<Integer>emptyList(),
                Collections.emptyMap());

        MoHeftResult result = new MoHeftPlanner(3).schedule(new GreenHeftProblem(Collections.singletonList(task)));

        assertEquals(3, result.getParetoFront().size());
        assertPoint(result.getParetoFront().get(0), 1.0, 9.0, 0);
        assertPoint(result.getParetoFront().get(1), 9.0, 1.0, 2);
        assertPoint(result.getParetoFront().get(2), 9.0, 1.0, 3);
    }

    @Test
    void beamWidthBelowTwoIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> new MoHeftPlanner(1));
        assertEquals(
                1,
                new MoHeftPlanner(2)
                        .schedule(new GreenHeftProblem(Collections.singletonList(new GreenHeftTask(
                                1,
                                values(1.0),
                                values(1.0),
                                Collections.<Integer>emptyList(),
                                Collections.emptyMap()))))
                        .getBalancedSchedule()
                        .getTaskPlans()
                        .size());
    }

    private static void assertPoint(MoHeftSchedule schedule, double makespan, double energy, int vmOfTask1) {
        assertEquals(makespan, schedule.getMakespanSeconds(), 1.0e-9);
        assertEquals(energy, schedule.getTotalEnergyJoules(), 1.0e-9);
        assertEquals(vmOfTask1, schedule.getTaskPlan(1).getVmId());
    }

    private static void assertEntry(
            MoHeftSchedule schedule, int taskId, int vmId, double start, double finish, double energy) {
        MoHeftSchedule.Entry entry = schedule.getTaskPlan(taskId);
        assertEquals(taskId, entry.getTaskId());
        assertEquals(vmId, entry.getVmId());
        assertEquals(start, entry.getStartSeconds(), 1.0e-9);
        assertEquals(finish, entry.getFinishSeconds(), 1.0e-9);
        assertEquals(energy, entry.getEnergyJoules(), 1.0e-9);
    }

    private static Map<Integer, Double> values(double... numbers) {
        Map<Integer, Double> result = new LinkedHashMap<Integer, Double>();
        for (int index = 0; index < numbers.length; index++) {
            result.put(index, numbers[index]);
        }
        return result;
    }
}
