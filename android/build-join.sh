#!/bin/sh
# Puts the page that friends join from together with the app: build-join.sh <signed apk> <empty folder>. It holds no invite and no address.
set -eu
cd "$(dirname "$0")"
mkdir -p "$2"
cp join/index.html app/src/main/assets/start/logo.png app/src/main/assets/start/scene.png "$2/"
cp "$1" "$2/Primordia.apk"
# A new address for each version, or browsers may hand out the one they kept.
sed -i "s/Primordia.apk\"/Primordia.apk?$(sha256sum "$1" | cut -c1-8)\"/" "$2/index.html"
