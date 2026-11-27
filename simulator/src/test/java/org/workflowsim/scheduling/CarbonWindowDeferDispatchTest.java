package org.workflowsim.scheduling;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.cloudbus.cloudsim.Cloudlet;
import org.cloudbus.cloudsim.CloudletSchedulerTimeShared;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.workflowsim.CondorVM;
import org.workflowsim.Job;
import org.workflowsim.WorkflowSimTags;
import org.workflowsim.utils.Parameters;

class CarbonWindowDeferDispatchTest {

    @AfterEach
    void clearWindows() {
        Parameters.setCarbonWindows(null);
    }

    @Test
    void dispatchIsStrictFcfsInArrivalOrder() {
        Parameters.setCarbonWindows(null);
        Job head = job(10, 2);
        Job behind = job(11, 1);
        CondorVM busy = vm(9, 2);
        busy.setState(WorkflowSimTags.VM_STATUS_BUSY);
        CarbonWindowDeferSchedulingAlgorithm scheduler = new CarbonWindowDeferSchedulingAlgorithm();
        scheduler.setCloudletList(Arrays.<Cloudlet>asList(head, behind));
        scheduler.setVmList(Arrays.asList(vm(2, 1), busy));

        scheduler.run();

        assertEquals(Collections.<Cloudlet>emptyList(), scheduler.getScheduledList());
    }

    @Test
    void dispatchKeepsTheReadyQueueOrderRatherThanJobIds() {
        Parameters.setCarbonWindows(null);
        Job later = job(20, 1);
        Job earlierId = job(5, 1);
        CarbonWindowDeferSchedulingAlgorithm scheduler = new CarbonWindowDeferSchedulingAlgorithm();
        scheduler.setCloudletList(Arrays.<Cloudlet>asList(later, earlierId));
        scheduler.setVmList(Arrays.asList(vm(1, 1)));

        scheduler.run();

        List<Cloudlet> scheduled = scheduler.getScheduledList();
        assertEquals(Collections.<Cloudlet>singletonList(later), scheduled);
    }

    private static Job job(int id, int pes) {
        Job job = new Job(id, 1000);
        job.setNumberOfPes(pes);
        return job;
    }

    private static CondorVM vm(int id, int pes) {
        return new CondorVM(id, 0, 1000.0, pes, 512, 1000, 10_000, "Xen", new CloudletSchedulerTimeShared());
    }
}
