"""
DOOMGAME (J, 16 Dec 2026): every Doom texture, drawn from code so a round can redraw it.

  python tools/doom_textures.py            write the textures into the mod
  python tools/doom_textures.py --sheet D  also write a design sheet (every rune and surface, labelled) to D
  python tools/doom_textures.py --take S   cut a sheet J drew over back into the textures (same layout)

The suit is a 64x64 player-skin layout (head, hood as the hat layer, body, arms, legs and their outer layers), from
J's two best masks on doomten-1: A Calm (his face planes) and B Cheek plates. The cape is red with a gold edge.
Runes: J's rune, a ring of staffs round a big cross with smaller crosses placed neatly inside. No star of any kind
(J, 16 Dec: "stop using this symbol for runes or at all in my mods").
"""
import os
import sys
from PIL import Image, ImageDraw, ImageFont

ROOT = os.path.join(os.path.dirname(__file__), "..", "src", "main", "resources", "assets", "lanternring", "textures")

# Palette (from the doomten-1 renders: cool steel, green hood, gold trim).
STEEL = [(58, 64, 78), (86, 94, 110), (118, 127, 144), (150, 160, 176), (186, 194, 208)]
GREEN = [(18, 52, 30), (28, 74, 42), (40, 98, 56), (56, 122, 72), (78, 146, 92)]
GOLD = [(120, 82, 18), (170, 122, 30), (214, 166, 52), (240, 204, 96)]
RED = [(70, 10, 14), (104, 18, 22), (138, 28, 30), (170, 42, 40)]
EYE = (150, 255, 170)
# J, 16 Dec (note 316): legs and gauntlets from his steel reference, and a whole steel skin. Bold: big clean plates,
# bright, few tones (his "way too dark and detailed" rule from DOOMBOLD).
BSTEEL = [(96, 104, 120), (134, 142, 158), (172, 180, 194), (206, 212, 224), (234, 238, 244)]
CHAR = [(30, 32, 38), (42, 45, 52), (56, 60, 68), (72, 76, 86)]
DGREEN = [(14, 38, 24), (20, 52, 32), (28, 66, 40), (38, 82, 50)]
CORE, CORE_MID, CORE_RIM = (150, 255, 190), (70, 220, 130), (30, 120, 70)
# The suit's looks: 0 the one he wears now; 1-6 the round J rates (A-F). legs/hands: "cloth" or "plated" / "heavy";
# body: "tunic" or "steel"; hood and cape palettes; trim the collar and belt colour.
STYLES = [
    dict(name="classic", legs="cloth", hands="cloth", body="tunic", hood=GREEN, cape=RED, edge=GOLD, trim=GOLD),
    dict(name="A plated legs", legs="plated", hands="cloth", body="tunic", hood=GREEN, cape=RED, edge=GOLD, trim=GOLD),
    dict(name="B heavy gauntlets", legs="cloth", hands="heavy", body="tunic", hood=GREEN, cape=RED, edge=GOLD, trim=GOLD),
    dict(name="C plated legs and heavy gauntlets", legs="plated", hands="heavy", body="tunic", hood=GREEN, cape=RED, edge=GOLD, trim=GOLD),
    dict(name="D steel, charcoal hood and cape", legs="plated", hands="heavy", body="steel", hood=CHAR, cape=CHAR, edge=BSTEEL, trim=BSTEEL),
    dict(name="E steel, green hood, red cape", legs="plated", hands="heavy", body="steel", hood=GREEN, cape=RED, edge=GOLD, trim=GOLD),
    dict(name="F steel, dark green and gold", legs="plated", hands="heavy", body="steel", hood=DGREEN, cape=DGREEN, edge=GOLD, trim=GOLD),
]
DARK = (14, 16, 20)
UNDER = (30, 32, 38)


def noise(x, y, seed=7):
    h = (x * 374761393 + y * 668265263 + seed * 2147483647) & 0xFFFFFFFF
    h = ((h ^ (h >> 13)) * 1274126177) & 0xFFFFFFFF
    return (h & 0xFFFF) / 65535.0


def shade(pal, x, y, base, seed=1, spread=1):
    """A pixel from the palette near index base, stepped by grain so a flat face is never flat."""
    n = noise(x, y, seed)
    i = base + (1 if n > 0.82 else -1 if n < 0.14 else 0) * spread
    return pal[max(0, min(len(pal) - 1, i))]


