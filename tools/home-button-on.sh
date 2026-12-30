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
#
# The script stops at the first thing it cannot read or write. In particular it never writes the list of
# accessibility services unless it has just read the current list successfully, so a dropped connection
# cannot make it switch other services off.
set -u
TV=${TV_HOST:?Set TV_HOST to your TV, for example TV_HOST=192.168.1.50:5555}
ADB=${ADB:-adb}
PKG=io.github.djspiceroute.sceneandtype
HELPER=$PKG/.HomeKeyService
APPLY=0; [ "${1:-}" = "--apply" ] && APPLY=1
die() { echo "STOPPED: $*" >&2; exit 2; }
tv() { "$ADB" -s "$TV" "$@"; }
# Prints the list ("null" when the TV has none). Fails unless the TV answered both the read and a marker.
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
PACKAGES=$(tv shell pm list packages "$PKG") || die "could not read the TV's app list"
printf '%s\n' "$PACKAGES" | tr -d '\r' | grep -qx "package:$PKG" || die "Scene & Type is not installed on the TV"
NOW=$(read_list) || die "could not read the TV's accessibility services; nothing was changed"
echo "enabled_accessibility_services now: $NOW"
# Every other accessibility service on the list is kept.
OTHERS=$(printf '%s\n' "$NOW" | tr ':' '\n' | grep -v -e '^null$' -e '^$' -e "^$PKG/" | paste -sd: -)
case ":$OTHERS:" in *HomeKeyService*) echo "NOTE: another Home-button helper is on the list. Two helpers will both answer Home; switch the other one off first.";; esac
write put secure enabled_accessibility_services "${OTHERS:+$OTHERS:}$HELPER"
write put secure accessibility_enabled 1
if [ $APPLY = 1 ]; then
  sleep 2
  AFTER=$(read_list) || die "the settings were written, but could not be read back; check Settings > Accessibility on the TV"
  echo "enabled_accessibility_services after: $AFTER"
  case ":$AFTER:" in *":$HELPER:"*) ;; *) die "the helper is not on the list after writing it; run tools/home-button-off.sh --apply and check the TV" ;; esac
  if tv shell dumpsys accessibility | grep "Bound services" | grep -q "HomeKeyService"; then
    echo "Helper is on and bound. Press Home on the remote to try it."
  else
    die "the helper is on the list but Android has not bound it; run tools/home-button-off.sh --apply"
  fi
else
  echo "(dry run: nothing changed; add --apply to do it)"
fi
