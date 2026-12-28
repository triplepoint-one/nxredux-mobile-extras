#!/bin/bash
# Installs or updates NX Extras on a TrimUI Brick Hammer Pro U, or any Android 11+ device, over USB.
#
#   tools/install.sh [--apk FILE] [--check-buttons] [--nx FILE] [--speed-server http://ADDRESS:8080]
#                    [--helper | --no-helper] [--printed-buttons | --factory-buttons] [--nx-home FOLDER]
#                    [--no-battery-exempt] [--serial ID]
#
# Before the first run, on the console: Settings > About > tap "Build number" seven times, then
# Settings > System > Developer options > USB debugging on. Plug in USB-C and accept the question on its screen.
#
# What it does. Nothing is deleted or reset, and running it twice is fine:
#   1. installs or updates NX Extras: the file after --apk, else the newest NX-Extras-*.apk beside this script or
#      in the current folder, else the build in app/build/outputs/apk
#   2. grants its permissions: notifications, music files, and location, which Android wants before it tells
#      Speed which access point the console is on
#   3. allows all-files access, for Reader's file browser, podcast downloads and the scrobble log
#   4. takes NX Extras off battery optimisation, so that music keeps playing behind a game. --no-battery-exempt
#      skips it. To undo it later: adb shell dumpsys deviceidle whitelist -com.nxextras
#   5. with --nx, installs or updates NX Redux Mobile from the file you give it
#   6. with --speed-server, tells Speed where tools/speed-server.py is running
#   7. with --helper, switches on the helper behind Shortcuts and Lights, which Android calls an accessibility service,
#      and lets it change the screen's brightness and Night Light. docs/privacy.md says what it sees and what it doesn't.
#      --no-helper takes all of it back
#   8. with --printed-buttons, on a Hammer Pro U only: A, B, X and Y send what's printed on them, in every app.
#      docs/printed-buttons.md says what that changes. --factory-buttons takes all of it back. NX Redux Mobile's home
#      folder is looked for on the card and inside the console; --nx-home names another one
#   9. with --check-buttons, opens a button test on the console and lists what each button sends
set -u
PKG=com.nxextras
NXPKG=com.nxredux.mobile
BTNPKG=com.nxextras.printedbuttons
CONFIRM=persist.vendor.trimui.system.input_confirm_key
HERE="$(cd "$(dirname "$0")" && pwd)"
APK=""; SERIAL=""; SPEED=""; EXEMPT=1; NXAPK=""; CHECK=0; BUTTONS=""; NXHOME=""; HELPER=""

while [ $# -gt 0 ]; do
  case "$1" in
    --apk) APK="${2:-}"; shift 2;;
    --serial) SERIAL="${2:-}"; shift 2;;
    --speed-server) SPEED="${2:-}"; shift 2;;
    --nx) NXAPK="${2:-}"; shift 2;;
    --no-battery-exempt) EXEMPT=0; shift;;
    --check-buttons) CHECK=1; shift;;
    --helper) HELPER=on; shift;;
    --no-helper) HELPER=off; shift;;
    --printed-buttons) BUTTONS=printed; shift;;
    --factory-buttons) BUTTONS=factory; shift;;
    --nx-home) NXHOME="${2:-}"; shift 2;;
    -h|--help) sed -n '2,/^set -u/p' "$0" | sed '$d' | sed 's/^# \{0,1\}//'; exit 0;;
    *) echo "Unknown option: $1 (see --help)"; exit 2;;
  esac
done

say() { printf '\n== %s\n' "$*"; }
ok() { printf '   OK  %s\n' "$*"; }
bad() { printf '   !!  %s\n' "$*"; }

# adb: $ADB, PATH, Homebrew, or the Android SDK
ADB="${ADB:-}"
for c in "$ADB" "$(command -v adb 2>/dev/null)" /opt/homebrew/bin/adb /usr/local/bin/adb \
         "$HOME/Library/Android/sdk/platform-tools/adb" "$HOME/Android/Sdk/platform-tools/adb"; do
  if [ -n "$c" ] && [ -x "$c" ]; then ADB="$c"; break; fi
