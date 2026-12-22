#!/usr/bin/env bash
# Usage: run.sh <server.jar> <plugin.jar> [bot version]
# Starts a real server with the plugin, optionally lets the bot play, and fails on any plugin error.
set -euo pipefail
here="$(cd "$(dirname "$0")" && pwd)"
mkdir -p run/plugins && cp "$1" run/server.jar && cp "$2" run/plugins/
cd run
echo "eula=true" > eula.txt
printf 'online-mode=false\nlevel-type=minecraft\\:flat\nspawn-protection=0\nview-distance=3\nenforce-secure-profile=false\n' > server.properties
mkfifo in; (tail -f /dev/null > in) & keep=$!
java -Xmx2G -jar server.jar nogui < in > console.log 2>&1 & srv=$!
for _ in $(seq 180); do grep -q 'Done (' console.log && break; kill -0 $srv || { tail -50 console.log; exit 1; }; sleep 1; done
grep -q 'Done (' console.log || { tail -50 console.log; exit 1; }
echo "ticket reload" > in; sleep 3
result=0
if [ -n "${3:-}" ]; then (cd "$here" && node bot.js "$3") || result=1; fi
echo stop > in
timeout 60 tail --pid=$srv -f /dev/null || kill -9 $srv
kill $keep || true
grep -E 'TICKET|reloaded' console.log || true
grep -q 'tickets loaded' console.log || result=1
grep -q 'menus reloaded' console.log || result=1
if grep -nE 'de\.fightyfinn|Error occurred while enabling' console.log; then result=1; fi
if [ -n "${3:-}" ]; then grep -q 'rating: 5' plugins/TICKET/tickets/1.yml || result=1; cat plugins/TICKET/tickets/1.yml; fi
[ $result = 0 ] && echo "SERVER TEST OK" || { tail -60 console.log; exit 1; }
