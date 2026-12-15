package dev.busung.s25uroot

/** Exact S24 Ultra EZK1 identity for the validated UMH payload. */
internal object Ezk1Port {
    val identity = FirmwareRequirement(
        model = "SM-S928W",
        device = "e3q",
        incremental = "S928WVLU6EZK1",
        kernelRelease = "6.1.162-android14-11-34343818-abS928USQU6EZK1",
        sdk = 37,
        abi = "arm64-v8a",
        pageSize = 4096,
    )

    fun matches(snapshot: DeviceSnapshot): Boolean = identity.matches(snapshot)

    fun identityRefusal(snapshot: DeviceSnapshot): String? =
        if (identity.matches(snapshot)) null else
            "Ce payload EZK1 exige SM-S928W / S928WVLU6EZK1 et le kernel exact " +
                "6.1.162-android14-11-34343818-abS928USQU6EZK1 (ARM64, pages 4 Ko)."
}
