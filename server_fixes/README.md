# Серверные фиксы: «Ключ не найден в базе»

Чинят поиск ключей на стороне бота: гомоглифы из Telegram (кириллица `А/О/Е`),
невидимые символы, ключи без дефисов, ключи с суффиксом `_<hwid>`, битые
«active»-строки с `expires_at=0`, `TPBP-` ключи не из `bp_keys`.

Файлы:

| Файл | Куда |
|---|---|
| `bot.py.patch` | `$BOT_DIR/bot.py` (кумулятивный) |
| `bot_http.py.patch` | `$BOT_DIR/bot.py` (дельта, если старые фиксы уже стоят) |
| `admin_support.py.patch` | `$BOT_DIR/admin_support.py` (кумулятивный) |
| `admin_support_promo.py.patch` | `$BOT_DIR/admin_support.py` (дельта: фикс создания промо-ключей) |
| `chat_server.py.patch` | `$BOT_DIR/chat_server.py` (кумулятивный) |
| `chat_http.py.patch` | `$BOT_DIR/chat_server.py` (дельта) |
| `fix_keys_db.py` | запускать из любого каталога: `python fix_keys_db.py <БД> [--apply]` |

Фикс промо-ключей: `/shop` → ввод `НАЗВАНИЕ СРОК` теперь принимает несколько
пар через запятую/перенос строки (`igg 1d, Tghh 30m`), кириллицу в названии и
сроке (`1д`, `30м`, `2ч`), лишние запятые и пробелы. `apply_fixes.sh` сам
выбирает кумулятивный или дельта-патч для `admin_support.py`.

`apply_fixes.sh` сам выбирает нужный патч, ставит `REQUIRE_HTTPS=0` в `.env`
(приложение ходит на `http://<IP>:9999`), а HTTPS остаётся на порту `9443`
(можно изменить через `API_HTTPS_PORT`).

## Важно про приложение

Сборки до v306 (и старая ветка v306 из репозитория) были жёстко привязаны к
старому серверу `45.10.165.75` и его Ed25519-ключу. Серверные фиксы не могут
перенаправить уже установленный APK — нужна новая сборка (v307+), в которой
адрес `45.134.14.55` и публичный ключ нового сервера зашиты в native-код.

## Порт 80 и мобильные сети

Некоторые операторы и VPN режут исходящий TCP на `:9999`. Скрипт
`enable_port80_forward.sh` (запускать от root на сервере) открывает `80/tcp` и
`9443/tcp` в UFW и через `iptables` перенаправляет внешний `:80` на API `:9999`
(правило сохраняется systemd-юнитом `so2-port80-redirect.service`). Приложение
само перебирает `:9999/api`, `:8080/api`, `:5000/api` и `/api` (порт 80).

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
