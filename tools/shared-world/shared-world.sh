#!/bin/bash
# The world several phones share: a Primordia server on this computer that nothing outside it can reach.
# See docs/shared-world.md. Works with the bash 3.2 that macOS has.
#
#   shared-world.sh setup --mod <primordia.jar> --accept-eula   once: gets the server (about 180 MB)
#   shared-world.sh start [--mod <primordia.jar>]               backs the world up, starts it, waits until it can be joined
#   shared-world.sh stop                                        saves and stops it
#   shared-world.sh status                                      one line of JSON
#   shared-world.sh backup | backups | restore <name>           only while it is stopped
#   shared-world.sh live-backup                                 the same while it runs and people play
#   shared-world.sh limit-test --mod <jar> [players]            another, throwaway world for the limit test
#   shared-world.sh limit-test-stop
#
# Exit codes: 0 fine, 1 failed (why is on stderr), 2 wrong use, 3 not set up, 4 must be stopped first.
set -u

NEOFORGE=21.1.268
INSTALLER_SHA256=6e9da1f350ab34b303ebdec2d446389bd176632d84b61f7ba52eb5a80086c8ff
DIR="${PRIMORDIA_SHARED_DIR:-${HOME:?}/primordia-phone/shared-world}"
PORT="${PRIMORDIA_SHARED_PORT:-47700}"
MEMORY="${PRIMORDIA_SHARED_MEMORY:-4G}"
IDLE="${PRIMORDIA_SHARED_IDLE:-300}"     # seconds with nobody in before it stops by itself; 0 never
VIEW="${PRIMORDIA_SHARED_VIEW:-8}"         # chunks of land each player sees; the Mac's graphics chip is what runs out first
SIMULATION="${PRIMORDIA_SHARED_SIMULATION:-6}" # chunks round each player in which creatures live
KEEP="${PRIMORDIA_SHARED_KEEP:-12}"      # backups from starts, and as many again made while people played
PATIENCE="${PRIMORDIA_SHARED_PATIENCE:-600}" # seconds a start may take; a new world takes longest

say() { echo "$*" >&2; }
fail() { say "$1"; exit "${2:-1}"; }

