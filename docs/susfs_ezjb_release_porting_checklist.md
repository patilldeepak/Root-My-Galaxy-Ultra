# SUSFS Port Release, Packaging & Firmware Porting Checklist (`SM-S928B` / `6.1.162`)

## 1. Release Baseline Metadata

* **Device:** Samsung Galaxy S24 Ultra (`SM-S928B`)
* **Verified Firmware / Kernel:** `S928BXXU6EZJB` (`6.1.162-android14-11-34343818-abS928BXXU6EZJB`, `CONFIG_KDP_NS` enabled)
* **Stack:** KernelSU-Next core + SUSFS companion LKM (`ksu_susfs` v2.3.0)
* **Release Artifact (Stage D.1 stripped):**
  * **SHA256:** `ad375e147fb269f7e10bf201369205f6af810d8bc7ca66ce8f7f83546b9b8455`
  * **Size / Symbols:** `822,680` bytes · `133/133` symbols resolved
  * **Git Commits (`rmg-ultra`):** Stage D.1 `b84d445` (rollback baselines: Stage D `03a7db7` / `13528d5c…`, Stage C `d0cba55` / `bab093f4…`, Stage B `45dd7a2` / `d9507551…`)

### Key Fixes Included in This Release

1. **`sus_kstat` Tracepoint Delivery:** Retains `tp_marker` refcount (`ksu_tp_marker_inc_reg_count`), caches per-UID umount verdicts from sleepable LSM `getattr`, and self-heals `SYSCALL_WORK_SYSCALL_TRACEPOINT` on the calling task.
2. **`sus_kstat` Full-Clone CLI (`0xfff`):** `CMD_SUSFS_UPDATE_SUS_KSTAT` (`0x55571`) inspects `info.flags` for `KSTAT_SPOOF_NLINK | KSTAT_SPOOF_SIZE` so `ksu_susfs update_sus_kstat_full_clone` sets `flags=0xfff` and spoofs `st_size` without `/proc` workarounds.
3. **`sus_mount` Samsung `CONFIG_KDP_NS` Support:** Uses verified `6.1.162` `show_mountinfo` accessors (`seq_file->private` `+0x80`, `real_mount` pointer indirection `ldr [vfsmount, +0x40]`, `mnt_parent` `+0x10`, `mnt_id` `+0x144`, `mnt_devname` `+0xa8`) with nofault getters—eliminating the `hide_sus_mnts_for_non_su_procs 1` kernel panic.
4. **SELinux Netlink Socket & `setprocattr` Context Hiding:** Filters hidden root-framework types (`u:r:ksu:`, `:ksu_file:`, `:zygisk_file:`, `:magisk_file:`, `:lsposed_file:`) for app callers (`uid >= 10000`, non-root): `inode_setxattr` returns `-EINVAL` directly, while `selinux_setprocattr` mutates the first type letter in place (`ksu→zsu`, `ksu_file→zsu_file`, `zygisk→yygisk`, `magisk→zagisk`, `lsposed_file→zsposed_file`; all verified absent from live policy) so stock SELinux rejects it through the identical parse path and timing as a genuinely absent type.
5. **`faccessat` / `fchownat` Timing Equalization:** Compensates for KernelSU-Next core's Samsung sucompat kprobe on `__arm64_sys_faccessat` (~5–7 µs) via an empty `__arm64_sys_fchownat` kprobe + calibrated busy-wait (`fchownat_spin_ns` = `5.5 µs`). The `selinux_setprocattr` path needs no spin-wait since Stage D.1 (DVFS-proof mutation, above).

---

## 2. Pre-Tag Verification Checklist

Complete every item on a clean cold boot before tagging the release:

* [ ] **Strict CLI Validator Pass (v4.1):** Confirm `/data/local/tmp/validate_susfs_manual-v4.sh` is the fixed v4.1 copy (Section 7 running under `$APP_UID`, no legacy `/proc/susfs_kstat` fallback) and run:
  ```bash
  adb shell su -c "sh /data/local/tmp/validate_susfs_manual-v4.sh 11620 --test-mount-toggle"
  ```
  *Confirm:* Exit code `0`, `PASS=19 | WARN=0 | FAIL=0`, Section 6 prints `[flags=0xfff]`, and the 50× `mountinfo` stress loop completes without rebooting.
* [ ] **Userspace Hygiene (Before Detector Scan):**
  * Ensure `/data/media/0/Android/data/org.frknkrc44.hma_oss` and `/data/media/0/Android/data/moe.shizuku.privileged.api` are removed.
  * Keep persistent benign utility apps (`Traffic Light`, `Essentials`, `SU_IMD`, `wmkeyboard`) out of the HMA-OSS blacklist so they don't trigger `getpriority(PRIO_USER)` mismatches, and force-stop `org.frknkrc44.hma_oss` after UI edits.
  * Disconnect USB, disable USB/Wireless Debugging, and stop `adbd` (`setprop ctl.stop adbd; setprop sys.usb.config mtp`).
* [ ] **Live Detector Pass (Idle Device):** Force-stop and relaunch **Duck Detector** (and **Native Detector**) with `hide_sus_mnts_for_non_su_procs 1` active.
  *Confirm:* `Danger: 0`, **Native Root** (`faccessat` `< 7000/10000`), **SELinux** (`CLEAR`, incl. `ksu_types timing (setprocattr)` near 50/50), **Mount** (`CLEAR`), **ADB Runtime** (`CLEAR`), **Dangerous Apps** (`CLEAR`), and **TEE** (`CLEAR`).
