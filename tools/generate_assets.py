#!/usr/bin/env python3
"""Deterministic pixel-art asset generator for MCA: Activities."""

from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / "src" / "main" / "resources"
TEX_BLOCK = RES / "assets" / "mcaactivities" / "textures" / "block"
TEX_ITEM = RES / "assets" / "mcaactivities" / "textures" / "item"
TEX_GUI = RES / "assets" / "mcaactivities" / "textures" / "gui"

for d in (TEX_BLOCK, TEX_ITEM, TEX_GUI):
    d.mkdir(parents=True, exist_ok=True)


def px(img, x, y, color):
    if 0 <= x < img.width and 0 <= y < img.height:
        img.putpixel((x, y), color)


def make_chessboard():
    top = Image.new("RGBA", (16, 16), (0, 0, 0, 255))
    light = (214, 186, 140, 255)
    dark = (96, 62, 38, 255)
    border = (62, 39, 24, 255)
    inlay = (176, 142, 68, 255)
    for y in range(16):
        for x in range(16):
            if x == 0 or y == 0 or x == 15 or y == 15:
                px(top, x, y, border)
            elif x == 1 or y == 1 or x == 14 or y == 14:
                px(top, x, y, inlay if (x + y) % 2 == 0 else border)
            else:
                sx = (x - 2) // 1
                sy = (y - 2) // 1
                # 12x12 inner area -> crisp 6x6 decorative or 8x8 pixel pattern
                col = light if ((x - 2) * 8 // 12 + (y - 2) * 8 // 12) % 2 == 0 else dark
                # Slight wood grain variation
                if (x * 7 + y * 13) % 11 == 0:
                    col = (col[0] - 8, col[1] - 6, col[2] - 4, 255)
                px(top, x, y, col)
    top.save(TEX_BLOCK / "chessboard_top.png")

    side = Image.new("RGBA", (16, 16), (78, 49, 30, 255))
    for y in range(16):
        for x in range(16):
            if y < 2 or y > 13:
                px(side, x, y, (56, 34, 20, 255))
            elif y == 7 and 6 <= x <= 9:
                px(side, x, y, (194, 158, 72, 255))
            elif (x + y * 3) % 7 == 0:
                px(side, x, y, (88, 56, 35, 255))
    side.save(TEX_BLOCK / "chessboard_side.png")


def make_game_table():
    top = Image.new("RGBA", (16, 16), (118, 82, 48, 255))
    for y in range(16):
        for x in range(16):
            if x <= 1 or x >= 14 or y <= 1 or y >= 14:
                c = (94, 62, 34, 255) if (x + y) % 3 == 0 else (112, 76, 44, 255)
                px(top, x, y, c)
            elif x == 2 or x == 13 or y == 2 or y == 13:
                px(top, x, y, (170, 138, 62, 255))
            else:
                # Felt baize cloth center
                shade = -6 if (x + y) % 5 == 0 else (4 if (x * y) % 7 == 0 else 0)
                px(top, x, y, (42 + shade, 96 + shade, 58 + shade, 255))
    top.save(TEX_BLOCK / "game_table_top.png")

    side = Image.new("RGBA", (16, 16), (104, 70, 38, 255))
    for y in range(16):
        for x in range(16):
            if y < 4:
                px(side, x, y, (84, 54, 28, 255) if y == 3 else (118, 80, 46, 255))
            elif y == 2 and (x == 4 or x == 11):
                px(side, x, y, (186, 150, 74, 255))
            elif (x * 5 + y * 3) % 9 == 0:
                px(side, x, y, (94, 62, 34, 255))
    side.save(TEX_BLOCK / "game_table_side.png")


def make_picnic_blanket():
    img = Image.new("RGBA", (16, 16), (226, 212, 186, 255))
    crimson = (166, 46, 44, 255)
    rose = (196, 86, 78, 255)
    cream = (232, 219, 192, 255)
    fringe = (198, 178, 144, 255)
    for y in range(16):
        for x in range(16):
            if x == 0 or x == 15 or y == 0 or y == 15:
                px(img, x, y, fringe if (x + y) % 2 == 0 else cream)
            else:
                bx = (x // 3) % 2
                by = (y // 3) % 2
                if bx == 1 and by == 1:
                    px(img, x, y, crimson)
                elif bx == 1 or by == 1:
                    px(img, x, y, rose)
                else:
                    px(img, x, y, cream)
    img.save(TEX_BLOCK / "picnic_blanket.png")


def make_activity_marker():
    img = Image.new("RGBA", (16, 16), (112, 114, 110, 255))
    for y in range(16):
        for x in range(16):
            if x == 0 or y == 0 or x == 15 or y == 15:
                px(img, x, y, (78, 82, 78, 255))
            elif (x in (7, 8) and 3 <= y <= 12) or (y in (7, 8) and 3 <= x <= 12):
                px(img, x, y, (206, 174, 86, 255))
            elif (x + y) % 6 == 0:
                px(img, x, y, (88, 108, 78, 255))  # mossy stone accent
            elif (x * 3 + y * 5) % 7 == 0:
                px(img, x, y, (126, 128, 124, 255))
    img.save(TEX_BLOCK / "activity_marker.png")


def make_items():
    # Dice set (two ivory dice offset diagonally)
    dice = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(dice)
    # Die 1 (top-left)
    d.rectangle([2, 2, 8, 8], fill=(238, 229, 206, 255), outline=(92, 76, 56, 255))
    px(dice, 5, 5, (42, 34, 28, 255))
    # Die 2 (bottom-right)
    d.rectangle([7, 7, 13, 13], fill=(224, 212, 186, 255), outline=(82, 66, 48, 255))
    px(dice, 9, 9, (42, 34, 28, 255))
    px(dice, 11, 11, (42, 34, 28, 255))
    px(dice, 9, 11, (42, 34, 28, 255))
    px(dice, 11, 9, (42, 34, 28, 255))
    dice.save(TEX_ITEM / "dice_set.png")

    # Dice cup (stitched leather cup + brass trim + tiny die)
    cup = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    dc = ImageDraw.Draw(cup)
    dc.polygon([(4, 4), (11, 4), (10, 14), (5, 14)], fill=(122, 68, 38, 255), outline=(66, 34, 18, 255))
    dc.line([(4, 5), (11, 5)], fill=(196, 158, 68, 255))
    dc.line([(5, 13), (10, 13)], fill=(170, 134, 56, 255))
    dc.rectangle([10, 10, 14, 14], fill=(236, 224, 198, 255), outline=(84, 68, 52, 255))
    px(cup, 12, 12, (40, 32, 26, 255))
    cup.save(TEX_ITEM / "dice_cup.png")

    # Activity journal
    book = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    db = ImageDraw.Draw(book)
    db.rectangle([3, 2, 13, 14], fill=(138, 78, 44, 255), outline=(68, 36, 20, 255))
    db.line([(4, 2), (4, 14)], fill=(96, 52, 28, 255))
    db.rectangle([12, 3, 13, 13], fill=(234, 224, 198, 255))
    db.line([(7, 13), (7, 15)], fill=(182, 48, 46, 255))  # ribbon bookmark
    db.rectangle([6, 5, 10, 7], fill=(204, 168, 76, 255))  # brass clasp emblem
    book.save(TEX_ITEM / "activity_journal.png")


def draw_chess_piece(draw, ox, oy, kind, fill, shade, outline):
    # Clean 32x32 Staunton silhouettes
    if kind == 0:  # Pawn
        draw.ellipse([ox + 12, oy + 7, ox + 20, oy + 15], fill=fill, outline=outline)
        draw.polygon([(ox + 13, oy + 15), (ox + 19, oy + 15), (ox + 21, oy + 24), (ox + 11, oy + 24)], fill=fill, outline=outline)
        draw.rectangle([ox + 9, oy + 24, ox + 23, oy + 28], fill=shade, outline=outline)
    elif kind == 1:  # Knight
        draw.polygon([
            (ox + 10, oy + 24), (ox + 11, oy + 15), (ox + 9, oy + 13),
            (ox + 11, oy + 7), (ox + 16, oy + 5), (ox + 22, oy + 9),
            (ox + 23, oy + 13), (ox + 18, oy + 15), (ox + 21, oy + 24)
        ], fill=fill, outline=outline)
        draw.rectangle([ox + 8, oy + 24, ox + 24, oy + 28], fill=shade, outline=outline)
        draw.point((ox + 18, oy + 9), fill=outline)
    elif kind == 2:  # Bishop
        draw.ellipse([ox + 14, oy + 4, ox + 18, oy + 8], fill=fill, outline=outline)
        draw.ellipse([ox + 11, oy + 8, ox + 21, oy + 18], fill=fill, outline=outline)
        draw.line([(ox + 13, oy + 10), (ox + 19, oy + 16)], fill=outline, width=1)
        draw.polygon([(ox + 12, oy + 17), (ox + 20, oy + 17), (ox + 22, oy + 24), (ox + 10, oy + 24)], fill=fill, outline=outline)
        draw.rectangle([ox + 8, oy + 24, ox + 24, oy + 28], fill=shade, outline=outline)
    elif kind == 3:  # Rook
        draw.rectangle([ox + 9, oy + 6, ox + 12, oy + 10], fill=fill, outline=outline)
        draw.rectangle([ox + 14, oy + 6, ox + 18, oy + 10], fill=fill, outline=outline)
        draw.rectangle([ox + 20, oy + 6, ox + 23, oy + 10], fill=fill, outline=outline)
        draw.rectangle([ox + 9, oy + 10, ox + 23, oy + 13], fill=fill, outline=outline)
        draw.rectangle([ox + 11, oy + 13, ox + 21, oy + 24], fill=fill, outline=outline)
        draw.rectangle([ox + 8, oy + 24, ox + 24, oy + 28], fill=shade, outline=outline)
    elif kind == 4:  # Queen
        draw.polygon([
            (ox + 7, oy + 9), (ox + 11, oy + 15), (ox + 13, oy + 7),
            (ox + 16, oy + 14), (ox + 19, oy + 7), (ox + 21, oy + 15),
            (ox + 25, oy + 9), (ox + 22, oy + 24), (ox + 10, oy + 24)
        ], fill=fill, outline=outline)
        for cx in (7, 13, 19, 25):
            draw.ellipse([ox + cx - 1, oy + 6, ox + cx + 1, oy + 8], fill=shade, outline=outline)
        draw.rectangle([ox + 8, oy + 24, ox + 24, oy + 28], fill=shade, outline=outline)
    elif kind == 5:  # King
        draw.rectangle([ox + 15, oy + 3, ox + 17, oy + 10], fill=shade, outline=outline)
        draw.rectangle([ox + 12, oy + 5, ox + 20, oy + 7], fill=shade, outline=outline)
        draw.polygon([
            (ox + 9, oy + 11), (ox + 16, oy + 9), (ox + 23, oy + 11),
            (ox + 21, oy + 24), (ox + 11, oy + 24)
        ], fill=fill, outline=outline)
        draw.rectangle([ox + 8, oy + 24, ox + 24, oy + 28], fill=shade, outline=outline)


PREVIEW_PATH = ROOT / "build" / "mcaactivities_preview.png"

TRANSPARENT = (0, 0, 0, 0)
INK_DARK = (17, 19, 21, 255)
INK_SEPIA = (34, 23, 15, 255)
WALNUT_DEEP = (24, 26, 28, 255)
WALNUT_BG = (36, 38, 41, 255)
WALNUT_MID = (49, 52, 56, 255)
WALNUT_WARM = (67, 71, 74, 255)
BRONZE_DARK = (48, 51, 54, 255)
BRONZE_MID = (67, 71, 74, 255)
BRONZE_BRIGHT = (85, 89, 92, 255)
GOLD_LIGHT = (100, 104, 103, 255)
GOLD_BRIGHT = (121, 124, 123, 255)
GOLD_SHINE = (149, 149, 140, 255)
LEATHER_DARK = (69, 74, 80, 255)
LEATHER_MID = (80, 85, 90, 255)
LEATHER_LIGHT = (96, 101, 105, 255)
RIBBON_DARK = (80, 54, 54, 255)
RIBBON_MID = (115, 77, 72, 255)
RIBBON_LIGHT = (153, 114, 103, 255)
CRIMSON_DARK = (114, 67, 67, 255)
CRIMSON_MID = (165, 99, 96, 255)
CRIMSON_BRIGHT = (188, 119, 112, 255)
PARCHMENT_BASE = (214, 205, 186, 255)
PARCHMENT_LIGHT = (225, 216, 198, 255)
PARCHMENT_GRAIN = (207, 197, 177, 255)
PARCHMENT_SHADE = (171, 160, 141, 255)
IVORY_SHINE = (250, 242, 224, 255)
IVORY_MID = (230, 216, 188, 255)
IVORY_SHADE = (182, 162, 128, 255)


def make_chess_pieces():
    pieces = Image.new("RGBA", (192, 64), TRANSPARENT)
    draw = ImageDraw.Draw(pieces)
    for k in range(6):
        # White: warm cream ivory with amber rim & crisp dark ink outline
        draw_chess_piece(draw, k * 32, 0, k, (244, 234, 208, 255), (208, 188, 146, 255), (42, 30, 20, 255))
        # Black: dark carved ebony-walnut with burnished gold trim
        draw_chess_piece(draw, k * 32, 32, k, (58, 44, 34, 255), (38, 28, 22, 255), (222, 186, 108, 255))
        # Top sheen dot on white pieces and gold glint on dark pieces
        for y in range(4, 28):
            for x in range(k * 32 + 4, k * 32 + 16):
                r, g, b, a = pieces.getpixel((x, y))
                if a > 0 and (r, g, b) == (244, 234, 208) and y < 14 and x == k * 32 + 13:
                    px(pieces, x, y, IVORY_SHINE)
    pieces.save(TEX_GUI / "chess_pieces.png")


def make_dice_faces():
    dice = Image.new("RGBA", (192, 32), TRANSPARENT)
    dd = ImageDraw.Draw(dice)
    pips = {
        1: [(16, 16)],
        2: [(9, 9), (23, 23)],
        3: [(9, 9), (16, 16), (23, 23)],
        4: [(9, 9), (23, 9), (9, 23), (23, 23)],
        5: [(9, 9), (23, 9), (16, 16), (9, 23), (23, 23)],
        6: [(9, 8), (23, 8), (9, 16), (23, 16), (9, 24), (23, 24)],
    }
    for face in range(1, 7):
        ox = (face - 1) * 32
        dd.rounded_rectangle([ox + 2, 2, ox + 29, 29], radius=5, fill=IVORY_MID, outline=INK_DARK, width=1)
        dd.rounded_rectangle([ox + 3, 3, ox + 28, 28], radius=4, fill=IVORY_MID, outline=IVORY_SHADE, width=1)
        dd.line([(ox + 5, 4), (ox + 26, 4)], fill=IVORY_SHINE)
        dd.line([(ox + 4, 5), (ox + 4, 26)], fill=IVORY_SHINE)
        dd.line([(ox + 5, 27), (ox + 27, 27)], fill=BRONZE_BRIGHT)
        dd.line([(ox + 27, 5), (ox + 27, 26)], fill=BRONZE_BRIGHT)
        for px_x, px_y in pips[face]:
            dd.ellipse([ox + px_x - 3, px_y - 3, ox + px_x + 3, px_y + 3], fill=INK_SEPIA)
            dd.ellipse([ox + px_x - 2, px_y - 2, ox + px_x + 2, px_y + 2],
                       fill=CRIMSON_MID if face == 1 else WALNUT_BG)
            px(dice, ox + px_x - 1, px_y - 1, CRIMSON_BRIGHT if face == 1 else BRONZE_MID)
    dice.save(TEX_GUI / "dice_faces.png")


def _draw_panel_box(sheet: Image.Image, u: int, v: int, w: int, h: int, bg_hi, bg_lo, rim_hi, rim_lo, rivets=True):
    for y in range(h):
        for x in range(w):
            dx, dy = w - 1 - x, h - 1 - y
            d = min(x, y, dx, dy)
            if (x + y < 2) or (dx + y < 2) or (x + dy < 2) or (dx + dy < 2):
                col = TRANSPARENT
            elif (x + y == 2) or (dx + y == 2) or (x + dy == 2) or (dx + dy == 2) or d == 0:
                col = INK_DARK
            elif d == 1:
                col = rim_hi if (x <= y or dx <= dy) else rim_lo
            elif d == 2:
                col = rim_lo if (x + y) % 5 != 0 else GOLD_LIGHT
            elif d == 3:
                col = INK_DARK
            elif d == 4:
                col = BRONZE_DARK
            else:
                grain = ((x * 7 + y * 13) ^ (x * y)) & 15
                col = bg_hi if grain == 15 else (bg_lo if grain < 2 else WALNUT_BG)
            px(sheet, u + x, v + y, col)
    if rivets:
        for rx, ry in [(4, 4), (w - 6, 4), (4, h - 6), (w - 6, h - 6)]:
            px(sheet, u + rx, v + ry, GOLD_SHINE)
            px(sheet, u + rx + 1, v + ry, GOLD_BRIGHT)
            px(sheet, u + rx, v + ry + 1, BRONZE_BRIGHT)
            px(sheet, u + rx + 1, v + ry + 1, BRONZE_DARK)


def _draw_parchment_well(sheet: Image.Image, u: int, v: int, w: int = 48, h: int = 48):
    for y in range(h):
        for x in range(w):
            dx, dy = w - 1 - x, h - 1 - y
            d = min(x, y, dx, dy)
            if d == 0:
                col = INK_DARK
            elif d == 1:
                col = BRONZE_DARK
            elif d == 2:
                col = BRONZE_MID if (x == 2 or y == 2) else GOLD_LIGHT
            elif d == 3:
                col = PARCHMENT_SHADE
            else:
                hv = ((x * 19 + y * 31) ^ (x * 7 - y * 11)) & 31
                col = PARCHMENT_LIGHT if hv < 5 else (PARCHMENT_GRAIN if hv > 27 else PARCHMENT_BASE)
            px(sheet, u + x, v + y, col)


def _draw_recessed_well(sheet: Image.Image, u: int, v: int, w: int = 48, h: int = 48):
    for y in range(h):
        for x in range(w):
            dx, dy = w - 1 - x, h - 1 - y
            d = min(x, y, dx, dy)
            if d == 0:
                col = INK_DARK
            elif d == 1:
                col = BRONZE_DARK
            elif d == 2:
                col = BRONZE_MID if (dx == 2 or dy == 2) else INK_DARK
            else:
                col = WALNUT_DEEP if ((x + y) % 3 == 0) else WALNUT_BG
            px(sheet, u + x, v + y, col)


def _draw_wood_frame(sheet: Image.Image, u: int, v: int, w: int = 48, h: int = 48):
    for y in range(h):
        for x in range(w):
            dx, dy = w - 1 - x, h - 1 - y
            d = min(x, y, dx, dy)
            if d == 0:
                col = INK_DARK
            elif d == 1:
                col = GOLD_BRIGHT if (x == 1 or y == 1) else BRONZE_MID
            elif d == 2:
                col = BRONZE_DARK
            else:
                grain = ((x * 3 + y * 9) % 11 == 0)
                col = LEATHER_MID if grain else LEATHER_DARK
            px(sheet, u + x, v + y, col)
    for rx, ry in [(3, 3), (w - 5, 3), (3, h - 5), (w - 5, h - 5)]:
        px(sheet, u + rx, v + ry, GOLD_SHINE)
        px(sheet, u + rx + 1, v + ry, GOLD_BRIGHT)
        px(sheet, u + rx, v + ry + 1, BRONZE_BRIGHT)
        px(sheet, u + rx + 1, v + ry + 1, BRONZE_DARK)


def _draw_banner(sheet: Image.Image, u: int, v: int, w: int = 128, h: int = 24):
    for y in range(h):
        for x in range(w):
            dx = w - 1 - x
            if y == 0 or y == h - 1:
                continue
            if x < 18 or dx < 18:
                lx = x if x < 18 else dx
                if y < 4 or y >= h - 4 or lx < (y - 12 if y >= 12 else 11 - y):
                    continue
                if lx == (y - 12 if y >= 12 else 11 - y) or y == 4 or y == h - 5 or lx == 17:
                    col = INK_DARK
                elif y == 5:
                    col = GOLD_BRIGHT
                elif y == 6:
                    col = RIBBON_LIGHT
                elif y >= h - 6:
                    col = RIBBON_DARK
                else:
                    col = RIBBON_MID
                px(sheet, u + x, v + y, col)
                continue
            px_x = x - 18
            pw = w - 36
            pdx = pw - 1 - px_x
            if (px_x == 0 and (y <= 2 or y >= h - 3)) or (pdx == 0 and (y <= 2 or y >= h - 3)):
                continue
            if y == 1 or y == h - 2 or px_x == 0 or pdx == 0 or (px_x <= 1 and (y == 3 or y == h - 4)) or (pdx <= 1 and (y == 3 or y == h - 4)):
                col = INK_DARK
            elif y == 2:
                col = GOLD_SHINE if 6 < px_x < pw - 7 else GOLD_BRIGHT
            elif y == h - 3 or px_x == 1 or pdx == 1:
                col = BRONZE_MID
            elif y == 3 or y == h - 4 or px_x == 2 or pdx == 2:
                col = BRONZE_DARK
            else:
                col = WALNUT_MID if y in (5, h - 6) else WALNUT_BG
            px(sheet, u + x, v + y, col)


def _draw_button(sheet: Image.Image, u: int, v: int, w: int, h: int, mode: str):
    if mode == "hover":
        top_edge, rim_t, rim_b, in_t, in_b, f_t, f_b = GOLD_SHINE, GOLD_BRIGHT, BRONZE_BRIGHT, LEATHER_LIGHT, BRONZE_DARK, LEATHER_MID, LEATHER_DARK
    elif mode == "selected":
        top_edge, rim_t, rim_b, in_t, in_b, f_t, f_b = GOLD_SHINE, GOLD_BRIGHT, GOLD_LIGHT, BRONZE_BRIGHT, BRONZE_MID, LEATHER_MID, WALNUT_WARM
    elif mode == "disabled":
        top_edge, rim_t, rim_b, in_t, in_b, f_t, f_b = BRONZE_DARK, BRONZE_DARK, WALNUT_MID, WALNUT_MID, WALNUT_DEEP, WALNUT_BG, WALNUT_DEEP
    else:
        top_edge, rim_t, rim_b, in_t, in_b, f_t, f_b = GOLD_LIGHT, BRONZE_BRIGHT, BRONZE_DARK, WALNUT_WARM, WALNUT_DEEP, WALNUT_MID, WALNUT_BG

    for y in range(h):
        for x in range(w):
            dx, dy = w - 1 - x, h - 1 - y
            if (x == 0 and y == 0) or (dx == 0 and y == 0) or (x == 0 and dy == 0) or (dx == 0 and dy == 0):
                continue
            if x == 0 or y == 0 or dx == 0 or dy == 0:
                col = INK_DARK
            elif y == 1:
                col = top_edge
            elif x == 1 or dx == 1:
                col = rim_t
            elif y == h - 2:
                col = rim_b
            elif y == 2 or x == 2:
                col = in_t
            elif dy == 2 or dx == 2:
                col = in_b
            else:
                col = f_t if y < h // 2 else f_b
            px(sheet, u + x, v + y, col)


def make_stoneborn_ui():
    sheet = Image.new("RGBA", (256, 256), TRANSPARENT)
    _draw_panel_box(sheet, 0, 0, 48, 48, WALNUT_MID, WALNUT_DEEP, GOLD_BRIGHT, BRONZE_BRIGHT, rivets=True)
    _draw_parchment_well(sheet, 56, 0, 48, 48)
    _draw_recessed_well(sheet, 112, 0, 48, 48)
    _draw_wood_frame(sheet, 168, 0, 48, 48)
    _draw_banner(sheet, 0, 56, 128, 24)
    _draw_button(sheet, 0, 84, 96, 24, "idle")
    _draw_button(sheet, 0, 112, 96, 24, "hover")
    _draw_button(sheet, 0, 140, 96, 24, "selected")
    _draw_button(sheet, 0, 168, 96, 24, "disabled")
    _draw_button(sheet, 104, 84, 24, 24, "idle")
    _draw_button(sheet, 132, 84, 24, 24, "hover")

    # Checkbox unchecked (104, 112) & checked (124, 112) 16x16
    for idx, checked in enumerate((False, True)):
        ox, oy = 104 + idx * 20, 112
        for y in range(16):
            for x in range(16):
                if x == 0 or y == 0 or x == 15 or y == 15:
                    col = INK_DARK
                elif x == 1 or y == 1 or x == 14 or y == 14:
                    col = GOLD_BRIGHT if checked else BRONZE_BRIGHT
                else:
                    col = LEATHER_DARK if checked else WALNUT_DEEP
                px(sheet, ox + x, oy + y, col)
        if checked:
            d = ImageDraw.Draw(sheet)
            d.line([(ox + 3, oy + 8), (ox + 6, oy + 11), (ox + 12, oy + 4)], fill=GOLD_SHINE, width=2)

    # Scrollbar groove (104, 136) 12x24 & thumb (120, 136) 10x24
    for y in range(24):
        for x in range(12):
            col = INK_DARK if (x in (0, 11) or y in (0, 23)) else (WALNUT_DEEP if x in (1, 5, 6) else WALNUT_BG)
            px(sheet, 104 + x, 136 + y, col)
    for y in range(24):
        for x in range(10):
            if x in (0, 9) or y in (0, 23):
                col = INK_DARK
            elif y == 1 or x == 1:
                col = GOLD_BRIGHT if y == 1 else GOLD_LIGHT
            elif y == 22 or x == 8:
                col = BRONZE_DARK
            elif y % 2 == 0 and 2 <= x <= 7 and 3 <= y <= 20:
                col = BRONZE_MID
            else:
                col = BRONZE_BRIGHT
            px(sheet, 120 + x, 136 + y, col)

    # Horizontal divider (104, 168) 24x3
    for y in range(3):
        for x in range(24):
            col = INK_DARK if y == 0 else (GOLD_BRIGHT if x in (1, 22) else (GOLD_LIGHT if (y == 1 and x % 4 == 0) else (BRONZE_BRIGHT if y == 1 else BRONZE_DARK)))
            px(sheet, 104 + x, 168 + y, col)

    sheet.save(TEX_GUI / "stoneborn_ui.png")


def make_icons_atlas():
    """256x128 Stoneborn 32x32 icon atlas (8x4 grid, rows 0..1 filled cleanly with >=2px padding)."""
    atlas = Image.new("RGBA", (256, 128), TRANSPARENT)

    def finalize_cell(im: Image.Image, col_idx: int, row_idx: int):
        out = im.copy()
        src = im.load()
        for y in range(1, 31):
            for x in range(1, 31):
                if src[x, y][3] == 0:
                    for nx, ny in ((x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1)):
                        if src[nx, ny][3] > 0:
                            out.putpixel((x, y), INK_DARK)
                            break
        atlas.paste(out, (col_idx * 32, row_idx * 32), out)

    def cell():
        im = Image.new("RGBA", (32, 32), TRANSPARENT)
        return im, ImageDraw.Draw(im)

    # (0,0) JOURNAL
    im, d = cell()
    d.rectangle([7, 5, 24, 26], fill=LEATHER_MID)
    d.rectangle([7, 5, 10, 26], fill=LEATHER_DARK)
    d.rectangle([12, 7, 22, 24], fill=PARCHMENT_BASE)
    d.rectangle([13, 9, 20, 12], fill=GOLD_BRIGHT)
    d.line([(13, 16), (20, 16)], fill=INK_SEPIA)
    d.line([(13, 19), (20, 19)], fill=INK_SEPIA)
    d.polygon([(19, 25), (19, 29), (21, 27), (23, 29), (23, 25)], fill=CRIMSON_MID)
    finalize_cell(im, 0, 0)

    # (1,0) CHESS - golden carved knight crest
    im, d = cell()
    draw_chess_piece(d, 0, 0, 1, GOLD_BRIGHT, BRONZE_BRIGHT, INK_DARK)
    atlas.paste(im, (32, 0), im)

    # (2,0) DICE - twin angled ivory dice
    im, d = cell()
    d.rounded_rectangle([5, 7, 17, 19], radius=3, fill=IVORY_MID)
    d.point([(9, 11), (13, 15)], fill=INK_DARK)
    d.rounded_rectangle([14, 12, 26, 24], radius=3, fill=IVORY_SHINE)
    d.ellipse([19, 17, 21, 19], fill=CRIMSON_MID)
    finalize_cell(im, 2, 0)

    # (3,0) CONNECT_FOUR - oak board rack + gold & crimson discs
    im, d = cell()
    d.rounded_rectangle([5, 7, 26, 25], radius=2, fill=LEATHER_MID)
    d.ellipse([8, 10, 14, 16], fill=GOLD_BRIGHT)
    d.ellipse([17, 10, 23, 16], fill=CRIMSON_MID)
    d.ellipse([8, 17, 14, 23], fill=CRIMSON_MID)
    d.ellipse([17, 17, 23, 23], fill=GOLD_BRIGHT)
    finalize_cell(im, 3, 0)

    # (4,0) TIC_TAC_TOE - crimson X beside gold O
    im, d = cell()
    d.line([(7, 8), (15, 16)], fill=CRIMSON_BRIGHT, width=3)
    d.line([(15, 8), (7, 16)], fill=CRIMSON_BRIGHT, width=3)
    d.ellipse([15, 15, 25, 25], outline=GOLD_BRIGHT, width=3)
    finalize_cell(im, 4, 0)

    # (5,0) CHEVRON_UP
    im, d = cell()
    d.polygon([(16, 8), (25, 19), (21, 22), (16, 15), (11, 22), (7, 19)], fill=GOLD_BRIGHT)
    d.line([(16, 9), (8, 19)], fill=GOLD_SHINE, width=2)
    finalize_cell(im, 5, 0)

    # (6,0) CHEVRON_DOWN
    im, d = cell()
    d.polygon([(16, 23), (25, 12), (21, 9), (16, 16), (11, 9), (7, 12)], fill=GOLD_BRIGHT)
    d.line([(16, 22), (24, 12)], fill=BRONZE_BRIGHT, width=2)
    finalize_cell(im, 6, 0)

    # (7,0) INVITE - wax-sealed scroll
    im, d = cell()
    d.rectangle([6, 9, 25, 23], fill=PARCHMENT_BASE)
    d.polygon([(7, 10), (16, 17), (24, 10)], outline=BRONZE_DARK)
    d.ellipse([13, 14, 18, 19], fill=CRIMSON_MID)
    finalize_cell(im, 7, 0)

    # (0,1) TOKEN_GOLD - embossed gold medallion coin (Connect Four Player 1)
    im, d = cell()
    d.ellipse([5, 5, 26, 26], fill=BRONZE_BRIGHT)
    d.ellipse([7, 7, 24, 24], fill=GOLD_BRIGHT)
    d.ellipse([10, 10, 21, 21], fill=GOLD_LIGHT)
    d.arc([7, 7, 24, 24], 200, 320, fill=GOLD_SHINE, width=2)
    d.ellipse([14, 14, 17, 17], fill=GOLD_SHINE)
    finalize_cell(im, 0, 1)

    # (1,1) TOKEN_CRIMSON - embossed ruby-copper coin (Connect Four Player 2, zero blue!)
    im, d = cell()
    d.ellipse([5, 5, 26, 26], fill=CRIMSON_DARK)
    d.ellipse([7, 7, 24, 24], fill=CRIMSON_MID)
    d.ellipse([10, 10, 21, 21], fill=RIBBON_MID)
    d.arc([7, 7, 24, 24], 200, 320, fill=CRIMSON_BRIGHT, width=2)
    d.polygon([(15, 11), (19, 15), (15, 19), (11, 15)], fill=GOLD_BRIGHT)
    finalize_cell(im, 1, 1)

    # (2,1) TOKEN_EMPTY - carved dark walnut circular socket
    im, d = cell()
    d.ellipse([5, 5, 26, 26], fill=BRONZE_DARK)
    d.ellipse([7, 7, 24, 24], fill=WALNUT_DEEP)
    d.arc([7, 7, 24, 24], 20, 160, fill=BRONZE_MID, width=1)
    finalize_cell(im, 2, 1)

    # (3,1) MARK_X - Tic-Tac-Toe bevelled crimson-gold X
    im, d = cell()
    d.line([(8, 8), (23, 23)], fill=CRIMSON_DARK, width=5)
    d.line([(23, 8), (8, 23)], fill=CRIMSON_DARK, width=5)
    d.line([(8, 8), (23, 23)], fill=CRIMSON_BRIGHT, width=3)
    d.line([(23, 8), (8, 23)], fill=CRIMSON_BRIGHT, width=3)
    d.line([(9, 8), (15, 14)], fill=GOLD_SHINE, width=1)
    finalize_cell(im, 3, 1)

    # (4,1) MARK_O - Tic-Tac-Toe bevelled burnished gold O
    im, d = cell()
    d.ellipse([6, 6, 25, 25], outline=BRONZE_DARK, width=5)
    d.ellipse([7, 7, 24, 24], outline=GOLD_BRIGHT, width=3)
    d.arc([7, 7, 24, 24], 200, 320, fill=GOLD_SHINE, width=1)
    finalize_cell(im, 4, 1)

    # (5,1) FLAG_RESIGN
    im, d = cell()
    d.line([(10, 6), (10, 26)], fill=GOLD_BRIGHT, width=2)
    d.polygon([(11, 7), (23, 10), (19, 13), (23, 16), (11, 17)], fill=CRIMSON_MID)
    d.ellipse([9, 5, 11, 7], fill=GOLD_SHINE)
    finalize_cell(im, 5, 1)

    # (6,1) REMATCH
    im, d = cell()
    d.arc([7, 7, 24, 24], 30, 180, fill=GOLD_BRIGHT, width=3)
    d.arc([7, 7, 24, 24], 210, 360, fill=GOLD_LIGHT, width=3)
    d.polygon([(22, 8), (26, 13), (19, 14)], fill=GOLD_SHINE)
    d.polygon([(9, 23), (5, 18), (12, 17)], fill=GOLD_BRIGHT)
    finalize_cell(im, 6, 1)

    # (7,1) QUILL
    im, d = cell()
    d.rectangle([7, 19, 14, 25], fill=BRONZE_MID)
    d.rectangle([8, 17, 13, 19], fill=GOLD_BRIGHT)
    d.polygon([(12, 20), (22, 6), (25, 8), (15, 21)], fill=IVORY_SHINE)
    finalize_cell(im, 7, 1)

    atlas.save(TEX_GUI / "icons.png")


def write_preview():
    PREVIEW_PATH.parent.mkdir(parents=True, exist_ok=True)
    ui = Image.open(TEX_GUI / "stoneborn_ui.png").convert("RGBA")
    icons = Image.open(TEX_GUI / "icons.png").convert("RGBA")
    chess = Image.open(TEX_GUI / "chess_pieces.png").convert("RGBA")
    dice = Image.open(TEX_GUI / "dice_faces.png").convert("RGBA")

    canvas = Image.new("RGBA", (820, 620), WALNUT_DEEP)
    canvas.paste(ui.resize((512, 512), Image.Resampling.NEAREST), (16, 16), ui.resize((512, 512), Image.Resampling.NEAREST))
    # Right side: zoomed 32x32 icon rows, chess pieces, dice
    canvas.paste(icons.resize((256, 128), Image.Resampling.NEAREST), (544, 16))
    canvas.paste(chess.resize((256, 85), Image.Resampling.NEAREST), (544, 168))
    canvas.paste(dice.resize((256, 43), Image.Resampling.NEAREST), (544, 278))
    canvas.save(PREVIEW_PATH, "PNG")


def audit_blue_pixels():
    bad = []
    for p in sorted(TEX_GUI.glob("*.png")):
        img = Image.open(p).convert("RGBA")
        px_data = img.load()
        for y in range(img.height):
            for x in range(img.width):
                r, g, b, a = px_data[x, y]
                if a > 16 and b > r + 10 and b > g + 6:
                    bad.append((p.name, x, y, (r, g, b, a)))
                    break
    if bad:
        raise RuntimeError(f"Blue pixels found: {bad[:10]}")


def make_gui_sprites():
    make_chess_pieces()
    make_dice_faces()
    make_stoneborn_ui()
    make_icons_atlas()
    audit_blue_pixels()
    write_preview()


def make_logo():
    logo = Image.new("RGBA", (128, 128), (46, 32, 24, 255))
    d = ImageDraw.Draw(logo)
    d.rectangle([4, 4, 123, 123], outline=(196, 160, 74, 255), width=4)
    # Mini 4x4 chessboard crest
    for r in range(4):
        for c in range(4):
            col = (224, 198, 148, 255) if (r + c) % 2 == 0 else (98, 60, 36, 255)
            d.rectangle([20 + c * 22, 20 + r * 22, 20 + (c + 1) * 22 - 1, 20 + (r + 1) * 22 - 1], fill=col)
    d.rectangle([20, 20, 108, 108], outline=(212, 174, 84, 255), width=2)
    # Overlay knight piece & ivory die
    draw_chess_piece(d, 30, 32, 1, (246, 236, 210, 255), (210, 190, 148, 255), (42, 30, 20, 255))
    d.rounded_rectangle([68, 66, 100, 98], radius=4, fill=(240, 230, 204, 255), outline=(58, 42, 28, 255), width=2)
    for x, y in [(77, 75), (91, 75), (84, 82), (77, 89), (91, 89)]:
        d.ellipse([x - 2, y - 2, x + 2, y + 2], fill=(42, 30, 22, 255))
    logo.save(RES / "logo.png")


if __name__ == "__main__":
    make_chessboard()
    make_game_table()
    make_picnic_blanket()
    make_activity_marker()
    make_items()
    make_gui_sprites()
    make_logo()
    print("Generated MCA: Activities textures successfully.")
