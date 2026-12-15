#!/system/bin/sh
# Manual SUSFS Port Validation Suite (v4.1) — Galaxy S24 Ultra (SM-S928B / 6.1.162 EZJB)
# Usage:
#   su -c "sh /data/local/tmp/validate_susfs_manual-v4.sh [APP_UID] [--test-mount-toggle]"
#
# Options:
#   APP_UID              Optional non-root-granted app UID (e.g., 11620 or 10270).
#                        Auto-detects a suitable app UID if omitted.
#   --test-mount-toggle  Opt-in test for `hide_sus_mnts_for_non_su_procs 1` + 50x mountinfo
#                        stress loop (safe on Stage B+ KDP_NS-patched LKM builds; omitted by
#                        default so older unpatched builds cannot panic unexpectedly).
#
# Exit code: 0 = ALL REQUIRED CHECKS PASSED, 1 = ONE OR MORE FAILURES

PASS=0
FAIL=0
WARN=0

ok()   { PASS=$((PASS + 1)); echo "[PASS] $1"; }
fail() { FAIL=$((FAIL + 1)); echo "[FAIL] $1"; }
warn() { WARN=$((WARN + 1)); echo "[WARN] $1"; }
info() { echo "[INFO] $1"; }

ORIG_UNAME_R="$(uname -r)"
ORIG_UNAME_V="$(uname -v)"
TMP_DIR="/data/local/tmp/susfs_val_$$"
SUSFS_BIN=""
MODE="none"
APP_UID=""
TEST_MOUNT_TOGGLE=0

for arg in "$@"; do
  case "$arg" in
    --test-mount-toggle)
      TEST_MOUNT_TOGGLE=1
      ;;
    [0-9]*)
      APP_UID="$arg"
      ;;
    -h|--help)
      echo "Usage: su -c \"sh $0 [APP_UID] [--test-mount-toggle]\""
      exit 0
      ;;
    *)
      warn "Ignoring unrecognized argument: $arg"
      ;;
  esac
done

cleanup() {
  if [ "$MODE" = "bin" ] && [ -n "$SUSFS_BIN" ]; then
    "$SUSFS_BIN" set_uname "$ORIG_UNAME_R" "$ORIG_UNAME_V" >/dev/null 2>&1
  fi
  umount -l "$TMP_DIR/kstat_target" >/dev/null 2>&1
  rm -rf "$TMP_DIR"
}
trap cleanup EXIT INT TERM

echo "======================================================"
echo " Manual SUSFS Port Validation v4 (SM-S928B / 6.1.162) "
echo "======================================================"

# --- 1. Root, Kernel & Target App UID Setup ---
if [ "$(id -u)" -eq 0 ]; then
  ok "Running as root (uid=0)"
else
  fail "Must run as root (run with: su -c 'sh $0')"
  exit 1
fi

mkdir -p "$TMP_DIR" && chmod 755 "$TMP_DIR"

info "Kernel: $ORIG_UNAME_R"
info "Uptime: $(uptime 2>/dev/null || cat /proc/uptime)"
case "$ORIG_UNAME_R" in
  6.1.162-android14-*) ok "Kernel matches target 6.1.162-android14 KMI" ;;
  *) warn "Kernel ($ORIG_UNAME_R) differs from expected 6.1.162-android14-*" ;;
esac

if [ -z "$APP_UID" ]; then
  for pkg in com.android.chrome com.sec.android.app.popupcalculator com.android.calculator2 com.google.android.gm; do
    UID_CAND="$(pm list packages -U "$pkg" 2>/dev/null | head -n 1 | sed -n 's/.*uid:\([0-9]*\).*/\1/p')"
    if [ -n "$UID_CAND" ] && [ "$UID_CAND" -ge 10000 ] 2>/dev/null; then
      APP_UID="$UID_CAND"
      info "Auto-selected app UID $APP_UID ($pkg)"
      break
    fi
  done
fi

if [ -z "$APP_UID" ]; then
  UID_CAND="$(pm list packages -U -3 2>/dev/null | head -n 1 | sed -n 's/.*uid:\([0-9]*\).*/\1/p')"
  if [ -n "$UID_CAND" ] && [ "$UID_CAND" -ge 10000 ] 2>/dev/null; then
    APP_UID="$UID_CAND"
    info "Auto-selected 3rd-party app UID $APP_UID"
  fi
