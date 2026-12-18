# Porting the SamTimer route to a new S24 Ultra version — template

Generic template for adding a new S24 Ultra model/firmware to this app, for
the **SamTimer CVE-2026-98260 UMH (`umhpipe`) temporary-root route only**.

Copy this file per target (suggested name:
`docs/ports/<MODEL>-<INCREMENTAL>.md`), fill every table from measurements
of that exact build, and keep the copy with the port's evidence. Nothing in
this template is a substitute for a measurement: every placeholder must be
replaced with a value derived from the target's own artifacts, and a value
copied from another build is a failed gate, not a shortcut.

Out of scope for this guide: other devices and codenames, bootloader
unlock / permanent boot flashing, and any other exploit route. Untracked
research kept outside this repository is not part of a port.

## 1. invariants — hold for every version

- **Temp root only.** Locked bootloader is fine; a cold reboot removes
  root (re-run from the app). Never require or perform a boot-image flash.
- **One identity per bundle.** A payload is valid only for the exact
  tuple in §3. `FirmwareRequirement.matches()` is fail-closed (model,
  device, incremental, full kernel release, SDK, ABI, page size,
  `aarch64`). A shortened kernel string (`6.1.162`) is never a match for a
  bundled payload.
- **Same build number ≠ same binary.** Two builds can share
  `34343818` and differ in the `ab<MODEL>…` suffix, symbols and offsets.
  Treat every model + incremental pair as a new port until proven
  otherwise.
- **One backend per boot; attempts are budgeted.** Use the profile's
  `ExploitRoutePolicy` (EZK1/EZJB bundles use `attempts = 1`,
  `p0OffsetCache = false`, `prefersShellTransport = true`) plus the app's
  per-boot attempt guard. A failure that parks the payload is terminal
  for that boot: cold-reboot before retrying.
- **Evidence before claims.** No "ported/tested" wording until the §9
  matrix passes on a native boot of that exact identity.
- **Rollback first.** Preserve the previous APK, assets and module
  before replacing anything; keep the same signing key.

## 2. validated examples (reference only — do not reuse their values)

| Model | Device | Incremental | Full kernel release | Bundle |
|---|---|---|---|---|
| `SM-S928W` | `e3q` | `S928WVLU6EZK1` | `6.1.162-android14-11-34343818-abS928USQU6EZK1` | `assets/ezk1/`, 1 profile |
| `SM-S928B` | `e3q` | `S928BXXU6EZJB` | `6.1.162-android14-11-34343818-abS928BXXU6EZJB` | `assets/ezjb/`, 1 profile per flavour |

Both are SDK 37, `arm64-v8a`, 4 KiB pages. A new target that differs in
any field is a new port even when the table otherwise looks identical.

## 3. identity record (fill first; gates derive from this)

| Field | Value | Source (exact artifact/command) |
|---|---|---|
| Model (`Build.MODEL`) | `<SM-S928?>` | device snapshot |
| Device codename (`Build.DEVICE`) | `<e3q or actual>` | device snapshot |
| Firmware incremental | `<…>` | `ro.build.version.incremental` |
| Full kernel release (`uname -r`) | `<…>` | device snapshot |
| Kernel base / KMI (e.g. `android14-6.1`) | `<…>` | kernel release + config |
| SDK / ABI / page size / machine | `<…>` | device snapshot |
| SELinux | `enforcing` (record actual) | device snapshot |
| Bootloader state recorded | `<locked/unlocked — record, route must work locked>` | — |

## 4. artifact preservation (host-side, before any device run)

Preserve the exact-build chain under `~/s24u/<port>/artifacts/` (outside
the APK) and hash it. Durable copies must be byte-identical to sources;
never overwrite an original.

| Artifact | Path | Bytes | SHA-256 |
|---|---|---:|---|
| Kernel config | `<…>.config` | | |
| Raw kernel image | `kernel-chain/kernel.bin` | | |
| Rebuilt `vmlinux.elf` (tool + invocation recorded) | `kernel-chain/vmlinux.elf` | | |
| Firmware/boot source used for extraction | `<…>` | | |

Manifest (verify before trusting any derivation):

```sh
cd ~/s24u/<port>/artifacts && sha256sum -c SHA256SUMS.txt
```

Record also: extraction tool + version + invocation, symbol count of the
ELF, entry point, and where the originals live. If an original was not
retained (e.g. only the extracted image survives), say so in the record.

## 5. host-side derivation record

Every constant the payload or a patched module uses gets one row:
derived from **this** build's ELF/BTF/config, with a second independent
cross-check. No row may cite another build as its source.

