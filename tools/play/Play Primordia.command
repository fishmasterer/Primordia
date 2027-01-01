#!/bin/bash
# Play Primordia: gets the newest Primordia build, puts it in your Prism Launcher
# "Primordia" instance (making that instance if needed) and starts the game.
# Double-click to run. Every launch checks for a new build automatically.

BUILDS_REPO="fishmasterer/primordia-builds"   # public repo: latest.txt, and the jars in its releases
NEOFORGE_VERSION="21.1.268"                   # used only when the instance is created
MC_VERSION="1.21.1"

cd "$(dirname "$0")" || exit 1
HERE="$(pwd)"
PRISM_DATA="$HOME/Library/Application Support/PrismLauncher"
INSTANCES="$PRISM_DATA/instances"
CACHE="$HOME/Library/Application Support/Primordia"
mkdir -p "$CACHE"

pause_exit() { echo ""; read -n 1 -s -r -p "Press any key to close."; exit "${1:-1}"; }

echo "=== Play Primordia ==="

# 1. Download the newest build, if there is one we don't have yet.
#    latest.txt in the builds repo holds the jar's file name on line 1 and
#    optional "what's new" notes on the lines after it. The jar is a file of the
#    release v<version>. builds/ in the repo is where it was before; now a small jar
#    lies there that fetches the real one when the game starts, so it does as a spare.
echo "Checking for a new build..."
RAW="https://raw.githubusercontent.com/$BUILDS_REPO/main"
RELEASES="https://github.com/$BUILDS_REPO/releases/download"
# The small jar is a few KB and the real one about 100 MB.
is_small() { [ "$(wc -c < "$1")" -lt 1000000 ]; }
get_jar() { curl -fL --max-time 900 --progress-bar -o "$CACHE/$NAME.part" "$1" && unzip -tq "$CACHE/$NAME.part" >/dev/null 2>&1; }
LATEST="$(curl -fsSL --max-time 15 "$RAW/latest.txt?t=$(date +%s)" 2>/dev/null)"
NAME="$(printf '%s\n' "$LATEST" | head -n 1 | tr -d '\r[:space:]')"
if [[ "$NAME" =~ ^primordia-[A-Za-z0-9._-]+\.jar$ ]]; then
  VERSION="${NAME#primordia-}"; VERSION="${VERSION%.jar}"
  if [ -s "$CACHE/$NAME" ] && ! is_small "$CACHE/$NAME"; then
    echo "You already have the newest build ($NAME)."
  else
    echo "Downloading $NAME..."
    if get_jar "$RELEASES/v$VERSION/$NAME" || get_jar "$RAW/builds/$NAME"; then
      mv "$CACHE/$NAME.part" "$CACHE/$NAME"
      for old in "$CACHE"/primordia-*.jar; do [ "$old" != "$CACHE/$NAME" ] && rm -f "$old"; done
      NOTES="$(printf '%s\n' "$LATEST" | tail -n +2)"
      [ -n "$NOTES" ] && { echo ""; echo "What's new:"; echo "$NOTES"; echo ""; }
    else
      rm -f "$CACHE/$NAME.part"
      echo "The download didn't finish. I'll use the build you already have."
    fi
  fi
else
  echo "I couldn't reach the update server, so I'll use the build you already have."
fi

# The newest jar we have: a downloaded one, or one sitting next to this script.
JAR="$(ls -t "$CACHE"/primordia-*.jar "$HERE"/primordia-*.jar 2>/dev/null | grep -v -- '-sources' | head -n 1)"
if [ -z "$JAR" ]; then
  echo "I don't have any Primordia build yet. Check your internet connection and try again."
  pause_exit 1
fi
echo "Mod file: $(basename "$JAR")"

# 2. Find Prism Launcher.
APP=""
for a in "/Applications/Prism Launcher.app" "$HOME/Applications/Prism Launcher.app" \
         "/Applications/PrismLauncher.app" "$HOME/Applications/PrismLauncher.app"; do
  [ -d "$a" ] && { APP="$a"; break; }
