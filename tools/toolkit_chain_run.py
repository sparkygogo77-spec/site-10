"""🪚 TOOLKIT: the running chainsaw's moving chain. Reads models/item/chainsaw.json (from toolkit_assets.py) and writes
models/item/chainsaw_run.json (the same model on an animated texture) and textures/item/chainsaw_run.png(.mcmeta): the
chainsaw texture four times over, the chain's faces repainted with links that move one texel a frame, so the chain runs
whenever the engine does (items/chainsaw.json picks it from the saw's custom model data, which the server sets).
Run after toolkit_assets.py: python tools/toolkit_chain_run.py"""
import json
import os

from PIL import Image

HERE = os.path.dirname(os.path.abspath(__file__))
A = os.path.join(HERE, "../src/main/resources/assets/lanternring")
FRAMES = 4
LINK = [(214, 218, 224), (132, 136, 142), (52, 54, 58), (88, 90, 96)]

model = json.load(open(os.path.join(A, "models/item/chainsaw.json"), encoding="utf-8"))
tex = Image.open(os.path.join(A, "textures/item/chainsaw.png")).convert("RGBA")
size = tex.size[0]
k = size / 16.0
rects = []
for el in model["elements"]:
    if not el.get("name", "").startswith("chain_"):
        continue
    for face in el["faces"].values():
        u1, v1, u2, v2 = face["uv"]
        x0, x1 = sorted((round(u1 * k), round(u2 * k)))
        y0, y1 = sorted((round(v1 * k), round(v2 * k)))
        rects.append((x0, y0, max(x1, x0 + 1), max(y1, y0 + 1)))

strip = Image.new("RGBA", (size, size * FRAMES))
for f in range(FRAMES):
    frame = tex.copy()
    px = frame.load()
    for (x0, y0, x1, y1) in rects:
        along_x = (x1 - x0) >= (y1 - y0)
        for y in range(y0, y1):
            for x in range(x0, x1):
                i = (x if along_x else y) + f
                c = LINK[i % 4]
                # Keep the tooth faces' own shading a little: mix 70/30 with what was painted.
                o = px[x, y]
                px[x, y] = (int(c[0] * 0.7 + o[0] * 0.3), int(c[1] * 0.7 + o[1] * 0.3), int(c[2] * 0.7 + o[2] * 0.3), o[3] or 255)
    strip.paste(frame, (0, f * size))
strip.save(os.path.join(A, "textures/item/chainsaw_run.png"))
with open(os.path.join(A, "textures/item/chainsaw_run.png.mcmeta"), "w", encoding="utf-8", newline="\n") as fh:
    json.dump({"animation": {"frametime": 1, "interpolate": False}}, fh, indent="\t")
    fh.write("\n")

run = json.loads(json.dumps(model))
for key in list(run.get("textures", {})):
    if run["textures"][key].endswith("item/chainsaw"):
        run["textures"][key] = "lanternring:item/chainsaw_run"
with open(os.path.join(A, "models/item/chainsaw_run.json"), "w", encoding="utf-8", newline="\n") as fh:
    json.dump(run, fh, indent="\t")
    fh.write("\n")

items = {"model": {"type": "minecraft:range_dispatch", "property": "minecraft:custom_model_data", "index": 0,
                   "entries": [{"threshold": 0.5, "model": {"type": "minecraft:model", "model": "lanternring:item/chainsaw_run"}}],
                   "fallback": {"type": "minecraft:model", "model": "lanternring:item/chainsaw"}}}
with open(os.path.join(A, "items/chainsaw.json"), "w", encoding="utf-8", newline="\n") as fh:
    json.dump(items, fh, indent="\t")
    fh.write("\n")
print("chain faces", len(rects), "frames", FRAMES, "texture", size)
