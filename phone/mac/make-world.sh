#!/bin/bash
# A new world for somebody who plays alone, without the game's screens for making one: the shared world's server makes it, in a folder of its own.
# make-world.sh <the shared world's folder> <the mod's jar> <a game's saves folder>
set -eu
shared="$1/server" mod="$2" saves="$3" here="$(cd "$(dirname "$0")" && pwd)"
script="$here/shared-world.sh"; [ -f "$script" ] || script="$here/../../tools/shared-world/shared-world.sh"
[ -f "$shared/eula.txt" ] || { echo "The shared world has not been set up on the Mac yet." >&2; exit 3; }
mkdir -p "$saves"; [ ! -e "$saves/My World" ] || { echo "There is a world already." >&2; exit 4; }
t="$(mktemp -d "$(dirname "$saves")/.making.XXXXXX")"
export PRIMORDIA_SHARED_DIR="$t" PRIMORDIA_SHARED_PORT="${PRIMORDIA_MAKING_PORT:-47702}" PRIMORDIA_SHARED_IDLE=0 PRIMORDIA_SHARED_MEMORY=2G
trap 'bash "$script" stop >/dev/null 2>&1 || true; rm -rf "${t:?}"' EXIT
mkdir "$t/server"; cp -cR "$shared/libraries" "$shared"/installed-* "$shared/eula.txt" "$t/server/" # -c: no second copy on the disk
bash "$script" start --mod "$mod" >/dev/null
bash "$script" stop >/dev/null
[ -f "$t/server/world/level.dat" ]
# The game asks about "experimental settings" the first time it opens a world with a mod's dimensions. Its answer is kept in the world: yes.
l="$t/server/world/level.dat"
gunzip -c < "$l" | perl -0777 -pe 's/(confirmedExperimentalSettings)\x00/$1\x01/' | gzip -c > "$l.new"; mv "$l.new" "$l"
mv "$t/server/world" "$saves/My World"
