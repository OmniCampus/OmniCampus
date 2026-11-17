"""Converts a Markdown report (with Mermaid diagrams) to PDF with headless Chromium.

    python3 docs/tools/md2pdf.py docs/productSPECS.md [output.pdf]

Markdown and Mermaid are rendered in the browser (marked and mermaid, loaded from jsDelivr),
so an internet connection is needed. Chromium is taken from $CHROME, the PATH, or the
Playwright browser cache (~/.cache/ms-playwright), which the project's E2E tests already install.
"""
import glob
import html
import json
import os
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

CSS = """
@page { size: A4; margin: 20mm 18mm 20mm 18mm; }
body { font-family: "Calibri", "Carlito", "Liberation Sans", Arial, sans-serif; font-size: 10.5pt;
       line-height: 1.4; color: #1a1a1a; }
h1 { font-size: 22pt; margin: 0 0 6pt; color: #1f3864; }
h2 { font-size: 15pt; color: #1f3864; border-bottom: 1px solid #1f3864; padding-bottom: 2pt;
     margin-top: 18pt; break-after: avoid; }
h3 { font-size: 12.5pt; color: #2f5496; margin-top: 14pt; break-after: avoid; }
h4 { font-size: 11pt; color: #2f5496; margin-top: 12pt; break-after: avoid; }
p, li { orphans: 3; widows: 3; }
table { border-collapse: collapse; width: 100%; margin: 6pt 0 10pt; font-size: 9pt; break-inside: auto; }
tr { break-inside: avoid; }
th, td { border: 1px solid #9aa7b8; padding: 3pt 5pt; vertical-align: top; text-align: left; }
th { background: #dde4ee; }
code { font-family: "DejaVu Sans Mono", monospace; font-size: 8.5pt; background: #f2f4f7; padding: 0 2pt; }
pre { background: #f2f4f7; padding: 6pt; font-size: 8.5pt; overflow-wrap: anywhere; white-space: pre-wrap;
      break-inside: avoid; }
pre code { background: none; padding: 0; }
img { max-width: 100%; }
.mermaid { text-align: center; margin: 8pt 0 12pt; break-inside: avoid; }
.mermaid svg { max-width: 100% !important; height: auto; max-height: 235mm; }
hr { display: none; }
em { color: #333; }
"""

PAGE = """<!doctype html>
<html><head><meta charset="utf-8"><base href="{base}"><title>{title}</title>
<style>{css}</style>
<script src="https://cdn.jsdelivr.net/npm/marked@12.0.2/marked.min.js"></script>
<script src="https://cdn.jsdelivr.net/npm/mermaid@10.9.1/dist/mermaid.min.js"></script>
</head><body><main id="doc"></main>
<script>
const source = {source};
const renderer = new marked.Renderer();
renderer.code = (code, lang) => lang === 'mermaid'
  ? '<div class="mermaid">' + code.replace(/</g, '&lt;') + '</div>'
  : '<pre><code>' + code.replace(/&/g, '&amp;').replace(/</g, '&lt;') + '</code></pre>';
document.getElementById('doc').innerHTML = marked.parse(source, {{ renderer, gfm: true }});
// Sections flow on; only diagrams and table rows avoid page breaks.
mermaid.initialize({{ startOnLoad: false, theme: 'neutral', securityLevel: 'loose',
  flowchart: {{ htmlLabels: true, useMaxWidth: true }}, sequence: {{ useMaxWidth: true }},
  class: {{ useMaxWidth: true }}, state: {{ useMaxWidth: true }} }});
mermaid.run({{ querySelector: '.mermaid' }})
  .then(() => {{ document.title = 'READY'; }})
  .catch(e => {{ document.body.insertAdjacentHTML('afterbegin', '<p style="color:red">Mermaid error: ' + e + '</p>'); document.title = 'READY'; }});
</script></body></html>
"""


def find_chrome():
    if os.environ.get("CHROME"):
        return os.environ["CHROME"]
    # The headless shell is preferred: the full browser can hang in headless mode on some desktops.
    cache = Path.home() / ".cache" / "ms-playwright"
    found = sorted(glob.glob(str(cache / "chromium_headless_shell-*/chrome-*/chrome-headless-shell")))
    if found:
        return found[-1]
    for name in ("google-chrome", "chromium", "chromium-browser"):
        if shutil.which(name):
            return shutil.which(name)
    found = sorted(glob.glob(str(cache / "chromium-*/chrome-linux*/chrome")))
    if found:
        return found[-1]
    sys.exit("Chromium not found: set CHROME, or run the Playwright install used by the E2E tests.")


def main():
    if len(sys.argv) < 2:
        sys.exit(__doc__)
    src = Path(sys.argv[1]).resolve()
    out = Path(sys.argv[2]).resolve() if len(sys.argv) > 2 else src.with_suffix(".pdf")
    text = src.read_text(encoding="utf-8")
    title = next((line[2:].strip() for line in text.splitlines() if line.startswith("# ")), src.stem)
    page = PAGE.format(base=src.parent.as_uri() + "/", title=html.escape(title), css=CSS,
                       source=json.dumps(text).replace("</", "<\\/"))
    with tempfile.TemporaryDirectory() as tmp:
        page_file = Path(tmp) / "report.html"
        page_file.write_text(page, encoding="utf-8")
        cmd = [find_chrome(), "--headless", "--disable-gpu", "--no-sandbox", "--disable-dev-shm-usage", "--allow-file-access-from-files",
               "--no-pdf-header-footer", "--virtual-time-budget=20000", "--run-all-compositor-stages-before-draw",
               f"--user-data-dir={tmp}/profile", f"--print-to-pdf={out}", page_file.as_uri()]
        subprocess.run(cmd, check=True, capture_output=True, timeout=180)
    print(f"Wrote {out}")


if __name__ == "__main__":
    main()
