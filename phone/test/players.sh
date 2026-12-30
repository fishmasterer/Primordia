#!/bin/zsh
# Who is who, without opening a game: asks a blind dev copy (build.sh --blind) that this starts and stops. It keeps its list in a folder of its own.
cd "${0:A:h}/../mac"; F="$HOME/Library/Application Support/Primordia Link Dev/players.json"; [[ -f "$F" ]] && mv "$F" "$F.kept"
PRIMORDIA_BLIND=1 ".build/Primordia Link Blind.app/Contents/MacOS/PrimordiaLinkBlind" --dev > "${TMPDIR:-/tmp}/players-test.log" 2>&1 & app=$!; sleep 6
U=http://127.0.0.1:8788; bad=0
ask() { curl -s -m 20 -w ' %{http_code}' -H 'Content-Type: application/json' ${=3:+-H "X-Forwarded-For:$3"} -d "$2" $U/api/$1; } # an address stands for the phone that has it
is() { if [[ "$3" == *"$2"* ]]; then echo "ok $1"; else echo "WRONG $1: ${3:0:160}"; bad=1; fi }
is "a new phone has no name" '"name":""' "$(ask me '{"phone":"aaa"}')"
is "a phone takes a name" ' 200' "$(ask offer '{"mode":"shared","name":"Ada_1","phone":"aaa"}')"
is "the Mac remembers it" '"name":"Ada_1"' "$(ask me '{"phone":"aaa"}')"
is "it goes in without a name" ' 200' "$(ask offer '{"mode":"shared","phone":"aaa"}')"
is "another phone cannot take it" 'belongs to another phone' "$(ask offer '{"mode":"shared","name":"ada_1","phone":"bbb"}')"
is "a bad name is refused" '3 to 16' "$(ask offer '{"mode":"shared","name":"no","phone":"bbb"}')"
is "a new name for the first" ' 200' "$(ask offer '{"mode":"shared","name":"Ada_2","phone":"aaa"}')"
is "its old name stays its own" 'belongs to another phone' "$(ask offer '{"mode":"shared","name":"Ada_1","phone":"bbb"}')"
is "the first to play alone" ' 200' "$(ask offer '{"mode":"solo","phone":"aaa"}')"
is "another phone alone" ' 200' "$(ask offer '{"mode":"solo","phone":"bbb"}')"
is "saves are apart" 'aaa=main bbb=pagebbb' "$(python3 -I -c 'import json,sys; d=json.load(open(sys.argv[1])); print(*(k+"="+d["page:"+k]["solo"] for k in ("aaa","bbb")))' "$F")"
is "a phone that says nothing gets no save" 'cannot tell' "$(ask offer '{"mode":"solo"}')"
if [[ -n "$1" ]]; then # the Tailscale address of a real phone
  is "a real phone is known by its device" ' 200' "$(ask offer '{"mode":"shared","name":"Real_1","phone":"aaa"}' $1)"
  is "whatever number its page has" '"name":"Real_1"' "$(ask me '{"phone":"zzz"}' $1)"
fi
is "an address nobody has gets no save" 'cannot tell' "$(ask offer '{"mode":"solo","phone":"aaa"}' 100.64.0.1)"
IP=$(${(f)"$(whence tailscale || echo /Applications/Tailscale.app/Contents/MacOS/Tailscale)"} ip -4); U=http://$IP:8089
is "the number address answers" '"name":"Ada_2"' "$(ask me '{"phone":"aaa"}')"
is "and does not believe a header" '"name":"Ada_2"' "$(ask me '{"phone":"aaa"}' 100.64.0.1)"
U=http://$(scutil --get LocalHostName | tr A-Z a-z):8080
is "the name address answers" '"name":"Ada_2"' "$(ask me '{"phone":"aaa"}')"
sleep 1; kill $app; wait $app 2>/dev/null; rm -f "$F"; [[ -f "$F.kept" ]] && mv "$F.kept" "$F"
[[ $bad == 0 ]] && echo "all passed"; exit $bad