fi

if [ -z "$APP_UID" ]; then
  APP_UID="2000"
  warn "Could not auto-detect an app UID; falling back to UID 2000 (may be gate-exempt)"
else
  ok "Testing unprivileged probes under app UID $APP_UID"
fi

# --- 2. LKM Load & Kernel Log Health ---
if grep -qi "susfs" /proc/modules 2>/dev/null; then
  ok "SUSFS LKM present in /proc/modules"
else
  info "SUSFS absent from /proc/modules (expected when hide_modules is active)"
fi

DMESG_ERR="$(dmesg | grep -iE "susfs.*(panic|oops|kernel bug)|rkp.*violation|kdp.*violation|cfi.*failure|unable to handle kernel|fatal exception" | tail -n 5)"
if [ -z "$DMESG_ERR" ]; then
  ok "No SUSFS/RKP/KDP/kCFI/panic errors in dmesg"
else
  fail "Kernel hook/protection errors detected in dmesg:"
  echo "$DMESG_ERR"
fi

# --- 3. Control Interface & Feature Matrix ---
for p in /data/adb/ksu/bin/ksu_susfs /data/adb/modules/susfs4ksu/ksu_susfs "$(command -v ksu_susfs 2>/dev/null)"; do
  [ -x "$p" ] && { SUSFS_BIN="$p"; MODE="bin"; break; }
done

if [ "$MODE" = "none" ] && ls /proc/susfs_* >/dev/null 2>&1; then
  MODE="proc"
fi

if [ "$MODE" = "bin" ]; then
  VER="$("$SUSFS_BIN" show version 2>&1)"
  if [ -n "$VER" ] && ! echo "$VER" | grep -qiE "not found|invalid|error|failed"; then
    ok "ksu_susfs supercall active ($VER)"
  else
    fail "ksu_susfs binary found ($SUSFS_BIN) but supercall failed: $VER"
  fi
  FEATS="$("$SUSFS_BIN" show enabled_features 2>&1)"
  [ -n "$FEATS" ] && ok "Enabled features list retrieved" || warn "Could not list enabled_features"
elif [ "$MODE" = "proc" ]; then
  ok "/proc/susfs_* control nodes exposed (LKM expose_proc=1)"
else
  fail "No SUSFS control interface found (neither ksu_susfs nor /proc/susfs_*)"
  exit 1
fi

# --- 4. SUS_PATH (Path Hiding under APP_UID) ---
PATH_PROBE="$TMP_DIR/sus_path_probe"
echo "probe" > "$PATH_PROBE" && chmod 644 "$PATH_PROBE"

if [ "$MODE" = "bin" ]; then
  "$SUSFS_BIN" add_sus_path "$PATH_PROBE" >/dev/null 2>&1
elif [ -w /proc/susfs_path ]; then
  echo "$PATH_PROBE" > /proc/susfs_path 2>/dev/null
fi

if su "$APP_UID" -c "ls $PATH_PROBE" >/dev/null 2>&1; then
  fail "sus_path: $PATH_PROBE is still visible to UID $APP_UID"
else
  ok "sus_path: $PATH_PROBE hidden from UID $APP_UID"
fi

