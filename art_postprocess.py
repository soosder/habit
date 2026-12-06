#!/usr/bin/env python3
"""Dopamin-Paradise Art Postprocessing.

Schneidet, skaliert und polstert generierte Grafiken anhand der
Anker-Werte aus ui_anchors.json (target_width, target_height,
aspect_ratio, safe_padding, content_scale).

Nutzung:
    python art_postprocess.py <bild.png> [--anchor <slot_id>] [--config ui_anchors.json]

Oder als Modul aus art_engine.py:
    from art_postprocess import postprocess_image, find_anchor
"""

from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

BASE_DIR = Path(__file__).resolve().parent
DEFAULT_CONFIG = BASE_DIR / "ui_anchors.json"


def load_config(path: Path) -> dict:
    try:
        return json.loads(path.read_text(encoding="utf-8"))
    except (FileNotFoundError, json.JSONDecodeError, OSError):
        return {"defaults": {}, "anchors": []}


def find_anchor(config: dict, slot_id: str) -> dict | None:
    """Sucht Anker per slot_id; fällt auf target-basierten Fallback zurück."""
    for anchor in config.get("anchors", []):
        if anchor.get("slot_id") == slot_id:
            return anchor
    return None


def merged_anchor(config: dict, slot_id: str, job_target: str | None = None) -> dict:
    """Liefert Anker-Werte mit klarer Priorität:
    1) exakter slot_id-Treffer (spezifisch, z. B. crate_common)
    2) job_target als Fallback (allgemein, z. B. crate)
    3) defaults als Basis (werden zuerst geladen, Anker überschreiben)."""
    merged = dict(config.get("defaults", {}))
    anchor = find_anchor(config, slot_id)
    if anchor is None and job_target:
        for candidate in config.get("anchors", []):
            if candidate.get("slot_id") == job_target:
                anchor = candidate
                break
    if anchor:
        merged.update({k: v for k, v in anchor.items() if v is not None})
    return merged


def postprocess_image(input_path: Path, output_path: Path | None = None,
                      anchor: dict | None = None) -> Path:
    """Zuschneiden (auf aspect_ratio), skalieren (target_*, content_scale,
    safe_padding) und speichern. Gibt den Ausgabepfad zurück."""
    from PIL import Image

    cfg = anchor or {}
    target_w = int(cfg.get("target_width", 0) or 0)
    target_h = int(cfg.get("target_height", 0) or 0)
    aspect = float(cfg.get("aspect_ratio", 0) or 0)
    padding = float(cfg.get("safe_padding", 0) or 0)
    scale = float(cfg.get("content_scale", 1.0) or 1.0)

    img = Image.open(input_path)
    img.load()

    # 1) Auf Ziel-Seitenverhältnis zuschneiden (center crop)
    if aspect and aspect > 0:
        w, h = img.size
        current = w / h
        if current > aspect:  # zu breit -> Seiten abschneiden
            new_w = int(h * aspect)
            left = (w - new_w) // 2
            img = img.crop((left, 0, left + new_w, h))
        elif current < aspect:  # zu hoch -> oben/unten abschneiden
            new_h = int(w / aspect)
            top = (h - new_h) // 2
            img = img.crop((0, top, w, top + new_h))

    # 2) Auf content_scale * target_* skalieren
    if target_w > 0 and target_h > 0:
        content_w = max(1, int(target_w * scale))
        content_h = max(1, int(target_h * scale))
        img = img.resize((content_w, content_h), Image.LANCZOS)

        # 3) Auf target_* zentriert einbetten, safe_padding als Rand
        if padding > 0:
            pad_x = int(target_w * padding)
            pad_y = int(target_h * padding)
            inner_w = max(1, target_w - 2 * pad_x)
            inner_h = max(1, target_h - 2 * pad_y)
            img = img.resize((inner_w, inner_h), Image.LANCZOS)
            canvas = Image.new("RGB", (target_w, target_h), (11, 16, 32))
            canvas.paste(img, ((target_w - inner_w) // 2, (target_h - inner_h) // 2))
            img = canvas
        else:
            canvas = Image.new("RGB", (target_w, target_h), (11, 16, 32))
            canvas.paste(img, ((target_w - img.width) // 2, (target_h - img.height) // 2))
            img = canvas

    out = output_path or input_path
    img.save(out, format="PNG")
    return out


def main() -> int:
    parser = argparse.ArgumentParser(description="Art-Postprocessing anhand ui_anchors.json")
    parser.add_argument("image", help="Pfad zur zu verarbeitenden PNG")
    parser.add_argument("--anchor", help="slot_id des Ankers (z. B. crate_common)")
    parser.add_argument("--config", default=str(DEFAULT_CONFIG), help="Pfad zu ui_anchors.json")
    parser.add_argument("--out", help="Ausgabepfad (default: Original überschreiben)")
    parser.add_argument("--target", help="Fallback: art/prompts.json target (z. B. crate)")
    args = parser.parse_args()

    src = Path(args.image)
    if not src.exists():
        print(f"[post] Datei nicht gefunden: {src}")
        return 1

    config = load_config(Path(args.config))
    anchor = merged_anchor(config, args.anchor or src.stem, args.target)
    out = postprocess_image(src, Path(args.out) if args.out else None, anchor)
    print(f"[post] {src.name} -> {out} (anchor={args.anchor or src.stem})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
