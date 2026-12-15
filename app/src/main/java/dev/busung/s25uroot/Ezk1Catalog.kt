package dev.busung.s25uroot

import android.content.Context
import android.system.Os
import java.io.File
import java.security.MessageDigest

/**
 * Closed, hash-pinned S24 Ultra bundles (EZK1 on SM-S928W, EZJB on
 * SM-S928B) sharing the CVE-2026-98260 UMH exploit route. EZJB carries
 * one profile per KernelSU flavour; the exploit binary is common, the
 * staged ksud differs.
 */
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

    const val EZJB_EXPLOIT_ASSET = "asset://ezjb/libtimer-umhpipe"
    const val EZJB_EXPLOIT_SIZE = 2294416L
    const val EZJB_EXPLOIT_SHA256 = "29fbab5ed63b39a99eee4ed9894725f63f4549cad6ec333dfed6371b7050f0c3"
    const val EZJB_KSUD_ASSET = "asset://ezjb/ksud"
    const val EZJB_KSUD_SIZE = 4748456L
    const val EZJB_KSUD_SHA256 = "a6db5b9d28725d47975efc39c75d94fc2f66b7d12687a1aeaf53cefc0ec8373e"
    const val EZJB_UHEXEC_ASSET = "ezjb/uhexec"
    const val EZJB_ACTION_ASSET = "ezjb/umh_action.sh"
    const val EZJB_UHEXEC_SIZE = 2219832L
    const val EZJB_UHEXEC_SHA256 = "0a9db96c219b19f758dbb62b4f036a3a0a6a63eb69545a75555a7d4d285c5be0"
    const val EZJB_ACTION_SIZE = 577L
    const val EZJB_ACTION_SHA256 = "d60b542984f8c36cae859bd25e734ce245709490a61587c1ad6713f93a47c7ba"
    const val EZJB_NEXT_KSUD_ASSET = "asset://ezjb/ksud-next"
    const val EZJB_NEXT_KSUD_SIZE = 6110744L
    const val EZJB_NEXT_KSUD_SHA256 = "c9a1f8e0f68870336039b22ec683967cb1a2f86f920adeb5abb0d902989aad1f"
    const val EZJB_BAKA_KSUD_ASSET = "asset://ezjb/ksud-baka"
    const val EZJB_BAKA_KSUD_SIZE = 8007304L
    const val EZJB_BAKA_KSUD_SHA256 = "e8a27d70330b2827efd55a0766c22c7189c167d965593a123944c8dca910a7c3"
    const val EZJB_FINA_KSUD_ASSET = "asset://ezjb/ksud-fina"
    const val EZJB_FINA_KSUD_SIZE = 10701952L
    const val EZJB_FINA_KSUD_SHA256 = "bd35ad234fca0d6b9296e92c6b301c2aae9013f6e2afb3fd35663d41c0a42cd7"
    const val EZJB_KOW_KSUD_ASSET = "asset://ezjb/ksud-kow"
    const val EZJB_KOW_KSUD_SIZE = 8052440L
    const val EZJB_KOW_KSUD_SHA256 = "371fc10f2683d612034a403d4f549ada2a2e3ddb66fff89cd5c4d06ddcfc5dc6"
    const val EZJB_SUKI_KSUD_ASSET = "asset://ezjb/ksud-sukisu"
    const val EZJB_SUKI_KSUD_SIZE = 9353072L
    const val EZJB_SUKI_KSUD_SHA256 = "25ddf160bfc6fc2ab6d7eaba83fdfe85160aaec9c4ffa8a40b274f466496da9e"

    val route = ExploitRoutePolicy(attempts = 1, p0OffsetCache = false, prefersShellTransport = true)

    val profile = TargetProfile(
        profileId = "ezk1-s928w-kernelsu",
        displayName = "SM-S928W EZK1 / KernelSU",
        models = setOf(Ezk1Port.ezk1.model),
        kernelVersions = setOf(Ezk1Port.ezk1.kernelRelease),
        routePolicy = route,
        exploit = RemoteArtifact(EXPLOIT_ASSET, EXPLOIT_SIZE, sha256 = EXPLOIT_SHA256),
        kernelSu = RemoteArtifact(KSUD_ASSET, KSUD_SIZE, sha256 = KSUD_SHA256),
        flavor = KernelSuFlavor.KernelSu,
        kernelSuVersion = "3.2.5",
        sourceId = SOURCE,
        sourceLabel = "S24 Ultra EZK1 bundled payload",
        firmware = Ezk1Port.ezk1,
    )

    val ezjbProfile = TargetProfile(
        profileId = "ezjb-s928b-kernelsu",
        displayName = "SM-S928B EZJB / KernelSU",
        models = setOf(Ezk1Port.ezjb.model),
        kernelVersions = setOf(Ezk1Port.ezjb.kernelRelease),
        routePolicy = route,
        exploit = RemoteArtifact(EZJB_EXPLOIT_ASSET, EZJB_EXPLOIT_SIZE, sha256 = EZJB_EXPLOIT_SHA256),
        kernelSu = RemoteArtifact(EZJB_KSUD_ASSET, EZJB_KSUD_SIZE, sha256 = EZJB_KSUD_SHA256),
        flavor = KernelSuFlavor.KernelSu,
        kernelSuVersion = "3.2.5",
        sourceId = SOURCE,
        sourceLabel = "S24 Ultra EZJB bundled payload",
        firmware = Ezk1Port.ezjb,
    )

    val ezjbNextProfile = TargetProfile(
        profileId = "ezjb-s928b-kernelsu-next",
        displayName = "SM-S928B EZJB / KernelSU-Next",
        models = setOf(Ezk1Port.ezjb.model),
        kernelVersions = setOf(Ezk1Port.ezjb.kernelRelease),
        routePolicy = route,
        exploit = RemoteArtifact(EZJB_EXPLOIT_ASSET, EZJB_EXPLOIT_SIZE, sha256 = EZJB_EXPLOIT_SHA256),
        kernelSu = RemoteArtifact(EZJB_NEXT_KSUD_ASSET, EZJB_NEXT_KSUD_SIZE, sha256 = EZJB_NEXT_KSUD_SHA256),
        flavor = KernelSuFlavor.KernelSuNext,
        kernelSuVersion = "3.4.2",
        sourceId = SOURCE,
        sourceLabel = "S24 Ultra EZJB bundled payload",
        firmware = Ezk1Port.ezjb,
    )

    val ezjbBakaProfile = TargetProfile(
        profileId = "ezjb-s928b-bakasU",
        displayName = "SM-S928B EZJB / BakaSU",
        models = setOf(Ezk1Port.ezjb.model),
        kernelVersions = setOf(Ezk1Port.ezjb.kernelRelease),
        routePolicy = route,
        exploit = RemoteArtifact(EZJB_EXPLOIT_ASSET, EZJB_EXPLOIT_SIZE, sha256 = EZJB_EXPLOIT_SHA256),
        kernelSu = RemoteArtifact(EZJB_BAKA_KSUD_ASSET, EZJB_BAKA_KSUD_SIZE, sha256 = EZJB_BAKA_KSUD_SHA256),
        flavor = KernelSuFlavor.ReSukiSU,
        kernelSuVersion = "4.2.0-rc3",
        sourceId = SOURCE,
        sourceLabel = "S24 Ultra EZJB bundled payload",
        firmware = Ezk1Port.ezjb,
    )

    val ezjbFinaProfile = TargetProfile(
        profileId = "ezjb-s928b-finasu",
        displayName = "SM-S928B EZJB / FinaSU",
        models = setOf(Ezk1Port.ezjb.model),
        kernelVersions = setOf(Ezk1Port.ezjb.kernelRelease),
        routePolicy = route,
        exploit = RemoteArtifact(EZJB_EXPLOIT_ASSET, EZJB_EXPLOIT_SIZE, sha256 = EZJB_EXPLOIT_SHA256),
        kernelSu = RemoteArtifact(EZJB_FINA_KSUD_ASSET, EZJB_FINA_KSUD_SIZE, sha256 = EZJB_FINA_KSUD_SHA256),
        flavor = KernelSuFlavor.FinaSu,
        kernelSuVersion = "2.0.4",
        sourceId = SOURCE,
        sourceLabel = "S24 Ultra EZJB bundled payload",
        firmware = Ezk1Port.ezjb,
    )

    val ezjbKowProfile = TargetProfile(
        profileId = "ezjb-s928b-kowsu",
        displayName = "SM-S928B EZJB / KowSU",
        models = setOf(Ezk1Port.ezjb.model),
        kernelVersions = setOf(Ezk1Port.ezjb.kernelRelease),
        routePolicy = route,
        exploit = RemoteArtifact(EZJB_EXPLOIT_ASSET, EZJB_EXPLOIT_SIZE, sha256 = EZJB_EXPLOIT_SHA256),
        kernelSu = RemoteArtifact(EZJB_KOW_KSUD_ASSET, EZJB_KOW_KSUD_SIZE, sha256 = EZJB_KOW_KSUD_SHA256),
        flavor = KernelSuFlavor.KowSu,
        kernelSuVersion = "3.3.2",
        sourceId = SOURCE,
        sourceLabel = "S24 Ultra EZJB bundled payload",
        firmware = Ezk1Port.ezjb,
    )

    val ezjbSukiProfile = TargetProfile(
        profileId = "ezjb-s928b-sukisu",
        displayName = "SM-S928B EZJB / SukiSU Nova",
        models = setOf(Ezk1Port.ezjb.model),
        kernelVersions = setOf(Ezk1Port.ezjb.kernelRelease),
        routePolicy = route,
        exploit = RemoteArtifact(EZJB_EXPLOIT_ASSET, EZJB_EXPLOIT_SIZE, sha256 = EZJB_EXPLOIT_SHA256),
        kernelSu = RemoteArtifact(EZJB_SUKI_KSUD_ASSET, EZJB_SUKI_KSUD_SIZE, sha256 = EZJB_SUKI_KSUD_SHA256),
        flavor = KernelSuFlavor.SukiSu,
        kernelSuVersion = "manager-ci",
        sourceId = SOURCE,
        sourceLabel = "S24 Ultra EZJB bundled payload",
        firmware = Ezk1Port.ezjb,
    )

    val profiles: List<TargetProfile> = listOf(
        profile,
        ezjbProfile,
        ezjbNextProfile,
        ezjbBakaProfile,
        ezjbFinaProfile,
        ezjbKowProfile,
        ezjbSukiProfile,
    )

    fun load(context: Context): List<TargetProfile> {
        // Keep the assets in the APK, but verify their bytes before exposing any profile to a run.
        verifyAsset(context, EXPLOIT_ASSET, EXPLOIT_SIZE, EXPLOIT_SHA256)
        verifyAsset(context, KSUD_ASSET, KSUD_SIZE, KSUD_SHA256)
        verifyAsset(context, "asset://ezk1/uhexec", UHEXEC_SIZE, UHEXEC_SHA256)
        verifyAsset(context, "asset://ezk1/umh_action.sh", ACTION_SIZE, ACTION_SHA256)
        verifyAsset(context, EZJB_EXPLOIT_ASSET, EZJB_EXPLOIT_SIZE, EZJB_EXPLOIT_SHA256)
        verifyAsset(context, EZJB_KSUD_ASSET, EZJB_KSUD_SIZE, EZJB_KSUD_SHA256)
        verifyAsset(context, "asset://ezjb/uhexec", EZJB_UHEXEC_SIZE, EZJB_UHEXEC_SHA256)
        verifyAsset(context, "asset://ezjb/umh_action.sh", EZJB_ACTION_SIZE, EZJB_ACTION_SHA256)
        verifyAsset(context, EZJB_NEXT_KSUD_ASSET, EZJB_NEXT_KSUD_SIZE, EZJB_NEXT_KSUD_SHA256)
        verifyAsset(context, EZJB_BAKA_KSUD_ASSET, EZJB_BAKA_KSUD_SIZE, EZJB_BAKA_KSUD_SHA256)
        verifyAsset(context, EZJB_FINA_KSUD_ASSET, EZJB_FINA_KSUD_SIZE, EZJB_FINA_KSUD_SHA256)
        verifyAsset(context, EZJB_KOW_KSUD_ASSET, EZJB_KOW_KSUD_SIZE, EZJB_KOW_KSUD_SHA256)
        verifyAsset(context, EZJB_SUKI_KSUD_ASSET, EZJB_SUKI_KSUD_SIZE, EZJB_SUKI_KSUD_SHA256)
        return profiles
    }

    fun isPayload(target: TargetProfile): Boolean =
        target.exploit.url == EXPLOIT_ASSET || target.exploit.url == EZJB_EXPLOIT_ASSET

    fun isEzjbPayload(target: TargetProfile): Boolean =
        target.exploit.url == EZJB_EXPLOIT_ASSET

    fun stage(context: Context, target: TargetProfile, onProgress: (String) -> Unit): VerifiedPayloads {
        require(profiles.contains(target) && Ezk1Port.matches(DeviceSnapshot.current())) {
            "The selected S24 bundle does not match this phone."
        }
        val directory = File(context.filesDir, "ezk1-payloads").apply {
            check(isDirectory || mkdirs())
        }
        val exploit = copyAsset(context, EXPLOIT_ASSET, File(directory, "libtimer-ezk1-umhpipe"), EXPLOIT_SIZE, EXPLOIT_SHA256)
        val kernelSu = copyAsset(context, KSUD_ASSET, File(directory, "ksud-selected"), KSUD_SIZE, KSUD_SHA256)
        onProgress("Verified: UMH payload and ${target.flavor.label}")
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
                require(count <= size) { "An EZK1 asset exceeds its declared size" }
                digest.update(buffer, 0, read)
            }
            require(count == size && digest.digest().toHex() == sha256) {
                "An EZK1 asset failed its integrity check"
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
                "The copied EZK1 payload is invalid"
            }
            Os.chmod(temporary.absolutePath, 0b111101101)
            Os.rename(temporary.absolutePath, target.absolutePath)
            return target
        } finally {
            temporary.delete()
        }
    }

}
