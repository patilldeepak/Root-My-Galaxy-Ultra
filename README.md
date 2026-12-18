<div align="center">

<img src="docs/assets/app-icon.png" width="104" alt="Root My Galaxy Ultra app icon" />

# Root My Galaxy Ultra — S24 Ultra

**Temporary root for the Samsung Galaxy S24 Ultra (`SM-S928B`) on firmware
`S928BXXU6EZJB` — pick KernelSU, KernelSU-Next, BakaSU, FinaSU, KowSU or
SukiSU Nova, with a bundled SUSFS companion module.**

No bootloader unlock · No flashing · Works fully offline · Reboot to undo

![Android](docs/assets/readme/android.svg)
![Galaxy S24 Ultra · e3q](docs/assets/readme/device.svg)
[![Apache 2.0 license](docs/assets/readme/license.svg)](LICENSE)

</div>

> [!WARNING]
> A root attempt can freeze or reboot the phone. Back up important data
> first. Root is **temporary**: a cold reboot removes it (re-run from the
> app, or enable optional root-on-boot). A soft reboot preserves it.

## Contents

- [Quick start](#quick-start)
- [Supported device](#supported-device)
- [How root works](#how-root-works)
- [Choose your manager](#choose-your-manager)
- [SUSFS](#susfs)
- [Settings and recovery](#settings-and-recovery)
- [Troubleshooting](#troubleshooting)
- [Build from source](#build-from-source)
- [Documentation](#documentation)
- [Credits and licences](#credits-and-licences)

## Quick start

1. **Back up** anything important, then fully reboot the phone and let it
   settle for ~3 minutes (the app enforces this before launching).
2. Start **Shizuku** via wireless debugging (it must run as the Android
   `shell` user) and grant this app permission to use it.
3. In the app, **choose a KernelSU flavour** and tap **Root**.
4. Open the matching manager app, confirm it reports the backend working,
   and grant this app superuser access when asked.

That is all — no PC, no downloads, no flashing.

## Supported device

This build supports **one device and one firmware**, matched exactly:

| Item | Required |
|---|---|
| Device | Samsung Galaxy S24 Ultra — `SM-S928B` (`e3q`) |
| Firmware | `S928BXXU6EZJB` |
| Kernel | `6.1.162-android14-11-34343818-abS928BXXU6EZJB` (`android14-6.1`) |
| Android | 17 / API 37 (app `targetSdk` 36, `minSdk` 33) |
| ABI | `arm64-v8a` |
| Bootloader | Locked is fine — root is temporary and per-boot only |

Everything else — other S24 models, other firmware builds, Galaxy S26
Ultra (`m3q`) — is **not** supported by this build. To port the SamTimer
route to another S24 Ultra version, follow the
[porting guide](docs/SAMTIMER-S24U-PORTING-GUIDE.md).

## How root works

Root comes from a temporary UMH exploit (CVE-2026-98260, SamTimer
`umhpipe` payload ported for this device — our own work, not present in
the upstream forks this app is based on), followed by a KernelSU
late-load:

1. The app stages the payload, `uhexec` and the chosen flavour's `ksud`
   from its bundled assets into `/data/local/tmp`, rewriting the manager
   package in the UMH action script for that flavour.
2. The payload obtains temporary privileged execution and loads the
   matching KernelSU driver; the matching manager then reports
   “Working”.
3. The exploit process **stays parked for the whole boot** — that is what
   keeps temporary root alive. Never force-stop the app mid-run.

Good to know:

- **Attempts are budgeted:** up to 3 per boot; a cold reboot resets the
  count. The exploit is probabilistic — an attempt can fail cleanly
  (retry within the budget) and, rarely, freeze or reboot the phone.
- **Soft reboot preserves root:** the parked holder is sheltered outside
  the service cgroup that userspace teardown kills, so module activation
  via soft reboot works without losing root.
- **One backend per boot:** fully reboot before switching flavours.

## Choose your manager

Every root payload (driver + daemon) ships inside the APK, so rooting
works fully offline. Install the manager matching your flavour —
manager build numbers can differ from the bundled driver; the **UAPI**
version is what must match.

| Flavour | Bundled driver | Manager |
|---|---|---|
| KernelSU (official) | `32773` / UAPI 7 | [tiann/KernelSU](https://github.com/tiann/KernelSU) |
| KernelSU-Next | `33765` / UAPI 7 | [KernelSU-Next/KernelSU-Next](https://github.com/KernelSU-Next/KernelSU-Next) |
| BakaSU | `35308` / UAPI 6 | [Baka-SU/BakaSU](https://github.com/Baka-SU/BakaSU) |
| FinaSU | `33428` / UAPI 7 | [LyraVoid/FinaSU](https://github.com/LyraVoid/FinaSU) |
| KowSU | `32800` / UAPI 7 | [KOWX712/KernelSU](https://github.com/KOWX712/KernelSU) |
| SukiSU Nova | `35189` / UAPI 7 | [zako_nya/SukiSU](https://codeberg.org/zako_nya/SukiSU) |

All six flavours are verified on native boots of this device/firmware.

- Updating a manager does **not** replace the loaded driver. For a newer
  bundled payload: update this app, cold-reboot, root again.
- “Kernel update required” in a manager usually means you opened a
  manager for a different flavour than the one loaded this boot.

## SUSFS

After root lands, the app loads a bundled **SUSFS companion module**
(SUSFS v2.4.0, Stage E.3.2, SHA-256
`211adf7ffc2b0aeee8dc021ecc149eba796608f7b302c969a734c779255eabcc`)
when SusFS is enabled. It provides:

- path, mount and kstat hiding for non-root apps, with Samsung
  `KDP_NS`-safe mountinfo filtering (soft-reboot-proof, see above);
- SELinux context hiding (`ksu`/`ksu_file` and Vector/Xposed types are
  indistinguishable from absent types);
- module hiding (`kernelsu`, `susfs_guard_lkm`, `nomount` — NoMount's own
  root view stays visible so its installer can tell its driver apart);
- automatic app protection: root-related apps are selected into the
  priority UID filter (with an interactive root-check window).

The FinaSU payload embeds the NoMount driver for this kernel; leave its
mount backend on **Automatic** unless you specifically need VFS/NoMount
mount-trace hiding (configure exception apps first).

Validate any boot with the bundled script
`docs/validate_susfs_manual-v4.sh` — expect `PASS=17`, or `PASS=19` with
`--test-mount-toggle`.

## Settings and recovery

Settings include the KernelSU flavour choice, disabling KSU modules for
troubleshooting, resetting root state (destructive recovery),
image-partition protection, recovery actions for an already-rooted
session (module reload, soft reboot, cold reboot, unroot), and optional
root-on-boot automation. Establish a working manual setup before
enabling automation.

The in-app updater checks **this fork's** releases only —
[patilldeepak/Root-My-Galaxy-Ultra](https://github.com/patilldeepak/Root-My-Galaxy-Ultra/releases).
It never offers upstream xorpix or Dtumss builds.

## Troubleshooting

| Symptom | What to check |
|---|---|
| Unsupported device/kernel | This build requires `SM-S928B` on `S928BXXU6EZJB` exactly. |
| Attempt fails cleanly | Retry within the 3-attempts-per-boot budget; a reboot resets it. |
| Phone freezes or reboots | Cold-boot again, respect the settle time, keep the failed run log from History. |
| Root disappears | Expected after a cold reboot (root is temporary). Soft reboot preserves it; re-run from the app or enable root-on-boot. |
| Manager says “update required” | You opened a manager for a different flavour than the one loaded this boot. |
| Root works, a module doesn't | Check the module's requirements in its manager; soft-reboot to re-walk the module lifecycle. |
| This app's root actions fail | Grant this app superuser access in the selected manager. |
| “Invalid auth token” from Shizuku | Delete the saved start token if unused, or replace it with your Shizuku build's token. |

For a bug report, export the affected run from **History** and include
the app version, firmware, selected flavour, last successful stage, and
whether the phone froze or rebooted. Review logs for personal
information before posting them publicly.

## Build from source

Build from the repository root (the directory containing `gradlew`).
Bundled payloads are already present; an ordinary APK build does not
rebuild drivers.

Requirements:

- JDK 25 to launch Gradle (checked-in daemon config selects it;
  Java/Kotlin compilation targets 21)
- Android SDK Platform **37**, Build-Tools **36.0.0**, NDK
  **28.2.13676358**, CMake **3.22.1**
- The included Gradle wrapper (first build needs internet)

```sh
# Linux/macOS — set sdk.dir in local.properties or export ANDROID_HOME first
sh ./gradlew :app:assembleDebug
```

```powershell
# Windows/PowerShell, with sdk.dir set in local.properties
.\gradlew.bat :app:assembleDebug
```

The debug APK lands at `app/build/outputs/apk/debug/app-debug.apk`.
`python3 tools/check_susfs_bundle.py` verifies the SUSFS bundle metadata
against the source archive and git provenance. Do not commit
`local.properties` or signing secrets. Release builds use
`:app:assembleRelease` with `KEYSTORE_FILE` / `KEYSTORE_PASSWORD` /
`KEY_ALIAS` / `KEY_PASSWORD` in the environment (or the ignored
`keystore/keystore.properties`); installing over an existing APK
requires the same signing key.

## Documentation

- [S24U reconstruction](docs/S24U-RECONSTRUCTION.md) — provenance,
  divergences from upstream, and the per-stage verification record.
- [SamTimer route record](docs/SAMTIMER-EZJB-ROUTE.md) — what the shipped
  CVE-2026-98260 bundle stages, how a run behaves, and the boot rules.
- [SamTimer porting guide](docs/SAMTIMER-S24U-PORTING-GUIDE.md) —
  generic template for porting this route to another S24 Ultra version.
- `docs/validate_susfs_manual-v4.sh` — SUSFS boot validator (above).

## Credits and licences

Only the licences actually required for the redistributed binaries are
included:

- **App (Apache-2.0)** — see [LICENSE](LICENSE). Based on the
  Apache-2.0 Root-My-Galaxy lineage ([BuSung-dev](https://github.com/BuSung-dev/Root-My-Galaxy),
  [rushiranpise/Next](https://github.com/rushiranpise/Root-My-Galaxy-Next),
  [xorpix/Ultra 1.4.18 base](https://github.com/xorpix/Root-My-Galaxy-Ultra));
  the SamTimer UMH port itself was developed for this device. The
  [Dtumss EZK1 fork](https://github.com/Dtumss/Root-My-Galaxy-Ultra) was a
  reference only and is never an updater/release source.
- **SUSFS companion (GPL-2.0)** — [inforcqb/susfs4ksu-for-lkm](https://github.com/inforcqb/susfs4ksu-for-lkm),
  Samsung adaptation. Notice and licence text:
  `app/src/main/assets/susfs/NOTICE.txt` +
  `app/src/main/assets/susfs/LICENSE-GPL-2.0.txt`; corresponding source in
  `backends/susfs/source.tar.gz` (pinned by
  `backends/susfs/build-manifest.json`; verify with
  `python3 tools/check_susfs_bundle.py`).
- **KernelSU payloads (GPL-3.0)** — official
  ([tiann/KernelSU](https://github.com/tiann/KernelSU)), Next, BakaSU,
  FinaSU and KowSU drivers/daemons, Samsung compatibility builds for this
  kernel. One shared licence text ships with the APK at
  `app/src/main/assets/licenses/GPL-3.0.txt`; exact revisions and
  checksums are in [docs/S24U-RECONSTRUCTION.md](docs/S24U-RECONSTRUCTION.md).
  SukiSU Nova is included under its upstream terms (its releases
  repository carries no licence file).

Reference-only material (consulted, not redistributed) needs no licence
file and is credited in the reconstruction doc. Shizuku is external and
not redistributed.
