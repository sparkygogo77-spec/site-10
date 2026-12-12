"""🧟 ZOMBIEFINISH: the game lays a glow picture over the model by its alpha (it does not add light), so black must be empty:
every textures/ktm/*_e.png keeps its lit pixels and loses the rest. Run after tools/glb_to_ktm.py. Safe to run again."""
import glob, os
import numpy as np
from PIL import Image
for p in glob.glob(os.path.join(os.path.dirname(__file__), "../../src/main/resources/assets/lanternring/textures/ktm/*_e.png")):
    a = np.array(Image.open(p).convert("RGBA")); m = a[..., :3].max(2)
    lit = m > 14
    out = a.copy(); out[~lit] = 0
    out[..., 3] = np.where(lit, np.minimum(a[..., 3], np.clip(m.astype(int) * 2, 0, 255)), 0)
    if (out != a).any(): Image.fromarray(out.astype(np.uint8)).save(p, optimize=True); print(os.path.basename(p), f"{lit.mean():.1%} lit")
