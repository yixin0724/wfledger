# Changelog

## Unreleased

### Statistics

- The paired Wilcoxon test is exact up to 1000 non-zero pairs. Above 25 pairs it used to call
  Commons Math's normal approximation, whose continuity correction goes the wrong way and which
  ignores ties; its p-values were too small and could flip a verdict at 0.05.

### Algorithms

- CaWoSched lowers the green budget of every interval a placed task runs in, for all 16 variants.
  The `CAWOSCHED_SLACK` and `CAWOSCHED_PRESSURE` labels never did, so every task chased the same
  green window.
- NACO's genetic operators keep the task order they produce instead of re-sorting each chromosome
  by task ID, and data volumes are in MB to match speeds in MB/s (they were 8 times too large).
- `CARBON_WINDOW_DEFER` dispatches strict FCFS in ready-queue order, as documented.
- CaWoSched's exact single-VM plan is chosen by carbon excess over the whole horizon. It used to
  compare cost only up to the last task, so it could return a plan that ends early and pays for idle
  power afterwards.
- GreenHEFT rejects negative or non-finite edge communication times.
- CaWoSched local search follows the paper and the official code: processors by decreasing power,
  tasks left to right, integer moves of up to ten time units, first improving move, until a round
  finds no gain. It used to take the best move among interval starts for at most ten rounds.
- NACO replaces each random pair of parents by the two fittest of the pair and its two offspring, as
  in the paper, instead of truncating parents and offspring to the best half. Mutation probability is
  0.1 as in the paper's experiments (it was 0.5).

### Simulation model

- The carbon budget charges each running Job its own VM's dynamic power, not the first VM's.
- Under LOCAL storage with fixed endpoints, the declared source bandwidth limits external reads.
- Under LOCAL storage with the legacy or fixed-endpoint model, a VM holds a replica once its input
  read finishes, not as soon as the read is estimated. A Job submitted at the same instant used to read
  from a copy still in flight.
- Space-shared cloudlets finish when no instruction remains. They used to finish once less than one
  whole MI remained, up to one MI early whenever another event split a run.
- SHARED input time sums the bytes of all input files before dividing by the storage rate, in the
  planners and at run time. Per-file division could land just below a whole MI, so a planned start
  could differ from the run by one MI.

### Inputs

- WfFormat files that repeat a file in a task's input or output list, list a file as both, or
  have execution records for unknown tasks are rejected.

## 1.0.0

First public release of WfLedger.

### Algorithms

- Online Min-Min, Max-Min and MCT rank completion times with machine ready times, following
  Braun et al. (2001) and Maheswaran et al. (1999), instead of considering idle machines only.
- IC-PCP selects the critical parent by latest data arrival and checks each path task against its
  latest finish time.
- MOHEFT keeps the best schedules across fronts with crowding distance; GreenHEFT and MOHEFT use
  the same shared-storage execution model as HEFT.
- DLS uses the median static level and the heterogeneity term of Sih and Lee (1993).
- EBPSM distributes a per-workflow budget and updates it after every task, as in Hilman et al.
  (2019).
- CRCH charges checkpoint overhead on every attempt and resumes from a checkpoint only on the
  machine that took it.
- The legacy clustering family, the reinforcement-learning demo and the deprecated scheduler
  aliases are removed.

### Simulation model

- A failure ends the running attempt at the failure time instead of at its completion.
- The local energy-delay heuristic no longer depends on the dispatch time.
- Fleets whose default frequency tier and nominal speed disagree are rejected.
- The shared-storage rate accepts fractional values, so communication-to-computation ratios can be
  set exactly.

### Metrics

- The bounded-slowdown threshold is configurable and the share of clamped samples is reported.
- Input-read time inside busy time is reported separately from compute time.
- Bandwidth cost counts each real input transfer once.

### Experiments

- A standard study design: heterogeneous fleets of 8 to 32 VMs with linear prices, a calibrated
  communication-to-computation ratio, Weibull failures, interpolated deadlines, and paired
  Wilcoxon tests with Holm correction and effect sizes across workflow instances.
- A reproducible synthetic corpus of 360 WfCommons instances across eight applications.
- Per-run evidence bundles are optional and off by default.
- Run records identify the code by its git commit.
