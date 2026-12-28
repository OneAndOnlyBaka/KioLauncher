#!/usr/bin/env bash
# Sets up a tablet for KioLauncher over ADB.
#
#   scripts/provision.sh [--device-owner] [--serial SERIAL] [--phone PHONE_APK] [APK]
#
# --phone also installs the telephone app (KioLauncher Phone) and gives it microphone and network.
#
# Without --device-owner only the app permissions are granted; switch on the launcher's
# accessibility service on the tablet afterwards if the display should be switchable off.
# With --device-owner the launcher becomes device owner. That only works while no account
# is set up on the tablet, and is undone in the launcher's settings ("Remove device owner").
set -euo pipefail

PKG=io.github.oneandonlybaka.kiolauncher
OWNER=false
SERIAL=()
APK=""
PHONE=""
while [ $# -gt 0 ]; do
  case "$1" in
    --device-owner) OWNER=true ;;
    --serial) SERIAL=(-s "$2"); shift ;;
    --phone) PHONE="$2"; shift ;;
    -h|--help) sed -n '2,12p' "$0"; exit 0 ;;
    *) APK="$1" ;;
  esac
  shift
done
adb() { command adb "${SERIAL[@]}" "$@"; }

if [ -n "$APK" ]; then
  echo "Installing $APK"
  adb install -r "$APK"
fi

echo "Allowing brightness control, overlays and waking the screen"
adb shell appops set "$PKG" WRITE_SETTINGS allow
adb shell appops set "$PKG" SYSTEM_ALERT_WINDOW allow
adb shell appops set "$PKG" TURN_SCREEN_ON allow || true
adb shell pm grant "$PKG" android.permission.POST_NOTIFICATIONS || true
# Android 17 and later: without this the launcher reaches nothing in the home network.
adb shell pm grant "$PKG" android.permission.ACCESS_LOCAL_NETWORK 2>/dev/null || true

if [ -n "$PHONE" ]; then
  echo "Installing the telephone app $PHONE"
  adb install -r "$PHONE"
  adb shell pm grant "$PKG.phone" android.permission.RECORD_AUDIO || true
  adb shell pm grant "$PKG.phone" android.permission.ACCESS_LOCAL_NETWORK 2>/dev/null || true
fi

echo "Letting the launcher see other apps' notifications (number on the tile, line on the clock)"
adb shell cmd notification allow_listener "$PKG/$PKG.device.KioNotificationListener" || true

if $OWNER; then
  echo "Making KioLauncher the device owner"
  adb shell dpm set-device-owner "$PKG/.device.KioAdminReceiver"
fi

echo "Switching off Android's own lock screen (only possible while it has no PIN, pattern or password)"
adb shell locksettings set-disabled true || true

echo "Making KioLauncher the home app"
adb shell cmd package set-home-activity "$PKG/.MainActivity"
echo "Done."