* [ ] **Daily App Sanity:** Launch primary banking/UPI apps and confirm normal startup with `/data` visible in app-domain `mountinfo`.
* [ ] **Kernel Log & Uptime Check:** Confirm `dmesg` has zero RKP/KDP violations, kCFI failures, or panics, and SystemUI remains alive on the same boot.

---

## 3. Packaging & Git Tagging Checklist

* [ ] **Verify Asset Integrity:** Confirm the bundled `.ko` inside `rmg-ultra` matches the Stage D.1 SHA256:
  ```bash
  sha256sum rmg-ultra/app/src/main/assets/susfs/*.ko
  # Expected: ad375e147fb269f7e10bf201369205f6af810d8bc7ca66ce8f7f83546b9b8455
  ```
* [ ] **Clean Workspace:** Confirm both the companion LKM source repo (`build-v4`) and `rmg-ultra` have no untracked temp files, `boot_ezjb.img`, or `vmlinux_ezjb.elf` dumps committed.
* [ ] **Build Release / Signed APK:**
  ```bash
  cd rmg-ultra && ./gradlew assembleRelease
  ```
* [ ] **Tag Both Repositories:**
  ```bash
  git tag -a v1.0-ezjb-6.1.162-susfs-stageD1 -m "SM-S928B EZJB 6.1.162: full SUSFS LKM Stage D.1 (kstat full_clone + KDP_NS sus_mount + SELinux socket hide + DVFS-proof setprocattr mutation + faccessat timing equalization)"
  ```
* [ ] **Archive Release Bundle:** Store the tagged APK, stripped Stage D.1 `.ko`, SHA256 manifest, and `validate_susfs_manual-v4.sh` (v4.1) together so any future rebuild can be verified against the exact same harness.

---

## 4. Porting Guide: Other S24 Ultra `6.1.162` Firmwares (e.g., `EZK1`)

When porting this working `EZJB` (`34343818`) release to another Galaxy S24 Ultra `6.1.162-android14-11` firmware such as **`EZK1`**:

### What Usually Stays the Same

* **Kernel KMI & Module ABI:** Same `6.1.162-android14-11` KMI, so the Stage D.1 stripped `susfs_guard_lkm.ko` (`ad375e14…`) is normally reusable **without recompiling**, provided the `CONFIG_KDP_NS` struct offsets below have not shifted.
* **SUSFS Core Fixes:** The `tp_marker` refcount retention, per-UID verdict cache, LSM self-heal, `CMD_SUSFS_UPDATE_SUS_KSTAT` `0xfff` flag check, and SELinux `inode_setxattr`/`selinux_setprocattr` filters are firmware-independent across `6.1.162`.

### What Must Be Updated / Verified

1. **Exploit Target Offsets (`98260`):**
   * `EZIF`, `EZJ1`, `EZJB`, and `EZJD` share kernel build `34343818`.
   * On **`EZK1`**, the three `98260` exploit target addresses are shifted by **`+0x1c`** relative to `34343818`. Update the exploit target profile/binary for the new firmware build string.
2. **Firmware / Build-String Matcher:**
   * Add the new build ID (e.g., `S928BXXU...EZK1` and its kernel build number) to the APK's target-matching config so the loader recognizes the device and activates root + SUSFS automatically.
3. **Quick `CONFIG_KDP_NS` Offset Sanity Check (Mandatory Before Enabling `sus_mount`):**
   * Dump the target firmware's stock `boot.img`, reconstruct `vmlinux.elf` via `vmlinux-to-elf`, and disassemble `show_mountinfo` and `show_vfsmnt`:
     ```bash
     llvm-objdump -d --disassemble-symbols=show_mountinfo vmlinux_target.elf | head -n 50
     ```
   * Verify all five offsets still match `EZJB`:
     * `seq_file->private`: `+0x80`
     * `real_mount(vfsmount)`: `ldr [x1, #0x40]`
     * `mnt_parent`: `+0x10`
     * `mnt_id`: `+0x144`
     * `mnt_devname`: `+0xa8`
   * **If all 5 match:** Reuse Stage D.1 `.ko` directly and run `validate_susfs_manual-v4.sh <APP_UID> --test-mount-toggle` on a clean boot.
   * **If any offset shifted:** Update the corresponding offset in the companion LKM, rebuild, and re-run Stage A (dry-run log) → Stage B (50× stress) before enabling `hide_sus_mnts_for_non_su_procs 1`.
4. **Calibrated Spin-Wait Tunables Check (If Porting to Different Clocks / SoC):**
   * On `SM8650` (`SM-S928B`), only `fchownat_spin_ns` (`5.5 µs`, wall-time) remains tuned for `EZJB` — re-check `kernelSuSyscallTiming` on another SoC/clock and adjust if it drifts toward the `7000/10000` cutoff. `selinux_hide_spin_ns` (`12.4 µs`) now applies only to the `inode_setxattr` NETLINK path, not to setprocattr timing.
   * `selinux_setprocattr` is DVFS-proof since Stage D.1 (in-place mutation, stock parse path), so `ksu_types timing with invalid types (setprocattr)` stays near 50/50 under throttling on any clock — no tunable to adjust there. One porting caveat: verify the mutated type names (`zsu`, `zu`, `zagisk`, `yygisk`, `zsu_file`, `yygisk_file`, `zagisk_file`, `zsposed_file`) are also absent from the target firmware's policy binary before reusing the `.ko`.