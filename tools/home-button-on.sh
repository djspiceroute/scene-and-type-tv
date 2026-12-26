#!/bin/bash
# Makes Scene & Type the TV's home screen by switching on its Home-button helper (an accessibility service).
# Changes exactly two settings on the TV and nothing else:
#   secure enabled_accessibility_services : adds io.github.djspiceroute.sceneandtype/.HomeKeyService
#   secure accessibility_enabled          : 1
# No app is uninstalled, disabled or cleared. Undo: tools/home-button-off.sh, or switch the helper off in
# the TV's Settings > Accessibility.
#
#   TV_HOST=<ip>:5555 tools/home-button-on.sh            show what would run (dry run, the default)
#   TV_HOST=<ip>:5555 tools/home-button-on.sh --apply    do it
set -u
TV=${TV_HOST:?Set TV_HOST to your TV, for example TV_HOST=192.168.1.50:5555}
ADB=${ADB:-adb}
PKG=io.github.djspiceroute.sceneandtype
HELPER=$PKG/.HomeKeyService
APPLY=0; [ "${1:-}" = "--apply" ] && APPLY=1
tv() { "$ADB" -s "$TV" "$@"; }
run() { echo "+ adb shell $*"; [ $APPLY = 1 ] && tv shell "$@"; return 0; }

tv get-state >/dev/null 2>&1 || { echo "TV not reachable at $TV (is it on, and is 'adb connect $TV' done?)"; exit 2; }
NOW=$(tv shell settings get secure enabled_accessibility_services | tr -d '\r')
echo "enabled_accessibility_services now: $NOW"
# Every other accessibility service on the list is kept.
OTHERS=$(echo "$NOW" | tr ':' '\n' | grep -v -e '^null$' -e '^$' -e "^$PKG/" | paste -sd: -)
tv shell pm list packages | tr -d '\r' | grep -qx "package:$PKG" || { echo "Scene & Type is not installed"; exit 2; }
case ":$OTHERS:" in *HomeKeyService*) echo "NOTE: another Home-button helper is on the list. Two helpers will both answer Home; switch the other one off first.";; esac
run settings put secure enabled_accessibility_services "${OTHERS:+$OTHERS:}$HELPER"
run settings put secure accessibility_enabled 1
if [ $APPLY = 1 ]; then
  sleep 2
  echo "enabled_accessibility_services after: $(tv shell settings get secure enabled_accessibility_services | tr -d '\r')"
  tv shell dumpsys accessibility | grep "Bound services" | grep -q "HomeKeyService" && echo "Helper is bound" || echo "WARNING: helper not bound; run tools/home-button-off.sh --apply"
else
  echo "(dry run: nothing changed; add --apply to do it)"
fi
