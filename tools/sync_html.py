#!/usr/bin/env python3
"""
Kopiert die Web-App (eine HTML-Datei) in die Android-App und stellt sie auf lokale Schriften um.

Benutzung (aus dem Projektordner):
    python3 tools/sync_html.py                       # nimmt iqraa_ki_assistent.html aus dem Projektordner
    python3 tools/sync_html.py C:/pfad/zur/datei.html

Was passiert:
  1. Die HTML-Datei wird nach app/src/main/assets/index.html kopiert.
  2. Der Google-Fonts-Link wird entfernt und durch fonts/fonts.css ersetzt (Schriften liegen in der App,
     die App braucht dafür kein Internet).
Sonst wird nichts verändert — die App-Logik bleibt exakt die der Web-Version.
"""
import pathlib
import re
import sys

root = pathlib.Path(__file__).resolve().parent.parent
src = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else root / "iqraa_ki_assistent.html"
dst = root / "app" / "src" / "main" / "assets" / "index.html"

if not src.exists():
    sys.exit(f"Datei nicht gefunden: {src}\nGib den Pfad zur HTML-Datei als Argument an.")

html = src.read_text(encoding="utf-8")

html, n_links = re.subn(r'<link[^>]+fonts\.(?:googleapis|gstatic)\.com[^>]*>\s*', "", html)
local = '<link rel="stylesheet" href="fonts/fonts.css">'
if local not in html:
    if "</head>" not in html:
        sys.exit("Kein </head> gefunden — ist das wirklich die Iqraa-HTML-Datei?")
    html = html.replace("</head>", "    " + local + "\n</head>", 1)

dst.parent.mkdir(parents=True, exist_ok=True)
dst.write_text(html, encoding="utf-8")
print(f"OK  {src.name} → {dst.relative_to(root)}  ({len(html) / 1048576:.2f} MB, {n_links} Google-Fonts-Link(s) ersetzt)")
