#!/usr/bin/env bash
# Применяет серверные фиксы к каталогу so2_bot и базе.
# Использование:  bash apply_fixes.sh <путь/к/so2_bot> [путь/к/so2_teleport.db]
# Пример:         bash apply_fixes.sh ~/so2_bot ~/so2_teleport.db
set -euo pipefail

BOT_DIR="${1:?Укажите путь к каталогу so2_bot}"
BOT_DIR="$(cd "$BOT_DIR" && pwd)"
DB="${2:-$(dirname "$BOT_DIR")/so2_teleport.db}"
HERE="$(cd "$(dirname "$0")" && pwd)"
STAMP="$(date +%Y%m%d-%H%M%S)"

if command -v python3 >/dev/null 2>&1; then PY=python3; else PY=python; fi

echo "== Бот:   $BOT_DIR"
echo "== База:  $DB"
echo "== Патчи: $HERE"

for f in bot.py admin_support.py chat_server.py; do
    [ -f "$BOT_DIR/$f" ] || { echo "НЕТ ФАЙЛА: $BOT_DIR/$f"; exit 1; }
    cp -p "$BOT_DIR/$f" "$BOT_DIR/$f.bak-$STAMP"
done
if [ -f "$DB" ]; then
    cp -p "$DB" "$DB.bak-$STAMP"
    echo "== Бэкапы: *.bak-$STAMP"
else
    echo "== ВНИМАНИЕ: база $DB не найдена, ремонт базы будет пропущен"
fi

PARENT="$(dirname "$BOT_DIR")"
apply_patch() { # маркер-файл патч
    if grep -q "$1" "$2"; then
        echo "== $2 уже пропатчен ($1), пропускаю"
    else
        patch -N -p1 -d "$PARENT" < "$3"
    fi
}
# bot.py: свежий bot.py.patch (кумулятивный) или bot_http.py.patch поверх старого фикса
if grep -q "_make_ssl_ctx" "$BOT_DIR/bot.py"; then
    echo "== bot.py уже с HTTP/HTTPS патчем, пропускаю"
elif grep -q "_canon_key_full" "$BOT_DIR/bot.py"; then
    patch -N -p1 -d "$PARENT" < "$HERE/bot_http.py.patch"
else
    patch -N -p1 -d "$PARENT" < "$HERE/bot.py.patch"
fi
# chat_server.py: то же самое
if grep -q "_REQUIRE_HTTPS" "$BOT_DIR/chat_server.py"; then
    echo "== chat_server.py уже с HTTP/HTTPS патчем, пропускаю"
elif grep -q "_canon_key_full" "$BOT_DIR/chat_server.py"; then
    patch -N -p1 -d "$PARENT" < "$HERE/chat_http.py.patch"
else
    patch -N -p1 -d "$PARENT" < "$HERE/chat_server.py.patch"
fi
if grep -q "_parse_promo_entries" "$BOT_DIR/admin_support.py"; then
    echo "== admin_support.py уже с фиксом промо-ключей"
elif grep -q "ABEEIIKMHOPCTYX" "$BOT_DIR/admin_support.py"; then
    patch -N -p1 -d "$PARENT" < "$HERE/admin_support_promo.py.patch"
else
    patch -N -p1 -d "$PARENT" < "$HERE/admin_support.py.patch"
fi

# Приложение ходит на http://<IP>:9999, поэтому основной порт — HTTP,
# а HTTPS остаётся дополнительным слушателем (API_HTTPS_PORT, по умолчанию 9443).
if [ -f "$BOT_DIR/.env" ]; then
    cp -p "$BOT_DIR/.env" "$BOT_DIR/.env.bak-$STAMP"
    "$PY" - "$BOT_DIR/.env" <<'PYEOF'
import sys
p = sys.argv[1]
lines = open(p, encoding="utf-8").read().splitlines()
found = False
out = []
for line in lines:
    if line.startswith("REQUIRE_HTTPS="):
        line = "REQUIRE_HTTPS=0"
        found = True
    out.append(line)
if not found:
    out.append("REQUIRE_HTTPS=0")
open(p, "w", encoding="utf-8").write("\n".join(out) + "\n")
PYEOF
    echo "== .env: REQUIRE_HTTPS=0 (HTTP :9999 + HTTPS :9443)"
fi

"$PY" -m py_compile "$BOT_DIR/bot.py" "$BOT_DIR/admin_support.py" "$BOT_DIR/chat_server.py"
echo "== Синтаксис OK"

if [ -f "$DB" ]; then
    echo "== Отчёт по базе:"
    "$PY" "$HERE/fix_keys_db.py" "$DB"
    printf "Применить ремонт базы? [y/N] "
    read -r ans
    if [ "$ans" = "y" ] || [ "$ans" = "Y" ]; then
        "$PY" "$HERE/fix_keys_db.py" "$DB" --apply
    fi
fi

echo
echo "Готово. Перезапустите бота:"
echo "  pkill -f 'python.*bot.py' || true"
echo "  cd \"$BOT_DIR\" && nohup $PY bot.py > bot.log 2>&1 &"
