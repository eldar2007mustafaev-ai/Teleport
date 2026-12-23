#!/bin/sh
# v309: make the Teleport API reachable on standard HTTP port 80.
# Some mobile carriers / VPNs drop outbound TCP 9999. This script opens
# 80/tcp and 9443/tcp in UFW and redirects external :80 -> :9999 with a
# persistent systemd oneshot unit. Run as root on the server.
set -e
if command -v ufw >/dev/null 2>&1; then
    ufw allow 80/tcp || true
    ufw allow 9443/tcp || true
fi
iptables -t nat -C PREROUTING -p tcp --dport 80 -j REDIRECT --to-ports 9999 2>/dev/null || \
    iptables -t nat -A PREROUTING -p tcp --dport 80 -j REDIRECT --to-ports 9999
cat >/etc/systemd/system/so2-port80-redirect.service <<'UNIT'
[Unit]
Description=Redirect TCP 80 to SO2 Teleport API 9999
After=network-online.target
Wants=network-online.target
[Service]
Type=oneshot
RemainAfterExit=yes
ExecStart=/bin/sh -c "iptables -t nat -C PREROUTING -p tcp --dport 80 -j REDIRECT --to-ports 9999 2>/dev/null || iptables -t nat -A PREROUTING -p tcp --dport 80 -j REDIRECT --to-ports 9999"
ExecStop=/bin/sh -c "iptables -t nat -D PREROUTING -p tcp --dport 80 -j REDIRECT --to-ports 9999 2>/dev/null || true"
[Install]
WantedBy=multi-user.target
UNIT
systemctl daemon-reload
systemctl enable --now so2-port80-redirect.service
echo "OK: http://<server>/api/verify forwarded to :9999; HTTPS :9443 open."
