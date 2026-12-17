package dev.busung.s25uroot

import android.content.Context
import java.io.File
import java.io.RandomAccessFile
import org.json.JSONObject

internal data class SusfsOutcome(val status: SusfsStatus, val report: String, val needsGrant: Boolean = false)
internal typealias SusfsShell = (String, Long) -> ShizukuController.ShellResult?

/** Manual boot-local activation: verified bundled bytes, root loader, then live ABI status. */
internal object SusfsRuntime {
    private const val BUNDLE_PATH = "susfs/bundle.json"

    /** Root-check window for a user-initiated activation (grant prompt time). */
    internal const val INTERACTIVE_ROOT_TIMEOUT_SECONDS = 60L
    private const val ROOT_CHECK_TIMEOUT_SECONDS = 15L

    private val lock = Any()

    private fun bundle(context: Context): JSONObject =
        context.assets.open(BUNDLE_PATH).bufferedReader().use { JSONObject(it.readText()) }

    fun compatibilityIssue(context: Context): String? {
        val target = runCatching { susfsTargetFor(DeviceSnapshot.current()) }.getOrNull()
        if (target is SusfsTarget.Unsupported) return target.reason
        if (target == null) return "This device could not be read."
        return try {
            bundle(context)
            null
        } catch (e: Exception) {
            "The bundled SusFS metadata could not be read."
        }
    }

    private fun nativeTool(context: Context, metadata: JSONObject, key: String): File {
        val entry = metadata.getJSONObject(key)
        val file = File(context.applicationInfo.nativeLibraryDir, entry.getString("file"))
        check(file.isFile && file.canExecute()) { "The $key helper is missing or cannot execute." }
        check(sha256Hex(file.readBytes()) == entry.getString("sha256")) { "The $key helper failed its integrity check." }
        return file
    }

    internal fun priorityTool(context: Context): File =
        nativeTool(context, bundle(context), "priorityControl")

    private fun module(context: Context, metadata: JSONObject, s24u: Boolean = false): File {
        val entry = metadata.getJSONObject(if (s24u) "moduleS24u" else "module")
        // Single shared binary: it carries a generic vermagic and the loader
        // adapts it only to the complete value requested by the running kernel.
        val bytes = context.assets.open("susfs/" + entry.getString("file")).use { it.readBytes() }
        check(sha256Hex(bytes) == entry.getString("sha256")) { "The SusFS module failed its integrity check." }
        val directory = File(context.filesDir, "susfs").apply { check(mkdirs() || isDirectory) }
        val file = File(directory, entry.getString("file"))
        val temporary = File(directory, "module.tmp")
        temporary.outputStream().use { it.write(bytes); it.flush() }
        check(temporary.renameTo(file)) { "The verified module could not be staged." }
        check(sha256Hex(file.readBytes()) == entry.getString("sha256")) { "The staged module failed its integrity check." }
        return file
    }

    private fun unavailable(detail: String, needsGrant: Boolean = false) = SusfsOutcome(
        SusfsStatus(SusfsState.Unavailable, detail = detail), detail, needsGrant,
    )

    private fun readStatus(context: Context, metadata: JSONObject, shell: SusfsShell): SusfsOutcome {
        val tool = nativeTool(context, metadata, "status")
        val result = shell(shellQuote(tool.path), ROOT_CHECK_TIMEOUT_SECONDS)
            // No grant claim here: inside activation the daemon was just proven
            // up, so a null is transient — only the entry check below, made
            // with a live daemon behind it, means "this UID is refused".
            ?: return unavailable("The status check did not answer; retry once before rebooting.")
        val status = parseSusfsStatus(result.output, result.exitCode)
        return SusfsOutcome(status, result.output)
    }

    /** Last activation result, recorded for the status row. Never throws. */
    fun recordActivation(context: Context, status: SusfsStatus) {
        runCatching {
            AppPreferences.recordSusfsActivation(
                context,
                state = if (status.state == SusfsState.Active) "active" else "other",
                version = status.version,
                bootToken = AutoRootSupport.currentBootToken(),
            )
        }
    }