places() { SERVER="${DIR:?}/server"; BACKUPS="${DIR:?}/backups"; STATUS="${DIR:?}/status.json"; CONSOLE="${DIR:?}/console"; PIDFILE="${DIR:?}/pid"; LOCK="${DIR:?}/lock"; }
case "$DIR" in /*/*) ;; *) fail "PRIMORDIA_SHARED_DIR must be a whole path, not at the top of the disk." 2;; esac
places

find_java() {
  local j
  for j in "${PRIMORDIA_JAVA:-}" \
           "$HOME/Library/Application Support/PrismLauncher/java/java-runtime-delta/jre.bundle/Contents/Home/bin/java" \
           "$HOME/Library/Application Support/PrismLauncher/java/java-runtime-delta/bin/java" \
           "$(command -v java 2>/dev/null)"; do
    [ -n "$j" ] && [ -x "$j" ] && "$j" -version 2>&1 | grep -q 'version "21' && { echo "$j"; return 0; }
  done
  return 1
}

# The server's process, if it runs. A number left from before a restart of the computer may be somebody else's by now, so its command is looked at.
running() {
  local pid
  pid="$(cat "$PIDFILE" 2>/dev/null)"
  case "$pid" in ''|*[!0-9]*) return 1;; esac
  case "$(ps -ww -p "$pid" -o command= 2>/dev/null)" in *"-Dprimordia.shared=$STATUS"*) echo "$pid"; return 0;; esac
  return 1
}

# One start, stop or restore at a time.
lock() {
  mkdir -p "$DIR"
  local i=0 who
  while ! mkdir "$LOCK" 2>/dev/null; do
    who="$(cat "$LOCK/pid" 2>/dev/null)"
    if [ -n "$who" ] && ! kill -0 "$who" 2>/dev/null; then unlock; continue; fi
    i=$((i + 1)); [ $i -gt "$PATIENCE" ] && fail "Another start or stop of the shared world is still going on."
    sleep 1
  done
  echo $$ > "$LOCK/pid"
  trap unlock EXIT
}
unlock() { rm -f "${LOCK:?}/pid"; rmdir "${LOCK:?}" 2>/dev/null; }

put_mod() {
  [ -z "$1" ] && return 0
  [ -f "$1" ] || fail "There is no mod at $1"
  mkdir -p "$SERVER/mods"
  local to="$SERVER/mods/$(basename "$1")" old
  if ! cmp -s "$1" "$to"; then
    cp "$1" "$SERVER/mods/new.part" || fail "Couldn't copy the mod."
    for old in "${SERVER:?}"/mods/primordia-*.jar; do rm -f "${old:?}"; done
    mv "$SERVER/mods/new.part" "$to"
  fi
}

# What must hold for the world to be out of everybody else's reach, and what is set above, is written again before each start; the rest only once.
properties() {
  local f="$SERVER/server.properties"
  [ -f "$f" ] || cat > "$f" <<P
motd=Primordia
difficulty=normal
max-players=8
spawn-protection=0
allow-flight=true
max-tick-time=180000
network-compression-threshold=-1
sync-chunk-writes=false
P
  grep -vE '^(server-ip|server-port|online-mode|enforce-secure-profile|enable-rcon|enable-query|level-name|view-distance|simulation-distance)=' "$f" > "$f.part"
  cat >> "$f.part" <<P
server-ip=127.0.0.1
server-port=$PORT
online-mode=false
enforce-secure-profile=false
enable-rcon=false
enable-query=false
level-name=world
view-distance=$VIEW
simulation-distance=$SIMULATION
P
  mv "$f.part" "$f"
}

# Whether nothing but this computer can reach the port. Without lsof there is no telling, and server-ip has to do.
only_here() {
  command -v lsof >/dev/null 2>&1 || return 0
  ! lsof -nP -a -p "$1" -iTCP -sTCP:LISTEN 2>/dev/null | awk 'NR > 1 { print $9 }' | grep -qvE '^(127\.0\.0\.1|\[::1\]|\[::ffff:127\.0\.0\.1\]):'
}

backup() {
  [ -f "$SERVER/world/level.dat" ] || return 0
  mkdir -p "$BACKUPS"
  local newest name old
  newest="$(ls -t "$BACKUPS"/world-*.tar.gz 2>/dev/null | head -n 1)"
  [ -n "$newest" ] && [ "$newest" -nt "$SERVER/world/level.dat" ] && return 0 # nobody has played since
  name="world-$(date +%Y-%m-%d-%H%M%S)$1.tar.gz"
  if ! { tar -czf "$BACKUPS/new.part" -C "$SERVER" world && mv "$BACKUPS/new.part" "$BACKUPS/$name"; }; then
    rm -f "${BACKUPS:?}/new.part"
    return 1
  fi
  ls -t "$BACKUPS"/world-*.tar.gz | tail -n +$((KEEP + 1)) | while IFS= read -r old; do rm -f "${old:?}"; done
  echo "$name"
}

# A line for the server's console. Without a pipe, or with nobody at its other end (a server from before this), nothing is said.
tell() { [ -p "$CONSOLE" ] && [ -e "$DIR/console-$1" ] && echo "$2" 1<>"$CONSOLE"; }
# Waits up to $2 seconds for a server's line like $1 in what the log has got since byte $3.
heard() {
  local i=0
  while [ $i -lt $(($2 * 5)) ]; do
    tail -c "+$(($3 + 1))" "$SERVER/logs/latest.log" 2>/dev/null | grep -q "$1" && return 0
    sleep 0.2; i=$((i + 1))
  done
  return 1
}
size_of() { wc -c < "$1" 2>/dev/null | tr -d ' ' || echo 0; }
# Every file of the world with its time and size: the same twice means nothing was written in between.
as_it_is() {
  case "$(uname)" in Darwin) set -- -f '%Fm %z %N';; *) set -- -c '%.9Y %s %n';; esac
  (cd "$SERVER/world" && find . -type f ! -name session.lock -exec stat "$@" {} + 2>/dev/null) | sort
}

# The world as it is, while the server runs. The server is asked to write everything down and then nothing until it is copied. Copying makes clones,
# so that takes a moment and not the time to pack. A server that can't be asked is copied between two of its own writes, as its last save left it.
live_backup() {
  local pid name before from asked="" i old
  still="" # not local: what tidies up at the end needs it
  lock
  pid="$(running)" || fail "The shared world isn't running: use backup." 4
  grep -q '"state":"ready"' "$STATUS" 2>/dev/null || fail "The shared world isn't ready." 4
  mkdir -p "$BACKUPS"
  for old in "${BACKUPS:?}"/copying.*; do [ -d "$old" ] && rm -rf "${old:?}"; done # left by a copy that was cut short
  still="$(mktemp -d "$BACKUPS/copying.XXXXXX")" || fail "No room for a copy."
  # Whatever happens, the server writes again and nothing is left lying about.
  trap 'tell "$pid" save-on; rm -rf "${still:?}"; unlock' EXIT; trap 'exit 1' INT TERM HUP
  from="$(size_of "$SERVER/logs/latest.log")"
  if tell "$pid" save-off && tell "$pid" "save-all flush" && heard ': Saved the game' 60 "$from"; then asked=yes; fi
  for i in 1 2 3 4 5 6 7 8 9 10; do
    before="$(as_it_is)"
    rm -rf "${still:?}/world"
    cp -Rpc "$SERVER/world" "$still/world" 2>/dev/null || { rm -rf "${still:?}/world"; cp -Rp "$SERVER/world" "$still/world"; }
    [ -f "$still/world/level.dat" ] && [ "$before" = "$(as_it_is)" ] && break
    [ "$i" = 10 ] && fail "The world kept changing while it was copied."
    sleep 3
  done
  tell "$pid" save-on
  trap 'rm -rf "${still:?}"; unlock' EXIT
  for old in "$still"/world/level.dat "$still"/world/playerdata/*.dat "$still"/world/data/*.dat; do
    [ -f "$old" ] && { gzip -t < "$old" 2>/dev/null || fail "The copy has a broken file, so it wasn't kept: ${old#"$still"/}"; }
  done
  name="played-$(date +%Y-%m-%d-%H%M%S).tar.gz"
  nice -n 15 tar -czf "$still/new.part" -C "$still" world && tar -tzf "$still/new.part" >/dev/null && mv "$still/new.part" "$BACKUPS/$name" || fail "The copy couldn't be packed. Is the disk full?"
  ls -t "$BACKUPS"/played-*.tar.gz | tail -n +$((KEEP + 1)) | while IFS= read -r old; do rm -f "${old:?}"; done
  [ -n "$asked" ] || say "The server couldn't be asked to hold still, so this is the world as it last saved it."
  echo "$name"
}

setup() {
  local mod="" eula="" java jar
  while [ $# -gt 0 ]; do case "$1" in
    --mod) mod="${2:-}"; [ -n "$mod" ] || fail "Which mod?" 2; shift 2;;
    --accept-eula) eula=yes; shift;;
    *) fail "Not known: $1" 2;;
  esac; done
  [ -n "$eula" ] || [ -f "$SERVER/eula.txt" ] || fail "The owner has to accept https://aka.ms/MinecraftEULA first: --accept-eula" 2
  java="$(find_java)" || fail "Java 21 isn't here. Prism Launcher can get it, or set PRIMORDIA_JAVA."
  lock
  running >/dev/null && fail "Stop the shared world first." 4
  mkdir -p "$SERVER"
  if [ ! -f "$SERVER/installed-$NEOFORGE" ]; then
    jar="$DIR/neoforge-installer.jar"
    curl -fsSL --retry 3 -o "$jar" "https://maven.neoforged.net/releases/net/neoforged/neoforge/$NEOFORGE/neoforge-$NEOFORGE-installer.jar" || fail "Couldn't download the server."
    [ "$(shasum -a 256 "$jar" | cut -d' ' -f1)" = "$INSTALLER_SHA256" ] || fail "The download isn't what it should be: $jar"
    (cd "$DIR" && "$java" -jar "$jar" --installServer "$SERVER") > "$DIR/setup.log" 2>&1 || fail "The server couldn't be set up: see $DIR/setup.log"
    touch "$SERVER/installed-$NEOFORGE"
    rm -f "${DIR:?}/neoforge-installer.jar"
  fi
  [ -n "$eula" ] && echo "eula=true" > "$SERVER/eula.txt"
  put_mod "$mod"
  properties
  say "The shared world is set up in $DIR"
}

start() {
  local mod="" java pid state i=0
  while [ $# -gt 0 ]; do case "$1" in
    --mod) mod="${2:-}"; [ -n "$mod" ] || fail "Which mod?" 2; shift 2;;
    *) fail "Not known: $1" 2;;
  esac; done
  [ -f "$SERVER/installed-$NEOFORGE" ] && [ -f "$SERVER/eula.txt" ] || fail "Not set up yet: shared-world.sh setup" 3
  java="$(find_java)" || fail "Java 21 isn't here. Prism Launcher can get it, or set PRIMORDIA_JAVA."
  lock
  if pid="$(running)"; then
    state="$(cat "$STATUS" 2>/dev/null)"
    case "$state" in
      *'"state":"ready"'*) echo "$state"; return 0;;
      *'"state":"stop'*) wait_gone "$pid" 120 || fail "The shared world is still stopping.";; # it had begun to stop by itself
      *) fail "The shared world runs but isn't ready: see $SERVER/logs/latest.log";;
    esac
  fi
  put_mod "$mod"
  ls "$SERVER/mods"/primordia-*.jar >/dev/null 2>&1 || fail "There is no Primordia in the server: start --mod <primordia.jar>" 3
  properties
  backup "" >/dev/null || fail "The world couldn't be backed up, so it wasn't started. Is the disk full?"
  rm -f "${STATUS:?}"
  cd "$SERVER" || exit 1
  # shellcheck disable=SC2086
  # Its console is a pipe that is held open at both ends: with nobody writing it would count as closed.
  rm -f "${DIR:?}"/console "${DIR:?}"/console-*
  mkfifo "$CONSOLE" || fail "The server's console couldn't be made."
  nohup "$java" -Xms1G "-Xmx$MEMORY" "-Dprimordia.shared=$STATUS" "-Dprimordia.shared.idle=$IDLE" ${EXTRA:-} \
    "@libraries/net/neoforged/neoforge/$NEOFORGE/unix_args.txt" nogui > "$DIR/server.log" 2>&1 0<> "$CONSOLE" &
  pid=$!
  touch "$DIR/console-$pid"
  echo "$pid" > "$PIDFILE"
  while [ $i -lt "$PATIENCE" ]; do
    if grep -q '"state":"ready"' "$STATUS" 2>/dev/null; then
      only_here "$pid" || { kill "$pid"; fail "The shared world could be reached from outside this computer, so it was stopped."; }
      cat "$STATUS"; return 0
    fi
    kill -0 "$pid" 2>/dev/null || fail "The shared world didn't start: see $SERVER/logs/latest.log and $DIR/server.log"
    sleep 1; i=$((i + 1))
  done
  kill "$pid"
  fail "The shared world took longer than $PATIENCE seconds to start, so it was stopped."
}

wait_gone() {
  local i=0
  while kill -0 "$1" 2>/dev/null; do
    [ $i -ge "$2" ] && return 1
    sleep 1; i=$((i + 1))
  done
}

stop() {
  local pid
  lock
  if pid="$(running)"; then
    kill "$pid" # asks: the server saves everything before it ends
    wait_gone "$pid" 120 || fail "The shared world is still saving after two minutes. It was left alone: see $SERVER/logs/latest.log"
  fi
  rm -f "${PIDFILE:?}"
  say "The shared world is stopped."
}

status() {
  if [ ! -f "$SERVER/installed-$NEOFORGE" ]; then echo '{"state":"not_set_up"}'
  elif ! running >/dev/null; then echo '{"state":"stopped"}'
  elif [ -s "$STATUS" ]; then cat "$STATUS"
  else echo '{"state":"starting"}'
  fi
}

restore() {
  local name="${1:-}" fresh
  case "$name" in ''|*/*) fail "Which one? shared-world.sh backups lists them." 2;; esac
  [ -f "$BACKUPS/$name" ] || fail "There is no backup called $name" 2
  lock
  running >/dev/null && fail "Stop the shared world first." 4
  fresh="$(mktemp -d "$DIR/restoring.XXXXXX")" || fail "No room to restore. Nothing was changed."
  tar -xzf "$BACKUPS/$name" -C "$fresh" && [ -f "$fresh/world/level.dat" ] || { rm -rf "${fresh:?}/world"; rmdir "$fresh"; fail "That backup can't be read. Nothing was changed."; }
  backup "-before-restore" >/dev/null || { rm -rf "${fresh:?}/world"; rmdir "$fresh"; fail "The world as it is couldn't be backed up. Nothing was changed."; }
  [ -d "$SERVER/world" ] && mv "$SERVER/world" "$fresh/old"
  mv "$fresh/world" "$SERVER/world" || { mv "$fresh/old" "$SERVER/world"; fail "The backup couldn't be put in place. Nothing was changed."; }
  rm -rf "${fresh:?}/old"; rmdir "$fresh"
  touch "$SERVER/world/level.dat"
  say "The shared world is as it was in $name"
}