done
if [ -z "$ADB" ] || [ ! -x "$ADB" ]; then
  echo "adb is missing. It is part of Android's platform tools: https://developer.android.com/tools/releases/platform-tools"
  exit 1
fi

# The newest of these files. A beta is older than the version it leads to, and sort alone sees it the other way round.
# So here a beta's number goes on with a 0, and the number of a finished version with a 1.
newest() {
  ls "$@" 2>/dev/null | awk -F/ '{ v = $NF; sub(/^[^0-9]*/, "", v); sub(/\.apk$/, "", v)
    if (!sub(/-[a-z]+\.?/, ".0.", v)) v = v ".1"; print v "\t" $0 }' | sort -V | tail -1 | cut -f2-
}
if [ -z "$APK" ]; then APK="$(newest "$HERE"/NX-Extras-*.apk ./NX-Extras-*.apk)"; fi
if [ -z "$APK" ]; then
  APK="$(ls "$HERE"/../app/build/outputs/apk/release/app-release.apk "$HERE"/../app/build/outputs/apk/debug/app-debug.apk 2>/dev/null | head -1)"
fi
if [ -z "$APK" ] || [ ! -f "$APK" ]; then echo "No app to install. Give it one with --apk FILE"; exit 1; fi
if [ -n "$NXAPK" ] && [ ! -f "$NXAPK" ]; then echo "There is no file $NXAPK"; exit 1; fi
BTNAPK=""
if [ "$BUTTONS" = printed ]; then
  BTNAPK="$(newest "$HERE"/Printed-Buttons-*.apk ./Printed-Buttons-*.apk)"
  if [ -z "$BTNAPK" ]; then echo "--printed-buttons needs Printed-Buttons-*.apk from the releases page, next to this script"; exit 1; fi
fi

say "Device"
"$ADB" start-server >/dev/null 2>&1
LIST="$("$ADB" devices | sed '1d' | awk 'NF>=2 {print $1" "$2}')"
if [ -z "$SERIAL" ]; then
  READY="$(echo "$LIST" | awk '$2=="device" {print $1}')"
  N="$(echo "$READY" | grep -c . || true)"
  if echo "$LIST" | grep -q unauthorized; then
    bad "The console is asking for permission. Wake it, tap Allow on the USB debugging question, then run this again."; exit 1
  fi
  if [ "$N" = 0 ]; then
    bad "No device found. Turn on USB debugging (the steps are at the top of this script), plug in USB-C, and run this again."; exit 1
  fi
  if [ "$N" -gt 1 ]; then bad "More than one device. Pick one with --serial:"; echo "$LIST"; exit 1; fi
  SERIAL="$READY"
fi
A() { "$ADB" -s "$SERIAL" "$@"; }
MODEL="$(A shell getprop ro.product.model | tr -d '\r')"
MAKER="$(A shell getprop ro.product.manufacturer | tr -d '\r')"
REL="$(A shell getprop ro.build.version.release | tr -d '\r')"
SDK="$(A shell getprop ro.build.version.sdk | tr -d '\r')"
ok "$MAKER $MODEL, Android $REL (API $SDK)"
if [ "${SDK:-0}" -lt 30 ]; then bad "NX Extras needs Android 11 or newer."; exit 1; fi

if [ -n "$NXAPK" ]; then
  say "NX Redux Mobile"
  OUT="$(A install -r "$NXAPK" 2>&1)"
  if echo "$OUT" | grep -q Success; then ok "installed $(basename "$NXAPK")"
  elif echo "$OUT" | grep -q INSTALL_FAILED_VERSION_DOWNGRADE; then ok "the console has a newer one, left as it is"
  else echo "$OUT"; bad "NX Redux Mobile did not install"; fi
