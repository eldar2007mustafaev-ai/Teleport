#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""Ремонт таблицы keys / users.active_key для SO2Teleport.

По умолчанию НИЧЕГО не меняет — только показывает отчёт.
Запуск с изменениями:  python3 fix_keys_db.py /root/so2_teleport.db --apply
Перед --apply сделайте копию базы:  cp /root/so2_teleport.db /root/so2_teleport.db.bak
"""
import argparse
import sqlite3
import sys
import time

TRANSLIT = str.maketrans("АВЕЁІЇКМНОРСТУХ", "ABEEIIKMHOPCTYX")


def canon(k: str) -> str:
    import re
    s = (k or "").strip().upper().translate(TRANSLIT)
    s = s.replace("0", "O").replace("1", "I").replace("L", "I")
    return re.sub(r"[^A-Z0-9]", "", s)


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("db", nargs="?", default="/root/so2_teleport.db")
    ap.add_argument("--apply", action="store_true", help="применить изменения (по умолчанию dry-run)")
    args = ap.parse_args()

    now = int(time.time())
    conn = sqlite3.connect(args.db, timeout=15)
    conn.row_factory = sqlite3.Row
    cur = conn.cursor()
    changed = 0

    # 1. «Активные» строки без срока, без HWID и без activated_at -> снова unused
    rows = cur.execute(
        "SELECT rowid, key FROM keys WHERE LOWER(status)='active' AND COALESCE(expires_at,0)=0 "
        "AND COALESCE(activated_at,0)=0 AND COALESCE(hwid,'')='' AND COALESCE(android_id,'')='' "
        "AND COALESCE(hwid_tokens,'')=''"
    ).fetchall()
    print(f"[1] active без срока/HWID (будут возвращены в unused): {len(rows)}")
    if args.apply:
        for r in rows:
            cur.execute("UPDATE keys SET status='unused' WHERE rowid=?", (r["rowid"],))
        changed += len(rows)

    # 2. active с истёкшим expires_at -> expired (только отчёт, не меняем автоматически)
    n = cur.execute("SELECT COUNT(*) FROM keys WHERE LOWER(status)='active' AND expires_at>0 AND expires_at<?", (now,)).fetchone()[0]
    print(f"[2] active с истёкшим expires_at (оставлены как есть, проверьте вручную): {n}")

    # 3. Висячие users.active_key
    dangling = []
    for u in cur.execute("SELECT telegram_id, active_key FROM users WHERE COALESCE(active_key,'')<>''").fetchall():
        ak = u["active_key"]
        exists = cur.execute("SELECT 1 FROM keys WHERE UPPER(TRIM(key))=UPPER(TRIM(?))", (ak,)).fetchone()
        if not exists:
            exists = cur.execute(
                "SELECT 1 FROM keys WHERE UPPER(TRIM(key)) LIKE UPPER(TRIM(?))||'\\_%' ESCAPE '\\'", (ak,)
            ).fetchone()
        if not exists:
            dangling.append((u["telegram_id"], ak))
    print(f"[3] users.active_key без строки в keys: {len(dangling)}")
    relinked = cleared = 0
    if args.apply:
        for tg, ak in dangling:
            act = cur.execute(
                "SELECT key FROM keys WHERE activated_by_tg=? AND LOWER(status)='active' AND COALESCE(expires_at,0)>? "
                "ORDER BY expires_at DESC LIMIT 1", (tg, now)
            ).fetchone()
            if act:
                cur.execute("UPDATE users SET active_key=? WHERE telegram_id=?", (act["key"], tg))
                relinked += 1
            else:
                cur.execute("UPDATE users SET active_key='' WHERE telegram_id=?", (tg,))
                cleared += 1
        changed += relinked + cleared

    # 4. Отчёт о неоднозначных / нестандартных ключах
    seen = {}
    odd = []
    for r in cur.execute("SELECT key FROM keys"):
        k = r["key"] or ""
        ck = canon(k)
        if ck in seen:
            odd.append((seen[ck], k))
        else:
            seen[ck] = k
        if any(ord(ch) > 127 for ch in k):
            odd.append(("(не-ASCII)", k))
    print(f"[4] неоднозначные/не-ASCII ключи (не изменяются, поиск в боте их теперь находит): {len(odd)}")
    for a, b in odd[:20]:
        print(f"    {a}  <->  {b}")

    if args.apply:
        conn.commit()
        print(f"Готово. Изменено строк: {changed} (+ переназначено active_key: {relinked}, очищено: {cleared})")
    else:
        print("Dry-run: изменения не применены. Для применения добавьте --apply")
    conn.close()
    return 0


if __name__ == "__main__":
    sys.exit(main())