    /** A read-only recovery check after a worker was interrupted; never attempts another load. */
    fun query(context: Context, snapshot: DeviceSnapshot = DeviceSnapshot.current(),
        shell: SusfsShell = KernelSuRuntime::rootShell): SusfsOutcome = runCatching {
        val target = susfsTargetFor(snapshot)
        if (target is SusfsTarget.Unsupported) return unavailable(target.reason)
        readStatus(context, bundle(context), shell)
    }.getOrElse { unavailable(it.message ?: "SusFS status could not be read.") }

    fun activate(context: Context, snapshot: DeviceSnapshot = DeviceSnapshot.current(),
        shell: SusfsShell = KernelSuRuntime::rootShell,
        rootTimeoutSeconds: Long = ROOT_CHECK_TIMEOUT_SECONDS): SusfsOutcome = synchronized(lock) {
        runCatching {
            // The UI and Direct Boot worker are different processes. Serialize the check/load pair.
            val directory = context.createDeviceProtectedStorageContext().filesDir
            check(directory.isDirectory || directory.mkdirs())
            RandomAccessFile(File(directory, "susfs-activation.lock"), "rw").use { file ->
                file.channel.lock().use { activateLocked(context, snapshot, shell, rootTimeoutSeconds) }
            }
        }.getOrElse {
            AppLog.warn(AppLogTags.KERNEL_SU, "SusFS activation failed: ${it.message}")
            unavailable(it.message ?: "SusFS activation failed.")
        }
    }

