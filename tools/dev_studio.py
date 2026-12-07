#!/usr/bin/env python3
"""Dopamin Paradise – lokales Control-Panel (Dev Studio).

Stdlib-only (http.server + subprocess + json). Start:
    python tools/dev_studio.py
    oder: start_studio.bat (Repo-Root)

Server: http://127.0.0.1:8765 (öffnet automatisch den Browser)

Bereiche:
  A) Git Status & Ein-Klick-Commit/Push (blockt Secret-Dateien)
  B) UI-Grafik generieren & einbauen (art_engine.py + art_postprocess.py,
     Review-Dokumente in art_review/)
  C) Review-Queue (art_review/)
"""

from __future__ import annotations

import hashlib
import json
import re
import shutil
import subprocess
import sys
import threading
import time
import webbrowser
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from urllib.parse import parse_qs, urlparse

BASE_DIR = Path(__file__).resolve().parent.parent
PROMPTS_PATH = BASE_DIR / "art" / "prompts.json"
ASSETS_ART = BASE_DIR / "assets" / "art"
REVIEW_DIR = BASE_DIR / "art_review"
NATIVE_DIR = BASE_DIR / "native-android"
PORT = 8765

REVIEW_DIR.mkdir(exist_ok=True)

SECRET_PATTERNS = [
    r"(^|/)\.env$", r"(^|/)\.env\.", r"(^|/)secrets/", r"\.key$",
    r"\.keystore$", r"\.jks$", r"keystore\.properties$", r"\.pem$",
    r"local_secrets", r"(^|/)local\.properties$",
]

# laufende/vergangene Generierungen: key -> {"logs": [...], "done": bool}
GENERATIONS: dict[str, dict] = {}
GEN_LOCK = threading.Lock()


def run_git(*args: str) -> subprocess.CompletedProcess:
    return subprocess.run(
        ["git", *args], cwd=BASE_DIR, capture_output=True, text=True,
        timeout=120, check=False,
    )


def git_status_short() -> str:
    return run_git("status", "--short").stdout


def git_diff_stat() -> str:
    return run_git("diff", "--stat", "HEAD").stdout or run_git("diff", "--stat").stdout


def status_has_secrets(status_text: str) -> list[str]:
    hits = []
    for line in status_text.splitlines():
        path = line[3:] if len(line) > 3 else line
        path = path.strip().strip('"')
        if Path(path).name == ".env.example":
            continue
        for pat in SECRET_PATTERNS:
            if re.search(pat, path):
                hits.append(path)
                break
    return hits


def collect_elements() -> list[dict]:
    """Sammelt .markable(...)-IDs aus Kotlin-Dateien + ui_anchors.json-Slots."""
    elements: dict[str, dict] = {}
    if NATIVE_DIR.exists():
        for kt in NATIVE_DIR.rglob("*.kt"):
            try:
                text = kt.read_text(encoding="utf-8", errors="replace")
            except OSError:
                continue
            rel = str(kt.relative_to(BASE_DIR)).replace("\\", "/")
            for m in re.finditer(r'markable\("([^"]+)"', text):
                elements.setdefault(m.group(1), {"id": m.group(1), "source": rel})
    anchors_path = BASE_DIR / "ui_anchors.json"
    if anchors_path.exists():
        try:
            cfg = json.loads(anchors_path.read_text(encoding="utf-8"))
            for a in cfg.get("anchors", []):
                sid = a.get("slot_id")
                if sid:
                    elements.setdefault(f"anchor:{sid}", {
                        "id": f"anchor:{sid}",
                        "source": "ui_anchors.json",
                        "target": a.get("target_width"),
                    })
        except (json.JSONDecodeError, OSError):
            pass
    return sorted(elements.values(), key=lambda e: e["id"])


def safe_name(text: str, limit: int = 60) -> str:
    slug = re.sub(r"[^A-Za-z0-9]+", "_", text).strip("_")
    digest = hashlib.sha1(text.encode("utf-8")).hexdigest()[:6]
    return f"{slug[: limit - 7]}_{digest}" if slug else f"element_{digest}"


