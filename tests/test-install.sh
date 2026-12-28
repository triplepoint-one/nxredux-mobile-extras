#!/bin/bash
# Checks which files tools/install.sh takes, and what it does for the printed buttons and the helper, on a pretend
# console in a temporary folder.
# Needs no console and no adb:   bash tests/test-install.sh
set -u
HERE="$(cd "$(dirname "$0")" && pwd)"
T="$(mktemp -d)"; trap 'rm -rf "$T"' EXIT
export ROOT="$T/console"; mkdir -p "$T/kit"
cp "$HERE/../tools/install.sh" "$T/kit/"; touch "$T/kit/NX-Extras-1.0.0.apk" "$T/kit/Printed-Buttons-1.0.0.apk"
FAIL=0; N=0
is() { N=$((N+1)); if [ "$2" = "$3" ]; then echo "ok    $1"; else FAIL=1; echo "FAIL  $1"; echo "      wanted: $2"; echo "      got:    $3"; fi; }

# A stand-in for adb. It keeps the pretend console's packages and settings in files, and runs the script meant for the
# console with this computer's sh, on the pretend card.
cat > "$T/adb" <<'ADB'
#!/bin/bash
[ "${1:-}" = -s ] && shift 2
have() { grep -qx "$1" "$ROOT/packages"; }
case "$1" in
  start-server) ;;
  devices) printf 'List of devices attached\nPRETEND\tdevice\n';;
  # Android reads a key map when its app is new. After an update the old one stays in force until the next start.
  install) F="$*"; echo "install ${F##*/}" >> "$ROOT/log"
    case "$F" in *Printed-Buttons*)
      [ "$(cat "$ROOT/takes")" = yes ] || { echo Failure; exit 1; }
      have com.nxextras.printedbuttons || { echo com.nxextras.printedbuttons >> "$ROOT/packages"; echo "${F##*Printed-Buttons-}" > "$ROOT/map"; };;
    esac; echo Success;;
  uninstall) if have "$2"; then grep -vx "$2" "$ROOT/packages" > "$ROOT/p"; mv "$ROOT/p" "$ROOT/packages"; echo Success; else echo Failure; fi;;
  logcat) [ "$2" = -c ] || { have com.nxextras.printedbuttons && [ "$(cat "$ROOT/knows")" = yes ] && L=A || L=B
            [ "$(cat "$ROOT/presses")" = yes ] && echo "I NXX-pad : raw KEYCODE_BUTTON_$L -> $L scan=305 dev='pad'"; };;
  shell) shift; C="$*"
    case "$C" in
      "getprop ro.product.model") cat "$ROOT/model";;
      "getprop ro.product.manufacturer") echo TRIMUI;;
      "getprop ro.build.version.release") echo 15;;
      "getprop ro.build.version.sdk") echo 35;;
      "getprop persist.vendor.trimui.system.input_confirm_key") cat "$ROOT/confirm";;
      "setprop persist.vendor.trimui.system.input_confirm_key "*) echo "${C##* }" > "$ROOT/confirm";;
      "pm path "*) have "${C##* }";;
      "cmd package compile "*) echo "$C" >> "$ROOT/log"; if [ "$(cat "$ROOT/compiles")" = yes ]; then echo Success; else echo 'Failure: no such command'; exit 1; fi;;
      "pm grant "*) grep -qx "${C##* }" "$ROOT/granted" || echo "${C##* }" >> "$ROOT/granted";;
      "pm revoke "*) grep -vx "${C##* }" "$ROOT/granted" > "$ROOT/p"; mv "$ROOT/p" "$ROOT/granted";;
      "dumpsys package com.nxextras") sed 's/$/: granted=true/' "$ROOT/granted";;
      "appops set com.nxextras WRITE_SETTINGS "*) echo "${C##* }" > "$ROOT/writes";;
      "appops get com.nxextras WRITE_SETTINGS") echo "WRITE_SETTINGS: $(cat "$ROOT/writes")";;
      "settings get secure enabled_accessibility_services") cat "$ROOT/services";;
      "settings get secure accessibility_enabled") cat "$ROOT/access";;
      "settings put secure "*) eval "set -- $C"; [ $# = 5 ] || exit 1
        case "$4" in enabled_accessibility_services) echo "$5" > "$ROOT/services";; accessibility_enabled) echo "$5" > "$ROOT/access";; esac;;
      # Android strikes a stopped app's services off the list, as long as nobody puts them back.
      "am force-stop com.nxextras") sed 's#com.nxextras/[^:]*##; s#::*#:#; s#^:##; s#:$##' "$ROOT/services" > "$ROOT/p"; mv "$ROOT/p" "$ROOT/services";;
      "ps -A -o NAME") [ "$(cat "$ROOT/access")" = 1 ] && grep -q 'com.nxextras/.*HelperService' "$ROOT/services" && echo com.nxextras:helper;;
      "sh -s "*) sed "s#/storage/#$ROOT/storage/#g" | eval "sh -s ${C#sh -s }";;
    esac;;