# --- 5. SUS_MOUNT (Safe Default + Opt-In Stage B+ Toggle & App-Domain Mountinfo Checks) ---
# Note: Upstream sus_mount exempts the su/ksu SELinux domain by design, so nested `su <UID>`
# always sees mounts; app-domain checks inspect a real running app PID's /proc/<pid>/mountinfo.
if [ "$TEST_MOUNT_TOGGLE" -eq 1 ]; then
  if [ "$MODE" = "bin" ]; then
    if "$SUSFS_BIN" hide_sus_mnts_for_non_su_procs 1 >/dev/null 2>&1; then
      ok "sus_mount: hide_sus_mnts_for_non_su_procs=1 enabled"
      STRESS_FAIL=0
      i=1
      while [ "$i" -le 50 ]; do
        cat /proc/self/mountinfo >/dev/null 2>&1 || STRESS_FAIL=1
        su 2000 -c "cat /proc/self/mountinfo" >/dev/null 2>&1 || STRESS_FAIL=1
        su "$APP_UID" -c "cat /proc/self/mountinfo" >/dev/null 2>&1 || STRESS_FAIL=1
        i=$((i + 1))
      done
      if [ "$STRESS_FAIL" -eq 0 ]; then
        ok "sus_mount: 50x mountinfo stress reads (root/2000/$APP_UID) passed without panic"
      else
        fail "sus_mount: mountinfo read failed during 50x stress loop"
      fi
    else
      fail "sus_mount: hide_sus_mnts_for_non_su_procs 1 returned non-zero"
    fi
  else
    warn "sus_mount: --test-mount-toggle requires ksu_susfs CLI"
  fi
else
  info "sus_mount: toggle skipped by default (re-run with --test-mount-toggle on Stage B+ LKM to stress-test hide_sus_mnts_for_non_su_procs 1)"
fi

# Locate a real running app process (genuine app SELinux domain) for mountinfo verification
REAL_APP_PID=""
REAL_APP_NAME=""
for app_pkg in com.android.settings com.android.chrome com.sec.android.app.launcher; do
  CAND_PID="$(pidof "$app_pkg" 2>/dev/null | awk '{print $1}')"
  if [ -n "$CAND_PID" ] && [ -r "/proc/$CAND_PID/mountinfo" ]; then
    REAL_APP_PID="$CAND_PID"
    REAL_APP_NAME="$app_pkg"
    break
  fi
done

if grep -q "/system/bin/logcat" /proc/1/mountinfo 2>/dev/null; then
  if [ -n "$REAL_APP_PID" ]; then
    if grep -q "/system/bin/logcat" "/proc/$REAL_APP_PID/mountinfo" 2>/dev/null; then
      fail "sus_mount: /system/bin/logcat still leaked in $REAL_APP_NAME (PID $REAL_APP_PID) mountinfo"
    else
      ok "sus_mount: /system/bin/logcat hidden from $REAL_APP_NAME (PID $REAL_APP_PID) mountinfo"
    fi
  else
    warn "sus_mount: open Settings once and re-run to inspect app-domain mountinfo for /system/bin/logcat"
  fi
else
  ok "sus_mount: /system/bin/logcat not present in global mountinfo"
fi

if [ -n "$REAL_APP_PID" ]; then
  DATA_CNT="$(grep -c ' /data ' "/proc/$REAL_APP_PID/mountinfo" 2>/dev/null)"
  if [ "${DATA_CNT:-0}" -gt 0 ]; then
    ok "mountinfo sanity: /data visible in app domain ($REAL_APP_NAME PID $REAL_APP_PID, count=$DATA_CNT)"
  else
    fail "mountinfo sanity: /data missing in app domain ($REAL_APP_NAME PID $REAL_APP_PID)"
  fi
elif su "$APP_UID" -c "grep -q ' /data ' /proc/self/mountinfo" 2>/dev/null; then
  ok "mountinfo sanity: /data remains visible to UID $APP_UID"
else
  fail "mountinfo sanity: /data is missing for UID $APP_UID (app crash bug)"
fi

# --- 6. SUS_KSTAT (Full Clone Inode & Size Spoofing via CLI + Flags/Counter Diagnostics) ---
KSTAT_TGT="$TMP_DIR/kstat_target"
KSTAT_SRC="$TMP_DIR/kstat_source"
echo "orig" > "$KSTAT_TGT" && chmod 644 "$KSTAT_TGT"
echo "modified_content_longer" > "$KSTAT_SRC" && chmod 644 "$KSTAT_SRC"
ORIG_INO="$(stat -c %i "$KSTAT_TGT" 2>/dev/null)"
ORIG_SIZE="$(stat -c %s "$KSTAT_TGT" 2>/dev/null)"

