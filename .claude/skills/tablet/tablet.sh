# Helper functions for driving KioLauncher on a tablet over ADB and the test broker.
# Source it from bash:   . .claude/skills/tablet/tablet.sh
#
# Device values come from .claude/local.env (ignored by git) or the environment:
#   KIO_SERIAL      adb serial of the tablet
#   KIO_DEVICE_ID   the launcher's device id (the part after kiolauncher/ in its topics)
#   KIO_SHOTS       folder for screenshots (default: $TMPDIR or /tmp, better: the session scratchpad)
#
# Coordinates in here fit a 1280x800 panel in landscape.

_kio_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../../.." && pwd)"
[ -f "$_kio_root/.claude/local.env" ] && . "$_kio_root/.claude/local.env"
: "${KIO_SERIAL:?set KIO_SERIAL in .claude/local.env}"
: "${KIO_DEVICE_ID:?set KIO_DEVICE_ID in .claude/local.env}"
: "${KIO_SHOTS:=${TMPDIR:-/tmp}}"

A="adb -s $KIO_SERIAL"
P=io.github.oneandonlybaka.kiolauncher
APK="$_kio_root/app/build/outputs/apk/debug/app-debug.apk"
PHONE_APK="$_kio_root/phone/build/outputs/apk/debug/phone-debug.apk"

# --- broker (test backend in containers, see the test-backend skill) ---------------------------
_mq() { podman exec kio-test-mqtt "$@"; }
# pub <topic below the device> <payload>      e.g.  pub set/show apps
pub() { _mq mosquitto_pub -h 127.0.0.1 -u kio -P kio-test -t "kiolauncher/$KIO_DEVICE_ID/$1" -m "$2"; }
# state <key>: retained state of one entity. -W ends the client by itself; do not wrap it in
# `sh -c "timeout …"`, which left zombies behind that blocked podman for every project.
state() { _mq mosquitto_sub -h 127.0.0.1 -u kio -P kio-test -W 2 -C 1 -v -t "kiolauncher/$KIO_DEVICE_ID/state/$1"; }
# topic <topic below the device>: one retained message, e.g.  topic config > before.json
topic() { _mq mosquitto_sub -h 127.0.0.1 -u kio -P kio-test -W 3 -C 1 -t "kiolauncher/$KIO_DEVICE_ID/$1"; }
# listen <topic> [seconds]: prints every message on a topic that is not retained (config/error,
# notify/response, alarm/error) for some seconds. Start it BEFORE publishing:
#   listen config/error 6 > "$KIO_SHOTS/err.txt" & sleep 1.5; pub config/set '{...}'; wait; cat "$KIO_SHOTS/err.txt"
listen() { _mq mosquitto_sub -h 127.0.0.1 -u kio -P kio-test -W "${2:-6}" -t "kiolauncher/$KIO_DEVICE_ID/$1" 2>/dev/null; }

# --- screen ------------------------------------------------------------------------------------
wake() { $A shell input keyevent KEYCODE_WAKEUP; }
# shot <name>: screenshot to $KIO_SHOTS/<name>.png. Look at it; do not trust `dump` alone.
shot() { $A exec-out screencap -p > "$KIO_SHOTS/$1.png"; echo "$KIO_SHOTS/$1.png"; }
# dump: texts with their bounds. Often stale ("null root node") and blind to overlays above other apps.
dump() { $A shell uiautomator dump /sdcard/ui.xml >/dev/null; $A shell cat /sdcard/ui.xml | grep -o '\(text\|content-desc\)="[^"]\+"[^>]*bounds="[^"]*"' | sed 's/\(resource-id\|checkable\).*bounds/ bounds/'; }
tap() { $A shell input tap "$1" "$2"; }
# A tap as a finger makes it: held a moment and moving a few pixels. `tap` sends no movement at all and so
# does not notice a button that gives its tap up when something else takes the movement.
ftap() { $A shell input swipe "$1" "$2" "$(($1+4))" "$(($2+3))" 120; }
home() { $A shell input keyevent 3; }
# start <package/activity>: never start apps with `monkey`, it resets the rotation.
start() { $A shell am start -n "$1" >/dev/null; }

