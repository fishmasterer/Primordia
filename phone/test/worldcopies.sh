#!/bin/bash
# shared-world.sh live-backup against a stand-in server: no Java, no game. phone/test/worldcopies.sh
W="$(cd "$(dirname "$0")/../.." && pwd)/tools/shared-world/shared-world.sh"; T="$(mktemp -d)"; bad=0
export PRIMORDIA_SHARED_DIR="$T/d" PRIMORDIA_JAVA="$(dirname "$W")/../../phone/test/worldcopies/fake-server.sh" PRIMORDIA_SHARED_PORT=47799 PRIMORDIA_SHARED_KEEP=3
D="$T/d"; B="$D/backups"; mkdir -p "$D"/server/{mods,logs,world/{playerdata,data,region}}; cd "$T" || exit 1
touch "$D/server/installed-21.1.268" "$D/server/mods/primordia-0.jar"; echo eula=true > "$D/server/eula.txt"
for x in level.dat playerdata/a.dat data/b.dat; do echo hi | gzip > "$D/server/world/$x"; done
ok() { if eval "$2"; then echo "ok   $1"; else echo "FAIL $1"; bad=1; fi; }
run() { out="$(bash "$W" "$@" 2>&1)"; code=$?; }
tidy() { [ -z "$(ls -d "$B"/copying.* "$D"/lock 2>/dev/null)" ]; }
run start; ok "starts" '[ $code = 0 ]'
run live-backup; ok "copies while it runs" '[ $code = 0 ] && [ -f "$B/$out" ]'; sleep 1.5
ok "the server was told to save, hold still and go on" '[ "$(tr "\n" "," < "$D/server/got")" = "got save-off,got save-all flush,got save-on," ]'
ok "nothing left lying about" tidy
mkdir x; tar -xzf "$B/$out" -C x; ok "all of the world is in it, as saved just now" '[ -f x/world/flushed ] && diff -r x/world/data "$D/server/world/data" && diff -r x/world/playerdata "$D/server/world/playerdata"'
for i in 1 2 3; do sleep 1.1; run live-backup; done
ok "keeps the newest three, and the one from the start" '[ $(ls "$B"/played-* | wc -l) = 3 ] && [ $(ls "$B"/world-* | wc -l) = 1 ]'
echo junk > "$D/server/world/data/b.dat"; before="$(ls "$B")"; run live-backup; sleep 1.5
ok "a broken copy is not kept, and the server goes on" '[ $code = 1 ] && [ "$before" = "$(ls "$B")" ] && [ "$(tail -1 "$D/server/got")" = "got save-on" ] && tidy'
echo hi | gzip > "$D/server/world/data/b.dat"
bash "$W" live-backup >/dev/null 2>&1 & sleep 0.6; kill -TERM $!; wait $!; sleep 1.5
ok "cut short: the server goes on, nothing left" '[ "$(tail -1 "$D/server/got")" = "got save-on" ] && tidy'
run stop; ok "stops" '[ $code = 0 ]'; run live-backup; ok "says no when it isn't running" '[ $code = 4 ]'
export MUTE=1; run start; rm -f "$D"/console*; sleep 1; run live-backup
ok "a server that can't be asked is copied all the same, and it says so" '[ $code = 0 ] && echo "$out" | grep -q "last saved" && tidy'
name="$(ls -t "$B" | grep '^played-' | head -1)"; run stop; run restore "$name"; ok "and can be put back" '[ $code = 0 ] && [ -f "$D/server/world/level.dat" ]'
rm -rf "$T"; [ $bad = 0 ] && echo "all ok"; exit $bad
