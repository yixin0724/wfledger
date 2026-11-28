package org.workflowsim.scheduling.ebpsm;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

import org.junit.jupiter.api.Test;

class EbpsmBudgetLedgerTest {

    @Test
    void cheaperCompletionReleasesSpareBudgetToUnscheduledTasks() {
        EbpsmBudgetLedger ledger = ledger();
        ledger.markScheduled(1);
        ledger.completed(1, 6.0);

        assertEquals(6.0, ledger.budgetOf(3), 1.0e-9);
        assertEquals(7.0, ledger.budgetOf(2), 1.0e-9);
        assertEquals(5.0, ledger.budgetOf(4), 1.0e-9);
        assertEquals(1.0, ledger.spareBudget(0), 1.0e-9);
        assertConserved(ledger);
        assertThrows(IllegalStateException.class, () -> ledger.budgetOf(1));
    }

    @Test
    void costlierCompletionChargesTheDebtToUnscheduledTasks() {
        EbpsmBudgetLedger ledger = ledger();
        ledger.markScheduled(1);
        ledger.completed(1, 14.0);

        assertEquals(3.0, ledger.budgetOf(3), 1.0e-9);
        assertEquals(7.0, ledger.budgetOf(2), 1.0e-9);
        assertEquals(5.0, ledger.budgetOf(4), 1.0e-9);
        assertEquals(-4.0, ledger.spareBudget(0), 1.0e-9);
        assertConserved(ledger);
    }

    @Test
    void failedAttemptIsChargedAndItsTaskRejoinsTheUnscheduledSet() {
        EbpsmBudgetLedger ledger = ledger();
        ledger.markScheduled(1);
        ledger.failed(1, 3.0);

        assertEquals(5.0, ledger.budgetOf(1), 1.0e-9);
        assertEquals(3.0, ledger.budgetOf(3), 1.0e-9);
        assertEquals(7.0, ledger.budgetOf(2), 1.0e-9);
        assertEquals(5.0, ledger.budgetOf(4), 1.0e-9);
        assertEquals(2.0, ledger.spareBudget(0), 1.0e-9);
        assertEquals(3.0, ledger.spentBudget(0), 1.0e-9);
        assertConserved(ledger);
        ledger.markScheduled(1);
    }

    @Test
    void rejectsACompletionOfAnUndispatchedTask() {
        EbpsmBudgetLedger ledger = ledger();
        assertThrows(IllegalStateException.class, () -> ledger.completed(2, 1.0));
    }

    @Test
    void completionExactlyAtTheAvailablePoolLeavesNoDebt() {
        EbpsmBudgetLedger ledger = ledger();
        ledger.markScheduled(1);
        ledger.completed(1, 10.0);

        assertEquals(3.0, ledger.budgetOf(3), 1.0e-9);
        assertEquals(7.0, ledger.budgetOf(2), 1.0e-9);
        assertEquals(5.0, ledger.budgetOf(4), 1.0e-9);
        assertEquals(0.0, ledger.spareBudget(0), 1.0e-9);
        assertConserved(ledger);
    }

    @Test
    void tracksWorkflowMembershipAndRejectsUnknownTasks() {
        Map<Integer, java.util.List<EbpsmTask>> tasks = new TreeMap<Integer, java.util.List<EbpsmTask>>();
        tasks.put(0, Collections.singletonList(task(1)));
        tasks.put(4, Collections.singletonList(task(2)));
        Map<Integer, Double> budgets = new TreeMap<Integer, Double>();
        budgets.put(0, 5.0);
        budgets.put(4, 5.0);
        EbpsmBudgetLedger ledger =
                new EbpsmBudgetLedger(new EbpsmBudgetDistributor(0.0), Collections.singletonList(TYPE), tasks, budgets);

        assertEquals(0, ledger.workflowOf(1));
        assertEquals(4, ledger.workflowOf(2));
        assertEquals(5.0, ledger.workflowBudget(4), 0.0);
        assertThrows(IllegalStateException.class, () -> ledger.workflowOf(9));
        assertThrows(IllegalStateException.class, () -> ledger.budgetOf(9));
        assertThrows(IllegalArgumentException.class, () -> ledger.spareBudget(7));
    }

