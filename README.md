<div align="center">

<img src="docs/assets/app-icon.png" width="104" alt="Root My Galaxy Ultra app icon" />

# Root My Galaxy Ultra — S24 Ultra

**Temporary root for the Samsung Galaxy S24 Ultra (SM-S928B) on firmware
`S928BXXU6EZJB` — your choice of KernelSU, KernelSU-Next, BakaSU, FinaSU,
KowSU or SukiSU Nova, with a bundled SUSFS companion module.**

![Android](docs/assets/readme/android.svg)
![Galaxy S24 Ultra · e3q](docs/assets/readme/device.svg)
[![Apache 2.0 license](docs/assets/readme/license.svg)](LICENSE)

</div>

> [!WARNING]
> A root attempt can freeze or reboot the phone. Back up important data first.
> Root is **temporary**: a cold reboot removes it (re-run from the app, or enable
> optional root-on-boot). A soft reboot preserves it — see below.

## Device and firmware support

This build is for one device only:

| Item | Value |
|---|---|
| Device | Samsung Galaxy S24 Ultra — `SM-S928B` (`e3q`) |
| Firmware | `S928BXXU6EZJB` |
| Kernel | `6.1.162-android14-11-34343818-abS928BXXU6EZJB` (`android14-6.1`) |
| Android | 17 / API 37 (app `targetSdk` 36, `minSdk` 33) |
| ABI | `arm64-v8a` |
| Bootloader | Locked is fine — root is temporary and per-boot only |

Other S24 models, firmware builds and Galaxy S26 Ultra (`m3q`) devices are
not supported by this build; the upstream S26 Ultra application is a separate
project (see Credits).

## How root works

Root is obtained with a temporary UMH exploit (CVE-2026-98260, SamTimer
`umhpipe` payload ported for this device — our own work, not present in the
upstream forks this app is based on):

1. Fully reboot the phone and let it settle (the app enforces a ~3 minute
   settle after boot before launching).
2. Start **Shizuku** through wireless debugging and grant Root My Galaxy
   Ultra permission to use it. Shizuku must be running as the Android shell
   user.
3. In the app, choose your KernelSU flavour and tap **Root**.
4. Open the matching manager app and confirm it reports the backend working.
   Grant Root My Galaxy Ultra superuser access in that manager when asked.

Notes:

- Up to **3 attempts per boot** are allowed; a cold reboot resets the count.
  The exploit is probabilistic — an attempt can fail cleanly (just try again
  within the budget) and, rarely, freeze or reboot the phone.
- The exploit process stays parked for the whole boot — that is what keeps
  temporary root alive. **Soft reboot preserves root**: the parked holder is
  sheltered outside the service cgroup that userspace teardown kills, so
  module activation via soft reboot works without losing root. Never
  force-stop the app mid-run.
- Use **one backend per boot**. Fully reboot before switching flavours.

## Backends and manager apps

Every root payload (driver + daemon) ships inside the APK — rooting works
fully offline. Manager APKs are separate downloads from their upstreams;
install the manager matching your flavour (a manager build number can differ
from the bundled driver version — what matters is the UAPI):