class Box:
    """A cube's faces on a texture: Minecraft's box UV (u, v, w, h, d)."""

    def __init__(self, img, u, v, w, h, d):
        self.img, self.u, self.v, self.w, self.h, self.d = img, u, v, w, h, d

    def rect(self, face):
        u, v, w, h, d = self.u, self.v, self.w, self.h, self.d
        return {
            "top": (u + d, v, w, d), "bottom": (u + d + w, v, w, d),
            "right": (u, v + d, d, h), "front": (u + d, v + d, w, h),
            "left": (u + d + w, v + d, d, h), "back": (u + d + w + d, v + d, w, h),
        }[face]

    def paint(self, face, fn):
        x0, y0, w, h = self.rect(face)
        for y in range(h):
            for x in range(w):
                c = fn(x, y, w, h)
                if c is not None:
                    self.img.putpixel((x0 + x, y0 + y), c + (255,) if len(c) == 3 else c)

    def all(self, fn):
        for f in ("top", "bottom", "right", "front", "left", "back"):
            self.paint(f, lambda x, y, w, h, f=f: fn(f, x, y, w, h))


# ---- the mask (head front): A's planes with B's cheek plates -----------------------------------------------------------
def mask_face(x, y, w, h):
    # 8x8: brow band, eye slits with the green glow, nose ridge, cheek plates, mouth slit, chin.
    if y == 0:
        return shade(STEEL, x, y, 2, 3)
    if y == 2 and x in (1, 2, 5, 6):
        return EYE if x in (2, 5) else (90, 200, 120)
    if y == 2:
        return STEEL[1]
    if y == 1:
        return STEEL[3] if 2 <= x <= 5 else STEEL[2]
    if y in (3, 4) and x in (3, 4):
        return STEEL[4] if x == 3 else STEEL[2]  # nose ridge, lit from the left
    if y in (3, 4, 5) and x in (0, 7):
        return STEEL[1]  # B: cheek plates' dark seam
    if y in (3, 4) and x in (1, 6):
        return STEEL[3] if x == 1 else STEEL[2]
    if y == 5 and 2 <= x <= 5:
        return DARK  # the mouth slit
    if y == 6:
        return STEEL[2] if 1 <= x <= 6 else STEEL[1]
    if y == 7:
        return STEEL[3] if 3 <= x <= 4 else STEEL[1]
    return shade(STEEL, x, y, 2, 5)


def hex_core(x, y, w, top):
    """A glowing hex core 4 wide and 3 tall on a gauntlet face, from row top (J's reference: the backs of the hands)."""
    r = y - top
    if r == 0 or r == 2:
        return CORE_RIM if 1 <= x <= w - 2 else BSTEEL[0]
    if r == 1:
        return CORE if 1 <= x <= w - 2 else CORE_MID
    return None