done
[ -z "$APP" ] && APP="$(mdfind "kMDItemCFBundleIdentifier == 'org.prismlauncher.PrismLauncher'" 2>/dev/null | head -n 1)"
if [ -z "$APP" ] || [ ! -d "$APP" ]; then
  echo "I couldn't find Prism Launcher. Install it from https://prismlauncher.org,"
  echo "open it once and sign in with your Minecraft account, then double-click this again."
  pause_exit 1
fi
if [ ! -d "$PRISM_DATA" ]; then
  echo "Open Prism Launcher once and sign in with your Minecraft account, then double-click this again."
  pause_exit 1
fi

# 3. Find the "Primordia" instance, or make it.
mkdir -p "$INSTANCES"
INST=""
shopt -s nocasematch
for d in "$INSTANCES"/*/; do
  [ -d "$d" ] || continue
  dir="$(basename "$d")"
  name="$(grep -m1 '^name=' "$d/instance.cfg" 2>/dev/null | cut -d= -f2-)"
  if [[ "$dir" == "Primordia" || "$name" == "Primordia" ]]; then INST="$dir"; break; fi
done
shopt -u nocasematch

if [ -z "$INST" ]; then
  INST="Primordia"
  echo "Making a Prism instance called \"Primordia\" (Minecraft $MC_VERSION with NeoForge $NEOFORGE_VERSION)..."
  mkdir -p "$INSTANCES/$INST/minecraft/mods"
  cat > "$INSTANCES/$INST/instance.cfg" <<EOF
InstanceType=OneSix
name=Primordia
iconKey=default
EOF
  cat > "$INSTANCES/$INST/mmc-pack.json" <<EOF
{
    "components": [
        { "important": true, "uid": "net.minecraft", "version": "$MC_VERSION" },
        { "uid": "net.neoforged", "version": "$NEOFORGE_VERSION" }
    ],
    "formatVersion": 1
}
EOF
  echo "Done. The first start downloads Minecraft and NeoForge, so it takes a few minutes."
elif ! grep -q '"net.neoforged"' "$INSTANCES/$INST/mmc-pack.json" 2>/dev/null; then
  echo "Your \"Primordia\" instance doesn't have NeoForge yet."
  echo "In Prism, right-click it, choose Edit, then Version, then \"Install NeoForge\" ($MC_VERSION)."
  pause_exit 1
fi
echo "Instance: $INST"

# 4. Swap old Primordia jars for the new one.
BASE="$INSTANCES/$INST"
if [ -d "$BASE/minecraft" ]; then GAME="$BASE/minecraft"
elif [ -d "$BASE/.minecraft" ]; then GAME="$BASE/.minecraft"
else GAME="$BASE/minecraft"; fi
MODS="$GAME/mods"
mkdir -p "$MODS"
if ! cmp -s "$JAR" "$MODS/$(basename "$JAR")"; then
  for old in "$MODS"/primordia-*.jar; do
    [ -e "$old" ] || continue
    echo "Removing old version: $(basename "$old")"
    rm -f "$old"
  done
  cp "$JAR" "$MODS/" && echo "Installed $(basename "$JAR")"
else
  echo "$(basename "$JAR") is already installed."
fi

# 5. Launch.
BIN=""
for b in "$APP"/Contents/MacOS/*; do [ -x "$b" ] && [ -f "$b" ] && { BIN="$b"; break; }; done
if [ -z "$BIN" ]; then
  echo "Prism Launcher is at $APP but I couldn't find its program inside, so the game didn't start."
  pause_exit 1
fi
echo "Starting Minecraft through Prism Launcher..."
LOG="${TMPDIR:-/tmp}/primordia-launch.log"
nohup "$BIN" --launch "$INST" >"$LOG" 2>&1 &
PID=$!
sleep 4
if kill -0 "$PID" 2>/dev/null; then
  echo "Prism Launcher is starting the game. You can close this window."
  sleep 2; exit 0
fi
wait "$PID"; CODE=$?
if [ "$CODE" -eq 0 ]; then
  # Prism was already open: it handed the launch to the running window.
  echo "Prism Launcher is starting the game. You can close this window."
  sleep 2; exit 0
fi
echo "Prism Launcher didn't start the game (error $CODE). What it said:"
tail -n 15 "$LOG"
echo ""
echo "The mod is installed, so you can open Prism and play the \"Primordia\" instance yourself."
pause_exit 1