if [ "$MODE" = "bin" ]; then
  "$SUSFS_BIN" add_sus_kstat "$KSTAT_TGT" >/dev/null 2>&1
  mount --bind "$KSTAT_SRC" "$KSTAT_TGT" 2>/dev/null
  "$SUSFS_BIN" update_sus_kstat_full_clone "$KSTAT_TGT" >/dev/null 2>&1

  KSTAT_FLAGS="unknown"
  if [ -r /proc/susfs_kstat ]; then
    KSTAT_LINE="$(grep "$KSTAT_TGT" /proc/susfs_kstat 2>/dev/null | tail -n 1)"
    EXTRACTED_FLAGS="$(echo "$KSTAT_LINE" | sed -n 's/.*flags=\(0x[0-9a-fA-F]*\).*/\1/p')"
    [ -n "$EXTRACTED_FLAGS" ] && KSTAT_FLAGS="$EXTRACTED_FLAGS"
  fi

  SEEN_INO="$(su "$APP_UID" -c "stat -c %i $KSTAT_TGT" 2>/dev/null)"
  SEEN_SIZE="$(su "$APP_UID" -c "stat -c %s $KSTAT_TGT" 2>/dev/null)"
  [ -r /proc/susfs_kstat ] && KSTAT_COUNTERS="$(grep -E 'diag:|stat nr|statx:|maps:' /proc/susfs_kstat 2>/dev/null)"
  umount -l "$KSTAT_TGT" 2>/dev/null

  if [ "$SEEN_INO" = "$ORIG_INO" ] && [ "$SEEN_SIZE" = "$ORIG_SIZE" ]; then
    ok "sus_kstat: UID $APP_UID sees spoofed inode ($ORIG_INO) and size ($ORIG_SIZE) [flags=$KSTAT_FLAGS]"
  elif [ "$SEEN_INO" = "$ORIG_INO" ] && [ "$KSTAT_FLAGS" = "0xff3" ]; then
    fail "sus_kstat: inode spoofed ($ORIG_INO) but size leaked ($SEEN_SIZE != $ORIG_SIZE) — CLI update_sus_kstat_full_clone downgraded to flags=0xff3 (expected 0xfff)"
    [ -n "$KSTAT_COUNTERS" ] && echo "$KSTAT_COUNTERS"
  else
    fail "sus_kstat: mismatch for UID $APP_UID (expected ino=$ORIG_INO size=$ORIG_SIZE, got ino=$SEEN_INO size=$SEEN_SIZE, flags=$KSTAT_FLAGS)"
    if [ -n "$KSTAT_COUNTERS" ]; then
      info "sus_kstat counters (post-probe):"
      echo "$KSTAT_COUNTERS"
    fi
  fi
else
  warn "sus_kstat: skipped (requires ksu_susfs CLI)"
fi

# --- 7. SUS_MAP (/proc/self/maps Hiding under APP_UID — Preserves 'toybox' argv[0]) ---
MAP_PROBE="$TMP_DIR/toybox"
cp /system/bin/toybox "$MAP_PROBE" 2>/dev/null && chmod 755 "$MAP_PROBE"

if [ -x "$MAP_PROBE" ]; then
  if [ "$MODE" = "bin" ]; then
    "$SUSFS_BIN" add_sus_map "$MAP_PROBE" >/dev/null 2>&1
  elif [ -w /proc/susfs_map ]; then
    echo "$MAP_PROBE" > /proc/susfs_map 2>/dev/null
  fi

  MAPS_OUT="$(su "$APP_UID" -c "$MAP_PROBE cat /proc/self/maps" 2>/dev/null)"
  MAPS_LINES="$(echo "$MAPS_OUT" | grep -c .)"
  if [ "$MAPS_LINES" -eq 0 ]; then
    warn "sus_map: UID $APP_UID could not execute $MAP_PROBE (cannot confirm hiding)"
  elif echo "$MAPS_OUT" | grep -q "$MAP_PROBE"; then
    fail "sus_map: $MAP_PROBE is still visible in /proc/self/maps for UID $APP_UID"
  else
    ok "sus_map: $MAP_PROBE hidden from /proc/self/maps for UID $APP_UID ($MAPS_LINES map entries verified)"
  fi
else
  warn "sus_map: could not stage executable probe in $TMP_DIR"
fi

