"""python sheet.py <out.png> <columns> <cell px> <pictures...>: pictures side by side"""
import os, sys
from PIL import Image, ImageDraw
out, cols, cell, pics = sys.argv[1], int(sys.argv[2]), int(sys.argv[3]), sys.argv[4:]
first = Image.open(pics[0])
ch = round(cell * first.height / first.width)
w = Image.new("RGB", (cols * cell, ((len(pics) + cols - 1) // cols) * ch))
d = ImageDraw.Draw(w)
for i, p in enumerate(pics):
    x, y = i % cols * cell, i // cols * ch
    w.paste(Image.open(p).convert("RGB").resize((cell, ch), Image.LANCZOS), (x, y))
    d.text((x + 6, y + 5), os.path.basename(p)[:-4].replace("_", " "), fill=(255, 255, 255), stroke_width=1, stroke_fill=(0, 0, 0))
w.save(out)
