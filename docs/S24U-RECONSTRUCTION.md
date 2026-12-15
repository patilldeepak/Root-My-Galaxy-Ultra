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
  rebuilt module (`70e5525f…`, bundled as `moduleS24u`; v1
  `5f852dbf…` failed to load with one unresolved symbol -
  `ksu_lsm_hook_ready`, missing from the Payloads overlay).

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
validator v4 `--test-mount-toggle` PASS=19, loader symbol resolution,
timing spot-checks. See `susfs_stageD1_fix_report_SM-S928B_20261215.md`
for the shipped build's verified numbers.
