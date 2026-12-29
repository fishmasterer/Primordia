#!/bin/zsh
# Checks that the screen goes dark on connect and comes back on disconnect, quit and crash. Usage: dark.sh <address>
cd "${0:A:h}"; APP="../mac/.build/Primordia Link.app"; L=~/Library/Logs/"Primordia Link.log"; T=$(mktemp -d)
cat > $T/b.swift <<'S'
import CoreGraphics
import Foundation
var b: Float = -1; let h = dlopen("/System/Library/PrivateFrameworks/DisplayServices.framework/DisplayServices", RTLD_NOW)
_ = unsafeBitCast(dlsym(h, "DisplayServicesGetBrightness")!, to: (@convention(c) (CGDirectDisplayID, UnsafeMutablePointer<Float>) -> Int32).self)(CGMainDisplayID(), &b); print(b)
S
xcrun swiftc $T/b.swift -o $T/b
phone() { local n=$(grep -c 'phone connected' $L); ( node --experimental-websocket check.mjs $1 8 > $T/c.log 2>&1 & ); for i in {1..60}; do [[ $(grep -c 'phone connected' $L) -gt $n ]] && break; sleep 0.5; done; sleep 2; }
awake() { pmset -g assertions | grep -c 'PreventUserIdleDisplaySleep named: "Primordia Link'; }
show() { echo "$1: brightness $($T/b), holding display awake: $(awake)"; }
pkill -x PrimordiaLink; sleep 2; open -n "$APP" --args --synthetic; sleep 4; show "before"
phone $1; show "phone connected"; lsof -nP -a -c PrimordiaLink -iUDP | awk 'NR>1{print "  media socket:", $9}'; sleep 11; show "phone left"
phone $1; show "connected again"; pkill -TERM -x PrimordiaLink; sleep 2; show "after quit"; sleep 11
open -n "$APP" --args --synthetic; sleep 4
phone $1; show "connected again"; kill -9 $(pgrep -x PrimordiaLink | head -1); sleep 2; show "after a crash"; pgrep -fl 'tailscale serve' || echo "  publisher gone"; sleep 11
rm -rf $T
