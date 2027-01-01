#!/bin/bash
# Publish a Primordia jar to the public playtest repo so testers' launchers
# pick it up on their next launch. Two steps, as GitHub makes the release in between:
#   tools/play/publish-build.sh hand-over build/libs/primordia-0.50.0.jar "One line per change"
#     pushes the jar in parts; the repo's Release job puts it on GitHub Releases (about a minute)
#   tools/play/publish-build.sh publish build/libs/primordia-0.50.0.jar "One line per change"
#     checks that the release has this very jar, then pushes what tells everyone about it.
# Both push the branch $BRANCH (release-<version> if not set) over what it had. Merge a pull request from it after
# the second step: testers get the version then. Needs push access to fishmasterer/primordia-builds.
set -euo pipefail
STEP="${1:-}"; JAR="${2:-}"; NOTES="${3:-}"
[[ "$STEP" = hand-over || "$STEP" = publish ]] && [ -f "$JAR" ] || { sed -n '2,10p' "$0"; exit 2; }
NAME="$(basename "$JAR")"
[[ "$NAME" =~ ^primordia-[0-9]+\.[0-9]+\.[0-9]+\.jar$ ]] || { echo "Unexpected jar name: $NAME"; exit 1; }
VERSION="${NAME#primordia-}"; VERSION="${VERSION%.jar}"
BRANCH="${BRANCH:-release-$VERSION}"
[ "$BRANCH" != main ] || { echo "Not main: the jar must stay out of it."; exit 1; }
HERE="$(cd "$(dirname "$0")" && pwd)"
sum() { python3 -c 'import hashlib, sys; print(hashlib.sha256(open(sys.argv[1], "rb").read()).hexdigest())' "$1"; }
SUM="$(sum "$JAR")"
JAR="$(cd "$(dirname "$JAR")" && pwd)/$NAME"
# The small jar that old copies of Play Primordia get in place of the real one (docs/phone-pack.md).
SMALL="$HERE/../../build/libs/primordia-desktop-updater.jar"
[ "$STEP" = hand-over ] || [ -f "$SMALL" ] || { echo "Run ./gradlew desktopUpdaterJar first."; exit 1; }
WORK="$(mktemp -d)"
trap 'rm -rf "${WORK:?}"' EXIT
# Without the old jars, about 5 GB of them: only what is changed here is fetched.
git clone -q --depth 1 --filter=blob:none --sparse https://github.com/fishmasterer/primordia-builds "$WORK/builds"
cd "$WORK/builds"
git checkout -q -B "$BRANCH"

if [ "$STEP" = hand-over ]; then
  mkdir handover
  echo "$NAME" > handover/name
  echo "$SUM" > handover/sha256
  echo "$NOTES" > handover/notes
  split -b 40m "$JAR" handover/part-
  git add --sparse handover
  git commit -q -m "Hand over $NAME"
  git push -q --force origin "$BRANCH"
  echo "Handed over $NAME on $BRANCH. Next, when its Release job is done: publish."
  exit
fi

echo "Checking the release..."
curl -fsSL --retry 3 -o "$WORK/$NAME" "https://github.com/fishmasterer/primordia-builds/releases/download/v$VERSION/$NAME" \
  || { echo "There is no release v$VERSION with $NAME yet."; exit 1; }
[ "$(sum "$WORK/$NAME")" = "$SUM" ] || { echo "The release v$VERSION has another jar than this one."; exit 1; }
mkdir -p builds phone
cp "$SMALL" "builds/$NAME"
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
{ echo "$NAME"; [ -z "$NOTES" ] || echo "$NOTES"; } > latest.txt
# What the phone pack and the small jar check their download against. Other mods' lines stay.
git show HEAD:phone/mods.txt > "$WORK/mods.txt" 2>/dev/null || true
{ echo "$SUM  builds/$NAME"; grep -v '  builds/primordia-' "$WORK/mods.txt" || true; } > phone/mods.txt
git add --sparse "builds/$NAME" "Play Primordia.command" Play-Primordia.zip latest.txt phone/mods.txt
git commit -q -m "Publish $NAME"
git push -q --force origin "$BRANCH"
echo "Pushed $BRANCH. Testers get $NAME the next time they start the game once its pull request is merged."
