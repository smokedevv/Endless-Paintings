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
    # Muted wrought iron / pewter hardware
    "i": (94, 92, 88, 255),       # #5E5C58 dark iron
    "I": (134, 130, 124, 255),    # #86827C mid pewter
    "m": (170, 166, 158, 255),    # #AAA69E pewter highlight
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

    # Rich dark walnut trim (feet, clamp, lip, crossbars)
    dark_grid = [
        "WwwWwoWwwWwwWwoW",
        "WwwWwoWwwWwwWwoW",
        "wwWWwoWwwWwwWwoW",
        "WwwWwowwwWwwWwow",
        "WwwWwoWwwWWwWwoW",
        "WwwWwoWwwWwwWwoW",
        "wwWWwoWwwWwwWwow",
        "WwwWwoWwwWwwWwoW",
        "WwwWwowwwWwwWwoW",
        "WwwWwoWwwWWwWwoW",
        "wwWWwoWwwWwwWwoW",
        "WwwWwoWwwWwwWwow",
        "WwwWwoWwwWwwWwoW",
        "WwwWwowwwWwwWwoW",
        "wwWWwoWwwWwwWwoW",
        "oooooooooooooooo",
    ]
    metal_grid = [
        "mmmmmmmmmmmmmmmi",
        "mIIIIIIIIIIIIIIi",
        "mIIiiIIIIIiiIIIi",
        "mIIiiIIIIIiiIIIi",
        "mIIIIIIIIIIIIIIi",
        "mIIIIImmmmIIIIIi",
        "mIIIIImIImIIIIIi",
        "mIIIIImiimIIIIIi",
        "mIIIIIIIIIIIIIIi",
        "mIIIIIIIIIIIIIIi",
        "mIIiiIIIIIiiIIIi",
        "mIIiiIIIIIiiIIIi",
        "mIIIIIIIIIIIIIIi",
        "mIIIIIIIIIIIIIIi",
        "mIIIIIIIIIIIIIIi",
        "iiiiiiiiiiiiiiii",
    ]
    save_png(render_grid(dark_grid), "textures/block/easel_dark.png")
    save_png(render_grid(metal_grid), "textures/block/easel_metal.png")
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


def draw_bevel_rect(px, x0: int, y0: int, w: int, h: int, fill, light, dark, outline=None) -> None:
    for y in range(y0, y0 + h):
        for x in range(x0, x0 + w):
            px[x, y] = fill
    if outline is not None:
        for x in range(x0, x0 + w):
            px[x, y0] = outline
            px[x, y0 + h - 1] = outline
        for y in range(y0, y0 + h):
            px[x0, y] = outline
            px[x0 + w - 1, y] = outline
        x0 += 1; y0 += 1; w -= 2; h -= 2
    for x in range(x0, x0 + w - 1):
        px[x, y0] = light
    for y in range(y0, y0 + h - 1):
        px[x0, y] = light
    for x in range(x0 + 1, x0 + w):
        px[x, y0 + h - 1] = dark
    for y in range(y0 + 1, y0 + h):
        px[x0 + w - 1, y] = dark


def draw_slot(px, x0: int, y0: int) -> None:
    """18x18 vanilla-style recessed slot in warm oak/parchment palette."""
    slot_bg = (168, 150, 126, 255)
    slot_dark = (107, 73, 42, 255)
    slot_light = (232, 223, 206, 255)
    slot_mid = (196, 179, 154, 255)
    draw_bevel_rect(px, x0, y0, 18, 18, slot_bg, slot_dark, slot_light)
    px[x0 + 17, y0] = slot_mid
    px[x0, y0 + 17] = slot_mid


