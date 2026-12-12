"""python tools/bluevillage/build.py <creatures folder>   (from the mod's root)
Writes the game's rigs and textures, and the Builder's files: creatures/bluevillager/bluevillager_<job>.glb (+ .bbmodel, card),
creatures/carriage/hope_carriage.glb (carriage, horse, coachman and a passenger together) and carriage_horse.glb."""
import json, os, sys
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import rig
from rig import glb
import villager, carriage

A = "src/main/resources/assets/lanternring/"
suit, suit_glow = Image.open(A + "textures/entity/blue_villager.png").convert("RGBA"), Image.open(A + "textures/entity/blue_villager_glow.png").convert("RGBA")
rig.EMBLEM = suit.crop((21, 100, 43, 122))
out = sys.argv[1]
V, C, H = villager.outfits(), carriage.carriage(), carriage.horse()
for d in (A + "cuberig", A + "textures/entity/cuberig", out + "/bluevillager", out + "/carriage"):
    os.makedirs(d, exist_ok=True)
for r in (V, C, H):
    r.bake()
    with open(A + "cuberig/%s.json" % r.name, "w", encoding="utf-8", newline="\n") as f:
        json.dump(r.game_json(), f, separators=(",", ":"))
    r.tex.save(A + "textures/entity/cuberig/%s.png" % r.name, optimize=True)
    r.glow.save(A + "textures/entity/cuberig/%s_glow.png" % r.name, optimize=True)
    print(r.name, len(r.cubes), "boxes", r.size, "px", len(r.clips), "clips", os.path.getsize(A + "cuberig/%s.json" % r.name) // 1024, "KB")


def card(folder, name, title, why, clips, boxes, size, rigs):
    with open("%s/%s/%s.card.json" % (out, folder, name), "w", encoding="utf-8", newline="\n") as f:
        json.dump(dict(model=name, glb=name + ".glb", view="model", fps=20, units="blocks (1 block = 1 m), seconds", lane="BLUEVILLAGE", round=1, title=title, why=why, kind="boxes", box_count=boxes,
                       size=size, rights="original model and original pixel art", source="mc-bluevillage/tools/bluevillage", in_game="the same boxes and the same clips (CubeRig)",
                       clips=[dict(name=c, loop=all(rigs[i].clips[n]["loop"] for i, n, _ in u), seconds=round(max(rigs[i].clips[n]["len"] / o.get("speed", 1) for i, n, o in u), 2)) for c, u in clips.items()]), f, indent=1)


extra = [(suit, suit_glow, "blue_villager", villager.suit_boxes())]
for job in villager.JOBS + ["plain"]:
    work = villager.WORK.get(job)
    clips = {}
    for c, m in V.clips.items():
        if c.startswith("work_") and c != work:
            continue
        if c.startswith("drive") and job != "coachman":
            continue
        o = dict(dy=-9.5) if m.get("ground") else {}
        clips[c] = [(0, c, o)]
    name = "bluevillager_" + job
    glb("%s/bluevillager/%s.glb" % (out, name), [dict(rig=V, groups={job}, extra=extra)], clips)
    n = 7 + sum(1 for c in V.cubes if c["group"] == job)
    card("bluevillager", name, "Blue Lantern villager · " + job, "the suit you know, with the %s's own clothes, tool and work move" % job, clips, n, dict(height_blocks=2.1), [V])
with open(out + "/bluevillager/bluevillager_outfits.bbmodel", "w", encoding="utf-8") as f:
    json.dump(V.bbmodel(), f)

hz = -(carriage.FRONT + carriage.HITCH)
seat = 0.6 * 16
parts = [dict(rig=C, prefix="c_"), dict(rig=H, prefix="h_", at=(0, 0, hz)), dict(rig=V, prefix="d_", groups={"coachman"}, extra=extra, at=(0, 31.4 - seat, -17)),
         dict(rig=V, prefix="p_", groups={"cartographer"}, extra=extra, at=(6, 28 - seat, 20.5)), dict(rig=V, prefix="q_", groups={"farmer"}, extra=extra, at=(-6, 28 - seat, -3.4), turn=180)]
O = {}
clips = {
    "carriage_idle": [(0, "carriage_idle", O), (1, "stand", dict(speed=1.25)), (2, "drive", O), (3, "sit", O), (4, "sit", O)],
    "carriage_start": [(0, "carriage_start", O), (1, "pull", O), (2, "drive_start", O), (3, "hurt", dict(speed=0.5)), (4, "sit", O)],
    "carriage_walk": [(0, "carriage_walk", O), (1, "walk", dict(speed=1.2)), (2, "drive", O), (3, "sit", O), (4, "sit", O)],
    "carriage_trot": [(0, "carriage_trot", O), (1, "trot", dict(speed=1.05)), (2, "drive", O), (3, "sit", dict(speed=2)), (4, "sit", dict(speed=2))],
    "carriage_stop": [(0, "carriage_stop", O), (1, "halt", O), (2, "drive_stop", O), (3, "sit", O), (4, "sit", O)],
    "carriage_board": [(0, "carriage_board", O), (1, "stand", O), (2, "drive", O), (3, "board", dict(speed=0.5)), (4, "sit", O)],
    "carriage_bell": [(0, "carriage_bell", O), (1, "neigh", O), (2, "drive", O), (3, "sit", O), (4, "sit", O)],
    "carriage_hurt": [(0, "carriage_hurt", O), (1, "hurt", O), (2, "drive", O), (3, "sit", O), (4, "sit", O)],
}
clips["carriage_start"][3] = (3, "sit", O)
glb(out + "/carriage/hope_carriage.glb", parts, clips)
card("carriage", "hope_carriage", "Hope Carriage", "a striped-roof carriage with two benches, hanging blue lanterns and luggage; a grey carriage horse draws it and a coachman drives", clips, len(C.cubes) + len(H.cubes), dict(length_blocks=8.2, height_blocks=4.9, width_blocks=2.5), [C, H, V, V, V])
hc = {c: [(0, c, O)] for c in H.clips}
glb(out + "/carriage/carriage_horse.glb", [dict(rig=H)], hc)
card("carriage", "carriage_horse", "Carriage horse", "dapple grey with feathered feet, a collar with a lamp and a blue back cloth", hc, len(H.cubes), dict(height_blocks=2.3, length_blocks=2.6), [H])
for r, n in ((C, "hope_carriage"), (H, "carriage_horse")):
    with open(out + "/carriage/%s.bbmodel" % n, "w", encoding="utf-8") as f:
        json.dump(r.bbmodel(), f)
print("ok")
