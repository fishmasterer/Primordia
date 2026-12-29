#!/bin/zsh
# Fetches and builds the two libraries the app links to, inside this folder only (nothing is installed on the Mac):
#   Mbed TLS (encryption) and libdatachannel (WebRTC). Needs git and cmake. Safe to run again.
set -e
cd "${0:A:h}"; mkdir -p .deps; cd .deps
MBED=v3.6.6; LDC=v0.24.7; OUT="$PWD/out"
[[ -f "$OUT/.done-$MBED-$LDC" ]] && { echo "deps ready"; exit 0; }
[[ -d mbedtls ]] || git clone -q --depth 1 --recurse-submodules --shallow-submodules -b $MBED https://github.com/Mbed-TLS/mbedtls.git
[[ -d libdatachannel ]] || git clone -q --depth 1 --recurse-submodules --shallow-submodules -b $LDC https://github.com/paullouisageneau/libdatachannel.git
python3 mbedtls/scripts/config.py -f mbedtls/include/mbedtls/mbedtls_config.h set MBEDTLS_SSL_DTLS_SRTP
C=(-DCMAKE_BUILD_TYPE=Release -DCMAKE_OSX_ARCHITECTURES=arm64 -DCMAKE_OSX_DEPLOYMENT_TARGET=14.0 -DCMAKE_INSTALL_PREFIX="$OUT" -DBUILD_SHARED_LIBS=OFF -DCMAKE_POLICY_VERSION_MINIMUM=3.5)
cmake -S mbedtls -B mbedtls/b $C -DENABLE_TESTING=OFF -DENABLE_PROGRAMS=OFF >/dev/null
cmake --build mbedtls/b -j8 --target install >/dev/null
cmake -S libdatachannel -B libdatachannel/b $C -DUSE_MBEDTLS=ON -DNO_EXAMPLES=ON -DNO_TESTS=ON -DNO_WEBSOCKET=ON \
  -DCMAKE_PREFIX_PATH="$OUT" -DMbedTLS_ROOT="$OUT" -DCMAKE_IGNORE_PREFIX_PATH="/usr/local;/opt/homebrew" >/dev/null
cmake --build libdatachannel/b -j8 >/dev/null
mkdir -p "$OUT/lib" "$OUT/include"
find libdatachannel/b -name '*.a' -exec cp {} "$OUT/lib/" \;
cp -R libdatachannel/include/rtc "$OUT/include/"
touch "$OUT/.done-$MBED-$LDC"; echo "deps built"
