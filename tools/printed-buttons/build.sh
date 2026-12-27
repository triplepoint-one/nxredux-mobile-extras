#!/bin/bash
# Builds Printed-Buttons-<version>.apk, the small app that makes A, B, X and Y on the Hammer Pro U send what's printed
# on them.
#
#   tools/printed-buttons/build.sh [FOLDER]      the app goes into FOLDER, or into the current one
#
# Needs the Android SDK with build-tools 36.0.0 and platform 36. ANDROID_HOME says where it is.
# Signed like NX Extras itself: with the key in keystore.properties, else with your debug key. Without a storePassword
# in that file, the password is asked for.
set -euo pipefail
OUT="$(cd "${1:-.}" && pwd)"
cd "$(dirname "$0")"
SDK="${ANDROID_HOME:-$HOME/Library/Android/sdk}"
BT="$SDK/build-tools/36.0.0"; JAR="$SDK/platforms/android-36/android.jar"
[ -x "$BT/aapt2" ] && [ -f "$JAR" ] || { echo "No build-tools 36.0.0 or platform 36 in $SDK. Set ANDROID_HOME."; exit 1; }
VERSION="$(sed -n 's/.*android:versionName="\([^"]*\)".*/\1/p' AndroidManifest.xml)"
W="$(mktemp -d)"; trap 'rm -rf "$W"' EXIT

"$BT/aapt2" compile --dir res -o "$W/res.zip"
"$BT/aapt2" link -I "$JAR" --manifest AndroidManifest.xml -o "$W/linked.apk" --emit-ids "$W/ids.txt" "$W/res.zip"

# A key map says which controller it's for in two attributes that Android keeps to itself, so the SDK can't compile
# them. Their numbers were read from the console's own framework, firmware TG4070_B15_EN_U_02_20261207. If a firmware
# update moves them, Android ignores this app and the buttons are as they were. Then it needs the new numbers.
python3 - "$W/linked.apk" "$W/patched.apk" "$W/ids.txt" <<'PY'
import struct, sys, zipfile
src, dst, ids = sys.argv[1:]
REAL = {"padProduct": 0x01120110, "padVendor": 0x01120150}
app = dict(line.strip().split(" = ") for line in open(ids) if " = " in line)
swap = {int(v, 16): REAL[k.rsplit("/", 1)[1]] for k, v in app.items() if k.rsplit("/", 1)[1] in REAL}
assert len(swap) == 2, app
with zipfile.ZipFile(src) as a, zipfile.ZipFile(dst, "w") as b:
    for i in a.infolist():
        d = bytearray(a.read(i))
        if i.filename == "res/xml/layouts.xml":
            pos, done = 8, 0
            while pos < len(d):
                kind, head, size = struct.unpack_from("<HHI", d, pos)
                if kind == 0x0180:   # the table with the attributes' numbers
                    for q in range(pos + head, pos + size, 4):
                        v, = struct.unpack_from("<I", d, q)
                        if v in swap:
                            struct.pack_into("<I", d, q, swap[v]); done += 1
                pos += size
            assert done == 2, done
        b.writestr(i, bytes(d), zipfile.ZIP_STORED if i.filename == "resources.arsc" else i.compress_type)
PY
"$BT/zipalign" -f -p 4 "$W/patched.apk" "$W/aligned.apk"

KEYS=../../keystore.properties
prop() { sed -n "s/^$1=//p" "$KEYS" | head -1; }
APK="$OUT/Printed-Buttons-$VERSION.apk"
if [ -f "$KEYS" ]; then
  STORE="$(prop storeFile)"; case "$STORE" in /*) ;; *) STORE="../../$STORE";; esac
  export NXX_STORE_PASS="$(prop storePassword)" NXX_KEY_PASS="$(prop keyPassword)"
  ASK=(); [ -n "$NXX_STORE_PASS" ] && ASK=(--ks-pass env:NXX_STORE_PASS)
  [ -n "$NXX_KEY_PASS" ] && ASK+=(--key-pass env:NXX_KEY_PASS)
  "$BT/apksigner" sign --ks "$STORE" --ks-key-alias "$(prop keyAlias)" ${ASK[@]+"${ASK[@]}"} --v4-signing-enabled false --out "$APK" "$W/aligned.apk"
else
  "$BT/apksigner" sign --ks "$HOME/.android/debug.keystore" --ks-pass pass:android --v4-signing-enabled false --out "$APK" "$W/aligned.apk"
fi
"$BT/apksigner" verify "$APK"
echo "$APK"
