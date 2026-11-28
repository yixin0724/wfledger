package org.workflowsim.planning.greenheft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class GreenHeftPlannerTest {

    @Test
    void choosesMinimumEnergyThenFinishTime() {
        GreenHeftTask first = new GreenHeftTask(
                1, values(2.0, 4.0), values(10.0, 8.0), Collections.<Integer>emptyList(), Collections.emptyMap());
        GreenHeftTask second = new GreenHeftTask(
                2, values(3.0, 1.0), values(6.0, 2.0), Collections.<Integer>emptyList(), Collections.emptyMap());

        GreenHeftSchedule schedule =
                new GreenHeftPlanner().schedule(new GreenHeftProblem(Arrays.asList(first, second)));

        assertEquals(1, schedule.getTaskPlan(1).getVmId());
        assertEquals(1, schedule.getTaskPlan(2).getVmId());
        assertEquals(10.0, schedule.getTotalEnergyJoules(), 1.0e-9);
        assertEquals(5.0, schedule.getMakespanSeconds(), 1.0e-9);
    }

    @Test
    void energyTieUsesFinishTime() {
        GreenHeftTask task = new GreenHeftTask(
                1, values(2.0, 1.0), values(1.0, 1.0), Collections.<Integer>emptyList(), Collections.emptyMap());
        GreenHeftSchedule schedule =
                new GreenHeftPlanner().schedule(new GreenHeftProblem(Collections.singletonList(task)));
        assertEquals(1, schedule.getTaskPlan(1).getVmId());
        assertEquals(1.0, schedule.getMakespanSeconds(), 1.0e-9);
    }

    @Test
    void dependencyCommunicationDelaysTheChild() {
        GreenHeftTask parent = new GreenHeftTask(
                1,
                values(1.0, 2.0),
                values(1.0, 2.0),
                Collections.<Integer>emptyList(),
                Collections.singletonMap(2, 0.5));
        GreenHeftTask child = new GreenHeftTask(
                2, values(2.0, 1.0), values(1.0, 1.0), Collections.singletonList(1), Collections.emptyMap());
        GreenHeftSchedule schedule =
                new GreenHeftPlanner().schedule(new GreenHeftProblem(Arrays.asList(parent, child)));
        assertEquals(0, schedule.getTaskPlan(1).getVmId());
        assertEquals(1, schedule.getTaskPlan(2).getVmId());
        assertEquals(1.5, schedule.getTaskPlan(2).getStartSeconds(), 1.0e-9);
        assertEquals(2.5, schedule.getMakespanSeconds(), 1.0e-9);
    }

    @Test
    void insertsAnIndependentTaskIntoAnEarlierLegalGap() {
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

        GreenHeftSchedule schedule =
                new GreenHeftPlanner().schedule(new GreenHeftProblem(Arrays.asList(parent, child, independent)));

        assertEquals(0.0, schedule.getTaskPlan(3).getStartSeconds(), 1.0e-9);
        assertEquals(15.0, schedule.getMakespanSeconds(), 1.0e-9);
        assertEquals(7.0, schedule.getTotalEnergyJoules(), 1.0e-9);
    }

    @Test
    void insertionUsesTheExactGapBoundary() {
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

        GreenHeftSchedule schedule =
                new GreenHeftPlanner().schedule(new GreenHeftProblem(Arrays.asList(parent, child, independent)));

        assertEquals(0, schedule.getTaskPlan(3).getVmId());
        assertEquals(22.0, schedule.getTaskPlan(3).getStartSeconds(), 0.0);
    }

    @Test
    void rejectsACycleInsteadOfReturningAnInvalidSchedule() {
        GreenHeftTask first = new GreenHeftTask(
                1, values(1.0), values(1.0), Collections.singletonList(2), Collections.singletonMap(2, 0.0));
        GreenHeftTask second = new GreenHeftTask(
                2, values(1.0), values(1.0), Collections.singletonList(1), Collections.singletonMap(1, 0.0));
        assertThrows(IllegalArgumentException.class, () -> new GreenHeftPlanner()
                .schedule(new GreenHeftProblem(Arrays.asList(first, second))));
    }

    @Test
    void upwardRankOrdersIndependentTasksByMeanComputeBeforeTaskId() {
        GreenHeftTask shortTask = new GreenHeftTask(1, values(1.0), values(1.0), none(), noEdges());
        GreenHeftTask longTask = new GreenHeftTask(2, values(3.0), values(1.0), none(), noEdges());

        GreenHeftSchedule schedule =
                new GreenHeftPlanner().schedule(new GreenHeftProblem(Arrays.asList(shortTask, longTask)));

        assertPlan(schedule, 2, 0, 0.0, 3.0);
        assertPlan(schedule, 1, 0, 3.0, 4.0);
        assertEquals(4.0, schedule.getMakespanSeconds(), 1.0e-9);
    }

    @Test
    void upwardRankUsesTheArithmeticMeanOverCompatibleVms() {
        GreenHeftTask fixed = new GreenHeftTask(1, values(4.0), values(1.0), none(), noEdges());
        GreenHeftTask flexible = new GreenHeftTask(2, values(1.0, 5.0), values(1.0, 5.0), none(), noEdges());

        GreenHeftSchedule schedule =
                new GreenHeftPlanner().schedule(new GreenHeftProblem(Arrays.asList(fixed, flexible)));

        assertPlan(schedule, 1, 0, 0.0, 4.0);
        assertPlan(schedule, 2, 0, 4.0, 5.0);
        assertEquals(2.0, schedule.getTotalEnergyJoules(), 1.0e-9);
    }

    @Test
    void sameVmParentAddsNoCommunicationDelay() {
        GreenHeftTask parent = new GreenHeftTask(1, values(1.0), values(1.0), none(), Collections.singletonMap(2, 5.0));
        GreenHeftTask child = new GreenHeftTask(2, values(1.0), values(1.0), Collections.singletonList(1), noEdges());

        GreenHeftSchedule schedule =
                new GreenHeftPlanner().schedule(new GreenHeftProblem(Arrays.asList(parent, child)));

        assertPlan(schedule, 2, 0, 1.0, 2.0);
    }

    @Test
    void rootsWaitForTheDeclaredReleaseButChildrenOnlyForTheirParents() {
        GreenHeftTask parent = new GreenHeftTask(1, values(1.0), values(1.0), none(), Collections.singletonMap(2, 0.0));
        GreenHeftTask child = new GreenHeftTask(2, values(1.0), values(1.0), Collections.singletonList(1), noEdges());

        GreenHeftSchedule schedule =
                new GreenHeftPlanner().schedule(new GreenHeftProblem(Arrays.asList(parent, child), 2.0));

        assertPlan(schedule, 1, 0, 2.0, 3.0);
        assertPlan(schedule, 2, 0, 3.0, 4.0);
    }

    @Test
    void aTaskThatExactlyFillsTheGapIsInserted() {
        GreenHeftTask parent =
                new GreenHeftTask(1, values(5.0, 5.0), values(50.0, 5.0), none(), Collections.singletonMap(2, 5.0));
        GreenHeftTask child =
                new GreenHeftTask(2, values(12.0, 12.0), values(1.0, 100.0), Collections.singletonList(1), noEdges());
        GreenHeftTask filler = new GreenHeftTask(3, values(10.0, 10.0), values(1.0, 100.0), none(), noEdges());

        GreenHeftSchedule schedule =
                new GreenHeftPlanner().schedule(new GreenHeftProblem(Arrays.asList(parent, child, filler)));

        assertPlan(schedule, 1, 1, 0.0, 5.0);
        assertPlan(schedule, 2, 0, 10.0, 22.0);
        assertPlan(schedule, 3, 0, 0.0, 10.0);
        assertEquals(22.0, schedule.getMakespanSeconds(), 1.0e-9);
        assertEquals(7.0, schedule.getTotalEnergyJoules(), 1.0e-9);
    }

    @Test
    void insertionScansReservationsInStartOrderAfterAnEarlierGapWasFilled() {
        GreenHeftTask parent =
                new GreenHeftTask(1, values(5.0, 5.0), values(50.0, 5.0), none(), Collections.singletonMap(2, 5.0));
        GreenHeftTask child =
                new GreenHeftTask(2, values(12.0, 12.0), values(1.0, 100.0), Collections.singletonList(1), noEdges());
        GreenHeftTask filler = new GreenHeftTask(3, values(10.0, 10.0), values(1.0, 100.0), none(), noEdges());
        GreenHeftTask tail = new GreenHeftTask(4, values(3.0, 3.0), values(1.0, 100.0), none(), noEdges());

        GreenHeftSchedule schedule =
                new GreenHeftPlanner().schedule(new GreenHeftProblem(Arrays.asList(parent, child, filler, tail)));

        assertPlan(schedule, 3, 0, 0.0, 10.0);
        assertPlan(schedule, 4, 0, 22.0, 25.0);
        assertEquals(25.0, schedule.getMakespanSeconds(), 1.0e-9);
        assertEquals(8.0, schedule.getTotalEnergyJoules(), 1.0e-9);
    }

    @Test
    void energyAndFinishTieChoosesTheLowerVmIdWhateverTheDeclarationOrder() {
        Map<Integer, Double> compute = new LinkedHashMap<Integer, Double>();
        compute.put(1, 2.0);
        compute.put(0, 2.0);
        Map<Integer, Double> energy = new LinkedHashMap<Integer, Double>();
        energy.put(1, 3.0);
        energy.put(0, 3.0);

        GreenHeftSchedule schedule = new GreenHeftPlanner()
                .schedule(new GreenHeftProblem(
                        Collections.singletonList(new GreenHeftTask(1, compute, energy, none(), noEdges()))));

        assertPlan(schedule, 1, 0, 0.0, 2.0);
        assertEquals(3.0, schedule.getTaskPlan(1).getEnergyJoules(), 0.0);
        assertThrows(IllegalArgumentException.class, () -> schedule.getTaskPlan(2));
    }

    @Test
    void lowerEnergyWinsEvenWhenItFinishesLater() {
        GreenHeftTask task = new GreenHeftTask(1, values(1.0, 4.0), values(3.0, 2.5), none(), noEdges());

        GreenHeftSchedule schedule =
                new GreenHeftPlanner().schedule(new GreenHeftProblem(Collections.singletonList(task)));

        assertPlan(schedule, 1, 1, 0.0, 4.0);
        assertEquals(2.5, schedule.getTotalEnergyJoules(), 0.0);
    }

    @Test
    void taskAndProblemDeclarationsFailFastOnInvalidInput() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new GreenHeftTask(-1, values(1.0), values(1.0), none(), noEdges()));
        assertThrows(IllegalArgumentException.class, () -> new GreenHeftTask(1, null, values(1.0), none(), noEdges()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new GreenHeftTask(1, Collections.<Integer, Double>emptyMap(), values(1.0), none(), noEdges()));
        assertThrows(IllegalArgumentException.class, () -> new GreenHeftTask(1, values(1.0), null, none(), noEdges()));
        assertThrows(
                IllegalArgumentException.class, () -> new GreenHeftTask(1, values(1.0), values(1.0), null, noEdges()));
        assertThrows(
                IllegalArgumentException.class, () -> new GreenHeftTask(1, values(1.0), values(1.0), none(), null));
        assertThrows(
                IllegalArgumentException.class,
                () -> new GreenHeftTask(1, values(0.0), values(1.0), none(), noEdges()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new GreenHeftTask(1, values(Double.POSITIVE_INFINITY), values(1.0), none(), noEdges()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new GreenHeftTask(1, values(1.0, 1.0), values(1.0), none(), noEdges()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new GreenHeftTask(1, values(1.0), values(-1.0), none(), noEdges()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new GreenHeftTask(1, values(1.0), values(Double.NaN), none(), noEdges()));
        GreenHeftTask zeroEnergy = new GreenHeftTask(0, values(1.0), values(0.0), none(), noEdges());
        assertEquals(0, zeroEnergy.getTaskId());

        assertThrows(IllegalArgumentException.class, () -> new GreenHeftProblem(null));
        assertThrows(
                IllegalArgumentException.class, () -> new GreenHeftProblem(Collections.<GreenHeftTask>emptyList()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new GreenHeftProblem(Collections.singletonList(zeroEnergy), -1.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> new GreenHeftProblem(Collections.singletonList(zeroEnergy), Double.POSITIVE_INFINITY));
        assertThrows(IllegalArgumentException.class, () -> new GreenHeftProblem(Arrays.asList(zeroEnergy, zeroEnergy)));
        GreenHeftProblem problem = new GreenHeftProblem(
                Arrays.asList(new GreenHeftTask(2, values(1.0), values(1.0), none(), noEdges()), zeroEnergy));
        assertEquals(0, problem.getTasks().get(0).getTaskId());
        assertEquals(2, problem.getTasks().get(1).getTaskId());
        assertThrows(IllegalArgumentException.class, () -> problem.getTask(5));
    }

    @Test
    void negativeOrNonFiniteCommunicationTimesAreRejectedInsteadOfLettingAChildPrecedeItsParent() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new GreenHeftTask(1, values(1.0), values(1.0), none(), Collections.singletonMap(2, -5.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new GreenHeftTask(1, values(1.0), values(1.0), none(), Collections.singletonMap(2, Double.NaN)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new GreenHeftTask(
                        1, values(1.0), values(1.0), none(), Collections.singletonMap(2, Double.POSITIVE_INFINITY)));
    }

    private static List<Integer> none() {
        return Collections.<Integer>emptyList();
    }

    private static Map<Integer, Double> noEdges() {
        return Collections.<Integer, Double>emptyMap();
    }

    private static void assertPlan(GreenHeftSchedule schedule, int taskId, int vmId, double start, double finish) {
        GreenHeftSchedule.Entry entry = schedule.getTaskPlan(taskId);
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
