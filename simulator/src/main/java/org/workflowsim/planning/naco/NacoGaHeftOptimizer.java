package org.workflowsim.planning.naco;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

import org.workflowsim.utils.SimulationRandom;

public final class NacoGaHeftOptimizer {

    private final NacoDncProblem problem;
    private final NacoDncEvaluator evaluator = new NacoDncEvaluator();
    private static final double MUTATION_PROBABILITY = 0.1;

    private final int populationSize;
    private final int generations;
    private NacoSchedule bestSchedule;

    public NacoGaHeftOptimizer(NacoDncProblem problem, int populationSize, int generations) {
        if (problem == null || populationSize < 2 || generations < 0) {
            throw new IllegalArgumentException("NACO requires a problem and population >= 2");
        }
        this.problem = problem;
        this.populationSize = populationSize;
        this.generations = generations;
    }

    public NacoSchedule optimize() {
        List<Chromosome> population = new ArrayList<Chromosome>();
        population.add(new Chromosome(evaluator.heft(problem)));
        Random random = SimulationRandom.newJavaRandom("planning.naco.ga");
        while (population.size() < populationSize) {
            population.add(new Chromosome(NacoGaOperators.randomTopological(problem, random)));
        }
        for (int generation = 0; generation < generations; generation++) {
            Collections.shuffle(population, random);
            List<Chromosome> next = new ArrayList<Chromosome>();
            for (int index = 0; index + 1 < population.size(); index += 2) {
                Chromosome first = population.get(index);
                Chromosome second = population.get(index + 1);
                Chromosome[] family = {
                    first,
                    second,
                    offspring(first.genes, second.genes, random),
                    offspring(second.genes, first.genes, random)
                };
                double[] fitness = new double[family.length];
                boolean[] repeated = new boolean[family.length];
                for (int member = 0; member < family.length; member++) {
                    fitness[member] = family[member].fitness;
                    for (int earlier = 0; earlier < member; earlier++) {
                        repeated[member] |= sameGenes(family[earlier].genes, family[member].genes);
                    }
                }
                for (int survivor : pairTournament(fitness, repeated)) {
                    next.add(family[survivor]);
                }
            }
            if (population.size() % 2 == 1) {
                next.add(population.get(population.size() - 1));
            }
            population = next;
        }
        Collections.sort(population, Comparator.comparingDouble(chromosome -> chromosome.fitness));
        bestSchedule = population.get(0).schedule;
        return bestSchedule;
    }

    public NacoSchedule getBestSchedule() {
        if (bestSchedule == null) {
            throw new IllegalStateException("NACO has not been optimized");
        }
        return bestSchedule;
    }

    private Chromosome offspring(List<NacoGene> first, List<NacoGene> second, Random random) {
        List<NacoGene> genes = NacoGaOperators.crossover(first, second, problem, random);
        if (random.nextDouble() < MUTATION_PROBABILITY) {
            genes = NacoGaOperators.mutate(genes, problem, random);
        }
        return new Chromosome(genes);
    }

    private static boolean sameGenes(List<NacoGene> first, List<NacoGene> second) {
        if (first.size() != second.size()) {
            return false;
        }
        for (int index = 0; index < first.size(); index++) {
            if (first.get(index).getTaskId() != second.get(index).getTaskId()
                    || first.get(index).getVmId() != second.get(index).getVmId()) {
                return false;
            }
        }
        return true;
    }

    static List<Integer> pairTournament(double[] fitness, boolean[] repeated) {
        List<Integer> order = new ArrayList<Integer>();
        for (int member = 0; member < fitness.length; member++) {
            order.add(member);
        }
        Collections.sort(order, (left, right) -> {
            int byFitness = Double.compare(fitness[left], fitness[right]);
            return byFitness != 0 ? byFitness : Integer.compare(left, right);
        });
        List<Integer> survivors = new ArrayList<Integer>();
        for (int member : order) {
            if (survivors.size() < 2 && !repeated[member]) {
                survivors.add(member);
            }
        }
        for (int member : order) {
            if (survivors.size() < 2 && !survivors.contains(member)) {
                survivors.add(member);
            }
        }
        return survivors;
    }

    private final class Chromosome {
        private final List<NacoGene> genes;
        private final NacoSchedule schedule;
        private final double fitness;

        private Chromosome(List<NacoGene> genes) {
            this.genes = genes;
            this.schedule = evaluator.evaluate(genes, problem);
            this.fitness = schedule.getMakespanSeconds();
        }

        private Chromosome(NacoSchedule schedule) {
            this.genes = new ArrayList<NacoGene>();
            for (NacoSchedule.Entry entry : schedule.getTaskPlans()) {
                genes.add(new NacoGene(entry.getTaskId(), entry.getVmId()));
            }
            this.schedule = schedule;
            this.fitness = schedule.getMakespanSeconds();
        }
    }
}
