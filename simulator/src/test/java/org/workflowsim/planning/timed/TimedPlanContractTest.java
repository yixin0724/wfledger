package org.workflowsim.planning.timed;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.workflowsim.platform.PlatformProfile;

class TimedPlanContractTest {

    private static final double EPSILON = 1.0e-9;
    private static final List<PlatformProfile.CarbonWindow> FLAT =
            Collections.singletonList(new PlatformProfile.CarbonWindow(0.0, 10.0, 0.0));
    private static final List<Integer> NONE = Collections.<Integer>emptyList();

    @Test
    void activityRejectsInvalidFields() {
        assertThrows(IllegalArgumentException.class, () -> activity(-1, 0, 0, 1.0, 0.0, 0.0, 1.0, NONE));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimedActivity(0, -1, TimedActivityType.COMPUTE, 0, 0, 1.0, 0.0, 0.0, 1.0, NONE));
        assertThrows(IllegalArgumentException.class, () -> activity(0, -1, 0, 1.0, 0.0, 0.0, 1.0, NONE));
        assertThrows(IllegalArgumentException.class, () -> activity(0, 0, -1, 1.0, 0.0, 0.0, 1.0, NONE));
        assertThrows(
                IllegalArgumentException.class, () -> new TimedActivity(0, 0, null, 0, 0, 1.0, 0.0, 0.0, 1.0, NONE));
        assertThrows(IllegalArgumentException.class, () -> activity(0, 0, 0, 0.0, 0.0, 0.0, 1.0, NONE));
        assertThrows(IllegalArgumentException.class, () -> activity(0, 0, 0, Double.NaN, 0.0, 0.0, 1.0, NONE));
        assertThrows(
                IllegalArgumentException.class, () -> activity(0, 0, 0, Double.POSITIVE_INFINITY, 0.0, 0.0, 1.0, NONE));
        assertThrows(IllegalArgumentException.class, () -> activity(0, 0, 0, 1.0, -1.0, 0.0, 1.0, NONE));
        assertThrows(
                IllegalArgumentException.class, () -> activity(0, 0, 0, 1.0, Double.POSITIVE_INFINITY, 0.0, 1.0, NONE));
        assertThrows(IllegalArgumentException.class, () -> activity(0, 0, 0, 1.0, 0.0, -1.0, 1.0, NONE));
        assertThrows(
                IllegalArgumentException.class,
                () -> activity(0, 0, 0, 1.0, 0.0, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, NONE));
        assertThrows(IllegalArgumentException.class, () -> activity(0, 0, 0, 1.0, 0.0, 2.0, 1.0, NONE));
        assertThrows(
                IllegalArgumentException.class, () -> activity(0, 0, 0, 1.0, 0.0, 0.0, Double.POSITIVE_INFINITY, NONE));
        assertThrows(IllegalArgumentException.class, () -> activity(0, 0, 0, 1.0, 0.0, 0.0, 1.0, null));
    }

    @Test
    void activityAcceptsBoundaryValuesAndKeepsItsIdentity() {
        TimedActivity zero = new TimedActivity(0, 0, TimedActivityType.COMMUNICATION, 0, 0, 0.5, 0.0, 4.0, 4.0, NONE);
        assertEquals(0.0, zero.getDynamicWatts(), EPSILON);
        TimedActivity other =
                new TimedActivity(5, 9, TimedActivityType.COMPUTE, 2, 1, 2.0, 3.0, 4.0, 10.0, Arrays.asList(1, 2));
        assertEquals(9, other.getLogicalTaskId());
        assertEquals(6.0, other.getDynamicWatts(), EPSILON);
        assertEquals(5.0, other.getFinishSeconds(), EPSILON);
        TimedActivity moved = other.withStartSeconds(7.0);
        assertEquals(9, moved.getLogicalTaskId());
        assertEquals(9.0, moved.getFinishSeconds(), EPSILON);
        assertEquals(Arrays.asList(1, 2), moved.getPredecessorActivityIds());
    }

    @Test
    void planRejectsMalformedInputs() {
        TimedActivity one = activity(1, 0, 0, 1.0, 0.0, 0.0, 1.0, NONE);
        List<TimedActivity> single = Collections.singletonList(one);
        Map<Integer, Double> none = Collections.<Integer, Double>emptyMap();
        assertThrows(IllegalArgumentException.class, () -> new TimedPlan(null, FLAT, 10.0, none));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimedPlan(Collections.<TimedActivity>emptyList(), FLAT, 10.0, none));
        assertThrows(IllegalArgumentException.class, () -> new TimedPlan(single, FLAT, 0.0, none));
        assertThrows(IllegalArgumentException.class, () -> new TimedPlan(single, FLAT, Double.NaN, none));
        assertThrows(IllegalArgumentException.class, () -> new TimedPlan(single, FLAT, Double.POSITIVE_INFINITY, none));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimedPlan(Arrays.asList(one, activity(1, 1, 0, 1.0, 0.0, 0.0, 1.0, NONE)), FLAT, 10.0, none));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimedPlan(Arrays.asList(one, activity(2, 0, 0, 1.0, 0.0, 0.0, 1.0, NONE)), FLAT, 10.0, none));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimedPlan(
                        Collections.singletonList(activity(1, 0, 0, 1.0, 0.0, 0.0, 1.0, Collections.singletonList(1))),
                        FLAT,
                        10.0,
                        none));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimedPlan(
                        Collections.singletonList(activity(1, 0, 0, 1.0, 0.0, 0.0, 1.0, Collections.singletonList(9))),
                        FLAT,
                        10.0,
                        none));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimedPlan(Arrays.asList(one, activity(2, 0, 1, 1.0, 0.0, 0.5, 1.0, NONE)), FLAT, 10.0, none));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimedPlan(single, FLAT, 10.0, Collections.singletonMap(0, -1.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimedPlan(single, FLAT, 10.0, Collections.singletonMap(0, Double.POSITIVE_INFINITY)));
    }

    @Test
    void planRejectsIncompleteOrMisalignedWindows() {
        List<TimedActivity> single = Collections.singletonList(activity(1, 0, 0, 1.0, 0.0, 0.0, 1.0, NONE));
        Map<Integer, Double> none = Collections.<Integer, Double>emptyMap();
        assertThrows(IllegalArgumentException.class, () -> new TimedPlan(single, null, 10.0, none));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimedPlan(single, Collections.<PlatformProfile.CarbonWindow>emptyList(), 10.0, none));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimedPlan(
                        single,
                        Collections.singletonList(new PlatformProfile.CarbonWindow(1.0, 10.0, 0.0)),
                        10.0,
                        none));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimedPlan(
                        single,
                        Arrays.asList(
                                new PlatformProfile.CarbonWindow(0.0, 4.0, 0.0),
                                new PlatformProfile.CarbonWindow(5.0, 10.0, 0.0)),
                        10.0,
                        none));
        assertThrows(
                IllegalArgumentException.class,
                () -> new TimedPlan(
                        single,
                        Arrays.asList(
                                new PlatformProfile.CarbonWindow(0.0, 6.0, 0.0),
                                new PlatformProfile.CarbonWindow(5.0, 10.0, 0.0)),
                        10.0,
                        none));
        assertThrows(IllegalArgumentException.class, () -> new TimedPlan(single, FLAT, 9.0, none));
        assertThrows(IllegalArgumentException.class, () -> new TimedPlan(single, FLAT, 11.0, none));
    }

    @Test
    void planIndexesActivitiesByIdAndCountsIdleOncePerResource() {
        TimedPlan plan = new TimedPlan(
                Arrays.asList(
                        activity(3, 1, 0, 2.0, 1.0, 3.0, 5.0, NONE),
                        activity(1, 0, 0, 1.0, 0.0, 2.0, 4.0, NONE),
                        activity(2, 0, 1, 1.0, 4.0, 2.0, 4.0, Collections.singletonList(1))),
                FLAT,
                10.0,
                null,
                Arrays.asList(3, 1, 2));

        assertEquals(1, plan.getActivities().get(0).getActivityId());
        assertEquals(3, plan.getActivities().get(2).getActivityId());
        assertEquals(5.0, plan.getIdleWattsSum(), EPSILON);
        assertEquals(5.0, plan.getMakespanSeconds(), EPSILON);
        assertEquals(Arrays.asList(3, 1, 2), plan.getDecisionOrderActivityIds());
        assertThrows(IllegalArgumentException.class, () -> plan.getActivity(7));
        Map<Integer, Double> expectedIdle = new LinkedHashMap<Integer, Double>();
        expectedIdle.put(1, 3.0);
        expectedIdle.put(0, 2.0);
        assertEquals(expectedIdle, plan.getDeclaredIdleWattsByResource());
    }

    @Test
    void evaluatorIntegratesExcessOverEveryBoundary() {
        List<PlatformProfile.CarbonWindow> windows = Arrays.asList(
                new PlatformProfile.CarbonWindow(0.0, 2.0, 10.0),
                new PlatformProfile.CarbonWindow(2.0, 6.0, 30.0),
                new PlatformProfile.CarbonWindow(6.0, 10.0, 0.0));
        TimedPlan plan = new TimedPlan(
                Arrays.asList(
                        activity(1, 0, 0, 3.0, 1.0, 5.0, 25.0, NONE), activity(2, 1, 0, 2.0, 3.0, 5.0, 15.0, NONE)),
                windows,
                10.0,
                Collections.<Integer, Double>emptyMap());

        PlanEvaluation evaluation = new CarbonExcessEvaluator().evaluate(plan);

        assertEquals(20.0 + 10.0 + 40.0, evaluation.getCarbonExcessWattSeconds(), EPSILON);
        assertEquals(5.0, evaluation.getMakespanSeconds(), EPSILON);
        assertEquals(2, evaluation.getMetrics().size());
        assertThrows(IllegalArgumentException.class, () -> new CarbonExcessEvaluator().evaluate(null));
    }

    @Test
    void evaluationRejectsMissingOrNonFiniteMetrics() {
        assertThrows(IllegalArgumentException.class, () -> new PlanEvaluation(null));
        assertThrows(
                IllegalArgumentException.class,
                () -> new PlanEvaluation(Collections.<String, Double>singletonMap("x", null)));
        assertThrows(
                IllegalArgumentException.class, () -> new PlanEvaluation(Collections.singletonMap("x", Double.NaN)));
        PlanEvaluation evaluation = new PlanEvaluation(Collections.singletonMap("x", 2.5));
        assertEquals(2.5, evaluation.getMetric("x"), EPSILON);
        assertThrows(IllegalArgumentException.class, () -> evaluation.getMetric("y"));
    }

    @Test
    void communicationSpecRejectsInvalidLinks() {
        Map<String, Double> edge = Collections.singletonMap("1->2", 1.0);
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedCommunicationSpec(-1, 1, 9, 0.0, 1.0, edge));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedCommunicationSpec(0, -1, 9, 0.0, 1.0, edge));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedCommunicationSpec(0, 1, -1, 0.0, 1.0, edge));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedCommunicationSpec(1, 1, 9, 0.0, 1.0, edge));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedCommunicationSpec(0, 1, 9, -1.0, 1.0, edge));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedCommunicationSpec(
                        0, 1, 9, Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY, edge));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedCommunicationSpec(0, 1, 9, 2.0, 1.0, edge));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedCommunicationSpec(0, 1, 9, 0.0, Double.POSITIVE_INFINITY, edge));
        assertThrows(IllegalArgumentException.class, () -> new CaWoSchedCommunicationSpec(0, 1, 9, 0.0, 1.0, null));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedCommunicationSpec(0, 1, 9, 0.0, 1.0, Collections.<String, Double>emptyMap()));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedCommunicationSpec(0, 1, 9, 0.0, 1.0, Collections.singletonMap(null, 1.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedCommunicationSpec(0, 1, 9, 0.0, 1.0, Collections.singletonMap("1-2", 1.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedCommunicationSpec(
                        0, 1, 9, 0.0, 1.0, Collections.<String, Double>singletonMap("1->2", null)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedCommunicationSpec(0, 1, 9, 0.0, 1.0, Collections.singletonMap("1->2", 0.0)));
        assertThrows(
                IllegalArgumentException.class,
                () -> new CaWoSchedCommunicationSpec(
                        0, 1, 9, 0.0, 1.0, Collections.singletonMap("1->2", Double.POSITIVE_INFINITY)));
        CaWoSchedCommunicationSpec zero = new CaWoSchedCommunicationSpec(0, 1, 0, 3.0, 3.0, edge);
        assertEquals(0, zero.getSourceVmId());
        assertEquals(1, zero.getDestinationVmId());
        assertThrows(IllegalArgumentException.class, () -> zero.durationFor(2, 1));
        assertEquals(1.0, zero.durationFor(1, 2), EPSILON);
    }

    @Test
    void communicationActivitiesAreOrderedPerLinkAndNumberedAfterComputeIds() {
        TimedPlan compute = new TimedPlan(
                Arrays.asList(
                        activity(1, 0, 0, 1.0, 0.0, 1.0, 2.0, NONE),
                        activity(2, 0, 1, 1.0, 1.0, 1.0, 2.0, Collections.singletonList(1)),
                        activity(4, 1, 0, 1.0, 4.0, 1.0, 2.0, Arrays.asList(2, 1))),
                FLAT,
                10.0,
                Collections.<Integer, Double>emptyMap());
        Map<String, Double> durations = new LinkedHashMap<String, Double>();
        durations.put("1->4", 0.5);
        durations.put("2->4", 0.25);
        CaWoSchedCommunicationSpec link = new CaWoSchedCommunicationSpec(0, 1, 7, 0.5, 1.5, durations);

        TimedPlan enhanced = CommunicationEnhancedPlan.fromComputePlan(compute, Collections.singletonList(link));

        TimedActivity firstTransfer = enhanced.getActivity(5);
        TimedActivity secondTransfer = enhanced.getActivity(6);
        assertEquals(TimedActivityType.COMMUNICATION, firstTransfer.getType());
        assertEquals(Collections.singletonList(2), firstTransfer.getPredecessorActivityIds());
        assertEquals(0, firstTransfer.getOrderOnResource());
        assertEquals(0.25, firstTransfer.getDurationSeconds(), EPSILON);
        assertEquals(2.0, firstTransfer.getStartSeconds(), EPSILON);
        assertEquals(2, firstTransfer.getLogicalTaskId());
        assertEquals(Collections.singletonList(1), secondTransfer.getPredecessorActivityIds());
        assertEquals(1, secondTransfer.getOrderOnResource());
        assertEquals(0.5, secondTransfer.getDurationSeconds(), EPSILON);
        assertEquals(Arrays.asList(5, 6), enhanced.getActivity(4).getPredecessorActivityIds());
        assertEquals(Collections.singletonList(1), enhanced.getActivity(2).getPredecessorActivityIds());
        assertEquals(2.5, enhanced.getIdleWattsSum(), EPSILON);
    }

    @Test
    void communicationEnhancementRejectsInvalidLinkSets() {
        TimedPlan compute = new TimedPlan(
                Arrays.asList(
                        activity(1, 0, 0, 1.0, 0.0, 1.0, 2.0, NONE),
                        activity(2, 1, 0, 1.0, 1.0, 1.0, 2.0, Collections.singletonList(1))),
                FLAT,
                10.0,
                Collections.<Integer, Double>emptyMap());
        Map<String, Double> edge = Collections.singletonMap("1->2", 1.0);
        CaWoSchedCommunicationSpec link = new CaWoSchedCommunicationSpec(0, 1, 7, 0.0, 1.0, edge);
        assertThrows(
                IllegalArgumentException.class,
                () -> CommunicationEnhancedPlan.fromComputePlan(null, Collections.singletonList(link)));
        assertThrows(IllegalArgumentException.class, () -> CommunicationEnhancedPlan.fromComputePlan(compute, null));
        assertThrows(
                IllegalArgumentException.class,
                () -> CommunicationEnhancedPlan.fromComputePlan(
                        compute, Arrays.asList(link, new CaWoSchedCommunicationSpec(0, 1, 8, 0.0, 1.0, edge))));
        assertThrows(
                IllegalArgumentException.class,
                () -> CommunicationEnhancedPlan.fromComputePlan(
                        compute, Collections.singletonList(new CaWoSchedCommunicationSpec(0, 1, 1, 0.0, 1.0, edge))));
    }

    private static TimedActivity activity(
            int id,
            int resource,
            int order,
            double duration,
            double start,
            double idle,
            double active,
            List<Integer> predecessors) {
        return new TimedActivity(
                id, id, TimedActivityType.COMPUTE, resource, order, duration, start, idle, active, predecessors);
    }
}
