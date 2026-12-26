#!/usr/bin/env bash
# Runs two real Minecraft clients against a fake Google Drive. Needs Node.js.
set -u
cd "$(dirname "$0")/.."
rm -rf build/e2e
mkdir -p build/e2e/ana build/e2e/bia build/e2e/{ana,bia}-{home,tmp}
account='"ownClientId":"test","ownClientSecret":"test","refreshTokens":{"test":"test"}'
echo "{\"deviceId\":\"ana-pc\",$account,\"worlds\":[]}" > build/e2e/ana-home/config.json
echo "{\"deviceId\":\"bia-pc\",$account,\"worlds\":[{\"folderId\":\"folder-e2e-0001\",\"name\":\"Mundo da Ana\",\"clientId\":\"test\",\"clientSecret\":\"test\"}]}" > build/e2e/bia-home/config.json

node src/gametest/fake-drive.mjs 18080 & drive=$!
trap 'kill $drive' EXIT
./gradlew runAna runBia --parallel --continue --console=plain > build/e2e/log.txt 2>&1
result=$?
echo "Final state on the fake Drive:"
curl -s http://127.0.0.1:18080/api/files | node -e '
const { files } = JSON.parse(require("fs").readFileSync(0));
const show = (parent, indent) => files.filter((f) => (f.parents[0] ?? null) === parent).forEach((f) => {
  console.log(indent + f.name); show(f.id, indent + "  "); });
show(null, "");
console.log("manifest " + files.find((f) => f.name === "manifest.json")?.id);' | tee build/e2e/tree.txt
curl -s "http://127.0.0.1:18080/api/files/$(sed -n "s/^manifest //p" build/e2e/tree.txt)?alt=media"
echo
tree=$(tr -d ' ' < build/e2e/tree.txt | grep -v -e '^manifest' -e '^[0-9a-f]\{32\}$' | sort | tr '\n' ' ')
expected="backup mundo-00001.zip mundo-00002.zip mundo-00003.zip Self-HostWorlds "
if [ "$(echo $tree | tr ' ' '\n' | sort)" != "$(echo $expected | tr ' ' '\n' | sort)" ]; then
  echo "FAIL: unexpected files on Drive: $tree"; result=1
fi
grep -q '^    mundo-00003.zip$' build/e2e/tree.txt || { echo "FAIL: version 3 is not the current one"; result=1; }
if grep -E "Operation failed|Could not (organize|move|back up)" build/e2e/*/logs/latest.log; then result=1; fi
players=$(ls build/e2e/bia-home/worlds/folder-e2e-0001/players/data/*.dat | wc -l)
[ "$players" = 2 ] || { echo "FAIL: $players player files for 2 people"; result=1; }
exit $result
