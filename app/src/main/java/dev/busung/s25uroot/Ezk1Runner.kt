package dev.busung.s25uroot

import android.content.Context
import android.os.SystemClock
import java.io.File
import java.io.InputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive

/** Runs the validated EZK1 UMH payload and leaves its kernel work holder parked for this boot. */
internal class Ezk1Runner(
    private val context: Context,
    private val ceilings: RunCeilings,
    private val log: (String) -> Unit,
    private val stage: (RunStage) -> Unit,
    private val checkStop: () -> Unit,
    private val onClaim: () -> Unit,
) {
    companion object {
        private const val REMOTE_PAYLOAD = "/data/local/tmp/rmgnext-ezk1-umhpipe"
        private val REMOTE_WORK_DIR = "${StagedResidue.DIRECTORY}/w"
        private val REMOTE_HELPER = "$REMOTE_WORK_DIR/uhexec"
        private val REMOTE_KSUD = "$REMOTE_WORK_DIR/rmgnext-ezk1-ksud"
        private val REMOTE_ACTION = "$REMOTE_WORK_DIR/umh_action.sh"
        private val REMOTE_LOG = "$REMOTE_WORK_DIR/umh-kdp.log"
        private const val ROOT_MARKER = "KERNELSU_LIVE"
    }

    private data class ShellRead(val code: Int, val output: String)

    suspend fun execute(payloads: VerifiedPayloads): String {
        currentCoroutineContext().ensureActive()
        checkStop()
        check(Ezk1Port.matches(DeviceSnapshot.current())) {
            Ezk1Port.identityRefusal(DeviceSnapshot.current())
                ?: "Le S24 courant ne correspond plus au profil EZK1."
        }
        check(!RootStatusProbe.isActive()) {
            "KernelSU/root est déjà actif. Redémarre complètement le S24 avant une nouvelle tentative."
        }
        claimBoot()
        stage(RunStage.Exploit)
        stageFiles(payloads)
        log("[*] Lancement unique du payload UMH EZK1; le processus restera parqué jusqu'au redémarrage")

        val process = ShizukuController.exec(
            arrayOf(REMOTE_PAYLOAD, "umhpipe"),
            arrayOf(
                "HOME=/data/local/tmp",
                "TMPDIR=/data/local/tmp",
                "PATH=/system/bin:/system/xbin:/sbin:/vendor/bin",
            ),
            "/data/local/tmp",
        )
        val output = StringBuilder()
        var pending = StringBuilder()
        var started = false
        val startedAt = SystemClock.elapsedRealtime()
        var lastProbeAt = 0L
        while (true) {
            currentCoroutineContext().ensureActive()
            checkStop()
            val read = drain(process.inputStream, output, pending)
            if (read) started = started || output.contains("UMHPIPE_STARTED")
            if (!started && output.contains("UMHPIPE_MISSING")) {
                error("Le payload EZK1 n'a pas pu démarrer l'UMH. Redémarre avant toute nouvelle tentative.")
            }
            if (started && SystemClock.elapsedRealtime() - lastProbeAt >= 1000L) {
                lastProbeAt = SystemClock.elapsedRealtime()
                val live = shell(
                    "grep -q '^kernelsu ' /proc/modules && echo $ROOT_MARKER; " +
                        "su -c 'id' 2>/dev/null || true",
                )
                if (live.output.contains(ROOT_MARKER) && live.output.contains("uid=0")) {
                    if (pending.isNotEmpty()) log(pending.toString().trimEnd())
                    log("[+] KernelSU 3.2.5 est chargé et le shell root répond")
                    log("[!] Le processus UMH reste volontairement actif; un redémarrage nettoie cet état")
                    stage(RunStage.Verify)
                    return (output.toString() + "\n" + live.output).trim()
                }
            }
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            check(elapsed < ceilings.totalMillis) {
                "Le payload EZK1 n'a pas confirmé KernelSU dans la limite de ${ceilings.totalMillis / 60_000L} min. Redémarre avant de réessayer."
            }
            // A parked process is expected after UMHPIPE_STARTED. Do not destroy it: its reclaimed
            // work page is the lifetime of the temporary root on this boot.
            delay(250L)
        }
    }

    private fun stageFiles(payloads: VerifiedPayloads) {
        val prepared = ShizukuController.shell("mkdir -p $REMOTE_WORK_DIR && rm -f $REMOTE_LOG $REMOTE_WORK_DIR/umh-action.log $REMOTE_WORK_DIR/umh-uid")
        check(prepared.exitCode == 0) { "Impossible de préparer le répertoire de travail EZK1: ${prepared.output}" }
        stageFile(payloads.exploit, REMOTE_PAYLOAD, "755")
        stageFile(payloads.kernelSu, REMOTE_KSUD, "755")
        context.assets.open(Ezk1Catalog.UHEXEC_ASSET).use { input ->
            ShizukuController.writeFile(REMOTE_HELPER, "755", input)
        }
        context.assets.open(Ezk1Catalog.ACTION_ASSET).use { input ->
            ShizukuController.writeFile(REMOTE_ACTION, "755", input)
        }
        log("[*] Payload, uhexec, ksud 3.2.5 et script de late-load vérifiés/stagés")
    }

    private fun stageFile(source: File, remote: String, mode: String) {
        source.inputStream().use { input -> ShizukuController.writeFile(remote, mode, input) }
    }

    private fun claimBoot() {
        if (Ezk1BootGuard.isClaimed(context)) {
            onClaim()
            error("Ce démarrage a déjà reçu une tentative EZK1. Redémarre complètement avant de réessayer.")
        }
        val boot = shell("cat /proc/sys/kernel/random/boot_id")
        val count = Ezk1BootGuard.currentCount(context)
            ?: error("Impossible de lire le compteur de démarrage Android.")
        check(boot.code == 0 && boot.output.trim().isNotEmpty()) {
            "Impossible de lire l'identité du démarrage; tentative refusée."
        }
        val bootId = boot.output.trim()
        val marker = "/data/local/tmp/rmgnext-ezk1-boot.claim"
        val command = """
            set -eu
            old=${'$'}(cat ${shellQuote(marker)} 2>/dev/null || true)
            if [ -n "${'$'}old" ] && [ "${'$'}old" != ${shellQuote(bootId)} ]; then rm -f ${shellQuote(marker)}; fi
            set -C
            printf '%s\n' ${shellQuote(bootId)} > ${shellQuote(marker)}
        """.trimIndent()
        val claimed = shell(command)
        check(claimed.code == 0) {
            "Le démarrage EZK1 est déjà réservé ou ne peut pas être réservé. Redémarre avant de réessayer."
        }
        Ezk1BootGuard.remember(context, count)
        onClaim()
        log("[*] Démarrage EZK1 réservé: une seule tentative autorisée")
    }

    private fun shell(command: String): ShellRead {
        val result = ShizukuController.shell(command)
        return ShellRead(result.exitCode, result.output)
    }

    private fun drain(input: InputStream, output: StringBuilder, pending: StringBuilder): Boolean {
        var changed = false
        val buffer = ByteArray(8192)
        while (input.available() > 0) {
            val count = input.read(buffer, 0, minOf(buffer.size, input.available()))
            if (count <= 0) break
            changed = true
            val text = buffer.copyOf(count).toString(Charsets.UTF_8)
            output.append(text)
            pending.append(text)
            while (true) {
                val newline = pending.indexOf("\n")
                if (newline < 0) break
                log(pending.substring(0, newline).trimEnd('\r'))
                pending.delete(0, newline + 1)
            }
            if (pending.length > 8192) {
                log(pending.toString())
                pending.setLength(0)
            }
        }
        return changed
    }

    private fun shellQuote(value: String): String = "'${value.replace("'", "'\\''")}'"
}
