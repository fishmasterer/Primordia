#!/bin/zsh
# Run once per Mac. Makes a self-signed code signing key in the login keychain, so macOS recognises rebuilt versions of
# Primordia Link as the same app and keeps its privacy permissions. The key is not trusted for anything else and never
# leaves this Mac. To undo: delete "Primordia Link Local Signing" in Keychain Access.
set -e
NAME="Primordia Link Local Signing"
security find-identity -p codesigning | grep -q "\"$NAME\"" && { echo "signing key already there"; exit 0; }
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT; umask 077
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
/usr/bin/openssl req -x509 -newkey rsa:2048 -nodes -days 3650 -config "$T/c.cnf" -keyout "$T/k.pem" -out "$T/c.pem" 2>/dev/null
/usr/bin/openssl rand -hex 24 > "$T/pw"
/usr/bin/openssl pkcs12 -export -inkey "$T/k.pem" -in "$T/c.pem" -name "$NAME" -out "$T/k.p12" -passout "file:$T/pw"
# Only Apple's codesign tool may use the key; macOS asks for the keychain password the first time.
security import "$T/k.p12" -k ~/Library/Keychains/login.keychain-db -P "$(<"$T/pw")" -T /usr/bin/codesign >/dev/null
echo "signing key created"
