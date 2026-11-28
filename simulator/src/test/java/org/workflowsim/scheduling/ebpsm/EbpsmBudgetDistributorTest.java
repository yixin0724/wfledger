package org.workflowsim.scheduling.ebpsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class EbpsmBudgetDistributorTest {

    private static final EbpsmVmType SLOW = new EbpsmVmType(0, 100.0, 1.0, 0.0);
    private static final EbpsmVmType FAST = new EbpsmVmType(1, 200.0, 3.0, 0.0);

    @Test
    void distributesCheapestFirstThenUpgradesInDtlEftOrder() {
        EbpsmBudgetDistributor.Allocation allocation =
                new EbpsmBudgetDistributor(1.0).distribute(diamond(), Arrays.asList(FAST, SLOW), 25.0);

        assertEquals(
                Arrays.asList(1, 3, 2, 4),
                new ArrayList<Integer>(allocation.getBudgets().keySet()));
        assertEquals(9.0, allocation.getBudgets().get(1), 1.0e-9);
        assertEquals(3.0, allocation.getBudgets().get(3), 1.0e-9);
        assertEquals(7.0, allocation.getBudgets().get(2), 1.0e-9);
        assertEquals(5.0, allocation.getBudgets().get(4), 1.0e-9);
        assertEquals(1, allocation.getVmTypes().get(1).intValue());
        assertEquals(0, allocation.getVmTypes().get(2).intValue());
        assertEquals(1.0, allocation.getResidual(), 1.0e-9);
        assertTrue(allocation.isEveryTaskReached());
    }

    @Test
    void stopsAllocatingWhenTheBudgetIsExhausted() {
        EbpsmBudgetDistributor.Allocation allocation =
                new EbpsmBudgetDistributor(1.0).distribute(diamond(), Arrays.asList(SLOW, FAST), 12.0);

        assertEquals(5.0, allocation.getBudgets().get(1), 1.0e-9);
        assertEquals(3.0, allocation.getBudgets().get(3), 1.0e-9);
        assertEquals(7.0, allocation.getBudgets().get(2), 1.0e-9);
        assertEquals(0.0, allocation.getBudgets().get(4), 1.0e-9);
        assertEquals(-3.0, allocation.getResidual(), 1.0e-9);
        assertFalse(allocation.isEveryTaskReached());
    }

    @Test
    void treatsParentsOutsideTheResidualSetAsCompleted() {
        List<EbpsmTask> residual = new ArrayList<EbpsmTask>();
        for (EbpsmTask task : diamond()) {
            if (task.getTaskId() == 2 || task.getTaskId() == 4) {
                residual.add(task);
            }
        }
        EbpsmBudgetDistributor.Allocation allocation =
                new EbpsmBudgetDistributor(1.0).distribute(residual, Arrays.asList(SLOW, FAST), 30.0);

        assertEquals(12.0, allocation.getBudgets().get(2), 1.0e-9);
        assertEquals(9.0, allocation.getBudgets().get(4), 1.0e-9);
        assertEquals(9.0, allocation.getResidual(), 1.0e-9);
    }

    @Test
    void equalCheapestCostsPickTheFasterTypeWhicheverIdComesFirst() {
        EbpsmVmType fastFirst = new EbpsmVmType(0, 200.0, 2.0, 0.0);
        EbpsmVmType slowSecond = new EbpsmVmType(1, 100.0, 1.0, 0.0);
        EbpsmBudgetDistributor.Allocation fastLow = new EbpsmBudgetDistributor(0.0)
                .distribute(
                        Collections.singletonList(task(1, Collections.<Integer>emptyList(), 2.0, 4.0)),
                        Arrays.asList(fastFirst, slowSecond),
                        4.0);
        assertEquals(0, fastLow.getVmTypes().get(1).intValue());
        assertEquals(4.0, fastLow.getBudgets().get(1), 1.0e-9);
        assertEquals(0.0, fastLow.getResidual(), 1.0e-9);

        EbpsmBudgetDistributor.Allocation fastHigh = new EbpsmBudgetDistributor(0.0)
                .distribute(
                        Collections.singletonList(task(1, Collections.<Integer>emptyList(), 4.0, 2.0)),
                        Arrays.asList(new EbpsmVmType(0, 100.0, 1.0, 0.0), new EbpsmVmType(1, 200.0, 2.0, 0.0)),
                        4.0);
        assertEquals(1, fastHigh.getVmTypes().get(1).intValue());
    }

    @Test
    void sftdMovesToTheFastestAffordableTypeAndBreaksSpeedTiesByCost() {
        Map<Integer, Double> processing = new LinkedHashMap<Integer, Double>();
        processing.put(0, 8.0);
        processing.put(1, 4.0);
        processing.put(2, 2.0);
        processing.put(3, 2.0);
        List<EbpsmVmType> types = Arrays.asList(
                new EbpsmVmType(0, 100.0, 1.0, 0.0),
                new EbpsmVmType(1, 200.0, 2.5, 0.0),
                new EbpsmVmType(2, 400.0, 6.0, 0.0),
                new EbpsmVmType(3, 400.0, 5.0, 0.0));
        EbpsmBudgetDistributor.Allocation allocation = new EbpsmBudgetDistributor(0.0)
                .distribute(
                        Collections.singletonList(new EbpsmTask(1, Collections.<Integer>emptyList(), processing)),
                        types,
                        12.0);

        assertEquals(3, allocation.getVmTypes().get(1).intValue());
        assertEquals(10.0, allocation.getBudgets().get(1), 1.0e-9);
        assertEquals(2.0, allocation.getResidual(), 1.0e-9);
    }

    @Test
    void sftdTakesAnUpgradeWhoseExtraCostEqualsTheRemainder() {
        EbpsmBudgetDistributor.Allocation allocation = new EbpsmBudgetDistributor(0.0)
                .distribute(
                        Collections.singletonList(task(1, Collections.<Integer>emptyList(), 8.0, 2.0)),
                        Arrays.asList(new EbpsmVmType(0, 100.0, 1.0, 0.0), new EbpsmVmType(1, 400.0, 6.0, 0.0)),
                        12.0);

        assertEquals(1, allocation.getVmTypes().get(1).intValue());
        assertEquals(12.0, allocation.getBudgets().get(1), 1.0e-9);
        assertEquals(0.0, allocation.getResidual(), 1.0e-9);
    }

    @Test
    void dtlLevelPrecedesEftAndParentsMayCarryHigherIds() {
        EbpsmVmType only = new EbpsmVmType(0, 100.0, 1.0, 0.0);
        List<EbpsmTask> tasks = Arrays.asList(
                single(1, Collections.singletonList(3), 1.0),
                single(2, Collections.<Integer>emptyList(), 5.0),
                single(3, Collections.<Integer>emptyList(), 1.0));

        EbpsmBudgetDistributor.Allocation allocation =
                new EbpsmBudgetDistributor(0.0).distribute(tasks, Collections.singletonList(only), 7.0);

        assertEquals(
                Arrays.asList(3, 2, 1),
                new ArrayList<Integer>(allocation.getBudgets().keySet()));
        assertEquals(0.0, allocation.getResidual(), 1.0e-9);
    }

    @Test
    void rejectsADependencyCycle() {
        List<EbpsmTask> tasks = Arrays.asList(
                single(1, Collections.singletonList(2), 1.0), single(2, Collections.singletonList(1), 1.0));
        assertThrows(IllegalArgumentException.class, () -> new EbpsmBudgetDistributor(0.0)
                .distribute(tasks, Collections.singletonList(new EbpsmVmType(0, 100.0, 1.0, 0.0)), 5.0));
    }

    @Test
    void costChargesVmAndContainerProvisioningWithOneSecondBilling() {
        EbpsmVmType type = new EbpsmVmType(0, 100.0, 2.0, 1.5);
        EbpsmTask task = single(1, Collections.<Integer>emptyList(), 2.2);

        assertEquals(10.0, new EbpsmBudgetDistributor(1.0).cost(task, type), 1.0e-9);
        assertEquals(100.0, type.getMips(), 0.0);
        assertThrows(IllegalArgumentException.class, () -> new EbpsmBudgetDistributor(1.0)
                .cost(task, new EbpsmVmType(1, 100.0, 1.0, 0.0)));
    }

    @Test
    void billsWholeSecondsFromZero() {
        assertEquals(0.0, EbpsmBudgetDistributor.billedSeconds(0.0), 0.0);
        assertEquals(1.0, EbpsmBudgetDistributor.billedSeconds(1.0), 0.0);
        assertEquals(2.0, EbpsmBudgetDistributor.billedSeconds(1.2), 0.0);
        assertThrows(IllegalArgumentException.class, () -> EbpsmBudgetDistributor.billedSeconds(-0.5));
        assertThrows(IllegalArgumentException.class, () -> EbpsmBudgetDistributor.billedSeconds(Double.NaN));
        assertThrows(
                IllegalArgumentException.class, () -> EbpsmBudgetDistributor.billedSeconds(Double.POSITIVE_INFINITY));
    }

    @Test
    void rejectsInvalidDistributionInputs() {
        EbpsmBudgetDistributor distributor = new EbpsmBudgetDistributor(0.0);
        List<EbpsmTask> tasks = diamond();
        assertThrows(IllegalArgumentException.class, () -> distributor.distribute(null, types(), 10.0));
        assertThrows(IllegalArgumentException.class, () -> distributor.distribute(tasks, null, 10.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> distributor.distribute(tasks, Collections.<EbpsmVmType>emptyList(), 10.0));
        assertThrows(
                IllegalArgumentException.class, () -> distributor.distribute(tasks, types(), Double.POSITIVE_INFINITY));
        List<EbpsmTask> slowOnly = Collections.singletonList(single(1, Collections.<Integer>emptyList(), 2.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> distributor.distribute(slowOnly, Arrays.asList(SLOW, new EbpsmVmType(0, 300.0, 9.0, 0.0)), 10.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> distributor.distribute(Arrays.asList(tasks.get(0), tasks.get(0)), types(), 10.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> distributor.distribute(tasks, Collections.singletonList(SLOW), 10.0));
    }

    @Test
    void rejectsAnInvalidContainerDelay() {
        assertThrows(IllegalArgumentException.class, () -> new EbpsmBudgetDistributor(-1.0));
        assertThrows(IllegalArgumentException.class, () -> new EbpsmBudgetDistributor(Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new EbpsmBudgetDistributor(Double.POSITIVE_INFINITY));
    }

    @Test
    void validatesTasksAndVmTypesAtTheirBoundaries() {
        Map<Integer, Double> one = Collections.singletonMap(0, 1.0);
        assertEquals(0, new EbpsmTask(0, Collections.<Integer>emptyList(), one).getTaskId());
        assertThrows(IllegalArgumentException.class, () -> new EbpsmTask(-1, Collections.<Integer>emptyList(), one));
        assertThrows(IllegalArgumentException.class, () -> new EbpsmTask(1, null, one));
        assertThrows(IllegalArgumentException.class, () -> new EbpsmTask(1, Collections.<Integer>emptyList(), null));
        assertThrows(
                IllegalArgumentException.class,
                () -> new EbpsmTask(1, Collections.<Integer>emptyList(), Collections.<Integer, Double>emptyMap()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new EbpsmTask(1, Collections.<Integer>emptyList(), Collections.singletonMap(0, 0.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new EbpsmTask(
                        1, Collections.<Integer>emptyList(), Collections.singletonMap(0, Double.POSITIVE_INFINITY)));

        EbpsmVmType free = new EbpsmVmType(0, 100.0, 0.0, 0.0);
        assertEquals(0, free.getVmTypeId());
        assertEquals(0.0, free.getCostPerSecond(), 0.0);
        assertEquals(0.0, free.getProvisioningDelaySeconds(), 0.0);
        assertThrows(IllegalArgumentException.class, () -> new EbpsmVmType(-1, 100.0, 1.0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> new EbpsmVmType(0, 0.0, 1.0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> new EbpsmVmType(0, 100.0, -1.0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> new EbpsmVmType(0, 100.0, 1.0, -1.0));
        assertThrows(IllegalArgumentException.class, () -> new EbpsmVmType(0, Double.POSITIVE_INFINITY, 1.0, 0.0));
        assertThrows(IllegalArgumentException.class, () -> new EbpsmVmType(0, 100.0, Double.POSITIVE_INFINITY, 0.0));
        assertThrows(IllegalArgumentException.class, () -> new EbpsmVmType(0, 100.0, 1.0, Double.POSITIVE_INFINITY));
    }

    static List<EbpsmTask> diamond() {
        return Arrays.asList(
                task(1, Collections.<Integer>emptyList(), 4.0, 2.0),
                task(2, Collections.singletonList(1), 6.0, 3.0),
                task(3, Collections.singletonList(1), 2.0, 1.0),
                task(4, Arrays.asList(2, 3), 4.0, 2.0));
    }

    static List<EbpsmVmType> types() {
        return Arrays.asList(SLOW, FAST);
    }

    private static EbpsmTask task(int id, List<Integer> parents, double slow, double fast) {
        Map<Integer, Double> processing = new LinkedHashMap<Integer, Double>();
        processing.put(0, slow);
        processing.put(1, fast);
        return new EbpsmTask(id, parents, processing);
    }

    private static EbpsmTask single(int id, List<Integer> parents, double seconds) {
        return new EbpsmTask(id, parents, Collections.singletonMap(0, seconds));
    }
}
