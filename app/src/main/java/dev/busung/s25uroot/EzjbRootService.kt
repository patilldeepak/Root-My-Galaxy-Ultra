package dev.busung.s25uroot

import android.content.Context
import android.os.Process
import java.io.File
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference

/**
 * Shizuku UserService that runs the CVE-2026-98260 UMH exploit chain
 * (SamTimer libtimer `umhpipe` payload) from a shell-context process.
 *
 * The exploit is our own: it is in neither the xorpix nor the Dtumss
 * fork. It stages the timer binary, uhexec and the selected flavour's
 * ksud from the app's bundled assets into /data/local/tmp, rewrites the
 * manager package placeholder in the UMH action script for the chosen
 * flavour, then parks in the timer process until the KernelSU module
 * goes live. The timer process is deliberately left running on success
 * ("exploit left parked") - killing it would drop the temporary root.
 */
class EzjbRootService(private val context: Context) : IEzjbRootService.Stub() {

    private val running = AtomicBoolean(false)
    private val lastExit = AtomicInteger(1)

    override fun isReady(): Boolean {
        val uid = Process.myUid()
        return uid == 2000 || uid == 0
    }

    override fun isRooted(): Boolean = moduleLive()

    override fun destroy() {
        // Intentionally empty: the parked exploit process must survive
        // the service teardown so the temporary root session stays up.
    }

    override fun runExploit(
        timerAsset: String,
        ksudAsset: String,
        managerPackage: String,
        callback: IEzjbRootCallback?,
    ) {
        if (callback == null) return
        if (!running.compareAndSet(false, true)) {
            runCatching { callback.onLog("error: another run is already in progress") }
            runCatching { callback.onComplete(1, false) }
            return
        }
        Thread({
            try {
                val rc = runChain(timerAsset, ksudAsset, managerPackage, callback)
                lastExit.set(rc)
                runCatching { callback.onComplete(rc, rc == 0) }
            } catch (e: Exception) {
                runCatching { callback.onLog("error: ${e.message}") }
                lastExit.set(1)
                runCatching { callback.onComplete(1, false) }
            } finally {
                running.set(false)
            }
        }, "ezjb-runner").start()
    }

