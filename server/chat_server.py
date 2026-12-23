#!/usr/bin/env python3
"""
SO2Teleport Chat Server Module (Python 3 + aiohttp + sqlite3)
- Drop-in module for existing bot.py on port 9999 (VPS 45.10.165.75)
- Shares /root/so2_teleport.db (keys, users, player_profiles, friendships)
- WebSocket:  GET /ws/chat
- Avatars:    POST /chat/avatar   &   GET /avatars/{filename}
- Rooms API:  GET /chat/rooms
- Auth:       Active key + HWID verified via /api/verify + keys table
- Admin:      HWID matched against keys where activated_by_tg = 5139758935
- Anti-spam:  1 msg / 3s, max 500 chars, HWID ban, 500 msg room cap, 7-day auto-cleanup

Integration in bot.py (2 lines):
    from chat_server import register_chat_routes
    register_chat_routes(app)   # right before running aiohttp web.AppRunner(app) on port 9999
"""

import asyncio
import hashlib
import json
import logging
import os
import re
import sqlite3
import time
from io import BytesIO
from typing import Any, Dict, List, Optional, Set, Tuple

import aiohttp
from aiohttp import WSMsgType, web

try:
    from PIL import Image  # optional; graceful fallback if Pillow is absent
    HAS_PIL = True
except Exception:
    HAS_PIL = False

logger = logging.getLogger("so2_chat")

DB_PATH = os.environ.get("SO2_DB_PATH", "/root/so2_teleport.db")
_KEY_TRANSLIT = str.maketrans("АВЕЁІЇКМНОРСТУХ", "ABEEIIKMHOPCTYX")


def _canon_key_full(k: str) -> str:
    """Canonical key form: Cyrillic homoglyphs, 0/O, 1/I/L and all separators removed."""
    s = (k or "").strip().upper().translate(_KEY_TRANSLIT)
    s = s.replace("0", "O").replace("1", "I").replace("L", "I")
    return re.sub(r"[^A-Z0-9]", "", s)
AVATAR_DIR = os.environ.get("SO2_CHAT_AVATAR_DIR", "/root/chat_avatars")
VERIFY_LOCAL_URL = os.environ.get("SO2_VERIFY_LOCAL_URL", "http://127.0.0.1:9999/api/verify")
ADMIN_TG_ID = int(os.environ.get("SO2_ADMIN_TG_ID", "5139758935"))

SPAM_COOLDOWN_SEC = 3.0
MAX_MSG_LEN = 500
MAX_ROOM_HISTORY = 500
RETENTION_DAYS = 7
MAX_AVATAR_BYTES = 2 * 1024 * 1024  # 2 MB
SAFE_AVATAR_RE = re.compile(r"^[a-zA-Z0-9_.-]{4,80}$")

DEFAULT_ROOMS = (
    ("global", "Общий чат"),
    ("team", "Поиск тимы"),
)


def _db_connect() -> sqlite3.Connection:
    conn = sqlite3.connect(DB_PATH, timeout=15.0)
    conn.row_factory = sqlite3.Row
    conn.execute("PRAGMA journal_mode=WAL;")
    conn.execute("PRAGMA busy_timeout=10000;")
    return conn


def init_chat_db() -> None:
    os.makedirs(AVATAR_DIR, exist_ok=True)
    with _db_connect() as conn:
        conn.executescript(
            """
            CREATE TABLE IF NOT EXISTS chat_rooms (
                room_id TEXT PRIMARY KEY,
                title TEXT NOT NULL,
                created_at INTEGER NOT NULL
            );

            CREATE TABLE IF NOT EXISTS chat_profiles (
                hwid TEXT PRIMARY KEY,
                nickname TEXT NOT NULL,
                avatar_path TEXT,
                updated_at INTEGER NOT NULL
            );

            CREATE TABLE IF NOT EXISTS chat_messages (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                room_id TEXT NOT NULL,
                hwid TEXT NOT NULL,
                nickname TEXT NOT NULL,
                text TEXT NOT NULL,
                ip TEXT NOT NULL DEFAULT '',
                is_admin INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            );

            CREATE INDEX IF NOT EXISTS idx_chat_messages_room_id
                ON chat_messages(room_id, id DESC);
            CREATE INDEX IF NOT EXISTS idx_chat_messages_created
                ON chat_messages(created_at);

            CREATE TABLE IF NOT EXISTS chat_bans (
                hwid TEXT PRIMARY KEY,
                reason TEXT NOT NULL DEFAULT '',
                banned_by TEXT NOT NULL DEFAULT '',
                created_at INTEGER NOT NULL
            );
            """
        )
        now = int(time.time())
        for rid, title in DEFAULT_ROOMS:
            conn.execute(
                "INSERT OR IGNORE INTO chat_rooms (room_id, title, created_at) VALUES (?, ?, ?)",
                (rid, title, now),
            )
        conn.commit()


