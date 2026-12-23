#!/usr/bin/env python3
"""Generate Xuyu launcher icons (adaptive foreground + legacy mipmaps) from assets/app_icon.png."""
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
SRC = ROOT / "assets" / "app_icon.png"
RES = ROOT / "Xuyu" / "app" / "src" / "main" / "res"

src = Image.open(SRC).convert("RGBA")
side = min(src.size)
if src.size != (side, side):
    src = src.crop(((src.width - side) // 2, (src.height - side) // 2,
                    (src.width + side) // 2, (src.height + side) // 2))

# Adaptive icon foreground: 108dp canvas, artwork at 76dp centered (fills the visible mask).
for dpi, px in {"mdpi": 108, "hdpi": 162, "xhdpi": 216, "xxhdpi": 324, "xxxhdpi": 432}.items():
    out_dir = RES / f"drawable-{dpi}"
    out_dir.mkdir(parents=True, exist_ok=True)
    canvas = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    art_px = round(px * 76 / 108)
    art = src.resize((art_px, art_px), Image.LANCZOS)
    off = (px - art_px) // 2
    canvas.paste(art, (off, off))
    canvas.save(out_dir / "ic_launcher_foreground.png", optimize=True)

# Legacy mipmaps for launchers/tools that read bitmap icons directly.
for dpi, px in {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}.items():
    out_dir = RES / f"mipmap-{dpi}"
    out_dir.mkdir(parents=True, exist_ok=True)
    icon = src.resize((px, px), Image.LANCZOS)
    icon.save(out_dir / "ic_launcher.png", optimize=True)
    # Circular round icon with 2x supersampling for smooth edges.
    ss = 4
    mask = Image.new("L", (px * ss, px * ss), 0)
    ImageDraw.Draw(mask).ellipse((0, 0, px * ss - 1, px * ss - 1), fill=255)
    mask = mask.resize((px, px), Image.LANCZOS)
    round_icon = Image.new("RGBA", (px, px), (0, 0, 0, 0))
    round_icon.paste(icon, (0, 0), mask)
    round_icon.save(out_dir / "ic_launcher_round.png", optimize=True)

# In-app header/loading logo (drawable-nodpi).
logo_dir = RES / "drawable-nodpi"
logo_dir.mkdir(parents=True, exist_ok=True)
src.resize((512, 512), Image.LANCZOS).save(logo_dir / "app_logo.png", optimize=True)

print("icons generated")
