package dev.busung.s25uroot

import android.content.Context
import android.provider.Settings
import java.io.File

/** One EZK1 attempt per kernel boot; a reboot is the only safe retry. */
internal object Ezk1BootGuard {
    private fun receipt(context: Context) = File(context.filesDir, "ezk1-boot-attempt")

    fun currentCount(context: Context): String? = runCatching {
        Settings.Global.getString(context.contentResolver, Settings.Global.BOOT_COUNT)
            ?.takeIf { it.toIntOrNull()?.let { count -> count >= 0 } == true }
    }.getOrNull()

    fun isClaimed(context: Context): Boolean {
        val file = receipt(context)
        if (!file.exists()) return false
        val saved = runCatching { file.readText().trim() }.getOrNull() ?: return true
        if (saved.toIntOrNull()?.let { it >= 0 } != true) return true
        val current = currentCount(context)
        return current == null || current == saved
    }

    fun remember(context: Context, count: String) {
        val temporary = File.createTempFile("ezk1-attempt-", ".tmp", context.filesDir)
        try {
            temporary.outputStream().use { output ->
                output.write(count.toByteArray(Charsets.UTF_8))
                output.fd.sync()
            }
            check(temporary.renameTo(receipt(context))) {
                "Impossible d'enregistrer la garde EZK1 du démarrage."
            }
        } finally {
            temporary.delete()
        }
    }
}