def append_review_doc(element_id: str, wish: str, png_name: str, job_id: str) -> Path:
    stamp = time.strftime("%Y-%m-%d %H:%M:%S")
    md = REVIEW_DIR / f"review_{safe_name(element_id)}.md"
    md.write_text(
        f"""# Review: `{element_id}`

- **UI-Element:** `{element_id}`
- **Grafik-Datei:** `art_review/{png_name}`
- **Art-Job:** `{job_id}`
- **Grafikwunsch:** {wish}
- **Erstellt:** {stamp}

## Was Devin damit machen soll

- Die Grafik auf **Gesamtbild, Stil und Kontrast** prüfen.
- **Einpassung im Screen** kontrollieren (Maße laut `ui_anchors.json` /
  `art_postprocess.py`,-safe_padding, content_scale).
- Bei Bedarf **feinjustieren** (Prompt-Anpassung oder Postprocessing).
- Nach bestandener Prüfung dieses Dokument als **erledigt markieren**
  und die Datei aufräumen.

## Was Devin damit NICHT machen soll

- **Keine** unaufgefragten Änderungen an Spiellogik, `core/`,
  `modules/`, `.markable(...)`-IDs oder anderen UI-Elementen.
- **Keine** Secrets/API-Keys in Dateien, Commits oder Logs.
- Keine Änderungen an `AppUpdater`, SharedPreferences-Keys
  (`state_v1`, `art_manifest_v1`) oder bestehenden UI-Abläufen.
""",
        encoding="utf-8",
    )
    return md


def refresh_review_queue() -> None:
    rows = []
    for f in sorted(REVIEW_DIR.iterdir()):
        if f.suffix.lower() in {".png", ".jpg", ".jpeg", ".webp"}:
            doc = REVIEW_DIR / f"review_{f.stem}.md"
            status = "offen" if doc.exists() else "ohne-doc"
            mtime = time.strftime("%Y-%m-%d %H:%M", time.localtime(f.stat().st_mtime))
            rows.append(f"| `{f.name}` | `{f.stem}` | {mtime} | {status} |")
    queue = REVIEW_DIR / "REVIEW_QUEUE.md"
    queue.write_text(
        "# Art Review Queue\n\n"
        "| Grafik | Element | Erstellt | Status |\n"
        "|---|---|---|---|\n" + ("\n".join(rows) if rows else "| – | – | – | – |")
        + "\n",
        encoding="utf-8",
    )


def generate_art(job_key: str, element_id: str, wish: str) -> None:
    logs: list[str] = []

    def log(msg: str) -> None:
        logs.append(f"[{time.strftime('%H:%M:%S')}] {msg}")

    try:
        # 1) Job in art/prompts.json anlegen (idempotent pro job_key)
        prompts = json.loads(PROMPTS_PATH.read_text(encoding="utf-8"))
        job_prompt = (
            f"UI-Grafik für App-Element. Element-Referenz: {element_id}. "
            f"Grafik soll als Icon/Illustration in ein rundes UI-Element passen, "
            f"keine Text-Einbettung. Motiv: {wish}"
        )
        jobs = prompts.setdefault("jobs", [])
        jobs[:] = [j for j in jobs if j.get("id") != job_key]
        jobs.append({
            "id": job_key,
            "target": "ui_element",
            "prompt": job_prompt,
            "status": "pending",
        })
        PROMPTS_PATH.write_text(
            json.dumps(prompts, ensure_ascii=False, indent=2) + "\n",
            encoding="utf-8",
        )
        log(f"Art-Job '{job_key}' in art/prompts.json angelegt")

        # 2) Art-Pipeline aufrufen (Gemini → OpenRouter-Fallback intern)
        log("Starte art_engine.py …")
        proc = subprocess.run(
            [sys.executable, "art_engine.py", "--id", job_key, "--count", "1"],
            cwd=BASE_DIR, capture_output=True, text=True, timeout=600,
        )
        logs.extend((proc.stdout or "").splitlines())
        if proc.stderr:
            logs.extend(proc.stderr.splitlines()[-5:])
        log(f"art_engine.py beendet (exit {proc.returncode})")

        # 3) Ergebnis nach art_review/ kopieren + Review-Doc
        png = ASSETS_ART / f"{job_key}.png"
        if png.exists():
            safe = safe_name(element_id)
            dest = REVIEW_DIR / f"{safe}.png"
            shutil.copy2(png, dest)
            append_review_doc(element_id, wish, dest.name, job_key)
            refresh_review_queue()
            log(f"Grafik abgelegt: art_review/{dest.name}")
            log(f"Review-Doc: art_review/review_{safe}.md")
        else:
            log("Keine Grafik erzeugt (API-Keys/Provider prüfen)")
    except Exception as exc:  # noqa: BLE001
        log(f"Fehler: {exc}")
    finally:
        with GEN_LOCK:
            GENERATIONS[job_key]["logs"] = logs
            GENERATIONS[job_key]["done"] = True