esac
ADB
chmod +x "$T/adb"
printf '#!/bin/bash\nexit 0\n' > "$T/sleep"; chmod +x "$T/sleep"   # nobody has to wait in a test

fresh() {
  rm -rf "$ROOT"; CARD="$ROOT/storage/1234-ABCD/NXRedux"; SET="$CARD/.userdata/android"; mkdir -p "$SET"
  echo com.nxredux.mobile > "$ROOT/packages"; echo 1 > "$ROOT/confirm"; echo TG4070 > "$ROOT/model"
  echo yes > "$ROOT/presses"; echo yes > "$ROOT/knows"; echo yes > "$ROOT/takes"; echo yes > "$ROOT/compiles"
  : > "$ROOT/granted"; echo default > "$ROOT/writes"; echo null > "$ROOT/services"; echo 0 > "$ROOT/access"
}
run() { OUT="$(cd "$T/kit" && PATH="$T:$PATH" ADB="$T/adb" bash install.sh "$@" 2>&1)"; }
state() { (cd "$CARD" && find . -type f | sort | while read -r f; do echo "$f"; cat "$f"; done; find . -type d | sort) | shasum; }
maps() { grep -l '^nx_map_A = B' "$SET"/*/minarch.cfg 2>/dev/null | wc -l | tr -d ' '; }
LINES='nx_map_A = B
nx_map_B = A
nx_map_X = Y
nx_map_Y = X'

fresh
mkdir -p "$SET/PS2-armsx2" "$SET/MD-picodrive" "$SET/GBA-gpsp" "$SET/PSP-ppsspp" "$SET/SATURN-yabasanshiro"
printf 'armsx2_upscale = 2\n' > "$SET/PS2-armsx2/minarch.cfg"
printf 'nx_a = 1\nnx_b = 2' > "$SET/MD-picodrive/minarch.cfg"                  # no line end at the end
printf 'nx_map_L1 = R1\nnx_map_R1 = L1\n' > "$SET/PSP-ppsspp/minarch.cfg"       # mapped by hand
printf 'nx_map_A = X\nnx_map_X = A\n' > "$SET/SATURN-yabasanshiro/minarch.cfg"  # mapped by hand
printf 'nx_c = 3\n' > "$SET/GBA-gpsp/minarch.cfg"
printf 'opt = x\n' > "$SET/MD-picodrive/A game.md.cfg"
BEFORE="$(state)"
run --printed-buttons
is "on: the small app is installed" 1 "$(grep -c printedbuttons "$ROOT/packages")"
is "on: TrimUI's menus follow" 0 "$(cat "$ROOT/confirm")"
is "on: 22 of the 24 get the four lines" 22 "$(maps)"
is "on: what was in a file stays" "armsx2_upscale = 2
$LINES" "$(cat "$SET/PS2-armsx2/minarch.cfg")"
is "on: a file without a last line end" "nx_a = 1
nx_b = 2
$LINES" "$(cat "$SET/MD-picodrive/minarch.cfg")"
is "on: a new file has the four lines only" "$LINES" "$(cat "$SET/PS-pcsx_rearmed/minarch.cfg")"
is "on: buttons mapped by hand stay" "nx_map_L1 = R1
nx_map_R1 = L1" "$(cat "$SET/PSP-ppsspp/minarch.cfg")"
is "on: and the installer says which" 1 "$(echo "$OUT" | grep -c 'mapped their buttons yourself: PSP-ppsspp SATURN-yabasanshiro')"
is "on: consoles played by letter stay" "nx_c = 3" "$(cat "$SET/GBA-gpsp/minarch.cfg")"
is "on: no complaints" 0 "$(echo "$OUT" | grep -A99 'Buttons as printed' | grep -c '!!')"
is "on: nothing left lying around" 0 "$(find "$ROOT" -name '*.new' | wc -l | tr -d ' ')"
ON="$(state)"; run --printed-buttons
is "on twice changes nothing" "$ON" "$(state)"
run --factory-buttons
is "off: the small app is gone" 0 "$(grep -c printedbuttons "$ROOT/packages")"
is "off: TrimUI's menus are back" 1 "$(cat "$ROOT/confirm")"
printf 'nx_a = 1\nnx_b = 2' > "$SET/MD-picodrive/minarch.cfg"   # its last line got a line end, nothing else
is "off: the card is as it was" "$BEFORE" "$(state)"
run --factory-buttons
is "off twice changes nothing" "$BEFORE" "$(state)"

fresh; echo no > "$ROOT/knows"; BEFORE="$(state)"; run --printed-buttons
is "a firmware that ignores the key map: said" 1 "$(echo "$OUT" | grep -c "doesn't take the key map")"
is "a firmware that ignores the key map: all undone" "$BEFORE 1 0" "$(state) $(cat "$ROOT/confirm") $(grep -c printedbuttons "$ROOT/packages")"
fresh; BEFORE="$(state)"; run --printed-buttons; echo no > "$ROOT/presses"; run --printed-buttons
is "nobody presses A the second time: all undone" "$BEFORE 1 0" "$(state) $(cat "$ROOT/confirm") $(grep -c printedbuttons "$ROOT/packages")"
fresh; echo Pixel > "$ROOT/model"; BEFORE="$(state)"; run --printed-buttons
is "another device is left alone" "$BEFORE 1 0" "$(state) $(cat "$ROOT/confirm") $(grep -c printedbuttons "$ROOT/packages")"
fresh; : > "$ROOT/packages"; BEFORE="$(state)"; run --printed-buttons
is "without NX Redux Mobile no folder is made" "$BEFORE" "$(state)"
fresh; mv "$CARD" "$ROOT/storage/1234-ABCD/My games"; CARD="$ROOT/storage/1234-ABCD/My games"; SET="$CARD/.userdata/android"; run --printed-buttons
is "a home folder with another name: said" 1 "$(echo "$OUT" | grep -c "home folder wasn't found")"
run --printed-buttons --nx-home "$CARD"
is "a home folder with another name: --nx-home" 24 "$(maps)"
fresh; run --printed-buttons; BEFORE="$(state)"; mv "$T/kit/Printed-Buttons-1.0.0.apk" "$T/kit/Printed-Buttons-1.0.1.apk"; run --printed-buttons
is "an update of the small app counts at once" "1.0.1.apk" "$(cat "$ROOT/map")"
is "an update of the small app leaves the rest alone" "$BEFORE 0" "$(state) $(cat "$ROOT/confirm")"
mv "$T/kit/Printed-Buttons-1.0.1.apk" "$T/kit/Printed-Buttons-1.0.0.apk"
echo no > "$ROOT/takes"; run --printed-buttons
is "an update that doesn't go on: all undone, and said" "1 0 0 1" "$(cat "$ROOT/confirm") $(grep -c printedbuttons "$ROOT/packages") $(maps) $(echo "$OUT" | grep -c 'did not install')"
fresh; echo no > "$ROOT/takes"; mkdir -p "$SET/PS2-armsx2"; echo "$LINES" > "$SET/PS2-armsx2/minarch.cfg"; BEFORE="$(state)"; run --printed-buttons
is "it doesn't go on the first time: nothing is changed" "$BEFORE 1" "$(state) $(cat "$ROOT/confirm")"
fresh; rm "$T/kit/Printed-Buttons-1.0.0.apk"; run --printed-buttons
is "without the small app beside it, it stops first" 1 "$(echo "$OUT" | grep -c 'needs Printed-Buttons')"

# Android can translate the whole app for the console's processor right away, or bit by bit while it's being used
fresh; run
is "the new app is translated as soon as it's there" "install NX-Extras-1.0.0.apk
cmd package compile -m speed -f com.nxextras" "$(cat "$ROOT/log")"
fresh; echo no > "$ROOT/compiles"; run; CODE=$?
is "a console that can't do that has the app all the same: said, and it goes on" "0 1 1 0" "$CODE $(echo "$OUT" | grep -c 'by itself') $(echo "$OUT" | grep -c '^== Done') $(echo "$OUT" | grep -A3 'Translate' | grep -c '!!')"

# The helper behind Lights and Shortcuts, which Android calls an accessibility service
OURS=com.nxextras/com.nxextras.keys.HelperService
helper() { echo "$(cat "$ROOT/services") $(cat "$ROOT/access") $(grep -c WRITE_SECURE_SETTINGS "$ROOT/granted") $(cat "$ROOT/writes")"; }
fresh; run
is "nobody asked for the helper: nothing is switched on" "null 0 0 default" "$(helper)"
is "nobody asked for the helper: it says how" 1 "$(echo "$OUT" | grep -c -- '--helper')"
run --helper
is "helper: it's on, with its two permissions" "$OURS 1 1 allow" "$(helper)"
is "helper: no complaints" 0 "$(echo "$OUT" | grep -A99 'Helper' | grep -c '!!')"
run --helper
is "helper twice changes nothing" "$OURS 1 1 allow" "$(helper)"
run --no-helper
is "no helper: all of it is taken back" " 0 0 default" "$(helper)"
fresh; run --no-helper
is "no helper where there never was one: nothing is touched" "null 0 0 default" "$(helper)"
fresh; echo org.other/.Reads > "$ROOT/services"; echo 1 > "$ROOT/access"; run --helper
is "helper: somebody else's service stays on" "org.other/.Reads:$OURS 1 1 allow" "$(helper)"
run --no-helper
is "no helper: somebody else's service still stays on" "org.other/.Reads 1 0 default" "$(helper)"
fresh; echo com.nxextras/.keys.HelperService > "$ROOT/services"; echo 1 > "$ROOT/access"; run --helper
is "helper: switched on by hand before, still only once in the list" "$OURS 1 1 allow" "$(helper)"

touch "$T/kit/Printed-Buttons-1.0.0.apk"; fresh; run --helper --printed-buttons
is "helper and printed buttons together: the helper is still on afterwards" "$OURS 1 1 allow" "$(helper)"
is "helper and printed buttons together: the buttons are done too" 0 "$(cat "$ROOT/confirm")"
run --printed-buttons
is "printed buttons later on: the helper stays on" "$OURS 1 1 allow" "$(helper)"
echo "org.other/.Reads:$OURS" > "$ROOT/services"; run --printed-buttons
is "printed buttons later on: somebody else's service stays on too" "org.other/.Reads:$OURS 1 1 allow" "$(helper)"
echo no > "$ROOT/presses"; run --printed-buttons
is "nobody presses A: the helper stays on as well" "org.other/.Reads:$OURS 1 1 allow" "$(helper)"
run --speed-server http://speed.example:8080
is "Speed's home server: the helper stays on" "org.other/.Reads:$OURS 1 1 allow" "$(helper)"
fresh; run --printed-buttons
is "printed buttons without the helper: it stays off" "null 0 0 default" "$(helper)"

# Which file it takes when several versions sit side by side: the older betas, then the finished one
picks() { rm -f "$T/kit"/*.apk; for v in "$@"; do touch "$T/kit/NX-Extras-$v.apk" "$T/kit/Printed-Buttons-$v.apk"; done
          fresh; run --printed-buttons; echo "$OUT" | sed -n 's/^== Install NX-Extras-//p; s/.*installed Printed-Buttons-//p' | sed 's/\.apk$//' | tr '\n' ' '; }
is "1.0.0 is newer than its beta" "1.0.0 1.0.0 " "$(picks 1.0.0-beta.1 1.0.0)"
is "a second beta is newer than the first" "1.0.0-beta.2 1.0.0-beta.2 " "$(picks 1.0.0-beta.1 1.0.0-beta.2)"
is "a beta of the next version is newer still" "1.1.0-beta.1 1.1.0-beta.1 " "$(picks 1.0.0 1.0.0-beta.2 1.1.0-beta.1)"
is "1.0.10 is newer than 1.0.9" "1.0.10 1.0.10 " "$(picks 1.0.9 1.0.10 1.0.0)"

echo; if [ $FAIL = 0 ]; then echo "all $N passed"; else echo "something failed"; exit 1; fi