def _get_table_columns(conn: sqlite3.Connection, table: str) -> Set[str]:
    rows = conn.execute(f"PRAGMA table_info({table})").fetchall()
    return {str(r["name"]).lower() for r in rows}


def _pick_col(cols: Set[str], candidates: Tuple[str, ...]) -> Optional[str]:
    for c in candidates:
        if c in cols:
            return c
    return None


def _is_hwid_banned_in_db(hwid: str) -> Tuple[bool, str]:
    clean = hwid.strip().lower()
    if not clean:
        return True, "Пустой HWID"
    with _db_connect() as conn:
        row = conn.execute("SELECT reason FROM chat_bans WHERE lower(hwid) = ?", (clean,)).fetchone()
        if row:
            return True, row["reason"] or "Вы заблокированы в чате"

        cols = _get_table_columns(conn, "keys")
        if cols:
            hwid_col = _pick_col(cols, ("hwid", "device_id", "android_id"))
            status_col = _pick_col(cols, ("status", "state"))
            banned_col = _pick_col(cols, ("banned", "is_banned", "blocked", "is_blocked"))
            if hwid_col:
                sel_cols = [hwid_col]
                if status_col:
                    sel_cols.append(status_col)
                if banned_col:
                    sel_cols.append(banned_col)
                q = f"SELECT {', '.join(sel_cols)} FROM keys WHERE lower({hwid_col}) = ?"
                for kr in conn.execute(q, (clean,)).fetchall():
                    if banned_col and kr[banned_col]:
                        return True, "Ключ заблокирован"
                    if status_col and str(kr[status_col] or "").lower() in ("banned", "blocked", "revoked"):
                        return True, "Ключ заблокирован"
    return False, ""


def _is_admin_hwid(hwid: str) -> bool:
    clean = hwid.strip().lower()
    if not clean:
        return False
    with _db_connect() as conn:
        cols = _get_table_columns(conn, "keys")
        if not cols:
            return False
        hwid_col = _pick_col(cols, ("hwid", "device_id", "android_id"))
        tg_col = _pick_col(cols, ("activated_by_tg", "tg_id", "telegram_id", "user_tg_id", "owner_tg"))
        if not hwid_col or not tg_col:
            return False
        row = conn.execute(
            f"SELECT 1 FROM keys WHERE lower({hwid_col}) = ? AND CAST({tg_col} AS INTEGER) = ? LIMIT 1",
            (clean, ADMIN_TG_ID),
        ).fetchone()
        return row is not None


