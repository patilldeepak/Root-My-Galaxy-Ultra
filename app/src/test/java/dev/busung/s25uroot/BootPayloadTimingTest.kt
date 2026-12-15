package dev.busung.s25uroot

import org.junit.Assert.*
import org.junit.Test

class BootPayloadTimingTest {
    // No DirtyFrag payloads remain, so the settle the boot run uses is the
    // configured one regardless of which payload was attempted or cached.
    @Test fun configuredSecondsPassThroughForEveryPayload() {
        for (seconds in BootSettle.allowedSeconds) {
            assertEquals(seconds, bootPayloadSettleSeconds(seconds, false, null, null))
            assertEquals(seconds, bootPayloadSettleSeconds(seconds, true, null, null))
        }
    }

    @Test fun automaticSecondsStillNormalize() {
        assertEquals(120, BootSettle.automaticSeconds(119, false))
        assertEquals(0, BootSettle.automaticSeconds(600, true))
    }
}
