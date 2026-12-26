#!/bin/bash
# Gives the Home button back to the TV's own home screen by switching off Scene & Type's helper.
# Changes one setting on the TV and nothing else:
#   secure enabled_accessibility_services : removes io.github.djspiceroute.sceneandtype/.HomeKeyService
# Works whether or not Scene & Type starts, and does not need it to be running.
#
#   TV_HOST=<ip>:5555 tools/home-button-off.sh            show what would run (dry run, the default)
#   TV_HOST=<ip>:5555 tools/home-button-off.sh --apply    do it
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
if [ -n "$OTHERS" ]; then
  run settings put secure enabled_accessibility_services "$OTHERS"
else
  run settings delete secure enabled_accessibility_services
fi
if [ $APPLY = 1 ]; then
  sleep 2
  echo "enabled_accessibility_services after: $(tv shell settings get secure enabled_accessibility_services | tr -d '\r')"
else
  echo "(dry run: nothing changed; add --apply to do it)"
fi