def suit(n=0):
    st = STYLES[n]
    steel = st["body"] == "steel"
    S = BSTEEL if steel else STEEL
    HOOD, TRIM = st["hood"], st["trim"]
    img = Image.new("RGBA", (128, 64), (0, 0, 0, 0))
    head = Box(img, 0, 0, 8, 8, 8)
    head.all(lambda f, x, y, w, h: mask_face(x, y, w, h) if f == "front" else shade(S, x, y, 1, 9))
    # Hood: a cube a size up from the head (10, at uv 64,24), the face left open, folds down the sides.
    hood = Box(img, 64, 24, 10, 10, 10)

    def hood_px(f, x, y, w, h):
        if f == "front":
            if 1 <= x <= 8 and y >= 1:
                return None
            return shade(HOOD, x, y, 3 if y == 0 else 1, 11)
        if f == "bottom":
            return None
        fold = 2 + (1 if (x + y // 3) % 4 == 0 else 0) - (1 if y > 6 else 0)
        return shade(HOOD, x, y, fold, 13)
    hood.all(hood_px)
    if steel:
        steel_body(img, TRIM)
    else:
        tunic_body(img)
    for u, v, su, sv in ((40, 16, 40, 32), (32, 48, 48, 48)):
        (heavy_arm if st["hands"] == "heavy" else cloth_arm)(img, u, v, su, sv, steel, TRIM)
    for u, v, pu, pv in ((0, 16, 0, 32), (16, 48, 0, 48)):
        (plated_leg if st["legs"] == "plated" else cloth_leg)(img, u, v, pu, pv, steel)
    img.alpha_composite(cape(st["cape"], st["edge"]), (64, 0))
    return img


def steel_body(img, trim):
    """J's steel reference, bold: two big chest plates with a round green core on each and one at the heart, joined by
    a lit line; segmented belly plates; a steel collar; the back plain plates with a spine."""
    S = BSTEEL
    body = Box(img, 16, 16, 8, 12, 4)

    def px(f, x, y, w, h):
        if f == "front":
            if y == 0:
                return trim[2] if x % 2 == 0 else trim[1]
            if y in (2, 3) and x in (1, 2, 5, 6):
                return CORE if (y == 2) == (x in (1, 6)) else CORE_MID  # the two chest cores
            if y in (2, 3) and x in (3, 4):
                return CORE_RIM  # the lit line between them
            if y == 4 and x in (3, 4):
                return CORE
            if y == 5 and x in (3, 4):
                return CORE_MID  # the heart core under it
            if 1 <= y <= 5:
                if x in (0, 7):
                    return S[1]
                return S[4] if (x < 4 and y <= 2) else S[3]
            if y == 6:
                return S[0]  # seam under the chest
            if 7 <= y <= 9:
                return S[0] if (x == 3 or y == 8) else S[3] if x < 4 else S[2]  # belly plates
            if y == 10:
                return trim[1] if x in (3, 4) else trim[0]  # belt
            return S[2]
        if f == "back":
            if y == 0:
                return trim[1]
            return S[3] if x in (3, 4) else S[2] if y % 4 else S[1]
        if f == "top":
            return S[3]
        return S[2] if y % 4 else S[1]
    body.all(px)
    jacket = Box(img, 16, 32, 8, 12, 4)

    def jx(f, x, y, w, h):
        # A raised breast plate rim on the overlay, so the plates stand off the body.
        if f == "front" and y == 6 and 1 <= x <= 6:
            return S[1]
        if f == "top" and (x in (0, w - 1)):
            return S[4]
        return None
    jacket.all(jx)


def tunic_body(img):
    # Body: green tunic, steel breastplate, gold collar, a belt.
    body = Box(img, 16, 16, 8, 12, 4)

    def body_px(f, x, y, w, h):
        if f == "front":
            if y == 0:
                return GOLD[2] if x % 2 == 0 else GOLD[1]
            if y in (1, 2) and 1 <= x <= 6:
                return shade(STEEL, x, y, 3 if x < 4 else 2, 15)
            if y in (3, 4, 5) and 1 <= x <= 6:
                return shade(STEEL, x, y, 2 if x < 4 else 1, 15)
            if y == 6:
                return GOLD[1] if x in (3, 4) else (44, 36, 22)
            return shade(GREEN, x, y, 1 + (1 if x in (3, 4) else 0), 17)
        if y == 0:
            return GOLD[1]
        if y == 6:
            return (44, 36, 22)
        return shade(GREEN, x, y, 1, 19)
    body.all(body_px)
    jacket = Box(img, 16, 32, 8, 12, 4)

    def jacket_px(f, x, y, w, h):
        # Pauldron edge and the tunic's skirt below the belt.
        if y == 0 and f in ("top",):
            return shade(GREEN, x, y, 2, 21)
        if y >= 9 and f in ("front", "back", "left", "right"):
            return shade(GREEN, x, y, 2 if (x % 3) else 1, 23)
        return None
    jacket.all(jacket_px)


def cloth_arm(img, u, v, su, sv, steel, trim):
    S = BSTEEL if steel else STEEL
    a = Box(img, u, v, 4, 12, 4)

    def px(f, x, y, w, h):
        if f == "top":
            return shade(S, x, y, 3, 25)
        if y <= 3:
            return shade(S, x, y, 2, 27) if steel else shade(GREEN, x, y, 2, 27)  # sleeve
        if y == 4:
            return trim[2]
        if y >= 10:
            return shade(S, x, y, 1, 29)  # fingers' backs
        return shade(S, x, y, 3 if f in ("front", "right") else 2, 31)  # the gauntlet
    a.all(px)
    s = Box(img, su, sv, 4, 12, 4)

    def sx(f, x, y, w, h):
        if y in (5, 7) and f in ("front", "back", "left", "right"):
            return S[4] if x % 2 == 0 else S[3]  # ridges on the gauntlet
        if y <= 1 and f != "bottom":
            return shade(S, x, y, 3, 33)  # pauldron
        return None
    s.all(sx)


def heavy_arm(img, u, v, su, sv, steel, trim):
    """J's reference gauntlets, as blocks: a big forearm plate, a glowing hex core on the back of the hand (both outer
    faces and the front, so it shows hanging or raised), a bright knuckle row and plated fingers."""
    S = BSTEEL if steel else STEEL
    a = Box(img, u, v, 4, 12, 4)

    def px(f, x, y, w, h):
        if f == "top":
            return S[3]
        if f == "bottom":
            return S[1] if x % 2 else S[2]  # finger ends
        if y <= 3:
            if steel:
                return S[3] if y == 0 else S[2]  # the upper arm's plate
            return shade(GREEN, x, y, 2, 27)
        if y == 4:
            return trim[2]  # cuff rim
        if f != "back" and 7 <= y <= 9:
            c = hex_core(x, y, w, 7)
            if c is not None:
                return c
        if y in (5, 6):
            return S[4] if f in ("front", "right") else S[3]  # the forearm plate, lit
        if y == 10:
            return S[4]  # knuckles
        return S[3] if x % 2 == 0 else S[1]  # plated fingers
    a.all(px)
    s = Box(img, su, sv, 4, 12, 4)

    def sx(f, x, y, w, h):
        if f in ("front", "back", "left", "right") and y == 4:
            return S[4]  # the cuff flares out
        if f in ("front", "back", "left", "right") and y == 10 and x % 2 == 0:
            return S[4]  # knuckle studs stand off the hand
        if y <= 1 and f != "bottom":
            return S[3] if y == 0 else S[2]  # pauldron
        return None
    s.all(sx)


def cloth_leg(img, u, v, pu, pv, steel):
    S = BSTEEL if steel else STEEL
    l = Box(img, u, v, 4, 12, 4)

    def px(f, x, y, w, h):
        if y >= 8:
            return shade(S, x, y, 2, 35)  # greaves
        if y == 7:
            return GOLD[1]
        return shade(GREEN, x, y, 1, 37)
    l.all(px)
    p = Box(img, pu, pv, 4, 12, 4)

    def ox(f, x, y, w, h):
        if y <= 3 and f in ("front", "back", "left", "right"):
            return shade(GREEN, x, y, 2, 39)  # the skirt over the thighs
        if y == 10 and f == "front":
            return S[4]
        return None
    p.all(ox)


def plated_leg(img, u, v, pu, pv, steel):
    """J's reference legs, as blocks: a hip plate, segmented thigh plates, a knee cap that stands off the leg, a shin
    guard with a lit ridge, a heavy boot; no cloth over them, so the plates show."""
    S = BSTEEL if steel else STEEL
    l = Box(img, u, v, 4, 12, 4)

    def px(f, x, y, w, h):
        if f == "bottom":
            return S[0]
        if f == "top":
            return S[2]
        lit = f in ("front", "right")
        if y in (2, 7):
            return S[0]  # seams between the plates
        if y <= 1:
            return S[2]  # hip plate
        if y <= 4:
            return S[3] if lit else S[2]  # thigh plates
        if y in (5, 6):
            if f == "front":
                return S[4] if 1 <= x <= 2 else S[1]  # knee cap
            return S[2]
        if y <= 10:
            if f == "front":
                return S[4] if x == 1 else S[3] if x == 2 else S[2]  # shin guard, the ridge lit
            return S[2] if lit else S[1]
        return S[1] if f != "front" else S[2]  # the boot
    l.all(px)
    p = Box(img, pu, pv, 4, 12, 4)

    def ox(f, x, y, w, h):
        if f == "front" and y in (5, 6) and 1 <= x <= 2:
            return S[4] if y == 5 else S[3]  # the knee cap stands off
        if f == "front" and y == 8 and 1 <= x <= 2:
            return S[3]  # top of the shin guard
        return None
    p.all(ox)


def cape(pal=RED, edge=GOLD):
    """Cape cube 12 x 20 x 1 at uv 0,0 (Doom's model): a coloured field, an edge, folds."""
    img = Image.new("RGBA", (32, 32), (0, 0, 0, 0))
    c = Box(img, 0, 0, 12, 20, 1)
    lo, hi = edge[1], edge[2]

    def px(f, x, y, w, h):
        rim = x == 0 or x == w - 1 or y == h - 1
        if f in ("left", "right", "top", "bottom"):
            return lo
        if rim:
            return hi if (x + y) % 2 else lo
        fold = 2 if (x % 4 == 1) else 1 if (x % 4 == 3) else 2
        return shade(pal, x, y, min(fold, len(pal) - 1), 41)
    c.all(px)
    return img


def mask_item():
    """The 16x16 inventory icon: the mask, front on, green eyes."""
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    rows = [
        "....hhhhhhhh....",
        "...hssssssssh...",
        "..hsSSSSSSSSsh..",
        "..hsSSSSSSSSsh..",
        "..hSsEEssEEsSh..",
        "..hssggssggssh..",
        "..hcsssNNsssch..",
        "..hcSssNNssSch..",
        "..hcssssssssch..",
        "..hcssmmmmssch..",
        "..hhcsssssschh..",
        "...hcssssssch...",
        "....hssSSssh....",
        ".....hssssh.....",
        "......hhhh......",
        "................",
    ]
    col = {"h": STEEL[0], "s": STEEL[2], "S": STEEL[3], "E": EYE, "g": (90, 200, 120), "c": STEEL[1],
           "N": STEEL[4], "m": DARK}
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch in col:
                img.putpixel((x, y), col[ch] + (255,))
    return img


# ---- runes: J's rune, crosses inside a ring of staffs ----------------------------------------------------------------
def rune(size, signs, seed, inner_crosses):
    """White on nothing (the game tints it). A ring, staffs round it, a big cross and small crosses set neatly inside."""
    S = size * 4  # draw large, shrink for smooth edges
    img = Image.new("RGBA", (S, S), (0, 0, 0, 0))
    g = ImageDraw.Draw(img)
    c = S / 2
    W = (255, 255, 255, 255)

    def ring(r, w):
        g.ellipse([c - r, c - r, c + r, c + r], outline=W, width=int(w))
    ring(S * 0.48, S * 0.014)
    ring(S * 0.355, S * 0.010)
    ring(S * 0.335, S * 0.004)
    import math
    n = seed
    for i in range(signs):
        a = i / signs * math.tau
        r0, r1 = S * 0.375, S * 0.455
        sx, sy = math.sin(a), -math.cos(a)
        tx, ty = math.cos(a), math.sin(a)
        g.line([c + sx * r0, c + sy * r0, c + sx * r1, c + sy * r1], fill=W, width=int(S * 0.012))
        # arms that no two staffs share (a seeded walk, as the Builder draws them)
        for k in range(2 + (n % 2)):
            n = (n * 16807) % 2147483647
            t = r0 + (r1 - r0) * (0.2 + 0.2 * (n % 4))
            side = 1 if (n >> 3) % 2 else -1
            up = S * 0.02 * (1 if (n >> 5) % 2 else -1)
            px, py = c + sx * t, c + sy * t
            g.line([px, py, px + tx * side * S * 0.025 + sx * up, py + ty * side * S * 0.025 + sy * up], fill=W, width=int(S * 0.008))
        b = a + math.pi / signs
        g.line([c + math.sin(b) * S * 0.46, c - math.cos(b) * S * 0.46, c + math.sin(b) * S * 0.37, c - math.cos(b) * S * 0.37], fill=W, width=int(S * 0.006))

    def cross(x, y, arm, w):
        g.line([x - arm, y, x + arm, y], fill=W, width=int(w))
        g.line([x, y - arm, x, y + arm], fill=W, width=int(w))
    # J's rune: the big cross, its arms ending in short bars ...
    arm = S * 0.30
    cross(c, c, arm, S * 0.018)
    for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        x, y = c + dx * arm, c + dy * arm
        if dx:
            g.line([x, y - S * 0.035, x, y + S * 0.035], fill=W, width=int(S * 0.012))
        else:
            g.line([x - S * 0.035, y, x + S * 0.035, y], fill=W, width=int(S * 0.012))
    # ... and smaller crosses placed neatly within: one in each quarter, and a ring of tiny ones between.
    for dx, dy in ((1, 1), (1, -1), (-1, 1), (-1, -1)):
        cross(c + dx * S * 0.15, c + dy * S * 0.15, S * 0.055, S * 0.011)
    if inner_crosses:
        for i in range(8):
            a = (i + 0.5) / 8 * math.tau
            cross(c + math.sin(a) * S * 0.255, c - math.cos(a) * S * 0.255, S * 0.022, S * 0.007)
    g.ellipse([c - S * 0.04, c - S * 0.04, c + S * 0.04, c + S * 0.04], outline=W, width=int(S * 0.008))
    return img.resize((size, size), Image.LANCZOS)


def hand_rune():
    """The rune on Doom's palm and the back of his gauntlet (32x32): J's cross with small crosses inside, no star."""
    return rune(32, 8, 23, False)


def beam():
    """Across the beam (u along, v across): a soft gaussian falloff, white; the game tints it."""
    import math
    img = Image.new("RGBA", (16, 64), (0, 0, 0, 0))
    for y in range(64):
        d = abs((y + 0.5) / 64 - 0.5) * 2
        a = int(255 * math.exp(-d * d * 5.5) * (1 - d ** 8))
        for x in range(16):
            img.putpixel((x, y), (255, 255, 255, a))
    return img


def flare():
    import math
    img = Image.new("RGBA", (64, 64), (0, 0, 0, 0))
    for y in range(64):
        for x in range(64):
            d = math.hypot((x + 0.5) / 32 - 1, (y + 0.5) / 32 - 1)
            a = int(255 * max(0.0, math.exp(-d * d * 6) - 0.002))
            img.putpixel((x, y), (255, 255, 255, a))
    return img


def suit_glow(n=0):
    """Only the suit's lit pixels (the eyes and the cores), for the always-bright layer."""
    src = suit(n)
    img = Image.new("RGBA", src.size, (0, 0, 0, 0))
    for y in range(src.height):
        for x in range(src.width):
            c = src.getpixel((x, y))
            if c[3] and c[:3] in (EYE, (90, 200, 120), CORE, CORE_MID, CORE_RIM):
                img.putpixel((x, y), c)
    return img


TEXTURES = {
    "entity/doom/suit.png": suit,
    "entity/doom/suit_glow.png": suit_glow,
    **{f"entity/doom/suit_{n}.png": (lambda n=n: suit(n)) for n in range(1, len(STYLES))},
    **{f"entity/doom/suit_glow_{n}.png": (lambda n=n: suit_glow(n)) for n in range(1, len(STYLES))},
    "misc/doom/beam.png": beam,
    "misc/doom/flare.png": flare,
    "item/doom_mask.png": mask_item,
    "misc/doom/rune_wrist.png": lambda: rune(256, 12, 11, True),
    "misc/doom/rune_palm.png": lambda: rune(256, 8, 42, False),
    "misc/doom/rune_hand.png": hand_rune,
}

# Where each texture sits on the design sheet, and how big it is drawn there (pixels per texel).
SHEET = [
    ("entity/doom/suit.png", 0, 0, 6, "Suit: mask, armour, gauntlets (skin layout) | cape (top right) | hood (below it)"),
    ("item/doom_mask.png", 820, 0, 8, "Mask (item)"),
    ("misc/doom/rune_hand.png", 820, 160, 4, "Rune on his hand"),
    ("misc/doom/rune_wrist.png", 0, 420, 1, "Rune circle, wrist (big)"),
    ("misc/doom/rune_palm.png", 280, 420, 1, "Rune circle, palm (small)"),
]


def write():
    for rel, fn in TEXTURES.items():
        p = os.path.join(ROOT, rel)
        os.makedirs(os.path.dirname(p), exist_ok=True)
        fn().save(p)
        print("wrote", rel)


def sheet(out):
    """Every texture on one labelled page, scaled up and pixel-sharp, for J to draw over."""
    W, H = 1100, 720
    img = Image.new("RGBA", (W, H), (24, 26, 32, 255))
    g = ImageDraw.Draw(img)
    for rel, x, y, k, label in SHEET:
        t = Image.open(os.path.join(ROOT, rel)).convert("RGBA")
        big = t.resize((t.width * k, t.height * k), Image.NEAREST)
        g.rectangle([x + 10 - 1, y + 30 - 1, x + 10 + big.width, y + 30 + big.height], outline=(70, 74, 86, 255))
        img.alpha_composite(big, (x + 10, y + 30))
        g.text((x + 10, y + 10), label, fill=(220, 224, 232, 255))
    os.makedirs(os.path.dirname(os.path.abspath(out)), exist_ok=True)
    img.save(out)
    print("sheet", out)


def take(src):
    """J's drawn sheet back into the textures: each box read at the sheet's scale, pixel centres."""
    img = Image.open(src).convert("RGBA")
    for rel, x, y, k, _ in SHEET:
        t = Image.open(os.path.join(ROOT, rel)).convert("RGBA")
        out = Image.new("RGBA", t.size)
        for ty in range(t.height):
            for tx in range(t.width):
                out.putpixel((tx, ty), img.getpixel((x + 10 + tx * k + k // 2, y + 30 + ty * k + k // 2)))
        out.save(os.path.join(ROOT, rel))
        print("took", rel)


if __name__ == "__main__":
    a = sys.argv[1:]
    if "--take" in a:
        take(a[a.index("--take") + 1])
    else:
        write()
    if "--sheet" in a:
        sheet(a[a.index("--sheet") + 1])
