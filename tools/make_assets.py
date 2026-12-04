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
PREVIEW_DIR = REPO_ROOT / "tools" / "previews"

# Unified artisanal palette (RGBA)
PALETTE = {
    ".": (0, 0, 0, 0),            # transparent
    # Warm oak wood (outline -> dark -> mid -> light -> highlight)
    "o": (59, 40, 24, 255),       # #3B2818 dark umber outline (never pure black)
    "w": (107, 73, 42, 255),      # #6B492A dark oak grain / shadow
    "W": (146, 104, 62, 255),     # #92683E mid oak
    "l": (179, 134, 86, 255),     # #B38656 light oak grain
    "h": (205, 165, 114, 255),    # #CDA572 oak highlight bevel
    # Unbleached linen canvas
    "c": (232, 223, 206, 255),    # #E8DFCE warm linen
    "C": (219, 208, 187, 255),    # #DBD0BB linen weave shade
    "s": (189, 174, 148, 255),    # #BDAE94 linen inner shadow
    "t": (240, 233, 219, 255),    # #F0E9DB linen top-left highlight
    # Earthy paint pigments
    "b": (132, 169, 186, 255),    # #84A9BA dusty sky blue
    "B": (106, 144, 164, 255),    # #6A90A4 deeper sky
    "y": (232, 193, 112, 255),    # #E8C170 warm ochre sun / paint
    "Y": (204, 159, 78, 255),     # #CC9F4E deeper ochre
    "g": (109, 140, 84, 255),     # #6D8C54 sage hill / paint
    "G": (82, 110, 64, 255),      # #526E40 deep moss hill
    "r": (176, 86, 66, 255),      # #B05642 terracotta paint
    "R": (144, 64, 48, 255),      # #904030 deeper terracotta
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


def save_png(img: Image.Image, rel_path: str) -> Path:
    out = ASSETS_DIR / rel_path
    out.parent.mkdir(parents=True, exist_ok=True)
    img.save(out, format="PNG")
    print(f"Generated {out.relative_to(REPO_ROOT)} ({img.size[0]}x{img.size[1]})")
    return out


def make_mod_icon() -> Image.Image:
    """
    16x16 logical pixel-art easel + framed canvas with warm landscape, scaled x8 -> 128x128.
    Reworked per user feedback:
    - Thicker, symmetric oak easel legs.
    - Clean wooden ledge under the canvas (removed stray red/blue pixels).
    - No text; crisp silhouette at 32x32, 64x64, and 128x128.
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
        ".ohsGGgGGgGGGwo.",
        ".oowwwwwwwwwwwo.",
        ".ooohhhhhhhhwoo.",
        ".ooWWWWWWWWWWoo.",
        "..ooWWo..oWWoo..",
        "..oWho....oWho..",
        ".oWho......oWho.",
        ".ooo........ooo.",
    ]
    icon = render_grid(grid, scale=8)
    save_png(icon, "icon.png")
    return icon


def make_blank_canvas_item() -> Image.Image:
    """16x16 Blank Canvas: simple wooden stretcher bars with unbleached woven linen."""
    grid = [
        "................",
        ".oooooooooooooo.",
        ".ohllllllllllwo.",
        ".olsttttttttcwo.",
        ".olscCcCccCcswo.",
        ".olstcCccCcCswo.",
        ".olsCccCccCcswo.",
        ".olscCccCcCcswo.",
        ".olsCccCccCcswo.",
        ".olscCccCccCswo.",
        ".olsCccCccCcswo.",
        ".olscCccCcCcswo.",
        ".olsssssssssswo.",
        ".owWWWWWWWWWWwo.",
        ".oooooooooooooo.",
        "................",
    ]
    img = render_grid(grid)
    save_png(img, "textures/item/blank_canvas.png")
    return img


def make_custom_painting_item() -> Image.Image:
    """
    16x16 Custom Painting: instantly distinguishable from Blank Canvas at 16x16!
    Gallery oak frame + painted landscape hint (dusty blue sky, ochre sun, rolling sage/moss hill).
    """
    grid = [
        "oooooooooooooooo",
        "ohhhhhhhhhhhhhwo",
        "ohlWWWWWWWWWWlwo",
        "ohWooooooooooWwo",
        "ohWoBBbbbybBWoWo",
        "ohWobbbbyybBWoWo",
        "ohWobbbbbbbbWoWo",
        "ohWobbbbgggGWoWo",
        "ohWoggGggggGWoWo",
        "ohWoGGgGGrGGWoWo",
        "ohWoGGGGGGGGWoWo",
        "ohWooooooooooWwo",
        "ohwWWWWWWWWWWwwo",
        "owwwwwwwwwwwwwwo",
        "oooooooooooooooo",
        "................",
    ]
    # Normalize right inner frame column cleanly (16 chars each)
    grid = [
        "oooooooooooooooo",
        "ohhhhhhhhhhhhhwo",
        "ohlWWWWWWWWWWlwo",
        "ohWooooooooooWwo",
        "ohWoBBbbybbBoWwo",
        "ohWobbbyybbboWwo",
        "ohWobbbbbbbboWwo",
        "ohWobbbbggGBoWwo",
        "ohWoggGggggGoWwo",
        "ohWoGGgGGrGGoWwo",
        "ohWoGGGGGGGGoWwo",
        "ohWooooooooooWwo",
        "ohwWWWWWWWWWWwwo",
        "owwwwwwwwwwwwwwo",
        "oooooooooooooooo",
        "................",
    ]
    img = render_grid(grid)
    save_png(img, "textures/item/custom_painting.png")
    return img


def make_easel_textures() -> tuple[Image.Image, Image.Image]:
    """
    16x16 artisanal oak wood grain & organic paint-smeared shelf textures for the Easel block.
    Reworked per user feedback:
    - easel_wood.png: crisp directional vertical wood grain fibers in 3 oak tones (no blotchy dirt spots).
    - easel_shelf.png: organic, varied-size overlapping paint smears & dabs over wood grain (no uniform grid).
    """
    wood_grid = [
        "hWllWlWWwWllWlWw",
        "hWllWlWWwWllWlWw",
        "hWlWWlWwwWllWWlw",
        "hWlWWlWWwWlWWllw",
        "hWllWWlWwWllWlWw",
        "hWllWlWWwWllWlWw",
        "hWlWWlWWwWlWWlWw",
        "hWWlWlWwwWllWWlw",
        "hWllWlWWwWllWlWw",
        "hWllWWlWwWlWWllw",
        "hWlWWlWWwWllWlWw",
        "hWllWlWwwWllWlWw",
        "hWllWlWWwWlWWlWw",
        "hWlWWlWWwWllWWlw",
        "hWllWlWWwWllWlWw",
        "wwwwwwwwwwwwwwww",
    ]
    shelf_grid = [
        "hhhhhhhhhhhhhhhw",
        "hWllWlWWwWllWlWw",
        "hWrrRWWggGWlWWlw",
        "hrrRRrWgggGWWyYw",
        "hWrrrRWWggWyyyYw",
        "hWlRWWbBWgWWyyWw",
        "hWllWbbBWWllWlWw",
        "hWllWbbbBWlWWlWw",
        "hWlWWlbbWrrlWWlw",
        "hWllWlWWwRrlWlWw",
        "hWllWWlWwWllWlWw",
        "hWlWWlWWwWggWlWw",
        "hWllWlWwwWgGWlWw",
        "hWllWlWWwWlWWlWw",
        "hWlWWlWWwWllWWlw",
        "wwwwwwwwwwwwwwww",
    ]
    wood = render_grid(wood_grid)
    shelf = render_grid(shelf_grid)
    save_png(wood, "textures/block/easel_wood.png")
    save_png(shelf, "textures/block/easel_shelf.png")
    return wood, shelf


def make_painting_frame_texture() -> Image.Image:
    """16x16 oak frame & backplank texture for CustomPaintingEntity with directional wood grain."""
    grid = [
        "ohhhhhhhhhhhhhwo",
        "ohlWWWWWWWWWWlwo",
        "ohWwwwwwwwwwwWwo",
        "ohWwWllWWwWlwWwo",
        "ohWwWllWWwWlwWwo",
        "ohWwWlWWwwWlwWwo",
        "ohWwWllWWwWlwWwo",
        "ohWwWllWWwWlwWwo",
        "ohWwWlWWwwWlwWwo",
        "ohWwWllWWwWlwWwo",
        "ohWwWllWWwWlwWwo",
        "ohWwWlWWwwWlwWwo",
        "ohWwWllWWwWlwWwo",
        "ohWwwwwwwwwwwWwo",
        "ohwWWWWWWWWWWwwo",
        "owwwwwwwwwwwwwwo",
    ]
    img = render_grid(grid)
    save_png(img, "textures/entity/painting_frame.png")
    return img


def make_preview_sheet(icon: Image.Image, blank: Image.Image, painting: Image.Image, wood: Image.Image, shelf: Image.Image) -> Path:
    """
    Visual inspection sheet:
    Row 1: Mod icon at 128x128, 64x64, 32x32, 16x16.
    Row 2: Blank Canvas, Custom Painting, Easel Wood, Easel Shelf at x8 (128x128) + actual 16x16 beside each.
    """
    PREVIEW_DIR.mkdir(parents=True, exist_ok=True)
    sheet = Image.new("RGBA", (640, 340), (42, 36, 32, 255))

    sheet.paste(icon, (20, 20), icon)
    i64 = icon.resize((64, 64), Image.Resampling.NEAREST)
    i32 = icon.resize((32, 32), Image.Resampling.NEAREST)
    i16 = icon.resize((16, 16), Image.Resampling.NEAREST)
    sheet.paste(i64, (170, 52), i64)
    sheet.paste(i32, (260, 68), i32)
    sheet.paste(i16, (320, 76), i16)

    items = [blank, painting, wood, shelf]
    x = 20
    for item in items:
        big = item.resize((128, 128), Image.Resampling.NEAREST)
        sheet.paste(big, (x, 175), big)
        sheet.paste(item, (x + 112, 310), item)
        x += 152

    out = PREVIEW_DIR / "phase2_icons_preview.png"
    sheet.save(out, format="PNG")
    print(f"Generated preview sheet: {out.relative_to(REPO_ROOT)} ({sheet.size[0]}x{sheet.size[1]})")
    return out


def main() -> None:
    icon = make_mod_icon()
    blank = make_blank_canvas_item()
    painting = make_custom_painting_item()
    wood, shelf = make_easel_textures()
    make_painting_frame_texture()
    make_preview_sheet(icon, blank, painting, wood, shelf)


if __name__ == "__main__":
    main()
