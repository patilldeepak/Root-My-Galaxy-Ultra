package dev.busung.s25uroot

import java.io.File
import java.security.MessageDigest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class Ezk1BundleTest {
    private val assets = File("src/main/assets")

    @Test
    fun `profile is bound to the exact Canadian EZK1 firmware`() {
        assertEquals("SM-S928W", Ezk1Port.identity.model)
        assertEquals("e3q", Ezk1Port.identity.device)
        assertEquals("S928WVLU6EZK1", Ezk1Port.identity.incremental)
        assertEquals("6.1.162-android14-11-34343818-abS928USQU6EZK1", Ezk1Port.identity.kernelRelease)
        assertEquals("ezk1-s928w-kernelsu", Ezk1Catalog.profile.profileId)
        assertTrue(Ezk1Catalog.isPayload(Ezk1Catalog.profile))
        assertFalse(Ezk1Catalog.profile.requiresFreshP0Session)
        assertEquals("3.2.5", Ezk1Catalog.profile.kernelSuVersion)
    }

    @Test
    fun `all EZK1 bytes match the validated hashes`() {
        assertArtifact("ezk1/libtimer-ezk1-umhpipe", Ezk1Catalog.EXPLOIT_SIZE, Ezk1Catalog.EXPLOIT_SHA256)
        assertArtifact("ezk1/ksud-selected", Ezk1Catalog.KSUD_SIZE, Ezk1Catalog.KSUD_SHA256)
        assertArtifact("ezk1/uhexec", Ezk1Catalog.UHEXEC_SIZE, Ezk1Catalog.UHEXEC_SHA256)
        assertArtifact("ezk1/umh_action.sh", Ezk1Catalog.ACTION_SIZE, Ezk1Catalog.ACTION_SHA256)
    }

    @Test
    fun `late load keeps enabled module state and uses the validated manager package`() {
        val script = File(assets, "ezk1/umh_action.sh").readText()
        assertTrue(script.contains("late-load --allow-shell --package-name me.weishu.kernelsu"))
        assertFalse("--ephemeral must not be used with KernelSU 3.2.5", script.contains("--ephemeral"))
        assertTrue(script.contains("/data/adb/modules"))
        assertTrue(script.contains("/data/local/tmp/.ksud-stage"))
        assertFalse(script.contains("rm -rf /data/adb/modules"))
        assertTrue(script.contains("KERNELSU_LIVE"))
    }

    @Test
    fun `stage copies the profile's own artifacts`() {
        // The defect this pins: stage() copied the EZK1 exploit/ksud for every
        // profile, so an EZJB run staged the EZK1 exploit while its profile
        // declared the EZJB hash - and the offline-cache publish then refused
        // every EZJB run ("exploit failed verification again").
        val ezjb = File("src/main/java/dev/busung/s25uroot/Ezk1Catalog.kt").readText()
            .replace("\r\n", "\n")
        val stage = ezjb.substringAfter("fun stage(").substringBefore("\n    private fun copyArtifact")

        assertTrue("staging must copy the profile's declared exploit", stage.contains("target.exploit"))
        assertTrue("staging must copy the profile's declared ksud", stage.contains("target.kernelSu"))
        assertFalse(
            "staging must not hard-code the EZK1 exploit again",
            stage.contains("EXPLOIT_ASSET"),
        )
        assertFalse(
            "staging must not hard-code the EZK1 ksud again",
            stage.contains("KSUD_ASSET"),
        )
    }

    private fun assertArtifact(path: String, size: Long, sha256: String) {
        val bytes = File(assets, path).readBytes()
        assertEquals(size, bytes.size.toLong())
        assertEquals(sha256, MessageDigest.getInstance("SHA-256").digest(bytes).toHex())
    }
}