def _verify_key_in_sqlite(key: str, hwid: str) -> Tuple[bool, str, str]:
    """Direct SQLite validation against keys table (fallback + consistency guard)."""
    clean_key = key.strip()
    clean_hwid = hwid.strip().lower()
    if not clean_key or not clean_hwid:
        return False, "auth_failed", "Укажите ключ и HWID"

    banned, ban_reason = _is_hwid_banned_in_db(clean_hwid)
    if banned:
        return False, "banned", ban_reason

    with _db_connect() as conn:
        cols = _get_table_columns(conn, "keys")
        if not cols:
            return False, "auth_failed", "Таблица keys не найдена"

        key_col = _pick_col(cols, ("key", "license_key", "key_value", "code"))
        hwid_col = _pick_col(cols, ("hwid", "device_id", "android_id"))
        status_col = _pick_col(cols, ("status", "state"))
        banned_col = _pick_col(cols, ("banned", "is_banned", "blocked", "is_blocked"))
        exp_col = _pick_col(cols, ("expires_at", "expire_at", "expiry", "valid_until", "end_time"))
        if not key_col:
            return False, "auth_failed", "Неизвестная схема keys"

        row = conn.execute(
            f"SELECT * FROM keys WHERE upper({key_col}) = upper(?) LIMIT 1",
            (clean_key,),
        ).fetchone()
        if not row and "_" not in clean_key:
            # legacy code duplicated keys as <key>_<hwid8>
            row = conn.execute(
                f"SELECT * FROM keys WHERE upper({key_col}) LIKE ? ESCAPE '\\' "
                f"ORDER BY rowid DESC LIMIT 1",
                (clean_key.upper().replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "\\_%",),
            ).fetchone()
        if not row:
            target = _canon_key_full(clean_key)
            for cand in conn.execute(f"SELECT * FROM keys WHERE {key_col} IS NOT NULL"):
                if _canon_key_full(cand[key_col]) == target:
                    row = cand
                    break
        if not row:
            return False, "auth_failed", "Ключ не найден"

        if banned_col and row[banned_col]:
            return False, "banned", "Ключ заблокирован"
        if status_col:
            st = str(row[status_col] or "").lower()
            if st in ("banned", "blocked", "revoked"):
                return False, "banned", "Ключ заблокирован"
            if st in ("expired",):
                return False, "expired", "Срок действия ключа истёк"

        if hwid_col:
            bound = str(row[hwid_col] or "").strip().lower()
            if bound and bound != clean_hwid:
                return False, "auth_failed", "Ключ привязан к другому устройству"

        if exp_col and row[exp_col] is not None:
            raw_exp = row[exp_col]
            now_s = int(time.time())
            try:
                exp_num = float(raw_exp)
                if exp_num > 1e12:
                    exp_num /= 1000.0
                if exp_num > 0 and exp_num < now_s:
                    return False, "expired", "Срок действия ключа истёк"
            except (TypeError, ValueError):
                pass

    return True, "ok", ""


async def verify_key_and_hwid(key: str, hwid: str) -> Tuple[bool, str, str]:
    """Verify active key via existing /api/verify first, reinforced by SQLite ban/key check."""
    clean_key = key.strip()
    clean_hwid = hwid.strip().lower()
    if not clean_key or not clean_hwid:
        return False, "auth_failed", "Отсутствует ключ или HWID"

    banned, ban_reason = _is_hwid_banned_in_db(clean_hwid)
    if banned:
        return False, "banned", ban_reason

    # 1. Try existing /api/verify endpoint on localhost:9999
    try:
        timeout = aiohttp.ClientTimeout(total=3.0)
        payload = {
            "action": "verify",
            "key": clean_key,
            "license_key": clean_key,
            "hwid": clean_hwid,
            "android_id": clean_hwid,
            "device_id": clean_hwid,
        }
        async with aiohttp.ClientSession(timeout=timeout) as session:
            async with session.post(VERIFY_LOCAL_URL, json=payload) as resp:
                if resp.status == 200:
                    data = await resp.json(content_type=None)
                    st = str(data.get("status", "")).lower()
                    is_blk = bool(data.get("blocked", False)) or st in ("banned", "blocked")
                    if is_blk:
                        return False, "banned", str(data.get("message") or "Ключ заблокирован")
                    if st == "expired":
                        return False, "expired", str(data.get("message") or "Срок действия ключа истёк")
                    if bool(data.get("ok", False)) or st in ("ok", "active", "success"):
                        return True, "ok", ""
                    if st in ("invalid", "device_mismatch", "not_found"):
                        return False, "auth_failed", str(data.get("message") or "Неверный ключ или HWID")
    except Exception as exc:
        logger.debug("Local /api/verify fallback to SQLite: %s", exc)

    # 2. Fallback / direct SQLite verification against /root/so2_teleport.db
    return _verify_key_in_sqlite(clean_key, clean_hwid)


