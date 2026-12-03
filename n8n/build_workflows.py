"""Erzeugt die n8n-Workflows des Haushalts-Bots als importierbare JSON-Dateien.

    .venv\\Scripts\\python.exe projects\\haushalts-app\\n8n\\build_workflows.py

Ergebnis: workflows\\haushalt-bot.json und workflows\\auto-einkaufsliste.json.
Import:   n8n import:workflow --separate --input=projects\\haushalts-app\\n8n\\workflows

Die Workflows lesen alle Zugangsdaten zur Laufzeit aus Umgebungsvariablen, die
bot\\start-bot.ps1 aus dem Windows-Anmeldeinformationsspeicher setzt:
  ANTHROPIC_API_KEY, HAUSHALT_SUPABASE_URL, HAUSHALT_SUPABASE_SERVICE_KEY,
  HAUSHALT_BOT_MODEL, BOT_WEBHOOK_SECRET
In den JSON-Dateien steht kein Secret.
"""
from __future__ import annotations

import json
import uuid
from pathlib import Path

OUT = Path(__file__).parent / "workflows"
NS = uuid.UUID("6f2b1d1e-4c1a-4d7e-9a51-2a7d3c0b9e10")  # feste IDs, damit Re-Import dieselben Knoten trifft


def nid(name: str) -> str:
    return str(uuid.uuid5(NS, name))


# ---------------------------------------------------------------------------
# Prompt und Ausgabeschema für Claude
# ---------------------------------------------------------------------------
SYSTEM_PROMPT = """You run the Telegram bot of a household app. Members of a household send short text messages or voice messages (already transcribed, so expect transcription errors) in German, Arabic or other languages. Many of them never open the app, so the bot is how they put things on the shared shopping list and report what they bought.

Turn each message into actions on the household data, then write a short reply.

Actions:
- add: put an item on the shopping list. name is the item, qty a number (1 if not said), unit a short unit such as kg, g, l, Pkg. or Stk. when the person says one.
- bought: items from the open list were bought. name must match an open list entry.
- remove: take an item off the list without buying it.
- purchase: someone paid for shopping. total is the amount in the household currency; store if mentioned; category is one of lebensmittel, drogerie, haushalt, sonstiges.
- switch_household: only when the person clearly names another of their households. household is that household's exact name from <context>. Put it first, because later actions go to the active household.

How to name items: when the message means an item that is already in known_items or open_list, reuse that exact spelling, even if the person used another language. Otherwise keep the item in the language the person used, written the way it appears on a shopping list (German nouns capitalised).

Do not invent items, amounts, prices or stores. If a message is unclear, return no actions and ask one short question. Questions such as "what is on the list?" or "how much did we spend this month?" get an answer from <context> and no actions.

reply: write in the member's language (language field: de German, ar Arabic, en English); if the message is clearly in another language, answer in that one. One to three short sentences of plain text, no Markdown, no emoji. Say what you changed and in which household."""

OUTPUT_SCHEMA = {
    "type": "object",
    "properties": {
        "actions": {
            "type": "array",
            "items": {
                "type": "object",
                "properties": {
                    "type": {"type": "string", "enum": ["add", "bought", "remove", "purchase", "switch_household"]},
                    "name": {"type": "string"},
                    "qty": {"type": "number"},
                    "unit": {"type": "string"},
                    "total": {"type": "number"},
                    "store": {"type": "string"},
                    "category": {"type": "string", "enum": ["lebensmittel", "drogerie", "haushalt", "sonstiges"]},
                    "household": {"type": "string"},
                },
                "required": ["type"],
                "additionalProperties": False,
            },
        },
        "reply": {"type": "string"},
    },
    "required": ["actions", "reply"],
    "additionalProperties": False,
}

# Code-Knoten: bauen die Anfrage und lesen die Antwort. Sie greifen nicht auf $env zu.
BUILD_REQUEST_JS = """const ctx = $input.first().json;
const msg = $('Telegram-Bridge').first().json.body;
const context = {
  member: ctx.display_name,
  language: ctx.language,
  active_household: ctx.active_household,
  households: ctx.households,
  open_list: ctx.open_list,
  known_items: ctx.known_items,
  month_spent: ctx.month_spent,
  today: new Date().toISOString().slice(0, 10),
};
const kind = msg.kind === 'voice' ? 'voice message, transcribed' : 'text message';
const user = '<context>\\n' + JSON.stringify(context) + '\\n</context>\\n\\n'
  + '<message from="' + String(ctx.display_name).replace(/"/g, '') + '" kind="' + kind + '">\\n'
  + String(msg.text || '').slice(0, 4000) + '\\n</message>';
return [{ json: { request: {
  max_tokens: 4000,
  system: SYSTEM_PROMPT,
  output_config: { effort: 'low', format: { type: 'json_schema', schema: OUTPUT_SCHEMA } },
  messages: [{ role: 'user', content: user }],
} } }];"""

