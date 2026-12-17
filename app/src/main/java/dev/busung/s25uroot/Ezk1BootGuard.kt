package dev.busung.s25uroot

import android.content.Context
import android.provider.Settings
import java.io.File
import java.io.RandomAccessFile

/** Up to [MAX_ATTEMPTS] EZK1 attempts per kernel boot; a reboot resets the count. */
internal object Ezk1BootGuard {
    const val MAX_ATTEMPTS = 3

    private val monitor = Any()

    private fun receipt(context: Context) = File(context.filesDir, "ezk1-boot-attempt")

    fun currentCount(context: Context): String? = runCatching {
        Settings.Global.getString(context.contentResolver, Settings.Global.BOOT_COUNT)
            ?.takeIf { it.toIntOrNull()?.let { count -> count >= 0 } == true }
    }.getOrNull()

    sealed interface ClaimResult {
        data class Claimed(val attempt: Int) : ClaimResult
        data object Exhausted : ClaimResult
        data object Refused : ClaimResult
    }

    /**
     * Parses a receipt written as `bootCount` (legacy: one completed attempt) or
     * `bootCount:attempts`. Returns the boot count and completed attempts, or null
     * when the text is not a well-formed receipt.
     */
    internal fun parseReceipt(text: String?): Pair<String, Int>? {
        val trimmed = text?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val parts = trimmed.split(":")
        if (parts.size > 2) return null
        val count = parts[0].toIntOrNull()?.takeIf { it >= 0 }?.toString() ?: return null
        if (parts[0] != count) return null
        val attempts = if (parts.size == 2) {
            parts[1].toIntOrNull()?.takeIf { it >= 1 } ?: return null
        } else {
            1
        }
        return count to attempts
    }

    /**
     * The next attempt number to claim for [currentCount], or null when the saved
     * receipt is malformed or [MAX_ATTEMPTS] attempts are already spent on this boot.
     * A receipt from another boot (or none) starts the count again at 1.
     */
    internal fun nextAttempt(currentCount: String, savedText: String?): Int? {
        if (savedText.isNullOrBlank()) return 1
        val (savedCount, attempts) = parseReceipt(savedText) ?: return null
        if (savedCount != currentCount) return 1
        return (attempts + 1).takeIf { it <= MAX_ATTEMPTS }
    }

    fun isClaimed(context: Context): Boolean = synchronized(monitor) {
        val file = receipt(context)
        if (!file.exists()) return@synchronized false
        val parsed = runCatching {
            RandomAccessFile(file, "r").use { record ->
                record.channel.lock().use {
                    val bytes = ByteArray(record.length().toInt())
                    record.readFully(bytes)
                    bytes.toString(Charsets.US_ASCII)
                }
            }
        }.getOrNull()?.let { parseReceipt(it) } ?: return@synchronized true
        val current = currentCount(context) ?: return@synchronized true
        parsed.first == current && parsed.second >= MAX_ATTEMPTS
    }

    /**
     * Atomically claims the next attempt for [count] while holding the receipt lock
     * across [remote], which makes the matching remote marker claim. The local
     * increment is committed only when [remote] accepts, so a refused remote claim
     * does not spend an attempt, and concurrent processes cannot both pass.
     */
    fun claim(context: Context, count: String, remote: (Int) -> Boolean): ClaimResult =
        synchronized(monitor) {
            val file = receipt(context)
            val existed = file.exists()
            RandomAccessFile(file, "rw").use { record ->
                record.channel.lock().use {
                    if (record.length() > 128) return@synchronized ClaimResult.Refused
                    val bytes = ByteArray(record.length().toInt())
                    record.readFully(bytes)
                    val saved = bytes.toString(Charsets.US_ASCII)
                    if (existed && saved.isBlank()) return@synchronized ClaimResult.Refused
                    val next = nextAttempt(count, saved)
                        ?: return@synchronized if (parseReceipt(saved) == null) {
                            ClaimResult.Refused
                        } else {
                            ClaimResult.Exhausted
                        }
                    if (!remote(next)) return@synchronized ClaimResult.Refused
                    val text = "$count:$next"
                    record.seek(0)
                    record.write(text.toByteArray(Charsets.US_ASCII))
                    record.setLength(text.length.toLong())
                    record.fd.sync()
                    ClaimResult.Claimed(next)
                }
            }
        }
}
