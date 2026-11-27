package org.workflowsim.planning.naco;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.junit.jupiter.api.Test;

class NacoGaOperatorsTest {

    @Test
    void crossoverOfIdenticalParentsKeepsTheirTaskOrder() {
        NacoDncProblem problem = independentTasks(4);
        List<NacoGene> parent =
                Arrays.asList(new NacoGene(4, 0), new NacoGene(3, 1), new NacoGene(2, 0), new NacoGene(1, 1));

        for (long seed = 1; seed <= 20; seed++) {
            List<NacoGene> child = NacoGaOperators.crossover(parent, parent, problem, new Random(seed));
            assertEquals(Arrays.asList(4, 3, 2, 1), taskOrder(child), "seed " + seed);
        }
    }

    @Test
    void crossoverTakesThePrefixOfTheFirstParentAndTheRestInTheSecondParentsOrder() {
        NacoDncProblem problem = independentTasks(4);
        List<NacoGene> first =
                Arrays.asList(new NacoGene(4, 0), new NacoGene(3, 0), new NacoGene(2, 0), new NacoGene(1, 0));
        List<NacoGene> second =
                Arrays.asList(new NacoGene(1, 1), new NacoGene(2, 1), new NacoGene(3, 1), new NacoGene(4, 1));

        for (long seed = 1; seed <= 20; seed++) {
            List<Integer> order = taskOrder(NacoGaOperators.crossover(first, second, problem, new Random(seed)));
            int cut = 0;
            while (cut < order.size() && order.get(cut).intValue() == 4 - cut) {
                cut++;
            }
            List<Integer> rest = new ArrayList<Integer>(order.subList(cut, order.size()));
            List<Integer> sorted = new ArrayList<Integer>(rest);
            Collections.sort(sorted);
            assertEquals(sorted, rest, "seed " + seed + " order " + order);
        }
    }

    @Test
    void mutationRelocatesOneGeneWithinItsDependencyBounds() {
        NacoTask a = new NacoTask(1, 0.0, 0.0, compute(), Collections.<Integer>emptyList(), edge(3));
        NacoTask b = new NacoTask(2, 0.0, 0.0, compute(), Collections.<Integer>emptyList(), edge(3));
        NacoTask c = new NacoTask(3, 0.0, 0.0, compute(), Arrays.asList(1, 2), Collections.<Integer, Double>emptyMap());
        NacoTask d = new NacoTask(
                4, 0.0, 0.0, compute(), Collections.<Integer>emptyList(), Collections.<Integer, Double>emptyMap());
        NacoDncProblem problem = new NacoDncProblem(Arrays.asList(a, b, c, d), speeds(), speeds());
        List<NacoGene> source =
                Arrays.asList(new NacoGene(4, 0), new NacoGene(2, 0), new NacoGene(1, 0), new NacoGene(3, 0));

        boolean movedAwayFromIdOrder = false;
        for (long seed = 1; seed <= 40; seed++) {
            List<Integer> order = taskOrder(NacoGaOperators.mutate(source, problem, new Random(seed)));
            assertTrue(order.indexOf(1) < order.indexOf(3) && order.indexOf(2) < order.indexOf(3), order.toString());
            movedAwayFromIdOrder |=
                    !order.equals(Arrays.asList(1, 2, 3, 4)) && !order.equals(Arrays.asList(1, 2, 4, 3));
        }
        assertTrue(movedAwayFromIdOrder, "mutation must not collapse every chromosome to task-ID order");
    }

    private static List<Integer> taskOrder(List<NacoGene> genes) {
        List<Integer> order = new ArrayList<Integer>();
        for (NacoGene gene : genes) {
            order.add(gene.getTaskId());
        }
        return order;
    }

    private static NacoDncProblem independentTasks(int count) {
        List<NacoTask> tasks = new ArrayList<NacoTask>();
        for (int id = 1; id <= count; id++) {
            tasks.add(new NacoTask(
                    id,
                    0.0,
                    0.0,
                    compute(),
                    Collections.<Integer>emptyList(),
                    Collections.<Integer, Double>emptyMap()));
        }
        return new NacoDncProblem(tasks, speeds(), speeds());
    }

    private static Map<Integer, Double> edge(int child) {
        Map<Integer, Double> edges = new HashMap<Integer, Double>();
        edges.put(child, 0.0);
        return edges;
    }

    private static Map<Integer, Double> compute() {
        Map<Integer, Double> result = new LinkedHashMap<Integer, Double>();
        result.put(0, 1.0);
        result.put(1, 1.0);
        return result;
    }

    private static Map<Integer, Double> speeds() {
        Map<Integer, Double> result = new LinkedHashMap<Integer, Double>();
        result.put(0, 100.0);
        result.put(1, 100.0);
        return result;
    }
}
