"""python crop.py <shots folder> <out folder>   cuts the carriage pictures to the carriage: carriage_<kind>_side.png (three-quarter) and _back.png"""
import glob, os, sys
from PIL import Image
for f in glob.glob(sys.argv[1] + "/*.png"):
    n = os.path.basename(f)
    kind, view = n.split("_")[1], "side" if n.endswith("_q.png") else "back"
    i = Image.open(f).convert("RGB")
    w, h = i.size
    i.crop((int(w * 0.16), int(h * 0.2), int(w * 0.86), int(h * 0.84))).save("%s/carriage_%s_%s.png" % (sys.argv[2], kind, view))
