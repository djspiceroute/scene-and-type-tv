#!/bin/bash
# Gives the Home button back to the TV's stock home screen by switching off Scene & Type's helper.
# Changes one setting on the TV and nothing else:
#   secure enabled_accessibility_services : removes io.github.djspiceroute.sceneandtype/.HomeKeyService
# Every other accessibility service on the list is kept. The app stays installed.
# The same can be done on the TV itself: Settings > Accessibility > switch the helper off.
#
#   TV_HOST=<ip>:5555 tools/home-button-off.sh            show what would run (dry run, the default)
#   TV_HOST=<ip>:5555 tools/home-button-off.sh --apply    do it
#
# The script stops at the first thing it cannot read or write. It never writes or deletes the list of
# accessibility services unless it has just read the current list successfully.
set -u
TV=${TV_HOST:?Set TV_HOST to your TV, for example TV_HOST=192.168.1.50:5555}
ADB=${ADB:-adb}
PKG=io.github.djspiceroute.sceneandtype
HELPER=$PKG/.HomeKeyService
APPLY=0; [ "${1:-}" = "--apply" ] && APPLY=1
die() { echo "STOPPED: $*" >&2; exit 2; }
tv() { "$ADB" -s "$TV" "$@"; }
read_list() {
  local out
  out=$(tv shell 'settings get secure enabled_accessibility_services && echo __read_ok__') || return 1
  out=$(printf '%s' "$out" | tr -d '\r')
  case "$out" in *__read_ok__) ;; *) return 1 ;; esac
  out=$(printf '%s\n' "$out" | sed '$d')
  [ -n "$out" ] || return 1
  printf '%s\n' "$out"
}
write() {
  echo "+ adb shell settings $*"
  [ $APPLY = 1 ] || return 0
  tv shell settings "$@" || die "the TV refused: settings $*"
}

tv get-state >/dev/null 2>&1 || die "TV not reachable at $TV (is it on, and is 'adb connect $TV' done?)"
NOW=$(read_list) || die "could not read the TV's accessibility services; nothing was changed"
echo "enabled_accessibility_services now: $NOW"
case ":$NOW:" in *":$PKG/"*) ;; *) echo "The helper is not on the list. Nothing to do."; exit 0 ;; esac
OTHERS=$(printf '%s\n' "$NOW" | tr ':' '\n' | grep -v -e '^null$' -e '^$' -e "^$PKG/" | paste -sd: -)
if [ -n "$OTHERS" ]; then
  write put secure enabled_accessibility_services "$OTHERS"
else
  write delete secure enabled_accessibility_services
fi
if [ $APPLY = 1 ]; then
  sleep 2
  AFTER=$(read_list) || die "the setting was written, but could not be read back; check Settings > Accessibility on the TV"
  echo "enabled_accessibility_services after: $AFTER"
  case ":$AFTER:" in *":$PKG/"*) die "the helper is still on the list; switch it off under Settings > Accessibility on the TV" ;; esac
  echo "Helper is off. Home opens the TV's stock home screen again."
else
  echo "(dry run: nothing changed; add --apply to do it)"
fi