# A server of its own beside the real one, on a new world each time, that runs PartyBench and stops.
limit_test() {
  local mod="" most=4 from="$SERVER"
  while [ $# -gt 0 ]; do case "$1" in
    --mod) mod="${2:-}"; [ -n "$mod" ] || fail "Which mod?" 2; shift 2;;
    [1-8]) most="$1"; shift;;
    *) fail "Not known: $1" 2;;
  esac; done
  [ -n "$mod" ] || fail "Which mod? --mod <primordia.jar>" 2
  [ -f "$from/installed-$NEOFORGE" ] && [ -f "$from/eula.txt" ] || fail "Not set up yet: shared-world.sh setup" 3
  DIR="${DIR:?}/limit-test"; places
  running >/dev/null && fail "The limit test is running already." 4
  mkdir -p "$SERVER"
  rm -rf "${SERVER:?}/world"
  rm -f "${SERVER:?}/party-bench.jsonl"
  [ -d "$SERVER/libraries" ] || cp -R "$from/libraries" "$from/eula.txt" "$from/installed-$NEOFORGE" "$SERVER/" || fail "Couldn't copy the server."
  cat > "$SERVER/server.properties" <<P
level-seed=${SEED:-20261228}
motd=Limit test
max-players=8
allow-flight=true
max-tick-time=-1
network-compression-threshold=-1
sync-chunk-writes=false
P
  IDLE=0
  EXTRA="-Dprimordia.partyBench=$most ${STAND_INS:+-Dprimordia.partyBench.standIns=true}"
  start --mod "$mod"
  say "What it does and finds: $SERVER/party-bench.jsonl"
}

what="${1:-}"; [ $# -gt 0 ] && shift
case "$what" in
  setup) setup "$@";;
  start) start "$@";;
  stop) stop;;
  status) status;;
  backup) lock; running >/dev/null && fail "Stop the shared world first." 4; backup "";;
  live-backup) live_backup;;
  backups) ls -t "$BACKUPS" 2>/dev/null | grep '\.tar\.gz$' || true;;
  restore) restore "$@";;
  limit-test) limit_test "$@";;
  limit-test-stop) DIR="${DIR:?}/limit-test"; places; stop;;
  *) sed -n '2,16p' "$0" | sed 's/^# \{0,1\}//'; exit 2;;
esac
