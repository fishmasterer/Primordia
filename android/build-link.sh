#!/bin/sh
# Builds the Go half (link/) into app/libs/link.aar. Needs Go, a JDK, ANDROID_HOME and ANDROID_NDK_HOME.
set -e
cd "$(dirname "$0")/link"
tools="$PWD/../.tools"
mkdir -p "$tools" ../app/libs
GOBIN="$tools" go install golang.org/x/mobile/cmd/gomobile golang.org/x/mobile/cmd/gobind
# checklinkname: github.com/wlynxg/anet, which Android needs to list its interfaces, reaches into Go's net package.
PATH="$tools:$PATH" gomobile bind -target "${ABIS:-android/arm64,android/arm,android/amd64}" -androidapi 26 -javapkg dev.primordia \
  -trimpath -ldflags "-s -w -checklinkname=0" -o ../app/libs/link.aar .
