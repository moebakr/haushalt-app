"""Werkzeug für die Supabase-Datenbank der Haushalts-App (ohne Supabase-Connector).

    bot\\.venv\\Scripts\\python.exe supabase\\db.py apply supabase\\schema.sql   SQL-Datei in einer Transaktion ausführen
    bot\\.venv\\Scripts\\python.exe supabase\\db.py check                        Tabellen, RLS, Policies, Funktionen prüfen
    bot\\.venv\\Scripts\\python.exe supabase\\db.py backup [Zielordner]          Alle Daten als CSV sichern
    bot\\.venv\\Scripts\\python.exe supabase\\db.py restore <Backup-Ordner>      Daten aus einem Backup zurückspielen

Verbindung über den Session-Pooler (IPv4). Das Datenbank-Passwort kommt aus dem
Windows-Anmeldeinformationsspeicher (pc-manager / haushalt-supabase-db-password) und wird nie ausgegeben.
"""
from __future__ import annotations

import datetime as dt
import json
import os
import shutil
import sys
from pathlib import Path

import keyring
import psycopg
from psycopg import sql

PROJECT_REF = "iunurbwyekxpcekstzxx"
HOST = "aws-1-eu-west-1.pooler.supabase.com"
DEFAULT_BACKUP_DIR = Path(r"E:\Backups\haushalts-app")
KEEP_BACKUPS = 30

# Tabellen in Wiederherstellungs-Reihenfolge (Fremdschlüssel zuerst)
AUTH_TABLES = ["auth.users", "auth.identities"]
APP_TABLES = [
    "public.households", "public.members", "public.items", "public.purchases",
    "public.purchase_items", "public.list_entries", "public.link_codes", "public.telegram_state",
]


def connect() -> psycopg.Connection:
    password = keyring.get_password("pc-manager", "haushalt-supabase-db-password")
    if not password:
        sys.exit("Secret haushalt-supabase-db-password fehlt (scripts\\secret-set.ps1).")
    return psycopg.connect(host=HOST, port=5432, dbname="postgres", user=f"postgres.{PROJECT_REF}",
                           password=password, sslmode="require", connect_timeout=15,
                           application_name="haushalts-app-db.py")


def apply(path: Path) -> None:
    script = path.read_text(encoding="utf-8")
    with connect() as conn:
        conn.execute(script)  # eine Transaktion: bei Fehler wird alles zurückgerollt
    print(f"OK: {path.name} eingespielt")


def check() -> None:
    queries = {
        "Tabellen (RLS an?)": """
            select c.relname, c.relrowsecurity
            from pg_class c join pg_namespace n on n.oid = c.relnamespace
            where n.nspname = 'public' and c.relkind = 'r' order by 1""",
        "Policies": "select tablename, policyname, cmd from pg_policies where schemaname = 'public' order by 1, 2",
        "Funktionen (security definer?)": """
            select n.nspname || '.' || p.proname, p.prosecdef,
                   coalesce(array_to_string(p.proconfig, ','), '') as config
            from pg_proc p join pg_namespace n on n.oid = p.pronamespace
            where n.nspname in ('public', 'private') order by 1""",
        "Ausführbar für anon": """
            select p.proname from pg_proc p join pg_namespace n on n.oid = p.pronamespace
            where n.nspname = 'public' and has_function_privilege('anon', p.oid, 'execute') order by 1""",
        "Realtime": "select tablename from pg_publication_tables where pubname = 'supabase_realtime' order by 1",
        "Views": "select viewname from pg_views where schemaname = 'public'",
    }
    with connect() as conn:
        for title, q in queries.items():
            print(f"--- {title}")
            for row in conn.execute(q).fetchall():
                print("   ", " | ".join(str(v) for v in row))


def table_exists(conn: psycopg.Connection, name: str) -> bool:
    return conn.execute("select to_regclass(%s) is not null", (name,)).fetchone()[0]


