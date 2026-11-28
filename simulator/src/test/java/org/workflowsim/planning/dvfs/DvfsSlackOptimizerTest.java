package org.workflowsim.planning.dvfs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.workflowsim.platform.PlatformProfile;

class DvfsSlackOptimizerTest {

    @Test
    void acceptsLowerTiersOnlyWhenEnergyAndDeadlineBothAllow() {
        DvfsSlackTask first = new DvfsSlackTask(1, 0, 1000L, Collections.<Integer>emptyList());
        DvfsSlackTask second = new DvfsSlackTask(2, 0, 1000L, Collections.singletonList(1));
        Map<Integer, List<PlatformProfile.FrequencyTier>> tiers =
                new LinkedHashMap<Integer, List<PlatformProfile.FrequencyTier>>();
        tiers.put(
                0,
                Arrays.asList(
                        new PlatformProfile.FrequencyTier(1000.0, 10.0, 100.0),
                        new PlatformProfile.FrequencyTier(500.0, 2.0, 20.0)));

        DvfsSlackSchedule schedule = new DvfsSlackOptimizer().optimize(Arrays.asList(first, second), tiers, 4.0);

        assertEquals(500.0, schedule.getTaskPlan(1).getTierMips(), 1.0e-9);
        assertEquals(500.0, schedule.getTaskPlan(2).getTierMips(), 1.0e-9);
        assertEquals(4.0, schedule.getMakespanSeconds(), 1.0e-9);
        assertEquals(80.0, schedule.getTotalEnergyJoules(), 1.0e-9);
    }

    @Test
    void unusedVmIdleEnergyPreventsAnEnergyIncreasingDowngrade() {
        DvfsSlackTask task = new DvfsSlackTask(1, 0, 1000L, Collections.<Integer>emptyList());
        Map<Integer, List<PlatformProfile.FrequencyTier>> tiers =
                new LinkedHashMap<Integer, List<PlatformProfile.FrequencyTier>>();
        tiers.put(
                0,
                Arrays.asList(
                        new PlatformProfile.FrequencyTier(1000.0, 10.0, 100.0),
                        new PlatformProfile.FrequencyTier(500.0, 0.0, 40.0)));
        tiers.put(1, Collections.singletonList(new PlatformProfile.FrequencyTier(1000.0, 100.0, 100.0)));

        DvfsSlackSchedule schedule = new DvfsSlackOptimizer().optimize(Collections.singletonList(task), tiers, 2.0);

        assertEquals(1000.0, schedule.getTaskPlan(1).getTierMips(), 1.0e-9);
        assertEquals(200.0, schedule.getTotalEnergyJoules(), 1.0e-9);
    }

    @Test
    void keepsTheOriginalTierWhenDownscalingWouldIncreaseEnergy() {
        DvfsSlackTask task = new DvfsSlackTask(1, 0, 1000L, Collections.<Integer>emptyList());
        Map<Integer, List<PlatformProfile.FrequencyTier>> tiers =
                new LinkedHashMap<Integer, List<PlatformProfile.FrequencyTier>>();
        tiers.put(
                0,
                Arrays.asList(
                        new PlatformProfile.FrequencyTier(1000.0, 0.0, 1.0),
                        new PlatformProfile.FrequencyTier(500.0, 0.0, 2.0)));

        DvfsSlackSchedule schedule = new DvfsSlackOptimizer().optimize(Collections.singletonList(task), tiers, 2.0);

        assertEquals(1000.0, schedule.getTaskPlan(1).getTierMips(), 1.0e-9);
        assertThrows(IllegalArgumentException.class, () -> new DvfsSlackOptimizer()
                .optimize(Collections.singletonList(task), tiers, 0.5));
    }

    @Test
    void crossVmParentStageInAndEarliestStartShapeTheEnvelopeAndEnergy() {
        DvfsSlackTask root = new DvfsSlackTask(1, 1, 1000L, 1, 0.5, 1.0, Collections.<Integer>emptyList());
        DvfsSlackTask child = new DvfsSlackTask(2, 0, 1000L, Collections.singletonList(1));
        Map<Integer, List<PlatformProfile.FrequencyTier>> tiers =
                new LinkedHashMap<Integer, List<PlatformProfile.FrequencyTier>>();
        tiers.put(0, Arrays.asList(tier(1000.0, 10.0, 100.0), tier(500.0, 2.0, 20.0)));
        tiers.put(1, Collections.singletonList(tier(1000.0, 10.0, 100.0)));

        DvfsSlackSchedule schedule = new DvfsSlackOptimizer().optimize(Arrays.asList(root, child), tiers, 4.5);

        assertEntry(schedule, 1, 1, 1000.0, 1.0, 2.5);
        assertEntry(schedule, 2, 0, 500.0, 2.5, 4.5);
        assertEquals(4.5, schedule.getMakespanSeconds(), 1.0e-9);
        assertEquals(245.0, schedule.getTotalEnergyJoules(), 1.0e-9);
        assertEquals(2, schedule.getTaskPlans().size());
        assertThrows(IllegalArgumentException.class, () -> schedule.getTaskPlan(3));
    }

