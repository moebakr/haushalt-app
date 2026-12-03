"""Telegram-Brücke des Haushalts-Bots.

Holt Nachrichten per Long-Polling von Telegram (kein offener Port, kein Tunnel nötig),
schreibt Sprachnachrichten lokal mit faster-whisper ab und gibt alles an den
n8n-Workflow "Haushalt-Bot" auf 127.0.0.1 weiter. Dessen Antwort geht zurück an Telegram.

Start über bot\\start-bot.ps1 (setzt BOT_WEBHOOK_SECRET). Der Telegram-Token kommt aus dem
Windows-Anmeldeinformationsspeicher (pc-manager / telegram-bot-token) und wird nie geloggt.
Logs: %LOCALAPPDATA%\\haushalts-bot\\bridge.log (nur Metadaten, keine Nachrichtentexte).
"""
from __future__ import annotations

import json
import logging
import os
import sys
import tempfile
import time
from logging.handlers import RotatingFileHandler
from pathlib import Path

import requests

PCM_SCRIPTS = r"C:\Users\Moe\PC-Manager\scripts"
N8N_WEBHOOK = os.environ.get("HAUSHALT_N8N_WEBHOOK", "http://127.0.0.1:5678/webhook/haushalt-bot")
MAX_VOICE_SECONDS = 180
LOG_DIR = Path(os.environ.get("LOCALAPPDATA", tempfile.gettempdir())) / "haushalts-bot"

HELP_TEXT = (
    "Hallo! Ich trage für deinen Haushalt ein, was fehlt, und merke mir Einkäufe.\n"
    "Beispiele: „Milch ist alle“, „Ich hab bei Lidl 23,40 € bezahlt“, „Was steht auf der Liste?“\n"
    "Zum Verbinden: App › Mehr › Telegram verbinden, dann /start und den Code schicken.\n\n"
    "مرحباً! أضيف إلى قائمة المنزل ما ينقص وأسجل المشتريات.\n"
    "أمثلة: «نحتاج أرز وزيت»، «دفعت 23,40 يورو في ليدل»، «ماذا في القائمة؟»\n"
    "للربط: التطبيق › المزيد › ربط تيليجرام، ثم أرسل ‎/start‎ مع الرمز."
)
ERROR_TEXT = "Da ist gerade etwas schiefgelaufen, bitte gleich nochmal. / حدث خطأ، حاول مرة أخرى بعد قليل."
OFFLINE_TEXT = "Der Bot ist gerade nicht aktiv. / البوت غير نشط حالياً."

log = logging.getLogger("bridge")
_secrets: list[str] = []


def redact(value: object) -> str:
    text = str(value)
    for s in _secrets:
        if s:
            text = text.replace(s, "***")
    return text


def setup_logging() -> None:
    LOG_DIR.mkdir(parents=True, exist_ok=True)
    handler = RotatingFileHandler(LOG_DIR / "bridge.log", maxBytes=1_000_000, backupCount=3, encoding="utf-8")
    handler.setFormatter(logging.Formatter("%(asctime)s %(levelname)s %(message)s"))
    log.addHandler(handler)
    log.addHandler(logging.StreamHandler(sys.stdout))
    log.setLevel(logging.INFO)


def load_telegram_token() -> str:
    sys.path.insert(0, PCM_SCRIPTS)
    from pcm_secrets import get_secret  # noqa: E402

    return get_secret("telegram-bot-token")


class Telegram:
    def __init__(self, token: str) -> None:
        self._api = f"https://api.telegram.org/bot{token}/"
        self._files = f"https://api.telegram.org/file/bot{token}/"
        self._http = requests.Session()

    def call(self, method: str, **params):
        wait = int(params.get("timeout", 0))
        resp = self._http.post(self._api + method, json=params, timeout=wait + 20)
        data = resp.json()
        if not data.get("ok"):
            raise RuntimeError(f"Telegram {method}: {data.get('error_code')} {data.get('description')}")
        return data["result"]

    def download(self, file_id: str, target: Path) -> None:
        info = self.call("getFile", file_id=file_id)
        with self._http.get(self._files + info["file_path"], timeout=60, stream=True) as resp:
            resp.raise_for_status()
            with open(target, "wb") as fh:
                for chunk in resp.iter_content(65536):
                    fh.write(chunk)

    def send(self, chat_id: int, text: str) -> None:
        for start in range(0, max(len(text), 1), 4000):
            self.call("sendMessage", chat_id=chat_id, text=text[start:start + 4000])


