#!/bin/sh
# Fetches MiSans Semibold, the typeface of NX Redux, into the app's assets. Xiaomi lets you put MiSans inside an
# app but not hand it out by itself, so it isn't in this repository. NX Redux fetches it from the same place.
set -eu
here=$(cd "$(dirname "$0")/.." && pwd)
out="$here/app/src/main/assets/fonts/MiSans-Semibold.ttf"
[ -s "$out" ] && { echo "MiSans is already there"; exit 0; }
sum() { if command -v sha256sum >/dev/null 2>&1; then sha256sum "$1"; else shasum -a 256 "$1"; fi | cut -d' ' -f1; }
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
curl -fL --retry 3 -o "$tmp/MiSans.zip" https://hyperos.mi.com/font-download/MiSans.zip
unzip -o -j "$tmp/MiSans.zip" "MiSans/ttf/MiSans-Semibold.ttf" -d "$tmp" >/dev/null
[ "$(sum "$tmp/MiSans-Semibold.ttf")" = 77c23f31ae124867778344970155a0c8d34a89897dedaab81aeee82ff00a4ce6 ] ||
  { echo "This isn't the MiSans we know. Nothing was changed." >&2; exit 1; }
mkdir -p "$(dirname "$out")"
mv "$tmp/MiSans-Semibold.ttf" "$out"
echo "MiSans is in $out"
