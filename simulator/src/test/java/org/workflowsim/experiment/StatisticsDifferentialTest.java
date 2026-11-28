package org.workflowsim.experiment;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

class StatisticsDifferentialTest {

    @Test
    void wilcoxonMatchesBruteForceEnumerationOverEverySignPattern() {
        Random random = new Random(20261128L);
        for (int trial = 0; trial < 400; trial++) {
            int pairs = 2 + random.nextInt(15);
            List<Double> baseline = new ArrayList<Double>();
            List<Double> candidate = new ArrayList<Double>();
            for (int index = 0; index < pairs; index++) {
                double base = 100.0 + random.nextInt(40);
                double difference =
                        trial % 2 == 0 ? random.nextInt(9) - 4 : Math.round(random.nextGaussian() * 6) / 2.0;
                baseline.add(base);
                candidate.add(base + difference);
            }
            PairedWilcoxonSignificance result = PairedWilcoxonSignificance.evaluate(baseline, candidate);
            Double expected = bruteForceTwoSided(baseline, candidate);
            String context = "trial " + trial + " differences " + differences(baseline, candidate);
            if (expected == null) {
                assertNull(result.getPValue(), context);
            } else {
                assertEquals(expected, result.getPValue(), 1.0e-12, context);
            }
        }
    }

    @Test
    void holmMatchesItsDefinitionOnRandomFamilies() {
        Random random = new Random(7L);
        for (int trial = 0; trial < 500; trial++) {
            int size = 1 + random.nextInt(10);
            List<Double> raw = new ArrayList<Double>();
            for (int index = 0; index < size; index++) {
                raw.add(random.nextInt(5) == 0 ? null : Double.valueOf(Math.pow(random.nextDouble(), 2)));
            }
            List<HolmStepDownCorrection.Adjusted> adjusted = HolmStepDownCorrection.adjustWithinFamily(raw);
            for (int index = 0; index < size; index++) {
                Double p = raw.get(index);
                Double got = adjusted.get(index).getAdjustedPValue();
                if (p == null) {
                    assertNull(got);
                    continue;
                }
                double expected = 0.0;
                for (int other = 0; other < size; other++) {
                    Double q = raw.get(other);
                    if (q == null || q.doubleValue() > p.doubleValue()) {
                        continue;
                    }
                    int rank = 0;
                    for (Double r : raw) {
                        if (r != null && r.doubleValue() < q.doubleValue()) {
                            rank++;
                        }
                    }
                    expected = Math.max(expected, Math.min(1.0, (size - rank) * q.doubleValue()));
                }
                assertEquals(expected, got.doubleValue(), 1.0e-12, "family " + raw);
            }
        }
    }

    @Test
    void studentTMeanIntervalUsesNMinusOneDegreesOfFreedom() {
        ExperimentCampaignSummary.MetricSummary summary = ExperimentCampaignSummary.MetricSummary.from(
                Arrays.asList(1.0, 2.0, 3.0), RandomizationDesign.INDEPENDENT_REPLICATIONS);

        assertEquals(-0.48413771175033027, summary.getMeanConfidenceInterval().getLower(), 1.0e-9);
        assertEquals(4.48413771175033, summary.getMeanConfidenceInterval().getUpper(), 1.0e-9);
    }

    @Test
    void wilsonIntervalMatchesTheScoreFormula() {
        ExperimentCampaignSummary.ProportionConfidenceInterval interval =
                ExperimentCampaignSummary.ProportionConfidenceInterval.forWilson(
                        2, 3, RandomizationDesign.INDEPENDENT_REPLICATIONS);

        assertEquals(0.20765960080204782, interval.getLower(), 1.0e-12);
        assertEquals(0.9385080552796038, interval.getUpper(), 1.0e-12);
    }

    @Test
    void tiedMidRangeWilcoxonMatchesHandEnumeration() {
        PairedWilcoxonSignificance result = PairedWilcoxonSignificance.evaluate(
                Arrays.asList(10.0, 10.0, 10.0, 10.0, 10.0, 10.0), Arrays.asList(11.0, 11.0, 8.0, 13.0, 13.0, 13.0));

        assertEquals(10.0 / 64.0, result.getPValue(), 1.0e-15);
    }

    private static Double bruteForceTwoSided(List<Double> baseline, List<Double> candidate) {
        List<Double> nonzero = new ArrayList<Double>();
        for (int index = 0; index < baseline.size(); index++) {
            double difference = candidate.get(index) - baseline.get(index);
            if (difference != 0.0) {
                nonzero.add(difference);
            }
        }
        int n = nonzero.size();
        if (n < 2) {
            return null;
        }
        double[] magnitudes = new double[n];
        for (int index = 0; index < n; index++) {
            magnitudes[index] = Math.abs(nonzero.get(index));
        }
        double[] ranks = averageRanks(magnitudes);
        double total = 0.0;
        double positive = 0.0;
        for (int index = 0; index < n; index++) {
            total += ranks[index];
            if (nonzero.get(index) > 0.0) {
                positive += ranks[index];
            }
        }
        double observed = Math.min(positive, total - positive);
        long extreme = 0;
        for (long mask = 0; mask < (1L << n); mask++) {
            double sum = 0.0;
            for (int index = 0; index < n; index++) {
                if ((mask & (1L << index)) != 0) {
                    sum += ranks[index];
                }
            }
            if (Math.min(sum, total - sum) <= observed + 1.0e-9) {
                extreme++;
            }
        }
        return Math.min(1.0, extreme / Math.pow(2.0, n));
    }

    private static double[] averageRanks(double[] values) {
        Integer[] order = new Integer[values.length];
        for (int index = 0; index < values.length; index++) {
            order[index] = index;
        }
        Arrays.sort(order, (left, right) -> Double.compare(values[left], values[right]));
        double[] ranks = new double[values.length];
        int start = 0;
        while (start < order.length) {
            int end = start + 1;
            while (end < order.length && values[order[end]] == values[order[start]]) {
                end++;
            }
            double rank = (start + end + 1) / 2.0;
            for (int index = start; index < end; index++) {
                ranks[order[index]] = rank;
            }
            start = end;
        }
        return ranks;
    }

    private static List<Double> differences(List<Double> baseline, List<Double> candidate) {
        List<Double> result = new ArrayList<Double>();
        for (int index = 0; index < baseline.size(); index++) {
            result.add(candidate.get(index) - baseline.get(index));
        }
        return result;
    }
}
