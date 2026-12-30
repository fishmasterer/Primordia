#!/bin/zsh
# Builds, signs and installs ~/Applications/Primordia Link.app. With --unsigned, only builds it in .build/. Needs only the Xcode command line tools and cmake.
set -e
cd "${0:A:h}"; ./deps.sh
D="$PWD/.deps/out"; EXE=PrimordiaLink; APP=".build/Primordia Link.app"
# --dev: a signed test copy to run next to the installed app (start it with --args --dev).
[[ "$1" == --dev ]] && { EXE=PrimordiaLinkDev; APP=".build/Primordia Link Dev.app"; }
# --blind: an unsigned test copy, for real games without their picture (PRIMORDIA_BLIND=1, started with --args --dev).
[[ "$1" == --blind ]] && { EXE=PrimordiaLinkBlind; APP=".build/Primordia Link Blind.app"; }
C="$APP/Contents"
rm -rf "$APP"; mkdir -p "$C/MacOS" "$C/Resources"
xcrun swiftc -swift-version 5 -O -target arm64-apple-macosx14.0 Sources/*.swift -o "$C/MacOS/$EXE" \
  -I Sources/CRTC -Xcc -I"$D/include" -Xcc -DRTC_STATIC -L"$D/lib" -ldatachannel -ljuice -lusrsctp -lsrtp2 -lmbedtls -lmbedx509 -lmbedcrypto -leverest -lp256m -lc++
xcrun clang -O2 -target arm64-apple-macosx14.0 launcher/java.c -o "$C/Resources/java-launcher"
sed "s/>PrimordiaLink</>$EXE</" Info.plist > "$C/Info.plist"; cp -R ../web "$C/Resources/web"; cp ../../tools/shared-world/shared-world.sh make-world.sh "$C/Resources/"; cp art/AppIcon.icns "$C/Resources/"
if [[ "$1" == --unsigned || "$1" == --blind ]]; then # for --synthetic runs, which need no permissions
  codesign -s - --force "$APP" 2>/dev/null; echo "built: $PWD/$APP"; exit 0
fi
[[ "$1" != --dev ]] && pgrep -xq PrimordiaLink && { echo "Quit Primordia Link first"; exit 1; }
./sign.sh "$APP"
[[ "$1" == --dev ]] && { echo "built: $PWD/$APP"; exit 0; }
# Always run from one place, signed the same way, so macOS keeps the permissions.
DEST="$HOME/Applications/Primordia Link.app"; mkdir -p "$HOME/Applications"
rm -rf "$DEST"; ditto "$APP" "$DEST"; codesign --verify --strict "$DEST"
echo "installed: $DEST"