PAGE = """<!doctype html>
<html lang="de"><head><meta charset="utf-8"><title>Dev Studio</title>
<style>
body{background:#0b1020;color:#f4f7ff;font-family:system-ui,sans-serif;margin:0;padding:24px}
h1{color:#ffd166}h2{color:#67e8f9;margin-top:32px}
.card{background:#131a33;border:1px solid #ffffff22;border-radius:16px;padding:16px;margin:12px 0}
input,textarea,select{background:#0b1020;color:#fff;border:1px solid #ffffff33;border-radius:8px;padding:8px;width:100%;box-sizing:border-box}
button{background:#ff5fa2;color:#fff;border:0;border-radius:10px;padding:10px 18px;font-weight:700;cursor:pointer;margin-top:8px}
button.sec{background:#67e8f9;color:#07111f}
pre{background:#0b1020;border-radius:8px;padding:10px;overflow:auto;max-height:280px;font-size:12px}
table{border-collapse:collapse;width:100%}td,th{border-bottom:1px solid #ffffff22;padding:6px;text-align:left;font-size:13px}
img.prev{width:96px;height:96px;object-fit:contain;background:#0b1020;border-radius:8px}
.small{color:#aab4d0;font-size:12px}
</style></head><body>
<h1>Dev Studio</h1>

<h2>A) Git Status & Push</h2>
<div class="card">
<pre id="gitstat">lade…</pre>
<input id="msg" placeholder="Commit-Message">
<button onclick="commitPush()">Commit &amp; Push</button>
<button class="sec" onclick="syncPush()">Sync &amp; Push (pull --rebase)</button>
<pre id="gitout"></pre>
</div>

<h2>B) UI-Grafik generieren</h2>
<div class="card">
<label class="small">Element (markable-ID / Anker)</label>
<input id="element" list="elements" placeholder="z. B. DopamineApp.kt:123 | ...">
<datalist id="elements"></datalist>
<label class="small">Grafik-Motiv / Stil</label>
<textarea id="wish" rows="2" placeholder="z. B. goldene Schatzkiste, Pixar-Style, neon"></textarea>
<button onclick="generate()">Grafik generieren &amp; einbauen</button>
<pre id="genlog">Log erscheint hier…</pre>
</div>

<h2>C) Review-Queue (art_review/)</h2>
<div class="card"><div id="review">lade…</div></div>

<script>
async function j(u,o){const r=await fetch(u,o);return r.json()}
async function refreshGit(){const d=await j('/api/git');document.getElementById('gitstat').textContent=d.status+'\\n\\n'+d.diff}
async function refreshElements(){const d=await j('/api/elements');document.getElementById('elements').innerHTML=d.map(e=>'<option value="'+e.id+'">').join('')}
async function refreshReview(){const d=await j('/api/review');
 if(!d.length){document.getElementById('review').innerHTML='<i>Keine Grafiken in art_review/</i>';return}
 document.getElementById('review').innerHTML='<table><tr><th></th><th>Datei</th><th>Element</th><th>Doc</th></tr>'+
 d.map(f=>'<tr><td><img class="prev" src="/art_review/'+f+'"></td><td>'+f+'</td><td class="small">'+f.replace(/\\.(png|jpg|jpeg|webp)$/i,'')+'</td><td><a style="color:#67e8f9" href="/art_review/review_'+f.replace(/\\.(png|jpg|jpeg|webp)$/i,'')+'.md" target="_blank">md</a></td></tr>').join('')+'</table>'}
async function syncPush(){const out=document.getElementById('gitout');out.textContent='syncing…';
 const d=await j('/api/sync',{method:'POST'});out.textContent=d.output;refreshGit()}
async function commitPush(){const msg=document.getElementById('msg').value.trim();if(!msg)return alert('Message fehlt');
 const d=await j('/api/commit',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({message:msg})});
 document.getElementById('gitout').textContent=d.output;refreshGit()}
let pollTimer=null;
async function generate(){const element=document.getElementById('element').value.trim();const wish=document.getElementById('wish').value.trim();
 if(!element||!wish)return alert('Element und Motiv nötig');
 const d=await j('/api/generate',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({element:element,wish:wish})});
 document.getElementById('genlog').textContent='Job: '+d.job+'\\n';
 clearInterval(pollTimer);pollTimer=setInterval(async()=>{const l=await j('/api/log?job='+d.job);
  document.getElementById('genlog').textContent=l.logs.join('\\n');
  if(l.done){clearInterval(pollTimer);refreshReview()}},1500)}
refreshGit();refreshElements();refreshReview();
</script></body></html>"""


