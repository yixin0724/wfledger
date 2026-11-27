package org.workflowsim.planning.naco;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

public final class NacoTask {
    private final int taskId;
    private final double inputMegabytes;
    private final double outputMegabytes;
    private final Map<Integer, Double> computeSecondsByVm;
    private final List<Integer> parentTaskIds;
    private final Map<Integer, Double> edgeMegabytesByChild;

    public NacoTask(
            int taskId,
            double inputMegabytes,
            double outputMegabytes,
            Map<Integer, Double> computeSecondsByVm,
            List<Integer> parentTaskIds,
            Map<Integer, Double> edgeMegabytesByChild) {
        if (taskId < 0
                || inputMegabytes < 0
                || outputMegabytes < 0
                || !Double.isFinite(inputMegabytes)
                || !Double.isFinite(outputMegabytes)) {
            throw new IllegalArgumentException("Invalid NACO task input/output identity");
        }
        if (computeSecondsByVm == null
                || computeSecondsByVm.isEmpty()
                || parentTaskIds == null
                || edgeMegabytesByChild == null) {
            throw new IllegalArgumentException("NACO task requires compute, parent, and edge declarations");
        }
        for (Map.Entry<Integer, Double> entry : computeSecondsByVm.entrySet()) {
            if (!(entry.getValue() > 0.0) || !Double.isFinite(entry.getValue())) {
                throw new IllegalArgumentException("NACO compute times must be positive and finite");
            }
        }
        this.taskId = taskId;
        this.inputMegabytes = inputMegabytes;
        this.outputMegabytes = outputMegabytes;
        this.computeSecondsByVm = Collections.unmodifiableMap(computeSecondsByVm);
        this.parentTaskIds = Collections.unmodifiableList(new ArrayList<Integer>(parentTaskIds));
        this.edgeMegabytesByChild = Collections.unmodifiableMap(edgeMegabytesByChild);
    }

    public int getTaskId() {
        return taskId;
    }

    public double getInputMegabytes() {
        return inputMegabytes;
    }

    public double getOutputMegabytes() {
        return outputMegabytes;
    }

    public Map<Integer, Double> getComputeSecondsByVm() {
        return computeSecondsByVm;
    }

    public List<Integer> getParentTaskIds() {
        return parentTaskIds;
    }

    public Map<Integer, Double> getEdgeMegabytesByChild() {
        return edgeMegabytesByChild;
    }
}
