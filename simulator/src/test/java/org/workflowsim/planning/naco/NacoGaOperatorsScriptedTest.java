package org.workflowsim.planning.naco;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class NacoGaOperatorsScriptedTest {

    @Test
    void crossoverResamplesAgreeingVmsAtProbabilityTenPercentAndCoinTossesDisagreements() {
        NacoDncProblem problem =
                new NacoDncProblem(Arrays.asList(independent(1), independent(2), independent(3)), speeds(), speeds());
        List<NacoGene> first = Arrays.asList(new NacoGene(1, 0), new NacoGene(2, 0), new NacoGene(3, 0));
        List<NacoGene> second = Arrays.asList(new NacoGene(3, 0), new NacoGene(2, 1), new NacoGene(1, 1));
        ScriptedRandom random = new ScriptedRandom().scriptInts(0, 1, 0, 1).scriptDoubles(0.1);

        List<NacoGene> child = NacoGaOperators.crossover(first, second, problem, random);

        assertEquals(Arrays.asList("3@1", "2@0", "1@1"), genes(child));
        assertTrue(random.exhausted());
    }

    @Test
    void crossoverKeepsAnAgreeingVmWhenTheResampleDrawExceedsTenPercent() {
        NacoDncProblem problem = new NacoDncProblem(Arrays.asList(independent(1), independent(2)), speeds(), speeds());
        List<NacoGene> first = Arrays.asList(new NacoGene(1, 1), new NacoGene(2, 0));
        List<NacoGene> second = Arrays.asList(new NacoGene(2, 0), new NacoGene(1, 1));
        ScriptedRandom random = new ScriptedRandom().scriptInts(1, 1).scriptDoubles(0.11);

        List<NacoGene> child = NacoGaOperators.crossover(first, second, problem, random);

        assertEquals(Arrays.asList("1@1", "2@0"), genes(child));
        assertTrue(random.exhausted());
    }

    @Test
    void mutationWithAPinnedPositionDrawsOnlyThePositionAndTheNewVm() {
        NacoTask a = new NacoTask(1, 0.0, 0.0, compute(), none(), Collections.singletonMap(2, 0.0));
        NacoTask b =
                new NacoTask(2, 0.0, 0.0, compute(), Collections.singletonList(1), Collections.singletonMap(3, 0.0));
        NacoTask c = new NacoTask(3, 0.0, 0.0, compute(), Collections.singletonList(2), noEdges());
        NacoDncProblem problem = new NacoDncProblem(Arrays.asList(a, b, c), speeds(), speeds());
        List<NacoGene> source = Arrays.asList(new NacoGene(1, 0), new NacoGene(2, 0), new NacoGene(3, 0));
        ScriptedRandom random = new ScriptedRandom().scriptInts(1, 1);

        List<NacoGene> mutated = NacoGaOperators.mutate(source, problem, random);

        assertEquals(Arrays.asList("1@0", "2@1", "3@0"), genes(mutated));
        assertTrue(random.exhausted());
    }

    @Test
    void randomTopologicalDrawsVmIndicesOverAscendingVmIds() {
        NacoDncProblem problem = new NacoDncProblem(Collections.singletonList(independent(1)), speeds(), speeds());

        List<NacoGene> genes = NacoGaOperators.randomTopological(problem, new ScriptedRandom().scriptInts(0, 0));

        assertEquals(Collections.singletonList("1@0"), genes(genes));
    }

    @Test
    void randomTopologicalRejectsACycle() {
        NacoTask first =
                new NacoTask(1, 0.0, 0.0, compute(), Collections.singletonList(2), Collections.singletonMap(2, 0.0));
        NacoTask second =
                new NacoTask(2, 0.0, 0.0, compute(), Collections.singletonList(1), Collections.singletonMap(1, 0.0));
        NacoDncProblem problem = new NacoDncProblem(Arrays.asList(first, second), speeds(), speeds());

        assertThrows(
                IllegalArgumentException.class, () -> NacoGaOperators.randomTopological(problem, new ScriptedRandom()));
    }

    @Test
    void operatorsFailFastInsteadOfRepairingInvalidChromosomes() {
        NacoTask parent = new NacoTask(1, 0.0, 0.0, compute(), none(), Collections.singletonMap(2, 0.0));
        NacoTask child = new NacoTask(2, 0.0, 0.0, compute(), Collections.singletonList(1), noEdges());
        NacoDncProblem chain = new NacoDncProblem(Arrays.asList(parent, child), speeds(), speeds());
        NacoDncProblem pair = new NacoDncProblem(Arrays.asList(independent(1), independent(2)), speeds(), speeds());
        List<NacoGene> topological = Arrays.asList(new NacoGene(1, 0), new NacoGene(2, 0));
        List<NacoGene> reversed = Arrays.asList(new NacoGene(2, 0), new NacoGene(1, 0));

        IllegalStateException nonTopological = assertThrows(
                IllegalStateException.class,
                () -> NacoGaOperators.crossover(
                        topological,
                        reversed,
                        chain,
                        new ScriptedRandom().scriptInts(0, 1, 1).scriptDoubles(0.5, 0.5)));
        assertEquals("NACO operator produced a non-topological chromosome at task 2", nonTopological.getMessage());

        IllegalStateException repeated = assertThrows(
                IllegalStateException.class,
                () -> NacoGaOperators.mutate(
                        Arrays.asList(new NacoGene(1, 0), new NacoGene(1, 0)),
                        pair,
                        new ScriptedRandom().scriptInts(0, 0, 0)));
        assertEquals("NACO operator repeated task 1", repeated.getMessage());

        IllegalStateException dropped = assertThrows(
                IllegalStateException.class,
                () -> NacoGaOperators.crossover(
                        Collections.singletonList(new NacoGene(1, 0)),
                        Collections.singletonList(new NacoGene(1, 0)),
                        pair,
                        new ScriptedRandom().scriptInts(0, 1).scriptDoubles(0.5)));
        assertEquals("NACO operator dropped tasks", dropped.getMessage());
    }

    private static NacoTask independent(int id) {
        return new NacoTask(id, 0.0, 0.0, compute(), none(), noEdges());
    }

    private static List<String> genes(List<NacoGene> genes) {
        List<String> result = new ArrayList<String>();
        for (NacoGene gene : genes) {
            result.add(gene.getTaskId() + "@" + gene.getVmId());
        }
        return result;
    }

    private static Map<Integer, Double> compute() {
        Map<Integer, Double> result = new LinkedHashMap<Integer, Double>();
        result.put(1, 1.0);
        result.put(0, 1.0);
        return result;
    }

    private static Map<Integer, Double> speeds() {
        Map<Integer, Double> result = new LinkedHashMap<Integer, Double>();
        result.put(0, 100.0);
        result.put(1, 100.0);
        return result;
    }

    private static List<Integer> none() {
        return Collections.<Integer>emptyList();
    }

    private static Map<Integer, Double> noEdges() {
        return Collections.<Integer, Double>emptyMap();
    }
}
