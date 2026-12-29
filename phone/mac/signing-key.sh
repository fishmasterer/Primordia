#!/bin/zsh
# Run once per Mac. Makes a self-signed code signing key in a keychain of its own, so macOS recognises rebuilt versions of Primordia Link
# as the same app and keeps its privacy permissions. The login keychain and its password are never involved, so signing never asks for
# anything. The keychain's own password is random and lies beside it, readable by this user only; the key is not trusted for anything else
# and never leaves this Mac. To undo: security delete-keychain ~/Library/Keychains/primordia-link.keychain-db
# A new key means macOS asks once more for the app's two permissions.
set -e; umask 077
NAME="Primordia Link signing key"; K="$HOME/Library/Keychains/primordia-link.keychain-db"; S="$HOME/Library/Application Support/Primordia Link"; W="$S/keychain-password"
[[ -e "$K" ]] && { echo "signing key already there"; exit 0; }
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT; mkdir -p "$S"
cat > "$T/c.cnf" <<C
[req]
distinguished_name = dn
x509_extensions = ext
prompt = no
[dn]
CN = $NAME
[ext]
basicConstraints = critical,CA:FALSE
keyUsage = critical,digitalSignature
extendedKeyUsage = critical,codeSigning
C
/usr/bin/openssl req -x509 -newkey rsa:2048 -nodes -days 3650 -config "$T/c.cnf" -keyout "$T/$NAME.pem" -out "$T/c.pem" 2>/dev/null
/usr/bin/openssl rand -hex 24 > "$T/pw"; /usr/bin/openssl rand -hex 24 > "$W"
/usr/bin/openssl pkcs12 -export -inkey "$T/$NAME.pem" -in "$T/c.pem" -name "$NAME" -out "$T/$NAME.p12" -passout "file:$T/pw"
security create-keychain -p "$(<"$W")" "$K"; security set-keychain-settings "$K" # no locking after a while
security unlock-keychain -p "$(<"$W")" "$K"
security import "$T/$NAME.p12" -k "$K" -P "$(<"$T/pw")" -T /usr/bin/codesign >/dev/null
security set-key-partition-list -S apple-tool:,apple: -s -k "$(<"$W")" "$K" >/dev/null
echo "signing key created"
