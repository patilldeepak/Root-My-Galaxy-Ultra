#!/system/bin/sh

# EZK1 UMH action. It intentionally leaves the exploit holder parked: the
# reclaimed work page must remain owned until the next reboot. KernelSU's own
# late-load walks enabled module stages; no module directory is deleted or
# disabled here.
exec >/data/local/tmp/w/umh-kdp.log 2>&1

echo "start uid=$(id -u) euid=$(id -u) ctx=$(cat /proc/self/attr/current 2>/dev/null) enforce=$(getenforce 2>/dev/null)"
: >/data/local/tmp/w/umh-action.log

KSUD=/data/local/tmp/w/rmgnext-ezk1-ksud
if [ ! -x "$KSUD" ]; then
  echo "ksud missing: $KSUD"
  echo 1 >/data/local/tmp/w/umh-uid
  exit 127
fi

module_count() {
  n=0
  for d in /data/adb/modules/*; do
    [ -d "$d" ] || continue
    [ -e "$d/disable" ] && continue
    [ -e "$d/remove" ] && continue
    n=$((n + 1))
  done
  echo "$n"
}

echo "modules_expected=$(module_count)"
echo "ksud=$KSUD version=$($KSUD --version 2>&1)"

# Match the validated late-load launch context.  The UMH worker begins in
# kernel context; KernelSU's userspace staging expects the normal init/toolbox
# transition before it creates /data/adb/ksud.
echo -n u:r:init:s0 >/proc/self/attr/current 2>/dev/null || true
echo "ctx_after=$(cat /proc/self/attr/current 2>/dev/null)"

# The Samsung late-load build stages its daemon from this exact path before
# inserting the module.  Prepare it while the UMH root process still has the
# required filesystem access.
mkdir -p /data/adb || {
  echo data_adb_prepare_failed
  exit 12
}
cp "$KSUD" /data/local/tmp/.ksud-stage || {
  echo ksud_stage_copy_failed
  exit 13
}
chmod 755 /data/local/tmp/.ksud-stage || {
  echo ksud_stage_mode_failed
  exit 14
}
echo ksud_stage_ready

mount --bind /data/local/tmp/w/rmgnext-ezk1-ksud /system/bin/logcat || {
  echo mount_failed
  exit 11
}
echo bind_mounted
/system/bin/logcat late-load --allow-shell --package-name me.weishu.kernelsu
rc=$?
echo "late_rc=$rc"
RC=$rc
echo "outer_rc=$RC"
grep -i kernelsu /proc/modules 2>/dev/null || true
if grep -q '^kernelsu ' /proc/modules 2>/dev/null; then
  echo KERNELSU_LIVE
  echo 0 >/data/local/tmp/w/umh-uid
else
  echo KERNELSU_NOT_LIVE
  echo 1 >/data/local/tmp/w/umh-uid
fi
exit "$RC"
