#!/bin/bash
# Publish a Primordia jar to the public playtest repo so testers' launchers
# pick it up on their next launch.
#   tools/play/publish-build.sh build/libs/primordia-0.11.13.jar "One line per change"
# Needs push access to fishmasterer/primordia-builds.
set -euo pipefail
JAR="$1"; NOTES="${2:-}"
NAME="$(basename "$JAR")"
[[ "$NAME" =~ ^primordia-[A-Za-z0-9._-]+\.jar$ ]] || { echo "Unexpected jar name: $NAME"; exit 1; }
HERE="$(cd "$(dirname "$0")" && pwd)"
WORK="$(mktemp -d)"
git clone -q --depth 1 https://github.com/fishmasterer/primordia-builds "$WORK/builds"
cd "$WORK/builds"
mkdir -p builds
cp "$JAR" "builds/$NAME"
cp "$HERE/Play Primordia.command" "Play Primordia.command"
chmod +x "Play Primordia.command"
# Testers download "Play Primordia.app" as a zip: the zip keeps the app's execute
# bit, and macOS unzips it on double-click. The old .command stays for anyone using it.
python3 "$HERE/mac-app/build-zip.py" Play-Primordia.zip
{ echo "$NAME"; [ -n "$NOTES" ] && echo "$NOTES"; } > latest.txt
git add -A
git commit -q -m "Publish $NAME"
git -c push.negotiate=true push -q origin main
echo "Published $NAME. Testers get it the next time they double-click Play Primordia."
