package org.workflowsim.scheduling;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Random;

import org.apache.commons.math3.distribution.ExponentialDistribution;
import org.apache.commons.math3.distribution.NormalDistribution;
import org.apache.commons.math3.random.JDKRandomGenerator;
import org.junit.jupiter.api.Test;
import org.workflowsim.utils.ReshiPredictionErrorModel;
import org.workflowsim.utils.SimulationRandom;

class ReshiPredictionErrorModelTest {

    @Test
    void normalErrorIsReproducibleAndZeroErrorIsIdentity() {
        ReshiPredictionErrorModel model =
                new ReshiPredictionErrorModel(ReshiPredictionErrorModel.DistributionFamily.NORMAL);
        SimulationRandom.reset(7L);
        Random first = SimulationRandom.newJavaRandom("prediction.reshi.test");
        SimulationRandom.reset(7L);
        Random second = SimulationRandom.newJavaRandom("prediction.reshi.test");
        double firstFactor = model.sampleFactor(0.5, first);
        double secondFactor = model.sampleFactor(0.5, second);
        assertEquals(firstFactor, secondFactor, 1.0e-12);
        assertTrue(firstFactor >= 0.0);
        assertEquals(1.0, model.sampleFactor(0.0, first), 1.0e-12);
    }

    @Test
    void exponentialErrorNeverProducesNegativeRuntime() {
        ReshiPredictionErrorModel model =
                new ReshiPredictionErrorModel(ReshiPredictionErrorModel.DistributionFamily.EXPONENTIAL);
        Random random = SimulationRandom.newJavaRandom("prediction.reshi.exponential");
        for (int index = 0; index < 100; index++) {
            assertTrue(model.sampleFactor(10.0, random) >= 0.0);
        }
    }

    @Test
    void normalSignAndClampFollowTheUniformDraw() {
        long seed = SimulationRandom.newJavaRandom("prediction.reshi.sign").nextLong();
        JDKRandomGenerator generator = new JDKRandomGenerator();
        generator.setSeed(seed);
        double sample = new NormalDistribution(
                        generator, 1.0, 0.5, NormalDistribution.DEFAULT_INVERSE_ABSOLUTE_ACCURACY)
                .sample();
        ReshiPredictionErrorModel model =
                new ReshiPredictionErrorModel(ReshiPredictionErrorModel.DistributionFamily.NORMAL);

        assertEquals(1.0 + sample * 0.2, model.sampleFactor(0.2, fixed(seed, 0.75)), 1.0e-12);
        assertEquals(Math.max(1.0 - sample * 0.2, 0.0), model.sampleFactor(0.2, fixed(seed, 0.5)), 1.0e-12);
    }

    @Test
    void exponentialLowerBranchSubtractsAndClampsAtZero() {
        long seed = SimulationRandom.newJavaRandom("prediction.reshi.clamp").nextLong();
        JDKRandomGenerator generator = new JDKRandomGenerator();
        generator.setSeed(seed);
        double sample = new ExponentialDistribution(
                        generator, 1.0, ExponentialDistribution.DEFAULT_INVERSE_ABSOLUTE_ACCURACY)
                .sample();
        ReshiPredictionErrorModel model =
                new ReshiPredictionErrorModel(ReshiPredictionErrorModel.DistributionFamily.EXPONENTIAL);

        assertEquals(0.5, model.sampleFactor(0.5 / sample, fixed(seed, 0.25)), 1.0e-9);
        assertEquals(0.0, model.sampleFactor(2.0 / sample, fixed(seed, 0.25)), 0.0);
        assertEquals(3.0, model.sampleFactor(2.0 / sample, fixed(seed, 0.75)), 1.0e-9);
    }

    private static Random fixed(long seed, double uniform) {
        return new Random() {
            @Override
            public long nextLong() {
                return seed;
            }

            @Override
            public double nextDouble() {
                return uniform;
            }
        };
    }
}
