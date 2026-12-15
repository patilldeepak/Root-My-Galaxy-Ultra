package dev.busung.s25uroot

import org.junit.Assert.assertEquals
import org.junit.Test

class LogLineColorTest {
    @Test fun majorMilestoneLinesAreGreen() {
        assertEquals(LogLineKind.Working, logLineKind("[+] KernelSU-Next loaded and the root shell answers"))
        assertEquals(LogLineKind.Working, logLineKind("module live"))
        assertEquals(LogLineKind.Working, logLineKind("success; exploit left parked (do not force-stop)"))
        assertEquals(LogLineKind.Working, logLineKind("Run finished: KernelSU-Next loaded"))
    }

    @Test fun progressLinesStayDefault() {
        assertEquals(LogLineKind.Default, logLineKind("[*] One-shot launch of the S24 UMH payload"))
        assertEquals(LogLineKind.Default, logLineKind("[!] The UMH process intentionally stays alive"))
        assertEquals(LogLineKind.Default, logLineKind("[*] Payload, uhexec, ksud 3.2.5 and late-load script verified/staged"))
        assertEquals(LogLineKind.Default, logLineKind("[+] Shizuku started and its binder answered"))
        assertEquals(LogLineKind.Default, logLineKind("[+] DirtyFrag daemon reported success (dfm0)"))
        assertEquals(LogLineKind.Default, logLineKind("[+] Set 6 partitions to read-only for this boot"))
        assertEquals(LogLineKind.Default, logLineKind("Run finished: root only, nothing loaded"))
    }

    @Test fun failedLinesAreRed() {
        assertEquals(LogLineKind.Failed, logLineKind("error: KernelSU module did not go live before the deadline"))
        assertEquals(LogLineKind.Failed, logLineKind("KernelSU (EZJB) did not confirm live within the run limit. Fully reboot before retrying."))
        assertEquals(LogLineKind.Failed, logLineKind("Run failed at Running kernel exploit"))
        assertEquals(LogLineKind.Failed, logLineKind("error: another run is already in progress"))
    }

    @Test fun ordinaryOutputStaysDefault() {
        assertEquals(LogLineKind.Default, logLineKind("shell context ok (uid=2000)"))
        assertEquals(LogLineKind.Default, logLineKind("staged uhexec=123 action=456 ksud=789"))
        assertEquals(LogLineKind.Default, logLineKind("[  123.456] some kernel trace line with live data"))
        assertEquals(LogLineKind.Default, logLineKind(""))
    }

    @Test fun failureWordingWinsOverSuccessWording() {
        assertEquals(LogLineKind.Failed, logLineKind("[+] loaded and the root shell answers, then failed to verify"))
    }
}
