"""Integrationstest der Datenbank gegen das echte Supabase-Projekt: Rechte, RLS, RPCs, Trigger, Bot-Funktionen.

    bot\\.venv\\Scripts\\python.exe supabase\\test_db.py

Alles läuft in einer einzigen Transaktion, die am Ende zurückgerollt wird: Es bleiben weder Testdaten noch
Testkonten zurück. Nutzer werden simuliert wie bei echten Anfragen über die Supabase-API (PostgREST):
JWT-Claims in request.jwt.claims und die Rolle authenticated, anon oder service_role.
Die Nummern (T01 ...) entsprechen docs/testfaelle.md.
"""
from __future__ import annotations

import json
import random
import sys
import uuid
from decimal import Decimal

import psycopg
from psycopg import sql

from db import connect

results: list[tuple[str, bool]] = []


def check(name: str, ok: bool, detail: object = "") -> None:
    results.append((name, bool(ok)))
    print(("OK      " if ok else "FEHLER  ") + name + (f"   -> {detail}" if not ok and detail != "" else ""))


class Db:
    """Dünne Hülle um die Verbindung: Rolle wechseln, Abfragen, erwartete Fehler in Savepoints."""

    def __init__(self, conn: psycopg.Connection) -> None:
        self.conn = conn

    def _role(self, role: str, claims: dict) -> None:
        self.conn.execute("reset role")
        self.conn.execute("select set_config('request.jwt.claims', %s, true)", (json.dumps(claims),))
        self.conn.execute(sql.SQL("set local role {}").format(sql.Identifier(role)))

    def as_user(self, uid: uuid.UUID) -> None:
        self._role("authenticated", {"sub": str(uid), "role": "authenticated"})

    def as_anon(self) -> None:
        self._role("anon", {"role": "anon"})

    def as_service(self) -> None:
        self._role("service_role", {"role": "service_role"})

    def as_admin(self) -> None:
        self.conn.execute("reset role")

    def one(self, query: str, params: tuple | None = None):
        return self.conn.execute(query, params).fetchone()

    def all(self, query: str, params: tuple | None = None) -> list:
        return self.conn.execute(query, params).fetchall()

    def rowcount(self, query: str, params: tuple | None = None) -> int:
        return self.conn.execute(query, params).rowcount

    def fails(self, query: str, params: tuple | None = None, expect: str = "") -> tuple[bool, str]:
        """True, wenn die Abfrage mit einem Fehler abbricht, dessen Text `expect` enthält."""
        try:
            with self.conn.transaction():
                self.conn.execute(query, params)
        except psycopg.Error as e:
            msg = str(e).splitlines()[0]
            return expect.lower() in msg.lower(), msg
        return False, "kein Fehler"

    def sees_nothing(self, query: str, params: tuple | None = None) -> bool:
        """True, wenn die Abfrage keine Zeilen liefert oder gar nicht erlaubt ist."""
        try:
            with self.conn.transaction():
                return self.all(query, params) == []
        except psycopg.errors.InsufficientPrivilege:
            return True


