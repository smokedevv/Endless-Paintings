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
    32x32 handcrafted European beech/oak, aged walnut, artist-shelf, and antique brass textures
    for the studio 3D Easel model. Crisp vanilla pixel-art style, zero muddy blotches.
    """
    # 1. Warm honeyed studio oak/beech (32x32) with natural vertical fibers & subtle plank bevel
    wood = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    wpx = wood.load()
    wood_tones = [
        (198, 152, 98, 255),  # 0: sunlit highlight
        (181, 134, 80, 255),  # 1: warm oak light
        (162, 114, 64, 255),  # 2: oak mid
        (141, 95, 51, 255),   # 3: oak grain dark
        (114, 74, 38, 255),   # 4: deep fiber / bevel edge
    ]
    for y in range(32):
        for x in range(32):
            if x == 0 or y == 0:
                c = wood_tones[0]
            elif x == 31 or y == 31:
                c = wood_tones[4]
            else:
                # Subtle organic vertical grain waves
                wave = (x * 7 + (y // 4) * 3 + ((x * y) % 5)) % 11
                if wave in (0, 1):
                    c = wood_tones[1]
                elif wave in (2, 3, 4, 5):
                    c = wood_tones[2]
                elif wave in (6, 7, 8):
                    c = wood_tones[3]
                elif wave == 9 and (x % 4 == 1):
                    c = wood_tones[0]
                else:
                    c = wood_tones[2]
            wpx[x, y] = c
    save_png(wood, "textures/block/easel_wood.png")

    # 2. Rich aged dark walnut trim (32x32) for feet, drawer, crossbars, and clamp
    dark = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    dpx = dark.load()
    dark_tones = [
        (118, 80, 48, 255),  # 0: chamfer highlight
        (96, 62, 36, 255),   # 1: walnut light
        (78, 49, 28, 255),   # 2: walnut mid
        (61, 37, 20, 255),   # 3: walnut grain
        (44, 26, 14, 255),   # 4: deep shadow edge
    ]
    for y in range(32):
        for x in range(32):
            if x == 0 or y == 0:
                c = dark_tones[0]
            elif x == 31 or y == 31:
                c = dark_tones[4]
            else:
                grain = (x * 5 + (y // 3) * 2) % 9
                if grain in (0, 1):
                    c = dark_tones[1]
                elif grain in (2, 3, 4, 5):
                    c = dark_tones[2]
                else:
                    c = dark_tones[3]
            dpx[x, y] = c
    save_png(dark, "textures/block/easel_dark.png")

    # 3. Oiled oak paint shelf (32x32) with crisp artist pigment dabs along the ledge
    shelf = wood.copy()
    spx = shelf.load()
    # Subtle carved brush groove across the shelf
    for x in range(2, 30):
        spx[x, 12] = wood_tones[4]
        spx[x, 13] = wood_tones[3]
        spx[x, 14] = wood_tones[0]
    # Handcrafted organic pigment dabs (crimson, cobalt, ochre, viridian, cream)
    dabs = [
        (5, 6, 3, (186, 62, 52, 255), (214, 92, 76, 255)),
        (11, 5, 2, (224, 174, 62, 255), (242, 202, 98, 255)),
        (16, 7, 3, (64, 118, 168, 255), (98, 152, 198, 255)),
        (22, 6, 2, (74, 132, 72, 255), (106, 164, 98, 255)),
        (26, 8, 2, (238, 230, 214, 255), (250, 246, 236, 255)),
    ]
    for cx, cy, r, base_c, hi_c in dabs:
        for dy in range(-r, r + 1):
            for dx in range(-r, r + 1):
                if dx * dx + dy * dy <= r * r:
                    px_x, px_y = cx + dx, cy + dy
                    if 1 <= px_x < 31 and 1 <= px_y < 31:
                        spx[px_x, px_y] = hi_c if (dx < 0 and dy < 0) else base_c
    save_png(shelf, "textures/block/easel_shelf.png")

    # 4. Brushed antique brass hardware (32x32) for hinges, drawer pull, ferrules, wingnut
    metal = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    mpx = metal.load()
    brass_hi = (232, 198, 114, 255)
    brass_light = (206, 166, 78, 255)
    brass_mid = (172, 132, 54, 255)
    brass_dark = (128, 94, 34, 255)
    brass_out = (84, 58, 20, 255)
    for y in range(32):
        for x in range(32):
            if x == 0 or y == 0:
                c = brass_hi
            elif x == 31 or y == 31:
                c = brass_out
            elif x in (1, 30) or y in (1, 30):
                c = brass_dark
            else:
                sheen = (x + y) % 8
                if sheen in (0, 1):
                    c = brass_light
                elif sheen in (2, 3, 4, 5):
                    c = brass_mid
                else:
                    c = brass_dark
            mpx[x, y] = c
    # Decorative corner rivets
    for rx, ry in [(5, 5), (26, 5), (5, 26), (26, 26)]:
        mpx[rx, ry] = brass_out
        mpx[rx - 1, ry - 1] = brass_hi
    save_png(metal, "textures/block/easel_metal.png")

    return wood.resize((16, 16), Image.Resampling.NEAREST), shelf.resize((16, 16), Image.Resampling.NEAREST)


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

        # --- 32x16 seamlessly tileable horizontal baroque moulding strip (for 3D extruded wall frames) ---
        strip = Image.new("RGBA", (32, 16), p["mid"])
        spx = strip.load()
        for x in range(32):
            m = x % 8
            # Row 0: outer dark outline
            spx[x, 0] = p["out"]
            # Rows 1..4: carved repeating baroque scroll filigree (8px period, seamless!)
            spx[x, 1] = p["hi"] if m in (1, 2, 5) else (p["light"] if m in (3, 6) else p["dark"])
            spx[x, 2] = p["light"] if m in (0, 2, 4, 6) else (p["hi"] if m == 3 else p["accent"])
            spx[x, 3] = p["accent"] if m in (1, 5) else (p["light"] if m in (2, 3, 6) else p["dark"])
            spx[x, 4] = p["dark"] if m in (0, 4) else p["mid"]
            # Rows 5..6: stepped highlight ridge
            spx[x, 5] = p["hi"]
            spx[x, 6] = p["light"]
            # Rows 7..9: deep polished cove moulding
            spx[x, 7] = p["mid"]
            spx[x, 8] = p["dark"] if (x % 4 == 0) else p["mid"]
            spx[x, 9] = p["dark"]
            # Row 10: inner ridge
            spx[x, 10] = p["light"]
            # Rows 11..13: inner beaded filigree trim
            spx[x, 11] = p["hi"] if (x % 2 == 0) else p["dark"]
            spx[x, 12] = p["light"] if (x % 2 == 0) else p["accent"]
            spx[x, 13] = p["dark"]
            # Rows 14..15: recessed inner shadow lip overlapping canvas
            spx[x, 14] = p["dark"]
            spx[x, 15] = p["out"]
        save_png(strip, f"textures/entity/frame_{name}_strip.png")

        # --- 16x16 carved corner rosette medallion ---
        corner = Image.new("RGBA", (16, 16), p["mid"])
        cpx = corner.load()
        for y in range(16):
            for x in range(16):
                d = min(x, 15 - x, y, 15 - y)
                if d == 0:
                    cpx[x, y] = p["out"]
                elif d == 1:
                    cpx[x, y] = p["hi"] if (x + y) % 2 == 0 else p["dark"]
                elif d == 2:
                    cpx[x, y] = p["light"]
                elif d == 3:
                    cpx[x, y] = p["dark"]
                elif d in (4, 5):
                    cpx[x, y] = p["hi"] if ((x - 7.5) ** 2 + (y - 7.5) ** 2) < 18 else p["accent"]
                else:
                    cpx[x, y] = p["hi"] if (x in (7, 8) and y in (7, 8)) else p["light"]
        save_png(corner, f"textures/entity/frame_{name}_corner.png")


def make_unfinished_painting_item() -> Image.Image:
    """16x16 Unfinished Painting: linen canvas with half-painted sky/hills & diagonal artist brush."""
    grid = [
        "................",
        ".oooooooooooooo.",
        ".ohhhhhhhhhhhwo.",
        ".ohccccBBBBBBwo.",
        ".ohcccBBBBBbbwo.",
        ".ohccBBBBccccwo.",
        ".ohcBBgGgccccwo.",
        ".ohcgGGGgccccwo.",
        ".ohgGGggcccccwo.",
        ".ohggccrcccccwo.",
        ".ohcccrWcccccwo.",
        ".ohccrWccccccwo.",
        ".ohccccccccscwo.",
        ".owwwwwwwwwwwwo.",
        ".oooooooooooooo.",
        "................",
    ]
    extra = dict(PALETTE)
    extra["B"] = (104, 152, 198, 255)
    extra["b"] = (72, 114, 162, 255)
    extra["G"] = (106, 154, 78, 255)
    extra["g"] = (74, 114, 54, 255)
    extra["r"] = (196, 76, 62, 255)
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    px = img.load()
    for y, row in enumerate(grid):
        for x, ch in enumerate(row):
            if ch != ".":
                px[x, y] = extra[ch]
    save_png(img, "textures/item/unfinished_painting.png")
    return img


def make_paint_icons_atlas() -> Image.Image:
    """
    168x12 sprite atlas of 14 crisp 12x12 handcrafted pixel-art icons for EaselScreen Paint Studio:
    0:Brush, 1:Eraser, 2:Fill, 3:Eyedropper, 4:Line, 5:Rect, 6:Oval, 7:Spray, 8:Shade(Dodge/Burn),
    9:FillShape(filled), 10:FlipH, 11:FlipV, 12:Rotate90, 13:Smooth/Blur.
    """
    cmap = {
        ".": (0, 0, 0, 0),
        "o": (38, 26, 18, 255),      # warm dark outline
        "w": (166, 118, 68, 255),    # wood handle
        "W": (204, 158, 102, 255),   # wood highlight
        "g": (224, 188, 92, 255),    # brass / gold
        "m": (168, 178, 188, 255),   # silver / metal
        "M": (218, 224, 230, 255),   # bright highlight
        "r": (214, 68, 56, 255),     # crimson paint
        "p": (236, 158, 172, 255),   # eraser pink
        "P": (250, 206, 214, 255),   # eraser pink hi
        "b": (76, 154, 224, 255),    # cobalt blue paint
        "B": (132, 196, 248, 255),   # sky blue highlight
        "c": (245, 239, 230, 255),   # cream white
        "d": (86, 70, 56, 255),      # shadow / dark
    }
    icons = [
        # 0: Brush
        [
            ".........o..",
            "........oWo.",
            ".......oWwo.",
            "......oWwo..",
            ".....oWwo...",
            "....oggo....",
            "...oMmo.....",
            "..oroo......",
            ".orRo.......",
            ".oro........",
            "..o.........",
            "............",
        ],
        # 1: Eraser
        [
            "............",
            ".....oooo...",
            "....oPPppo..",
            "...oPPppppo.",
            "..oMcppppo..",
            ".oMMccppo...",
            ".oMcccco....",
            "..oMcco.....",
            "...ooo......",
            "..cccccc....",
            "............",
            "............",
        ],
        # 2: Fill bucket
        [
            "....oo......",
            "...oMMo.....",
            "..oM..Mo....",
            ".oMmmmmMo...",
            ".ommmmmmMb..",
            "..ommmmmbBo.",
            "...ommmobBo.",
            "....oo..bbo.",
            ".........bo.",
            "........bBo.",
            ".........o..",
            "............",
        ],
        # 3: Eyedropper
        [
            ".......oo...",
            "......oPPo..",
            ".....oPppo..",
            "....ooopo...",
            "...oMmooo...",
            "..oMcco.....",
            ".oMcco......",
            ".occo.......",
            ".obo........",
            ".bBo........",
            "..o.........",
            "............",
        ],
        # 4: Line
        [
            "........ggg.",
            "........gMg.",
            ".......cggg.",
            "......cM....",
            ".....cM.....",
            "....cM......",
            "...cM.......",
            "..cM........",
            ".gggc.......",
            ".gMg........",
            ".ggg........",
            "............",
        ],
        # 5: Rect
        [
            "............",
            ".ggccccccgg.",
            ".gM......Mg.",
            ".c........c.",
            ".c........c.",
            ".c........c.",
            ".c........c.",
            ".c........c.",
            ".gM......Mg.",
            ".ggccccccgg.",
            "............",
            "............",
        ],
        # 6: Oval
        [
            "............",
            "...cccccc...",
            "..cM....Mc..",
            ".c........c.",
            ".c........c.",
            ".c........c.",
            ".c........c.",
            ".c........c.",
            "..cM....Mc..",
            "...cccccc...",
            "............",
            "............",
        ],
        # 7: Spray
        [
            ".B..b.......",
            "...B..b.....",
            ".b...B.oo...",
            "..B...oMMo..",
            ".....oMggMo.",
            ".....ombbmo.",
            ".....omBBmo.",
            ".....ombbmo.",
            ".....ombbmo.",
            ".....ommmmo.",
            "......oooo..",
            "............",
        ],
        # 8: Shade (Dodge / Burn)
        [
            "....oooo....",
            "..ooMMddoo..",
            ".oMMMddddoo.",
            ".oMMMdddddo.",
            "oMMMMdddddo.",
            "oMMMMdddddo.",
            "oMMMMdddddo.",
            ".oMMMdddddo.",
            ".oMMMddddoo.",
            "..ooMMddoo..",
            "....oooo....",
            "............",
        ],
        # 9: Shape Fill ON (filled gold square)
        [
            "............",
            ".oooooooooo.",
            ".oggggggggo.",
            ".ogMMMMMMgo.",
            ".oggggggggo.",
            ".oggggggggo.",
            ".oggggggggo.",
            ".oggggggggo.",
            ".oggggggggo.",
            ".oooooooooo.",
            "............",
            "............",
        ],
        # 10: Flip Horizontal
        [
            ".....g......",
            ".....g......",
            "...c.g.m....",
            "..cc.g.mm...",
            ".ccc.g.mmm..",
            "cccc.g.mmmm.",
            ".ccc.g.mmm..",
            "..cc.g.mm...",
            "...c.g.m....",
            ".....g......",
            ".....g......",
            "............",
        ],
        # 11: Flip Vertical
        [
            ".....c......",
            "....ccc.....",
            "...ccccc....",
            "..ccccccc...",
            "............",
            ".gggggggggg.",
            "............",
            "..mmmmmmm...",
            "...mmmmm....",
            "....mmm.....",
            ".....m......",
            "............",
        ],
        # 12: Rotate 90 CW
        [
            ".......g....",
            "...ccccgg...",
            "..c....ggg..",
            ".c.....gg...",
            ".c.....g....",
            ".c..........",
            ".c........c.",
            ".c........c.",
            "..c......c..",
            "...cccccc...",
            "............",
            "............",
        ],
        # 13: Smooth / Blur droplet
        [
            ".....oo.....",
            "....oBbo....",
            "....oBbo....",
            "...oBBbbo...",
            "..oBBBbbbo..",
            "..oBBbbbbo..",
            ".oBBbbbbbbo.",
            ".oBbbbbbbbo.",
            ".obbbbbbbbo.",
            "..obbbbbbo..",
            "...oooooo...",
            "............",
        ],
        # 14: Undo (curved arrow left)
        [
            "............",
            "....oo......",
            "...oMco.....",
            "..oMccooo...",
            ".oMccccccoo.",
            "..oMccooocco",
            "...oMco..oco",
            "....oo...oco",
            "........occo",
            ".......oMco.",
            "........oo..",
            "............",
        ],
        # 15: Redo (curved arrow right)
        [
            "............",
            "......oo....",
            ".....ocMo...",
            "...oooccMo..",
            ".ooccccccMo.",
            "occoooccMo..",
            "oco..ocMo...",
            "oco...oo....",
            "occo........",
            ".ocMo.......",
            "..oo........",
            "............",
        ],
        # 16: Zoom Reset (magnifying glass)
        [
            "............",
            "...oooo.....",
            "..oMBBMo....",
            ".oMBbbBMo...",
            ".oMbbbbMo...",
            ".oMBbbBMo...",
            "..oMBBMoo...",
            "...ooooWwo..",
            ".......oWwo.",
            "........oWo.",
            ".........o..",
            "............",
        ],
        # 17: Clear / Trash bin
        [
            "....oooo....",
            "..ooMMMMoo..",
            ".oMmmmmmmMo.",
            "..oooooooo..",
            "..omdmdmdo..",
            "..omdmdmdo..",
            "..omdmdmdo..",
            "..omdmdmdo..",
            "..omdmdmdo..",
            "..ommmmmmo..",
            "...oooooo...",
            "............",
        ],
        # 18: Access / Brass Padlock
        [
            "............",
            "....oooo....",
            "...oMggMo...",
            "...oMo.Mo...",
            "..oMooooMo..",
            "..oggggggo..",
            "..oggoMggo..",
            "..oggooggo..",
            "..oggggggo..",
            "..oggggggo..",
            "...oooooo...",
            "............",
        ],
        # 19: Create / Checkmark
        [
            "............",
            ".........oo.",
            "........oGgo",
            ".......oGGgo",
            ".oo...oGGgo.",
            "oGgo.oGGgo..",
            "oGGgoGGgo...",
            ".oGGGGgo....",
            "..oGGgo.....",
            "...ogo......",
            "............",
            "............",
        ],
        # 20: Refresh (double circular arrows)
        [
            "............",
            "...ooooo....",
            "..oMccggo...",
            ".oMco.oggo..",
            ".oco...ooo..",
            ".oco........",
            "........oco.",
            "..ooo...oco.",
            ".oggo.ocMo..",
            "..oggccMo...",
            "...ooooo....",
            "............",
        ],
        # 21: Prev Arrow Left
        [
            "............",
            ".....oo.....",
            "....oMco....",
            "...oMcco....",
            "..oMccccooo.",
            ".oMcccccccMo",
            "..oMccccooo.",
            "...oMcco....",
            "....oMco....",
            ".....oo.....",
            "............",
            "............",
        ],
        # 22: Next Arrow Right
        [
            "............",
            ".....oo.....",
            "....ocMo....",
            "....occMo...",
            ".oooccccMo..",
            "oMcccccccMo.",
            ".oooccccMo..",
            "....occMo...",
            "....ocMo....",
            ".....oo.....",
            "............",
            "............",
        ],
        # 23: Delete (red X trash)
        [
            "....oooo....",
            "..ooRRRRoo..",
            ".oRrrrrrrRo.",
            "..oooooooo..",
            "..orororoo..",
            "..oroororo..",
            "..orororoo..",
            "..oroororo..",
            "..orrrrrro..",
            "...oooooo...",
            "............",
            "............",
        ],
    ]
    cmap["R"] = (242, 112, 92, 255)
    cmap["G"] = (118, 214, 102, 255)
    atlas = Image.new("RGBA", (12 * len(icons), 12), (0, 0, 0, 0))
    px = atlas.load()
    for idx, grid in enumerate(icons):
        ox = idx * 12
        for y, row in enumerate(grid):
            for x, ch in enumerate(row):
                if ch != ".":
                    px[ox + x, y] = cmap[ch]
    save_png(atlas, "textures/gui/paint_icons.png")
    return atlas


def make_studio_gui_textures() -> None:
    """
    Generates real handcrafted pixel-art PNG textures for both GUIs:
    - textures/gui/easel_studio.png (310x232)
    - textures/gui/admin_gallery.png (324x224)
    Rich textured European oak outer frame, dark walnut header bar, antique brass corner plates,
    warm woven parchment body, recessed trays, mitered oak canvas frame, and recessed slot wells.
    """
    def draw_wood_frame(px, w: int, h: int) -> None:
        out_c = (46, 29, 17, 255)
        w_hi = (196, 148, 94, 255)
        w_light = (168, 120, 68, 255)
        w_mid = (142, 98, 54, 255)
        w_dark = (104, 68, 36, 255)
        w_sh = (76, 48, 25, 255)
        # Fill textured parchment body first
        p_base = (224, 208, 182, 255)
        p_warm = (218, 200, 172, 255)
        p_hi = (232, 218, 194, 255)
        for y in range(4, h - 4):
            for x in range(4, w - 4):
                # Subtle organic linen/parchment weave
                v = (x * 13 + y * 29 + ((x ^ y) & 3)) % 17
                if v == 0:
                    c = p_hi
                elif v in (1, 2, 3):
                    c = p_warm
                else:
                    c = p_base
                # Soft inner vignette near frame edge
                d = min(x - 4, w - 5 - x, y - 4, h - 5 - y)
                if d == 0:
                    c = (182, 160, 130, 255)
                elif d == 1:
                    c = (204, 185, 156, 255)
                px[x, y] = c

        # Outer 4px textured oak frame
        for y in range(h):
            for x in range(w):
                d = min(x, w - 1 - x, y, h - 1 - y)
                if d == 0:
                    px[x, y] = out_c
                elif d in (1, 2, 3):
                    grain = ((x * 7 + y * 3) if (y < 4 or y >= h - 4) else (y * 7 + x * 3)) % 7
                    if (y < 4 or x < 4) and d == 1:
                        px[x, y] = w_hi if grain < 5 else w_light
                    elif (y >= h - 4 or x >= w - 4) and d == 1:
                        px[x, y] = w_sh if grain < 5 else w_dark
                    elif d == 2:
                        px[x, y] = w_light if grain < 3 else w_mid
                    else:
                        px[x, y] = w_dark if grain < 4 else w_mid

        # Dark walnut header bar (y = 4..16) with wood grain + antique brass trim line (y = 16)
        for y in range(4, 16):
            for x in range(4, w - 4):
                g = (x * 5 + y * 11) % 9
                if y == 4:
                    px[x, y] = (114, 78, 46, 255)
                elif y == 15:
                    px[x, y] = (54, 34, 18, 255)
                elif g in (0, 1):
                    px[x, y] = (98, 66, 38, 255)
                elif g in (2, 3, 4, 5):
                    px[x, y] = (86, 56, 32, 255)
                else:
                    px[x, y] = (74, 47, 26, 255)
        for x in range(4, w - 4):
            px[x, 16] = (216, 178, 92, 255) if (x % 4 != 0) else (182, 142, 64, 255)

        # 4 ornate antique brass corner plates with rivets
        b_hi = (234, 200, 114, 255)
        b_mid = (194, 152, 66, 255)
        b_dark = (124, 90, 32, 255)
        b_riv = (72, 48, 16, 255)
        corners = [
            (1, 1, 1, 1),
            (w - 2, 1, -1, 1),
            (1, h - 2, 1, -1),
            (w - 2, h - 2, -1, -1),
        ]
        for cx, cy, sx, sy in corners:
            for i in range(8):
                px[cx + sx * i, cy] = b_hi if i < 5 else b_mid
                px[cx + sx * i, cy + sy] = b_mid if i < 6 else b_dark
                px[cx, cy + sy * i] = b_hi if i < 5 else b_mid
                px[cx + sx, cy + sy * i] = b_mid if i < 6 else b_dark
            px[cx + sx * 2, cy + sy * 2] = b_dark
            px[cx + sx * 1, cy + sy * 1] = b_riv

    def draw_recessed_well(px, x0: int, y0: int, w: int, h: int, bg=(206, 188, 160, 255)) -> None:
        sh = (164, 142, 114, 255)
        hi = (238, 226, 206, 255)
        for y in range(y0, y0 + h):
            for x in range(x0, x0 + w):
                if x == x0 or y == y0:
                    px[x, y] = sh
                elif x == x0 + w - 1 or y == y0 + h - 1:
                    px[x, y] = hi
                else:
                    px[x, y] = (bg[0] - 4, bg[1] - 4, bg[2] - 4, 255) if ((x + y) % 5 == 0) else bg

    def draw_slot_box(px, x0: int, y0: int) -> None:
        draw_recessed_well(px, x0, y0, 18, 18, bg=(186, 166, 139, 255))

    def draw_gallery_frame(px, x0: int, y0: int, size: int) -> None:
        # Carved mitered oak frame with brass corner pins
        for y in range(y0 - 1, y0 + size + 1):
            for x in range(x0 - 1, x0 + size + 1):
                if x < x0 or y < y0 or x >= x0 + size or y >= y0 + size:
                    px[x, y] = (54, 34, 18, 255)
                else:
                    d = min(x - x0, x0 + size - 1 - x, y - y0, y0 + size - 1 - y)
                    if d == 0:
                        px[x, y] = (188, 142, 88, 255) if (x - x0 < size - 1 and y - y0 < size - 1) else (92, 60, 32, 255)
                    elif d == 1:
                        px[x, y] = (138, 94, 52, 255)
                    elif d == 2:
                        px[x, y] = (72, 46, 24, 255)
                    else:
                        px[x, y] = (52, 36, 24, 255)
        for bx, by in [(x0, y0), (x0 + size - 2, y0), (x0, y0 + size - 2), (x0 + size - 2, y0 + size - 2)]:
            px[bx, by] = (232, 196, 108, 255)
            px[bx + 1, by + 1] = (176, 136, 56, 255)

    # --- 1. Easel Paint Studio GUI (310x232) ---
    ew, eh = 310, 232
    easel_img = Image.new("RGBA", (ew, eh), (0, 0, 0, 0))
    epx = easel_img.load()
    draw_wood_frame(epx, ew, eh)

    # Carved walnut + brass horizontal divider above player inventory
    for x in range(5, ew - 5):
        epx[x, 144] = (86, 56, 32, 255)
        epx[x, 145] = (62, 39, 21, 255)
        epx[x, 146] = (212, 172, 86, 255) if (x % 4 != 0) else (178, 138, 60, 255)
        epx[x, 147] = (238, 226, 206, 255)

    # Recessed sections
    draw_recessed_well(epx, 7, 20, 22, 62)     # Input/Output canvas tray
    draw_recessed_well(epx, 30, 17, 53, 120)   # Tool rack
    draw_recessed_well(epx, 213, 17, 92, 125)  # Color & Create inspector
    draw_recessed_well(epx, 8, 150, 62, 74)    # Color preview & transforms
    draw_recessed_well(epx, 71, 148, 166, 78)  # Player inventory

    # Input & Output slots + brass/oak arrow
    draw_slot_box(epx, 9, 23)
    draw_slot_box(epx, 9, 61)
    for y in range(44, 55):
        epx[17, y] = (104, 68, 36, 255)
        epx[18, y] = (146, 102, 56, 255)
    for dy, hw in [(54, 3), (55, 2), (56, 1), (57, 0)]:
        for x in range(17 - hw, 19 + hw):
            epx[x, dy] = (104, 68, 36, 255) if (x == 17 - hw or x == 18 + hw) else (206, 166, 78, 255)

    # Central gallery canvas frame
    draw_gallery_frame(epx, 86, 18, 124)

    # Player inventory (3x9) & hotbar (1x9) slots
    for row in range(3):
        for col in range(9):
            draw_slot_box(epx, 73 + col * 18, 149 + row * 18)
    for col in range(9):
        draw_slot_box(epx, 73 + col * 18, 207)

    save_png(easel_img, "textures/gui/easel_studio.png")

    # --- 2. Admin Gallery GUI (324x224) ---
    aw, ah = 324, 224
    admin_img = Image.new("RGBA", (aw, ah), (0, 0, 0, 0))
    apx = admin_img.load()
    draw_wood_frame(apx, aw, ah)

    # Search input well
    draw_recessed_well(apx, 8, 19, 120, 18, bg=(86, 59, 36, 255))
    # Painting list container
    draw_recessed_well(apx, 8, 39, 179, 156, bg=(198, 178, 150, 255))
    # Right inspector card
    draw_recessed_well(apx, 191, 18, 127, 199, bg=(212, 195, 168, 255))
    # Live preview gallery frame
    draw_gallery_frame(apx, 200, 22, 108)

    save_png(admin_img, "textures/gui/admin_gallery.png")


def main() -> None:
    icon = make_mod_icon()
    blank = make_blank_canvas_item()
    painting = make_custom_painting_item()
    make_unfinished_painting_item()
    wood, shelf = make_easel_textures()
    make_painting_frame_texture()
    make_ornate_frames()
    make_paint_icons_atlas()
    make_studio_gui_textures()
    make_wall_placeholders()
    make_preview_sheet(icon, blank, painting, wood, shelf)


if __name__ == "__main__":
    main()