def _extract_client_ip(request: web.Request) -> str:
    if os.environ.get("TRUST_PROXY", "0").strip().lower() in ("1", "true", "yes", "on"):
        xff = request.headers.get("CF-Connecting-IP") or request.headers.get("X-Forwarded-For")
        if xff:
            return xff.split(",")[0].strip()[:64]
    return (request.remote or "0.0.0.0")[:64]


def _upsert_profile(hwid: str, nickname: str, avatar_path: Optional[str] = None) -> Optional[str]:
    clean_hwid = hwid.strip().lower()
    clean_nick = re.sub(r"[\x00-\x1f\x7f]", "", nickname.strip())[:24] or "Player"
    now = int(time.time())
    with _db_connect() as conn:
        existing = conn.execute(
            "SELECT avatar_path FROM chat_profiles WHERE hwid = ?",
            (clean_hwid,),
        ).fetchone()
        final_av = avatar_path if avatar_path is not None else (existing["avatar_path"] if existing else None)
        conn.execute(
            """
            INSERT INTO chat_profiles (hwid, nickname, avatar_path, updated_at)
            VALUES (?, ?, ?, ?)
            ON CONFLICT(hwid) DO UPDATE SET
                nickname = excluded.nickname,
                avatar_path = COALESCE(excluded.avatar_path, chat_profiles.avatar_path),
                updated_at = excluded.updated_at
            """,
            (clean_hwid, clean_nick, final_av, now),
        )
        conn.commit()
        return final_av


def _get_room_history(room_id: str, include_ip: bool) -> List[Dict[str, Any]]:
    with _db_connect() as conn:
        rows = conn.execute(
            """
            SELECT m.id, m.room_id, m.hwid,
                   COALESCE(p.nickname, m.nickname) AS nickname,
                   p.avatar_path,
                   m.text, m.ip, m.is_admin, m.created_at
            FROM chat_messages m
            LEFT JOIN chat_profiles p ON p.hwid = m.hwid
            WHERE m.room_id = ?
            ORDER BY m.id DESC
            LIMIT ?
            """,
            (room_id, MAX_ROOM_HISTORY),
        ).fetchall()
    out: List[Dict[str, Any]] = []
    for r in reversed(rows):
        item: Dict[str, Any] = {
            "id": r["id"],
            "room": r["room_id"],
            "hwid": r["hwid"],
            "nickname": r["nickname"],
            "avatar_url": r["avatar_path"] or "",
            "text": r["text"],
            "is_admin": bool(r["is_admin"]),
            "created_at": r["created_at"],
        }
        if include_ip:
            item["ip"] = r["ip"] or ""
        out.append(item)
    return out


def _insert_message(room_id: str, hwid: str, nickname: str, text: str, ip: str, is_admin: bool) -> Dict[str, Any]:
    now = int(time.time())
    with _db_connect() as conn:
        cur = conn.execute(
            """
            INSERT INTO chat_messages (room_id, hwid, nickname, text, ip, is_admin, created_at)
            VALUES (?, ?, ?, ?, ?, ?, ?)
            """,
            (room_id, hwid, nickname, text, ip, 1 if is_admin else 0, now),
        )
        msg_id = cur.lastrowid
        # Enforce room cap of 500 latest messages
        conn.execute(
            """
            DELETE FROM chat_messages
            WHERE room_id = ? AND id NOT IN (
                SELECT id FROM chat_messages WHERE room_id = ? ORDER BY id DESC LIMIT ?
            )
            """,
            (room_id, room_id, MAX_ROOM_HISTORY),
        )
        prof = conn.execute("SELECT avatar_path FROM chat_profiles WHERE hwid = ?", (hwid,)).fetchone()
        conn.commit()
    return {
        "id": msg_id,
        "room": room_id,
        "hwid": hwid,
        "nickname": nickname,
        "avatar_url": (prof["avatar_path"] if prof and prof["avatar_path"] else ""),
        "text": text,
        "is_admin": is_admin,
        "created_at": now,
        "ip": ip,
    }


def _delete_message_db(msg_id: int) -> Optional[str]:
    with _db_connect() as conn:
        row = conn.execute("SELECT room_id FROM chat_messages WHERE id = ?", (msg_id,)).fetchone()
        if not row:
            return None
        room_id = row["room_id"]
        conn.execute("DELETE FROM chat_messages WHERE id = ?", (msg_id,))
        conn.commit()
        return room_id


