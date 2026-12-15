package dev.busung.s25uroot

import android.content.Context
import android.system.Os
import java.io.File
import java.security.MessageDigest

/** Closed, hash-pinned S24 Ultra EZK1 bundle validated on SM-S928W. */
internal object Ezk1Catalog {
    const val SOURCE = "bundled-ezk1"
    const val EXPLOIT_ASSET = "asset://ezk1/libtimer-ezk1-umhpipe"
    const val EXPLOIT_SIZE = 2340872L
    const val EXPLOIT_SHA256 = "77cdc8f9605346a14eda750fb4a3b7b93ee3f67f9c20b57276f7886e66f5a8b2"
    const val KSUD_ASSET = "asset://ezk1/ksud-selected"
    const val KSUD_SIZE = 4748232L
    const val KSUD_SHA256 = "43f451313dc111429187f8f93e76c57c42976323782aac936c1c09aa309b76b3"
    const val UHEXEC_ASSET = "ezk1/uhexec"
    const val ACTION_ASSET = "ezk1/umh_action.sh"
    const val UHEXEC_SIZE = 2142536L
    const val UHEXEC_SHA256 = "3bf05e952ef2771fa5e744fff9ea52b823350e8b394437832bcbca44bb6db9cf"
    const val ACTION_SIZE = 2162L
    const val ACTION_SHA256 = "b46af076074bf98da2dda202451939d532dd86de83464d150f341471375f0c01"

    val route = ExploitRoutePolicy(attempts = 1, p0OffsetCache = false, prefersShellTransport = true)

    val profile = TargetProfile(
        profileId = "ezk1-s928w-kernelsu",
        displayName = "SM-S928W EZK1 / KernelSU",
        models = setOf(Ezk1Port.identity.model),
        kernelVersions = setOf(Ezk1Port.identity.kernelRelease),
        routePolicy = route,
        exploit = RemoteArtifact(EXPLOIT_ASSET, EXPLOIT_SIZE, sha256 = EXPLOIT_SHA256),
        kernelSu = RemoteArtifact(KSUD_ASSET, KSUD_SIZE, sha256 = KSUD_SHA256),
        flavor = KernelSuFlavor.KernelSu,
        kernelSuVersion = "3.2.5",
        sourceId = SOURCE,
        sourceLabel = "S24 Ultra EZK1 bundled payload",
        firmware = Ezk1Port.identity,
    )

    fun load(context: Context): List<TargetProfile> {
        // Keep the assets in the APK, but verify their bytes before exposing the profile to the run.
        verifyAsset(context, EXPLOIT_ASSET, EXPLOIT_SIZE, EXPLOIT_SHA256)
        verifyAsset(context, KSUD_ASSET, KSUD_SIZE, KSUD_SHA256)
        verifyAsset(context, "asset://$UHEXEC_ASSET", UHEXEC_SIZE, UHEXEC_SHA256)
        verifyAsset(context, "asset://$ACTION_ASSET", ACTION_SIZE, ACTION_SHA256)
        return listOf(profile)
    }

    fun isPayload(target: TargetProfile): Boolean = target.exploit.url == EXPLOIT_ASSET

    fun stage(context: Context, target: TargetProfile, onProgress: (String) -> Unit): VerifiedPayloads {
        require(target == profile && Ezk1Port.matches(DeviceSnapshot.current())) {
            "Le bundle EZK1 sélectionné ne correspond pas au S24 courant."
        }
        val directory = File(context.filesDir, "ezk1-payloads").apply {
            check(isDirectory || mkdirs())
        }
        val exploit = copyAsset(context, EXPLOIT_ASSET, File(directory, "libtimer-ezk1-umhpipe"), EXPLOIT_SIZE, EXPLOIT_SHA256)
        val kernelSu = copyAsset(context, KSUD_ASSET, File(directory, "ksud-selected"), KSUD_SIZE, KSUD_SHA256)
        onProgress("Vérifié: payload UMH EZK1 et KernelSU 3.2.5")
        return VerifiedPayloads(target, exploit, kernelSu, PayloadOrigin.Bundled)
    }

    private fun verifyAsset(context: Context, asset: String, size: Long, sha256: String) {
        context.assets.open(asset.removePrefix("asset://")).use { input ->
            val digest = MessageDigest.getInstance("SHA-256")
            var count = 0L
            val buffer = ByteArray(65536)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                count += read
                require(count <= size) { "L'asset EZK1 dépasse sa taille déclarée" }
                digest.update(buffer, 0, read)
            }
            require(count == size && digest.digest().toHex() == sha256) {
                "Le contrôle d'intégrité d'un asset EZK1 a échoué"
            }
        }
    }

    private fun copyAsset(context: Context, asset: String, target: File, size: Long, sha256: String): File {
        val temporary = File.createTempFile("ezk1-stage-", ".tmp", target.parentFile)
        try {
            context.assets.open(asset.removePrefix("asset://")).use { input ->
                temporary.outputStream().use { output -> input.copyTo(output) }
            }
            require(temporary.length() == size && sha256Hex(temporary.readBytes()) == sha256) {
                "Le payload EZK1 copié est invalide"
            }
            Os.chmod(temporary.absolutePath, 0b111101101)
            Os.rename(temporary.absolutePath, target.absolutePath)
            return target
        } finally {
            temporary.delete()
        }
    }

}
