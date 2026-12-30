#!/bin/zsh
# Plays the mod by itself in plain Minecraft, or beside the mods given (trial.sh primordia.jar), and prints what worked. Opens a game window for about two minutes, so not while somebody plays from a phone.
cd "$(dirname "$0")"
playing() { [[ "$(grep -E 'phone connected|session ended|start \(' ~/Library/Logs/"Primordia Link.log" 2>/dev/null | tail -1)" == *connected* ]]; }
playing && { echo "Somebody is playing. Try again later."; exit 1; }
mkdir -p run/trial
rm -rf run/trial/mods; (( $# )) && { mkdir run/trial/mods; cp "$@" run/trial/mods/; }
[[ -f run/trial/options.txt ]] || print -l soundCategory_master:0.0 pauseOnLostFocus:false onboardAccessibility:false skipMultiplayerWarning:true tutorialStep:none autoJump:false renderDistance:4 simulationDistance:5 maxFps:60 > run/trial/options.txt
L=run/trial/logs/latest.log; rm -f $L
./gradlew --no-daemon -q runTrial > run/trial/gradle.txt 2>&1 & G=$!
for i in {1..900}; do
  sleep 1
  kill -0 $G 2>/dev/null || break
  if playing || (( i == 899 )); then echo "Stopped: somebody began to play, or it took too long."; for p in $(pgrep -f "$PWD/run/trial|$PWD/build/moddev/trial"); do kill $p; done; kill $G; break; fi
done
grep -aoE 'TRIAL .*' $L || tail -30 run/trial/gradle.txt
grep -aqE 'TRIAL BAD' $L && exit 1; grep -aq 'TRIAL over' $L
