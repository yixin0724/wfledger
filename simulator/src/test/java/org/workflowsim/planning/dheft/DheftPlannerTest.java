package org.workflowsim.planning.dheft;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;

class DheftPlannerTest {

    @Test
    void usesMinimumPairwiseBandwidthForCrossVmCommunication() {
        DheftTask first = new DheftTask(
                1,
                values(1.0, 2.0),
                Collections.<Integer>emptyList(),
                Collections.singletonMap(2, new DheftEdge(2, 100.0)));
        DheftTask second = new DheftTask(2, values(5.0, 1.0), Collections.singletonList(1), Collections.emptyMap());
        Map<Integer, Double> bandwidth = new LinkedHashMap<Integer, Double>();
        bandwidth.put(0, 100.0);
        bandwidth.put(1, 50.0);

        DheftSchedule schedule = new DheftPlanner().schedule(new DheftProblem(Arrays.asList(first, second), bandwidth));

        assertEquals(0, schedule.getVmId(1));
        assertEquals(1, schedule.getVmId(2));
        assertEquals(3.0, schedule.getTaskPlan(2).getStartSeconds(), 1.0e-9);
        assertEquals(4.0, schedule.getMakespanSeconds(), 1.0e-9);
    }

    @Test
    void schedulesTheWholeCurrentReadyWaveBeforeReleasingItsChildren() {
        DheftTask first = new DheftTask(
                1,
                values(1.0, 100.0),
                Collections.<Integer>emptyList(),
                Collections.singletonMap(2, new DheftEdge(2, 0.0)));
        DheftTask child = new DheftTask(2, values(10.0, 11.0), Collections.singletonList(1), Collections.emptyMap());
        DheftTask independent =
                new DheftTask(3, values(10.0, 15.0), Collections.<Integer>emptyList(), Collections.emptyMap());
        Map<Integer, Double> bandwidthBytesPerSecond = new LinkedHashMap<Integer, Double>();
        bandwidthBytesPerSecond.put(0, 1.0);
        bandwidthBytesPerSecond.put(1, 1.0);

        DheftSchedule schedule = new DheftPlanner()
                .schedule(new DheftProblem(Arrays.asList(first, child, independent), bandwidthBytesPerSecond));

        assertEquals(0, schedule.getVmId(3));
        assertEquals(1.0, schedule.getTaskPlan(3).getStartSeconds(), 1.0e-9);
        assertEquals(1, schedule.getVmId(2));
        assertEquals(1.0, schedule.getTaskPlan(2).getStartSeconds(), 1.0e-9);
        assertEquals(12.0, schedule.getMakespanSeconds(), 1.0e-9);
    }

    @Test
    void parentOnTheSameVmAddsNoCommunicationTime() {
        DheftTask parent = new DheftTask(
                1,
                values(2.0, 1.0),
                Collections.<Integer>emptyList(),
                Collections.singletonMap(2, new DheftEdge(2, 100.0)));
        DheftTask child = new DheftTask(2, values(1.0, 2.0), Collections.singletonList(1), Collections.emptyMap());
        Map<Integer, Double> bandwidth = new LinkedHashMap<Integer, Double>();
        bandwidth.put(0, 50.0);
        bandwidth.put(1, 50.0);

        DheftSchedule schedule = new DheftPlanner().schedule(new DheftProblem(Arrays.asList(parent, child), bandwidth));

        assertEquals(1, schedule.getTaskPlan(1).getVmId());
        assertEquals(1.0, schedule.getTaskPlan(1).getFinishSeconds(), 1.0e-9);
        assertEquals(1, schedule.getTaskPlan(2).getVmId());
        assertEquals(1.0, schedule.getTaskPlan(2).getStartSeconds(), 1.0e-9);
        assertEquals(3.0, schedule.getMakespanSeconds(), 1.0e-9);
    }

    @Test
    void readyWaveIsScheduledInTaskIdOrderRegardlessOfDeclarationOrder() {
        DheftTask second =
                new DheftTask(2, values(1.0, 10.0), Collections.<Integer>emptyList(), Collections.emptyMap());
        DheftTask first = new DheftTask(1, values(1.0, 10.0), Collections.<Integer>emptyList(), Collections.emptyMap());
        Map<Integer, Double> bandwidth = new LinkedHashMap<Integer, Double>();
        bandwidth.put(0, 1.0);
        bandwidth.put(1, 1.0);

        DheftSchedule schedule = new DheftPlanner().schedule(new DheftProblem(Arrays.asList(second, first), bandwidth));

        assertEquals(0.0, schedule.getTaskPlan(1).getStartSeconds(), 1.0e-9);
        assertEquals(1.0, schedule.getTaskPlan(2).getStartSeconds(), 1.0e-9);
        assertEquals(2.0, schedule.getMakespanSeconds(), 1.0e-9);
        assertEquals(Arrays.asList(1, 2), taskIds(schedule.getTaskPlans()));
        Map<Integer, Integer> expectedMapping = new LinkedHashMap<Integer, Integer>();
        expectedMapping.put(1, 0);
        expectedMapping.put(2, 0);
        assertEquals(expectedMapping, schedule.getMapping());
    }

    @Test
    void equalFinishTimesSelectTheLowerVmId() {
        Map<Integer, Double> compute = new LinkedHashMap<Integer, Double>();
        compute.put(5, 3.0);
        compute.put(2, 3.0);
        DheftTask task = new DheftTask(1, compute, Collections.<Integer>emptyList(), Collections.emptyMap());
        Map<Integer, Double> bandwidth = new LinkedHashMap<Integer, Double>();
        bandwidth.put(5, 1.0);
        bandwidth.put(2, 1.0);

        DheftSchedule schedule =
                new DheftPlanner().schedule(new DheftProblem(Collections.singletonList(task), bandwidth));

        assertEquals(2, schedule.getVmId(1));
        assertEquals(3.0, schedule.getMakespanSeconds(), 1.0e-9);
    }

    @Test
    void rejectsCycle() {
        DheftTask first = new DheftTask(
                1, values(1.0), Collections.singletonList(2), Collections.singletonMap(2, new DheftEdge(2, 0.0)));
        DheftTask second = new DheftTask(
                2, values(1.0), Collections.singletonList(1), Collections.singletonMap(1, new DheftEdge(1, 0.0)));
        Map<Integer, Double> bandwidth = Collections.singletonMap(0, 100.0);
        assertThrows(IllegalArgumentException.class, () -> new DheftPlanner()
                .schedule(new DheftProblem(Arrays.asList(first, second), bandwidth)));
    }

    private static List<Integer> taskIds(List<DheftSchedule.Entry> entries) {
        List<Integer> ids = new ArrayList<Integer>();
        for (DheftSchedule.Entry entry : entries) {
            ids.add(entry.getTaskId());
        }
        return ids;
    }

    private static Map<Integer, Double> values(double... numbers) {
        Map<Integer, Double> result = new LinkedHashMap<Integer, Double>();
        for (int index = 0; index < numbers.length; index++) {
            result.put(index, numbers[index]);
        }
        return result;
    }
}