elif A shell pm path $NXPKG >/dev/null 2>&1; then say "NX Redux Mobile"; ok "is on the console"
fi

say "Install $(basename "$APK")"
OUT="$(A install -r -g "$APK" 2>&1)"
if echo "$OUT" | grep -q Success; then ok "installed"
elif echo "$OUT" | grep -q INSTALL_FAILED_UPDATE_INCOMPATIBLE; then
  bad "There is an NX Extras on the console that was signed with another key. Removing it loses its settings, so this script won't."
  echo "      If that's fine: $ADB -s $SERIAL uninstall $PKG   and run this again."; exit 1
else echo "$OUT"; bad "it did not install"; exit 1; fi

# A new app comes in a language every Android understands, and the console translates it again and again while it runs.
# Done once for all of it, the pages open quicker and music needs less of the processor behind a game.
say "Translate it for this processor (a minute at most)"
if A shell cmd package compile -m speed -f $PKG 2>/dev/null | grep -q Success; then ok "done, so it starts quicker and needs less"
else echo "   --  This console doesn't do that on request. Android does it by itself, a little every night."; fi

say "Permissions"
for p in POST_NOTIFICATIONS READ_MEDIA_AUDIO ACCESS_FINE_LOCATION; do
  A shell pm grant $PKG android.permission.$p >/dev/null 2>&1
  if A shell dumpsys package $PKG | grep -q "android.permission.$p: granted=true"; then ok "$p"; else bad "$p was not granted"; fi
done
A shell appops set --uid $PKG MANAGE_EXTERNAL_STORAGE allow
if A shell appops get --uid $PKG MANAGE_EXTERNAL_STORAGE | grep -q allow; then ok "All-files access"; else bad "All-files access is not set"; fi

if [ "$EXEMPT" = 1 ]; then
  say "Battery"
  A shell dumpsys deviceidle whitelist +$PKG >/dev/null 2>&1
  if A shell dumpsys deviceidle whitelist | grep -q "$PKG"; then ok "Not optimised, so music keeps playing behind a game"; else bad "Could not take it off battery optimisation"; fi
fi

say "Location, for Speed"
if A shell cmd location is-location-enabled 2>/dev/null | grep -q true; then ok "Location is on, so Speed can show which access point the console is on"
else echo "   --  Location is off. Speed still measures, but it can't show which access point the console is on."; fi

# Android keeps the accessibility services that are on in one list. Somebody else's can be in it too, so only our own
# name goes in or comes out.
SERVICE=$PKG/com.nxextras.keys.HelperService
services() { A shell settings get secure enabled_accessibility_services | tr -d '\r' | tr ':' '\n' | grep -v -x -e null -e ''; }
others() { services | grep -v -x -e "$SERVICE" -e "$PKG/.keys.HelperService" | paste -s -d: -; }
helper_is_on() { [ "$(services | paste -s -d: -)" != "$(others)" ]; }
helper_runs() { A shell ps -A -o NAME | tr -d '\r' | grep -q -x "$PKG:helper"; }
set_services() {
  A shell "settings put secure enabled_accessibility_services '$1'"
  if [ -n "$1" ]; then A shell "settings put secure accessibility_enabled 1"; else A shell "settings put secure accessibility_enabled 0"; fi
}
# Android also takes a stopped app's name off that list, a moment later. If the helper was on, it goes back on.
stop_app() {
  WAS=""; helper_is_on && WAS="$(services | paste -s -d: -)"
  A shell am force-stop $PKG
  [ -n "$WAS" ] || return 0
  for i in 1 2 3 4 5; do helper_is_on || break; sleep 1; done
  helper_is_on || set_services "$WAS"
}