    private fun activateLocked(context: Context, snapshot: DeviceSnapshot, shell: SusfsShell,
        rootTimeoutSeconds: Long): SusfsOutcome {
        val target = susfsTargetFor(snapshot)
        if (target is SusfsTarget.Unsupported) return unavailable(target.reason)
        val metadata = bundle(context)
        val root = shell("id; id -Z; uname -r", rootTimeoutSeconds)
        AppLog.info(AppLogTags.KERNEL_SU, "SusFS activation: root check exit=${root?.exitCode} out=${root?.output?.take(200)}")
        if (!isRootAnswer(root)) return unavailable("Grant this app root permission in your manager, then retry.", needsGrant = true)
        // A module may now spoof uname. A live or partial ABI must prevent another load first.
        val before = readStatus(context, metadata, shell)
        AppLog.info(AppLogTags.KERNEL_SU, "SusFS activation: status before load ${before.status.state} ${before.status.detail.take(120)}")
        if (before.status.state != SusfsState.Absent) return SusfsAutoApps.attach(context, before, shell)
        val runningRelease = root?.output?.lineSequence()?.map { it.trim() }
            ?.firstOrNull { it.contains("android") }.orEmpty()
        val s24u = target is SusfsTarget.SupportedS24u
        // A live or partial ABI was checked first; only an absent module reaches this guard.
        susfsKernelIssue(runningRelease)?.let { return unavailable(it) }
        val rootContext = root?.output?.lineSequence()?.map { it.trim() }
            ?.firstOrNull { it.matches(Regex("u:r:[a-zA-Z0-9_]+:s0")) }
            ?: return unavailable("The root shell's SELinux context could not be read. ${root?.output.orEmpty()}")
        val loader = nativeTool(context, metadata, "loader")
        val module = module(context, metadata, s24u)
        // Uname remains genuine until a user explicitly configures a spoof through the ABI.
        // The native NoMount policy preserves its root installer's module-list view.
        // The S24U companion additionally exposes its /proc nodes, enables
        // its log and arms the open-redirect entry probe (FP writes refuse
        // on EZJB, so the layer arms through the probe fallback).
        val variantParams = if (s24u) {
            "uname_spoof_enabled=0 hide_modules=kernelsu,susfs_guard_lkm,nomount " +
                "priority_auto_root=1 priority_appid=${context.applicationInfo.uid % 100000} " +
                "expose_proc=1 enable_log=1 or_entry=1 "
        } else {
            "uname_spoof_enabled=0 hide_modules=kernelsu,susfs_guard_lkm,nomount " +
                "priority_auto_root=1 priority_appid=${context.applicationInfo.uid % 100000} "
        }
        val command = "${shellQuote(loader.path)} ${shellQuote(module.path)} " +
            variantParams +
            "su_ctx=${shellQuote(rootContext)} or_su_ctx=${shellQuote(rootContext)} avc_su_ctx=${shellQuote(rootContext)}"
        val loaded = shell(command, 60)
            ?: return unavailable("The loader did not finish. Refresh status before retrying.")
        AppLog.info(AppLogTags.KERNEL_SU, "SusFS activation: loader exit=${loaded.exitCode} out=${loaded.output.take(200)}")
        if (loaded.exitCode == 0) {
            // ksud's late-load logcat bind propagates into every app namespace;
            // remove it in the global mount namespace (best effort) and drop
            // the staged exploit files, so detector preloads capture clean.
            val cleaned = runCatching {
                SuShell.runGlobal(
                    "umount /system/bin/logcat; rm -f /data/local/tmp/ksud-s25u-kdp /data/local/tmp/.ksud-stage",
                    ROOT_CHECK_TIMEOUT_SECONDS,
                ) ?: shell(
                    "umount /system/bin/logcat; rm -f /data/local/tmp/ksud-s25u-kdp /data/local/tmp/.ksud-stage",
                    ROOT_CHECK_TIMEOUT_SECONDS,
                )
            }.getOrNull()
            AppLog.debug(AppLogTags.KERNEL_SU, "SusFS activation: logcat bind cleanup exit=${cleaned?.exitCode}")
            // Shelter the parked temp-root holder (libtimer-umhpipe) in the
            // root cgroup: soft reboot tears down userspace by killing the
            // ezjbroot service's cgroup, and the holder's exit path faults
            // in free_pipe_info (kernel panic, observed). A process in /
            // is outside every app/service cgroup kill. Best effort: the
            // holder is absent on non-EZJB targets and the move is safe to
            // repeat.
            val sheltered = shell(
                "for f in /proc/[0-9]*/cmdline; do " +
                    "grep -q libtimer-umhpipe \"${'$'}f\" 2>/dev/null || continue; " +
                    "pid=${'$'}{f#/proc/}; pid=${'$'}{pid%/cmdline}; " +
                    "echo \"${'$'}pid\" > /sys/fs/cgroup/cgroup.procs 2>/dev/null && echo sheltered:${'$'}pid; " +
                    "done",
                ROOT_CHECK_TIMEOUT_SECONDS,
            )
            AppLog.info(
                AppLogTags.KERNEL_SU,
                "SusFS activation: libtimer cgroup shelter exit=${sheltered?.exitCode} out=${sheltered?.output?.take(120)}",
            )
        }
        // Query even on a nonzero load exit; never retry a live/partial module blindly.
        // A just-loaded ABI can answer incompletely for a moment, so poll briefly.
        var after = readStatus(context, metadata, shell)
        var statusAttempts = 0
        while (after.status.state != SusfsState.Active && after.status.state != SusfsState.Absent && statusAttempts < 3) {
            statusAttempts++
            Thread.sleep(1000L)
            after = readStatus(context, metadata, shell)
        }
        val report = "Device: ${snapshot.kernelVersionFull}\n" +
            "Loader exit: ${loaded.exitCode}\n${loaded.output}\nStatus:\n${after.report}"
        File(context.filesDir, "susfs-last-report.txt").writeText(report)
        val status = if (after.status.state == SusfsState.Absent) after.status.copy(
            detail = "SusFS is not active after the load attempt (loader exit ${loaded.exitCode}). See the report.",
        ) else after.status
        AppLog.info(
            AppLogTags.KERNEL_SU,
            "SusFS activation finished: state=${status.state} version=${status.version} loaderExit=${loaded.exitCode}",
        )
        return SusfsAutoApps.attach(context, after.copy(status = status, report = report), shell)
    }
}
