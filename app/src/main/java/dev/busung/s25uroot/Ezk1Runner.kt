package dev.busung.s25uroot

import android.content.ComponentName
import android.content.Context
import android.content.ServiceConnection
import android.os.IBinder
import android.os.SystemClock
import java.io.File
import java.io.InputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.jvm.internal.Ref
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import rikka.shizuku.Shizuku

/**
 * Runs the validated S24 UMH payload (CVE-2026-98260) and leaves its
 * kernel work holder parked for this boot.
 *
 * EZK1 (SM-S928W) runs through a shell process; EZJB (SM-S928B) runs
 * through the [EzjbRootService] Shizuku user service, which stages the
 * flavour ksud itself. Either way the exploit process must stay alive:
 * its parked work page is the lifetime of the temporary root.
 */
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
        private val REMOTE_WORK_DIR = EzjbRootService.WORK_DIR
        private val REMOTE_HELPER = "$REMOTE_WORK_DIR/uhexec"
        private val REMOTE_KSUD = "$REMOTE_WORK_DIR/rmgnext-ezk1-ksud"
        private val REMOTE_ACTION = "$REMOTE_WORK_DIR/umh_action.sh"
        private val REMOTE_LOG = "$REMOTE_WORK_DIR/umh-kdp.log"
        private const val ROOT_MARKER = "KERNELSU_LIVE"
        private const val LIVE_PROBE =
            "grep -q '^kernelsu ' /proc/modules && echo $ROOT_MARKER; su -c 'id' 2>/dev/null || true"
    }

    private data class ShellRead(val code: Int, val output: String)

    suspend fun execute(payloads: VerifiedPayloads): String {
        currentCoroutineContext().ensureActive()
        checkStop()
        check(Ezk1Port.matches(DeviceSnapshot.current())) {
            Ezk1Port.identityRefusal(DeviceSnapshot.current())
                ?: "The current S24 no longer matches the S24 profile."
        }
        check(!RootStatusProbe.isActive()) {
            "KernelSU/root is already active. Fully reboot the S24 before another attempt."
        }
        claimBoot()
        stage(RunStage.Exploit)
        if (Ezk1Catalog.isEzjbPayload(payloads.profile)) {
            log("[*] One-shot launch of the S24 UMH payload; the process stays parked until reboot")
            return executeViaUserService(payloads)
        }
        stageFiles(payloads)
        log("[*] One-shot launch of the S24 UMH payload; the process stays parked until reboot")

        val process = ShizukuController.exec(
            arrayOf(REMOTE_PAYLOAD, "umhpipe"),
            arrayOf(
                "HOME=/data/local/tmp",
                "TMPDIR=/data/local/tmp",
                "PATH=/system/bin:/system/xbin:/sbin:/vendor/bin",
            ),
            if (Ezk1Catalog.isEzjbPayload(payloads.profile)) REMOTE_WORK_DIR else "/data/local/tmp",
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
                error("The S24 payload could not start UMH. Reboot before any new attempt.")
            }
            if (started && SystemClock.elapsedRealtime() - lastProbeAt >= 1000L) {
                lastProbeAt = SystemClock.elapsedRealtime()
                val live = shell(LIVE_PROBE)
                if (liveConfirmed(live)) {
                    if (pending.isNotEmpty()) log(pending.toString().trimEnd())
                    removeKsudLogcatBind()
                    removeStagedPayloadFiles()
                    log("[+] KernelSU 3.2.5 loaded and the root shell answers")
                    log("[!] The UMH process intentionally stays alive; a reboot cleans up this state")
                    stage(RunStage.Verify)
                    return (output.toString() + "\n" + live.output).trim()
                }
            }
            val elapsed = SystemClock.elapsedRealtime() - startedAt
            check(elapsed < ceilings.totalMillis) {
                "The S24 payload did not confirm KernelSU within ${ceilings.totalMillis / 60_000L} min. Reboot before retrying."
            }
            delay(250L)
        }
    }

    suspend fun executeViaUserService(payloads: VerifiedPayloads): String {
        val args = Shizuku.UserServiceArgs(ComponentName(context, EzjbRootService::class.java.name))
            .daemon(false)
            .processNameSuffix("ezjbroot")
            .debuggable(false)
            .version(2)
        val connectLatch = CountDownLatch(1)
        val completeLatch = CountDownLatch(1)
        val output = StringBuilder()
        val serviceRef = Ref.ObjectRef<IEzjbRootService?>()
        val completeRc = Ref.IntRef().apply { element = 1 }
        val completeLoaded = Ref.BooleanRef()
        val conn = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                serviceRef.element = IEzjbRootService.Stub.asInterface(binder)
                connectLatch.countDown()
            }

            override fun onServiceDisconnected(name: ComponentName?) {
                connectLatch.countDown()
            }
        }
        try {
            Shizuku.bindUserService(args, conn)
            if (!connectLatch.await(20, TimeUnit.SECONDS)) {
                error("EZJB root service did not connect.")
            }
            val svc = serviceRef.element ?: error("EZJB root service unavailable.")
            if (!svc.isReady()) {
                error("EZJB root service is not running as shell.")
            }
            val callback = object : IEzjbRootCallback.Stub() {
                override fun onLog(line: String?) {
                    if (line == null) return
                    synchronized(output) { output.append(line).append('\n') }
                    log(line)
                }

                override fun onComplete(exitCode: Int, ksuLoaded: Boolean) {
                    completeRc.element = exitCode
                    completeLoaded.element = ksuLoaded
                    completeLatch.countDown()
                }
            }
            svc.runExploit(
                payloads.profile.exploit.url.removePrefix("asset://"),
                payloads.profile.kernelSu.url.removePrefix("asset://"),
                payloads.profile.flavor.managerPackage,
                callback,
            )
            val startedAt = SystemClock.elapsedRealtime()
            while (true) {
                currentCoroutineContext().ensureActive()
                checkStop()
                if (completeLatch.await(250, TimeUnit.MILLISECONDS)) break
                check(SystemClock.elapsedRealtime() - startedAt < ceilings.totalMillis) {
                    "KernelSU (EZJB) did not confirm live within the run limit. Fully reboot before retrying."
                }
            }
            var live = shell(LIVE_PROBE)
            var liveAttempts = 0
            while (!(completeLoaded.element && liveConfirmed(live))) {
                if (liveAttempts >= 10) break
                liveAttempts++
                delay(1000L)
                live = shell(LIVE_PROBE)
            }
            val liveOk = completeLoaded.element && liveConfirmed(live)
            if (!liveOk) {
                error("${payloads.profile.flavor.label} (EZJB) did not confirm live (service rc=${completeRc.element}). Fully reboot before retrying.")
            }
            removeKsudLogcatBind()
            removeStagedPayloadFiles()
            log("[+] ${payloads.profile.flavor.label} loaded and the root shell answers")
            log("[!] The UMH process intentionally stays alive; a reboot cleans up this state")
            stage(RunStage.Verify)
            return (output.toString() + "\n" + live.output).trim()
        } finally {
            runCatching { Shizuku.unbindUserService(args, conn, true) }
        }
    }

    private fun stageFiles(payloads: VerifiedPayloads) {
        val prepared = ShizukuController.shell("mkdir -p $REMOTE_WORK_DIR && rm -f $REMOTE_LOG $REMOTE_WORK_DIR/umh-action.log $REMOTE_WORK_DIR/umh-uid")
        check(prepared.exitCode == 0) { "Could not prepare the S24 work directory: ${prepared.output}" }
        stageFile(payloads.exploit, REMOTE_PAYLOAD, "755")
        stageFile(payloads.kernelSu, REMOTE_KSUD, "755")
        context.assets.open(Ezk1Catalog.UHEXEC_ASSET).use { input ->
            ShizukuController.writeFile(REMOTE_HELPER, "755", input)
        }
        context.assets.open(Ezk1Catalog.ACTION_ASSET).use { input ->
            ShizukuController.writeFile(REMOTE_ACTION, "755", input)
        }
        log("[*] Payload, uhexec, ksud 3.2.5 and late-load script verified/staged")
    }

    private fun stageFile(source: File, remote: String, mode: String) {
        source.inputStream().use { input -> ShizukuController.writeFile(remote, mode, input) }
    }

    private fun claimBoot() {
        val boot = shell("cat /proc/sys/kernel/random/boot_id")
        val count = Ezk1BootGuard.currentCount(context)
            ?: error("Could not read the Android boot counter.")
        check(boot.code == 0 && boot.output.trim().isNotEmpty()) {
            "Could not read the boot identity; attempt refused."
        }
        val bootId = boot.output.trim()
        val marker = "/data/local/tmp/rmgnext-ezk1-boot.claim"
        val result = Ezk1BootGuard.claim(context, count) { attempt ->
            remoteBootClaim(marker, bootId, attempt)
        }
        when (result) {
            is Ezk1BootGuard.ClaimResult.Claimed -> {
                onClaim()
                log("[*] S24 boot claimed: attempt ${result.attempt} of ${Ezk1BootGuard.MAX_ATTEMPTS}")
            }
            Ezk1BootGuard.ClaimResult.Exhausted -> {
                onClaim()
                error("This boot already had ${Ezk1BootGuard.MAX_ATTEMPTS} S24 attempts. Fully reboot before retrying.")
            }
            Ezk1BootGuard.ClaimResult.Refused -> {
                onClaim()
                error("The S24 boot is already claimed or cannot be claimed. Reboot before retrying.")
            }
        }
    }

    /**
     * Claims [attempt] for this kernel boot in the shared /data/local/tmp marker,
     * serialized with a mkdir lock so concurrent processes cannot both take the
     * same attempt. A marker from another boot is overwritten; a marker already
     * at or past [attempt] refuses. A lock left by a dead claimant is broken
     * after its waiters have already waited ~5s, since the update itself is
     * a single small write.
     */
    private fun remoteBootClaim(marker: String, bootId: String, attempt: Int): Boolean {
        val lockdir = "$marker.lock"
        val command = """
            set -u
            marker=${shellQuote(marker)}
            lockdir=${shellQuote(lockdir)}
            i=0
            while ! mkdir "${'$'}lockdir" 2>/dev/null; do
              i=${'$'}((i+1))
              if [ "${'$'}i" -ge 50 ]; then rm -rf "${'$'}lockdir"; mkdir "${'$'}lockdir" || exit 1; break; fi
              sleep 0.1
            done
            old=${'$'}(cat "${'$'}marker" 2>/dev/null || true)
            oldboot=${'$'}(printf '%s' "${'$'}old" | cut -d: -f1)
            oldatt=${'$'}(printf '%s' "${'$'}old" | cut -d: -f2)
            case "${'$'}oldatt" in ''|*[!0-9]*) oldatt=0 ;; esac
            if [ -z "${'$'}oldboot" ] || [ "${'$'}oldboot" != ${shellQuote(bootId)} ] || [ "${'$'}oldatt" -lt $attempt ]; then
              printf '%s:%s\n' ${shellQuote(bootId)} $attempt > "${'$'}marker"
              rc=0
            else
              rc=1
            fi
            rmdir "${'$'}lockdir" 2>/dev/null || true
            exit "${'$'}rc"
        """.trimIndent()
        return shell(command).code == 0
    }

    /**
     * Whether a live probe confirms the load. The probe's `su -c id` runs
     * as the shell user, which on EZJB temp-root has no su grant
     * (`/system/bin/su` exec fails) even when the module is loaded and
     * this app's own saved grant answers fine - requiring `uid=0` from
     * the shell context reported successful runs as failures. The
     * module listing is the exploit's own proof; the root answer may
     * come from either context.
     */
    private fun liveConfirmed(live: ShellRead): Boolean {
        if (!live.output.contains(ROOT_MARKER)) return false
        if (live.output.contains("uid=0")) return true
        return SuShell.isRoot()
    }

    private fun shell(command: String): ShellRead {
        val result = ShizukuController.shell(command)
        return ShellRead(result.exitCode, result.output)
    }

    private fun removeKsudLogcatBind() {
        runCatching { shell("su -c 'umount /system/bin/logcat' 2>/dev/null || true") }
            .onSuccess { log("[*] Removed the ksud logcat bind mount (best effort)") }
    }

    private fun removeStagedPayloadFiles() {
        val files = listOf(
            REMOTE_PAYLOAD,
            REMOTE_HELPER,
            REMOTE_KSUD,
            REMOTE_ACTION,
            "$REMOTE_WORK_DIR/libtimer-umhpipe",
            EzjbRootService.KSUD_PATH,
            "/data/local/tmp/.ksud-stage",
        )
        runCatching { shell(files.joinToString("; ") { "rm -f ${shellQuote(it)}" }) }
            .onSuccess { log("[*] Removed staged exploit files from /data/local/tmp (best effort)") }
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
