# Algorithm, Execution, and Metrics Semantic Contracts

This document specifies how algorithm results map onto simulated execution and evidence. The available tags and combinations are catalogued in the [algorithm catalog](<CATALOG.md>) and are not repeated here in full. What counts as reproduction here is implementing and verifying the core decision semantics under an explicit WorkflowSim model, not rebuilding the full hardware, network, or software behavior of the papers' target environments.

Tests are expected to derive expected values from independent arithmetic, external tables, or independent small models, rather than calling the production decision function under test to generate the answer. The test links below state the specific properties covered; they do not mean that every legal configuration has been exercised one by one, and still less do they constitute calibration against real platforms.


## Standard Execution and Workload

[SimulationConfig](<../../simulator/src/main/java/org/workflowsim/utils/SimulationConfig.java>) and [SimulationRunner](<../../simulator/src/main/java/org/workflowsim/experiment/SimulationRunner.java>) jointly enforce:

- Standard runs use NONE clustering and SPACE_SHARED VMs; a Task's PE requirement must not exceed the PE count of the selected VM, and each VM has at most one Job dispatched at a time.
- Any planner other than INVALID must be paired with STATIC. STATIC without a planner is legal only under an explicit coherent online assignment configuration, in which case the assignment policy first determines the target VM and STATIC does not reselect the target.
- The platform preflights resources and places VMs onto hosts deterministically; plans schedule work on VM timelines and do not interpret host co-location as a calibrated cross-VM interference or migration model.
- Workflow inputs and arrival tables are declared before startup and released at their times during the run. Runs in the same JVM are serial; a static plan's time estimates must not be treated, unverified, as an event replay for arbitrary staggered arrivals.

[TaskExecutionModel](<../../simulator/src/main/java/org/workflowsim/utils/TaskExecutionModel.java>) distinguishes the raw single-PE length from the effective computation amount of the current attempt:

```text
L_eff(t,v) = L_raw(t)                         no task cost matrix
L_eff(t,v) = Math.round(matrixSeconds(t,v) * mips(v))  with a matrix
computeSeconds(t,v) = L_eff(t,v) / mips(v)
```

Once a matrix exists, it is the authoritative cost input: a missing coordinate must not fall back to the raw length, the rounded result must be positive, and MI×PE×1,000,000 must be representable as a signed long. Multiple PEs execute single-PE work in parallel; the total length must not be divided again by single-PE MIPS and taken as the wall-clock computation duration. The raw `lengthMi` is not overwritten; `effectiveExecutionLengthMi` describes the actual computation work of the current attempt.