if [ -n "$SPEED" ]; then
  say "Speed's home server"
  D=/sdcard/Android/data/$PKG/files/Speed
  # Android lets an app read this folder only if the app made it, so Speed is opened once to make it.
  if [ "$(A shell "stat -c %U $D 2>/dev/null" | tr -d '\r')" = shell ]; then
    A shell "rm -f $D/speed.txt; rmdir $D" >/dev/null 2>&1
  fi
  if ! A shell "[ -d $D ]"; then
    A shell am start -W -n $PKG/.speed.SpeedActivity >/dev/null 2>&1; sleep 1
  fi
  TMP="$(mktemp)"; printf 'server=%s\n' "$SPEED" > "$TMP"
  if A shell "[ -d $D ]" && A push "$TMP" "$D/speed.txt" >/dev/null 2>&1; then ok "speed.txt: server=$SPEED"; else bad "Could not write $D/speed.txt"; fi
  rm -f "$TMP"
  stop_app    # Speed reads the file when it starts
fi

helper_on() {
  A shell pm grant $PKG android.permission.WRITE_SECURE_SETTINGS >/dev/null 2>&1
  A shell appops set $PKG WRITE_SETTINGS allow
  REST="$(others)"; set_services "${REST:+$REST:}$SERVICE"
  for i in 1 2 3 4 5 6; do helper_runs && break; sleep 1; done
  if helper_runs; then ok "The helper is on: Shortcuts work everywhere, and Lights can follow the battery, the picture and Music"
  else bad "The helper did not start. On the console it's under Settings > Accessibility > NX Extras helper."; fi
  if A shell dumpsys package $PKG | grep -q "android.permission.WRITE_SECURE_SETTINGS: granted=true"; then ok "It may make the screen warmer, and the pages can switch it on and off"
  else bad "Night Light and the switch on the pages were not allowed"; fi
  if A shell appops get $PKG WRITE_SETTINGS | grep -q allow; then ok "It may change the screen's brightness"; else bad "The screen's brightness was not allowed"; fi
}
helper_off() {
  if helper_is_on; then
    set_services "$(others)"
    sleep 2    # it puts back what Fn changed before it goes
    ok "The helper is off"
  else ok "The helper wasn't on"; fi
  A shell pm revoke $PKG android.permission.WRITE_SECURE_SETTINGS >/dev/null 2>&1
  A shell appops set $PKG WRITE_SETTINGS default
  ok "Its two permissions are gone too"
}
if [ -n "$HELPER" ]; then say "Helper, for Shortcuts and Lights"; if [ "$HELPER" = on ]; then helper_on; else helper_off; fi; fi

buttons_say() {   # the letter that arrives when the button marked A is pressed, or nothing after a minute
  A logcat -c
  A shell am start -W -n $PKG/.core.PadCheckActivity >/dev/null 2>&1
  for i in $(seq 1 60); do
    L="$(A logcat -d -s NXX-pad:I | tr -d '\r' | sed -n 's/.*raw KEYCODE_BUTTON_\([AB]\) .*scan=305 .*/\1/p' | tail -1)"
    if [ -n "$L" ]; then echo "$L"; break; fi
    sleep 1
  done
  stop_app
}