def _ban_hwid_db(target_hwid: str, reason: str, admin_hwid: str) -> None:
    clean = target_hwid.strip().lower()
    now = int(time.time())
    with _db_connect() as conn:
        conn.execute(
            """
            INSERT OR REPLACE INTO chat_bans (hwid, reason, banned_by, created_at)
            VALUES (?, ?, ?, ?)
            """,
            (clean, reason or "Заблокирован администратором", admin_hwid, now),
        )
        conn.execute("DELETE FROM chat_messages WHERE lower(hwid) = ?", (clean,))
        cols = _get_table_columns(conn, "keys")
        hwid_col = _pick_col(cols, ("hwid", "device_id", "android_id"))
        status_col = _pick_col(cols, ("status", "state"))
        banned_col = _pick_col(cols, ("banned", "is_banned", "blocked", "is_blocked"))
        if hwid_col:
            if banned_col:
                conn.execute(f"UPDATE keys SET {banned_col} = 1 WHERE lower({hwid_col}) = ?", (clean,))
            if status_col:
                conn.execute(f"UPDATE keys SET {status_col} = 'banned' WHERE lower({hwid_col}) = ?", (clean,))
        conn.commit()


def _cleanup_old_messages() -> int:
    cutoff = int(time.time()) - RETENTION_DAYS * 86400
    with _db_connect() as conn:
        cur = conn.execute("DELETE FROM chat_messages WHERE created_at < ?", (cutoff,))
        deleted = cur.rowcount or 0
        conn.commit()
    return deleted


class ChatClientSession:
    def __init__(self, ws: web.WebSocketResponse, ip: str) -> None:
        self.ws = ws
        self.ip = ip
        self.authenticated = False
        self.hwid = ""
        self.key = ""
        self.nickname = "Player"
        self.room = "global"
        self.is_admin = False


class ChatHub:
    def __init__(self) -> None:
        self.clients: Set[ChatClientSession] = set()
        self.last_msg_ts: Dict[str, float] = {}

    def online_count(self) -> int:
        hwids = {c.hwid for c in self.clients if c.authenticated and c.hwid}
        return len(hwids)

    async def broadcast_online(self) -> None:
        payload = json.dumps({"type": "online", "count": self.online_count()}, ensure_ascii=False)
        for c in list(self.clients):
            if c.authenticated and not c.ws.closed:
                try:
                    await c.ws.send_str(payload)
                except Exception:
                    pass

    async def broadcast_message(self, room_id: str, msg: Dict[str, Any]) -> None:
        msg_public = {k: v for k, v in msg.items() if k != "ip"}
        raw_public = json.dumps({"type": "message", "message": msg_public}, ensure_ascii=False)
        raw_admin = json.dumps({"type": "message", "message": msg}, ensure_ascii=False)
        for c in list(self.clients):
            if c.authenticated and c.room == room_id and not c.ws.closed:
                try:
                    await c.ws.send_str(raw_admin if c.is_admin else raw_public)
                except Exception:
                    pass

    async def broadcast_all(self, payload_obj: Dict[str, Any], room_only: Optional[str] = None) -> None:
        raw = json.dumps(payload_obj, ensure_ascii=False)
        for c in list(self.clients):
            if not c.authenticated or c.ws.closed:
                continue
            if room_only and c.room != room_only:
                continue
            try:
                await c.ws.send_str(raw)
            except Exception:
                pass

    async def kick_hwid(self, target_hwid: str, reason: str) -> None:
        clean = target_hwid.strip().lower()
        for c in list(self.clients):
            if c.hwid == clean and not c.ws.closed:
                try:
                    await c.ws.send_str(
                        json.dumps({"type": "user_banned", "hwid": clean, "reason": reason}, ensure_ascii=False)
                    )
                    await c.ws.close(code=4003, message=b"banned")
                except Exception:
                    pass


HUB = ChatHub()


