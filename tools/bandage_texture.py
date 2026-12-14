"""WOUNDSALL: the bandage's 16x16 picture: a roll of linen seen a little from above, its end hanging, one old stain."""
from PIL import Image
im = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
P = {"o": (92, 78, 60), "a": (244, 236, 216), "b": (226, 214, 188), "c": (200, 186, 156), "d": (168, 152, 122), "h": (120, 102, 80), "r": (140, 44, 36), "s": (176, 84, 68)}
rows = [
"................", "................", "....oooooo......", "...oaaaaaboo....", "..oaabbbbaabo...", "..oabdhhdbabco..", "..oabhoohbabco..", "..oabdhhdbabco..",
"..ooabbbbaobco..", "..oboaaaaobbco..", "..obaoooobbbco..", "..obabrrbbbbcoo.", "..ocbbrsbbbccobo", "...occbbbbccoabo", "....ooccccooabco", "......oooo.ooo.."]
for y, r in enumerate(rows):
    for x, c in enumerate(r):
        if c != ".":
            im.putpixel((x, y), P[c] + (255,))
im.save("src/main/resources/assets/lanternring/textures/item/bandage.png")
