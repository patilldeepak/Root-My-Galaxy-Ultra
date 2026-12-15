package dev.busung.s25uroot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LogHighlightTest {
    private fun span(message: String): String? =
        logHighlight(message)?.let { message.substring(it.start, it.end) }

    @Test
    fun `the leading method phrase is the span, colon included`() {
        assertEquals("Root shell:", span("Root shell: Shizuku route unavailable"))
        assertEquals("SusFS activation:", span("SusFS activation: root check exit=0"))
        assertEquals("SusFS activation finished:", span("SusFS activation finished: state=Active"))
        assertEquals("Staging:", span("Staging: tried to remove 1 staged file(s)"))
        assertEquals("Run finished:", span("Run finished: FinaSU loaded"))
    }

    @Test
    fun `a leading module name without a colon is the span`() {
        assertEquals("loader", span("loader exit=0 out=susfs_insmod: image ..."))
        assertEquals("KernelSU", span("KernelSU-Next loaded"))
        assertEquals("SusFS installed-app selection", span("SusFS installed-app selection applied (7 packages)"))
        assertEquals("enabled_features", span("enabled_features CONFIG_KSU_SUSFS_ENABLED"))
    }

    @Test
    fun `names in the middle of the text are not highlighted`() {
        // The leading phrase is already claimed; the module named after it
        // stays plain, as does every later mention.
        assertEquals("Root shell:", span("Root shell: Shizuku direct id exit=0"))
        assertNull(span("foo SusFS bar"))
        assertNull(span("tried to remove susfs_guard_lkm files"))
        assertNull(span("shell context ok (uid=2000)"))
    }

    @Test
    fun `outcome words alone are not highlighted`() {
        // Bold is reserved for the leading method/module/feature; loaded,
        // applied, refused and friends mid-line keep the base colour.
        assertNull(span("selection applied (7 packages)"))
        assertNull(span("the shell refused some"))
        assertNull(span(""))
    }

    @Test
    fun `a run-log bracket before the name is skipped, not spanned`() {
        assertEquals("KernelSU", span("[+] KernelSU-Next loaded and the root shell answers"))
        assertNull(span("[*] Secure settings permission is already granted"))
    }
}
