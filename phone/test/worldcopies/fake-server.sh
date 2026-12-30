#!/bin/bash
# Stands in for the server: writes to the world all the time unless told save-off, and says what the real one says.
[ "$1" = -version ] && { echo 'openjdk version "21.0.7"' >&2; exit 0; }
for a in "$@"; do case "$a" in -Dprimordia.shared=*) S="${a#*=}";; esac; done
echo '{"state":"ready","players":["a"]}' > "$S"; on=1; trap 'exit 0' TERM; : > logs/latest.log
while :; do
  if [ -z "$MUTE" ] && IFS= read -r -t 1 l; then echo "got $l" >> got
    case "$l" in save-off) on=; echo '[x]: Automatic saving is now disabled' >> logs/latest.log;; save-on) on=1;; "save-all flush") date > world/flushed; sleep 1; echo '[x]: Saved the game' >> logs/latest.log;; esac
  else [ -n "$MUTE" ] && sleep 1; [ -n "$on" ] && { date +%s > world/region/r.0.0.mca; [ -n "$BUSY" ] && for i in $(seq 40); do echo $i >> world/region/busy; sleep 0.05; done; }; fi
done