READ_ANSWER_JS = """const res = $input.first().json;
const msg = $('Telegram-Bridge').first().json.body;
const block = (res.content || []).find((c) => c.type === 'text');
let out = null;
if (block && res.stop_reason !== 'refusal' && res.stop_reason !== 'max_tokens') {
  try { out = JSON.parse(block.text); } catch (e) { out = null; }
}
if (!out) {
  out = { actions: [], reply: 'Das konnte ich gerade nicht verarbeiten, bitte noch einmal schicken. / لم أستطع معالجة الرسالة، أرسلها مرة أخرى من فضلك.' };
}
return [{ json: {
  telegram_user_id: msg.telegram_user_id,
  actions: Array.isArray(out.actions) ? out.actions : [],
  reply: out.reply || 'OK',
} }];"""


def js_with_constants(code: str) -> str:
    consts = (
        "const SYSTEM_PROMPT = " + json.dumps(SYSTEM_PROMPT, ensure_ascii=False) + ";\n"
        "const OUTPUT_SCHEMA = " + json.dumps(OUTPUT_SCHEMA) + ";\n"
    )
    return consts + code


# ---------------------------------------------------------------------------
# Bausteine
# ---------------------------------------------------------------------------
# Supabase lehnt Secret Keys bei Browser-ähnlichem User-Agent ab, daher eine eigene Kennung
SUPABASE_HEADERS = {"parameters": [
    {"name": "apikey", "value": "={{ $env.HAUSHALT_SUPABASE_SERVICE_KEY }}"},
    {"name": "User-Agent", "value": "haushalts-bot-n8n"},
]}


def supabase_rpc(name: str, fn: str, body_expr: str, pos: list[int]) -> dict:
    return {
        "id": nid(name), "name": name, "type": "n8n-nodes-base.httpRequest", "typeVersion": 4.2,
        "position": pos,
        "parameters": {
            "method": "POST",
            "url": "={{ $env.HAUSHALT_SUPABASE_URL }}/rest/v1/rpc/" + fn,
            "sendHeaders": True,
            "headerParameters": SUPABASE_HEADERS,
            "sendBody": True,
            "specifyBody": "json",
            "jsonBody": "={{ " + body_expr + " }}",
            "options": {"timeout": 15000},
        },
    }


def respond(name: str, body_expr: str, pos: list[int], code: int | None = None) -> dict:
    options = {"responseCode": code} if code else {}
    return {
        "id": nid(name), "name": name, "type": "n8n-nodes-base.respondToWebhook", "typeVersion": 1.1,
        "position": pos,
        "parameters": {"respondWith": "json", "responseBody": "={{ " + body_expr + " }}", "options": options},
    }


def if_node(name: str, left: str, op: dict, right: str | None, pos: list[int]) -> dict:
    cond = {"id": nid(name + "/c"), "leftValue": left, "operator": op}
    cond["rightValue"] = right if right is not None else ""
    return {
        "id": nid(name), "name": name, "type": "n8n-nodes-base.if", "typeVersion": 2.2, "position": pos,
        "parameters": {
            "conditions": {
                "options": {"caseSensitive": True, "leftValue": "", "typeValidation": "loose", "version": 2},
                "conditions": [cond],
                "combinator": "and",
            },
            "options": {},
        },
    }


def link(*targets: str) -> dict:
    return {"main": [[{"node": t, "type": "main", "index": 0}] for t in targets]}


def branches(true_target: str, false_target: str) -> dict:
    return {"main": [[{"node": true_target, "type": "main", "index": 0}],
                     [{"node": false_target, "type": "main", "index": 0}]]}


BODY = "$('Telegram-Bridge').first().json.body"


