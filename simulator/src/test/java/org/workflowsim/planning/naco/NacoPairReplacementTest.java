package org.workflowsim.planning.naco;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.List;

import org.junit.jupiter.api.Test;

class NacoPairReplacementTest {

    @Test
    void keepsTheTwoFittestOfBothParentsAndBothOffspring() {
        List<Integer> survivors = NacoGaHeftOptimizer.pairTournament(
                new double[] {7.0, 9.0, 5.0, 8.0}, new boolean[] {false, false, false, false});

        assertEquals(Arrays.asList(2, 0), survivors, "offspring 5.0 and parent 7.0 survive, 8.0 and 9.0 do not");
    }

    @Test
    void anOffspringBetterThanBothParentsCannotDisplaceTheFitterParentTwice() {
        List<Integer> survivors = NacoGaHeftOptimizer.pairTournament(
                new double[] {6.0, 10.0, 4.0, 3.0}, new boolean[] {false, false, false, false});

        assertEquals(Arrays.asList(3, 2), survivors, "both offspring beat both parents");
    }

    @Test
    void equalFitnessKeepsParentsBeforeOffspring() {
        List<Integer> survivors = NacoGaHeftOptimizer.pairTournament(
                new double[] {5.0, 9.0, 5.0, 9.0}, new boolean[] {false, false, false, false});

        assertEquals(Arrays.asList(0, 2), survivors);
    }

    @Test
    void duplicatesOfAnAlreadyKeptChromosomeAreSkippedWhileAlternativesRemain() {
        List<Integer> survivors = NacoGaHeftOptimizer.pairTournament(
                new double[] {5.0, 9.0, 5.0, 8.0}, new boolean[] {false, false, true, false});

        assertEquals(Arrays.asList(0, 3), survivors, "offspring 2 repeats parent 0; offspring 3 (8.0) takes the slot");
    }

    @Test
    void identicalChromosomesAreRecognisedByTaskAndVmNotByIdentity() throws Exception {
        java.lang.reflect.Method same =
                NacoGaHeftOptimizer.class.getDeclaredMethod("sameGenes", List.class, List.class);
        same.setAccessible(true);
        List<NacoGene> first = Arrays.asList(new NacoGene(1, 0), new NacoGene(2, 1));
        List<NacoGene> copy = Arrays.asList(new NacoGene(1, 0), new NacoGene(2, 1));
        List<NacoGene> otherVm = Arrays.asList(new NacoGene(1, 0), new NacoGene(2, 0));

        assertEquals(Boolean.TRUE, same.invoke(null, first, copy));
        assertEquals(Boolean.FALSE, same.invoke(null, first, otherVm));
    }
}
