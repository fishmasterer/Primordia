#!/bin/bash
# Play Primordia (Mac app): gets the newest Primordia build, puts it in your Prism
# Launcher "Primordia" instance (making that instance if needed) and starts the game.
# This is the program inside "Play Primordia.app". It runs with no Terminal window:
# it speaks only through small macOS dialogs, and only when something needs you.
# A log of every run goes to ~/Library/Logs/Play Primordia.log.

BUILDS_REPO="fishmasterer/primordia-builds"   # public repo: latest.txt + builds/*.jar
NEOFORGE_VERSION="21.1.268"                   # used only when the instance is created
MC_VERSION="1.21.1"

export PATH="/usr/bin:/bin:/usr/sbin:/sbin"
PRISM_DATA="$HOME/Library/Application Support/PrismLauncher"
INSTANCES="$PRISM_DATA/instances"
CACHE="$HOME/Library/Application Support/Primordia"
LOGDIR="$HOME/Library/Logs"
mkdir -p "$CACHE" "$LOGDIR"
exec >"$LOGDIR/Play Primordia.log" 2>&1
echo "=== Play Primordia, $(date) ==="

# Show a message box. ask "text" [button ...]. Prints the button that was pressed.
# Text goes in as an argument, so quotes and odd characters need no escaping.
ask() {
  local text="$1"; shift
  [ $# -eq 0 ] && set -- "OK"
  /usr/bin/osascript - "$text" "$@" <<'AS' 2>/dev/null
on run argv
  set msg to item 1 of argv
  set btns to items 2 thru -1 of argv
  activate
  set r to display dialog msg with title "Play Primordia" buttons btns default button (last item of btns)
  return button returned of r
end run
AS
}
# Same, but closes by itself after a few seconds.
say_briefly() {
  /usr/bin/osascript - "$1" "$2" <<'AS' >/dev/null 2>&1
on run argv
  activate
  display dialog (item 1 of argv) with title "Play Primordia" buttons {"OK"} default button "OK" giving up after ((item 2 of argv) as integer)
end run
AS
}
fail() { echo "STOP: $1"; ask "$1" >/dev/null; exit 1; }

# 1. Download the newest build, if there is one we don't have yet.
#    latest.txt in the builds repo holds the jar's file name on line 1 and
#    optional "what's new" notes on the lines after it.
RAW="https://raw.githubusercontent.com/$BUILDS_REPO/main"
LATEST="$(curl -fsSL --max-time 15 "$RAW/latest.txt?t=$(date +%s)")"
NAME="$(printf '%s\n' "$LATEST" | head -n 1 | tr -d '\r[:space:]')"
NEWS=""
if [[ "$NAME" =~ ^primordia-[A-Za-z0-9._-]+\.jar$ ]]; then
  if [ -s "$CACHE/$NAME" ]; then
    echo "Already have the newest build ($NAME)."
  else
    echo "Downloading $NAME..."
    if curl -fsSL --max-time 300 -o "$CACHE/$NAME.part" "$RAW/builds/$NAME" \
       && unzip -tq "$CACHE/$NAME.part" >/dev/null 2>&1; then
      mv "$CACHE/$NAME.part" "$CACHE/$NAME"
      for old in "$CACHE"/primordia-*.jar; do [ "$old" != "$CACHE/$NAME" ] && rm -f "$old"; done
      NEWS="$(printf '%s\n' "$LATEST" | tail -n +2)"
      [ -z "$NEWS" ] && NEWS="(no notes for this one)"
    else
      rm -f "$CACHE/$NAME.part"
      echo "Download didn't finish; using the build already here."
    fi
  fi
else
  echo "Couldn't reach the update server; using the build already here."
fi

JAR="$(ls -t "$CACHE"/primordia-*.jar 2>/dev/null | grep -v -- '-sources' | head -n 1)"
[ -z "$JAR" ] && fail "I couldn't download Primordia. Check that you're online, then open Play Primordia again."
echo "Mod file: $(basename "$JAR")"

# 2. Find Prism Launcher.
APP=""
for a in "/Applications/Prism Launcher.app" "$HOME/Applications/Prism Launcher.app" \
         "/Applications/PrismLauncher.app" "$HOME/Applications/PrismLauncher.app"; do
  [ -d "$a" ] && { APP="$a"; break; }
done
[ -z "$APP" ] && APP="$(mdfind "kMDItemCFBundleIdentifier == 'org.prismlauncher.PrismLauncher'" 2>/dev/null | head -n 1)"
if [ -z "$APP" ] || [ ! -d "$APP" ]; then
  echo "STOP: Prism Launcher not found."
  if [ "$(ask "Primordia needs Prism Launcher, which isn't installed yet.

Install it, open it once and sign in with your Minecraft account, then open Play Primordia again." "Cancel" "Get Prism Launcher")" = "Get Prism Launcher" ]; then
    open "https://prismlauncher.org/download/mac/"
  fi
  exit 1
fi
echo "Prism: $APP"
if [ ! -d "$PRISM_DATA" ]; then
  open "$APP"
  fail "Prism Launcher is opening now. Sign in with your Minecraft account there, close it, then open Play Primordia again."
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

FIRST_TIME=""
if [ -z "$INST" ]; then
  INST="Primordia"; FIRST_TIME=1
  echo "Making instance $INST (Minecraft $MC_VERSION, NeoForge $NEOFORGE_VERSION)."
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
elif ! grep -q '"net.neoforged"' "$INSTANCES/$INST/mmc-pack.json" 2>/dev/null; then
  fail "Your \"Primordia\" instance in Prism doesn't have NeoForge yet.

In Prism, right-click it, choose Edit, then Version, then \"Install NeoForge\" ($MC_VERSION). Then open Play Primordia again."
fi
echo "Instance: $INST"

# 4. Swap old Primordia jars for the new one.
BASE="$INSTANCES/$INST"
if [ -d "$BASE/minecraft" ]; then GAME="$BASE/minecraft"
elif [ -d "$BASE/.minecraft" ]; then GAME="$BASE/.minecraft"
else GAME="$BASE/minecraft"; fi
MODS="$GAME/mods"
mkdir -p "$MODS"
if [ ! -e "$MODS/$(basename "$JAR")" ]; then
  for old in "$MODS"/primordia-*.jar; do
    [ -e "$old" ] || continue
    echo "Removing old version: $(basename "$old")"
    rm -f "$old"
  done
  cp "$JAR" "$MODS/" || fail "I couldn't copy the mod into Prism's Primordia folder."
  echo "Installed $(basename "$JAR")"
else
  echo "$(basename "$JAR") is already installed."
fi

# 5. Launch. Running Prism's own program with --launch also works when Prism is
#    already open: it hands the launch to the open window and quits.
BIN=""
for b in "$APP"/Contents/MacOS/*; do [ -x "$b" ] && [ -f "$b" ] && { BIN="$b"; break; }; done
[ -z "$BIN" ] && fail "Prism Launcher is installed, but I couldn't start it. Open Prism yourself and play the \"Primordia\" instance."
echo "Starting $BIN --launch $INST"
PRISM_LOG="$LOGDIR/Play Primordia - Prism.log"
nohup "$BIN" --launch "$INST" >"$PRISM_LOG" 2>&1 &
PID=$!

DLG=""
if [ -n "$FIRST_TIME" ]; then
  say_briefly "Setting up Primordia for the first time. Prism is downloading Minecraft and NeoForge, which takes a few minutes. The game opens by itself when it's ready." 20 &
  DLG=$!
elif [ -n "$NEWS" ]; then
  say_briefly "Updated to $(basename "$JAR" .jar).

What's new:
$NEWS" 20 &
  DLG=$!
fi

# Leave the info box up until it closes, but never wait for Prism itself.
finish() { [ -n "$DLG" ] && wait "$DLG"; exit 0; }
sleep 5
if kill -0 "$PID" 2>/dev/null; then echo "Prism is running."; finish; fi
wait "$PID"; CODE=$?
if [ "$CODE" -eq 0 ]; then echo "Handed to the open Prism window."; finish; fi
echo "Prism exited with $CODE:"; tail -n 15 "$PRISM_LOG"
fail "Prism Launcher didn't start the game (error $CODE).

Primordia is installed, so you can open Prism and play the \"Primordia\" instance yourself."
