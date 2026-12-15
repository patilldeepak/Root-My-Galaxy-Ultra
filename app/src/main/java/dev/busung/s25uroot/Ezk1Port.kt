package dev.busung.s25uroot

/** Exact S24 Ultra identities for the validated UMH payloads (EZK1 and EZJB). */
internal object Ezk1Port {
    val ezk1 = FirmwareRequirement(
        model = "SM-S928W",
        device = "e3q",
        incremental = "S928WVLU6EZK1",
        kernelRelease = "6.1.162-android14-11-34343818-abS928USQU6EZK1",
        sdk = 37,
        abi = "arm64-v8a",
        pageSize = 4096,
    )

    val ezjb = FirmwareRequirement(
        model = "SM-S928B",
        device = "e3q",
        incremental = "S928BXXU6EZJB",
        kernelRelease = "6.1.162-android14-11-34343818-abS928BXXU6EZJB",
        sdk = 37,
        abi = "arm64-v8a",
        pageSize = 4096,
    )

    /** The original EZK1 identity, kept as the canonical reference. */
    val identity = ezk1

    val identities: List<FirmwareRequirement> = listOf(ezk1, ezjb)

    fun matches(snapshot: DeviceSnapshot): Boolean = identities.any { it.matches(snapshot) }

    fun identityRefusal(snapshot: DeviceSnapshot): String? =
        if (matches(snapshot)) null else
            "This UMH payload requires SM-S928W / S928WVLU6EZK1 or SM-S928B / S928BXXU6EZJB " +
                "with its exact Android 14, 4 KB kernel."
}
