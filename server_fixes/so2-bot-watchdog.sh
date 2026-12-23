#!/bin/bash
# Watchdog for SO2 Teleport Bot.
# Supports both modes:
#   - REQUIRE_HTTPS=0 -> plain HTTP on API_PORT (usually 9999) + HTTPS on API_HTTPS_PORT (9443)
#   - REQUIRE_HTTPS=1 -> HTTPS on API_PORT (9999)
# Never restarts the bot while any of its local health endpoints responds.
check_health() {
  curl -skf --max-time 5 "$1" -o /dev/null
}

if ! systemctl is-active --quiet so2-bot; then
  systemctl restart so2-bot
  exit 0
fi

if check_health "http://127.0.0.1:9999/api/security/pubkey" \
  || check_health "https://127.0.0.1:9999/api/security/pubkey" \
  || check_health "https://127.0.0.1:9443/api/security/pubkey"; then
  exit 0
fi

sleep 4

if check_health "http://127.0.0.1:9999/api/security/pubkey" \
  || check_health "https://127.0.0.1:9999/api/security/pubkey" \
  || check_health "https://127.0.0.1:9443/api/security/pubkey"; then
  exit 0
fi

systemctl restart so2-bot
