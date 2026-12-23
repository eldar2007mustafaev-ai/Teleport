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
apply_patch() { # файл-маркер патч
    if grep -q "$1" "$2"; then
        echo "== $2 уже пропатчен, пропускаю"
    else
        patch -N -p1 -d "$PARENT" < "$3"
    fi
}
apply_patch "_canon_key_full"       "$BOT_DIR/bot.py"           "$HERE/bot.py.patch"
apply_patch "ABEEIIKMHOPCTYX"       "$BOT_DIR/admin_support.py" "$HERE/admin_support.py.patch"
apply_patch "_canon_key_full"       "$BOT_DIR/chat_server.py"   "$HERE/chat_server.py.patch"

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