    private fun runChain(
        timerAsset: String,
        ksudAsset: String,
        managerPackage: String,
        callback: IEzjbRootCallback,
    ): Int {
        fun log(line: String) {
            runCatching { callback.onLog(line) }
        }
        if (!isReady()) {
            log("error: not running as shell/root (uid=${Process.myUid()})")
            return 1
        }
        log("shell context ok (uid=${Process.myUid()})")
        if (moduleLive()) {
            log("KernelSU module already live")
            return 0
        }
        val workDir = File(WORK_DIR)
        if (!workDir.isDirectory && !workDir.mkdirs()) {
            log("error: cannot create $WORK_DIR")
            return 1
        }
        val timerBin = File(workDir, "libtimer-umhpipe")
        val uhexec = File(workDir, "uhexec")
        val action = File(workDir, "umh_action.sh")
        val ksud = File(KSUD_PATH)
        val stage = File(KSUD_STAGE_PATH)
        if (!stageAsset(timerAsset, timerBin) ||
            !stageAsset(UHEXEC_ASSET, uhexec) ||
            !stageAction(managerPackage, action) ||
            !stageAsset(ksudAsset, ksud) ||
            !stageAsset(ksudAsset, stage)
        ) {
            log("error: failed to stage embedded files")
            return 1
        }
        log("staged uhexec=${uhexec.length()} action=${action.length()} ksud=${ksud.length()}")
        log("staged $KSUD_STAGE_PATH")
        try {
            File(TRACE_BUF).writeText("65536\n")
            log("trace buffer set to 65536kB")
        } catch (e: Exception) {
            log("warn: trace buffer write failed (${e.message})")
        }
        log("starting exploit (umhpipe)...")
        // Detached launch: setsid forks (the Java child is already a session
        // leader), so the timer process is reparented to init instead of
        // staying this service's child. The parked holder must survive the
        // service teardown and userspace restarts that cycle service
        // processes (soft reboot kills this service's tree; the holder's
        // exit path faults in free_pipe_info, observed as a kernel panic).
        // Output goes to a log file the tail reader below follows, since the
        // setsid parent exits at once and no pipe remains to read.
        val timerLog = File(workDir, "libtimer-umhpipe.log")
        runCatching { timerLog.delete() }
        ProcessBuilder("/system/bin/setsid", timerBin.absolutePath, "umhpipe")
            .directory(workDir)
            .redirectErrorStream(true)
            .redirectOutput(timerLog)
            .start()
        // park_forever() in libtimer prints "-- parking without reap (zombie
        // held)" and then sleeps for good: every terminal failure gate (marker
        // pfn verify, cred leak, bootstrap plants) ends there, after its own
        // retries are exhausted. The success path parks with different lines
        // ("[+] umhpipe done; parking"), so this suffix is an exact terminal
        // failure signal - fail the run at once instead of polling to the
        // deadline with the module never going live.
        val parkFailure = AtomicReference<String?>(null)
        Thread({
            try {
                var reader: java.io.BufferedReader? = null
                while (reader == null && !Thread.currentThread().isInterrupted) {
                    try {
                        reader = timerLog.inputStream().bufferedReader(Charsets.UTF_8)
                    } catch (e: Exception) {
                        Thread.sleep(100L)
                    }
                }
                reader?.useLines { lines ->
                    lines.forEach { line ->
                        log(line)
                        if (line.contains(PARK_FAILURE_MARKER)) {
                            parkFailure.compareAndSet(null, line.trim())
                        }
                    }
                }
            } catch (e: Exception) {
                // Tail reader: process end closes the stream; nothing to do.
            }
        }, "ezjb-tail").apply { isDaemon = true }.start()
        val deadline = System.currentTimeMillis() + WAIT_SEC * 1000
        while (System.currentTimeMillis() < deadline) {
            if (moduleLive()) {
                log("module live")
                log("success; exploit left parked (do not force-stop)")
                return 0
            }
            parkFailure.get()?.let { failureLine ->
                if (moduleLive()) {
                    log("module live")
                    log("success; exploit left parked (do not force-stop)")
                    return 0
                }
                log("error: exploit stopped without root ($failureLine)")
                return 1
            }
            try {
                Thread.sleep(1000L)
            } catch (e: InterruptedException) {
                // Keep polling until the deadline.
            }
        }
        log("error: KernelSU module did not go live before the deadline")
        return 1
    }

    private fun stageAsset(name: String, dest: File): Boolean {
        return try {
            dest.parentFile?.mkdirs()
            if (dest.exists()) dest.delete()
            context.assets.open(name).use { input ->
                dest.outputStream().use { output -> input.copyTo(output) }
            }
            dest.setReadable(true, false)
            dest.setExecutable(true, false)
            dest.setWritable(true, false)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun stageAction(managerPackage: String, dest: File): Boolean {
        return try {
            dest.parentFile?.mkdirs()
            if (dest.exists()) dest.delete()
            val script = context.assets.open(ACTION_ASSET)
                .bufferedReader(Charsets.UTF_8).use { it.readText() }
                .replace(MANAGER_PLACEHOLDER, managerPackage)
            dest.writeText(script)
            dest.setReadable(true, false)
            dest.setExecutable(true, false)
            dest.setWritable(true, false)
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun moduleLive(): Boolean {
        return try {
            File("/proc/modules").bufferedReader(Charsets.UTF_8).useLines { lines ->
                lines.any { it.startsWith("kernelsu ") }
            }
        } catch (e: Exception) {
            false
        }
    }

    companion object {
        const val WORK_DIR = "/data/local/tmp/w"
        const val KSUD_PATH = "/data/local/tmp/ksud-s25u-kdp"
        const val KSUD_STAGE_PATH = "/data/local/tmp/.ksud-stage"
        const val TRACE_BUF = "/sys/kernel/tracing/buffer_size_kb"
        const val WAIT_SEC = 300L
        const val PARK_FAILURE_MARKER = "parking without reap (zombie held)"
        const val UHEXEC_ASSET = "ezjb/uhexec"
        const val ACTION_ASSET = "ezjb/umh_action.sh"
        const val MANAGER_PLACEHOLDER = "me.weishu.kernelsu"
    }
}