# --- 8. SPOOF_UNAME ---
TEST_UNAME="6.1.162-susfs-validation-test"
if [ "$MODE" = "bin" ]; then
  "$SUSFS_BIN" set_uname "$TEST_UNAME" "$ORIG_UNAME_V" >/dev/null 2>&1
  SEEN_UNAME="$(su "$APP_UID" -c "uname -r" 2>/dev/null)"
  "$SUSFS_BIN" set_uname "$ORIG_UNAME_R" "$ORIG_UNAME_V" >/dev/null 2>&1
  if [ "$SEEN_UNAME" = "$TEST_UNAME" ]; then
    ok "spoof_uname: UID $APP_UID sees spoofed release ($TEST_UNAME) and restored cleanly"
  else
    fail "spoof_uname: expected $TEST_UNAME, UID $APP_UID saw $SEEN_UNAME"
  fi
else
  warn "spoof_uname: skipped (requires ksu_susfs CLI)"
fi

# --- 9. OPEN_REDIRECT (with UID_SCHEME=3 for ksu_susfs v2.x) ---
REDIR_SRC="$TMP_DIR/redir_src"
REDIR_DST="$TMP_DIR/redir_dst"
echo "ORIGINAL" > "$REDIR_SRC" && chmod 644 "$REDIR_SRC"
echo "REDIRECTED" > "$REDIR_DST" && chmod 644 "$REDIR_DST"

if [ "$MODE" = "bin" ]; then
  "$SUSFS_BIN" add_open_redirect "$REDIR_SRC" "$REDIR_DST" 3 >/dev/null 2>&1 || \
    "$SUSFS_BIN" add_open_redirect "$REDIR_SRC" "$REDIR_DST" >/dev/null 2>&1
  SEEN_CONTENT="$(su "$APP_UID" -c "cat $REDIR_SRC" 2>/dev/null)"
  if [ "$SEEN_CONTENT" = "REDIRECTED" ]; then
    ok "open_redirect: UID $APP_UID reading $REDIR_SRC received REDIRECTED"
  else
    fail "open_redirect: expected REDIRECTED for UID $APP_UID, got '$SEEN_CONTENT'"
  fi
else
  warn "open_redirect: skipped (requires ksu_susfs CLI)"
fi

# --- 10. SPOOF_CMDLINE / BOOTCONFIG & SYMBOL HIDING ---
if su "$APP_UID" -c "cat /proc/cmdline /proc/bootconfig 2>/dev/null" | grep -qiE "verifiedbootstate=orange|unlocked"; then
  warn "cmdline/bootconfig: unlocked/orange state visible to UID $APP_UID (configure spoof_cmdline_or_bootconfig if needed)"
else
  ok "cmdline/bootconfig: no unlocked/orange boot state leaked to UID $APP_UID"
fi

if su "$APP_UID" -c "grep -qiE 'susfs_|ksu_' /proc/kallsyms 2>/dev/null"; then
  fail "symbol hiding: susfs_/ksu_ symbols leaked in /proc/kallsyms to UID $APP_UID"
else
  ok "symbol hiding: no susfs_/ksu_ symbols visible to UID $APP_UID in /proc/kallsyms"
fi

# --- 11. Userspace & Stability Check ---
SYSUI_PID="$(pidof com.android.systemui 2>/dev/null)"
if [ -n "$SYSUI_PID" ]; then
  ok "SystemUI running stably (PID $SYSUI_PID)"
else
  fail "com.android.systemui is not running"
fi

if [ -r /proc/reset_reason ]; then
  info "Last reset_reason: $(cat /proc/reset_reason 2>/dev/null)"
fi

if [ -r /sys/fs/pstore ]; then
  if ls /sys/fs/pstore/console-ramoops* >/dev/null 2>&1; then
    warn "Previous boot panic log exists in /sys/fs/pstore/"
  else
    ok "No panic logs in /sys/fs/pstore/"
  fi
else
  info "/sys/fs/pstore unreadable from current SELinux context (verify stability via continuous uptime above)"
fi

echo "======================================================"
echo " Summary: PASS=$PASS | WARN=$WARN | FAIL=$FAIL"
echo "======================================================"

[ "$FAIL" -eq 0 ] && exit 0 || exit 1