| # | Constant/symbol | Value | Derived from (artifact + method) | Cross-check | Pass? |
|---|---|---|---|---|---|
| 1 | | | | | |
| … | | | | | |

Notes learned the hard way:

- KASLR slide is per-boot; link-time addresses are never used at runtime
  without the slide. Record how the payload validates the slide.
- Sizes/offsets that look like another build's (e.g. another model's
  `input_dev` size) are a warning sign, not a shortcut — remeasure.
- BTF may be readable only on host via the matching DDK/GKI tree; confirm
  sizes against the preserved ELF before trusting GKI headers.

Kernel config gates to record from the exact config (fill measured
values; wrong assumptions here invalidate module work):

| Config key | Measured | Why it gates the port |
|---|---|---|
| `CONFIG_KDP_NS` | | Samsung namespace layout; LKM walks/scans |
| `CONFIG_MODVERSIONS` | | `__versions` CRCs gate module loads |
| `CONFIG_MODULE_SIG*` | | signature enforcement on loads |
| `CONFIG_CFI_CLANG` (+ permissive?) | | indirect-call checks on loaded code |
| `CONFIG_STATIC_USERMODEHELPER*` | | whether UMH helpers can run at all |
| Page size / `CONFIG_ARM64_…` size variants | | struct layouts |

## 6. payload build record (SamTimer binary)

| Item | Value |
|---|---|
| Payload source tree + commit | |
| Target identity (§3 tuple) | |
| Compiler / NDK / flags, `umhpipe` launch shape | |
| Constants embedded (each traced to a §5 row) | |
| `uhexec` + `umh_action.sh` provenance; manager-package placeholder | |
| Output size / SHA-256 (per file) | |

Launch shape is part of the exploit surface: test the binary exactly as
the app launches it (direct launch with merged stdout, as shipped). Any
change to detachment/redirection needs its own gate evidence — it has
panicked the kernel or failed gates in the past when changed casually.

Terminal-signal semantics (record the exact strings for the new build):
success parks with its own lines; the park-failure marker
(`parking without reap (zombie held)` on EZJB) must be treated as an
immediate failed run, never polled to the deadline.

## 7. KernelSU flavour rebuild record (one row-set per flavour)

The exploit binary is common per firmware; `ksud` differs per flavour.
One flavour per boot — never mix a daemon/module pair across flavours.

| Field | Value |
|---|---|
| Flavour (`KernelSuFlavor` id / manager package) | |
| Upstream repo + exact commit | |
| Samsung compatibility patch (named file + revision) | |
| DDK image/tag (e.g. `android14-6.1`) | |
| Build flags **passed as make arguments** | |
| Pre-flight gate result (list below) | |
| Daemon version / UAPI, embedded `.ko` `vermagic` | |
| APK size / SHA-256; manager version it pairs with | |

Pre-flight gate (all must pass before staging):

- No `stop_machine` / `__set_fixmap` imports in the built module.
- `patch_text disabled` present (`NO_PATCH_TEXT` as a make argument was
  mandatory on EZJB; setting Samsung flags only in `.config` silently
  drops them via a stale `auto.conf` — pass them to `make`).
- Samsung KDP/RKP/DEFEX compatibility compiled in.
- Required marker exports present (e.g. `ksu_tp_marker_inc_reg_count`).
- Manager/kernel UAPI pair recorded; a manager "update required" banner
  from a *different* flavour's boot is not a failure of this port.

## 8. SUSFS companion record (only if in scope for the port)

| Item | Value |
|---|---|
| SUSFS source archive + commit; Payloads overlay revision | |
| Samsung guards/shims revalidated for this layout (§5) | |
| Undefined symbols: total / resolved at load | |
| Built `.ko` size / SHA-256; `bundle.json` updated | |
| Validator expectation (`PASS=17`, `PASS=19` with mount toggle) | |

Rebuilds are judged by fresh-boot functional verification (loader
resolved count, validator, toggle), never by byte equality with another
build's module.

## 9. app integration checklist

- [ ] New `FirmwareRequirement` added beside the existing identities;
      refusal text updated to name the new exact tuple.
- [ ] Assets under `app/src/main/assets/<tag>/` (exploit, `uhexec`,
      action script, one `ksud` per flavour) — never reuse another
      tag's files.
- [ ] Catalog constants (size + SHA-256 for every asset) and one
      `TargetProfile` per flavour (`profileId`, `flavor`,
      `kernelSuVersion`, `firmware = …`); `load()` verifies **every**
      asset of the new tag.