# The part that runs on the console. The letters above are right for the consoles NX Redux Mobile plays by letter. The
# ones it plays by place, PlayStation, Sega, arcade and so on, expect the factory order, so they get the four lines that
# NX Redux Mobile's own page Controls, Button Mapping would write. A file with a button mapping of its own is left alone.
game_buttons() {   # on or off
  A shell sh -s "$1" "'$NXHOME'" <<'CONSOLE' | tr -d '\r'
want=$1; home=$2
lines='nx_map_A = B
nx_map_B = A
nx_map_X = Y
nx_map_Y = X'
if [ -n "$home" ]; then set -- "$home"; else set -- /storage/*-*/NXRedux /storage/emulated/0/NXRedux; fi
for home in "$@"; do
  base=$home/.userdata/android
  [ -d "$home/.userdata" ] || continue
  echo "home $home"
  for d in PS-pcsx_rearmed PSX-swanstation PS2-armsx2 PSP-ppsspp MD-picodrive SMS-picodrive GG-picodrive \
           SG1000-picodrive SEGACD-picodrive 32X-picodrive GPGX-genesis_plus_gx GPGX_SMS-genesis_plus_gx \
           GPGX_GG-genesis_plus_gx GPGX_SG1000-genesis_plus_gx GPGX_SEGACD-genesis_plus_gx SATURN-yabasanshiro \
           PCE-mednafen_pce_fast FBN-fbneo A2600-stella2014 A5200-a5200 A7800-prosystem COLECO-gearcoleco \
           P8-fake08 PRBOOM-prboom; do
    f=$base/$d/minarch.cfg; has=
    [ -f "$f" ] && has=$(grep -E '^-?(nx|minarch)_map_' "$f" | tr -d '\r' | sort)
    if [ "$want" = on ]; then
      if [ "$has" = "$lines" ]; then echo "same $d"; continue; fi
      if [ -n "$has" ]; then echo "own $d"; continue; fi
      mkdir -p "$base/$d"
      { if [ -s "$f" ]; then cat "$f"; [ -z "$(tail -c 1 "$f")" ] || echo; fi; echo "$lines"; } > "$f.new"
      if [ "$(grep -c '^nx_map_' "$f.new")" = 4 ] && mv "$f.new" "$f"; then echo "done $d"; else rm -f "$f.new"; echo "failed $d"; fi
    else
      if [ -z "$has" ]; then echo "same $d"; continue; fi
      if [ "$has" != "$lines" ]; then echo "own $d"; continue; fi
      grep -v -E '^nx_map_[ABXY] = ' "$f" > "$f.new"
      if [ -s "$f.new" ]; then mv "$f.new" "$f"; else rm -f "$f.new" "$f"; rmdir "$base/$d" 2>/dev/null; fi
      if [ -f "$f" ] && grep -q '^nx_map_' "$f"; then echo "failed $d"; else echo "done $d"; fi
    fi
  done
done
CONSOLE
}
games() {   # on or off, and says how it went
  if ! A shell pm path $NXPKG >/dev/null 2>&1; then echo "   --  NX Redux Mobile isn't on the console, so there are no games to look after"; return; fi
  OUT="$(game_buttons "$1")"
  if ! echo "$OUT" | grep -q '^home '; then
    bad "NX Redux Mobile's home folder wasn't found. Open NX Redux Mobile once, or name the folder with --nx-home, and run this again."; return
  fi
  echo "$OUT" | sed -n 's/^home /   In /p'
  N="$(echo "$OUT" | grep -c -E '^(done|same) ')"
  if [ "$1" = on ]; then ok "$N sets of settings keep their buttons in place: PlayStation, Sega, arcade and the like"
  else ok "$N sets of settings are as they were"; fi
  OWN="$(echo "$OUT" | sed -n 's/^own //p' | tr '\n' ' ')"
  [ -n "$OWN" ] && echo "   --  Left alone, because you mapped their buttons yourself: $OWN"
  FAILED="$(echo "$OUT" | sed -n 's/^failed //p' | tr '\n' ' ')"
  [ -n "$FAILED" ] && bad "Could not write: $FAILED"
  return 0
}
trimui() {   # TrimUI's own menus: 0 goes by the letters, 1 is how the console comes
  A shell setprop $CONFIRM "$1"
  if [ "$(A shell getprop $CONFIRM | tr -d '\r')" = "$1" ]; then ok "TrimUI's own menus"; else bad "TrimUI's own menus did not follow"; fi
}

factory() {
  if ! A shell pm path $BTNPKG >/dev/null 2>&1; then ok "Printed Buttons isn't on the console"
  elif A uninstall $BTNPKG 2>&1 | grep -q Success; then ok "Printed Buttons is off the console"
  else bad "Printed Buttons could not be removed"; fi
  trimui 1
  games off
}