def bot_workflow() -> dict:
    nodes = [
        {
            "id": nid("Telegram-Bridge"), "name": "Telegram-Bridge", "type": "n8n-nodes-base.webhook",
            "typeVersion": 2, "position": [0, 300], "webhookId": nid("webhook/haushalt-bot"),
            "parameters": {"httpMethod": "POST", "path": "haushalt-bot", "responseMode": "responseNode", "options": {}},
        },
        if_node("Secret ok?", "={{ $json.headers['x-bot-secret'] }}",
                {"type": "string", "operation": "equals"}, "={{ $env.BOT_WEBHOOK_SECRET }}", [220, 300]),
        respond("Abweisen", "JSON.stringify({ reply: '' })", [440, 520], code=403),
        if_node("Verknüpfungscode?", "={{ /^\\/start\\s+\\d{6}\\s*$/.test(String(" + BODY + ".text || '').trim()) }}",
                {"type": "boolean", "operation": "true", "singleValue": True}, None, [440, 300]),
        supabase_rpc("bot_link", "bot_link",
                     "JSON.stringify({ p_code: String(" + BODY + ".text).trim().split(/\\s+/)[1], "
                     "p_telegram_user_id: " + BODY + ".telegram_user_id })", [660, 120]),
        respond("Antwort Verknüpfung",
                "JSON.stringify({ reply: $json.ok "
                "? ($json.language === 'ar' ? 'تم الربط. أنت الآن في: ' + $json.household + '. أرسل لي ما ينقص، نصاً أو رسالة صوتية.' "
                ": 'Verbunden. Aktiver Haushalt: ' + $json.household + '. Schick mir einfach, was fehlt, als Text oder Sprachnachricht.') "
                ": 'Der Code ist ungültig oder abgelaufen. Hol dir in der App unter Mehr einen neuen. / الرمز غير صالح أو منتهي. اطلب رمزاً جديداً من التطبيق.' })",
                [880, 120]),
        supabase_rpc("bot_context", "bot_context",
                     "JSON.stringify({ p_telegram_user_id: " + BODY + ".telegram_user_id })", [660, 400]),
        if_node("Verknüpft?", "={{ $json.linked }}",
                {"type": "boolean", "operation": "true", "singleValue": True}, None, [880, 400]),
        respond("Antwort nicht verknüpft",
                "JSON.stringify({ reply: 'Ich kenne dich noch nicht. Öffne die Haushalts-App, tippe auf Mehr › Telegram verbinden und schick mir dann /start und den Code. "
                "/ لا أعرفك بعد. افتح تطبيق المنزل، اضغط على المزيد › ربط تيليجرام، ثم أرسل لي ‎/start‎ مع الرمز.' })",
                [1100, 560]),
        {
            "id": nid("Anfrage bauen"), "name": "Anfrage bauen", "type": "n8n-nodes-base.code", "typeVersion": 2,
            "position": [1100, 320], "parameters": {"jsCode": js_with_constants(BUILD_REQUEST_JS)},
        },
        {
            "id": nid("Claude"), "name": "Claude", "type": "n8n-nodes-base.httpRequest", "typeVersion": 4.2,
            "position": [1320, 320],
            "parameters": {
                "method": "POST",
                "url": "https://api.anthropic.com/v1/messages",
                "sendHeaders": True,
                "headerParameters": {"parameters": [
                    {"name": "x-api-key", "value": "={{ $env.ANTHROPIC_API_KEY }}"},
                    {"name": "anthropic-version", "value": "2026-10-21"},
                ]},
                "sendBody": True,
                "specifyBody": "json",
                "jsonBody": "={{ JSON.stringify(Object.assign({ model: $env.HAUSHALT_BOT_MODEL || 'claude-opus-5-5' }, $json.request)) }}",
                "options": {"timeout": 90000},
            },
        },
        {
            "id": nid("Antwort lesen"), "name": "Antwort lesen", "type": "n8n-nodes-base.code", "typeVersion": 2,
            "position": [1540, 320], "parameters": {"jsCode": READ_ANSWER_JS},
        },
        supabase_rpc("bot_apply", "bot_apply",
                     "JSON.stringify({ p_telegram_user_id: $json.telegram_user_id, p_actions: $json.actions })",
                     [1760, 320]),
        respond("Antwort senden",
                "JSON.stringify({ reply: $('Antwort lesen').first().json.reply + ($json.ok === false ? ' (Speichern fehlgeschlagen)' : '') })",
                [1980, 320]),
    ]
    connections = {
        "Telegram-Bridge": link("Secret ok?"),
        "Secret ok?": branches("Verknüpfungscode?", "Abweisen"),
        "Verknüpfungscode?": branches("bot_link", "bot_context"),
        "bot_link": link("Antwort Verknüpfung"),
        "bot_context": link("Verknüpft?"),
        "Verknüpft?": branches("Anfrage bauen", "Antwort nicht verknüpft"),
        "Anfrage bauen": link("Claude"),
        "Claude": link("Antwort lesen"),
        "Antwort lesen": link("bot_apply"),
        "bot_apply": link("Antwort senden"),
    }
    return {
        "id": "HaushaltBot00001", "name": "Haushalt-Bot (Telegram)", "active": False,
        "nodes": nodes, "connections": connections,
        "settings": {"executionOrder": "v1", "saveManualExecutions": True},
        "pinData": {}, "meta": {}, "tags": [],
    }


def auto_list_workflow() -> dict:
    nodes = [
        {
            "id": nid("Täglich 6 Uhr"), "name": "Täglich 6 Uhr", "type": "n8n-nodes-base.scheduleTrigger",
            "typeVersion": 1.2, "position": [0, 0],
            "parameters": {"rule": {"interval": [{"field": "cronExpression", "expression": "0 6 * * *"}]}},
        },
        supabase_rpc("refresh_auto_list", "refresh_auto_list", "JSON.stringify({})", [240, 0]),
    ]
    return {
        "id": "HaushaltAuto0001", "name": "Auto-Einkaufsliste (täglich)", "active": False,
        "nodes": nodes, "connections": {"Täglich 6 Uhr": link("refresh_auto_list")},
        "settings": {"executionOrder": "v1"}, "pinData": {}, "meta": {}, "tags": [],
    }


def main() -> None:
    OUT.mkdir(exist_ok=True)
    for fname, wf in (("haushalt-bot.json", bot_workflow()), ("auto-einkaufsliste.json", auto_list_workflow())):
        (OUT / fname).write_text(json.dumps(wf, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
        print("geschrieben:", OUT / fname)


if __name__ == "__main__":
    main()
