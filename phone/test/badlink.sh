#!/bin/zsh
# The picture on a bad connection, without a game: a busy test picture goes through badlink.mjs to a stand-in phone. Needs `build.sh --blind` first.
# Prints one line a second: how old the picture is on the phone (ms), pictures a second, its height, kbit/s, and the sign.
# Run: badlink.sh [auto|sharp|balanced] [scenario ...]   scenarios: slow stall lossy far relay
cd "${0:A:h}"; C=${1:-sharp}; [[ $# -gt 0 ]] && shift; ALL=("$@"); [[ $# == 0 ]] && ALL=(slow stall lossy far)
playing() { [[ "$(grep -E 'phone connected|session ended|start \(' ~/Library/Logs/"Primordia Link.log" 2>/dev/null | tail -1)" == *connected* ]]; }
playing && { echo "Somebody is playing. Try again later."; exit 1; }
T=$(mktemp -d); L=http://127.0.0.1:8799
PRIMORDIA_BUSY=1 "${APP:-../mac/.build/Primordia Link Blind.app}/Contents/MacOS/PrimordiaLinkBlind" --dev --synthetic > $T/app.log 2>&1 & app=$!
node badlink.mjs 8799 http://127.0.0.1:8788 > $T/link.log 2>&1 & link=$!; sleep 6
mkfifo $T/in; sleep 1000 > $T/in & hold=$!
HEADLESS=1 W=814 H=430 DPR=3 INTERACTIVE=1 node --experimental-websocket check.mjs $L/ 4 < $T/in > $T/out 2>&1 & phone=$!
trap "echo quit > $T/in; sleep 3; kill $hold $link $app 2>/dev/null; wait $app 2>/dev/null" EXIT INT
for i in {1..40}; do grep -q ready $T/out && break; sleep 1; done
grep -q ready $T/out || { echo "the stand-in phone did not start"; cat $T/out; exit 1; }
set_() { curl -s "$L/link?$1" > /dev/null; }
say() { print -r -- "js $1" > $T/in; }
say "choice='$C'; sendPicture(); 0"
watch() { # seconds, name
  for i in {1..$1}; do
    playing && { echo "Somebody began to play, so this stops."; exit 1; }
    say "(() => { const s = link.stats, w = \$('weak'); return ['$2 $i'.padEnd(12), 'age', trueDelay.length ? (trueDelay[trueDelay.length - 1] + 0x800000) % 0x1000000 - 0x800000 : '-', 'fps', s.fps, 'lines', s.height, 'kbps', s.kbps, 'rtt', Math.round(rtt), 'path', s.path, 'buf', s.jitterMs, 'show', s.showMs, 'drop', s.dropped, s.picture, w && !w.hidden ? 'WEAK' : '', \$('wait').hidden ? '' : \$('wtitle').textContent].join(' '); })()"
    sleep 1
  done; tail -n $1 $T/out; }
FREE='down=0&up=0&delay=5&jitter=3&loss=0&cut=0&keep=0&hold=2000&spike=0'
set_ $FREE; echo "== good"; watch 12 good | tail -3
for s in $ALL; do
  echo "== $s"
  case $s in
    slow) set_ 'down=1500&up=800&delay=30&jitter=10'; watch 25 slow; set_ $FREE; echo "-- good again"; watch 50 back;;
    stall) set_ 'cut=1&keep=1'; watch 4 cut; set_ 'cut=0&down=8000'; echo "-- good again"; watch 10 back; set_ $FREE;;
    lossy) set_ 'loss=4&delay=20&jitter=15'; watch 20 lossy; set_ $FREE; echo "-- good again"; watch 10 back;;
    relay) set_ 'delay=125&jitter=35&spike=400'; watch ${LONG:-60} relay; set_ $FREE;; # as measured to Australia
    far) set_ 'delay=150&jitter=20'; watch 20 far; set_ $FREE; echo "-- good again"; watch 8 back;;
  esac
done
grep -E 'strained|picture:|behind|encoder|ended' $T/app.log ~/Library/Logs/"Primordia Link Dev.log" | tail -${TAIL:-0}
