"""The Hope Carriage and the grey horse that draws it. Origin: on the ground between the axles; front axle 20 px ahead, rear 22 behind."""
import math
from rig import Rig, axis_quat, qrot

FRONT, REAR, HITCH = 20, 22, 38  # px: entity centre to the axles, front axle to the horse's middle
WHEEL_F, WHEEL_R = 9.5, 13


def carriage():
    r = Rig("hope_carriage")
    B = r.box
    r.bone("root")
    r.bone("body", "root", (0, 16, 0))          # everything on the springs
    r.bone("rear_l", "root", (0, WHEEL_R, REAR))
    r.bone("rear_r", "root", (0, WHEEL_R, REAR))
    r.bone("steer", "root", (0, WHEEL_F, -FRONT))
    r.bone("front_l", "steer", (0, WHEEL_F, -FRONT))
    r.bone("front_r", "steer", (0, WHEEL_F, -FRONT))
    r.bone("shafts", "steer", (0, 12, -FRONT - 3))
    r.bone("door_r", "body", (14, 27, 0))
    r.bone("door_l", "body", (-14, 27, 0))
    for n, x, z in (("fr", 15, -24), ("fl", -15, -24), ("br", 15, 28), ("bl", -15, 28)):
        r.bone("lantern_" + n, "body", (x, 55, z))
    r.bone("bell", "body", (9, 55, -22))
    r.bone("flag", "body", (12, 72, 27))
    r.bone("flag2", "flag", (12, 72, 33))
    r.bone("flag3", "flag2", (12, 72, 38))

    def wheel(bone, x0, x1, cy, cz, rad, n):
        seg = 2 * rad * math.tan(math.pi / n)
        for i in range(n):
            a = 360 / n * i
            B(bone, (x0, cy + rad - 1.3, cz - seg / 2), (x1, cy + rad, cz + seg / 2), "steel", rot=("x", a, (0, cy, cz)))
            B(bone, (x0 + 0.25, cy + rad - 3, cz - seg / 2 + 0.4), (x1 - 0.25, cy + rad - 1.3, cz + seg / 2 - 0.4), "wood" if i % 2 else "blue", rot=("x", a, (0, cy, cz)))
        for i in range(n // 2):
            a = 360 / (n // 2) * i + 180 / n
            B(bone, (x0 + 0.6, cy + 1.5, cz - 0.6), (x1 - 0.6, cy + rad - 2.6, cz + 0.6), "oak", rot=("x", a, (0, cy, cz)))
        s = 1 if x1 > 0 else -1
        B(bone, (x0 - 0.5, cy - 2, cz - 2), (x1 + 0.5, cy + 2, cz + 2), "dark")
        out = (x1 + 0.4, x1 + 1.6) if s > 0 else (x0 - 1.6, x0 - 0.4)
        B(bone, (out[0], cy - 1.2, cz - 1.2), (out[1], cy + 1.2, cz + 1.2), "lamp")

    wheel("rear_r", 16, 18.4, WHEEL_R, REAR, WHEEL_R, 12)
    wheel("rear_l", -18.4, -16, WHEEL_R, REAR, WHEEL_R, 12)
    wheel("front_r", 12.6, 15, WHEEL_F, -FRONT, WHEEL_F, 10)
    wheel("front_l", -15, -12.6, WHEEL_F, -FRONT, WHEEL_F, 10)

    # ---- running gear -------------------------------------------------------------------------
    B("root", (-16, WHEEL_R - 1, REAR - 1), (16, WHEEL_R + 1, REAR + 1), "steel")
    B("root", (-1.5, 13, -FRONT + 2), (1.5, 16, REAR), "dark")
    for s in (-1, 1):
        for i, (l, y) in enumerate(((16, 15), (12, 16.2), (7, 17.4))):
            B("root", (s * 9 - 1, y, REAR - l / 2), (s * 9 + 1, y + 1.1, REAR + l / 2), "iron")
    B("steer", (-12.6, WHEEL_F - 1, -FRONT - 1), (12.6, WHEEL_F + 1, -FRONT + 1), "steel")
    B("steer", (-5, 11, -FRONT - 5), (5, 13, -FRONT + 5), "dark")
    for y, w in ((13, 6.5), (14.6, 7.5), (16.2, 6)):
        B("steer", (-w, y, -FRONT - w), (w, y + 1.2, -FRONT + w), "steel" if y == 14.6 else "iron")
    B("steer", (-2, 11, -FRONT - 9), (2, 13.4, -FRONT - 4), "dark")
    # shafts either side of the horse
    B("shafts", (-9.6, 11.4, -FRONT - 11), (9.6, 13.4, -FRONT - 9), "oak")
    for s in (-1, 1):
        B("shafts", (s * 8.6 - 0.8, 11.6, -FRONT - 12), (s * 8.6 + 0.8, 13.2, -FRONT - 8), "iron")
        B("shafts", (s * 8.6 - 0.7, 12, -FRONT - 24), (s * 8.6 + 0.7, 13.4, -FRONT - 10), "oak", rot=("x", 38, (0, 12.6, -FRONT - 11)))
        B("shafts", (s * 8.6 - 0.7, 20.4, -FRONT - 53), (s * 8.6 + 0.7, 21.8, -FRONT - 20.6), "oak")
        B("shafts", (s * 8.6 - 0.95, 20.1, -FRONT - 54.5), (s * 8.6 + 0.95, 22.1, -FRONT - 51.5), "gold")
        B("shafts", (s * 8.6 - 0.95, 20.1, -FRONT - 41.6), (s * 8.6 + 0.95, 22.1, -FRONT - 39.4), "leather")

    # ---- the tub -----------------------------------------------------------------------------------
    B("body", (-13.5, 20, -9), (13.5, 22, 27.5), "oak", faces={"d": "dark"})
    for s in (-1, 1):
        x0, x1 = (13.2, 14.4) if s > 0 else (-14.4, -13.2)
        o0, o1 = (14.2, 15.2) if s > 0 else (-15.2, -14.2)
        B("body", (x0, 21, 10), (x1, 33, 27.5), "panel")
        B("body", (x0, 21, -9), (x1, 33, 0), "panel")
        B("body", (o0, 20, -9.6), (o1, 21.6, 28), "gold")
        B("body", (x0 - 0.3, 33, 10), (x1 + 0.3, 34.2, 28), "gold")
        B("body", (x0 - 0.3, 33, -9.6), (x1 + 0.3, 34.2, 0), "gold")
        # the rear quarter sweeps up like a hull
        B("body", (x0, 34.2, 17), (x1, 37, 27.5), "wood")
        B("body", (x0 - 0.2, 37, 16.6), (x1 + 0.2, 38, 28), "gold")
        B("body", (x0, 18.4, -4), (x1 - 0.2 * s, 20, 23), "wood")
        # steps under the door
        B("body", (s * 13, 12.4, 2), (s * 18.6, 13.4, 8), "iron")
        B("body", (s * 13.4, 13, 2.4), (s * 14.4, 20, 3.4), "steel")
        B("body", (s * 13.4, 13, 6.6), (s * 14.4, 20, 7.6), "steel")
        # the door, hinged at its front edge
        d = "door_r" if s > 0 else "door_l"
        B(d, (x0 + 0.1 * s, 21.8, 0.2), (x1, 33, 9.8), "wood")
        B(d, (x0 - 0.1, 32.6, 0.2), (x1 + 0.2, 33.8, 9.8), "gold")
        e0, e1 = (x1, x1 + 0.35) if s > 0 else (x0 - 0.35, x0)
        B(d, (e0, 24.4, 2.4), (e1, 29.9, 7.9), "emblem")
        B(d, (e0, 30.4, 7.8), (e1 + (0.4 if s > 0 else 0), 31.4, 9.2), "iron")
    B("body", (-14.4, 21, 27), (14.4, 37, 28.4), "panel")
    B("body", (-14.8, 37, 26.8), (14.8, 38.2, 28.6), "gold")
    B("body", (-14.4, 21, -10), (14.4, 33, -8.6), "panel")
    # benches: the back one looks ahead, the front one looks back
    B("body", (-13, 22, 17), (13, 26.6, 26.8), "wood")
    B("body", (-12.6, 26.6, 16.6), (12.6, 28, 26), "cush")
    B("body", (-12.6, 28, 25), (12.6, 36.4, 27), "cush")
    B("body", (-13, 22, -8.6), (13, 26.6, 0), "wood")
    B("body", (-12.6, 26.6, -8), (12.6, 28, 0.4), "cush")
    B("body", (-12.6, 28, -8.8), (12.6, 35, -7.2), "cush")
    B("body", (-7, 22, 2), (7, 22.4, 15), "blue")

    # ---- the driver's box ------------------------------------------------------------------------------
    B("body", (-10.5, 19, -36), (10.5, 20.4, -9), "oak", faces={"d": "dark"})
    B("body", (-11, 20.4, -23), (11, 29.6, -10), "panel")
    B("body", (-11.4, 29.4, -23.6), (11.4, 30.2, -9.6), "gold")
    B("body", (-10.6, 30.2, -23), (10.6, 31.4, -12.4), "cush")
    B("body", (-11, 30.2, -12.2), (11, 37, -10.4), "cush")
    B("body", (-11.4, 37, -12.5), (11.4, 38, -10.1), "gold")
    for s in (-1, 1):
        B("body", (s * 11 - 0.6, 30.2, -22), (s * 11 + 0.6, 34, -21), "iron")
        B("body", (s * 11 - 0.6, 33.4, -22), (s * 11 + 0.6, 34.4, -11), "iron")
        B("body", (s * 10 - 0.6, 20, -36), (s * 10 + 0.6, 29.6, -34.8), "iron", rot=("x", 16, (0, 20, -35.4)))
    B("body", (-10.5, 20, -36), (10.5, 29, -34.9), "panel", rot=("x", 16, (0, 20, -35.4)))
    B("body", (-11, 28.6, -36.2), (11, 29.8, -34.7), "gold", rot=("x", 16, (0, 20, -35.4)))

    # ---- posts and the striped bowed roof ------------------------------------------------------------------
    for s in (-1, 1):
        for z in (-23.5, -9.4, 9.4, 27.4):
            foot = 30 if z < -20 else 34
            B("body", (s * 12.6 - 0.8, foot, z - 0.8), (s * 12.6 + 0.8, 57, z + 0.8), "wood")
            B("body", (s * 12.6 - 1.2, 54.6, z - 1.2), (s * 12.6 + 1.2, 56, z + 1.2), "gold")
        B("body", (s * 13 - 0.9, 56, -26), (s * 13 + 0.9, 57.4, 30), "dark")
    for z in (-24, -9.4, 9.4, 27.4):
        B("body", (-13, 56.4, z - 0.8), (13, 58, z + 0.8), "dark")
    z0, step = -27, 6.6
    for i in range(9):
        m = "blue" if i % 2 == 0 else "white"
        a, b = z0 + i * step, z0 + (i + 1) * step
        puff = 0.25 if i % 2 == 0 else 0
        B("body", (-5, 60.6, a), (5, 61.9 + puff, b), m)
        for s in (-1, 1):
            for (xa, xb, ya, yb) in ((5, 9.5, 59.6, 61), (9.5, 13, 58, 60), (13, 15.6, 55.8, 58.4), (15.6, 16.8, 53.4, 56.6)):
                B("body", (s * xa, ya, a), (s * xb, yb + puff, b), m)
            # scalloped edge
            for j in range(2):
                q = a + j * step / 2
                B("body", (s * 15.8, 51.4 if j == 0 else 52.2, q + 0.25), (s * 16.6, 53.6, q + step / 2 - 0.25), "white" if m == "blue" else "blue")
    for zz in (z0 - 0.9, z0 + 9 * step):
        B("body", (-5.4, 59.6, zz), (5.4, 62.6, zz + 0.9), "gold")
        for s in (-1, 1):
            B("body", (s * 5.4, 58.6, zz), (s * 10, 61.6, zz + 0.9), "gold")
            B("body", (s * 10, 56.4, zz), (s * 13.6, 60.4, zz + 0.9), "gold")
            B("body", (s * 13.6, 53.4, zz), (s * 17, 58.8, zz + 0.9), "gold")
    B("body", (-4, 62, z0 - 1.6), (4, 70, z0 - 0.2), "suit", faces={"n": "emblem", "s": "emblem"})
    B("body", (-4.6, 61.4, z0 - 1.8), (4.6, 62.4, z0), "gold")
    B("body", (-4.6, 69.6, z0 - 1.8), (4.6, 70.6, z0), "gold")
    for s in (-1, 1):
        B("body", (s * 4, 62, z0 - 1.8), (s * 4.9, 70, z0), "gold")

    # ---- luggage on the back ----------------------------------------------------------------------------------
    B("body", (-11, 21, 28.4), (11, 22.4, 41), "oak", faces={"d": "dark"})
    for s in (-1, 1):
        B("body", (s * 10.4 - 0.6, 22.4, 40), (s * 10.4 + 0.6, 30, 41), "iron")
        B("body", (s * 9 - 0.7, 15, 28), (s * 9 + 0.7, 21.6, 29.4), "steel", rot=("x", -38, (0, 21, 28.6)))
    B("body", (-11, 28.6, 40.2), (11, 29.8, 41.2), "iron")
    B("body", (-10, 22.4, 29.4), (3, 29.4, 39.4), "leather")
    B("body", (-10.3, 29.4, 29.2), (3.3, 32, 39.8), "leather")
    for x in (-8, 0):
        B("body", (x - 0.8, 22.4, 29), (x + 0.8, 32.3, 40), "gold")
    B("body", (-4.4, 27.8, 39.4), (-2.4, 30.4, 40.1), "iron")
    B("body", (4.4, 22.4, 30.4), (10.4, 32.4, 38.4), "oak")
    B("body", (5.4, 22.4, 29.4), (9.4, 32.4, 39.4), "oak")
    for y in (24, 30):
        B("body", (4.2, y, 30.2), (10.6, y + 1, 38.6), "steel")
        B("body", (5.2, y, 29.2), (9.6, y + 1, 39.6), "steel")
    B("body", (-9.4, 32, 31), (-0.6, 35.2, 34.2), "paper")
    B("body", (-8.4, 32, 34.8), (1.4, 35, 37.8), "blue")
    B("body", (-5, 35, 32), (1, 37.6, 37), "red")
    B("body", (-5.2, 36.6, 31.8), (1.2, 38, 37.2), "gold")

    # ---- what hangs and waves ------------------------------------------------------------------------------------
    for n, x, z in (("fr", 15, -24), ("fl", -15, -24), ("br", 15, 28), ("bl", -15, 28)):
        b = "lantern_" + n
        zz = z - 4.6 if z < 0 else z + 5.2
        B("body", (x - 0.5, 55, min(z, zz)), (x + 0.5, 56, max(z, zz)), "iron")
        r.bones[b] = ("body", (x, 55, zz))
        B(b, (x - 0.3, 51.8, zz - 0.3), (x + 0.3, 55, zz + 0.3), "iron")
        B(b, (x - 1.2, 51, zz - 1.2), (x + 1.2, 52, zz + 1.2), "gold")
        B(b, (x - 2, 50, zz - 2), (x + 2, 51, zz + 2), "gold")
        B(b, (x - 1.5, 45.4, zz - 1.5), (x + 1.5, 50, zz + 1.5), "lamp")
        for sx in (-1, 1):
            for sz in (-1, 1):
                B(b, (x + sx * 1.6 - 0.35, 45, zz + sz * 1.6 - 0.35), (x + sx * 1.6 + 0.35, 50.2, zz + sz * 1.6 + 0.35), "steel")
        B(b, (x - 2, 44.4, zz - 2), (x + 2, 45.4, zz + 2), "gold")
        B(b, (x - 0.7, 43.4, zz - 0.7), (x + 0.7, 44.4, zz + 0.7), "gold")
    B("bell", (8.6, 53, -22.4), (9.4, 55.8, -21.6), "leather")
    B("bell", (7.6, 51.6, -23.4), (10.4, 53.2, -20.6), "gold")
    B("bell", (6.9, 50, -24.1), (11.1, 51.6, -19.9), "gold")
    B("bell", (8.5, 49, -22.5), (9.5, 50, -21.5), "steel")
    B("body", (11.5, 58, 26.5), (12.5, 78, 27.5), "oak")
    B("body", (11.1, 78, 26.1), (12.9, 79.4, 27.9), "gold")
    B("flag", (11.8, 69, 27.5), (12.2, 77, 33), "blue")
    B("flag2", (11.8, 69.8, 33), (12.2, 76.4, 38), "line")
    B("flag3", (11.8, 70.8, 38), (12.2, 75.4, 43), "blue")

    # ---- moves ------------------------------------------------------------------------------------------------------
    lamps = ["lantern_fr", "lantern_fl", "lantern_br", "lantern_bl", "bell"]

    def swing(a, z=0):
        return {b: (a * (1 if i % 2 else 0.8), 0, z * (1 if i % 2 else -0.8)) for i, b in enumerate(lamps)}

    def flag(a, b, c):
        return {"flag": (0, a, 0), "flag2": (0, b, 0), "flag3": (0, c, 0)}

    def rolling(name, length, turns, sway, fl):
        ks = []
        steps = 16 * turns
        fturns = round(turns * WHEEL_R / WHEEL_F)
        for i in range(steps + 1):
            u = i / steps
            w = math.tau * u
            p = {"rear_r": (360 * turns * u, 0, 0), "rear_l": (360 * turns * u, 0, 0), "front_r": (360 * fturns * u, 0, 0), "front_l": (360 * fturns * u, 0, 0),
                 "body": (sway * 0.6 * math.sin(2 * w), 0, sway * math.sin(w), 0, sway * 0.25 * math.sin(4 * w), 0)}
            p.update(swing(sway * 5 * math.sin(2 * w + 0.6), sway * 4 * math.sin(w + 0.8)))
            p.update(flag(fl * math.sin(2 * w), fl * 1.3 * math.sin(2 * w - 0.9), fl * 1.6 * math.sin(2 * w - 1.8)))
            ks.append((length * u, p))
        r.clip(name, length, ks)

    def still(name, length, keys, loop=False):
        r.clip(name, length, keys, loop)

    still("carriage_idle", 4, [(0, {**swing(2, 2), **flag(6, 10, 14)}), (1, {**swing(-1, -2), **flag(-4, -12, -16)}), (2, {**swing(-2, 1), **flag(-6, 8, 14)}), (3, {**swing(1, -1), **flag(4, 10, -10)}), (4, {**swing(2, 2), **flag(6, 10, 14)})], True)
    rolling("carriage_walk", 4, 2, 1.0, 10)
    rolling("carriage_trot", 2, 2, 1.7, 16)
    still("carriage_start", 1, [(0, {"body": (0, 0, 0), **swing(0)}), (0.2, {"body": (-3, 0, 0, 0, 0, 0.5), **swing(-18)}), (0.55, {"body": (1.2, 0, 0), **swing(12)}), (1, {"body": (0, 0, 0), **swing(0)})])
    still("carriage_stop", 1.2, [(0, {"body": (0, 0, 0), **swing(0)}), (0.25, {"body": (3.4, 0, 0, 0, -0.4, -0.6), **swing(22)}), (0.6, {"body": (-1.6, 0, 0), **swing(-13)}), (0.9, {"body": (0.6, 0, 0), **swing(6)}), (1.2, {"body": (0, 0, 0), **swing(0)})])
    still("carriage_board", 1.6, [(0, {"body": (0, 0, 0), "door_r": (0, 0, 0), **swing(0, 0)}), (0.35, {"body": (0, 0, 0), "door_r": (0, -78, 0), **swing(0, 0)}), (0.7, {"body": (0, 0, -3.4, 0, -0.5, 0), "door_r": (0, -82, 0), **swing(0, 10)}), (1.0, {"body": (0, 0, 1.2), "door_r": (0, -70, 0), **swing(0, -7)}),
                                  (1.35, {"body": (0, 0, -0.4), "door_r": (0, 6, 0), **swing(0, 3)}), (1.6, {"body": (0, 0, 0), "door_r": (0, 0, 0), **swing(0, 0)})])
    still("carriage_bell", 0.9, [(0, {"bell": (0, 0, 0)}), (0.12, {"bell": (42, 0, 0)}), (0.34, {"bell": (-34, 0, 0)}), (0.56, {"bell": (20, 0, 0)}), (0.75, {"bell": (-9, 0, 0)}), (0.9, {"bell": (0, 0, 0)})])
    still("carriage_hurt", 0.5, [(0, {"body": (0, 0, 0)}), (0.1, {"body": (0, 0, 5), **swing(0, 16)}), (0.28, {"body": (0, 0, -3), **swing(0, -10)}), (0.5, {"body": (0, 0, 0), **swing(0, 0)})])
    return r


def horse():
    """A dapple-grey carriage horse (about 15 hands, the game's own horse size) with its collar and harness."""
    r = Rig("carriage_horse", 1.25)
    B = r.box
    r.bone("root")
    r.bone("body", "root", (0, 18, 0))
    r.bone("neck", "body", (0, 21, -9))
    tilt = 34
    q = axis_quat("x", -tilt)
    hv = qrot(q, (0, 12.5, 0))
    HP = (0, 21 + hv[1], -9 + hv[2])
    r.bone("head", "neck", HP)
    r.bone("ear_r", "head", (1.8, HP[1] + 3.6, HP[2] + 1))
    r.bone("ear_l", "head", (-1.8, HP[1] + 3.6, HP[2] + 1))
    r.bone("tail", "body", (0, 23, 11.5))
    r.bone("tail2", "tail", (0, 15, 14.5))
    legs = {"fr": (3, -8), "fl": (-3, -8), "hr": (3, 8.5), "hl": (-3, 8.5)}
    for n, (x, z) in legs.items():
        r.bone("leg_" + n, "body" if False else "root", (x, 15.5, z))
        r.bone("shin_" + n, "leg_" + n, (x, 8, z))

    B("body", (-5, 14, -11), (5, 24, 11), "coat")
    B("body", (-4.2, 13, -6), (4.2, 14.2, 7), "coatd")
    B("body", (-5.5, 15, 4), (5.5, 23.4, 11.6), "coat")
    B("body", (-4, 24, 5), (4, 24.8, 11), "coat")
    B("body", (-4.4, 14.6, -12.4), (4.4, 22.6, -10.6), "coat")
    B("body", (-2.6, 24, -11), (2.6, 25.4, -5), "coat")
    rn = ("x", -tilt, (0, 21, -9))
    B("neck", (-2.6, 17.4, -13), (2.6, 33.4, -6), "coat", rot=rn)
    B("neck", (-3.2, 16.4, -13.4), (3.2, 24, -5), "coat", rot=rn)
    for i in range(5):
        B("neck", (-0.9 - 0.25 * (i % 2), 22 + i * 2.6, -6.2), (0.9 + 0.25 * (i % 2), 24.8 + i * 2.6, -3.8 + 0.5 * (i % 2)), "mane", rot=rn)
        B("neck", (2.5, 20.4 + i * 2.6, -8.2 + 0.4 * (i % 2)), (3.2, 24.6 + i * 2.6, -5.4), "mane", rot=rn)
    x, y, z = HP
    rh = ("x", -30, HP)
    B("head", (-2.7, y - 2.6, z - 5), (2.7, y + 3, z + 2.4), "coat", rot=rh)
    B("head", (-2.1, y - 2.2, z - 10.4), (2.1, y + 1.8, z - 4.6), "coat", rot=rh)
    B("head", (-2.3, y - 2.5, z - 12.4), (2.3, y + 1.6, z - 9.6), "muzzle", rot=rh)
    B("head", (-1.8, y - 3.6, z - 10), (1.8, y - 2.1, z - 2), "coatd", rot=rh)
    for s in (-1, 1):
        B("head", (s * 2.5, y + 0.2, z - 3.4), (s * 3, y + 1.8, z - 1.8), "eye", rot=rh)
        B("head", (s * 1.4 - 0.4, y - 0.2, z - 12.6), (s * 1.4 + 0.4, y + 0.6, z - 12.2), "eye", rot=rh)
        B("ear_r" if s > 0 else "ear_l", (s * 1.8 - 0.8, y + 2.6, z + 0.4), (s * 1.8 + 0.8, y + 5.8, z + 1.6), "coat", rot=rh)
        B("ear_r" if s > 0 else "ear_l", (s * 1.8 - 0.4, y + 3.2, z + 0.2), (s * 1.8 + 0.4, y + 5.2, z + 0.5), "pink", rot=rh)
    B("head", (-1.2, y + 2.4, z - 4.4), (1.2, y + 3.8, z + 1.6), "mane", rot=rh)
    B("head", (-0.9, y + 1, z - 6), (0.9, y + 3.2, z - 4.2), "mane", rot=rh)
    B("tail", (-1.6, 14, 11), (1.6, 24, 14), "mane", rot=("x", -14, (0, 23, 11.5)))
    B("tail2", (-2, 5.4, 12.4), (2, 15.6, 15.4), "mane", rot=("x", -6, (0, 15, 14.5)))
    B("tail2", (-1.2, 3.4, 13), (1.2, 6, 14.8), "mane", rot=("x", -6, (0, 15, 14.5)))
    for n, (x, z) in legs.items():
        hind = n[0] == "h"
        B("leg_" + n, (x - 2.2, 7.6, z - (2.4 if not hind else 2.8)), (x + 2.2, 17.4, z + (2.4 if not hind else 3.2)), "coat")
        B("leg_" + n, (x - 1.8, 7, z - 2), (x + 1.8, 9.4, z + 2), "coatd")
        B("shin_" + n, (x - 1.5, 2.4, z - 1.5), (x + 1.5, 8.2, z + 1.7), "coatd")
        # feathered feet, like a real carriage cob
        B("shin_" + n, (x - 2.1, 1.6, z - 2), (x + 2.1, 4, z + 2.4), "wool")
        B("shin_" + n, (x - 1.9, 0, z - 2.2), (x + 1.9, 1.8, z + 2), "hoof")

    # ---- harness --------------------------------------------------------------------------------------
    for s in (-1, 1):
        B("body", (s * 3.4, 15.4, -14), (s * 5.8, 25, -11.6), "leather")
        B("body", (s * 4, 16.6, -14.5), (s * 5.2, 24, -13.8), "gold")
        B("body", (s * 5.4, 17, -11), (s * 6, 18.4, 11.4), "leather")
        B("body", (s * 6, 16.4, -3), (s * 7.6, 18.8, -1), "gold")
        B("head", (s * 2.6, HP[1] - 2.4, HP[2] - 8.6), (s * 2.9 + 0.1 * s, HP[1] - 1.4, HP[2] - 1), "leather", rot=rh)
        B("head", (s * 2.8, HP[1] - 0.6, HP[2] - 4.6), (s * 3.5, HP[1] + 2.4, HP[2] - 4), "leather", rot=rh)
        B("head", (s * 2.2, HP[1] - 2.8, HP[2] - 9.6), (s * 3, HP[1] - 1.2, HP[2] - 8.2), "gold", rot=rh)
    B("body", (-4, 14, -14), (4, 16, -11.6), "leather")
    B("body", (-3.6, 24.4, -13.8), (3.6, 26.2, -11.4), "leather")
    B("body", (-0.8, 26, -13.2), (0.8, 29.4, -12), "gold")
    B("body", (-1.3, 29, -13.7), (1.3, 31.6, -11.5), "lamp")
    B("body", (-5.4, 13.4, -3.4), (5.4, 24.8, -0.6), "leather")
    B("body", (-5.8, 16, 11), (5.8, 18.6, 12.4), "leather")
    B("body", (-5.7, 19, 1), (5.7, 25.1, 10.4), "blue")
    B("body", (-5.85, 18.4, 0.8), (5.85, 19.4, 10.6), "gold")
    B("body", (-0.7, 24.9, -1), (0.7, 25.5, 11.6), "leather")
    B("head", (-2.5, HP[1] - 2.7, HP[2] - 8.4), (2.5, HP[1] + 2.1, HP[2] - 7.4), "leather", rot=rh)
    B("head", (-2.9, HP[1] - 2.8, HP[2] + 0.2), (2.9, HP[1] + 3.3, HP[2] + 1), "leather", rot=rh)
    B("head", (-1, HP[1] + 2.6, HP[2] - 4.8), (1, HP[1] + 4.4, HP[2] - 4), "glow", rot=rh)

    # ---- gaits: the foot moves back at the ground's speed, then folds and swings ahead ---------------------
    def leg(u, swing, stance, fold):
        u %= 1
        if u < stance:
            return swing - 2 * swing * u / stance, 0
        v = (u - stance) / (1 - stance)
        return -swing + 2 * swing * (v * v * (3 - 2 * v)), fold * math.sin(math.pi * v)

    def gait(name, length, swing, stance, fold, phase, bob, nod, pitch, n=16):
        ks = []
        for i in range(n + 1):
            u = i / n
            p = {}
            low = 99
            for lg, ph in phase.items():
                a, k = leg(u + ph, swing, stance, fold)
                hind = lg[0] == "h"
                # minecraft's sense: a leg ahead is negative x
                p["leg_" + lg] = (-a - (k * 0.35 if not hind else 0), 0, 0)
                p["shin_" + lg] = (k if not hind else k * 0.8, 0, 0)
                up, both = math.radians(p["leg_" + lg][0]), math.radians(p["leg_" + lg][0] + p["shin_" + lg][0])
                low = min(low, 15.5 - 7.5 * math.cos(up) - 8 * math.cos(both) - 2 * abs(math.sin(both)))
            w = math.tau * u
            p["body"] = (pitch * math.sin(w), 0, 0, 0, bob * math.sin(2 * w if name != "canter" else w), 0)
            p["neck"] = (nod * math.sin(2 * w + 0.8 if name != "canter" else w + 0.8) + (6 if name == "canter" else 0), 0, 0)
            p["head"] = (-nod * 0.5 * math.sin(2 * w + 0.4), 0, 0)
            p["tail"] = (-(12 if name == "walk" else 34) - 4 * math.sin(2 * w), 6 * math.sin(w), 0)
            p["tail2"] = (-8 + 6 * math.sin(2 * w - 1), 8 * math.sin(w - 0.8), 0)
            p["root"] = (0, 0, 0, 0, -low, 0)  # the lowest hoof is always on the ground
            ks.append((length * u, p))
        r.clip(name, length, ks)

    gait("walk", 1.2, 24, 0.62, 52, dict(hl=0, fl=0.75, hr=0.5, fr=0.25), 0.25, 4, 0.6)
    gait("trot", 0.7, 30, 0.46, 78, dict(hl=0, fr=0, hr=0.5, fl=0.5), 0.8, 2, 0.5)
    gait("canter", 0.56, 40, 0.36, 88, dict(hl=0, hr=0.18, fl=0.22, fr=0.5), 1.3, 7, 4)

    def s(name, length, keys, loop=False):
        r.clip(name, length, keys, loop)

    rest = {"root": (0, 0, 0), "body": (0, 0, 0), "neck": (0, 0, 0), "head": (0, 0, 0), "tail": (0, 0, 0), "tail2": (0, 0, 0), "ear_r": (0, 0, 0), "ear_l": (0, 0, 0)}
    for n in legs:
        rest["leg_" + n] = (0, 0, 0)
        rest["shin_" + n] = (0, 0, 0)

    def k(**d):
        return {**rest, **d}

    s("stand", 5, [(0, k()), (1, k(neck=(5, 0, 0), head=(-2, 0, 0), tail=(-6, 14, 0), tail2=(0, 18, 0), ear_r=(0, 30, 0))), (1.7, k(neck=(4, 8, 0), head=(0, 6, 0), tail=(-4, -16, 0), tail2=(0, -22, 0), leg_hr=(-8, 0, 0), shin_hr=(22, 0, 0))),
                   (2.8, k(neck=(8, 10, 0), head=(-4, 8, 0), tail=(-4, 6, 0), leg_hr=(-8, 0, 0), shin_hr=(22, 0, 0), ear_l=(0, -34, 0))), (3.8, k(neck=(3, -6, 0), tail=(-8, 16, 0), tail2=(0, 12, 0))), (5, k())], True)
    s("graze", 4, [(0, k(neck=(74, 0, 0), head=(-14, 0, 0), leg_fl=(-14, 0, 0))), (0.8, k(neck=(77, 4, 0), head=(-20, 0, 0), leg_fl=(-14, 0, 0), tail=(-5, 14, 0))), (1.4, k(neck=(73, 4, 0), head=(-9, 0, 0), leg_fl=(-14, 0, 0))),
                   (2.4, k(neck=(77, -5, 0), head=(-20, 0, 0), leg_fl=(-14, 0, 0), tail=(-5, -14, 0))), (3.2, k(neck=(73, -5, 0), head=(-10, 0, 0), leg_fl=(-14, 0, 0))), (4, k(neck=(74, 0, 0), head=(-14, 0, 0), leg_fl=(-14, 0, 0)))], True)
    s("neigh", 1.8, [(0, k()), (0.4, k(neck=(-16, 0, 0), head=(-22, 0, 0), ear_r=(0, 20, 0), ear_l=(0, -20, 0))), (0.6, k(neck=(-14, 4, 0), head=(-14, 4, 3))), (0.8, k(neck=(-16, -4, 0), head=(-24, -4, -3), leg_fr=(-30, 0, 0), shin_fr=(60, 0, 0))),
                     (1.05, k(neck=(-12, 3, 0), head=(-12, 3, 3), leg_fr=(-6, 0, 0), shin_fr=(8, 0, 0))), (1.3, k(neck=(-8, 0, 0), head=(-16, 0, 0), leg_fr=(-26, 0, 0), shin_fr=(52, 0, 0))), (1.8, k())])
    s("pull", 0.8, [(0, k()), (0.3, k(body=(4, 0, 0, 0, -0.7, -0.6), neck=(20, 0, 0), head=(-8, 0, 0), leg_hl=(16, 0, 0), leg_hr=(20, 0, 0), leg_fl=(-20, 0, 0), shin_fl=(26, 0, 0), leg_fr=(12, 0, 0))), (0.8, k())])
    s("halt", 1, [(0, k()), (0.25, k(body=(-4, 0, 0, 0, -0.4, 0.6), neck=(-14, 0, 0), head=(14, 0, 0), leg_fl=(-14, 0, 0), leg_fr=(-10, 0, 0), leg_hl=(-16, 0, 0), leg_hr=(-12, 0, 0))), (0.6, k(neck=(6, 0, 0), head=(4, 0, 0))), (1, k())])
    s("hurt", 0.5, [(0, k()), (0.12, k(body=(-5, 0, 3), neck=(-22, 10, 0), head=(-18, 8, 0), ear_r=(40, 0, 0), ear_l=(40, 0, 0), leg_fr=(-18, 0, 0), shin_fr=(30, 0, 0))), (0.5, k())])
    # swimming: the body drops to the waterline, nose up, legs paddling
    paddle = []
    for i in range(13):
        u = i / 12
        p = k(root=(0, 0, 0), body=(-10, 0, 0), neck=(6, 0, 0), head=(-24 + 3 * math.sin(math.tau * 2 * u), 0, 0), tail=(-50, 6 * math.sin(math.tau * u), 0))
        for lg, ph in dict(hl=0, fr=0.05, hr=0.5, fl=0.55).items():
            w = math.tau * (u + ph)
            p["leg_" + lg] = (-34 * math.sin(w) - 8, 0, 0)
            p["shin_" + lg] = (36 + 34 * math.cos(w), 0, 0)
        paddle.append((1.1 * u, p))
    s("swim", 1.1, paddle, True)
    fold = {}
    for n in legs:
        fold["leg_" + n] = (-40 if n[0] == "f" else -26, 0, 0)
        fold["shin_" + n] = (70 if n[0] == "f" else 44, 0, 0)
    s("death", 1.2, [(0, k()), (0.3, k(neck=(-18, 0, 0), head=(-10, 0, 0), leg_fl=(-20, 0, 0), shin_fl=(50, 0, 0), leg_fr=(-10, 0, 0), shin_fr=(50, 0, 0), root=(4, 0, 0))), (0.7, k(**fold, neck=(16, 0, 0), root=(0, 0, 34, 2, -1, 0))),
                     (1.0, k(root=(0, 0, 90, 14, 5.6, 0), neck=(22, 0, 0), head=(10, 0, 0), leg_fl=(-16, 0, 0), leg_hl=(12, 0, 0), shin_fl=(30, 0, 0))), (1.2, k(root=(0, 0, 90, 14, 5.6, 0), neck=(26, 0, 0), head=(6, 0, 0), leg_fl=(-12, 0, 0), leg_hl=(10, 0, 0), shin_fl=(24, 0, 0), tail=(-4, 0, 0)))])
    return r