class Transcriber:
    """faster-whisper, zuerst auf der Grafikkarte, sonst auf der CPU. Lädt das Modell erst bei Bedarf."""

    def __init__(self) -> None:
        self.model_name = os.environ.get("WHISPER_MODEL", "large-v3")
        self._model = None
        self._device = None

    def _load(self, device: str):
        from faster_whisper import WhisperModel

        log.info("Lade Whisper-Modell %s auf %s", self.model_name, device)
        self._model = WhisperModel(self.model_name, device=device, compute_type="int8")
        self._device = device

    def _run(self, path: Path) -> str:
        segments, info = self._model.transcribe(str(path), vad_filter=True, beam_size=5)
        text = " ".join(s.text.strip() for s in segments).strip()
        log.info("Transkribiert: %.1f s Audio, Sprache %s (%.2f), Gerät %s",
                 info.duration, info.language, info.language_probability, self._device)
        return text

    def transcribe(self, path: Path) -> str:
        if self._model is None:
            try:
                self._load("cuda")
            except Exception as exc:  # keine CUDA-Bibliotheken: CPU
                log.warning("GPU nicht nutzbar (%s), nehme CPU", type(exc).__name__)
                self._load("cpu")
        try:
            return self._run(path)
        except Exception as exc:
            if self._device != "cuda":
                raise
            log.warning("GPU-Lauf fehlgeschlagen (%s), wechsle auf CPU", redact(exc)[:200])
            self._load("cpu")
            return self._run(path)


def ask_n8n(payload: dict, secret: str) -> str | None:
    resp = requests.post(N8N_WEBHOOK, json=payload, headers={"x-bot-secret": secret}, timeout=150)
    if resp.status_code == 404:
        log.error("n8n-Webhook nicht gefunden: Workflow 'Haushalt-Bot' ist nicht aktiv")
        return None
    resp.raise_for_status()
    return (resp.json() or {}).get("reply") or ""


def handle(msg: dict, tg: Telegram, whisper: Transcriber, secret: str) -> None:
    chat = msg.get("chat", {})
    sender = msg.get("from", {})
    if chat.get("type") != "private" or sender.get("is_bot"):
        return
    chat_id = chat["id"]
    kind = "text"

    if "text" in msg:
        text = msg["text"].strip()
        if text.lower() in ("/start", "/hilfe", "/help"):
            tg.send(chat_id, HELP_TEXT)
            return
    elif "voice" in msg or "audio" in msg:
        media = msg.get("voice") or msg.get("audio")
        if media.get("duration", 0) > MAX_VOICE_SECONDS:
            tg.send(chat_id, "Die Sprachnachricht ist zu lang (max. 3 Minuten). / الرسالة الصوتية طويلة جداً.")
            return
        tg.call("sendChatAction", chat_id=chat_id, action="typing")
        with tempfile.TemporaryDirectory(prefix="haushalt-voice-") as tmp:
            audio = Path(tmp) / "voice.ogg"
            tg.download(media["file_id"], audio)
            text = whisper.transcribe(audio)
        if not text:
            tg.send(chat_id, "Ich habe nichts verstanden. / لم أفهم شيئاً.")
            return
        kind = "voice"
    else:
        tg.send(chat_id, "Ich verstehe Text- und Sprachnachrichten. / أفهم الرسائل النصية والصوتية.")
        return

    tg.call("sendChatAction", chat_id=chat_id, action="typing")
    payload = {
        "telegram_user_id": sender["id"],
        "chat_id": chat_id,
        "first_name": sender.get("first_name", ""),
        "text": text,
        "kind": kind,
    }
    started = time.monotonic()
    reply = ask_n8n(payload, secret)
    log.info("Nachricht von %s (%s, %d Zeichen) in %.1f s beantwortet",
             sender["id"], kind, len(text), time.monotonic() - started)
    if reply is None:
        tg.send(chat_id, OFFLINE_TEXT)
        return
    if kind == "voice":
        reply = f"„{text}“\n\n{reply}"
    tg.send(chat_id, reply or "OK")


def main() -> int:
    setup_logging()
    secret = os.environ.get("BOT_WEBHOOK_SECRET", "")
    if not secret:
        log.error("BOT_WEBHOOK_SECRET fehlt: bitte über bot\\start-bot.ps1 starten")
        return 2
    try:
        token = load_telegram_token()
    except KeyError as exc:
        log.error("%s", exc)
        return 2
    _secrets.extend([token, secret])

    tg = Telegram(token)
    whisper = Transcriber()
    me = tg.call("getMe")
    log.info("Brücke läuft als @%s, leite weiter an %s", me.get("username"), N8N_WEBHOOK)

    offset = None
    while True:
        try:
            updates = tg.call("getUpdates", offset=offset, timeout=50, allowed_updates=["message"])
        except Exception as exc:
            log.warning("getUpdates fehlgeschlagen: %s", redact(exc)[:300])
            time.sleep(5)
            continue
        for update in updates:
            offset = update["update_id"] + 1
            msg = update.get("message")
            if not msg:
                continue
            try:
                handle(msg, tg, whisper, secret)
            except Exception as exc:
                log.error("Fehler bei Nachricht %s: %s", update["update_id"], redact(exc)[:300])
                try:
                    tg.send(msg["chat"]["id"], ERROR_TEXT)
                except Exception:
                    pass


if __name__ == "__main__":
    sys.exit(main())
