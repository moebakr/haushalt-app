"""Ende-zu-Ende-Test über die öffentliche Supabase-API, so wie die App sie nutzt: Registrierung, Data API
(PostgREST) mit echtem Nutzer-Token, Rechte und Realtime (Live-Synchronisierung, NF2: unter 2 Sekunden).

    bot\\.venv\\Scripts\\python.exe supabase\\test_api.py

Zwei feste Testkonten (test-a / test-b @haushalt-app.test) ohne Passwort: Die Sitzungen entstehen über einen
Admin-Magic-Link mit dem Secret Key aus dem Windows-Tresor (haushalt-supabase-secret-key), es wird nichts
ausgegeben. Der Testhaushalt wird am Ende gelöscht, ebenso das für API-01 frisch registrierte Konto.
Nummern wie in docs/testfaelle.md. Braucht zusätzlich: pip install websockets
"""
from __future__ import annotations

import asyncio
import json
import secrets
import sys
import time
import uuid
from dataclasses import dataclass, field
from datetime import datetime, timedelta, timezone
from pathlib import Path

import keyring
import requests
import websockets

URL = "https://iunurbwyekxpcekstzxx.supabase.co"
WS_URL = "wss://iunurbwyekxpcekstzxx.supabase.co/realtime/v1/websocket"
PUBLISHABLE_KEY = "sb_publishable__s8y3WTZHJ166jLVBz19tQ_eo56eED6"  # öffentlich, steht auch in der App
UA = {"User-Agent": "haushalts-app-test"}  # Supabase lehnt Secret Keys mit Browser-User-Agent ab
TEST_USERS = ("test-a@haushalt-app.test", "test-b@haushalt-app.test")
EMAIL_DOMAIN = "haushalt-app.test"
# Echte API-Antworten als Testdaten für die App (SupabaseDtoTest prüft damit die DTOs)
FIXTURES = Path(__file__).resolve().parent.parent / "app" / "app" / "src" / "test" / "resources" / "supabase"

results: list[tuple[str, bool]] = []


def check(name: str, ok: object, detail: object = "") -> None:
    results.append((name, bool(ok)))
    print(("OK      " if ok else "FEHLER  ") + name + (f"   -> {detail}" if not ok and detail != "" else ""))


def err(r: requests.Response) -> str:
    """Fehlertext ohne Tokens (nur Meldungsfelder der Antwort)."""
    try:
        j = r.json()
    except ValueError:
        return f"HTTP {r.status_code}"
    if isinstance(j, dict):
        return f"HTTP {r.status_code}: " + str(j.get("msg") or j.get("message") or j.get("error_description")
                                              or j.get("error") or j.get("code") or "")
    return f"HTTP {r.status_code}"


# ---------------- Auth ----------------

def secret_key() -> str:
    key = keyring.get_password("pc-manager", "haushalt-supabase-secret-key")
    if not key:
        sys.exit("Secret haushalt-supabase-secret-key fehlt (scripts\\secret-set.ps1).")
    return key


SECRET = secret_key()


def admin(method: str, path: str, **kw) -> requests.Response:
    headers = {**UA, "apikey": SECRET, "Content-Type": "application/json"}
    return requests.request(method, f"{URL}/auth/v1/admin{path}", headers=headers, timeout=20, **kw)


def ensure_user(email: str) -> str:
    r = admin("GET", "/users", params={"page": 1, "per_page": 1000})
    r.raise_for_status()
    for u in r.json().get("users", []):
        if u.get("email") == email:
            return u["id"]
    r = admin("POST", "/users", json={"email": email, "email_confirm": True})
    if not r.ok:
        raise RuntimeError(f"Testkonto anlegen: {err(r)}")
    return r.json()["id"]


def session(email: str) -> str:
    """Zugriffstoken über einen Admin-Magic-Link (verschickt keine Mail, braucht kein Passwort)."""
    r = admin("POST", "/generate_link", json={"type": "magiclink", "email": email})
    if not r.ok:
        raise RuntimeError(f"Magic-Link: {err(r)}")
    j = r.json()
    token_hash = j.get("hashed_token") or (j.get("properties") or {}).get("hashed_token")
    r = requests.post(f"{URL}/auth/v1/verify", headers={**UA, "apikey": PUBLISHABLE_KEY},
                      json={"type": "magiclink", "token_hash": token_hash}, timeout=20)
    if not r.ok:
        raise RuntimeError(f"Verify: {err(r)}")
    return r.json()["access_token"]