async def ws_chat_handler(request: web.Request) -> web.WebSocketResponse:
    ws = web.WebSocketResponse(heartbeat=25.0, max_msg_size=65536)
    await ws.prepare(request)

    session = ChatClientSession(ws, _extract_client_ip(request))
    HUB.clients.add(session)

    try:
        async for msg in ws:
            if msg.type != WSMsgType.TEXT:
                continue
            try:
                data = json.loads(msg.data)
            except Exception:
                continue

            action = str(data.get("action", "")).strip()

            if action == "auth":
                key = str(data.get("key", "")).strip()
                hwid = str(data.get("hwid", "")).strip().lower()
                nick = re.sub(r"[\x00-\x1f\x7f]", "", str(data.get("nickname", "")).strip())[:24] or "Player"
                room = str(data.get("room", "global")).strip()
                if room not in ("global", "team"):
                    room = "global"

                ok, code, err_msg = await verify_key_and_hwid(key, hwid)
                if not ok:
                    await ws.send_str(json.dumps({"type": "error", "code": code, "message": err_msg}, ensure_ascii=False))
                    await ws.close(code=4001, message=code.encode("utf-8"))
                    break

                session.authenticated = True
                session.key = key
                session.hwid = hwid
                session.nickname = nick
                session.room = room
                session.is_admin = _is_admin_hwid(hwid)
                av_path = _upsert_profile(hwid, nick)

                await ws.send_str(
                    json.dumps(
                        {
                            "type": "auth_ok",
                            "room": room,
                            "is_admin": session.is_admin,
                            "online": HUB.online_count(),
                            "avatar_url": av_path or "",
                        },
                        ensure_ascii=False,
                    )
                )
                history = _get_room_history(room, include_ip=session.is_admin)
                await ws.send_str(
                    json.dumps({"type": "history", "room": room, "messages": history}, ensure_ascii=False)
                )
                await HUB.broadcast_online()
                continue

            if not session.authenticated:
                await ws.send_str(json.dumps({"type": "error", "code": "auth_failed", "message": "Сначала авторизуйтесь"}, ensure_ascii=False))
                continue

            if action == "switch_room":
                new_room = str(data.get("room", "global")).strip()
                if new_room not in ("global", "team"):
                    new_room = "global"
                session.room = new_room
                history = _get_room_history(new_room, include_ip=session.is_admin)
                await ws.send_str(
                    json.dumps({"type": "history", "room": new_room, "messages": history}, ensure_ascii=False)
                )
                await ws.send_str(
                    json.dumps(
                        {
                            "type": "auth_ok",
                            "room": new_room,
                            "is_admin": session.is_admin,
                            "online": HUB.online_count(),
                        },
                        ensure_ascii=False,
                    )
                )

            elif action == "update_nick":
                nick = re.sub(r"[\x00-\x1f\x7f]", "", str(data.get("nickname", "")).strip())[:24]
                if len(nick) >= 2:
                    session.nickname = nick
                    av_path = _upsert_profile(session.hwid, nick)
                    await HUB.broadcast_all(
                        {
                            "type": "profile_updated",
                            "hwid": session.hwid,
                            "nickname": nick,
                            "avatar_url": av_path or "",
                        }
                    )

            elif action == "send":
                banned, ban_reason = _is_hwid_banned_in_db(session.hwid)
                if banned:
                    await ws.send_str(json.dumps({"type": "error", "code": "banned", "message": ban_reason}, ensure_ascii=False))
                    await ws.close(code=4003, message=b"banned")
                    break

                text = re.sub(r"[\x00-\x08\x0b\x0c\x0e-\x1f\x7f]", "", str(data.get("text", ""))).strip()
                if not text:
                    continue
                if len(text) > MAX_MSG_LEN:
                    await ws.send_str(
                        json.dumps(
                            {"type": "error", "code": "too_long", "message": f"Максимум {MAX_MSG_LEN} символов"},
                            ensure_ascii=False,
                        )
                    )
                    continue

                now_mono = time.monotonic()
                last_t = HUB.last_msg_ts.get(session.hwid, 0.0)
                if not session.is_admin and (now_mono - last_t) < SPAM_COOLDOWN_SEC:
                    wait_s = int(SPAM_COOLDOWN_SEC - (now_mono - last_t) + 0.99)
                    await ws.send_str(
                        json.dumps(
                            {
                                "type": "error",
                                "code": "spam",
                                "retry_after": wait_s,
                                "message": f"Антиспам: подождите {wait_s} сек.",
                            },
                            ensure_ascii=False,
                        )
                    )
                    continue

                HUB.last_msg_ts[session.hwid] = now_mono
                room_id = str(data.get("room", session.room)).strip()
                if room_id not in ("global", "team"):
                    room_id = session.room

                saved = _insert_message(room_id, session.hwid, session.nickname, text, session.ip, session.is_admin)
                await HUB.broadcast_message(room_id, saved)

            elif action == "delete_msg":
                if not session.is_admin:
                    await ws.send_str(json.dumps({"type": "error", "code": "forbidden", "message": "Нет прав"}, ensure_ascii=False))
                    continue
                try:
                    msg_id = int(data.get("id", 0))
                except (TypeError, ValueError):
                    msg_id = 0
                if msg_id > 0:
                    room_id = _delete_message_db(msg_id)
                    if room_id:
                        await HUB.broadcast_all({"type": "msg_deleted", "id": msg_id}, room_only=room_id)
                        await ws.send_str(json.dumps({"type": "admin_ok", "message": "Сообщение удалено"}, ensure_ascii=False))

            elif action == "ban_hwid":
                if not session.is_admin:
                    await ws.send_str(json.dumps({"type": "error", "code": "forbidden", "message": "Нет прав"}, ensure_ascii=False))
                    continue
                target = str(data.get("target_hwid", "")).strip().lower()
                reason = str(data.get("reason", "Бан администратором")).strip()[:120]
                if target and target != session.hwid:
                    _ban_hwid_db(target, reason, session.hwid)
                    await HUB.broadcast_all({"type": "user_banned", "hwid": target, "reason": reason})
                    await HUB.kick_hwid(target, reason)
                    await ws.send_str(json.dumps({"type": "admin_ok", "message": f"HWID {target} забанен"}, ensure_ascii=False))

            elif action == "ping":
                await ws.send_str(json.dumps({"type": "pong", "ts": int(time.time())}))
    finally:
        HUB.clients.discard(session)
        if session.authenticated:
            await HUB.broadcast_online()

    return ws


