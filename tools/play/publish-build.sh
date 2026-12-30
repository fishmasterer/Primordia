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
# Testers download the launcher as a zip: browsers drop the execute bit on a bare
# .command file, but a zip keeps it and macOS unzips it on double-click.
python3 - <<'PY'
import zipfile
src = "Play Primordia.command"
info = zipfile.ZipInfo(src, date_time=(2026, 1, 1, 0, 0, 0))
info.create_system = 3                      # Unix, so the mode below is honoured
info.external_attr = (0o100755 << 16)       # regular file, rwxr-xr-x
info.compress_type = zipfile.ZIP_DEFLATED
with zipfile.ZipFile("Play-Primordia.zip", "w") as z:
    z.writestr(info, open(src, "rb").read())
PY
{ echo "$NAME"; [ -n "$NOTES" ] && echo "$NOTES"; } > latest.txt
# What the phone pack checks its download against (docs/phone-pack.md). Other mods' lines stay.
mkdir -p phone
touch phone/mods.txt
SUM="$(python3 -c 'import hashlib, sys; print(hashlib.sha256(open(sys.argv[1], "rb").read()).hexdigest())' "builds/$NAME")"
{ echo "$SUM  builds/$NAME"; grep -v '  builds/primordia-' phone/mods.txt || true; } > phone/mods.new
mv phone/mods.new phone/mods.txt
git add -A
git commit -q -m "Publish $NAME"
git -c push.negotiate=true push -q origin main
echo "Published $NAME. Testers get it the next time they double-click Play Primordia."