| Flavour | Bundled driver | Manager repo · builds |
|---|---|---|
| BakaSU | `35308` / UAPI 6 | [Repo](https://github.com/Baka-SU/BakaSU) · [Builds](https://github.com/Baka-SU/BakaSU/releases) |
| FinaSU | `33428` / UAPI 7 | [Repo](https://github.com/LyraVoid/FinaSU) · [Builds](https://github.com/LyraVoid/FinaSU/releases) |
| KernelSU (official) | `32773` / UAPI 7 | [Repo](https://github.com/tiann/KernelSU) · [Builds](https://github.com/tiann/KernelSU/releases) |
| KernelSU-Next | `33765` / UAPI 7 | [Repo](https://github.com/KernelSU-Next/KernelSU-Next) · [Builds](https://github.com/KernelSU-Next/KernelSU-Next/releases) |
| KowSU | `32800` / UAPI 7 | [Repo](https://github.com/KOWX712/KernelSU) · [Builds](https://github.com/KOWX712/KernelSU/releases) |
| SukiSU Nova | `35189` / UAPI 7 | [Repo](https://codeberg.org/zako_nya/SukiSU) · [Builds](https://codeberg.org/zako_nya/SukiSU/releases) |

All six flavours are verified on native boots of this device/firmware.
Updating a manager does **not** replace the loaded driver; to use a newer
bundled payload, update this app, cold-reboot, and root again.
“Kernel update required” banners in a manager mean that manager is looking
at a different flavour’s kernel — they clear on that flavour’s own boot.

## SusFS

After root lands, the app loads a bundled **SUSFS companion module**
(SUSFS v2.4.0, Stage E.3.2, SHA-256
`211adf7ffc2b0aeee8dc021ecc149eba796608f7b302c969a734c779255eabcc`)
when SusFS is enabled in the app. It provides:

- path/mount/kstat hiding for non-root apps, with Samsung KDP_NS-safe
  mountinfo filtering (soft-reboot-proof via the cgroup sheltering above);
- SELinux context hiding (`ksu`/`ksu_file` and Vector/Xposed types are
  indistinguishable from absent types);
- module hiding (`kernelsu`, `susfs_guard_lkm`, `nomount` — NoMount’s own
  root view stays visible so its installer can tell its driver apart);
- automatic app protection: root-related apps are selected automatically
  into the priority UID filter (with an interactive root-check window).

The FinaSU payload embeds the NoMount driver for this kernel; its mount
backend defaults to **Automatic** — leave it there unless you specifically
need VFS/NoMount mount-trace hiding (configure exception apps first).
Validate a boot any time with the bundled script
`docs/validate_susfs_manual-v4.sh` (expect `PASS=17`, or `PASS=19` with
`--test-mount-toggle`). Reconstruction provenance, divergences from upstream
and the per-stage verification record are in
[docs/S24U-RECONSTRUCTION.md](docs/S24U-RECONSTRUCTION.md).

## Settings and recovery

Useful controls in Settings include the KernelSU flavour choice, disabling
KSU modules for troubleshooting, resetting root state (destructive recovery),
image-partition protection, recovery actions for an already-rooted session
(module reload, soft reboot, cold reboot, unroot), and optional root-on-boot
automation. Establish a working manual setup before enabling automation.

The in-app updater is currently **disabled** (it will point at this project’s
own releases once published; it never offers upstream xorpix/Dtumss builds).

## Troubleshooting

| Symptom | What to check |
|---|---|
| Unsupported device/kernel | This build requires SM-S928B on `S928BXXU6EZJB` exactly. |
| Attempt fails cleanly | Retry within the 3-attempts-per-boot budget; reboot resets it. |
| Phone freezes or reboots during an attempt | Cold-boot again, respect the settle time, keep the failed run log from History. |
| Root disappears | Expected after a cold reboot (temporary root). Soft reboot preserves it. Re-run from the app or enable root-on-boot. |
| Manager says “update required” | You opened a manager for a different flavour than the one loaded this boot. |
| Root works, a module doesn’t | Check the module’s requirements in its manager; soft-reboot to re-walk module lifecycle. |
| This app’s root actions fail | Grant Root My Galaxy Ultra superuser access in the selected manager. |
| “Invalid auth token” from Shizuku | Delete the saved start token if unused, or replace it with your Shizuku build’s token. |

For a bug report, export the affected run from **History** and include the
app version, firmware, selected flavour, last successful stage, and whether
the phone froze or rebooted. Review exported logs for personal information
before posting them publicly.

## Build from source

Use the repository root — the directory containing `gradlew` and
`settings.gradle.kts`. Bundled payloads are already present; an ordinary APK
build does not rebuild drivers.

Requirements:

- JDK 25 to launch Gradle (the checked-in daemon config selects it;
  Java/Kotlin compilation targets 21).
- Android SDK Platform **37**, Build-Tools **36.0.0**, NDK
  **28.2.13676358**, CMake **3.22.1**.
- The included Gradle wrapper. First build needs internet for toolchain and
  dependency downloads.

```sh
# Linux/macOS — set sdk.dir in local.properties or export ANDROID_HOME first
sh ./gradlew :app:assembleDebug
```

```powershell
# Windows/PowerShell, with sdk.dir set in local.properties
.\gradlew.bat :app:assembleDebug
```

The debug APK lands at `app/build/outputs/apk/debug/app-debug.apk`.
`python3 tools/check_susfs_bundle.py` verifies the SusFS bundle metadata
against the source archive and git provenance. Do not commit
`local.properties` or signing secrets. Release builds use
`:app:assembleRelease` with `KEYSTORE_FILE` / `KEYSTORE_PASSWORD` /
`KEY_ALIAS` / `KEY_PASSWORD` in the environment (or the ignored
`keystore/keystore.properties`); installing over an existing APK requires
the same signing key.

## Credits and source notes

- [BuSung-dev / Root My Galaxy](https://github.com/BuSung-dev/Root-My-Galaxy)
  — original application.
- [rushiranpise / Root My Galaxy Next](https://github.com/rushiranpise/Root-My-Galaxy-Next)
  and [xorpix / Root My Galaxy Ultra](https://github.com/xorpix/Root-My-Galaxy-Ultra)
  — application foundation (this build reconstructs the 1.4.18 Ultra codebase
  for the S24 Ultra; see [docs/S24U-RECONSTRUCTION.md](docs/S24U-RECONSTRUCTION.md)).
  The Dtumss EZK1 fork was used as a reference only and is never an
  updater/release source for this app.
- CVE-2026-98260 SamTimer UMH exploit port — developed for this device.
- [SUSFS contributors](https://gitlab.com/simonpunk/susfs4ksu) — companion
  module base (see `app/src/main/assets/susfs/NOTICE.txt` and
  `backends/susfs/` provenance records).
- KernelSU flavour upstreams listed in the table above — drivers carry
  Samsung KDP/RKP/DEFEX compatibility patches built for this kernel
  (`NO_PATCH_TEXT` mandatory on EZJB); exact revisions and checksums are in
  `docs/S24U-RECONSTRUCTION.md`.

The application is licensed under [Apache 2.0](LICENSE). Third-party
components retain their own terms; consult the linked provenance files.
