#!/bin/zsh
# Builds "Primordia Link.app" into .build/. Needs only the Xcode command line tools and cmake.
set -e
cd "${0:A:h}"; ./deps.sh
D="$PWD/.deps/out"; APP=".build/Primordia Link.app"; C="$APP/Contents"
rm -rf "$APP"; mkdir -p "$C/MacOS" "$C/Resources"
xcrun swiftc -swift-version 5 -O -target arm64-apple-macosx14.0 Sources/*.swift -o "$C/MacOS/PrimordiaLink" \
  -I Sources/CRTC -Xcc -I"$D/include" -Xcc -DRTC_STATIC -L"$D/lib" -ldatachannel -ljuice -lusrsctp -lsrtp2 -lmbedtls -lmbedx509 -lmbedcrypto -leverest -lp256m -lc++
cp Info.plist "$C/"; cp -R ../web "$C/Resources/web"
codesign -s - --force "$APP" 2>/dev/null
echo "built: $PWD/$APP"