    @Test
    void aDeadlineEqualToTheDefaultMakespanIsFeasibleButAdmitsNoSlower() {
        DvfsSlackTask root = new DvfsSlackTask(1, 1, 1000L, 1, 0.5, 1.0, Collections.<Integer>emptyList());
        DvfsSlackTask child = new DvfsSlackTask(2, 0, 1000L, Collections.singletonList(1));
        Map<Integer, List<PlatformProfile.FrequencyTier>> tiers =
                new LinkedHashMap<Integer, List<PlatformProfile.FrequencyTier>>();
        tiers.put(0, Arrays.asList(tier(1000.0, 10.0, 100.0), tier(500.0, 2.0, 20.0)));
        tiers.put(1, Collections.singletonList(tier(1000.0, 10.0, 100.0)));

        DvfsSlackSchedule schedule = new DvfsSlackOptimizer().optimize(Arrays.asList(root, child), tiers, 3.5);

        assertEntry(schedule, 2, 0, 1000.0, 2.5, 3.5);
        assertEquals(295.0, schedule.getTotalEnergyJoules(), 1.0e-9);
    }

    @Test
    void anEnergyNeutralDowngradeIsRejectedBecauseTheDecreaseMustBeStrict() {
        DvfsSlackTask task = new DvfsSlackTask(1, 0, 1000L, Collections.<Integer>emptyList());
        Map<Integer, List<PlatformProfile.FrequencyTier>> tiers =
                Collections.singletonMap(0, Arrays.asList(tier(1000.0, 10.0, 100.0), tier(500.0, 10.0, 50.0)));

        DvfsSlackSchedule schedule = new DvfsSlackOptimizer().optimize(Collections.singletonList(task), tiers, 2.0);

        assertEntry(schedule, 1, 0, 1000.0, 0.0, 1.0);
        assertEquals(100.0, schedule.getTotalEnergyJoules(), 1.0e-9);
    }

    @Test
    void choosesTheLowestEnergyFeasibleTierAmongSeveral() {
        DvfsSlackTask task = new DvfsSlackTask(1, 0, 1000L, Collections.<Integer>emptyList());
        Map<Integer, List<PlatformProfile.FrequencyTier>> tiers = Collections.singletonMap(
                0, Arrays.asList(tier(1000.0, 10.0, 100.0), tier(800.0, 10.0, 60.0), tier(500.0, 10.0, 30.0)));

        DvfsSlackSchedule schedule = new DvfsSlackOptimizer().optimize(Collections.singletonList(task), tiers, 2.0);

        assertEntry(schedule, 1, 0, 500.0, 0.0, 2.0);
        assertEquals(60.0, schedule.getTotalEnergyJoules(), 1.0e-9);
    }

    @Test
    void tierRescalingRoundsToWholeMiAtTheDeclaredVmCapacity() {
        DvfsSlackTask task = new DvfsSlackTask(1, 0, 1000L, Collections.<Integer>emptyList());
        Map<Integer, List<PlatformProfile.FrequencyTier>> tiers =
                Collections.singletonMap(0, Arrays.asList(tier(2000.0, 10.0, 100.0), tier(1500.0, 10.0, 40.0)));

        DvfsSlackSchedule schedule = new DvfsSlackOptimizer()
                .optimize(Collections.singletonList(task), tiers, Collections.singletonMap(0, 2000.0), 1.0);

        assertEntry(schedule, 1, 0, 1500.0, 0.0, 0.6665);
        assertEquals(40.0 * 0.6665, schedule.getTotalEnergyJoules(), 1.0e-9);
    }

