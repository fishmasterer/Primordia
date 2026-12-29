#!/bin/zsh
# sign.sh <app>: signs it with the key from signing-key.sh. codesign only looks in the user's list of keychains, so ours is in it meanwhile.
set -e
K="$HOME/Library/Keychains/primordia-link.keychain-db"; W="$HOME/Library/Application Support/Primordia Link/keychain-password"
[[ -e "$K" ]] || { echo "No signing key yet: run ${0:A:h}/signing-key.sh once"; exit 1; }
was=(${(f)"$(security list-keychains -d user | sed 's/^ *"//; s/"$//')"}); was=(${was:#$K})
trap 'security list-keychains -d user -s $was' EXIT; trap 'exit 1' INT TERM HUP
security list-keychains -d user -s $was "$K"
security unlock-keychain -p "$(<"$W")" "$K"
codesign -s "$(security find-certificate -Z "$K" | awk '/SHA-1/ { print $NF }')" --keychain "$K" --force "$1"
