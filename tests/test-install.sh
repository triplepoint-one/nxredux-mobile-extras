#!/bin/bash
# Checks what tools/install.sh does for the printed buttons, on a pretend console in a temporary folder.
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
  install) case "$*" in *Printed-Buttons*) echo com.nxextras.printedbuttons >> "$ROOT/packages";; esac; echo Success;;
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
      "sh -s "*) sed "s#/storage/#$ROOT/storage/#g" | eval "sh -s ${C#sh -s }";;
    esac;;
esac
ADB
chmod +x "$T/adb"
printf '#!/bin/bash\nexit 0\n' > "$T/sleep"; chmod +x "$T/sleep"   # nobody has to wait in a test

fresh() {
  rm -rf "$ROOT"; CARD="$ROOT/storage/1234-ABCD/NXRedux"; SET="$CARD/.userdata/android"; mkdir -p "$SET"
  echo com.nxredux.mobile > "$ROOT/packages"; echo 1 > "$ROOT/confirm"; echo TG4070 > "$ROOT/model"
  echo yes > "$ROOT/presses"; echo yes > "$ROOT/knows"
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
fresh; rm "$T/kit/Printed-Buttons-1.0.0.apk"; run --printed-buttons
is "without the small app beside it, it stops first" 1 "$(echo "$OUT" | grep -c 'needs Printed-Buttons')"

echo; if [ $FAIL = 0 ]; then echo "all $N passed"; else echo "something failed"; exit 1; fi
