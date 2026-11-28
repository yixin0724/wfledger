package org.workflowsim.planning.naco;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Random;

final class ScriptedRandom extends Random {
    private static final long serialVersionUID = 1L;
    private final Deque<Integer> ints = new ArrayDeque<Integer>();
    private final Deque<Double> doubles = new ArrayDeque<Double>();

    ScriptedRandom scriptInts(int... values) {
        for (int value : values) {
            ints.addLast(value);
        }
        return this;
    }

    ScriptedRandom scriptDoubles(double... values) {
        for (double value : values) {
            doubles.addLast(value);
        }
        return this;
    }

    @Override
    public int nextInt(int bound) {
        if (ints.isEmpty()) {
            throw new IllegalStateException("Unscripted nextInt(" + bound + ")");
        }
        int value = ints.removeFirst();
        if (value < 0 || value >= bound) {
            throw new IllegalStateException("Scripted value " + value + " outside bound " + bound);
        }
        return value;
    }

    @Override
    public double nextDouble() {
        if (doubles.isEmpty()) {
            throw new IllegalStateException("Unscripted nextDouble()");
        }
        return doubles.removeFirst();
    }

    boolean exhausted() {
        return ints.isEmpty() && doubles.isEmpty();
    }
}
