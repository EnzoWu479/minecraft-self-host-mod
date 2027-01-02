#!/usr/bin/env bash
# Runs two real Minecraft clients against a fake Google Drive. Needs Node.js.
# Usage: scripts/e2e.sh <26.4|26.3|26.2|1.21.1> [drive port] [extra Gradle arguments]
set -u
cd "$(dirname "$0")/.."
version=${1:?which Minecraft version?}
port=${2:-18080}
shift; shift 2>/dev/null
dir=build/e2e/$version
rm -rf "$dir"
mkdir -p "$dir"/ana "$dir"/bia "$dir"/{ana,bia}-{home,tmp}
account='"ownClientId":"test","ownClientSecret":"test","refreshTokens":{"test":"test"}'
echo "{\"deviceId\":\"ana-pc\",$account,\"worlds\":[]}" > "$dir"/ana-home/config.json
echo "{\"deviceId\":\"bia-pc\",$account,\"worlds\":[{\"folderId\":\"folder-e2e-0001\",\"name\":\"Mundo da Ana\",\"clientId\":\"test\",\"clientSecret\":\"test\"}]}" > "$dir"/bia-home/config.json

# Skips the first-start screens; Fabric's own test framework overrides these where it exists.
printf '%s\n' onboardAccessibility:false skipMultiplayerWarning:true pauseOnLostFocus:false tutorialStep:none \
  | tee "$dir"/ana/options.txt > "$dir"/bia/options.txt
echo lang:pt_br >> "$dir"/ana/options.txt # one player per language

node scripts/fake-drive.mjs "$port" & drive=$!
trap 'kill $drive' EXIT
./gradlew ":mc-$version:runAna" ":mc-$version:runBia" "-PdrivePort=$port" "$@" --parallel --continue --console=plain > "$dir"/log.txt 2>&1
result=$?
echo "Final state on the fake Drive:"
curl -s "http://127.0.0.1:$port/api/files" | node -e '
const { files } = JSON.parse(require("fs").readFileSync(0));
const show = (parent, indent) => files.filter((f) => (f.parents[0] ?? null) === parent).forEach((f) => {
  console.log(indent + f.name); show(f.id, indent + "  "); });
show(null, "");
console.log("manifest " + files.find((f) => f.name === "manifest.json")?.id);' | tee "$dir"/tree.txt
curl -s "http://127.0.0.1:$port/api/files/$(sed -n "s/^manifest //p" "$dir"/tree.txt)?alt=media"
echo
tree=$(tr -d ' ' < "$dir"/tree.txt | grep -v -e '^manifest' -e '^[0-9a-f]\{32\}$' | sort | tr '\n' ' ')
expected="backup mensagem mensagem mensagens mundo-00001.zip mundo-00002.zip mundo-00003.zip Self-HostWorlds "
if [ "$(echo $tree | tr ' ' '\n' | sort)" != "$(echo $expected | tr ' ' '\n' | sort)" ]; then
  echo "FAIL: unexpected files on Drive: $tree"; result=1
fi
grep -q '^    mundo-00003.zip$' "$dir"/tree.txt || { echo "FAIL: version 3 is not the current one"; result=1; }
if grep -E "Operation failed|Could not (organize|move|back up)" "$dir"/*/logs/latest.log; then result=1; fi
players=$(find "$dir"/bia-home/worlds/folder-e2e-0001/{players/data,playerdata} -name "*.dat" 2>/dev/null | wc -l)
[ "$players" = 2 ] || { echo "FAIL: $players player files for 2 people"; result=1; }
exit $result