    @Test
    void rejectsDoubleDispatchAndInvalidActualCosts() {
        EbpsmBudgetLedger ledger = ledger();
        ledger.markScheduled(1);
        assertThrows(IllegalStateException.class, () -> ledger.markScheduled(1));
        assertThrows(IllegalArgumentException.class, () -> ledger.completed(1, -1.0));
        assertThrows(IllegalArgumentException.class, () -> ledger.completed(1, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> ledger.failed(1, Double.POSITIVE_INFINITY));
        ledger.completed(1, 0.0);
        assertEquals(6.0, ledger.budgetOf(3), 1.0e-9);
        assertEquals(12.0, ledger.budgetOf(2), 1.0e-9);
        assertEquals(5.0, ledger.budgetOf(4), 1.0e-9);
        assertEquals(2.0, ledger.spareBudget(0), 1.0e-9);
        assertConserved(ledger);
    }

    @Test
    void rejectsInconsistentConstructionInputs() {
        Map<Integer, java.util.List<EbpsmTask>> tasks = new TreeMap<Integer, java.util.List<EbpsmTask>>();
        tasks.put(0, Collections.singletonList(task(1)));
        EbpsmBudgetDistributor distributor = new EbpsmBudgetDistributor(0.0);
        java.util.List<EbpsmVmType> types = Collections.singletonList(TYPE);
        Map<Integer, Double> budget = Collections.singletonMap(0, 5.0);
        assertThrows(IllegalArgumentException.class, () -> new EbpsmBudgetLedger(null, types, tasks, budget));
        assertThrows(IllegalArgumentException.class, () -> new EbpsmBudgetLedger(distributor, null, tasks, budget));
        assertThrows(IllegalArgumentException.class, () -> new EbpsmBudgetLedger(distributor, types, null, budget));
        assertThrows(IllegalArgumentException.class, () -> new EbpsmBudgetLedger(distributor, types, tasks, null));
        Map<Integer, Double> extra = new TreeMap<Integer, Double>(budget);
        extra.put(1, 5.0);
        assertThrows(IllegalArgumentException.class, () -> new EbpsmBudgetLedger(distributor, types, tasks, extra));
        assertThrows(
                IllegalArgumentException.class,
                () -> new EbpsmBudgetLedger(distributor, types, tasks, Collections.<Integer, Double>emptyMap()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new EbpsmBudgetLedger(distributor, types, tasks, Collections.singletonMap(0, 0.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new EbpsmBudgetLedger(
                        distributor, types, tasks, Collections.singletonMap(0, Double.POSITIVE_INFINITY)));
        Map<Integer, java.util.List<EbpsmTask>> shared = new TreeMap<Integer, java.util.List<EbpsmTask>>(tasks);
        shared.put(1, Collections.singletonList(task(1)));
        Map<Integer, Double> both = new TreeMap<Integer, Double>(extra);
        assertThrows(IllegalArgumentException.class, () -> new EbpsmBudgetLedger(distributor, types, shared, both));
    }

    private static final EbpsmVmType TYPE = new EbpsmVmType(0, 100.0, 1.0, 0.0);

    private static EbpsmTask task(int id) {
        return new EbpsmTask(id, Collections.<Integer>emptyList(), Collections.singletonMap(0, 2.0));
    }

    private static void assertConserved(EbpsmBudgetLedger ledger) {
        assertEquals(
                ledger.workflowBudget(0),
                ledger.spentBudget(0) + ledger.committedBudget(0) + ledger.spareBudget(0),
                1.0e-9);
    }

    private static EbpsmBudgetLedger ledger() {
        Map<Integer, java.util.List<EbpsmTask>> tasks = new TreeMap<Integer, java.util.List<EbpsmTask>>();
        tasks.put(0, EbpsmBudgetDistributorTest.diamond());
        EbpsmBudgetLedger ledger = new EbpsmBudgetLedger(
                new EbpsmBudgetDistributor(1.0),
                EbpsmBudgetDistributorTest.types(),
                tasks,
                Collections.singletonMap(0, 25.0));
        assertEquals(9.0, ledger.budgetOf(1), 1.0e-9);
        assertEquals(1.0, ledger.spareBudget(0), 1.0e-9);
        return ledger;
    }
}
