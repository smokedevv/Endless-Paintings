#!/usr/bin/env python3
"""
Endless Paintings — Reproducible Pixel-Art Asset Generator.
Unified artisanal palette: warm oak wood, unbleached linen canvas, earthy pigments.
Strict rules:
- No gradients, no glow, no pure black (#000000) outlines.
- Crisp vanilla light-shadow bevels, consistent pixel density.
- Run `python tools/make_assets.py` from repo root to regenerate all assets.
"""

from pathlib import Path
from PIL import Image

REPO_ROOT = Path(__file__).resolve().parent.parent
ASSETS_DIR = REPO_ROOT / "src" / "main" / "resources" / "assets" / "endless_paintings"

# Unified artisanal palette (RGBA)
PALETTE = {
    ".": (0, 0, 0, 0),            # transparent
    # Warm oak wood (outline -> dark -> mid -> light -> highlight)
    "o": (59, 40, 24, 255),       # #3B2818 dark umber outline (never pure black)
    "w": (107, 73, 42, 255),      # #6B492A dark oak shadow
    "W": (146, 104, 62, 255),     # #92683E mid oak
    "l": (179, 134, 86, 255),     # #B38656 light oak
    "h": (205, 165, 114, 255),    # #CDA572 oak highlight bevel
    # Unbleached linen canvas
    "c": (232, 223, 206, 255),    # #E8DFCE warm linen
    "C": (214, 202, 180, 255),    # #D6C4B4 linen weave shade
    "s": (189, 174, 148, 255),    # #BDAE94 linen inner shadow
    # Earthy paint pigments (minimalist landscape on icon)
    "b": (132, 169, 186, 255),    # #84A9BA dusty sky blue
    "B": (106, 144, 164, 255),    # #6A90A4 deeper sky
    "y": (232, 193, 112, 255),    # #E8C170 warm ochre sun
    "g": (109, 140, 84, 255),     # #6D8C54 sage hill
    "G": (82, 110, 64, 255),      # #526E40 deep moss hill
    "r": (176, 86, 66, 255),      # #B05642 terracotta paint dab / roof
    "m": (166, 162, 152, 255),    # #A6A298 pewter brush ferrule
}


def render_grid(grid: list[str], scale: int = 1) -> Image.Image:
    h = len(grid)
    w = len(grid[0])
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    px = img.load()
    for y, row in enumerate(grid):
        assert len(row) == w, f"Row {y} length {len(row)} != {w}"
        for x, ch in enumerate(row):
            px[x, y] = PALETTE[ch]
    if scale > 1:
        img = img.resize((w * scale, h * scale), Image.Resampling.NEAREST)
    return img


def make_mod_icon() -> None:
    """
    16x16 pixel-art easel + framed canvas with a warm landscape, scaled x8 -> 128x128.
    No text; high silhouette clarity at 32x32 and 64x64.
    """
    grid = [
        "......oooo......",
        "......oWho......",
        "..oooooooooooo..",
        ".oohhhhhhhhhwwo.",
        ".ohsBBbbybbBBwo.",
        ".ohsbbbyybBbbwo.",
        ".ohsbbbbbggbbwo.",
        ".ohsgggGgggggwo.",
        ".ohsGGgGGrGGGwo.",
        ".oowwwwwwwwwwwo.",
        ".ooohhhhhhhhwoo.",
        "..ooWWmroWWWoo..",
        "...oWho..oWho...",
        "..oWho....oWho..",
        "..oWo......oWo..",
        "..oo........oo..",
    ]
    icon = render_grid(grid, scale=8)
    out_path = ASSETS_DIR / "icon.png"
    out_path.parent.mkdir(parents=True, exist_ok=True)
    icon.save(out_path, format="PNG")
    print(f"Generated {out_path.relative_to(REPO_ROOT)} ({icon.size[0]}x{icon.size[1]})")


def main() -> None:
    make_mod_icon()


if __name__ == "__main__":
    main()
