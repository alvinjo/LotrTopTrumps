#!/usr/bin/env bash
# Prepares a new Ubuntu 24.04 server. Run once from this folder: sudo ./setup.sh
set -euo pipefail
cd "$(dirname "$0")"

apt-get update
apt-get install -y openjdk-21-jre-headless caddy curl unattended-upgrades

id toptrumps &>/dev/null || useradd --system --home-dir /opt/toptrumps --shell /usr/sbin/nologin toptrumps
install -d /opt/toptrumps
install -m 755 update.sh /usr/local/bin/toptrumps-update
install -m 644 toptrumps.service /etc/systemd/system/toptrumps.service
install -m 644 Caddyfile /etc/caddy/Caddyfile

# Oracle's Ubuntu images block everything except SSH
if iptables -S INPUT | grep -q -- '-j REJECT'; then
    for port in 80 443; do
        iptables -C INPUT -p tcp --dport "$port" -j ACCEPT 2>/dev/null || iptables -I INPUT 1 -p tcp --dport "$port" -j ACCEPT
    done
    if command -v netfilter-persistent >/dev/null; then netfilter-persistent save; fi
fi

systemctl daemon-reload
systemctl enable toptrumps
systemctl restart caddy
echo "Ready. Copy the jar here and run: sudo toptrumps-update <jar>"
