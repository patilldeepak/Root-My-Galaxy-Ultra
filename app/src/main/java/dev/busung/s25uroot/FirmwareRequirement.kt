package dev.busung.s25uroot

import org.json.JSONObject

/** Exact device identity required by a firmware-specific native payload. */
data class FirmwareRequirement(
    val model: String,
    val device: String,
    val incremental: String,
    val kernelRelease: String,
    val sdk: Int,
    val abi: String,
    val pageSize: Long,
) {
    init {
        require(listOf(model, device, incremental, kernelRelease, abi).all(String::isNotBlank)) {
            "Firmware requirements must include the complete device identity"
        }
        require(sdk > 0 && pageSize > 0) { "Invalid firmware SDK or page size" }
    }

    fun matches(snapshot: DeviceSnapshot): Boolean =
        snapshot.manufacturer.equals("samsung", ignoreCase = true) &&
            snapshot.model == model && snapshot.device == device &&
            snapshot.incremental == incremental && snapshot.kernelRelease == kernelRelease &&
            snapshot.sdk == sdk && snapshot.abi == abi && snapshot.pageSize == pageSize &&
            snapshot.machine == "aarch64"

    fun toJsonObject(): JSONObject = JSONObject()
        .put("model", model)
        .put("device", device)
        .put("incremental", incremental)
        .put("kernelRelease", kernelRelease)
        .put("sdk", sdk)
        .put("abi", abi)
        .put("pageSize", pageSize)

    companion object {
        fun parse(json: JSONObject): FirmwareRequirement = FirmwareRequirement(
            model = json.getString("model"),
            device = json.getString("device"),
            incremental = json.getString("incremental"),
            kernelRelease = json.getString("kernelRelease"),
            sdk = json.getInt("sdk"),
            abi = json.getString("abi"),
            pageSize = json.getLong("pageSize"),
        )
    }
}

/** Read a declared requirement strictly; a malformed value must never remove the gate. */
internal fun JSONObject.firmwareRequirement(): FirmwareRequirement? =
    if (!has("firmware")) null else FirmwareRequirement.parse(getJSONObject("firmware"))
