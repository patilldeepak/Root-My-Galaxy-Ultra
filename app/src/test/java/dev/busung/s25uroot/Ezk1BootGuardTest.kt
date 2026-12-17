package dev.busung.s25uroot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class Ezk1BootGuardTest {

    @Test fun legacyReceiptCountsAsOneCompletedAttempt() {
        assertEquals("42" to 1, Ezk1BootGuard.parseReceipt("42"))
        assertEquals(2, Ezk1BootGuard.nextAttempt("42", "42"))
        assertEquals(3, Ezk1BootGuard.nextAttempt("42", "42:2"))
    }

    @Test fun threeAttemptsAreAllowedThenExhausted() {
        assertEquals(1, Ezk1BootGuard.nextAttempt("42", null))
        assertEquals(1, Ezk1BootGuard.nextAttempt("42", ""))
        assertEquals(1, Ezk1BootGuard.nextAttempt("42", "41:3"))
        assertNull(Ezk1BootGuard.nextAttempt("42", "42:3"))
        assertNull(Ezk1BootGuard.nextAttempt("42", "42:9"))
    }

    @Test fun malformedReceiptsRefuseAnotherAttempt() {
        assertNull(Ezk1BootGuard.parseReceipt("boot"))
        assertNull(Ezk1BootGuard.parseReceipt("-1"))
        assertNull(Ezk1BootGuard.parseReceipt("42:0"))
        assertNull(Ezk1BootGuard.parseReceipt("42:x"))
        assertNull(Ezk1BootGuard.parseReceipt("42:1:1"))
        assertNull(Ezk1BootGuard.parseReceipt("042"))
        assertNull(Ezk1BootGuard.nextAttempt("42", "garbage"))
    }
}
