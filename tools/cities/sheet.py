"""python sheet.py <out.jpg> <row height> <columns> <png>...   one small contact sheet, for a cheap look."""
import sys
from PIL import Image
out, h, n = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
ims = [Image.open(p).convert("RGB") for p in sys.argv[4:]]
ims = [i.resize((max(1, int(i.width * h / i.height)), h), 1) for i in ims]
rows = [ims[i:i + n] for i in range(0, len(ims), n)]
W = max(sum(i.width + 6 for i in r) for r in rows)
s = Image.new("RGB", (W, len(rows) * (h + 6)), (20, 22, 28))
for y, r in enumerate(rows):
    x = 0
    for i in r:
        s.paste(i, (x, y * (h + 6)))
        x += i.width + 6
s.save(out, quality=86)
print(s.size)
