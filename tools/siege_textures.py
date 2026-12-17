"""SIEGENIGHT: the siege brute's skin, painted over J's Cinder zombie (the model it shares), pixel by pixel.

Run:  python tools/siege_textures.py
In:   src/main/resources/assets/lanternring/textures/ktm/zm_cinder.png  (and ktm/zm_cinder.ktm, the rig)
Out:  textures/ktm/zm_brute.png and ktm/zm_brute.ktm (the same boxes and clips; only the skin differs)

What changes: the Cinder's ember cracks burn a deep blood red instead of orange; its grey and brown rags become riveted
iron plates (a 4-pixel plate grid, a light top edge and a dark bottom edge on each plate, a rivet in each plate's corner);
its bare flesh goes darker and bruised. Pixel art stays pixel art: every change is per pixel on the same 128 px sheet.
"""
import os
import shutil

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
RES = os.path.join(HERE, "..", "src", "main", "resources", "assets", "lanternring")


def hsv(r, g, b):
    mx, mn = max(r, g, b), min(r, g, b)
    v = mx / 255.0
    s = 0 if mx == 0 else (mx - mn) / mx
    if mx == mn:
        h = 0
    elif mx == r:
        h = ((g - b) / (mx - mn)) % 6
    elif mx == g:
        h = (b - r) / (mx - mn) + 2
    else:
        h = (r - g) / (mx - mn) + 4
    return h * 60, s, v


def main():
    src = Image.open(os.path.join(RES, "textures", "ktm", "zm_cinder.png")).convert("RGBA")
    out = src.copy()
    px, w, h = out.load(), src.width, src.height
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            hue, sat, val = hsv(r, g, b)
            if sat > 0.45 and val > 0.35 and (hue < 50 or hue > 340):
                # Embers: blood red, a little darker at the edges of a crack.
                k = val
                px[x, y] = (int(150 + 100 * k), int(10 + 30 * k * k), int(18 + 20 * k), a)
            elif sat < 0.4 and 0.08 < val < 0.8:
                # Rags and grey skin: riveted iron plate.
                gx, gy = x % 4, y % 4
                base = 78 + int(val * 90)
                if gy == 0:
                    base += 34
                elif gy == 3:
                    base -= 30
                if gx == 3:
                    base -= 14
                if gx == 0 and gy == 0:
                    base += 50
                base = max(20, min(210, base))
                px[x, y] = (base, base + 3, base + 10, a)
            else:
                # Flesh and dark: darker, bruised toward purple.
                px[x, y] = (int(r * 0.62 + 10), int(g * 0.5), int(b * 0.62 + 14), a)
    out.save(os.path.join(RES, "textures", "ktm", "zm_brute.png"))
    shutil.copyfile(os.path.join(RES, "ktm", "zm_cinder.ktm"), os.path.join(RES, "ktm", "zm_brute.ktm"))
    print("zm_brute.png and zm_brute.ktm written")


if __name__ == "__main__":
    main()