def rest(token: str | None, method: str, path: str, **kw) -> requests.Response:
    headers = {**UA, "apikey": PUBLISHABLE_KEY, "Content-Type": "application/json", "Prefer": "return=representation"}
    if token:
        headers["Authorization"] = f"Bearer {token}"
    return requests.request(method, f"{URL}/rest/v1{path}", headers=headers, timeout=20, **kw)


# ---------------- Realtime (Phoenix-Protokoll, wie supabase-kt) ----------------

@dataclass
class Event:
    t: float
    type: str
    record: dict
    old: dict


@dataclass
class Listener:
    name: str
    token: str | None
    household: str
    events: list[Event] = field(default_factory=list)
    system: list[dict] = field(default_factory=list)
    join_reply: dict | None = None

    async def start(self) -> None:
        self.ready = asyncio.Event()
        self.ws = await websockets.connect(f"{WS_URL}?apikey={PUBLISHABLE_KEY}&vsn=1.0.0")
        config = {
            "broadcast": {"ack": False, "self": False}, "presence": {"key": ""}, "private": False,
            # dieselben zwei Abos wie SupabaseRepository.live(): gefiltert nach Haushalt + Löschungen ungefiltert
            "postgres_changes": [
                {"event": "*", "schema": "public", "table": "list_entries", "filter": f"household_id=eq.{self.household}"},
                {"event": "DELETE", "schema": "public", "table": "list_entries"},
            ],
        }
        payload: dict = {"config": config}
        if self.token:
            payload["access_token"] = self.token
        await self.ws.send(json.dumps({"topic": f"realtime:test-{self.name}", "event": "phx_join",
                                       "payload": payload, "ref": "1", "join_ref": "1"}))
        self.tasks = [asyncio.create_task(self._read()), asyncio.create_task(self._heartbeat())]

    async def _read(self) -> None:
        async for raw in self.ws:
            msg = json.loads(raw)
            ev, p = msg.get("event"), msg.get("payload") or {}
            if ev == "phx_reply" and msg.get("ref") == "1":
                self.join_reply = p
                if p.get("status") != "ok":
                    self.ready.set()
            elif ev == "system":
                self.system.append(p)
                if p.get("extension") == "postgres_changes" or p.get("status") == "error":
                    self.ready.set()
            elif ev == "postgres_changes":
                d = p.get("data") or {}
                self.events.append(Event(time.monotonic(), d.get("type", ""), d.get("record") or {}, d.get("old_record") or {}))

    async def _heartbeat(self) -> None:
        ref = 100
        while True:
            await asyncio.sleep(20)
            ref += 1
            await self.ws.send(json.dumps({"topic": "phoenix", "event": "heartbeat", "payload": {}, "ref": str(ref)}))

    def subscribed(self) -> bool:
        return any(s.get("extension") == "postgres_changes" and s.get("status") == "ok" for s in self.system)

    async def wait(self, pred, timeout: float) -> Event | None:
        end = time.monotonic() + timeout
        while time.monotonic() < end:
            for e in self.events:
                if pred(e):
                    return e
            await asyncio.sleep(0.02)
        return None

    async def close(self) -> None:
        for t in self.tasks:
            t.cancel()
        await self.ws.close()


# ---------------- Ablauf ----------------