if [ -n "$BUTTONS" ]; then
  if [ "$BUTTONS" = printed ]; then say "Buttons as printed"; else say "Buttons as they came"; fi
  if [ "$MODEL" != TG4070 ]; then
    bad "This is for the TrimUI Brick Hammer Pro U only. Nothing was changed."
  elif [ "$BUTTONS" = printed ]; then
    # Android reads a key map when its app is new. After an update the old map stays in force until the next restart, so
    # an older Printed Buttons goes first. It has no settings to lose.
    OLDER=""; if A shell pm path $BTNPKG >/dev/null 2>&1; then OLDER=1; A uninstall $BTNPKG >/dev/null 2>&1; fi
    OUT="$(A install "$BTNAPK" 2>&1)"
    if ! echo "$OUT" | grep -q Success; then
      echo "$OUT"
      if [ -z "$OLDER" ]; then bad "$(basename "$BTNAPK") did not install. Nothing was changed."
      else bad "$(basename "$BTNAPK") did not install, so the buttons go back to how they came."; factory; fi
    else
      ok "installed $(basename "$BTNAPK")"
      echo "   On the console: press the button marked A once. It waits a minute."
      sleep 2
      GOT="$(buttons_say)"
      if [ "$GOT" = A ]; then
        ok "A sends A now, and so B sends B, X sends X and Y sends Y"
        trimui 0
        games on
        echo "   To take it all back: bash install.sh --factory-buttons"
      else
        if [ -z "$GOT" ]; then bad "Nothing arrived within a minute, so the buttons go back to how they came. Run this again when you're ready."
        else bad "A still sends B. This firmware doesn't take the key map, so the buttons go back to how they came."; fi
        factory
      fi
    fi
  else
    factory
  fi
fi

say "Done. NX Extras $(A shell dumpsys package $PKG | sed -n 's/.*versionName=//p' | head -1 | tr -d '\r')"
cat <<'TXT'
   In NX Redux Mobile: Tools > All Apps. On each of these, press Menu, then Add to Tools (or Pin to Home):
     Music, Reader, Weather, Feeds, Clock, Racing, Speed, Lights, Shortcuts
   The look of the music player is under Music > Settings > Player style.
TXT
helper_is_on || echo "   Shortcuts, and most of Lights, need the helper. Switch it on there, or run this again with --helper."

if [ "$CHECK" = 1 ]; then
  say "Button check"
  A logcat -c
  A shell am start -n $PKG/.core.PadCheckActivity >/dev/null 2>&1
  echo "   On the console: press every button once (D-pad, A B X Y, L1 R1 L2 R2, SELECT START MENU),"
  echo "   then hold START and SELECT together to finish. It waits up to two minutes."
  sleep 3
  for i in $(seq 1 120); do
    A shell dumpsys activity activities | grep -q "ResumedActivity.*PadCheckActivity" || break
    sleep 1
  done
  LOG="$(A logcat -d -s NXX-pad:I | tr -d '\r')"
  MISS=""
  for p in UP DOWN LEFT RIGHT A B X Y L1 R1 L2 R2 SELECT START MENU; do
    if echo "$LOG" | grep -q "pad $p down"; then
      RAW="$(echo "$LOG" | grep -m1 -- "-> $p scan" | sed -n 's/.*raw KEYCODE_\([A-Z0-9_]*\).*/\1/p')"
      ok "$p  ${RAW:-(analog trigger)}"
    else bad "$p was not pressed or not seen"; MISS="$MISS $p"; fi
  done
  OTHER="$(echo "$LOG" | grep -- "-> unused" | sed -n 's/.*raw KEYCODE_\([A-Z0-9_]*\).*/\1/p' | sort -u | tr '\n' ' ')"
  [ -n "$OTHER" ] && echo "   Keys the tools don't use: $OTHER"
  case "$MISS" in *MENU*) echo "   If MENU closed the button check, the console sends it as Home. The tools then quit with Home instead.";; esac
fi
