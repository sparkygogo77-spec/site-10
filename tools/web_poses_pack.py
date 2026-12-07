"""WEB5: pack WEBPOSES' Blender takes for the web states into the mod.

Reads WEBPOSES' web_poses.json (movement/webposes/poses/, 12 moves x 3 takes, 20 ticks a second) and writes
src/main/resources/assets/lanternring/poses/web_poses.json with every take of the moves the web states play
(WebState.poseMove): {code: {move, surface, ticks: [{p: 6 parts x [xRot, yRot, zRot, x, y, z], w: [tilt, yaw, spin],
path: [forward, up, side]}]}}, numbers rounded to 2 places. Which take each state plays is WebState.poseTake
(the first take of each move until J keeps one).

    python tools/web_poses_pack.py [path to web_poses.json]
"""
import json
import os
import sys

MOVES = ["aim", "sling", "boost", "pull", "slam", "throw"]
HERE = os.path.dirname(os.path.abspath(__file__))
SRC = sys.argv[1] if len(sys.argv) > 1 else os.path.join(HERE, "..", "..", "movement", "webposes", "poses", "web_poses.json")
OUT = os.path.join(HERE, "..", "src", "main", "resources", "assets", "lanternring", "poses", "web_poses.json")


def r(v):
    v = round(float(v), 2)
    return 0.0 if v == 0 else v


def main():
    with open(SRC, encoding="utf-8") as f:
        src = json.load(f)
    out = {}
    for move in MOVES:
        for code, take in src[move].items():
            out[code] = {
                "move": move,
                "surface": take.get("surface", "floor"),
                "ticks": [{"p": [[r(v) for v in part] for part in t["p"]], "w": [r(v) for v in t.get("w", [0, 0, 0])],
                           "path": [r(v) for v in t.get("path", [0, 0, 0])]} for t in take["ticks"]],
            }
    with open(OUT, "w", encoding="utf-8", newline="") as f:
        json.dump(out, f, separators=(",", ":"))
        f.write("\n")
    print(f"{len(out)} takes, {os.path.getsize(OUT)} bytes -> {os.path.relpath(OUT)}")


if __name__ == "__main__":
    main()