def make_easel_gui_texture() -> Image.Image:
    """
    256x256 GUI atlas for EaselScreen (main panel 248x210).
    Strict pixel grid, warm oak & linen palette, handcrafted wood/linen grain, no gradients or pure black.
    """
    img = Image.new("RGBA", (256, 256), (0, 0, 0, 0))
    px = img.load()

    outline = PALETTE["o"]
    wood_dark = PALETTE["w"]
    wood_mid = PALETTE["W"]
    wood_light = PALETTE["l"]
    wood_hi = PALETTE["h"]
    panel_bg = (214, 198, 174, 255)
    panel_grain = (207, 190, 165, 255)
    panel_light = (232, 223, 206, 255)
    panel_shadow = (168, 146, 118, 255)
    linen = PALETTE["c"]
    linen_weave = PALETTE["C"]
    linen_shadow = PALETTE["s"]

    # Outer oak frame (248x210)
    draw_bevel_rect(px, 0, 0, 248, 210, wood_mid, wood_hi, wood_dark, outline)
    # Inner parchment/plaster panel (240x202)
    draw_bevel_rect(px, 4, 4, 240, 202, panel_bg, panel_light, panel_shadow, outline)

    # Subtle handcrafted parchment/linen grain (deterministic, sparse)
    for y in range(6, 204):
        for x in range(6, 242):
            if ((x * 37 + y * 73) % 19) == 0:
                px[x, y] = panel_grain

    # Subtle oak horizontal divider above player inventory (y=116..118)
    for x in range(6, 242):
        px[x, 116] = wood_dark
        px[x, 117] = wood_mid
        px[x, 118] = panel_light

    # Left column: Input slot (13, 33) -> downward arrow -> Output slot (13, 79)
    draw_slot(px, 13, 33)
    draw_slot(px, 13, 79)

    # Downward handcrafted oak arrow between input and output slots
    for y in range(55, 69):
        px[21, y] = wood_dark
        px[22, y] = wood_mid
    for dy, half_w in [(69, 4), (70, 3), (71, 2), (72, 1), (73, 0)]:
        for x in range(21 - half_w, 23 + half_w):
            px[x, dy] = wood_dark if (x == 21 - half_w or x == 22 + half_w) else wood_mid

    # Right column: Wooden gallery preview frame (x=156..240, y=18..102 -> 84x84 outer, 76x76 inner linen)
    draw_bevel_rect(px, 156, 18, 84, 84, wood_mid, wood_hi, wood_dark, outline)
    # Miter corner accents
    for i in range(1, 4):
        px[156 + i, 18 + i] = wood_dark
        px[239 - i, 18 + i] = wood_dark
        px[156 + i, 101 - i] = wood_dark
        px[239 - i, 101 - i] = wood_dark
    # Inner linen canvas (160..236, 22..98)
    draw_bevel_rect(px, 160, 22, 76, 76, linen, linen_shadow, PALETTE["t"], outline)
    for y in range(24, 96):
        for x in range(162, 234):
            if ((x + y) % 4 == 0) and ((x * 11 + y * 5) % 3 == 0):
                px[x, y] = linen_weave

    # Player inventory 3x9 slots (items at 44 + col*18, 128 + row*18 -> slot frame at -1, -1)
    for row in range(3):
        for col in range(9):
            draw_slot(px, 43 + col * 18, 127 + row * 18)

    # Player hotbar 1x9 slots (items at 44 + col*18, 186)
    for col in range(9):
        draw_slot(px, 43 + col * 18, 185)

    save_png(img, "textures/gui/easel.png")
    return img


def make_wall_placeholders() -> None:
    """32x32 pixel-art placeholders for wall painting states (loading, missing, banned, disabled)."""
    def make_linen_base() -> Image.Image:
        img = Image.new("RGBA", (32, 32), PALETTE["c"])
        px = img.load()
        for y in range(32):
            for x in range(32):
                if (x + y) % 4 == 0 and (x * 7 + y * 13) % 3 == 0:
                    px[x, y] = PALETTE["C"]
        # Subtle inner shadow border
        for i in range(32):
            px[i, 0] = PALETTE["s"]; px[0, i] = PALETTE["s"]
            px[i, 31] = PALETTE["C"]; px[31, i] = PALETTE["C"]
        return img

    # 1. Loading: 3 warm ochre/oak dots in center
    loading = make_linen_base()
    px = loading.load()
    for cx in (10, 16, 22):
        for dy in (-1, 0, 1):
            for dx in (-1, 0, 1):
                px[cx + dx, 16 + dy] = PALETTE["W"] if abs(dx) + abs(dy) <= 1 else PALETTE["s"]
    save_png(loading, "textures/entity/placeholder_loading.png")

    # 2. Missing: muted terracotta broken-frame / question mark silhouette
    missing = make_linen_base()
    px = missing.load()
    q_pixels = [
        (13, 9), (14, 8), (15, 8), (16, 8), (17, 8), (18, 9),
        (18, 10), (18, 11), (17, 12), (16, 13), (15, 14), (15, 15), (15, 16),
        (15, 19), (16, 19), (15, 20), (16, 20),
    ]
    for x, y in q_pixels:
        px[x, y] = PALETTE["r"]
        px[x + 1, y] = PALETTE["R"]
    save_png(missing, "textures/entity/placeholder_missing.png")

    # 3. Banned: muted terracotta diagonal cross inside thin frame
    banned = make_linen_base()
    px = banned.load()
    for i in range(8, 24):
        px[i, i] = PALETTE["r"]; px[i, i - 1] = PALETTE["R"]
        px[31 - i, i] = PALETTE["r"]; px[31 - i, i - 1] = PALETTE["R"]
    save_png(banned, "textures/entity/placeholder_banned.png")

    # 4. Disabled by client privacy setting: subtle closed eye / horizontal bar
    disabled = make_linen_base()
    px = disabled.load()
    for x in range(10, 22):
        px[x, 15] = PALETTE["w"]
        px[x, 16] = PALETTE["W"]
    save_png(disabled, "textures/entity/placeholder_disabled.png")