- [ ] `stage()` copies the profile's *own* exploit + ksud (staging the
      EZK1 pair for an EZJB run broke publishing before).
- [ ] Staging paths and clean-up added for the new tag (work dir,
      ksud paths, residue sweep entries) and kept out of other devices'
      text.
- [ ] Action script: manager-package placeholder replaced per flavour;
      empty `--package-name` behaviour rechecked (it avoids the
      late-load step force-stopping/reopening the manager).
- [ ] Tests: snapshot matching, refusal text, asset verification,
      staging residue, account of attempts-per-boot.
- [ ] Docs: README support table + credits updated only after §10
      passes; updater stays disabled until this project's own release
      channel exists.

## 10. device test matrix (fresh native boot per row)

Cold-boot, wait for the settle window (~3 min), start Shizuku as shell,
then one attempt budget exactly as the profile declares. Record
`boot_id` before and after every run; if it changed, collect the
persisted log before doing anything else.

| Flavour | Clean boot root (`su` → manager) | Enforcing restored | Manager “Working” | Soft reboot stays rooted | SUSFS validator | Cold reboot clears root |
|---|---|---|---|---|---|---|
| official | | | | | | |
| Next / BakaSU / FinaSU / KowSU / SukiSU | | | | | | |

Also record per run: firmware tuple seen, attempt #, last successful
stage, park/failure line, freeze/reboot observed, and the exported log
id. A clean failure within budget may be retried only within the
profile's attempt allowance; a parked/frozen boot must be cold-rebooted.

## 11. go / no-go gates (all required before the profile is selectable)

- [ ] §3 identity measured on the physical target; §4 hashes verified.
- [ ] §5 every constant derived from this build, cross-checked.
- [ ] §6 payload built for this tuple; launch shape unchanged/unproven
      changes gated.
- [ ] §7 pre-flight gate passed for every shipped flavour.
- [ ] §8 (if shipped) loader fully resolved; validator PASS on a
      native boot.
- [ ] §9 `load()` rejects tampered assets; wrong-identity refusal
      verified on a non-matching snapshot.
- [ ] §10 matrix green on native boots, incl. soft-reboot survival and
      cold-reboot cleanup.
- [ ] Rollback APK/assets preserved; previous bundle still installable.

Any unchecked gate ⇒ the port stays a record, not a selectable profile.

## 12. appendix — copy-paste port record

```markdown
# <MODEL> <INCREMENTAL> SamTimer port record

## Identity
| Field | Value |
|---|---|
| Model / device / incremental | |
| Full kernel release | |
| SDK / ABI / page size | |

## Artifacts (SHA256SUMS verified: yes/no)
| Artifact | Bytes | SHA-256 |
|---|---|---|
| config / kernel.bin / vmlinux.elf | | |

## Derivation (summary + link to full table)
- Constants derived: <n>, all from this build: yes/no

## Payload build
- Source/commit, launch shape, output hashes:

## Flavours (one block each)
- <flavour>: upstream commit, patch, DDK, make args, UAPI, hashes,
  pre-flight gate result:

## App integration
- FirmwareRequirement / profiles / assets / tests changed:

## Device matrix
- Per-flavour native-boot results, attempts used, freeze/reboot notes:

## Gates
- [ ] §11 all passed   Date / boot ids:
```

## 13. appendix — Kotlin integration sketch (adapt names, never values)

```kotlin
val <tag> = FirmwareRequirement(
    model = "<MODEL>",
    device = "<device>",
    incremental = "<INCREMENTAL>",
    kernelRelease = "<full uname -r>",
    sdk = <SDK>,
    abi = "arm64-v8a",
    pageSize = <PAGE_SIZE>,
)

// one TargetProfile per flavour, mirroring Ezk1Catalog:
// profileId = "<tag>-<model>-<flavour-id>", exploit + ksud artifacts
// hash-pinned, routePolicy shared, firmware = <tag>.
```

## 14. appendix — proven pitfalls to re-check on every port

- Matching on a short kernel version admits the wrong binary.
- Samsung flags set only in `.config` can vanish via stale `auto.conf`.
- Staging another bundle's exploit/ksud pair fails verification — or
  worse, passes size checks and loads the wrong flavour.
- Manager UAPI banners reflect flavour mismatch, not port failure.
- The parked holder must be sheltered (root cgroup) or soft reboot
  kills temp root; never stop Shizuku or the parked process mid-run.
- Trace-buffer and other sysfs writes are part of the run shape;
  record their results instead of discarding them.
- Missing symbols in a module table must be derived from this build's
  ELF and cross-checked for full coverage — a partial table is a
  failed gate.
