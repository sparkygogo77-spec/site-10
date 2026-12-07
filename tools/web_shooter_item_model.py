"""WEB4 line 7: the web-shooter's 3D item model (ground, inventory, item frame) from the worn shooter's boxes.

The worn shooter is drawn in arm pixels by WebShooterModel.parts() from ArmMap's numbers (wide right arm). This
script copies those boxes into a Minecraft item model (models/item/web_shooter.json), the band and rims made hollow so
it reads as a cuff off the wrist, scaled x2 about the middle of the 16 px block, plus a swatch texture of its colours
(textures/item/web_shooter_model.png). Rerun it after changing ArmMap or WebShooterModel's parts.

    python tools/web_shooter_item_model.py
"""
import json
import os

from PIL import Image

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "src", "main", "resources", "assets", "lanternring")

# ArmMap, wide right arm (pixels).
OUTER, INNER, HALF_DEPTH = -3.0, 1.0, 2.0
WRIST_FROM, WRIST_TO, CUFF_GAP = 5.6, 8.4, 0.35
NOZZLE_TIP, NOZZLE_OUT = 9.3, 1.1

# WebShooterModel colours, in swatch order.
COLOURS = {
    "gunmetal": 0x2F343B,
    "silver": 0xB4BBC4,
    "bright": 0xD2D7DE,
    "dark": 0x1C1F24,
    "web": 0xF2F2F0,
    "lining": 0x171A1E,
}
NAMES = list(COLOURS)


def swatch():
    img = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for k, name in enumerate(NAMES):
        c = COLOURS[name]
        rgb = ((c >> 16) & 255, (c >> 8) & 255, c & 255, 255)
        u, v = 4 * (k % 4), 4 * (k // 4)
        for x in range(u, u + 4):
            for y in range(v, v + 4):
                img.putpixel((x, y), rgb)
    img.save(os.path.join(ROOT, "textures", "item", "web_shooter_model.png"))


def parts():
    """The boxes, arm pixels: (x0, y0, z0, x1, y1, z1, colour)."""
    x0, y0, z0 = OUTER - CUFF_GAP, WRIST_FROM, -HALF_DEPTH - CUFF_GAP
    x1, y1, z1 = INNER + CUFF_GAP, WRIST_TO, HALF_DEPTH + CUFF_GAP
    out = []

    def ring(ax0, ay0, az0, ax1, ay1, az1, colour, t=0.5):
        # Four walls round the wrist's hole instead of one solid box.
        out.append((ax0, ay0, az0, ax0 + t, ay1, az1, colour))
        out.append((ax1 - t, ay0, az0, ax1, ay1, az1, colour))
        out.append((ax0 + t, ay0, az0, ax1 - t, ay1, az0 + t, colour))
        out.append((ax0 + t, ay0, az1 - t, ax1 - t, ay1, az1, colour))

    ring(x0, y0 + 0.4, z0, x1, y1 - 0.4, z1, "gunmetal")
    r = 0.15
    ring(x0 - r, y0, z0 - r, x1 + r, y0 + 0.4, z1 + r, "silver", 0.65)
    ring(x0 - r, y1 - 0.4, z0 - r, x1 + r, y1, z1 + r, "silver", 0.65)
    # A dark lining just inside the band, so the hole reads as a hole.
    ring(x0 + 0.5, y0 + 0.4, z0 + 0.5, x1 - 0.5, y1 - 0.4, z1 - 0.5, "lining", 0.1)
    # The housing on the palm side, its nozzle toward the fist and the web bead in its mouth.
    out.append((x1, y0 + 0.4, -1.3, x1 + 0.75, y1 - 0.2, 1.3, "bright"))
    out.append((x1 + 0.15, y1 - 0.2, -0.45, x1 + NOZZLE_OUT, NOZZLE_TIP, 0.45, "dark"))
    out.append((x1 + 0.3, NOZZLE_TIP, -0.3, x1 + NOZZLE_OUT - 0.15, NOZZLE_TIP + 0.15, 0.3, "web"))
    # Two cartridge studs on the back.
    out.append((x0 - 0.45, y0 + 0.8, -0.45, x0, y0 + 1.4, 0.45, "silver"))
    out.append((x0 - 0.45, y0 + 1.7, -0.45, x0, y0 + 2.3, 0.45, "silver"))
    return out


def model():
    boxes = parts()
    lo = [min(b[i] for b in boxes) for i in range(3)]
    hi = [max(b[3 + i] for b in boxes) for i in range(3)]
    mid = [(lo[i] + hi[i]) / 2 for i in range(3)]
    s = 2.0

    def place(v, i):
        # Arm y runs down the arm to the fist: the fist end (the nozzle) goes up in the model.
        d = (v - mid[i]) * s
        return round(8 + (-d if i == 1 else d), 4)

    elements = []
    for (ax0, ay0, az0, ax1, ay1, az1, colour) in boxes:
        k = NAMES.index(colour)
        u, v = 4 * (k % 4), 4 * (k // 4)
        uv = [u + 1, v + 1, u + 3, v + 3]
        fr = [place(ax0, 0), place(ay1, 1), place(az0, 2)]
        to = [place(ax1, 0), place(ay0, 1), place(az1, 2)]
        elements.append({
            "from": fr,
            "to": to,
            "faces": {f: {"uv": uv, "texture": "#shooter"} for f in ("north", "east", "south", "west", "up", "down")},
        })
    return {
        "credit": "WEB4: tools/web_shooter_item_model.py from WebShooterModel.parts()",
        "textures": {"shooter": "lanternring:item/web_shooter_model", "particle": "lanternring:item/web_shooter_model"},
        "elements": elements,
        "display": {
            # Worn on the wrist (WebShooterModel draws it there): the held item itself stays hidden.
            "thirdperson_righthand": {"scale": [0, 0, 0]},
            "thirdperson_lefthand": {"scale": [0, 0, 0]},
            "firstperson_righthand": {"scale": [0, 0, 0]},
            "firstperson_lefthand": {"scale": [0, 0, 0]},
            # On the ground: stood on its band and tipped back, like the dropped ring.
            "ground": {"rotation": [70, 0, 0], "translation": [0, 2, 0], "scale": [0.5, 0.5, 0.5]},
            # The inventory slot: three-quarter view, nozzle up and toward you.
            "gui": {"rotation": [25, -135, 0], "translation": [0, 0, 0], "scale": [0.78, 0.78, 0.78]},
            # Item frame: looking into the cuff from the side, the housing showing.
            "fixed": {"rotation": [0, 90, 0], "translation": [0, 0, 0], "scale": [0.8, 0.8, 0.8]},
            "head": {"rotation": [0, 0, 0], "translation": [0, 13, 0], "scale": [0.6, 0.6, 0.6]},
        },
    }


if __name__ == "__main__":
    swatch()
    path = os.path.join(ROOT, "models", "item", "web_shooter.json")
    with open(path, "w", encoding="utf-8", newline="\n") as f:
        json.dump(model(), f, indent="\t")
        f.write("\n")
    print("wrote", path)