def make_ban_stick_item() -> Image.Image:
    """16x16 Admin Ban Stick: warm oak shaft with ochre ferrule & terracotta wax-seal head."""
    grid = [
        "...........ooo..",
        "..........orRro.",
        ".........orrrrro",
        ".........oRrrrRo",
        ".........ooRRoo.",
        "........oYyo....",
        ".......oWhYo....",
        "......oWho......",
        ".....oWho.......",
        "....oWho........",
        "...oWho.........",
        "..oWho..........",
        ".oWho...........",
        ".oWo............",
        ".oo.............",
        "................",
    ]
    img = render_grid(grid)
    save_png(img, "textures/item/ban_stick.png")
    return img


def make_ornate_frames() -> None:
    """
    Generate 6 ornate baroque gallery frame styles (32x32 wall entity texture + 16x16 hollow item icon).
    Inspired by classic carved gilded gallery moulding: outer bevel, carved filigree scroll band,
    corner medallions, stepped cove moulding, and inner beaded trim.
    """
    frame_palettes = {
        "oak": {
            "out": (59, 40, 24, 255),
            "dark": (107, 73, 42, 255),
            "mid": (146, 104, 62, 255),
            "light": (182, 138, 88, 255),
            "hi": (212, 172, 120, 255),
            "accent": (122, 86, 50, 255),
        },
        "dark_oak": {
            "out": (38, 24, 15, 255),
            "dark": (64, 41, 26, 255),
            "mid": (92, 60, 38, 255),
            "light": (122, 84, 54, 255),
            "hi": (152, 110, 74, 255),
            "accent": (74, 48, 30, 255),
        },
        "iron": {
            "out": (46, 48, 52, 255),
            "dark": (92, 96, 102, 255),
            "mid": (146, 152, 158, 255),
            "light": (192, 198, 204, 255),
            "hi": (230, 234, 238, 255),
            "accent": (118, 122, 128, 255),
        },
        "gold": {
            "out": (62, 39, 8, 255),
            "dark": (134, 86, 16, 255),
            "mid": (201, 142, 31, 255),
            "light": (236, 188, 62, 255),
            "hi": (255, 238, 158, 255),
            "accent": (166, 108, 20, 255),
        },
        "copper": {
            "out": (64, 34, 22, 255),
            "dark": (128, 68, 44, 255),
            "mid": (184, 104, 68, 255),
            "light": (218, 142, 98, 255),
            "hi": (242, 184, 140, 255),
            "accent": (88, 148, 126, 255),  # subtle verdigris patina in filigree recesses
        },
        "netherite": {
            "out": (28, 24, 28, 255),
            "dark": (52, 46, 52, 255),
            "mid": (78, 70, 78, 255),
            "light": (112, 102, 112, 255),
            "hi": (224, 178, 64, 255),     # museum gilded gold filigree & inner trim
            "accent": (166, 118, 28, 255),
        },
    }

    for name, p in frame_palettes.items():
        # --- 32x32 ornate wall entity texture ---
        img32 = Image.new("RGBA", (32, 32), p["dark"])
        px = img32.load()

        # Inner wood/metal backplank (6..25)
        for y in range(6, 26):
            for x in range(6, 26):
                px[x, y] = p["dark"] if ((x + (y // 4)) % 3 == 0) else p["mid"]

        # Ring 0: outer dark outline
        for i in range(32):
            px[i, 0] = p["out"]; px[i, 31] = p["out"]
            px[0, i] = p["out"]; px[31, i] = p["out"]

        # Ring 1 & 2: carved baroque filigree scroll band
        for i in range(1, 31):
            scroll_hi = (i % 3 == 1)
            scroll_mid = (i % 3 == 2)
            c_top = p["hi"] if scroll_hi else (p["light"] if scroll_mid else p["dark"])
            c_bot = p["light"] if scroll_hi else (p["accent"] if scroll_mid else p["out"])
            px[i, 1] = c_top; px[1, i] = c_top
            px[i, 30] = c_bot; px[30, i] = c_bot

            c2_top = p["light"] if (i % 2 == 0) else p["accent"]
            c2_bot = p["dark"] if (i % 2 == 0) else p["mid"]
            px[i, 2] = c2_top; px[2, i] = c2_top
            px[i, 29] = c2_bot; px[29, i] = c2_bot

        # Ring 3: bold stepped cove moulding ridge
        for i in range(3, 29):
            px[i, 3] = p["hi"]; px[3, i] = p["hi"]
            px[i, 28] = p["dark"]; px[28, i] = p["dark"]

        # Ring 4: main polished moulding face
        for i in range(4, 28):
            px[i, 4] = p["mid"]; px[4, i] = p["mid"]
            px[i, 27] = p["mid"]; px[27, i] = p["mid"]

        # Ring 5: inner beaded filigree trim & recessed lip
        for i in range(5, 27):
            bead = p["hi"] if (i % 2 == 0) else p["dark"]
            px[i, 5] = bead; px[5, i] = bead
            px[i, 26] = bead; px[26, i] = bead

        # Ornate corner medallions & 45-degree miter seams
        for cx, cy in [(1, 1), (28, 1), (1, 28), (28, 28)]:
            for dy in range(3):
                for dx in range(3):
                    px[cx + dx, cy + dy] = p["hi"] if (dx == 1 and dy == 1) else (p["light"] if (dx + dy) % 2 == 1 else p["dark"])
        for d in range(1, 6):
            px[d, d] = p["out"]
            px[31 - d, d] = p["out"]
            px[d, 31 - d] = p["out"]
            px[31 - d, 31 - d] = p["out"]

        save_png(img32, f"textures/entity/frame_{name}.png")

        # --- 16x16 hollow ornate item icon ---
        img16 = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
        ipx = img16.load()
        for y in range(1, 15):
            for x in range(1, 15):
                # Hollow center (5..10)
                if 5 <= x <= 10 and 5 <= y <= 10:
                    continue
                dist = min(x - 1, 14 - x, y - 1, 14 - y)
                if dist == 0:
                    ipx[x, y] = p["out"]
                elif dist == 1:
                    is_top_left = (x < 8 or y < 8)
                    if (x + y) % 2 == 0:
                        ipx[x, y] = p["hi"] if is_top_left else p["light"]
                    else:
                        ipx[x, y] = p["accent"] if is_top_left else p["dark"]
                elif dist == 2:
                    ipx[x, y] = p["light"] if (x < 11 and y < 11) else p["mid"]
                else:
                    ipx[x, y] = p["out"] if (x == 4 or y == 4) else p["hi"]
        # Crisp corner rosettes on 16x16 icon
        for cx, cy in [(2, 2), (13, 2), (2, 13), (13, 13)]:
            ipx[cx, cy] = p["hi"]
        save_png(img16, f"textures/item/{name}_frame.png")


def main() -> None:
    icon = make_mod_icon()
    blank = make_blank_canvas_item()
    painting = make_custom_painting_item()
    make_ban_stick_item()
    wood, shelf = make_easel_textures()
    make_painting_frame_texture()
    make_ornate_frames()
    make_easel_gui_texture()
    make_wall_placeholders()
    make_preview_sheet(icon, blank, painting, wood, shelf)


if __name__ == "__main__":
    main()