def _is_valid_image_bytes(raw: bytes) -> bool:
    if len(raw) < 16 or len(raw) > MAX_AVATAR_BYTES:
        return False
    # JPEG, PNG, WEBP magic bytes
    if raw.startswith(b"\xff\xd8\xff"):
        return True
    if raw.startswith(b"\x89PNG\r\n\x1a\n"):
        return True
    if raw.startswith(b"RIFF") and raw[8:12] == b"WEBP":
        return True
    return False


async def upload_avatar_handler(request: web.Request) -> web.Response:
    key = request.headers.get("X-Key", "").strip()
    hwid = request.headers.get("X-Hwid", "").strip().lower()
    nick = request.headers.get("X-Nickname", "Player").strip()[:24] or "Player"

    ok, code, err_msg = await verify_key_and_hwid(key, hwid)
    if not ok:
        return web.json_response({"ok": False, "code": code, "message": err_msg}, status=403)

    try:
        reader = await request.multipart()
        field = await reader.next()
        if field is None:
            return web.json_response({"ok": False, "message": "Файл не найден"}, status=400)
        chunks = bytearray()
        while True:
            chunk = await field.read_chunk(65536)
            if not chunk:
                break
            chunks.extend(chunk)
            if len(chunks) > MAX_AVATAR_BYTES:
                return web.json_response({"ok": False, "message": "Аватар больше 2 МБ"}, status=413)
        raw = bytes(chunks)
    except Exception:
        return web.json_response({"ok": False, "message": "Ошибка чтения файла"}, status=400)

    if not _is_valid_image_bytes(raw):
        return web.json_response({"ok": False, "message": "Поддерживаются только JPEG/PNG/WEBP"}, status=400)

    os.makedirs(AVATAR_DIR, exist_ok=True)
    hwid_hash = hashlib.sha256(hwid.encode("utf-8")).hexdigest()[:16]
    ver = int(time.time())
    filename = f"user_{hwid_hash}_{ver}.jpg"
    full_path = os.path.join(AVATAR_DIR, filename)

    # Remove old avatar files for this HWID
    prefix = f"user_{hwid_hash}_"
    for existing in os.listdir(AVATAR_DIR):
        if existing.startswith(prefix):
            try:
                os.remove(os.path.join(AVATAR_DIR, existing))
            except OSError:
                pass

    if HAS_PIL:
        try:
            img = Image.open(BytesIO(raw)).convert("RGB")
            img.thumbnail((256, 256))
            img.save(full_path, format="JPEG", quality=84, optimize=True)
        except Exception:
            return web.json_response({"ok": False, "message": "Повреждённое изображение"}, status=400)
    else:
        with open(full_path, "wb") as f:
            f.write(raw)

    avatar_url = f"/avatars/{filename}"
    _upsert_profile(hwid, nick, avatar_path=avatar_url)
    await HUB.broadcast_all(
        {"type": "profile_updated", "hwid": hwid, "nickname": nick, "avatar_url": avatar_url}
    )
    return web.json_response({"ok": True, "avatar_url": avatar_url})


