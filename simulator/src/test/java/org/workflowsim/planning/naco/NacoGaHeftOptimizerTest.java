package org.workflowsim.planning.naco;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.workflowsim.utils.SimulationConfig;
import org.workflowsim.utils.SimulationSession;

class NacoGaHeftOptimizerTest {

    @Test
    void gaKeepsAnEliteSolutionAndProducesACompleteTopologicalSchedule() {
        NacoTask first = new NacoTask(
                1, 0.0, 0.0, compute(2.0, 4.0), Collections.<Integer>emptyList(), Collections.singletonMap(2, 0.0));
        NacoTask second =
                new NacoTask(2, 0.0, 0.0, compute(3.0, 1.0), Collections.singletonList(1), Collections.emptyMap());
        NacoDncProblem problem = new NacoDncProblem(Arrays.asList(first, second), speeds(), speeds());
        NacoSchedule heft = new NacoDncEvaluator().heft(problem);

        NacoSchedule best = new NacoGaHeftOptimizer(problem, 8, 5).optimize();

        assertTrue(best.getMakespanSeconds() <= heft.getMakespanSeconds() + 1.0e-9);
        assertTrue(best.getTaskPlans().size() == 2);
        assertTrue(best.getTaskPlan(1).getFinishSeconds() <= best.getTaskPlan(2).getStartSeconds());
    }

    @Test
    void constructorAcceptsTheSmallestLegalPopulationAndZeroGenerations() {
        NacoDncProblem problem = optimumSevenProblem();

        assertThrows(IllegalArgumentException.class, () -> new NacoGaHeftOptimizer(null, 2, 0));
        assertThrows(IllegalArgumentException.class, () -> new NacoGaHeftOptimizer(problem, 1, 0));
        assertThrows(IllegalArgumentException.class, () -> new NacoGaHeftOptimizer(problem, 2, -1));
        NacoGaHeftOptimizer optimizer = new NacoGaHeftOptimizer(problem, 2, 0);
        assertThrows(IllegalStateException.class, optimizer::getBestSchedule);
    }

    @Test
    void zeroGenerationsReturnsTheHeftEliteSeedUnchanged() {
        NacoDncProblem problem = optimumSevenProblem();
        NacoSchedule heft = new NacoDncEvaluator().heft(problem);
        try (SimulationSession session = session(11L)) {
            NacoGaHeftOptimizer optimizer = new NacoGaHeftOptimizer(problem, 12, 0);

            NacoSchedule best = optimizer.optimize();

            assertEquals(heft.getMakespanSeconds(), best.getMakespanSeconds(), 0.0);
            assertSame(best, optimizer.getBestSchedule());
        }
    }

    @Test
    void evolutionReachesTheHandDerivedOptimumThatHeftMisses() {
        NacoDncProblem problem = optimumSevenProblem();
        double heft = new NacoDncEvaluator().heft(problem).getMakespanSeconds();
        assertTrue(heft > 7.0 + 1.0e-9, "fixture must leave room below the HEFT seed");
        for (long seed = 1; seed <= 5; seed++) {
            try (SimulationSession session = session(seed)) {
                NacoSchedule best = new NacoGaHeftOptimizer(problem, 12, 15).optimize();

                assertEquals(7.0, best.getMakespanSeconds(), 1.0e-9, "seed " + seed);
                assertEquals(0, best.getTaskPlan(1).getVmId());
                assertEquals(0, best.getTaskPlan(3).getVmId());
                assertEquals(2.0, best.getTaskPlan(3).getStartSeconds(), 1.0e-9);
            }
        }
    }

    private static NacoDncProblem optimumSevenProblem() {
        NacoTask t1 = new NacoTask(
                1, 0.0, 0.0, compute(2.0, 6.0), Collections.<Integer>emptyList(), Collections.singletonMap(3, 0.0));
        NacoTask t2 = new NacoTask(
                2, 0.0, 0.0, compute(1.0, 3.5), Collections.<Integer>emptyList(), Collections.singletonMap(4, 200.0));
        NacoTask t3 = new NacoTask(
                3, 0.0, 0.0, compute(5.0, 6.5), Collections.singletonList(1), Collections.<Integer, Double>emptyMap());
        NacoTask t4 = new NacoTask(
                4, 0.0, 0.0, compute(3.0, 2.0), Collections.singletonList(2), Collections.<Integer, Double>emptyMap());
        Map<Integer, Double> disk = new LinkedHashMap<Integer, Double>();
        disk.put(0, 1000.0);
        disk.put(1, 1000.0);
        return new NacoDncProblem(Arrays.asList(t1, t2, t3, t4), speeds(), disk);
    }

    private static SimulationSession session(long seed) {
        return SimulationSession.open(SimulationConfig.builder("naco-ga-optimizer.dax", 2)
                .randomSeed(seed)
                .build());
    }

    private static Map<Integer, Double> compute(double... values) {
        Map<Integer, Double> result = new LinkedHashMap<Integer, Double>();
        for (int index = 0; index < values.length; index++) {
            result.put(index, values[index]);
        }
        return result;
    }

    private static Map<Integer, Double> speeds() {
        Map<Integer, Double> result = new LinkedHashMap<Integer, Double>();
        result.put(0, 100.0);
        result.put(1, 100.0);
        return result;
    }
}
