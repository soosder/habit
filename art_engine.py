#!/usr/bin/env python3
"""Dopamin-Paradise Art Engine.

Generiert täglich (oder auf Knopfdruck) ein Bild aus art/prompts.json:
1. Gemini Image API (GEMINI_API_KEY)
2. Fallback: OpenRouter Image-Modell (OPENROUTER_API_KEY)

Speichert nach assets/art/<id>.png, aktualisiert art_manifest.json
und art/prompts.json (status). Optionaler Git-Push via AUTO_GIT_PUSH.
"""

from __future__ import annotations

import argparse
import base64
import json
import os
import subprocess
import sys
import urllib.error
import urllib.request
from datetime import datetime
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent
PROMPTS_PATH = BASE_DIR / "art" / "prompts.json"
MANIFEST_PATH = BASE_DIR / "art_manifest.json"
ART_DIR = BASE_DIR / "assets" / "art"
ANCHORS_PATH = BASE_DIR / "ui_anchors.json"

try:  # optional: .env laden, falls vorhanden (python-dotenv)
    from dotenv import load_dotenv
    load_dotenv(BASE_DIR / ".env")
except Exception:  # noqa: BLE001 - dotenv ist optional
    pass

API_TIMEOUT = int(os.environ.get("API_TIMEOUT", "60"))
AUTO_GIT_PUSH = os.environ.get("AUTO_GIT_PUSH", "False").strip().lower() in {"1", "true", "yes", "on"}

GEMINI_API_KEY = (os.environ.get("GEMINI_API_KEY") or os.environ.get("GOOGLE_API_KEY") or "").strip()
GEMINI_IMAGE_MODELS = [
    os.environ.get("GEMINI_IMAGE_MODEL") or os.environ.get("GEMINI_MODEL") or "gemini-2.5-flash-image",
    "gemini-2.0-flash-preview-image-generation",
]
OPENROUTER_API_KEY = os.environ.get("OPENROUTER_API_KEY", "").strip()
OPENROUTER_IMAGE_MODEL = os.environ.get("OPENROUTER_IMAGE_MODEL") or os.environ.get("OPENROUTER_MODEL") or "google/gemini-2.5-flash-image-preview"
OPENROUTER_SITE_URL = os.environ.get("OPENROUTER_SITE_URL", "https://dopamine-paradise.local")
OPENROUTER_APP_NAME = os.environ.get("OPENROUTER_APP_NAME", "Dopamin Paradise Art Engine")

try:  # optional: Postprocessing-Modul (Pillow)
    from art_postprocess import merged_anchor, postprocess_image, load_config
except Exception:  # noqa: BLE001 - ohne Pillow/Modul bleibt Rohbild
    merged_anchor = postprocess_image = load_config = None


def now_iso() -> str:
    return datetime.now().astimezone().isoformat(timespec="seconds")


def atomic_write_json(path: Path, data) -> None:
    tmp = path.with_suffix(path.suffix + ".tmp")
    with tmp.open("w", encoding="utf-8") as fh:
        json.dump(data, fh, ensure_ascii=False, indent=2)
        fh.write("\n")
    tmp.replace(path)


def load_json(path: Path, default):
    try:
        with path.open("r", encoding="utf-8") as fh:
            return json.load(fh)
    except (FileNotFoundError, json.JSONDecodeError, OSError):
        return default


def http_json(url: str, payload: dict, headers: dict | None = None, timeout: int = API_TIMEOUT, method: str = "POST"):
    data = json.dumps(payload).encode("utf-8") if payload is not None else None
    req = urllib.request.Request(
        url,
        data=data,
        headers={"Content-Type": "application/json", "User-Agent": "dopamine-paradise-art/1.0", **(headers or {})},
        method=method,
    )
    with urllib.request.urlopen(req, timeout=timeout) as resp:
        return json.loads(resp.read().decode("utf-8"))


def gemini_generate_image(prompt: str) -> bytes | None:
    if not GEMINI_API_KEY:
        return None
    url_base = "https://generativelanguage.googleapis.com/v1beta/models"
    payload = {
        "contents": [{"parts": [{"text": prompt}]}],
        "generationConfig": {"responseModalities": ["TEXT", "IMAGE"]},
    }
    for model in GEMINI_IMAGE_MODELS:
        if not model:
            continue
        try:
            data = http_json(
                f"{url_base}/{model}:generateContent",
                payload,
                headers={"x-goog-api-key": GEMINI_API_KEY},
            )
            parts = data.get("candidates", [{}])[0].get("content", {}).get("parts", [])
            for part in parts:
                inline = part.get("inlineData") or part.get("inline_data")
                if inline and inline.get("data"):
                    return base64.b64decode(inline["data"])
            print(f"[gemini] {model}: keine Bild-Daten in Antwort")
        except Exception as exc:  # noqa: BLE001
            print(f"[gemini] {model} fehlgeschlagen: {exc}")
    return None


