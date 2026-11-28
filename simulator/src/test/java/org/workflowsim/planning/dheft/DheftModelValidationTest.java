package org.workflowsim.planning.dheft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class DheftModelValidationTest {

    @Test
    void edgeAcceptsTaskZeroAndZeroBytesButRejectsNegativeOrNonFiniteValues() {
        DheftEdge edge = new DheftEdge(0, 0.0);
        assertEquals(0, edge.getChildTaskId());
        assertEquals(0.0, edge.getDataBytes(), 0.0);
        assertEquals(7, new DheftEdge(7, 1.0).getChildTaskId());

        assertThrows(IllegalArgumentException.class, () -> new DheftEdge(-1, 1.0));
        assertThrows(IllegalArgumentException.class, () -> new DheftEdge(1, -1.0));
        assertThrows(IllegalArgumentException.class, () -> new DheftEdge(1, Double.NaN));
        assertThrows(IllegalArgumentException.class, () -> new DheftEdge(1, Double.POSITIVE_INFINITY));
    }

    @Test
    void taskRequiresNonNegativeIdAndPositiveFiniteComputeTimes() {
        assertEquals(0, new DheftTask(0, compute(0, 1.0), none(), noEdges()).getTaskId());

        assertThrows(IllegalArgumentException.class, () -> new DheftTask(-1, compute(0, 1.0), none(), noEdges()));
        assertThrows(IllegalArgumentException.class, () -> new DheftTask(1, null, none(), noEdges()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new DheftTask(1, new LinkedHashMap<Integer, Double>(), none(), noEdges()));
        assertThrows(IllegalArgumentException.class, () -> new DheftTask(1, compute(0, 1.0), null, noEdges()));
        assertThrows(IllegalArgumentException.class, () -> new DheftTask(1, compute(0, 1.0), none(), null));
        assertThrows(IllegalArgumentException.class, () -> new DheftTask(1, compute(0, 0.0), none(), noEdges()));
        assertThrows(IllegalArgumentException.class, () -> new DheftTask(1, compute(0, -1.0), none(), noEdges()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new DheftTask(1, compute(0, Double.POSITIVE_INFINITY), none(), noEdges()));
        assertThrows(IllegalArgumentException.class, () -> new DheftTask(1, compute(0, Double.NaN), none(), noEdges()));
    }

    @Test
    void problemRejectsMissingTasksDuplicatesAndInvalidBandwidthDeclarations() {
        DheftTask task = new DheftTask(1, compute(0, 1.0), none(), noEdges());
        Map<Integer, Double> bandwidth = Collections.singletonMap(0, 1.0);

        assertThrows(IllegalArgumentException.class, () -> new DheftProblem(null, bandwidth));
        assertThrows(
                IllegalArgumentException.class, () -> new DheftProblem(Collections.<DheftTask>emptyList(), bandwidth));
        assertThrows(IllegalArgumentException.class, () -> new DheftProblem(Collections.singletonList(task), null));
        assertEquals(
                "DHEFT requires tasks and VM bandwidth declarations",
                assertThrows(
                                IllegalArgumentException.class,
                                () -> new DheftProblem(
                                        Collections.singletonList(task), Collections.<Integer, Double>emptyMap()))
                        .getMessage());
        assertThrows(IllegalArgumentException.class, () -> new DheftProblem(Arrays.asList(task, task), bandwidth));
        assertThrows(
                IllegalArgumentException.class,
                () -> new DheftProblem(Collections.singletonList(task), Collections.singletonMap(9, 1.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new DheftProblem(Collections.singletonList(task), Collections.singletonMap(0, 0.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new DheftProblem(Collections.singletonList(task), Collections.singletonMap(0, -1.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new DheftProblem(
                        Collections.singletonList(task), Collections.singletonMap(0, Double.POSITIVE_INFINITY)));
    }

    @Test
    void unknownTaskLookupsFailInsteadOfReturningNull() {
        DheftTask task = new DheftTask(1, compute(0, 1.0), none(), noEdges());
        DheftProblem problem = new DheftProblem(Collections.singletonList(task), Collections.singletonMap(0, 1.0));
        DheftSchedule schedule = new DheftPlanner().schedule(problem);

        assertThrows(IllegalArgumentException.class, () -> problem.getTask(2));
        assertThrows(IllegalArgumentException.class, () -> schedule.getTaskPlan(2));
    }

    private static Map<Integer, Double> compute(int vmId, double seconds) {
        Map<Integer, Double> result = new LinkedHashMap<Integer, Double>();
        result.put(vmId, seconds);
        return result;
    }

    private static List<Integer> none() {
        return Collections.<Integer>emptyList();
    }

    private static Map<Integer, DheftEdge> noEdges() {
        return Collections.<Integer, DheftEdge>emptyMap();
    }
}