async def get_avatar_handler(request: web.Request) -> web.StreamResponse:
    filename = request.match_info.get("filename", "")
    if not SAFE_AVATAR_RE.match(filename) or ".." in filename or "/" in filename or "\\" in filename:
        raise web.HTTPNotFound()
    base_real = os.path.realpath(AVATAR_DIR)
    target_real = os.path.realpath(os.path.join(AVATAR_DIR, filename))
    if not target_real.startswith(base_real + os.sep) or not os.path.isfile(target_real):
        raise web.HTTPNotFound()
    return web.FileResponse(target_real, headers={"Cache-Control": "public, max-age=86400"})


async def get_rooms_handler(request: web.Request) -> web.Response:
    with _db_connect() as conn:
        rows = conn.execute("SELECT room_id, title FROM chat_rooms ORDER BY created_at ASC").fetchall()
    return web.json_response(
        {"ok": True, "online": HUB.online_count(), "rooms": [{"id": r["room_id"], "title": r["title"]} for r in rows]}
    )


async def _daily_cleanup_loop() -> None:
    while True:
        try:
            removed = _cleanup_old_messages()
            if removed:
                logger.info("Chat cleanup removed %d messages older than %d days", removed, RETENTION_DAYS)
        except Exception as exc:
            logger.warning("Chat cleanup error: %s", exc)
        await asyncio.sleep(86400)


async def _on_startup(app: web.Application) -> None:
    init_chat_db()
    app["chat_cleanup_task"] = asyncio.create_task(_daily_cleanup_loop())


async def _on_cleanup(app: web.Application) -> None:
    task = app.get("chat_cleanup_task")
    if task:
        task.cancel()
        try:
            await task
        except asyncio.CancelledError:
            pass
    for c in list(HUB.clients):
        try:
            await c.ws.close(code=1001, message=b"shutdown")
        except Exception:
            pass


def register_chat_routes(app: web.Application) -> None:
    """Attach all SO2Teleport Chat endpoints & lifecycle hooks to an existing aiohttp app (port 9999)."""
    init_chat_db()
    app.router.add_get("/ws/chat", ws_chat_handler)
    app.router.add_post("/chat/avatar", upload_avatar_handler)
    app.router.add_get("/avatars/{filename}", get_avatar_handler)
    app.router.add_get("/chat/rooms", get_rooms_handler)
    app.on_startup.append(_on_startup)
    app.on_cleanup.append(_on_cleanup)


if __name__ == "__main__":
    logging.basicConfig(level=logging.INFO, format="%(asctime)s [%(levelname)s] %(name)s: %(message)s")
    standalone_app = web.Application(client_max_size=3 * 1024 * 1024)
    register_chat_routes(standalone_app)
    port = int(os.environ.get("SO2_CHAT_PORT", "9999"))
    web.run_app(standalone_app, host="0.0.0.0", port=port)
