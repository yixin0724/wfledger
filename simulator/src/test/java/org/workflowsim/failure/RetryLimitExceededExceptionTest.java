package org.workflowsim.failure;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class RetryLimitExceededExceptionTest {

    @Test
    void exposesEveryBudgetCoordinateItWasRaisedWith() {
        RetryLimitExceededException exception = new RetryLimitExceededException(17, 3, 4, 3, 2026L);
        assertEquals(17, exception.getFailedJobId());
        assertEquals(3, exception.getCreatedRetryJobs());
        assertEquals(4, exception.getRequestedRetryJobs());
        assertEquals(3, exception.getMaxTotalRetryJobs());
        assertEquals(2026L, exception.getRootSeed());
        assertTrue(exception.getMessage().contains("failed Job 17"));
    }
}
