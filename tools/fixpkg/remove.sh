#!/system/bin/sh
# One-shot (mode=restart, root, needs full capabilities = daemon-started): turn off and remove the ccNC
# Seogaemo modules (ccnc-svm-5w, ccnc-svm-set, old ccnc-theme-5w, k8-svm-overlay-test) and the easy access card k8-easy-access. revert with full
# capabilities gives /system/bin/app_process back with the right owner. Then restart the head unit once.
H=${0%/*}/..
M=$H/remove.done
L=$H/remove.log
STOCK_MD5=33f798115689d1859e8d2159dc88e7dc
if [ -f "$M" ]; then sleep 86400; exit 0; fi
case "$(grep CapEff /proc/self/status)" in *3fffffffff*) ;; *) echo "$(date) limited caps; retry later" >> "$L"; sleep 15; exit 0;; esac
while [ "$(getprop sys.boot_completed)" != 1 ]; do sleep 5; done
set -- $(cat /proc/uptime)
[ "${1%%.*}" -ge 60 ] || sleep 40
SG=/data/nemesis/apps/hmg-seogaemo/bin/hmg-seogaemo-root
{
  echo "== start $(date)"; grep CapEff /proc/self/status
  ls -ln /system/bin/app_process; md5 /system/bin/app_process
  for m in ccnc-svm-5w ccnc-svm-set ccnc-theme-5w k8-svm-overlay-test k8-easy-access; do
    echo "== revert $m"; /system/bin/sh $SG $m revert < /dev/null
    echo "== uninstall $m"; /system/bin/sh $SG module uninstall $m < /dev/null
  done
  echo "== after"; ls -ln /system/bin/app_process
  sum=$(md5 /system/bin/app_process); echo "$sum"
  case "$sum" in $STOCK_MD5*) echo "app_process stock: ok";; *) echo "app_process NOT stock (another hook module may still be on)";; esac
  /system/bin/sh $SG module list < /dev/null
  echo "== end $(date); rebooting"
} >> "$L" 2>&1
touch "$M"
sync
/system/bin/sh $SG device reboot >> "$L" 2>&1
sleep 86400
