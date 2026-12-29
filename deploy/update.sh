#!/usr/bin/env bash
# Installs a new version, and goes back to the last one if it doesn't start. Ends any games in progress.
set -euo pipefail
new=${1:?Usage: toptrumps-update <jar>}
cd /opt/toptrumps

start() {
    systemctl restart toptrumps
    for _ in $(seq 60); do
        if curl -fs http://127.0.0.1:8080/api/health >/dev/null; then return 0; fi
        sleep 1
    done
    return 1
}

if [ -f app.jar ]; then cp app.jar previous.jar; fi
install -m 644 "$new" app.jar.new
mv app.jar.new app.jar
if start; then
    echo "The new version is running"
    exit 0
fi
echo "The new version didn't start" >&2
journalctl -u toptrumps -n 40 --no-pager >&2
if [ -f previous.jar ]; then
    cp previous.jar app.jar
    if start; then echo "Went back to the last version" >&2; fi
fi
exit 1
