package org.cloudbus.cloudsim.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.workflowsim.utils.SimulationConfig;
import org.workflowsim.utils.SimulationSession;

class CloudSimKernelReferenceTest {

    @Test
    void everyQueuedSameTimeEventCanBeRemoved() {
        FutureQueue queue = new FutureQueue();
        SimEvent first = new SimEvent(SimEvent.SEND, 5.0, 0, 1, 1, null);
        SimEvent second = new SimEvent(SimEvent.SEND, 5.0, 0, 1, 2, null);
        SimEvent third = new SimEvent(SimEvent.SEND, 5.0, 0, 1, 3, null);
        queue.addEvent(first);
        queue.addEvent(second);
        queue.addEvent(third);

        assertTrue(queue.remove(first));
        assertTrue(queue.remove(third));
        assertTrue(queue.remove(second));
        assertEquals(0, queue.size());
    }

    @Test
    void sameTimeEventsUseInsertionSerialAndShortSendsRemainQueued() throws Exception {
        FutureQueue queue = new FutureQueue();
        SimEvent later = new SimEvent(SimEvent.SEND, 2.0, 0, 1, 20, null);
        SimEvent earlier = new SimEvent(SimEvent.SEND, 1.0, 0, 1, 10, null);
        SimEvent sameTime = new SimEvent(SimEvent.SEND, 2.0, 0, 1, 30, null);
        queue.addEvent(later);
        queue.addEvent(earlier);
        queue.addEvent(sameTime);
        List<Integer> tags = new ArrayList<Integer>();
        Iterator<SimEvent> iterator = queue.iterator();
        while (iterator.hasNext()) {
            tags.add(Integer.valueOf(iterator.next().getTag()));
        }
        assertEquals(Arrays.asList(10, 20, 30), tags);

        try (SimulationSession session = SimulationSession.open(
                SimulationConfig.builder("kernel-reference.dax", 1).build())) {
            session.initializeCloudSim(1, null, false);
            CloudSim.send(0, 1, 0.01, 42, null);
            SimEvent sent = CloudSim.future.iterator().next();
            assertEquals(0.01, sent.eventTime(), 0.0);
            assertEquals(42, sent.getTag());
        }
    }
}
