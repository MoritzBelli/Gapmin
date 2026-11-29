#!/usr/bin/env python3
"""Render the Gapmin launcher icon ("Watch G") for Android and the web favicon.

The SVG below is the single source of truth. Needs `rsvg-convert` (librsvg) on PATH.
Run from anywhere: python3 scripts/make_icons.py
"""
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "android/app/src/main/res"
FAVICON = ROOT / "web/public/favicon.svg"

BG = "#0B0D12"
STRAP = "#1A1E27"
CASE = "#2A303C"
MINT = "#2EF2C9"
LIME = "#B6FF3B"

# Artwork in a 512 x 512 design space: round watch with strap stubs, an open G inside
# whose crossbar points to the core (data comes home, nothing leaves the device).
ART = f"""
<rect x="196" y="44" width="120" height="90" rx="22" fill="{STRAP}"/>
<rect x="196" y="378" width="120" height="90" rx="22" fill="{STRAP}"/>
<circle cx="256" cy="256" r="150" fill="{BG}" stroke="{CASE}" stroke-width="16"/>
<path d="M319.6 192.4 A90 90 0 1 0 346 256 L292 256" fill="none" stroke="{MINT}"
      stroke-width="30" stroke-linecap="round" stroke-linejoin="round"/>
<circle cx="256" cy="256" r="14" fill="{LIME}"/>
"""

# Adaptive icon: 108dp canvas, the watch face (outer edge Ø316 units) is 64dp wide so it
# stays inside the 66dp safe zone; the straps run off the visible mask on purpose.
SCALE = 64 / 316
ADAPTIVE = f'<g transform="translate(54 54) scale({SCALE:.5f}) translate(-256 -256)">{ART}</g>'


def svg(view_box, body):
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="{view_box}">{body}</svg>'


FOREGROUND = svg("0 0 108 108", ADAPTIVE)
# Legacy icons show the visible 72dp centre of the adaptive canvas.
def masked(shape):
    return svg(
        "18 18 72 72",
        f'<defs><clipPath id="m">{shape}</clipPath></defs>'
        f'<g clip-path="url(#m)"><rect x="18" y="18" width="72" height="72" fill="{BG}"/>{ADAPTIVE}</g>',
    )


SQUIRCLE = '<rect x="18" y="18" width="72" height="72" rx="16"/>'
LEGACY = masked(SQUIRCLE)
ROUND = masked('<circle cx="54" cy="54" r="36"/>')
WEB = masked(SQUIRCLE)


def render(svg_text, size, out):
    subprocess.run(
        ["rsvg-convert", "-w", str(size), "-h", str(size), "-o", str(out)],
        input=svg_text.encode(), check=True,
    )


dens = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
for name, f in dens.items():
    d = RES / f"mipmap-{name}"
    d.mkdir(parents=True, exist_ok=True)
    render(LEGACY, int(48 * f), d / "ic_launcher.png")
    render(ROUND, int(48 * f), d / "ic_launcher_round.png")
    render(FOREGROUND, int(108 * f), d / "ic_launcher_foreground.png")

(RES / "values/ic_launcher_background.xml").write_text(
    '<?xml version="1.0" encoding="utf-8"?>\n<resources>\n'
    f'    <color name="ic_launcher_background">{BG}</color>\n</resources>\n'
)
FAVICON.write_text(WEB + "\n")
print("icons written")
