# S24 Ultra EZJB port reconstruction (2026-12-15)

The original port trees lived in `/tmp/opencode` (tmpfs) and were lost
when the host rebooted. This reconstruction rebuilds both trees in
`~/s24u` from surviving references:

* **App** (`Root-My-Galaxy-Ultra`, base xorpix 1.4.18 `94e0b71`):
  EZK1 files from the Dtumss fork; EZJB exploit service, FinaSU flavour,
  catalog/runner/runtime wiring and root-path fixes recovered from the
  decompiled shipped APK (`~/s24u/recovered-stageD1/decompiled/`).
  The shipped APK pulled from the device is byte-identical to the
  preserved copy (`4d402911…`), so the decompile is authoritative.
* **LKM** (`~/s24u/susfs-src-rebuild`): pristine SUSFS source from the
  1.4.18 `backends/susfs/source.tar.gz`, the Payloads Samsung
  `lsm_hook.c` overlay, EZJB guards (patch-text refusal, lifetime init,
  6.1 shims), then v3c (tp_marker retain + verdict cache + self-heal),
  Stage B (KDP_NS show_pre), Stage C (kstat flags), Stage D/D.1
  (SELinux hide + mutation, timing equalizer).
* **Artifacts** (`~/s24u/recovered-stageD1/`): shipped Stage D.1 `.ko`
  (`ad375e14…`), shipped APK, reports, validator, Duck report, and the
  rebuilt module (`b63d9b9d…`, bundled as `moduleS24u`). Load
  failures found and fixed during verification: v1 `5f852dbf…`
  unresolved `ksu_lsm_hook_ready` (missing from the Payloads
  overlay); v2 `70e5525f…` panicked at toggle-enable in the pristine
  namespace scan (`sus_mount_refresh` → `d_path` fault on GKI-layout
  walk under KDP_NS) - the scan/new-mount recorder are now bypassed
  when the Samsung layout is detected at init, and hiding relies on
  `show_pre`'s verified accessors (the shipped build's scan behaved
  the same way in effect; its exact adaptation was not recoverable).

## Known divergences from the lost tree

* Rebuilt `.ko` hash/size differ (816,576 B vs 822,680 B shipped);
  138 undefined symbols vs 133 shipped. Functional verification is on
  the fresh-boot test, not byte equality.
* `SharedStagingNameTest` fails on the shipped work-dir name
  `/data/local/tmp/w` (no `rmgnext-` prefix) - the same failure the
  lost tree had; the name is device-verified from the shipped build.
* DF/AZHL bundle tests iterate the DF flavour subset (FinaSU excluded),
  matching the shipped catalog contents (no FinaSU DF/AZHL rows).
* `StagedResidue` catalog gains the bare `/data/local/tmp/w` entry the
  shipped catalog omitted.

## Verification

Fresh boot → root via app (SusFS toggle loads the rebuilt module) →
validator v4 `--test-mount-toggle` PASS=19, loader 137/137 resolved,
SELinux socket errno=22 spot-check, kstat diag counters healthy.
Timing equalizer fires (fchownat ~11µs vs ~1µs stock); cold-governor
synthetic probes still rank faccessat slower, as documented for the
shipped build - Duck's sustained batches are the arbiter. See
`susfs_stageD1_fix_report_SM-S928B_20261215.md` for the shipped
build's verified numbers.

## Stage E: SUSFS 2.4.0 (2026-12-15)

Ported the companion to upstream 2.4.0 (the 1.4.19 source delta is
only version strings, isolated-UID 90000 and SUS_KSTAT_MAX 256; the
priority ABI is unchanged). Bundled module `94465c09…` reports
`v2.4.0`; BakaSU priority verified via both the app tool and the
BakaSU CLI on 2.4.0. Rollback: tag `ezjb-rebuilt-stageD1-baseline`
in `susfs-src-rebuild`, previous bundle `b63d9b9d…` (v2.3.0).

Stage E.2 (2026-12-16): package→UID resolution for the priority
filter now walks from PID 1's fs root (`vfs_path_lookup`) instead of
the caller's mount namespace. BakaSU forks its ksud CLI in the
manager app namespace, where `/data/data` contains only the manager
package, so every manager-originated selection failed with
`-ENOENT` ("Operation failed", logcat `SuSFS error: -2`) while the
same CLI call from a global-namespace root shell succeeded. Bundled
module `de215563…` (140 symbols). Not a version issue.
Verified on fresh boot 2026-12-16: loader 140/140, BakaSU tap now
selects Hex Next Beta with no error (param configured=1), validator
PASS=19. FinaSU/SukiSU managers show "Not installed" under a BakaSU
kernel (flavour mismatch), so their taps need their own flavour
boot; the kernel fix is caller-namespace independent and covers
them. KowSU/official KernelSU have no SUSFS UI.

KernelSU-Next payload to 33765/UAPI7 (2026-12-16): rebuilt ksud
from `9dce8be9` + `samsung-compat-33765.patch` for android14-6.1
with all four `CONFIG_KSU_SAMSUNG_*` flags passed as make
arguments (including `NO_PATCH_TEXT=y`, mandatory on EZJB; setting
them only in `.config` silently drops them via stale auto.conf).
Pre-flight gate: no `stop_machine`/`__set_fixmap` imports,
`patch_text disabled` string, KDP/RKP/DEFEX compiled in,
`ksu_tp_marker_inc_reg_count` exported. Bundled ksud `6683839e…`;
verified on cold boot: kernel 33765-7, manager banner gone,
SUSFS 140/140, validator PASS=19. Earlier variants without
`NO_PATCH_TEXT` deadlocked in `stop_machine` (`copy_to_kernel_nofault`
into RKP .rodata, TZBSP WDT) at UMH exec stage. Rollback asset:
`eb7b8976…` (33355/UAPI5) in `recovered-stageD1/`.

Stage E.3 (2026-12-16): advertise
`CONFIG_KSU_SUSFS_PRIORITY_UID_FILTER` in enabled features
(`34b8292d…`). Upstream 2.4.0 omits it, so capability-gated
managers hid their priority section. Verified via BakaSU Dynamic
Manager: FinaSU becomes "Working" under the BakaSU kernel with no
reboot (its "Kernel update required" banner is the UAPI 7-vs-6
manager/kernel mismatch, not SUSFS), and after E.3 its
"App UID detection blocking" section appears and applies with a
kernel-acknowledged receipt. Note FinaSU sends one package per
supercall, so a multi-app selection collapses to the last app
under replace semantics (kernel handles a comma-joined list as
configured=2, verified via CLI). E.3 fresh boot needed a manual
first load after a transient app root-check failure; validator
PASS=19 after the usual logcat-bind cleanup.

Official KernelSU payload to 32773/UAPI7 (2026-12-16): same
recipe — tiann `861089b5` + `samsung-compat-32773.patch`, DDK
android14-6.1, Samsung flags incl. `NO_PATCH_TEXT` as make args,
5-point pre-flight gate passed. Bundled ksud `7a06a8b4…`;
verified on cold boot: kernel 32773-7, banner gone,
`root_lookup=1` (priority auto mode now engages — the old 32525
payload lacked `ksu_is_uid_granted_root`), SUSFS 140/140,
validator PASS=19. Rollback asset `a6db5b9d…` (32525/UAPI2) in
`recovered-stageD1/`. All six flavour payloads now verified on
native boots (BakaSU 35308-6 baseline, FinaSU 33428-7,
KernelSU-Next 33765-7, KowSU 32800-7, SukiSU 35189-7,
official 32773-7).