def run(db: Db) -> None:
    moe, astrid, mama = uuid.uuid4(), uuid.uuid4(), uuid.uuid4()
    tg_opa, tg_moe = random.randint(10**9, 2 * 10**9), random.randint(2 * 10**9, 3 * 10**9)

    db.as_admin()
    for uid, name in ((moe, "moe"), (astrid, "astrid"), (mama, "mama")):
        db.conn.execute(
            "insert into auth.users (id, aud, role, email, created_at, updated_at) "
            "values (%s, 'authenticated', 'authenticated', %s, now(), now())",
            (uid, f"{name}-{uid.hex[:8]}@test.invalid"))

    # --- Konten und Haushalte (F1) ---
    db.as_user(moe)
    a, code_a = db.one("select id, invite_code from public.create_household('Test Wohnung', 'Moe', 'de')")
    check("T01 Haushalt anlegen liefert 6-stelligen Einladungscode", len(code_a) == 6, code_a)
    moe_a, role = db.one("select id, role from public.members where household_id = %s and user_id = %s", (a, moe))
    check("T02 Wer den Haushalt anlegt, ist Besitzer", role == "owner", role)

    db.as_user(astrid)
    joined = db.one("select id from public.join_household(%s, 'Astrid', 'de')", (f"  {code_a.lower()} ",))[0]
    check("T03 Beitreten per Einladungscode (Groß/Klein und Leerzeichen egal)", joined == a)
    ok, msg = db.fails("select public.join_household('XXXXXX', 'Astrid', 'de')", expect="invalid invite code")
    check("T04 Ungültiger Einladungscode wird abgelehnt", ok, msg)

    db.as_user(mama)
    b, code_b = db.one("select id, invite_code from public.create_household('Test Familie', 'Mama', 'ar')")
    db.as_user(moe)
    db.one("select id from public.join_household(%s, 'Moe', 'de')", (code_b,))
    moe_b = db.one("select id from public.members where household_id = %s and user_id = %s", (b, moe))[0]

    def visible(uid: uuid.UUID) -> set:
        db.as_user(uid)
        return {r[0] for r in db.all("select id from public.households where id = any(%s)", ([a, b],))}

    check("T05 Moe sieht beide Haushalte", visible(moe) == {a, b})
    check("T06 Astrid sieht nur ihren Haushalt", visible(astrid) == {a})
    check("T07 Mama sieht nur ihren Haushalt", visible(mama) == {b})

    # --- Abschottung (NF1, RLS) ---
    db.as_user(astrid)
    check("T08 Fremde Bewohnerliste ist unsichtbar",
          db.one("select count(*) from public.members where household_id = %s", (b,))[0] == 0)
    ok, msg = db.fails("insert into public.list_entries (household_id, name) values (%s, 'Brot')", (b,),
                       expect="row-level security")
    check("T09 In fremden Haushalt schreiben wird abgelehnt", ok, msg)
    check("T10 Nur der Besitzer ändert das Budget (Mitglied: 0 Zeilen)",
          db.rowcount("update public.households set monthly_budget = 100 where id = %s", (a,)) == 0)
    db.as_user(moe)
    check("T11 Besitzer ändert das Budget",
          db.rowcount("update public.households set monthly_budget = 300 where id = %s", (a,)) == 1)

    db.as_anon()
    ok, msg = db.fails("select public.create_household('X', 'Y', 'de')", expect="permission denied")
    check("T12 Ohne Anmeldung: keine Funktionen aufrufbar", ok, msg)
    check("T13 Ohne Anmeldung: keine Daten sichtbar",
          db.sees_nothing("select id from public.households where id = any(%s)", ([a, b],))
          and db.sees_nothing("select id from public.members where household_id = any(%s)", ([a, b],)))

    # --- Artikel (F2, F3) ---
    db.as_user(moe)
    milk = db.one("insert into public.items (household_id, name, category, kind, interval_days, default_qty, unit) "
                  "values (%s, 'Milch', 'lebensmittel', 'recurring', 3, 2, 'l') returning id", (a,))[0]
    ok, msg = db.fails("insert into public.items (household_id, name) values (%s, 'MILCH')", (a,), expect="duplicate key")
    check("T14 Artikelname je Haushalt eindeutig (Groß/Klein egal)", ok, msg)
    db.one("insert into public.items (household_id, name) values (%s, 'Milch') returning id", (b,))
    check("T15 Gleicher Artikelname in anderem Haushalt erlaubt", True)
    db.one("insert into public.items (household_id, name, barcode) values (%s, 'Nutella', '4008400401621') returning id", (a,))
    ok, msg = db.fails("insert into public.items (household_id, name, barcode) values (%s, 'Nutella 2', '4008400401621')",
                       (a,), expect="duplicate key")
    check("T16 Barcode je Haushalt eindeutig", ok, msg)
    ok, msg = db.fails("insert into public.items (household_id, name, kind, interval_days) values (%s, 'Butter', 'recurring', 0)",
                       (a,), expect="check constraint")
    check("T17 Intervall muss zwischen 1 und 365 Tagen liegen", ok, msg)

    # --- Einkaufsliste (F4) ---
    entry, item_id, unit, name = db.one(
        "insert into public.list_entries (household_id, name, added_by) values (%s, '  milch ', %s) "
        "returning id, item_id, unit, name", (a, moe_a))
    check("T18 Listeneintrag wird über den Namen dem Artikel zugeordnet", (item_id, unit, name) == (milk, "l", "milch"),
          (item_id, unit, name))
    db.conn.execute("update public.list_entries set status = 'done', done_by = %s where id = %s", (moe_a, entry))
    r = db.one("select l.done_at is not null, i.last_bought_at = l.done_at from public.list_entries l "
               "join public.items i on i.id = l.item_id where l.id = %s", (entry,))
    check("T19 Abhaken setzt Zeitpunkt und 'zuletzt gekauft' am Artikel", r == (True, True), r)
    db.conn.execute("update public.list_entries set status = 'open' where id = %s", (entry,))
    check("T20 Wieder öffnen löscht Zeitpunkt und Person",
          db.one("select done_at, done_by from public.list_entries where id = %s", (entry,)) == (None, None))

    # --- Automatische Liste (F5) ---
    db.conn.execute("insert into public.items (household_id, name, kind, interval_days, last_bought_at) "
                    "values (%s, 'Spülmittel', 'recurring', 30, now() - interval '31 days')", (a,))
    n1 = db.one("select public.refresh_auto_list(%s)", (a,))[0]
    n2 = db.one("select public.refresh_auto_list(%s)", (a,))[0]
    check("T21 Fällige fixe Artikel kommen genau einmal auf die Liste", (n1, n2) == (1, 0), (n1, n2))
    db.conn.execute("insert into public.items (household_id, name, kind, interval_days, last_bought_at) "
                    "values (%s, 'Reis', 'recurring', 7, now() - interval '10 days')", (b,))
    db.as_user(astrid)
    check("T22 Auto-Liste wirkt nur auf eigene Haushalte",
          db.one("select public.refresh_auto_list(%s)", (b,))[0] == 0)
    db.as_service()
    db.one("select public.refresh_auto_list()")
    check("T23 Täglicher Lauf (service_role) füllt alle Haushalte",
          db.one("select count(*) from public.list_entries where household_id = %s and name = 'Reis' "
                 "and source = 'auto' and status = 'open'", (b,))[0] == 1)

    # --- Bewohner ohne App und Telegram-Verknüpfung (F6) ---
    db.as_user(astrid)
    ok, msg = db.fails("select public.add_bot_member(%s, 'Opa', 'de')", (a,), expect="not allowed")
    check("T24 Nur der Besitzer legt Bewohner ohne App an", ok, msg)
    db.as_user(moe)
    opa, opa_user = db.one("select id, user_id from public.add_bot_member(%s, 'Opa', 'ar')", (a,))
    check("T25 Bewohner ohne App hat kein Konto", opa_user is None)
    code = db.one("select public.create_link_code(%s)", (opa,))[0]
    check("T26 Verknüpfungscode ist 6-stellig", code.isdigit() and len(code) == 6, code)
    db.as_user(astrid)
    ok, msg = db.fails("select public.create_link_code(%s)", (opa,), expect="not allowed")
    check("T27 Fremde Codes erzeugen ist verboten", ok, msg)
    ok, msg = db.fails("select public.bot_context(1)", expect="permission denied")
    check("T28 App-Nutzer können Bot-Funktionen nicht aufrufen", ok, msg)

    # --- Bot (F7, F8), so wie n8n ihn aufruft ---
    db.as_service()
    r = db.one("select public.bot_link(%s, %s)", (code, tg_opa))[0]
    check("T29 /start <Code> verknüpft Telegram mit dem Bewohner",
          r.get("ok") and r.get("household") == "Test Wohnung" and r.get("language") == "ar", r)
    check("T30 Verknüpfungscode gilt nur einmal", db.one("select public.bot_link(%s, %s)", (code, tg_opa))[0] == {"ok": False})
    check("T31 Unbekannte Telegram-Nutzer gelten als nicht verknüpft",
          db.one("select public.bot_context(%s)", (tg_opa + 1,))[0] == {"linked": False})
    ctx = db.one("select public.bot_context(%s)", (tg_opa,))[0]
    check("T32 Bot-Kontext enthält Haushalt, offene Liste und Artikel",
          ctx.get("linked") and ctx["active_household"]["id"] == str(a)
          and any(e["name"] == "milch" for e in ctx["open_list"])
          and any(i["name"] == "Spülmittel" for i in ctx["known_items"]), ctx)
    res = db.one("select public.bot_apply(%s, %s::jsonb)", (tg_opa, json.dumps([
        {"type": "add", "name": "Brot", "qty": 2, "unit": "Stk"},
        {"type": "purchase", "total": 12.5, "store": "Rewe", "category": "lebensmittel"},
    ])))[0]
    check("T33 Bot trägt ein und erfasst einen Einkauf", res.get("added") == 1 and res.get("purchases") == 1, res)
    res = db.one("select public.bot_apply(%s, %s::jsonb)", (tg_opa, json.dumps([
        {"type": "bought", "name": "brot"}, {"type": "remove", "name": "Gibt es nicht"},
    ])))[0]
    check("T34 Bot hakt ab; Unbekanntes löschen ändert nichts", res.get("bought") == 1 and res.get("removed") == 0, res)

    db.as_user(astrid)
    check("T35 Bot-Eintrag ist in der App sichtbar (Quelle bot, erledigt von Opa)",
          db.one("select source, status, done_by from public.list_entries where household_id = %s and name = 'Brot'", (a,))
          == ("bot", "done", opa))
    check("T36 Finanzübersicht zeigt den Bot-Einkauf",
          db.one("select coalesce(sum(total), 0) from public.monthly_spending where household_id = %s", (a,))[0]
          == Decimal("12.50"))
    db.as_user(mama)
    check("T37 Fremde Ausgaben sind unsichtbar",
          db.sees_nothing("select * from public.monthly_spending where household_id = %s", (a,)))

    # --- Ein Telegram-Konto in zwei Haushalten (Moe) ---
    db.as_user(moe)
    c1 = db.one("select public.create_link_code(%s)", (moe_a,))[0]
    c2 = db.one("select public.create_link_code(%s)", (moe_b,))[0]
    db.as_service()
    db.one("select public.bot_link(%s, %s)", (c1, tg_moe))
    db.one("select public.bot_link(%s, %s)", (c2, tg_moe))
    ctx = db.one("select public.bot_context(%s)", (tg_moe,))[0]
    check("T38 Zuletzt verknüpfter Haushalt ist aktiv, beide sind bekannt",
          ctx["active_household"]["id"] == str(b) and len(ctx["households"]) == 2, ctx)
    res = db.one("select public.bot_apply(%s, %s::jsonb)", (tg_moe, json.dumps([
        {"type": "switch_household", "household": "test wohnung"}, {"type": "add", "name": "Käse"},
    ])))[0]
    check("T39 Haushalt per Bot wechseln, danach landet der Eintrag dort",
          res.get("switched_to") == "Test Wohnung" and res.get("household_id") == str(a)
          and db.one("select added_by from public.list_entries where household_id = %s and name = 'Käse'", (a,))
          == (moe_a,), res)
    check("T40 Der Wechsel bleibt für die nächste Nachricht gespeichert",
          db.one("select public.bot_context(%s)", (tg_moe,))[0]["active_household"]["id"] == str(a))


def main() -> int:
    with connect() as conn:
        with conn.transaction(force_rollback=True):
            run(Db(conn))
    failed = sum(1 for _, ok in results if not ok)
    print(f"\n{len(results) - failed}/{len(results)} Prüfungen bestanden. Alles zurückgerollt, keine Testdaten gespeichert.")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