async def run() -> None:
    # Registrierung wie in der App (AuthViewModel -> signUp): ohne "Confirm email" sofort angemeldet
    email = f"signup-{uuid.uuid4().hex[:8]}@{EMAIL_DOMAIN}"
    r = requests.post(f"{URL}/auth/v1/signup", headers={**UA, "apikey": PUBLISHABLE_KEY},
                      json={"email": email, "password": secrets.token_urlsafe(24)}, timeout=20)
    j = r.json() if r.ok else {}
    check("API-01 Registrieren liefert sofort eine Sitzung (Confirm email aus)", r.ok and j.get("access_token"), err(r))
    new_id = (j.get("user") or {}).get("id") or j.get("id")
    if new_id:
        admin("DELETE", f"/users/{new_id}")

    r = rest(None, "GET", "/households?select=id")
    check("API-02 Ohne Anmeldung liefert die Data API keine Haushalte",
          (r.status_code == 200 and r.json() == []) or r.status_code in (401, 403), err(r))
    r = rest(None, "POST", "/rpc/create_household", json={"p_name": "X", "p_display_name": "Y", "p_language": "de"})
    check("API-03 Ohne Anmeldung kein Haushalt anlegbar", r.status_code in (401, 403, 404), err(r))

    for e in TEST_USERS:
        ensure_user(e)
    ta, tb = session(TEST_USERS[0]), session(TEST_USERS[1])
    check("API-04 Testkonten angemeldet", ta and tb)

    r = rest(ta, "POST", "/rpc/create_household", json={"p_name": "API-Test", "p_display_name": "Test A", "p_language": "de"})
    if not r.ok:
        check("API-05 Haushalt über die Data API anlegen", False, err(r))
        return
    created = r.json()
    hid, code = created["id"], created["invite_code"]
    check("API-05 Haushalt über die Data API anlegen", len(code) == 6)
    try:
        r = rest(tb, "POST", "/rpc/join_household", json={"p_code": code.lower(), "p_display_name": "Test B", "p_language": "ar"})
        check("API-06 Zweites Konto tritt per Einladungscode bei", r.ok and r.json().get("id") == hid, err(r))
        await realtime(ta, tb, hid)
        fixtures(ta, hid, created)
    finally:
        r = rest(ta, "DELETE", f"/households?id=eq.{hid}")
        check("API-14 Besitzer löscht den Testhaushalt (mit allen Einträgen)", r.ok and len(r.json()) == 1, err(r))


async def realtime(ta: str, tb: str, hid: str) -> None:
    lb, lanon = Listener("b", tb, hid), Listener("anon", None, hid)
    await lb.start()
    await lanon.start()
    try:
        await asyncio.wait_for(lb.ready.wait(), 15)
    except asyncio.TimeoutError:
        pass
    try:
        await asyncio.wait_for(lanon.ready.wait(), 5)
    except asyncio.TimeoutError:
        pass
    check("API-07 Realtime-Abo mit Nutzer-Token aktiv (beide Abos)", lb.subscribed(), lb.system or lb.join_reply)
    if not lb.subscribed():
        await lb.close(); await lanon.close()
        return
    await asyncio.sleep(0.5)

    me = rest(ta, "GET", f"/members?select=id&household_id=eq.{hid}&display_name=eq.Test%20A").json()[0]["id"]
    t0 = time.monotonic()
    r = await asyncio.to_thread(rest, ta, "POST", "/list_entries",
                                json={"household_id": hid, "name": "Milch", "qty": 2, "unit": "l", "added_by": me})
    eid = r.json()[0]["id"]
    ev = await lb.wait(lambda e: e.type == "INSERT" and e.record.get("id") == eid, 5)
    check("API-08 Neuer Eintrag kommt live beim anderen Konto an", ev)
    if ev:
        check(f"API-09 ...in unter 2 Sekunden (NF2), gemessen {ev.t - t0:.2f} s inkl. Speichern", ev.t - t0 < 2)

    t0 = time.monotonic()
    await asyncio.to_thread(rest, ta, "PATCH", f"/list_entries?id=eq.{eid}", json={"status": "done", "done_by": me})
    ev = await lb.wait(lambda e: e.type == "UPDATE" and e.record.get("id") == eid and e.record.get("status") == "done", 5)
    check("API-10 Abhaken kommt live an" + (f" ({ev.t - t0:.2f} s)" if ev else ""), ev)

    t0 = time.monotonic()
    await asyncio.to_thread(rest, ta, "DELETE", f"/list_entries?id=eq.{eid}")
    ev = await lb.wait(lambda e: e.type == "DELETE" and e.old.get("id") == eid, 5)
    check("API-11 Löschen kommt live an (ungefiltertes Delete-Abo)" + (f" ({ev.t - t0:.2f} s)" if ev else ""), ev)

    await asyncio.sleep(1.5)
    leaked = [e for e in lanon.events if e.type in ("INSERT", "UPDATE")]
    check("API-12 Ohne Anmeldung kommen keine Live-Daten an (RLS gilt auch für Realtime)", not leaked, leaked)
    deletes = [e for e in lanon.events if e.type == "DELETE"]
    check("API-13 Lösch-Ereignisse verraten höchstens die ID",
          all(set(e.old) <= {"id"} for e in deletes), [e.old for e in deletes])
    await lb.close()
    await lanon.close()