def openrouter_generate_image(prompt: str) -> bytes | None:
    if not OPENROUTER_API_KEY:
        return None
    payload = {
        "model": OPENROUTER_IMAGE_MODEL,
        "messages": [{"role": "user", "content": prompt}],
        "modalities": ["image", "text"],
    }
    try:
        data = http_json(
            "https://openrouter.ai/api/v1/chat/completions",
            payload,
            headers={
                "Authorization": f"Bearer {OPENROUTER_API_KEY}",
                "HTTP-Referer": OPENROUTER_SITE_URL,
                "X-Title": OPENROUTER_APP_NAME,
            },
        )
        message = data.get("choices", [{}])[0].get("message", {})
        images = message.get("images") or []
        for img in images:
            url = (img.get("image_url") or {}).get("url", "")
            if url.startswith("data:") and "," in url:
                return base64.b64decode(url.split(",", 1)[1])
        # Fallback: content als data-url
        content = message.get("content")
        if isinstance(content, str) and content.startswith("data:") and "," in content:
            return base64.b64decode(content.split(",", 1)[1])
        print("[openrouter] keine Bild-Daten in Antwort")
    except Exception as exc:  # noqa: BLE001
        print(f"[openrouter] fehlgeschlagen: {exc}")
    return None


def maybe_git_push(files: list[str]) -> list[str]:
    if not AUTO_GIT_PUSH:
        return []
    messages = []
    commands = [
        ["git", "rev-parse", "--is-inside-work-tree"],
        ["git", "add", *files],
        ["git", "diff", "--cached", "--quiet"],
        ["git", "commit", "-m", f"chore: art drop {datetime.now().strftime('%Y-%m-%d')}"],
        ["git", "push"],
    ]
    for cmd in commands:
        try:
            result = subprocess.run(cmd, cwd=BASE_DIR, capture_output=True, text=True, timeout=60, check=False)
        except (OSError, subprocess.TimeoutExpired) as exc:
            messages.append(f"git {' '.join(cmd[:2])} fehlgeschlagen: {exc}")
            break
        if result.returncode != 0 and cmd[:2] != ["git", "diff"]:
            messages.append(f"git {' '.join(cmd[:3])} fehlgeschlagen: {(result.stderr or result.stdout).strip()[:300]}")
            if cmd[:2] == ["git", "rev-parse"]:
                break
    return messages


def generate_one(job: dict, style: str) -> tuple[bytes | None, str | None]:
    prompt = f"{style}\n\n{job['prompt']}"
    img = gemini_generate_image(prompt)
    if img:
        return img, "gemini"
    img = openrouter_generate_image(prompt)
    if img:
        return img, "openrouter"
    return None, None


def run(only_id: str | None, count: int) -> int:
    prompts = load_json(PROMPTS_PATH, {"style": "", "jobs": []})
    manifest = load_json(MANIFEST_PATH, {})
    style = prompts.get("style", "")
    jobs = prompts.get("jobs", [])
    ART_DIR.mkdir(parents=True, exist_ok=True)

    pending = [j for j in jobs if j.get("status") != "done" and (only_id is None or j.get("id") == only_id)]
    if not pending:
        print("[ok] keine ausstehenden Art-Jobs")
        return 0

    made = 0
    for job in pending[: max(1, count)]:
        jid = job["id"]
        print(f"[art] generiere '{jid}' …")
        img, provider = generate_one(job, style)
        if img is None:
            job["status"] = "failed"
            job["last_error"] = "keine API lieferte ein Bild (Keys prüfen?)"
            job["last_attempt"] = now_iso()
            print(f"[art] '{jid}' fehlgeschlagen")
            continue
        out = ART_DIR / f"{jid}.png"
        out.write_bytes(img)
        if load_config is not None:
            anchor_cfg = merged_anchor(load_config(ANCHORS_PATH), jid, job.get("target"))
            if anchor_cfg.get("target_width") or anchor_cfg.get("aspect_ratio"):
                try:
                    postprocess_image(out, anchor=anchor_cfg)
                    print(f"[art] '{jid}' postprocessed (anchor)")
                except Exception as exc:  # noqa: BLE001
                    print(f"[art] '{jid}' Postprocessing fehlgeschlagen: {exc}")
        manifest[jid] = {
            "file": f"assets/art/{jid}.png",
            "url": f"https://soosder.github.io/habit/assets/art/{jid}.png",
            "target": job.get("target", "misc"),
            "rarity": job.get("rarity"),
            "prompt": job.get("prompt", ""),
            "provider": provider,
            "created_at": now_iso(),
        }
        job["status"] = "done"
        job["provider"] = provider
        job["created_at"] = manifest[jid]["created_at"]
        print(f"[art] '{jid}' fertig via {provider} ({len(img)} bytes)")
        made += 1

    atomic_write_json(PROMPTS_PATH, prompts)
    atomic_write_json(MANIFEST_PATH, manifest)

    git_messages = maybe_git_push(
        ["art/prompts.json", "art_manifest.json", "assets/art"]
    )
    print(f"[ok] art_engine: {made} Bild(er) erstellt")
    for msg in git_messages:
        print(f"[git] {msg}")
    return 0


def main() -> int:
    parser = argparse.ArgumentParser(description="Dopamin Paradise Art Engine")
    parser.add_argument("--id", help="nur diesen Job generieren")
    parser.add_argument("--count", type=int, default=1, help="max. Bilder pro Lauf (default 1)")
    args = parser.parse_args()
    return run(args.id, args.count)


if __name__ == "__main__":
    sys.exit(main())