Time-aware independent-task planning, PSO, LOCAL planning, and the corresponding execution use this transformation; SHARED_STORAGE planners reject matrices and use the shared-storage durations discussed below. The current identifier for `executionSemantics` is `WORK_CONSERVING_TASK_EXECUTION_V3` (`WORK_CONSERVING_TASK_EXECUTION_V2` is historical and read-only; see [Reproducibility](<../experiments/REPRODUCIBILITY.md#execution-identity>)); different execution conventions cannot be turned into identical evidence by rewriting an old manifest.

The [cost matrix regression](<../../simulator/src/test/java/org/workflowsim/planning/PlanningCostMatrixRegressionTest.java>) covers costs ranked opposite to raw MI, rounding, missing coordinates, and cost-free controls; the [PE domain test](<../../simulator/src/test/java/org/workflowsim/planning/PlanningPeCompatibilityTest.java>) covers faster-but-incompatible VMs, an empty feasible region, and CPOP full-path compatibility.

## Static Ordering, Insertion, and Ties

Full static DAG planning outputs a mapping and planned start times; [StaticSchedulePlan](<../../simulator/src/main/java/org/workflowsim/scheduling/StaticSchedulePlan.java>) builds the per-VM Job sequences ordered by planned start time, ordering equal starts by Job ID. [StaticSchedulingAlgorithm](<../../simulator/src/main/java/org/workflowsim/scheduling/StaticSchedulingAlgorithm.java>) only releases a VM's next Job once it is already ready, and **does not enforce the absolute planned start instant**.

A Task chosen later can be inserted into a legal gap between previously reserved intervals, so a selection order is not the final execution order. A queue head that is not yet ready may block the Jobs behind it; ordering must not be dropped ad hoc to improve some algorithm's results. RANDOM, PSO, and the independent-task mappers have no complete plan; they keep only the mapping, and the engine handles dependency release.

Model-generated stage-in Jobs are not source logical Tasks; static dispatch handles such Jobs with the fallback slot on the lowest VM ID. Their 110 MI workload and the root-task release intervals affect absolute instants; the offset depends on VM MIPS and the kernel tick, not on one fixed number of seconds shared by all experiments. Compute completion events are additionally affected by the minimum event interval `tick` and the derived completion safety margin: a completion is never scheduled earlier than `submit + tick + tick/10` (0.11 s after submission at the 0.1 s default), and the plan does not fully replay the kernel event queue.

SPACE_SHARED retains the CloudSim integer-MI cloudlet lengths used by the static planning–execution mirror. Progress is tracked in instructions: a cloudlet finishes when no instruction remains, and the next completion event is scheduled from the exact remaining instructions, not from the remaining whole MI, which could end a cloudlet up to one MI early whenever another event split its run. Coherent lifecycle evidence separately records model-derived Task windows and actual Job envelopes; when the integer-MI event quantization makes those windows differ, the lifecycle validator applies the declared per-VM one-MI time bound and preserves `exactJobTiming=false` rather than silently claiming exact equality. The bound is checked in both Java and Python auditors and is not a general tolerance for dependency violations or missing work.

Ties must be resolved by each policy's explicit rules: in ready-batch Min/Max-Min, task ties use the smaller Job ID and candidate VM ties the smaller VM ID; FCFS/MCT preserve the ready arrival order, and round robin preserves its cross-batch cursor. Static independent tasks establish order by Task ID; in static DAGs, equal priorities and equal candidate scores usually fall back to Task/VM IDs, with DLS/ETF having the further priority rules described below. Unstable set iteration order must not replace these rules.

### Online Scheduling Rounds

A round maps the ready batch with the machine ready times of all created VMs. The cost of Job `j` on VM `v` is the runtime envelope `ETC(j,v) = (L + floor(mips(v) * inputSeconds)) / mips(v)` with the SHARED `inputSeconds` supplied by the datacenter function that charges it; it is 0 under LOCAL, pre-execution and coherent models, and task-cost matrices are not part of this online estimate. The ready time `r_v` is 0 for an idle VM; for a busy VM it is the no-failure remaining time of its running attempt, i.e. the guarded completion instant `max(s + envelope, s + tick + tick/10)` the datacenter schedules for an attempt submitted at `s` (`SimulationTiming.earliestCloudletCompletionTime`) minus the current clock. While the submission is still in flight (positive queue delay) the same guarded rule is applied to the policy's own envelope. A possible future failure is deliberately ignored, and a returned attempt (successful or ended at its failure instant) leaves its VM idle with `r_v = 0`.

`READY_BATCH_MINMIN` and `READY_BATCH_MAXMIN` follow Braun et al. (2001): with `CT(j,v) = r_v + ETC(j,v)`, every unassigned Job's minimum-CT VM is found, the Job with the smallest (Min-Min) or largest (Max-Min) minimum is assigned, and `r_v := CT`; this repeats until the batch is mapped. `READY_BATCH_MCT` is the immediate-mode MCT of Maheswaran et al. (1999): Jobs in queue order each go to their minimum-CT VM with the same update. Ties pick the lower VM ID, then the lower Job ID (MCT keeps queue order). Binding is late: only the first Job planned on each currently idle VM is dispatched; every other Job stays queued and is re-planned at the next round, and every Job return requests a round. A Job may therefore wait for a busy faster VM while a slower VM idles; like the literature heuristics, these policies are not work-conserving. When every VM is idle the first assignment always targets an idle VM; a round that dispatches nothing in that state fails fast. Frequency-tier scaling is applied after the decision and is not part of `ETC`. `READY_BATCH_ROUNDROBIN` and FCFS keep the idle-VM-only rule.

Rounds are coalesced per simulation instant: a round is re-posted at zero delay until no other consumable event remains at the same clock, so its batch contains every Job released at that instant. Coalescing uses exact binary64 clock equality; completions that differ in the last bit, or releases carrying a positive overhead, form later rounds.

Head-of-line behavior is part of the policy. FCFS and `READY_BATCH_ROUNDROBIN` (hence `CWS_RANKMIN_RR`) are strict FIFO over their queue order: the first Job with no idle compatible VM blocks every later Job, without backfilling. Min-Min, Max-Min and MCT plan every Job of the batch against all compatible VMs, so a Job whose minimum-CT VM is busy is planned behind that VM's running attempt without blocking later Jobs from idle VMs. EBPSM is work-conserving and skips a Job that must wait. The [round tests](<../../simulator/src/test/java/org/workflowsim/planning/ReadyBatchRoundSemanticsIntegrationTest.java>) and [compatibility tests](<../../simulator/src/test/java/org/workflowsim/scheduling/SupportedOnlineSchedulingCompatibilityTest.java>) hand-derive these rules.

The [shared-storage HEFT tests](<../../simulator/src/test/java/org/workflowsim/planning/SharedStorageHeftPlanningAlgorithmTest.java>) verify rank, PE exclusion, and gap insertion; the [DLS/ETF insertion boundary tests](<../../simulator/src/test/java/org/workflowsim/planning/SharedStorageDlsEtfSlotSemanticsAuditTest.java>) cover abutting intervals, tiny gaps, floating-point boundaries, and reservation changes, so that caching or interval merging does not change the scheduling semantics.

## Communication Estimation and Execution Models

The [HEFT/CPOP paper by Topcuoglu, Hariri, and Wu](<https://doi.org/10.1109/71.993206>) uses task computation costs and inter-processor communication costs to estimate schedules. The paper's edge-communication assumptions, the simulator's file system, the instants at which transfers occur, and the VM occupancy span are not the same thing. A paper-style HEFT prediction that carries communication terms must not be interpreted directly as the execution time of an arbitrary SHARED configuration.

### The Compute Envelope Model of SHARED

The SHARED_STORAGE planners require SHARED, legacy data movement, no failures/overheads, NONE clustering, and SPACE_SHARED. For each Task, the storage latencies of the actual inputs are accumulated first and then converted to MI in one step:

```text
inputSeconds(t) = sum(bytes(file)) / 1e6 / storageRate
duration(t,v) = (L_raw(t) + floor(mips(v) * inputSeconds(t))) / mips(v)
```

Bytes are summed before the single division, in the planners and at run time alike: dividing each file
separately and summing the quotients can land a hair below an integer MI (30 MB in six files at 15 MB/s
gives 1.9999999999999998 s), which the floor turns into one MI less than the runtime charges.

This is neither per-file separate flooring nor free communication. Parent–child dependencies are constrained through the engine's releases, and the input delay is added into the Job's execution envelope; this track has no point-to-point communication edges, paths, or shared-link contention. The computation durations and stage-in estimates are implemented in [SharedStorageDagPlanner](<../../simulator/src/main/java/org/workflowsim/planning/SharedStorageDagPlanner.java>). The fixed-endpoint model also models input delay inside the Job, but its attached admission parameters differ, so it cannot be used for these SHARED_STORAGE planners without adaptation.

The planning–execution zero-tolerance mirror of the five SHARED planners (HEFT/CPOP/DLS/ETF/PEFT) is locked end to end by the [shared-storage mirror tests](<../../simulator/src/test/java/org/workflowsim/planning/SharedStoragePlannerRuntimeMirrorIntegrationTest.java>): the task windows, VM assignments, and graph of a full run are completely bit-exact identical to those of an independent re-planning.

### The V1 Input Availability Estimation of LOCAL

LOCAL_HEFT/CPOP/PEFT require LOCAL, STATIC, no failures/overheads, and the V1 pre-execution family. Contention-free computation uses effective MI; file transfers use decimal MB/s: SOURCE→VM is bound by the destination endpoint's bandwidth, and VM→VM uses the smaller of the two endpoints' bandwidths. Under `FIXED_ENDPOINT_NO_CONTENTION_V1` with LOCAL, an external input is read from SOURCE at `min(sourceBandwidth, destination VM bandwidth, access link)` or from a VM that holds a replica; the datacenter's stage-in registration is bookkeeping, not a faster endpoint. In both `LEGACY_WORKFLOWSIM_V1` and `FIXED_ENDPOINT_NO_CONTENTION_V1` with LOCAL, the destination VM becomes a replica when its read completes (submission plus the charged input seconds), not when the read is estimated; a Job submitted earlier reads from SOURCE or from a finished copy. A failed attempt registers nothing. Upstream WorkflowSim registers the replica at submission. The coherent V2/V3 models likewise make a replica visible only when its transfer completes.

- At the instant a Task's dependencies become ready, only replicas already available in the current partial plan are read; a transfer is spared only when the destination already has a visible replica.
- File latencies from the same parent are summed, and arrival is estimated from the parent's planned completion instant; different parent groups may overlap.
- External inputs of roots and non-roots alike start at the consuming Job's dependency-ready instant. Platform-level stage-in registration does not mean the file is already local on the target VM.
- Input readiness is the maximum of dependency readiness, each parent group's arrival, and external input arrival; a positive hold is subject to the minimum event interval.
- INPUT replicas become available when the full hold ends, and OUTPUT at the planned computation completion. Future replicas must not let a Task inserted into an earlier gap hit it early; inputs may arrive earlier than when the consumer actually starts computing.
- The VM reserves computation only, and input preparation may overlap the VM's busy intervals. This is a partial-plan estimate, not an event replay of the whole run.

- Rank communication `c̄(parent,child)` follows Topcuoglu et al. 2002: `c̄ = L̄ + bytes / B̄`, with no startup term (`L̄ = 0`) and `B̄` the mean slower-endpoint rate over ordered pairs of distinct VMs compatible with parent and child; it is not the mean of per-pair transfer times. Edge bytes count only child INPUT declarations that are real inputs (`FileItem.isRealInputFile`), every real declaration being charged exactly as the runtime pre-execution estimate and the data-arrival estimate charge it.

The [input availability regression](<../../simulator/src/test/java/org/workflowsim/planning/LocalDataAvailabilityPlanningTest.java>) covers external root inputs, future replicas, usable gaps, and inputs arriving earlier than the computation start. File name/size conflicts can make some readily available inputs inapplicable, and the success of an ordinary online run cannot be used to infer that LOCAL planning is also legal.

When V1 endpoints or Fat-tree contention are enabled, **planning still has no contention**: at run time all parent groups start together at Job readiness, without retroactively accumulating transfer progress since the earlier parent completions. The solver uses max-min progressive filling constrained jointly by nominal caps and resource capacity, reclaiming and reallocating capacity at internal completion points; it is not a simple fixed `capacity/n`. Therefore the difference between contention-free V1 and contended V1 also includes the transfer-start rule. Fat-tree additionally imposes deterministic directed-path constraints, and the external SOURCE still bypasses the fabric; see the [topology and routing contract](<../advanced/FAT_TREE_DESIGN.md>) for details.

### Coherent Files, Storage, and Control Plane

coherent V2/V3 are independent per-file lifecycles, not a replacement of the LOCAL planners' estimates with an exact network replay. Control dependency readiness, target assignment, input visibility, CPU execution, and SOURCE commits must be interpreted separately.

- **V2 file dataflow**: LOCAL; inputs are prepared from the actually visible source replicas along the actual paths, copies for the same file and the same destination may be merged, and each file's visibility is observed independently; the external SOURCE aggregates explicitly without limit and bypasses the fabric.
- **V3 storage dataflow**: the attached host of the bounded SOURCE and its read/write/NIC capacities must be declared. LOCAL may read VM replicas; SHARED must first wait for the SOURCE commit, then use the destination cache or read from the SOURCE, and even a same-VM cache cannot bypass the commit.
- Every successful V3 output carries a write-back obligation, including unconsumed sinks and zero-byte outputs; CPU return does not wait for write-back, but simulation end waits for the obligations to complete. Failed attempts publish no readable output.
- Both families can optionally enable Fat-tree. The contention-free control keeps the same paths, lifecycles, and per-flow bottlenecks, removing only cross-flow sharing; it does not make transfers zero-cost.
- Without online assignment enabled, RANDOM/STATIC are required; the explicit `CONTROL_READY_ONLINE_ASSIGNMENT_V1` uses INVALID/STATIC, selects the target after control readiness from nominal input estimates and CPU reservations, and then prepares the inputs. A NOOP retry reuses the original logical assignment.

`dataflowPlan` records file identity and producer/consumer relationships, not STATIC's per-VM execution-order plan. Lifecycle certificates record sources, paths, visibility, and causality; they do not certify per-interval service areas or future congestion, and online action certification does not replay exact in-flight balances either. The Workbench online export requires a complete and matching lifecycle capture; Java OFF or truncated runs cannot masquerade as complete action certificates. The model does not implement TCP, packet loss/ECN, packet-level queues, or adaptive routing.

See the [V2 contract](<../advanced/COHERENT_DATAFLOW_CONTRACT.md>), the [V3 contract](<../advanced/STORAGE_DATAFLOW_CONTRACT.md>), and the [online assignment contract](<../advanced/ONLINE_DATAFLOW_ASSIGNMENT_CONTRACT.md>) for the specific fields and value domains. The corresponding [storage runtime tests](<../../simulator/src/test/java/org/workflowsim/data/v2/StorageDataflowRuntimeTest.java>) and [online evidence tests](<../../simulator/src/test/java/org/workflowsim/experiment/OnlineDataflowArtifactIntegrationTest.java>) check commit gating, output obligations, failure sources, and capture completeness.

## Priority and Cost Semantics

### HEFT, CPOP, DLS, and ETF

Let `w̄(t)` be the average model duration over the compatible VMs, and `c̄` the average communication estimate of the chosen model; in SHARED the communication term is 0, and the model duration includes its shared-storage input delay.

```text
r_u(t) = w̄(t) + max_child(c̄(t,child) + r_u(child))
r_d(entry) = 0
r_d(t) = max_parent(r_d(parent) + w̄(parent) + c̄(parent,t))
CPOP priority(t) = r_u(t) + r_d(t)
```

The `max_child` term of the exit task is 0. HEFT sorts by descending upward rank and then selects the insertion-based minimum EFT. CPOP selects the highest priority within the dependency-ready set; the critical path is determined along the actual edges that satisfy the rank recurrence, selecting one path rather than all equal-priority nodes, and is pinned to the VM with the smallest total model duration that supports the whole path.

SHARED_STORAGE_DLS maximizes the heterogeneous dynamic level of Sih and Lee, `DL(t,v) = SL*(t) − earliestInsertionStart(t,v) + Δ(t,v)` with `Δ(t,v) = E*(t) − w(t,v)`, over ready Task–VM pairs, breaking ties by Task ID and then VM ID. `E*(t)` is the median model duration over the compatible VMs (mean of the two middle values for an even count) and the static level `SL*` uses `E*` as its node weight instead of HEFT's mean `w̄`. SHARED_STORAGE_ETF minimizes the insertion start time, preferring the higher b-level on equal starts, and then Task/VM IDs. They retain the selection cores of [DLS](<https://doi.org/10.1109/71.207593>) and [ETF](<https://doi.org/10.1137/0218016>), but they do not thereby acquire the original papers' interconnect hardware, communication resources, or homogeneous-processor assumptions.

### PEFT's Successor-Cost Recurrence

For compatible VMs, the current PEFT uses successor costs rather than the current Task's own cost:

```text
OCT(exit,v) = 0
OCT(t,v) = max_child min_compatible_v' {
    OCT(child,v') + w(child,v') + c(t,child,v,v')
}
rank_o(t) = mean_compatible_v OCT(t,v)
OEFT(t,v) = insertionEFT(t,v) + OCT(t,v)
```

Each step selects, only from the ready-list whose parent tasks are all assigned, the Task with the largest `rank_o`, and then the compatible VM with the smallest OEFT; ties use the smaller Task/VM IDs. A child's average OCT being higher than its parent's is not an error, and the ready-list guarantees the assignment order.

In LOCAL, cross-VM communication is computed by the endpoint bandwidth model and same-VM communication is 0; OCT is a static look-ahead, does not use runtime replica discounts, and the actual insertion EFT is estimated separately from the partial plan's replica availability. Once SHARED drops the communication term, a compatible candidate's OCT no longer depends on the current VM and processor selection degenerates to EFT, but the task priorities may still differ; it must not be called network-aware PEFT.

The recurrence and its source page numbers are preserved unchanged in the [PEFT paper fixture provenance note](<../../simulator/src/test/resources/dax/peft-paper-example.SOURCE.md>). The [independent recurrence counterexamples](<../../simulator/src/test/java/org/workflowsim/planning/LocalPeftSuccessorCostContractTest.java>) cover exits, successor costs, and rank reversals; the [primary-source fixture regression](<../../simulator/src/test/java/org/workflowsim/planning/LocalPeftPrimarySourcePaperTest.java>) verifies the plan and the actual Task/Job intervals using the verbatim matrix/OCT/selection order. The current machine contract identifier is `PEFT_SUCCESSOR_COST_OCT_EXIT_ZERO_V3` (successor-cost recurrence with real-input edge bytes); variants using own costs or exit means must not be renamed to the original PEFT.

### CaWoSched Fixed-Plan Time Shifting

[CaWoSchedPlanner](<../../simulator/src/main/java/org/workflowsim/planning/cawosched/CaWoSchedPlanner.java>)
implements the compute-only core of Schweisgut et al., ICPP 2025
([DOI](https://doi.org/10.1145/3754598.3754673)). It is a post-planning component, not a new
`Parameters.PlanningAlgorithm` label and not a change to ordinary STATIC absolute-time behavior.
`CaWoSchedAdapter` converts an existing SHARED HEFT trace into a fixed mapping/order and uses raw
compute length / VM MIPS plus declared VM power. The implementation preserves dependencies and
per-VM order, computes initial EST/LST and slack/pressure scores, chooses the highest-green-budget
interval start in the current feasible range, and otherwise uses EST. After each placement every
variant splits the intervals the task partly covers and lowers the budget of each interval it runs in
by the task's active power (paper §5.2), so later tasks see the remaining green power. The complete horizon is
covered by contiguous windows, and carbon excess is independently integrated as
`Σ max(0, P_idle + P_dynamic(t) - G(t)) dt`. See [paper reproductions](<../experiments/PAPER_REPRODUCTIONS.md>)
for the verified example and excluded communication, ILP, Workbench, and timed-dispatch scope.
The generic `org.workflowsim.planning.timed` API additionally provides `TimedActivity`/`TimedPlan`,
`PlanObjectiveEvaluator`, and `PostPlanningOptimizer`. All 16 compute-only variants are exposed by
`CaWoSchedVariant`: W applies the official power weighting, R starts from refined block intervals
instead of the declared windows, and LS accepts only strictly carbon-improving legal moves. LS follows the paper's processor-ordered, ±10-unit, first-improvement scan until a round finds no gain (see [paper reproductions](<../experiments/PAPER_REPRODUCTIONS.md#local-search-53>)). The generic
`CarbonExcessEvaluator` independently integrates the same complete-horizon metric.
`CommunicationEnhancedPlan` adds explicitly declared link activities and per-edge durations for
cross-VM dependencies. `planExactSingleProcessor()` performs exact DP for up to six ordered
activities, validated against independent integer-start enumeration and a hand-derived six-activity
non-integral block. States are keyed by the last finish and carry the cost up to it; the final choice
compares complete-horizon cost, because idle excess after the last task depends on where it ends. Its non-integral branch generates candidates from every block length up to the
activity count; the three-task cap remains specific to heuristic R refinement. The `CAWOSCHED_SLACK` and
`CAWOSCHED_PRESSURE` labels use the same SHARED HEFT base and enable absolute planned starts via
`StaticSchedulePlan.withStartTimeEnforcement()` and the deferral-aware `StaticSchedulingAlgorithm`;
other planners keep their previous order-only behavior. On flat-power fleets, the two CAWOSCHED
labels' `SimulationReport` budget accounting integrates to the full configured deadline, mirroring
the timed objective; other planning labels integrate to the simulation end. Every label folds each
active Job by its own VM's `P_max − P_idle`, and tiered fleets use the per-tier branch.

### Independent Tasks and Mapping-Only Objectives

The independent-task mappers reject any parent/child edges; their availability is a tentative cumulative computational load, not a runtime queue replay. OLB selects by availability but still updates with the effective computation durations; MET ignores availability; MCT, Min/Max-Min, and Sufferage use completion estimates. Sufferage defines the loss as 0 when only one compatible VM exists, and round robin deliberately disregards costs. The naming follows the [independent-task mapping taxonomy](<https://doi.org/10.1006/jpdc.1999.1581>); it does not automatically confer offline semantics on online ready batches.

RANDOM samples, in input Task order, among the compatible VMs sorted by ID. PSO instead first fixes the coordinates by Task/VM ID and projects incompatible positions onto the nearest legal VM index, choosing the smaller ID on equal distance, with no additional sampling. See [PSOPlanningAlgorithm](<../../simulator/src/main/java/org/workflowsim/planning/PSOPlanningAlgorithm.java>) for its reference implementation and constants.

```text
PSO fitness = 0.8 * sum(effectiveSeconds(t,assignedVm) * assignedVmMips / 1000)
            + 0.2 * max_vm(sum_assigned_tasks effectiveSeconds(t,vm))
```

This objective ignores DAG edges and the network. Only in the matrix-free raw MI model is the cost term mathematically equal to `sum(L_raw)/1000` and independent of the mapping; floating-point rounding must be considered separately. With matrices, the cost can vary with the mapping. It is not actual cloud billing and is not guaranteed to outperform other baselines.


### CWS RankMin-RR Static-DAG Adaptation

`CWS_RANKMIN_RR` implements the static-DAG/idle-VM subset of Lehmann et al.'s CWS Rank(Min)
Round-Robin policy. `WorkflowDagValidator` assigns each Task a CWS rank as the longest descendant
PROCESS path, with exit tasks ranked 1. `BasicClustering` copies that rank to each Job. Ready Jobs
are ordered by descending rank, ascending real input bytes, and ascending Job ID. Real input uses
`FileItem.isRealInputFile`, so a same-named output inside the Job does not inflate the tie-break;
the maintained persistent RR then selects currently idle PE-compatible VMs. This is not HEFT upward rank and not
the dynamic Nextflow/Kubernetes API. The [Figure 1 integration test](<../../simulator/src/test/java/org/workflowsim/planning/CwsFigureOneIntegrationTest.java>)
uses the paper's exact physical DAG and verifies the five-to-four-unit scheduling direction.

### NACO GA/HEFT + DNC

`NACO_GA_HEFT` implements the NACO 2023 hybrid GA/HEFT core in the LOCAL controlled model.
`NacoAdapter` derives raw compute duration, external-input/output megabytes, parent/child edge
megabytes, VM network speed, and the declared storage rate from current WorkflowSim objects. File
bytes are divided by `1e6`, matching the paper's data(i,j) in MB over speeds in MB/s and the
platform's decimal MB/s bandwidth and storage rates; parent-produced input is charged on its dependency edge, not
again as external disk-read input. Compute coordinates and GA VM choices include only PE-compatible
VMs. Task PE count constrains placement but does not divide per-PE MI again: duration remains
`rawMI / vmMips`. `NacoDncEvaluator` computes `diskRead + communication + compute + diskWrite` after the earliest
feasible start, preserving parent completion and per-VM availability. HEFT ranks are evaluated in
reverse graph-topological order, not numeric Task-ID order. The GA uses a HEFT elite seed,
topological chromosomes, GPX crossover (the first parent's prefix, then the remaining tasks in the
second parent's order, which keeps every chromosome topological), dependency-bounded mutation,
and the paper's generational replacement (Barredo and Puente 2023, Algorithm 1) under the
`planning.naco.ga` named stream: each generation pairs the population at random, every pair produces two
offspring by GPX with mutation probability 0.1, and the two fittest distinct members of the four (parents
before offspring on equal fitness) replace the pair. This 4:2 tournament keeps the best chromosome, so the
HEFT seed is never lost. Operators keep
the task order they produce; a non-topological child is an error, not something to re-sort. Placement
appends to each VM as in the authors' artifact (`opFitOrden.cpp`), not the insertion policy the paper
describes. Hand-derived evaluator and adapter oracles are
in `NacoDncEvaluatorTest`, `NacoDncEvaluatorContractTest` and `NacoAdapterTest`; scripted-draw operator
oracles are in `NacoGaOperatorsScriptedTest`, and `NacoGaHeftOptimizerTest` checks that the GA reaches a
brute-force optimum below the HEFT seed; the real LOCAL integration is in
`NacoGaHeftIntegrationTest`. This is not the full paper experiment pipeline or an
accuracy/optimal-makespan guarantee.

### Reshi-C/M with Explicit Rank and Prediction Inputs

`RESHI_C` implements Reshi-C's direct-child-count priority, and `RESHI_M` implements Reshi-M's
historical-average-runtime priority. Both use the explicit `ReshiRankTable` for VM selection over
idle PE-compatible VMs. A missing rank on every currently allocatable VM fails explicitly; no
first-fit fallback is allowed. The rank table and `ReshiTaskHistory` are experiment inputs, not
values inferred from production output. `SimulationConfig.reshiConfig` supplies them to
`SimulationSession`; missing inputs fail explicitly. `ReshiPredictionErrorModel` implements normal
or exponential multipliers with the official sign-and-clamp convention for prediction-consuming
baselines. Reshi-C/M themselves do not consume that model: their priority and named-stream state are
prediction-error invariant, and Reshi-M never samples inside its comparator. The implementation does
not train the paper's regression-tree recommender or replay AWS instance profiles.

### GreenHEFT Energy-First Static HEFT

`GREEN_HEFT` preserves HEFT upward-rank prioritization and changes VM selection to minimum
predicted task energy, with finish time and VM ID as deterministic tie-breaks. Candidate VMs are
PE-compatible and later tasks use earliest legal reservation-gap insertion (exact `start + duration <=
gapStart`) rather than append-only placement. Durations use the SHARED compute envelope
`(L_raw + floor(mips * inputSeconds)) / mips` and roots wait for the 110-MI stage-in Job plus the
root-release interval, exactly as `SharedStorageDagPlanner`; edges carry no point-to-point time.
`GreenHeftAdapter` requires one declared plain power profile per VM and estimates task energy
as full-load watts times the envelope seconds (the runtime charges the dynamic power over the whole Job
envelope). The [energy planner mirror test](<../../simulator/src/test/java/org/workflowsim/planning/EnergyPlannerRuntimeMirrorIntegrationTest.java>)
checks that GreenHEFT and the MOHEFT balanced schedule reproduce runtime VM bindings, compute starts
(exact) and envelope finishes (within floating-point reassociation, 1e-9 s).
Missing power, multiple frequency tiers, or a task-cost matrix fails explicitly, and so does a
negative or non-finite edge communication time (it would let a child start before its parent finishes). The implementation
is not the paper's empirical neural-network model or the MOHEFT Pareto optimizer.
`GreenHeftPlannerTest` distinguishes energy-first selection and gap insertion;
`GreenHeftAdapterTest` verifies PE compatibility and multi-PE duration.

### MOHEFT Pareto Beam Search

`MO_HEFT` expands HEFT-ordered task-to-VM candidates and, after each task, keeps the K = 8 best partial
schedules by **non-dominated sorting plus crowding distance** (Durillo, Nae and Prodan, FGCS 2014):
whole fronts are taken in rank order while they fit, the overflowing front is truncated by descending
crowding distance (boundary points get infinite distance, so both objective extremes survive), and ties
use the ascending candidate ID, so the beam stays full even when the first front has fewer than K
members. The returned Pareto front is the non-dominated subset of the final beam; a balanced
schedule is chosen by normalized distance to the ideal point with makespan, energy, then candidate ID as
tie-breaks. A candidate is dominated only when another is no worse in both objectives and strictly
better in at least one. Candidates use the same PE filtering, SHARED envelope durations and root release
as GreenHEFT, and the exact insertion test `start + duration <= gapStart` of the SHARED planners. `MoHeftPlannerTest` covers dominated-candidate
removal, Pareto extremes, the hand-derived later-front refill case, exact insertion, balanced selection
and gap-inserted candidates; `MoHeftIntegrationTest` covers a real three-point tradeoff. This is not an
exact full Pareto optimizer or an empirical neural-network model.

### IC-PCP Deadline/Cost Partial Critical Paths

`IC_PCP` implements one-phase IC-PCP of [Abrishami, Naghibzadeh and Epema](<https://doi.org/10.1016/j.future.2012.05.004>)
over the fixed declared VM pool. EST/EFT/LFT are computed over the DAG plus the per-VM task sequences;
an unassigned task uses its minimum compatible duration (MET) and counts the edge transfer time. The
**critical parent** of a task is its unassigned parent with the latest data arrival `EFT(p) + TT(p,t)`
(ties: lower Task ID); partial critical paths are built backwards from the virtual END node and the
parents of every assigned path task are then processed recursively, as in the paper.

`AssignPath` places the whole path consecutively on one VM at one position of that VM's existing task
sequence, recomputes the schedule, and accepts the candidate only if every assigned task — the path and
the tasks already on any VM — finishes by its LFT. The check is on assigned tasks only, as in the paper:
the schedule estimate still charges transfers between not-yet-assigned tasks, so its makespan can exceed
the deadline while every assigned task meets its LFT, and requiring the makespan instead would reject
feasible paths (in `latestFinishTimesAcceptAPathThatAMakespanCheckWouldReject` it would leave the
instance unschedulable; the final makespan there equals the deadline, 8 s). Among applicable
candidates it chooses the minimum incremental billed cost, then the lower VM ID, then the earlier
position. Cost per VM is `ceil((lastFinish-firstStart)/billingPeriod) * billingPeriod * vmCostPerSecond`;
the current adapter uses a one-second billing period.

**Remaining deviation from the paper (fixed-pool adaptation).** No instance can be launched: a VM with no
tasks plays the role of a new instance of its type at its declared rate, and when no VM is applicable
the planner fails explicitly instead of launching one. Inserting a path may delay (never reorder or
remap) already placed tasks, but only within their LFTs; the paper's instances never host two paths with
interleaved idle gaps in the same way because each new path either fits an idle slot of an existing
instance or gets a new instance. There is no IC-PCPD2, dynamic provisioning, or full event-replay claim.

The SHARED adapter starts root work after the model-generated 110-MI stage-in Job and root-release
interval and includes each task's shared-storage input seconds using the same single integer-MI
conversion and `envelopeMI / vmMips` duration as the SHARED baseline. **Edge transfer times are zero**:
the SHARED runtime has no point-to-point edges and every input read is already inside the consumer's
envelope, so adding a transfer term would count it twice. `IcpcpPlannerTest` covers the hand-derived critical-parent case where smallest slack
and latest arrival disagree, LFT-based rejection of an instance, a low-cost chain, infeasible deadline,
billing arithmetic, fork/join and cycle rejection; `IcpcpAdapterTest` covers units, PE filtering, the
zero SHARED edge time, SHARED input envelopes and absolute deadlines; `IcpcpIntegrationTest` covers
declared VM costs in a real session.

### EBPSM Budget and Cache Scheduling

`EBPSM` implements the public EBPSM resource-sharing policy rather than the closed MCPA alternative.
`EbpsmSchedulingAlgorithm` follows
[Algorithm 2 of Hilman, Rodriguez and Buyya](<https://arxiv.org/abs/1903.01113>): ready tasks in ascending
estimated start, then PE-compatible idle VMs with the required input data, then with the deployed container
image, then any other idle compatible VM, each tier choosing the fastest VM whose predicted cost
`ceil(seconds) * vmCostPerSecond` fits the task's current sub-budget. The prediction is
`read + effectiveCompute + write + container`: read/write follow paper Eqs. 1–2 with the declared global
storage rates and decimal-MB/s VM bandwidth (read is 0 on a VM caching every real input), compute is the
effective execution length of `TaskExecutionModel` on that VM, and the container term is the declared
provisioning delay unless the image is deployed. EBPSM requires one Task per compute Job (clustering NONE).

Per-workflow budgets: `EbpsmConfig.forWorkflowBudgets` declares one user budget `beta_w`
per workflow index (the input order of the configured workflow paths; 0 for a single workflow). `WorkflowPlanner` injects the parsed Tasks and
the parser's Task-to-workflow map into each scheduler policy that implements `WorkflowContextAware` (no global
static). At the first scheduling round the policy derives **VM types** from the declared pool, one per distinct
(MIPS, price, PEs, bandwidth) class with VM provisioning delay 0 (the fixed VMs are already leased), and
`EbpsmBudgetDistributor` runs Algorithm 1 per workflow:

- order `S`: DTL levels (Eq. 7) and ascending EFT within a level (Eq. 8), computed in topological order with the
  processing time of each task on its cheapest type, ties by task ID; parents outside the distributed set do not
  count, so on a redistribution a task whose parents completed is level 0;
- cost of a task on a type: Eq. 5 `ceil(prov_vmt + prov_c + PT) * c_vmt` with one-second billing, where `PT`
  (Eq. 4) is the uncached read + effective compute + write on a VM of the type;
- `while beta > 0` (lines 12–17): the next task of `S` receives its cheapest-type cost and `beta` drops by it;
  tasks not reached keep budget 0 (line 5); the undistributed (possibly negative) residual is the spare budget `sb`;
- SFTD: when every task was reached and `beta > 0` remains, each task in `S` moves once to its fastest compatible
  type whose extra cost fits the remainder.

A workflow whose budget is below the sum of its tasks' cheapest-type costs is rejected at start (the paper
rejects jobs with insufficient budgets, Sec. 5).

Budget update: on every returned attempt `EbpsmBudgetLedger` applies Algorithm 3 to the attempt's
workflow. The actual cost is `ceil(envelope + prov_c if the image was not deployed at dispatch) * price`, where the
envelope runs from the Job's execution start (charged stage-in included) to the Task's modeled finish. With
`T_u` the unscheduled tasks, if `C <= tf.budget + sb` the remainder joins `beta_u = sum(T_u budgets)`, otherwise the
debt `C - (tf.budget + sb)` is subtracted; Algorithm 1 then redistributes `beta_u` over `T_u` and its residual is
the new `sb`. Hence `beta_w = spent + sum(T_u and dispatched budgets) + sb` after every step. **Failed attempts are
charged**: the paper bills VM usage per period regardless of the outcome and Eq. 6 constrains the actual cost, so
a failed attempt is charged its cost through the same update with a zero sub-budget and its Task rejoins `T_u`
with its sub-budget for the retry. A debt can leave a task with budget 0 that no VM can meet; it then falls under
the idle-pool rule below.

Cache publication: `WorkflowScheduler` notifies `JobReturnListener` policies when an
attempt returns, after the failure model has fixed every Task status. For each **successful** Task, EBPSM adds
its container image and its real input and output files to the executing VM's local storage (paper Sec. 3.2
keeps `d_in` and `d_out`); a failed attempt publishes nothing, and nothing is published at dispatch. Local
storage is unbounded in this subset: the paper's FIFO eviction needs a per-VM local-storage capacity, which the
declared platform does not carry for this purpose, so it remains a documented deviation.

Budget fallback: the paper's last resort when no idle VM fits is provisioning a new VM of
the fastest type within budget; the fixed declared pool cannot do that, so it is replaced by explicit rules
instead of a silent skip. A task stays queued while any VM is busy
after the round (a return is what frees a VM, grows a cache, or updates budgets). If the round leaves an
unaffordable task and an entirely idle pool, the run fails with an `IllegalStateException`. The idle-pool rule is deliberately
conservative: it does not wait for a future workflow arrival or a delayed release that might warm a cache. These predictions are the policy's own estimate: the platform runtime
does not model EBPSM's VM-local cache and still charges the configured data-movement model (under SHARED, the
storage read on every attempt), so locality changes decisions, not simulated read time.

`EbpsmConfig` is injected through `SimulationConfig.ebpsmConfig`, so no hidden budget or cache source exists.
`EbpsmBudgetDistributorTest` and `EbpsmBudgetLedgerTest` hand-derive Algorithm 1 (two VM types, DTL/EFT order,
`while beta > 0`, SFTD) and Algorithm 3 (spare, debt, failed attempt, conservation). `EbpsmIntegrationTest` runs
two staggered workflows, a parent→child chain in which the child is placed on the VM holding the parent's
published output, and a chain in which the parent's spare budget upgrades the child to the faster VM it could
not afford under its initial sub-budget; direct tests cover PE, bandwidth-budget, effective-length, deferral,
debt fail-fast, input retention and unsuccessful-output counterexamples. The subset uses a fixed declared
VM pool and does not claim Docker deployment, elastic provisioning, or full WaaS corpus reproduction.

### DVFS Slack Allocation and Tier Consumption

`DVFS_SLACK` starts from the maintained SHARED HEFT allocation and reservation order, including
root release, storage stage-in, PE compatibility and multi-PE duration. A downgrade is accepted only
when the complete schedule meets the deadline and total energy strictly decreases under the runtime
law: default-tier idle power over the whole makespan for every declared VM, plus each assigned tier's
dynamic power over its busy interval. Unused VMs and terminal idle time therefore participate in the
acceptance decision. `DvfsSlackRegistry` stores one tier per logical Task;
`DvfsSlackSchedulingAlgorithm` implements `FrequencyTierSelector` and looks up the logical Task inside
each Job, not the zero-based Job ID. The standard runner consumes the selected tier through the
existing admission-time DVFS mechanism. This is a greedy subset, not a global DVFS optimality or full
paper-corpus claim.

Plan/runtime consistency. The runtime rescales the declared work to
`round(L * vmMips / tierMips)` MI executed at the VM capacity, adds SHARED stage-in MI at the VM capacity
(so stage-in seconds do not depend on the tier), and charges the selected tier's `P_max − P_idle(default)`
over the whole Job envelope including stage-in. The planner uses the same whole-MI rescaling (1000 MI
at a 1500 MIPS tier of a 2000 MIPS VM takes 0.6665 s, not the exact 0.6667 s) and the same stage-in
convention. The [DVFS mirror test](<../../simulator/src/test/java/org/workflowsim/planning/DvfsSlackRuntimeMirrorIntegrationTest.java>)
checks VM bindings, selected tiers, compute starts and Job envelopes against the runtime.

<a id="crch-synchronized-checkpoint-recovery-r-paper-11-2026-11-08"></a>

### CRCH Synchronized-Checkpoint Recovery

`CRCH` implements the checkpointing part of the 2019 CRCH paper ([arXiv:1810.06361v2](https://arxiv.org/html/1810.06361v2),
Sec. 3.1.3, Algorithm 3, Eq. 8–11 and 20–21). Revision `CRCH_MID_EXECUTION_FAILURE_VM_LOCAL_CHECKPOINT_V3`
defines the model exactly ([CrchCheckpointModel](<../../simulator/src/main/java/org/workflowsim/utils/CrchCheckpointModel.java>)):

- **Checkpoints on every attempt.** An attempt that computes `W` MI at `mips` has `T = W / mips` seconds of
  work. A checkpoint is taken after every `λ` seconds of compute progress while work remains, so the attempt
  takes `n = max(0, ceil(T/λ) − 1)` checkpoints (none at completion) and executes `W + ceil(n·γ·mips)` MI. The
  overhead therefore appears in the makespan, busy time, energy and cost of successful attempts too, as the
  paper's `CO = TET × γ/λ` (Eq. 10–11) charges every execution. Example: 3000 MI at 1000 MIPS, `λ = 1 s`,
  `γ = 0.1 s` takes 2 checkpoints and runs 3.2 s.
- **Commit timing.** Checkpoint `k` completes `k·(λ+γ)` seconds after compute start. A failure `e` seconds
  into compute has committed `min(n, floor(e/(λ+γ)))` checkpoints, each saving `λ·mips` MI. Only compute time
  counts; the input read and any post-processing delay are not compute time. Saved work is always
  less than the task, because no checkpoint is taken at completion.
- **VM-local checkpoints.** Checkpoints live on the failed VM's stable storage. A retry on that VM computes
  only the work after the latest checkpoint; a retry on any other VM re-executes the full work (the paper's
  same/different resource cases, Eq. 20 versus Eq. 21). A resumption that fails again keeps the earlier credit
  and adds its own committed checkpoints.
- **No restore term.** Eq. 20 charges only the lost work beyond the latest checkpoint, so resuming costs
  nothing extra.
- **Placement.** `CrchSchedulingAlgorithm` scores every idle PE-compatible VM by the attempt's execution
  seconds `(W_v + ceil(n_v·γ·mips_v)) / mips_v`, where `W_v` is the remaining work on the checkpointing VM and
  the full work elsewhere; the minimum wins and ties go to the lower VM ID. All candidates start now, so the
  common `now` term of the paper's minimum EST does not change the order. A busy failed VM is simply not a
  candidate in that round.

`ReclusteringEngine.process` records the committed checkpoints at the failure instant and registers the
recovery for the retry Job. `FTCLUSTERING_CRCH` is an explicit standard-runner mode; the only other mode is
`FTCLUSTERING_NOOP`. A failed parent never releases its
child; retry creation replaces the failed parent in the dependency list, and the retry's executed MI is
preserved in execution and TaskOutcome timing. Placement considers PE-compatible VMs only. CRCH with
frequency tiers is rejected because saved work, overhead and placement use nominal VM MIPS. Under
`FTCLUSTERING_NOOP` a retry restarts from the declared work and is tier-scaled once per attempt.

Remaining deviations from the paper: no replication-count learning and no PCA/hierarchical clustering
module (checkpointing subset only); failures are transient arrivals without a VM repair interval, so
Algorithm 3's downtime end `Y` and its "wait for the failed VM" branch have no counterpart.

Verification: [CrchRegistryTest](<../../simulator/src/test/java/org/workflowsim/utils/CrchRegistryTest.java>)
(checkpoint counts, overhead, commit timing, VM-local credit),
[CrchSchedulingAlgorithmTest](<../../simulator/src/test/java/org/workflowsim/scheduling/CrchSchedulingAlgorithmTest.java>)
(same- versus different-VM finish), [MidExecutionFailureIntegrationTest](<../../simulator/src/test/java/org/workflowsim/planning/MidExecutionFailureIntegrationTest.java>),
`CrchIntegrationTest` and `RetryWorkAccountingIntegrationTest` hand-derive these rules; M49/M50/M64 and
M72–M75 guard them.

### Mid-Execution Failure

For every failure-enabled run (NOOP and CRCH), `WorkflowDatacenter` evaluates the failure model when an
attempt's modeled compute window `[start, finish)` is known, at submission. Arrival consumption is unchanged
in rule: every arrival of the Task's generator scope before `start` is consumed; the first arrival in the
half-open window is consumed and is the failure instant `f`; later arrivals stay unconsumed. Samples are
consumed in Job submission order. Under the per-VM scopes (`FAILURE_VM`, `FAILURE_VM_JOB`) a space-shared
VM runs one attempt at a time, so this equals compute-start order. Under the shared scopes (`FAILURE_ALL`,
`FAILURE_JOB`) a Job submitted earlier but starting its compute later, after a longer input read, consumes
and discards arrivals that fall inside another Job's earlier compute window; use a per-VM scope when that
matters. A failing
attempt's executable length is cut to its stage-in MI plus `ceil((f − start)·mips)` compute MI, so the
space-shared scheduler frees the VM at `f` (at most `1/mips` later, the existing whole-MI granularity, and
never before the kernel completion guard) and the Job returns FAILED there. Busy time, energy and the CPU
envelope cost are charged up to the failure only. The failed TaskOutcome window is `[start, f]`; its
`effectiveExecutionLengthMi` keeps the planned attempt MI, so the executed portion is `f − start`. An arrival
at or after `finish` is not a failure. Coherent V2/V3 runtimes use the same path; their `JOB_FINISHED`
terminal is recorded at the returned clock.

### DHEFT Ready-Task and Pairwise Bandwidth

`DHEFT` follows the official WorkflowSim DHEFT planner. The complete current ready wave is
scheduled in task-ID order before children unlocked by that wave enter the next wave. For every
PE-compatible VM, the start is `max(availableVM, parentFinish + bytes / (1e6 * min(bw_parent,bw_vm)))`
for a parent on another VM, where the declared VM bandwidths are decimal MB/s; the direct problem API
stores the converted rates in bytes/s. Two deliberate departures from the official source: a parent
on the same VM adds no communication time (the official code charges `bytes / bw_vm`, although the
LOCAL runtime moves no data in that case), and byte sizes are converted to MB before dividing by MB/s
(the official code divides raw bytes by MB/s). The finish adds `rawMI / vmMips` under the maintained per-PE-work convention.
The earliest finisher wins with
deterministic VM-ID tie-breaking, and duplicate parent OUTPUT declarations count once per child INPUT.
This is a static ready-DAG subset, not a full dynamic-arrival workflow model. `DheftPlannerTest`
verifies cross-VM bandwidth, same-VM zero communication, task-ID wave order, VM-ID tie-breaking and cycle
cases; `DheftModelValidationTest` verifies fail-fast input validation; `DheftAdapterTest` verifies units,
`rawMI / vmMips`, duplicate membership and PE filtering; `DheftIntegrationTest` verifies LOCAL PlanningContext integration.
M51/M52 guard minimum-bandwidth and parent-finish rules.

## Metrics and Observation Samples

The metrics are computed by [SimulationMetrics](<../../simulator/src/main/java/org/workflowsim/experiment/SimulationMetrics.java>), not by production-platform telemetry. All times are simulated seconds; wall-clock decision cost is reported separately.

### Waiting, Slowdown, and Missing Observations

For a compute Job attempt j that has a valid observation:

```text
wait_j = start_j - JOB_READY_j
execution_j = finish_j - start_j
slowdown_j = max((wait_j + execution_j) / max(execution_j, tau), 1)
meanComputeTrueSlowdown = arithmetic_mean(slowdown_j)
boundedSlowdownFloorClampedFraction = count(execution_j < tau) / count(slowdown_j)   (0.0 without samples)
```

`tau` is `SimulationConfig.boundedSlowdownThresholdSeconds`: a declared, finite, positive run parameter with default 10 s (Feitelson et al., JSSPP 1997), written to `configuration.boundedSlowdownThresholdSeconds` and echoed as the metric `boundedSlowdownThresholdSeconds`. Evidence without the declaration is audited with 10 s; current-identity evidence must declare it. The Workbench field is `simulation.boundedSlowdownThresholdSeconds`.

The two `max` operations are applied per attempt first and the mean only afterwards; this is not a single ratio taken over aggregated means, and there is no cap on the slowdown. `execution_j` is the Job's execution envelope: legacy/fixed-endpoint inputs may be included in it, while pre-execution/coherent input preparation happens before the start. `JOB_READY` and file-data readiness are not the same event, so waiting must not uniformly be interpreted as pure scheduling queuing.

- Total waiting and bounded slowdown are counted only for compute Jobs with a `JOB_READY` and `start >= ready`; missing or out-of-order observations do not enter the sample as zeros. Duplicated key events fail explicitly.
- The normal means include successful, failed, and retry attempts; `successOnlyMeanComputeTotalWaitingTimeSeconds` and `successOnlyMeanComputeTrueSlowdown` are separate success samples, not a renaming of the same statistic.
- When there are no observations, aggregate fields may be 0.0 by API convention; they must be combined with `totalWaitingTimeObservationCount`, `trueSlowdownObservationCount`, or `successOnlyWaitingObservationCount` to identify the missing measurements, and must not be reported as an observed zero wait.
- ready→decision and decision→start have their own observation counts; only when the sample sets are the same may the two means be added to obtain the total waiting.
- VM queue waiting is measured from VM submission; response is submission→finish and does not include the preceding ready waiting. A VM-level slowdown cannot substitute for this ready-based reference.
- **Idle-only dispatch makes the VM-queue family degenerate.** The standard runner dispatches a Job only to an idle VM and `WorkflowDatacenter` fails fast on a busy-VM submission, so the VM submission instant equals the start instant: `meanJobVmQueueWaitingTimeSeconds` is identically 0, `meanJobResponseTimeSeconds` equals `meanComputeJobRunTimeSeconds`, and `meanJobVmLevelSlowdown` is 1 for every sample. A configured `queueDelays` overhead does not make them non-zero: it schedules the submit event itself `queueDelaySeconds` later (recorded on `SCHEDULING_DECISION`/`JOB_DISPATCHED`), so the delay lands in decision→start and ready→start. The fields are kept for schema stability; ready→start (`meanComputeTotalWaitingTimeSeconds`) is the queueing measure.
- Quantiles use the nearest rank `ceil(q*n)` on ascending samples; the median of an even-sized sample is not averaged between the two middle values, and P95 of a small sample can degenerate to the maximum. A bounded slowdown of 1 does not prove the absence of waiting.

The [waiting metric tests](<../../simulator/src/test/java/org/workflowsim/experiment/JobWaitingTimeMetricsTest.java>) cover hand-computed values, the 10-second floor, missing events, success samples, and quantiles. Event recomputation should filter compute Jobs (`classType == 2`) and must not mix stage-in ready events into that sample.

### Other Core Metrics

| Metric | Statistical conventions and boundaries |
| --- | --- |
| Job counts, success rate, and throughput | The total Job count may include stage-in; the compute-Job success rate/throughput uses compute attempts as samples, and failures and retries are not new logical Tasks |
| Logical task completion | A source Task counts as completed only with at least one successful compute attempt; the retry lineage must remain traceable to the failed parent attempt |
| `makespanSeconds` / `simulationEndSeconds` | The same simulation-end clock, not timed from the first compute Job |
| `logicalTaskCompletionSeconds` | When all source Tasks succeed, the maximum of each Task's first successful Job envelope completion time; unavailable when there are no logical tasks or completion has not occurred |
| `terminalLifecycleTailSeconds` | The difference between simulation end and logical completion for a completed workflow; V3 output obligations can form a tail and it must not be counted as CPU computation time |
| Retry and failure cost | Each returned attempt is counted separately; `retryAmplificationRatio` is logical-Task attempts / logical Tasks, not a failure probability |
| VM busy time and utilization | The union of completed Job intervals per VM, including applicable stage-in/failure/retry, divided by the simulation-end instant; not host utilization or network occupancy. Legacy/fixed-endpoint envelopes include the input-read seconds, which busy time, utilization, and the linear energy model therefore count as CPU-active at `P_max` |
| Envelope input-read decomposition | `totalInputReadSecondsInEnvelope = Σ effectiveDataStageSeconds` over the `JOB_EXECUTION_STARTED` events of result Jobs; `totalComputeOnlyBusySeconds = totalVmModeledBusyIntervalSeconds − read`; `inputReadShareOfBusyTime = read / busy` (0 when busy is 0); per VM `inputReadSecondsInEnvelope` and `computeOnlyBusySeconds` likewise. `inputReadInEnvelopeObservationCount` counts covered Jobs; a stream without start markers keeps the manifest-authority boundary and the decomposition is unavailable, not zero. The energy formula is unchanged |
| Input demand and nominal transfer seconds | Includes external inputs of Jobs generated by the workflow's parent tasks, not only SOURCE; nominal estimates, actually copied bytes, and contended wall-clock time differ from one another and cannot substitute for one another |
| Abstract processing cost | The CPU envelope cost of each returned attempt plus the bandwidth cost of its **real input bytes**: an input file not also declared as an output of the same Job (`FileItem.isRealInputFile`, the set `DATA_STAGE_IN_MODELED.requiredFileBytes` counts), billed once per transfer; the stage-in Job carries exactly the external inputs, and produced outputs are billed when consumers read them. The manifest scope token is `REAL_INPUT_FILE_BYTES_ONCE_PER_TRANSFER` (historical evidence carries `DECLARED_FILE_BYTES_ALL_JOB_FILE_ITEMS`, which billed every declared file item), and the field names `modeledDeclaredFileBytes` / `totalModeledDeclaredFileBytes` are kept for schema stability. Bytes are converted as continuous decimal MB with no per-file billing rounding; declared memory/storage prices do not equal actual charges |
| Stage-in Job placement | Under online schedulers the model-generated 110 MI stage-in Job goes to whichever VM the policy picks. Under STATIC dispatch (all planners) it has no planned VM and falls back to the lowest VM ID, and the SHARED/LOCAL planners model its finish with `vms.get(0)` MIPS, so planner and runtime agree. On a heterogeneous fleet this can put the stage-in on a slow VM (110 MI on a 500-MIPS VM = 0.22 s instead of 0.11 s at 1000 MIPS) while the I/O-inclusive critical-path bound assumes the fastest VM. The offset is bounded by one stage-in duration plus ticks; changing it would alter the planner/runtime mirror, so it is recorded here instead |
| Decision cost | `System.nanoTime` observations of explicit planning and scheduling cycles; they do not advance the simulation clock, and deterministic reruns are not required to be bit-exact |
| Controlled critical-path/SLR reference | `controlledSharedStorageScheduleLengthRatio = makespan / L` with `L` an **I/O-inclusive** critical-path lower bound (stage-in Job on the fastest VM, then per Task the minimum over VMs of compute plus SHARED external-input read seconds); it is not Topcuoglu's compute-only SLR. Applies only within the declared SHARED, NONE, no-failure/overhead, SPACE_SHARED, legacy/fixed-endpoint scope; the pre-execution/coherent models with parallel inputs cannot reuse a serial-input lower bound; when unavailable, consult scope/available instead of treating zero as a valid lower bound |
| deadline SLA | Compares, from simulation time zero, the exact signed-long threshold against the binary64 end clock, performing the exact comparison first and computing the displayed slack afterwards; "not requested" and "workflow incomplete" must be distinguished, and dispatch, admission, retry, or termination are unchanged |
| Task times | Raw length and effective computation MI are kept separate; Task windows use the current attempt's workload, and exact Task/Job consistency additionally requires checking the timing scope and single-Task conditions |

The Jain index is `(sum(u))² / (n * sum(u²))`. Over the same window, the same VM sample, and a nonzero mean load, `Jain = 1 / (1 + CV²)`; the two are not independent evidence of distribution shape, and returning 1.0 for empty or all-zero utilization is a convention that does not mean the resources are well utilized.

## Evidence and Claim Scope

The failure model ends an attempt at the first failure arrival inside its modeled compute window, and only successful outputs can become readable sources for later stages; this is controlled attempt/retry semantics with transient failures, not VM repair intervals, real distributed transactions, or storage-system calibration.

The algorithm contract, execution version, and model configuration in the manifest must be consistent with the actual inputs, platform, and evidence. Artifact structure and integrity verification, lifecycle causality checks, algorithm oracles, statistical significance, and real-world calibration are distinct layers and cannot substitute for one another. Preserve the original evidence identity; do not mask differences through renaming, altering goldens, or mixing different decision/execution layers.
