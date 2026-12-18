# SamTimer route on this device — what ships and how a run behaves

Record of the **CVE-2026-98260 (SamTimer `umhpipe`) temporary-root route** as
it is wired in this app for the two validated S24 Ultra identities. It
describes only what the shipped code and assets do; it is not an exploit
write-up and contains no debug material.

Sources: `app/src/main/java/dev/busung/s25uroot/Ezk1Port.kt`,
`Ezk1Catalog.kt`, `EzjbRootService.kt`, `Ezk1Runner.kt`, `Ezk1BootGuard.kt`,
`StagingSweep.kt`, the bundled `assets/ezjb/` and `assets/ezk1/` files, and
the README. Where a statement comes from the README rather than the code it
is marked *(README)*.

## 1. Identities this route is gated on

| Bundle | Model | Incremental | Full kernel release |
|---|---|---|---|
| `assets/ezk1/` | `SM-S928W` | `S928WVLU6EZK1` | `6.1.162-android14-11-34343818-abS928USQU6EZK1` |
| `assets/ezjb/` | `SM-S928B` | `S928BXXU6EZJB` | `6.1.162-android14-11-34343818-abS928BXXU6EZJB` |

Both require SDK 37, `arm64-v8a`, 4 KiB pages, `aarch64`, Samsung
manufacturer. `FirmwareRequirement.matches()` is fail-closed; a shortened
kernel version is never a match.

## 2. What ships per bundle

| File | Purpose |
|---|---|
| `libtimer-umhpipe` | the SamTimer payload for this exact identity (common to all flavours of one firmware) |
| `uhexec` | helper the payload uses |
| `umh_action.sh` | UMH action script; the manager-package placeholder is rewritten per run |
| `ksud` (+ one per flavour: `ksud-next`, `ksud-baka`, `ksud-fina`, `ksud-kow`, `ksud-sukisu`) | KernelSU daemon/driver for the chosen flavour |

Every asset is size- and SHA-256-pinned in `Ezk1Catalog`, and `load()`
verifies the bytes of all of them before any profile is selectable. A run
stages **its own profile's** exploit and `ksud` — never another bundle's pair.

## 3. Run shape (EZJB, `EzjbRootService`)

1. The Shizuku user service must be `shell` (uid 2000) or root; otherwise the
   run refuses.
2. If the module is already live (`/proc/modules` line starting with
   `kernelsu `), the run returns success without doing anything.
3. Staging into `/data/local/tmp/w`:
   `libtimer-umhpipe`, `uhexec`, `umh_action.sh` (manager placeholder
   replaced), and the flavour `ksud` to **both**
   `/data/local/tmp/ksud-s25u-kdp` and `/data/local/tmp/.ksud-stage`.
4. The run writes `65536` to `/sys/kernel/tracing/buffer_size_kb` and logs
   the result (a failed write is a warning, not a stop).
5. Launch is the shipped direct form — `libtimer-umhpipe umhpipe` with the
   work directory as cwd and stderr merged into stdout. The launch shape is
   part of the payload's exploit surface: detaching/redirection variants were
   tried and either panicked the kernel or failed the payload's gates, so
   they are not used.
6. A tail thread streams the payload's output into the run log.
7. Success is judged by the module going live, not by the process exit code.

### Terminal signals

| Signal | Meaning | Handling |
|---|---|---|
| `[+] umhpipe done; parking` | payload finished, holder parked | wait for the module to go live |
| `parking without reap (zombie held)` | a terminal failure gate fired inside the payload | fail the run immediately — do not poll to the deadline |
| module live (`kernelsu ` in `/proc/modules`) | KernelSU driver loaded | success; the exploit process stays parked |

Deadline for the module going live: 300 s. On success the run logs
“exploit left parked (do not force-stop)”.

## 4. What the UMH action does (`assets/ezjb/umh_action.sh`)

```sh
unshare -m sh -c '
  mount --bind /data/local/tmp/ksud-s25u-kdp /system/bin/logcat
  /system/bin/logcat --version
  /system/bin/logcat late-load --allow-shell --package-name ""
'
```

The chosen flavour's `ksud` is bind-mounted over `logcat` inside a private
mount namespace and the KernelSU **late-load** is run from it, so the driver
is installed by the manager's own daemon. The `--package-name` is passed
empty on purpose: the late-load's final step would otherwise force-stop and
reopen the manager app. Output goes to `/data/local/tmp/w/umh-kdp.log`.

This route never writes credentials — it is a UMH chain, so the Samsung
KDP/RKP/DEFEX cred protections are not involved *(README)*.

## 5. Budgets and boot rules

- **Attempts per boot:** `Ezk1BootGuard.MAX_ATTEMPTS = 3`, tracked against
  `Settings.Global.BOOT_COUNT` in a receipt file; a reboot resets it.
- **Route policy** (`Ezk1Catalog.route`): `attempts = 1`,
  `p0OffsetCache = false`, `prefersShellTransport = true` — the payload runs
  from a shell context only.
- **Settle window:** the app enforces ~3 minutes after boot before launching
  *(README)*.
- **One backend per boot:** switching flavours needs a full reboot.
- **Soft reboot keeps root:** the parked holder is sheltered into the root
  cgroup (SUSFS activation and the soft-reboot keeper), outside the service
  cgroup that userspace teardown kills. Never force-stop the app mid-run.
- **Staging residue:** `StagingSweep` removes what a run leaves behind when a
  shell is already available; it reports `NoShell` rather than starting one.

## 6. Flavours

One `ksud` per flavour, one profile per flavour; the manager must match the
flavour and UAPI. See the README table for the bundled driver versions and
upstream manager links. A “Kernel update required” banner in a manager means
a different flavour's kernel is loaded, not that the route failed.

## 7. Known porting facts (recorded, not re-verified here)

- The reference project reports that `EZIF`, `EZJ1`, `EZJB` and `EZJD` share
  kernel build `34343818`, and that on `EZK1` the three `98260` target
  addresses are shifted by `+0x1c`. This app ships a separate `ezk1` bundle
  for `SM-S928W`, consistent with that; the offsets themselves are not
  re-derived in this repository.
- Same build number does **not** mean same binary: every model + incremental
  pair is a new port. The procedure is in
  [SAMTIMER-S24U-PORTING-GUIDE.md](SAMTIMER-S24U-PORTING-GUIDE.md).

## 8. Deliberately not included

Payload internals, per-run logs, calibration dumps and any other exploit
route's material are not part of this repository's documentation. Verification
evidence for the shipped modules lives in
[S24U-RECONSTRUCTION.md](S24U-RECONSTRUCTION.md).