    @Test
    void invalidInputsFailWithIllegalArgumentRatherThanARuntimeAccident() {
        DvfsSlackTask task = new DvfsSlackTask(1, 0, 1000L, Collections.<Integer>emptyList());
        List<DvfsSlackTask> tasks = Collections.singletonList(task);
        Map<Integer, List<PlatformProfile.FrequencyTier>> tiers =
                Collections.singletonMap(0, Collections.singletonList(tier(1000.0, 10.0, 100.0)));
        DvfsSlackOptimizer optimizer = new DvfsSlackOptimizer();

        assertThrows(IllegalArgumentException.class, () -> optimizer.optimize(tasks, null, 5.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> optimizer.optimize(
                        tasks,
                        Collections.singletonMap(0, Collections.<PlatformProfile.FrequencyTier>emptyList()),
                        5.0));
        Map<Integer, List<PlatformProfile.FrequencyTier>> nullTiers =
                new LinkedHashMap<Integer, List<PlatformProfile.FrequencyTier>>();
        nullTiers.put(0, null);
        assertThrows(IllegalArgumentException.class, () -> optimizer.optimize(tasks, nullTiers, 5.0));
        assertThrows(IllegalArgumentException.class, () -> optimizer.optimize(null, tiers, 5.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> optimizer.optimize(
                        tasks,
                        Collections.singletonMap(0, Collections.<PlatformProfile.FrequencyTier>emptyList()),
                        Collections.singletonMap(0, 1000.0),
                        5.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> optimizer.optimize(Collections.<DvfsSlackTask>emptyList(), tiers, 5.0));
        assertThrows(IllegalArgumentException.class, () -> optimizer.optimize(tasks, tiers, 0.0));
        assertThrows(IllegalArgumentException.class, () -> optimizer.optimize(tasks, tiers, null, 5.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> optimizer.optimize(
                        Collections.singletonList(new DvfsSlackTask(1, 4, 1000L, Collections.<Integer>emptyList())),
                        tiers,
                        5.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> optimizer.optimize(tasks, tiers, Collections.<Integer, Double>emptyMap(), 5.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> optimizer.optimize(tasks, tiers, Collections.singletonMap(0, 0.0), 5.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> optimizer.optimize(
                        Collections.singletonList(new DvfsSlackTask(1, 0, 1000L, Collections.singletonList(9))),
                        tiers,
                        5.0));
        assertThrows(
                IllegalArgumentException.class,
                () -> optimizer.optimize(
                        Arrays.asList(
                                new DvfsSlackTask(2, 0, 1000L, Collections.singletonList(1)),
                                new DvfsSlackTask(1, 0, 1000L, Collections.<Integer>emptyList())),
                        tiers,
                        5.0));
    }

    @Test
    void taskDeclarationAcceptsZeroBoundariesAndRejectsInvalidFields() {
        DvfsSlackTask zero = new DvfsSlackTask(0, 0, 1L, 1, 0.0, 0.0, Collections.<Integer>emptyList());
        assertEquals(0, zero.getTaskId());
        assertEquals(0, zero.getVmId());
        assertEquals(1L, zero.getWorkMi());
        DvfsSlackTask full = new DvfsSlackTask(3, 2, 10L, 4, 0.25, 1.5, Collections.singletonList(1));
        assertEquals(4, full.getPeCount());
        assertEquals(0.25, full.getStageInSeconds(), 0.0);
        assertEquals(1.5, full.getEarliestStartSeconds(), 0.0);
        assertEquals(Collections.singletonList(1), full.getParentTaskIds());

        List<Integer> none = Collections.<Integer>emptyList();
        assertThrows(IllegalArgumentException.class, () -> new DvfsSlackTask(-1, 0, 1L, 1, 0.0, 0.0, none));
        assertThrows(IllegalArgumentException.class, () -> new DvfsSlackTask(0, -1, 1L, 1, 0.0, 0.0, none));
        assertThrows(IllegalArgumentException.class, () -> new DvfsSlackTask(0, 0, 0L, 1, 0.0, 0.0, none));
        assertThrows(IllegalArgumentException.class, () -> new DvfsSlackTask(0, 0, 1L, 0, 0.0, 0.0, none));
        assertThrows(IllegalArgumentException.class, () -> new DvfsSlackTask(0, 0, 1L, 1, -0.1, 0.0, none));
        assertThrows(IllegalArgumentException.class, () -> new DvfsSlackTask(0, 0, 1L, 1, 0.0, -0.1, none));
        assertThrows(IllegalArgumentException.class, () -> new DvfsSlackTask(0, 0, 1L, 1, 0.0, 0.0, null));
    }

    private static PlatformProfile.FrequencyTier tier(double mips, double idle, double max) {
        return new PlatformProfile.FrequencyTier(mips, idle, max);
    }

    private static void assertEntry(
            DvfsSlackSchedule schedule, int taskId, int vmId, double tierMips, double start, double finish) {
        DvfsSlackSchedule.Entry entry = schedule.getTaskPlan(taskId);
        assertEquals(taskId, entry.getTaskId());
        assertEquals(vmId, entry.getVmId());
        assertEquals(tierMips, entry.getTierMips(), 0.0);
        assertEquals(start, entry.getStartSeconds(), 1.0e-9);
        assertEquals(finish, entry.getFinishSeconds(), 1.0e-9);
    }
}