def backup(target_root: Path) -> Path:
    stamp = dt.datetime.now().strftime("%Y-%m-%d_%H%M")
    target = target_root / stamp
    target.mkdir(parents=True, exist_ok=False)
    counts: dict[str, int] = {}
    with connect() as conn:
        for name in AUTH_TABLES + APP_TABLES:
            if not table_exists(conn, name):
                continue
            schema, table = name.split(".")
            out = target / f"{name}.csv"
            query = sql.SQL("copy (select * from {}.{}) to stdout with (format csv, header true)").format(
                sql.Identifier(schema), sql.Identifier(table))
            with open(out, "wb") as fh, conn.cursor().copy(query) as copy:
                for chunk in copy:
                    fh.write(chunk)
            counts[name] = conn.execute(
                sql.SQL("select count(*) from {}.{}").format(sql.Identifier(schema), sql.Identifier(table))
            ).fetchone()[0]
    schema_file = Path(__file__).with_name("schema.sql")
    shutil.copy2(schema_file, target / "schema.sql")
    (target / "backup.json").write_text(json.dumps({
        "project_ref": PROJECT_REF, "created": dt.datetime.now().isoformat(timespec="seconds"),
        "rows": counts,
        "restore": "schema.sql in ein leeres Projekt einspielen, dann: db.py restore <dieser Ordner>",
    }, indent=2, ensure_ascii=False), encoding="utf-8")
    # alte Sicherungen aufräumen
    old = sorted(p for p in target_root.iterdir() if p.is_dir())[:-KEEP_BACKUPS]
    for p in old:
        shutil.rmtree(p)
    print(f"OK: Backup {target} ({sum(counts.values())} Zeilen in {len(counts)} Tabellen)")
    return target


def restore(source: Path) -> None:
    """Spielt die CSV-Dateien eines Backups in ein Projekt mit eingespieltem schema.sql zurück."""
    with connect() as conn:
        conn.execute("set session_replication_role = replica")  # Trigger und FK-Prüfung während des Imports aus
        for name in AUTH_TABLES + APP_TABLES:
            csv_file = source / f"{name}.csv"
            if not csv_file.exists() or not table_exists(conn, name):
                continue
            schema, table = name.split(".")
            header = csv_file.open(encoding="utf-8").readline().strip()
            cols = sql.SQL(", ").join(sql.Identifier(c.strip('"')) for c in header.split(","))
            query = sql.SQL("copy {}.{} ({}) from stdin with (format csv, header true)").format(
                sql.Identifier(schema), sql.Identifier(table), cols)
            with conn.cursor().copy(query) as copy, open(csv_file, "rb") as fh:
                while chunk := fh.read(65536):
                    copy.write(chunk)
            print(f"   {name} zurückgespielt")
        conn.execute("set session_replication_role = origin")
    print("OK: Wiederherstellung abgeschlossen")


def main() -> None:
    if sys.stdout is None:  # pythonw (Aufgabenplanung): Ausgaben und Fehler ins Log statt ins Leere
        log_dir = Path(os.environ.get("LOCALAPPDATA", Path.home())) / "haushalts-bot"
        log_dir.mkdir(parents=True, exist_ok=True)
        sys.stdout = sys.stderr = open(log_dir / "backup.log", "a", encoding="utf-8", buffering=1)
        print(f"--- {dt.datetime.now().isoformat(timespec='seconds')} db.py {' '.join(sys.argv[1:])}")
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    cmd, args = sys.argv[1], sys.argv[2:]
    if cmd == "apply" and args:
        apply(Path(args[0]))
    elif cmd == "check":
        check()
    elif cmd == "backup":
        backup(Path(args[0]) if args else DEFAULT_BACKUP_DIR)
    elif cmd == "restore" and args:
        restore(Path(args[0]))
    else:
        sys.exit(__doc__)


if __name__ == "__main__":
    main()
