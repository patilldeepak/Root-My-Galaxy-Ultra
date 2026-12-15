package dev.busung.s25uroot

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SusfsStatusTest {
    private fun reply(error: Int = 0, syscall: Long = 0, terminated: Boolean = true) =
        JSONObject().put("error", error).put("syscall", syscall).put("terminated", terminated)
    private fun live() = JSONObject().put("schema", 1).put("available", true)
        .put("version", "v2.4.0").put("variant", "GKI")
        .put("features", JSONArray(requiredSusfsFeatures.toList()))
        .put("queries", JSONObject().put("version", reply()).put("variant", reply()).put("features", reply()))
    private fun unanswered(syscall: Long = -22L) = JSONObject().put("schema", 1).put("available", false)
        .put("version", "").put("variant", "").put("features", JSONArray())
        .put("queries", JSONObject()
            .put("version", reply(126, syscall))
            .put("variant", reply(126, syscall))
            .put("features", reply(126, syscall)))

    @Test fun requiresAllNativeRepliesAndStandardFeatures() {
        assertEquals(SusfsState.Active, parseSusfsStatus(live().toString(), 0).state)
        val partial = live().put("features", JSONArray(requiredSusfsFeatures.toList().dropLast(1)))
        assertEquals(SusfsState.Partial, parseSusfsStatus(partial.toString(), 0).state)
    }
    @Test fun missingReplyIsNeverActiveEvenIfAvailableClaimsTrue() {
        val json = live()
        json.getJSONObject("queries").put("features", reply(error = 126))
        assertEquals(SusfsState.Partial, parseSusfsStatus(json.toString(), 0).state)
    }
    @Test fun unterminatedReplyPreventsSuccess() {
        val json = live()
        json.getJSONObject("queries").put("version", reply(terminated = false))
        assertEquals(SusfsState.Partial, parseSusfsStatus(json.toString(), 0).state)
    }
    @Test fun nonzeroExitAndKernelErrorPreventSuccess() {
        assertEquals(SusfsState.Partial, parseSusfsStatus(live().toString(), 1).state)
        val json = live()
        json.getJSONObject("queries").put("features", reply(error = -12))
        assertEquals(SusfsState.Partial, parseSusfsStatus(json.toString(), 1).state)
    }
    @Test fun unhandledRebootAbiMeansAbsent() {
        val json = unanswered()
        assertEquals(SusfsState.Absent, parseSusfsStatus(json.toString(), 1).state)
        json.getJSONObject("queries").put("version", reply(126, -11))
        assertEquals(SusfsState.Unavailable, parseSusfsStatus(json.toString(), 1).state)
    }
    @Test fun permissionDenialAndEmptySuccessAreInconclusive() {
        for (result in listOf(-1L, 0L)) {
            val mixed = unanswered()
            mixed.getJSONObject("queries").put("version", reply(126, result))
            for (json in listOf(unanswered(result), mixed)) {
                val status = parseSusfsStatus(json.toString(), 1)
                assertEquals("syscall result $result", SusfsState.Unavailable, status.state)
                assertEquals("Couldn't determine SusFS status.", status.detail)
            }
        }
    }
    @Test fun replyDataAlonePreventsAbsence() {
        val replies = listOf(
            unanswered().put("version", "v2.4.0"),
            unanswered().put("variant", "GKI"),
            unanswered().put("features", JSONArray(listOf("CONFIG_KSU_SUSFS_SUS_PATH"))),
        )
        for (json in replies) {
            assertEquals(SusfsState.Partial, parseSusfsStatus(json.toString(), 1).state)
        }
    }
    @Test fun claimedAvailabilityWithUnansweredQueriesIsInconclusive() {
        val json = unanswered().put("available", true)
        assertEquals(SusfsState.Unavailable, parseSusfsStatus(json.toString(), 1).state)
    }
    @Test fun malformedMissingOrWrongSchemaIsUnavailable() {
        assertEquals(SusfsState.Unavailable, parseSusfsStatus("Killed", 137).state)
        assertEquals(SusfsState.Unavailable, parseSusfsStatus(live().put("schema", 2).toString(), 0).state)
        val json = live(); json.getJSONObject("queries").remove("variant")
        assertEquals(SusfsState.Unavailable, parseSusfsStatus(json.toString(), 0).state)
    }
    @Test fun warningsDoNotHideTheFinalJsonReport() {
        assertEquals(SusfsState.Active, parseSusfsStatus("su warning\n${live()}\n", 0).state)
    }
    @Test fun emptyOrUnexpectedVersionNeverMeansActive() {
        assertEquals(SusfsState.Partial, parseSusfsStatus(live().put("version", "").toString(), 0).state)
        assertEquals(SusfsState.Partial, parseSusfsStatus(live().put("version", "garbage").toString(), 0).state)
    }
    private fun device() = DeviceSnapshot("samsung", "SM-S928B", "e3q", "6.1.162-android14-11-34343818-abS928BXXU6EZJB", "S928BXXU6EZJB", "aarch64", "EZJB", "fp", "17", 37, "arm64-v8a", 4096)
    @Test fun sharedBundleServesAllS24UltraRegions() {
        val regions = listOf(
            device(),
            device().copy(model = "SM-S928B/DS"),
            device().copy(model = "SM-S928U1", incremental = "S928USQU6EZJB",
                kernelRelease = "6.1.162-android14-11-34343818-abS928USQU6EZJB"),
            device().copy(model = "SM-S928N", incremental = "S928NKSS6EZJB",
                kernelRelease = "6.1.162-android14-11-34343818-abS928NKSS6EZJB"),
        )
        regions.forEach { assertEquals(it.model, SusfsTarget.SupportedS24u, susfsTargetFor(it)) }
        val bundle = JSONObject(java.io.File("src/main/assets/susfs/bundle.json").readText())
        assertFalse(bundle.has("model"))
        assertFalse(bundle.has("firmware"))
        assertFalse(bundle.has("kernelRelease"))
    }
    @Test fun unknownFirmwareAndPatchRevisionsDoNotNeedAnAllowlistEntry() {
        listOf("6.1.163-android14-11-newvendor", "6.1.162-android14-12-custom",
            device().kernelRelease.replace("EZJB", "EZJD"),
            device().kernelRelease.replace("EZJB", "EZK1")).forEach { release ->
            assertEquals(release, SusfsTarget.SupportedS24u, susfsTargetFor(device().copy(kernelRelease = release)))
        }
    }
    @Test fun differentHardwareAndKernelSeriesAreRefused() {
        listOf(device().copy(model = "SM-S918B", device = "dm1q"),
            device().copy(model = "SM-S948B", device = "m3q",
                kernelRelease = "6.12.69-android16-6-pb4d3caf-abogkiS948BXXS4BZIG-4k"),
            device().copy(pageSize = 16384), device().copy(abi = "x86_64"),
            device().copy(machine = "x86_64"), device().copy(manufacturer = "google"),
            device().copy(kernelRelease = "5.15.0-android13"),
            device().copy(kernelRelease = "6.6.30-android15-8-vendor"),
            device().copy(kernelRelease = "6.12.70-android17-1-vendor"),
            device().copy(kernelRelease = "6.1.162-custom"),
        ).forEach { assertTrue(it.toString(), susfsTargetFor(it) is SusfsTarget.Unsupported) }
    }

}
