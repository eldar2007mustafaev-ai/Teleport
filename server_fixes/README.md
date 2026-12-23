# Серверные фиксы: «Ключ не найден в базе»

Чинят поиск ключей на стороне бота: гомоглифы из Telegram (кириллица `А/О/Е`),
невидимые символы, ключи без дефисов, ключи с суффиксом `_<hwid>`, битые
«active»-строки с `expires_at=0`, `TPBP-` ключи не из `bp_keys`.

Файлы:

| Файл | Куда |
|---|---|
| `bot.py.patch` | `$BOT_DIR/bot.py` |
| `admin_support.py.patch` | `$BOT_DIR/admin_support.py` |
| `chat_server.py.patch` | `$BOT_DIR/chat_server.py` |
| `fix_keys_db.py` | запускать из любого каталога: `python fix_keys_db.py <БД> [--apply]` |

## Termux, шаг за шагом

```bash
# 0. Поставьте утилиты, если их нет
pkg install git patch sqlite -y

# 1. Заберите репозиторий (один раз)
cd ~
git clone git@github.com:eldar2007mustafaev-ai/Teleport.git
cd Teleport/server_fixes
git pull

# 2. Поправьте пути под свою установку
BOT_DIR="$HOME/so2_bot"        # у вас может быть /root/so2_bot
DB="$HOME/so2_teleport.db"     # у вас может быть /root/so2_teleport.db

# 3. БЭКАП (обязательно)
cp "$BOT_DIR/bot.py"           "$BOT_DIR/bot.py.bak"
cp "$BOT_DIR/admin_support.py" "$BOT_DIR/admin_support.py.bak"
cp "$BOT_DIR/chat_server.py"   "$BOT_DIR/chat_server.py.bak"
cp "$DB"                      "$DB.bak"

# 4. Патчи (каталог-родитель BOT_DIR)
patch -p1 -d "$(dirname "$BOT_DIR")" < bot.py.patch
patch -p1 -d "$(dirname "$BOT_DIR")" < admin_support.py.patch
patch -p1 -d "$(dirname "$BOT_DIR")" < chat_server.py.patch

# 5. Проверка синтаксиса
python -m py_compile "$BOT_DIR/bot.py" "$BOT_DIR/admin_support.py" "$BOT_DIR/chat_server.py"

# 6. Ремонт базы: сначала отчёт, потом применение
python fix_keys_db.py "$DB"
python fix_keys_db.py "$DB" --apply

# 7. Перезапуск бота
pkill -f "python.*bot.py" || true
cd "$BOT_DIR" && nohup python bot.py > bot.log 2>&1 &
# или, если стоит systemd:  systemctl restart so2-bot
tail -f "$BOT_DIR/bot.log"
```

## Как проверить

Сгенерируйте ключ в админ-панели и введите его в приложении. Должно пройти:
`/api/verify` → `not_activated`, затем `/api/activate` → `ok`.

Если ключ снова не найден, в логе появится:

```
[API VERIFY] key NOT FOUND key='...' db=/path/so2_teleport.db
```

`db` покажет, какую базу реально открыл API. Если это не та база, куда пишет
админка — значит бот и админка работают с разными файлами базы.

## Откат

```bash
mv "$BOT_DIR/bot.py.bak" "$BOT_DIR/bot.py"   # и остальные .bak
mv "$DB.bak" "$DB"
```