class Handler(BaseHTTPRequestHandler):
    def _send(self, body: bytes, ctype: str = "text/html; charset=utf-8", code: int = 200):
        self.send_response(code)
        self.send_header("Content-Type", ctype)
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def _json(self, obj, code: int = 200):
        self._send(json.dumps(obj, ensure_ascii=False).encode("utf-8"),
                   "application/json; charset=utf-8", code)

    def _body(self) -> dict:
        try:
            n = int(self.headers.get("Content-Length", "0"))
            return json.loads(self.rfile.read(n) or b"{}")
        except (ValueError, json.JSONDecodeError):
            return {}

    def do_GET(self):
        url = urlparse(self.path)
        path = url.path
        if path == "/":
            self._send(PAGE.encode("utf-8"))
        elif path == "/api/git":
            self._json({"status": git_status_short(), "diff": git_diff_stat()})
        elif path == "/api/elements":
            self._json(collect_elements())
        elif path == "/api/review":
            files = [f.name for f in sorted(REVIEW_DIR.iterdir())
                     if f.suffix.lower() in {".png", ".jpg", ".jpeg", ".webp"}]
            self._json(files)
        elif path == "/api/log":
            job = parse_qs(url.query).get("job", [""])[0]
            with GEN_LOCK:
                g = GENERATIONS.get(job, {"logs": [], "done": False})
            self._json({"logs": g["logs"], "done": g["done"]})
        elif path.startswith("/art_review/"):
            name = Path(path).name
            f = REVIEW_DIR / name
            if f.is_file():
                ctype = {".png": "image/png", ".jpg": "image/jpeg",
                         ".jpeg": "image/jpeg", ".webp": "image/webp",
                         ".md": "text/plain; charset=utf-8"}.get(
                             f.suffix.lower(), "application/octet-stream")
                self._send(f.read_bytes(), ctype)
            else:
                self._send(b"not found", "text/plain", 404)
        else:
            self._send(b"not found", "text/plain", 404)

    def do_POST(self):
        url = urlparse(self.path)
        if url.path == "/api/commit":
            msg = str(self._body().get("message", "")).strip()
            if not msg:
                self._json({"ok": False, "output": "Keine Message"}, 400)
                return
            status = git_status_short()
            secrets = status_has_secrets(status)
            if secrets:
                self._json({"ok": False, "output":
                            "BLOCKIERT: Secret-Dateien im Status:\n" +
                            "\n".join(secrets)})
                return
            outs = []
            for cmd in (["add", "-A"], ["commit", "-m", msg], ["push"]):
                r = run_git(*cmd)
                outs.append(f"$ git {' '.join(cmd)}\n{r.stdout}{r.stderr}".rstrip())
                if r.returncode != 0:
                    break
            self._json({"ok": True, "output": "\n\n".join(outs)})
        elif url.path == "/api/sync":
            outs = []
            r = run_git("fetch", "origin")
            outs.append(f"$ git fetch origin\n{r.stdout}{r.stderr}".rstrip())
            r = run_git("pull", "--rebase", "origin", "main")
            outs.append(f"$ git pull --rebase origin main\n{r.stdout}{r.stderr}".rstrip())
            if r.returncode != 0:
                # Rebase-Konflikt? Sauber abbrechen, nichts ueberschreiben
                in_rebase = run_git("rev-parse", "--verify", "REBASE_HEAD",
                                    ).returncode == 0
                if in_rebase:
                    outs.append("Rebase-Konflikt erkannt – 'git rebase --abort' …")
                    status = run_git("status", "--porcelain").stdout
                    conflicts = [l for l in status.splitlines()
                                 if l[:2] in {"UU", "AA", "DD", "AU", "UA", "DU", "UD"}]
                    r2 = run_git("rebase", "--abort")
                    outs.append(f"$ git rebase --abort\n{r2.stdout}{r2.stderr}".rstrip())
                    outs.append("Konflikt-Dateien (unveraendert, manuell pruefen):\n" +
                                ("\n".join(conflicts) if conflicts else "(keine alk)"))
                outs.append("Abbruch: pull fehlgeschlagen, push nicht ausgefuehrt.")
                self._json({"ok": False, "output": "\n\n".join(outs)})
                return
            r = run_git("push")
            outs.append(f"$ git push\n{r.stdout}{r.stderr}".rstrip())
            self._json({"ok": r.returncode == 0, "output": "\n\n".join(outs)})
        elif url.path == "/api/generate":
            body = self._body()
            element = str(body.get("element", "")).strip()
            wish = str(body.get("wish", "")).strip()
            if not element or not wish:
                self._json({"ok": False, "error": "element und wish nötig"}, 400)
                return
            job_key = "ui_" + hashlib.sha1(
                f"{element}|{wish}".encode("utf-8")).hexdigest()[:10]
            with GEN_LOCK:
                GENERATIONS[job_key] = {"logs": [], "done": False}
            threading.Thread(
                target=generate_art, args=(job_key, element, wish),
                daemon=True,
            ).start()
            self._json({"ok": True, "job": job_key})
        else:
            self._send(b"not found", "text/plain", 404)

    def log_message(self, *args):  # still
        pass


def main() -> int:
    server = ThreadingHTTPServer(("127.0.0.1", PORT), Handler)
    url = f"http://127.0.0.1:{PORT}"
    print(f"[dev_studio] läuft auf {url}  (Strg+C zum Beenden)")
    webbrowser.open(url)
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    return 0


if __name__ == "__main__":
    sys.exit(main())