# draw x y x y ...  (one gesture)
draw() { local c="input motionevent DOWN $1 $2; sleep 0.05; "; local lx=$1 ly=$2; shift 2
  while [ $# -gt 0 ]; do c="$c input motionevent MOVE $1 $2; sleep 0.05; "; lx=$1; ly=$2; shift 2; done
  $A shell "$c input motionevent UP $lx $ly"; }
# lpat l t r b: the test pattern (an L: top row left to right, then one dot down) on a pad with these bounds
lpat() { local w=$(( ($3-$1)/3 )); local x0=$(( $1+w/2 )) y0=$(( $2+w/2 )); draw $x0 $y0 $((x0+w)) $y0 $((x0+2*w)) $y0 $((x0+2*w)) $((y0+w)); }
# wpat l t r b: a wrong pattern
wpat() { local w=$(( ($3-$1)/3 )); local x0=$(( $1+w/2 )) y0=$(( $2+w/2 )); draw $x0 $y0 $x0 $((y0+w)) $x0 $((y0+2*w)) $((x0+w)) $((y0+2*w)); }
PAD="414 161 867 614"   # bounds of the pattern pad on 1280x800
# typ <text>: long texts arrive garbled unless sent in pieces
# retype <old length> <text>: replaces what is in the focused field (tap it first): cursor to the
# end, delete, type. Text is saved 1.5 s after the last key.
retype() { $A shell input keyevent 123; local i=0; while [ $i -lt "$1" ]; do $A shell input keyevent 67; i=$((i+1)); done; $A shell input text "$2"; }
# keys_away: closes the on-screen keyboard without leaving the page (back would leave the settings)
keys_away() { $A shell input keyevent 111; }
typ() { local t="$1" i=0; while [ $i -lt ${#t} ]; do $A shell input text "${t:$i:30}"; i=$((i+30)); sleep 0.3; done; }

# --- launcher ----------------------------------------------------------------------------------
# install: installs the debug build. The launcher restarts locked on the rest screen; this waits
# and unlocks. Another app is brought to the front first: Android restarts a home app that is
# replaced while showing at once, sometimes still from the deleted file, and logs a crash.
# Never `am force-stop` the launcher: that switches its accessibility service off.
install() { start com.android.settings/.Settings 2>/dev/null; sleep 1; $A install -r "$APK" | tail -1; sleep 9; wake; pub set/lock UNLOCK; }
install_phone() { $A install -r "$PHONE_APK" | tail -1; }
# health: pid, crashes and ANRs in the log, memory
health() { echo "pid $($A shell pidof $P) | fatal $($A logcat -d -b crash 2>/dev/null | grep -c 'FATAL EXCEPTION') | anr $($A logcat -d | grep -c 'ANR in') | $($A shell dumpsys meminfo $P | grep -E 'TOTAL PSS|TOTAL:' | head -1 | tr -s ' ')"; }
# unlock and go to the tiles
tiles() { home; sleep 1; pub set/lock UNLOCK; pub set/show apps; sleep 2; }
# clock <style>: digital radio flip analog minimal seventies forest photos. Showing the clock locks the
# panel if the pattern lock is on; send `pub set/lock UNLOCK` afterwards.
clock() { pub set/clock_style "$1"; pub set/show clock; sleep 4; }
# lang <tag|""> <12|24|null>: per-app language and Android's hour format. The system language is
# not touched. `lang "" null` puts both back.
lang() { $A shell cmd locale set-app-locales $P --user 0 --locales "$1" >/dev/null 2>&1
  if [ "$2" = null ]; then $A shell settings delete system time_12_24 >/dev/null; else $A shell settings put system time_12_24 "$2"; fi
  sleep 3; wake; pub set/lock UNLOCK; sleep 1.5; }
# save_config <file> / restore_config <file> [key ...]: remember the remote settings before a test
# and put the named keys back afterwards (default: tiles and the call targets). Settings that are
# tablet-only (door intercom, Home Assistant address) cannot be put back this way: use the screen.
save_config() { topic config > "$1"; }
restore_config() { local f="$1"; shift; [ $# -eq 0 ] && set -- tiles sip_targets
  pub config/set "$(python3 -c 'import json,sys; d=json.load(open(sys.argv[1])); print(json.dumps({k:d[k] for k in sys.argv[2:]}, ensure_ascii=False))' "$f" "$@")"; }
# same_config <file>: says whether the remote settings are what they were
same_config() { topic config | cmp -s - "$1" && echo "config identical" || echo "CONFIG DIFFERS"; }