def fixtures(ta: str, hid: str, created: dict) -> None:
    """Typische Daten über die API anlegen und die Antworten für SupabaseDtoTest speichern."""
    def ok(r: requests.Response):
        if not r.ok:
            raise RuntimeError(f"{r.request.method} {r.request.path_url.split('?')[0]}: {err(r)}")
        return r.json()

    data: dict[str, object] = {"rpc_create_household": created}
    me = ok(rest(ta, "GET", f"/members?select=id&household_id=eq.{hid}&display_name=eq.Test%20A"))[0]["id"]
    opa = ok(rest(ta, "POST", "/rpc/add_bot_member", json={"p_household": hid, "p_display_name": "Opa", "p_language": "ar"}))
    data["rpc_add_bot_member"] = opa
    data["rpc_create_link_code"] = ok(rest(ta, "POST", "/rpc/create_link_code", json={"p_member": opa["id"]}))
    long_ago = (datetime.now(timezone.utc) - timedelta(days=40)).isoformat()
    ok(rest(ta, "POST", "/items", json=[
        {"household_id": hid, "name": "Milch", "category": "lebensmittel", "kind": "recurring", "interval_days": 7,
         "default_qty": 2, "unit": "l", "barcode": None, "last_bought_at": None},
        {"household_id": hid, "name": "Nutella", "category": "lebensmittel", "kind": "one_off", "interval_days": None,
         "default_qty": 1, "unit": None, "barcode": "4008400401621", "last_bought_at": None},
        {"household_id": hid, "name": "Spülmittel", "category": "haushalt", "kind": "recurring", "interval_days": 30,
         "default_qty": 1, "unit": "Flasche", "barcode": None, "last_bought_at": long_ago},
    ]))
    milk = ok(rest(ta, "POST", "/list_entries", json={"household_id": hid, "name": "milch", "added_by": me}))[0]
    ok(rest(ta, "POST", "/list_entries", json={"household_id": hid, "name": "Brot", "qty": 1.5, "unit": "kg",
                                               "source": "scan", "added_by": me}))
    ok(rest(ta, "PATCH", f"/list_entries?id=eq.{milk['id']}", json={"status": "done", "done_by": me}))
    ok(rest(ta, "POST", "/purchases", json={"household_id": hid, "paid_by": me, "store": "Rewe", "total": 23.47,
                                            "category": "lebensmittel", "purchased_at": datetime.now(timezone.utc).isoformat(),
                                            "note": None, "source": "app"}))
    data["rpc_refresh_auto_list"] = ok(rest(ta, "POST", "/rpc/refresh_auto_list", json={"p_household": hid}))
    data["households"] = ok(rest(ta, "GET", f"/households?select=*&id=eq.{hid}"))
    for table, order in (("members", "created_at"), ("items", "name"), ("list_entries", "created_at"), ("purchases", "purchased_at")):
        data[table] = ok(rest(ta, "GET", f"/{table}?select=*&household_id=eq.{hid}&order={order}"))

    FIXTURES.mkdir(parents=True, exist_ok=True)
    for name, value in data.items():
        (FIXTURES / f"{name}.json").write_text(json.dumps(value, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    check(f"API-15 Echte API-Antworten als Testdaten für die App gespeichert ({len(data)} Dateien)",
          data["rpc_refresh_auto_list"] == 1 and len(data["members"]) == 3)


def main() -> int:
    asyncio.run(run())
    failed = sum(1 for _, ok in results if not ok)
    print(f"\n{len(results) - failed}/{len(results)} Prüfungen bestanden. Testhaushalt gelöscht, Testkonten test-a/test-b bleiben.")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
