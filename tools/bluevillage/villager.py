"""The Blue Lantern villagers: one outfit of boxes per job on the suit, and every move they have.
The suit itself (head, body, arms, legs) is the mod's own BlueVillagerModel; here its boxes are only needed for the Builder's file."""
from rig import Rig, quat, qrot

JOBS = ["farmer", "fisherman", "shepherd", "fletcher", "librarian", "cartographer", "cleric", "armorer", "weaponsmith", "toolsmith", "butcher",
        "leatherworker", "mason", "coachman"]
#: which job move each one does at its block (the tool in its hand shows only then)
WORK = dict(farmer="work_till", fisherman="work_cast", shepherd="work_shear", fletcher="work_whittle", librarian="work_read", cartographer="work_map", cleric="work_pray",
            armorer="work_hammer", weaponsmith="work_hammer", toolsmith="work_hammer", butcher="work_chop", leatherworker="work_whittle", mason="work_hammer", coachman="wave")


def outfits():
    r = Rig("bluevillager", 0.9375)
    r.bone("root", None, (0, 0, 0))
    r.bone("body", "root", (0, 24, 0))
    r.bone("head", "root", (0, 24, 0))
    r.bone("right_arm", "root", (5, 22, 0))
    r.bone("left_arm", "root", (-5, 22, 0))
    r.bone("right_leg", "root", (1.9, 12, 0))
    r.bone("left_leg", "root", (-1.9, 12, 0))
    r.bone("prop", "right_arm", (6, 13, 0))

    def b(job):
        return lambda bone, a, c, mat, **k: r.box(bone, a, c, mat, group=job, **k)

    def m(job):
        return lambda bone, a, c, mat, **k: r.mirror(bone, a, c, mat, group=job, **k)

    def brim(o, y, s, mat, t=1):
        o("head", (-s, y, -s), (s, y + t, s), mat)

    def apron(o, mi, mat, trim):
        o("body", (-4.3, 11.8, -2.6), (4.3, 21, -2.05), mat)
        o("body", (-4.35, 15.6, -2.7), (4.35, 17, 2.4), "leather")
        o("body", (-1, 15.4, -3), (1, 17.2, -2.6), trim)
        mi("body", (2.4, 21, -2.5), (3.6, 24.2, -2.05), "leather")
        mi("body", (2.4, 24, -2.5), (3.6, 24.5, 2.5), "leather")
        o("right_leg", (-0.2, 5, -2.5), (4.1, 12, -2.05), mat)
        o("left_leg", (-4.1, 5, -2.5), (0.2, 12, -2.05), mat)

    def tool(o, length=11, r0=3):
        """A handle through the fist, running up (towards -z) when the arm points ahead."""
        o("prop", (5.4, 12.2, -length + r0), (6.6, 13.4, r0), "oak")
        o("prop", (5.2, 12, -1.6), (6.8, 13.6, 1.4), "leather")
        return -length + r0

    # farmer: a wide straw hat with a blue band, a seed bag on a strap, a hoe
    o, mi = b("farmer"), m("farmer")
    brim(o, 32.2, 7, "straw")
    o("head", (-4.6, 33, -4.6), (4.6, 36.4, 4.6), "straw")
    o("head", (-4.8, 33.2, -4.8), (4.8, 34.3, 4.8), "line")
    o("head", (-3.4, 36.4, -3.4), (3.4, 37.4, 3.4), "straw")
    o("head", (4.6, 33, 1), (5.4, 37.6, 2), "green", rot=("x", 18, (5, 33, 1.5)))
    o("body", (-0.8, 10.5, -2.5), (0.8, 25.6, -2.05), "leather", rot=("z", 34, (0, 18, 0)))
    o("body", (-0.8, 10.5, 2.05), (0.8, 25.6, 2.5), "leather", rot=("z", 34, (0, 18, 0)))
    o("body", (-6.8, 8.6, -2.4), (-4.2, 13.6, 2.4), "hide")
    o("body", (-7, 12.8, -2.6), (-4, 14, 2.6), "leather")
    o("body", (-6.2, 14, -1.4), (-5, 15.2, 1.2), "straw")
    z = tool(o, 17, 5)
    o("prop", (5.3, 8.6, z - 0.4), (6.7, 13.4, z + 1), "iron")
    o("prop", (4.4, 8, z - 0.5), (7.6, 9.4, z + 1.1), "steel")

    # fisherman: a soft bucket hat with a fly in it, a creel on the hip, a rod on the back (and in the hand at work)
    o, mi = b("fisherman"), m("fisherman")
    brim(o, 31.6, 5.6, "blue")
    o("head", (-4.7, 32.4, -4.7), (4.7, 35.6, 4.7), "blue")
    o("head", (-4.85, 32.6, -4.85), (4.85, 33.4, 4.85), "white")
    o("head", (2, 33.2, -5.5), (3, 34.6, -4.7), "red")
    o("body", (4.1, 9.6, -2), (7.2, 14, 2), "straw")
    o("body", (4, 13.6, -2.2), (7.4, 14.6, 2.2), "leather")
    o("body", (-5, 10, 2.3), (-4, 38, 3.2), "oak", rot=("z", -24, (0, 18, 2.6)))
    o("body", (-5.4, 12, 2.2), (-3.6, 14, 4), "iron", rot=("z", -24, (0, 18, 2.6)))
    o("body", (-4.2, 14.8, -2.3), (4.2, 16, 2.3), "leather")
    z = tool(o, 24, 4)
    o("prop", (5.7, 12.5, z - 8), (6.3, 13.1, z), "oak")
    o("prop", (4.6, 12.2, 0), (5.4, 14.2, 2), "iron")
    o("prop", (5.9, 1, z - 8), (6.1, 12.6, z - 7.8), "white")
    o("prop", (5.5, 0, z - 8.4), (6.5, 1, z - 7.4), "red")

    # shepherd: a knitted cap with a bobble, a fleece round the shoulders, shears
    o, mi = b("shepherd"), m("shepherd")
    o("head", (-4.6, 31.4, -4.6), (4.6, 33.2, 4.6), "white")
    o("head", (-4.4, 33.2, -4.4), (4.4, 35.4, 4.4), "blue")
    o("head", (-3, 35.4, -3), (3, 36.6, 3), "blue")
    o("head", (-1.5, 36.6, -1.5), (1.5, 39.4, 1.5), "wool")
    o("body", (-5.2, 20.6, -3.4), (5.2, 24.6, 3.4), "wool")
    o("body", (-4.6, 18.8, -3), (-1, 21, -2.2), "wool")
    o("body", (1, 17.6, -3), (4.6, 21, -2.2), "wool")
    mi("right_arm", (3.6, 20.4, -2.8), (8.7, 24.7, 2.8), "wool")
    mi("right_leg", (-0.3, 0, -2.4), (4.2, 4, 2.4), "wool")
    tool(o, 6, 3)
    o("prop", (5, 12, -9), (5.8, 13.6, -3), "iron", rot=("y", 10, (6, 13, -3)))
    o("prop", (6.2, 12, -9), (7, 13.6, -3), "iron", rot=("y", -10, (6, 13, -3)))

    # fletcher: a pointed cap with a long feather, a quiver of blue-fletched arrows
    o, mi = b("fletcher"), m("fletcher")
    o("head", (-4.6, 31.8, -5), (4.6, 33.2, 4.6), "green")
    o("head", (-4.2, 33.2, -4), (4.2, 34.8, 4.2), "green")
    o("head", (-3, 34.8, -2), (3, 36.2, 4), "green")
    o("head", (-5.4, 31.6, -7), (5.4, 32.4, -3.6), "green", rot=("x", -10, (0, 32, -4)))
    o("head", (4.6, 32.6, -1), (5.2, 34.4, 7), "line", rot=("x", -32, (5, 33, -1)))
    o("head", (4.6, 33.8, 1), (5.2, 35, 8), "white", rot=("x", -32, (5, 33, -1)))
    o("body", (-0.7, 11, -2.5), (0.7, 25.6, -2.05), "leather", rot=("z", -34, (0, 18, 0)))
    o("body", (-2, 13, 2.2), (2.4, 24, 5.6), "leather", rot=("z", -18, (0, 18, 4)))
    o("body", (-2.3, 22.4, 1.9), (2.7, 24.2, 5.9), "gold", rot=("z", -18, (0, 18, 4)))
    for i, (x, zz, top) in enumerate(((-1.2, 3, 29), (0.4, 3.6, 30), (1.6, 2.9, 28.4), (-0.4, 4.6, 29.4), (1.2, 4.7, 29.8))):
        o("body", (x - 0.25, 24, zz - 0.25), (x + 0.25, top - 2, zz + 0.25), "oak", rot=("z", -18, (0, 18, 4)))
        o("body", (x - 0.7, top - 3, zz - 0.3), (x + 0.7, top, zz + 0.3), "blue" if i % 2 else "white", rot=("z", -18, (0, 18, 4)))
    tool(o, 5, 3)
    o("prop", (5.6, 12.1, -8.6), (6.4, 13.8, -2), "iron")

    # librarian: round glasses, a flat scholar's cap with a tassel, a satchel of books
    o, mi = b("librarian"), m("librarian")
    o("head", (-4.4, 33.6, -4.4), (4.4, 35, 4.4), "suit")
    o("head", (-6, 35, -6), (6, 35.9, 6), "suit")
    o("head", (-0.7, 35.9, -0.7), (0.7, 36.5, 0.7), "gold")
    o("head", (-0.3, 35.9, -6.2), (0.3, 36.2, 0), "gold")
    o("head", (-0.5, 31.8, -6.6), (0.5, 35.4, -6), "gold")
    for s in (-1, 1):
        o("head", (s * 2 - 1.5, 30.1, -4.7), (s * 2 + 1.5, 30.5, -4.2), "gold")
        o("head", (s * 2 - 1.5, 27.6, -4.7), (s * 2 + 1.5, 28, -4.2), "gold")
        o("head", (s * 3.5 - 0.2, 27.8, -4.7), (s * 3.5 + 0.2, 30.3, -4.2), "gold")
        o("head", (s * 0.6 - 0.2, 27.8, -4.7), (s * 0.6 + 0.2, 30.3, -4.2), "gold")
        o("head", (s * 4.2 - 0.2, 29.6, -4.5), (s * 4.2 + 0.2, 30.1, 1), "gold")
    o("body", (-0.7, 10.5, -2.5), (0.7, 25.6, -2.05), "leather", rot=("z", 34, (0, 18, 0)))
    o("body", (-7.2, 8, -3.2), (-4.2, 14, 3.2), "leather")
    for i, mt in enumerate(("blue", "red", "white")):
        o("body", (-6.8, 13, -2.6 + i * 1.8), (-4.6, 15.6 - i * 0.5, -1.2 + i * 1.8), mt)
    o("prop", (2.6, 12.6, -7.6), (9.4, 13.4, 1.4), "blue")
    o("prop", (3, 11.6, -7.2), (9, 12.6, 1), "paper")
    o("prop", (5.8, 12.4, -7.7), (6.2, 13.6, 1.5), "gold")

    # cartographer: an eyepiece, a map tube on the back, a compass on the chest
    o, mi = b("cartographer"), m("cartographer")
    o("head", (-4.5, 32, -4.5), (4.5, 33.4, 4.5), "leather")
    o("head", (-4.2, 33.4, -4.2), (4.2, 34.6, 4.2), "suit")
    o("head", (0.9, 27.6, -5.4), (3.3, 30.2, -4.1), "gold")
    o("head", (1.4, 28.1, -5.6), (2.8, 29.7, -5.3), "lamp")
    o("head", (3.2, 29, -4.6), (4.3, 29.6, 4), "leather")
    o("body", (-8.5, 18, 2.2), (8.5, 22, 5.8), "leather", rot=("z", 30, (0, 19, 4)))
    for s in (-1, 1):
        o("body", (s * 7, 17.6, 1.8), (s * 8.6, 22.4, 6.2), "gold", rot=("z", 30, (0, 19, 4)))
    o("body", (8.4, 18.7, 2.8), (10.4, 21.3, 5.2), "paper", rot=("z", 30, (0, 19, 4)))
    o("body", (-4.2, 14.8, -2.3), (4.2, 16, 2.3), "leather")
    o("body", (-4, 16.6, -2.9), (-1.8, 18.8, -2.1), "gold")
    o("prop", (0.8, 13.2, -9), (11.2, 13.6, -1), "paper")
    for zz in (-9.4, -1.2):
        o("prop", (0.4, 12.8, zz), (11.6, 14, zz + 1), "oak")

    # cleric: a deep hood, a white stole with the mark on it, a hanging lamp
    o, mi = b("cleric"), m("cleric")
    o("head", (-5, 33.8, -4.6), (5, 35.4, 5.4), "suit")
    mi("head", (4.1, 23.4, -4.6), (5.2, 34, 5.4), "suit")
    o("head", (-5, 23.4, 4.1), (5, 34, 5.4), "suit")
    o("head", (-4.2, 35.2, -2), (4.2, 36.4, 5.6), "suit")
    o("head", (-2.4, 33, 5.2), (2.4, 36, 7), "suit")
    o("head", (-5.1, 33.4, -5), (5.1, 34.4, -4.5), "line")
    mi("head", (4.5, 24, -5), (5.3, 33.6, -4.5), "line")
    o("body", (-5, 21.6, -3), (5, 24.8, 3), "suit")
    mi("body", (1.5, 8.6, -2.9), (3.7, 23.6, -2.1), "white")
    mi("body", (1.5, 9, -3.1), (3.7, 10.2, -2.8), "gold")
    mi("body", (2, 11.4, -3.1), (3.2, 12.8, -2.8), "glow")
    o("right_leg", (-0.2, 2.4, -2.4), (4.2, 12, 2.4), "suit")
    o("left_leg", (-4.2, 2.4, -2.4), (0.2, 12, 2.4), "suit")
    o("prop", (5.6, 7.4, -0.4), (6.4, 12.6, 0.4), "gold")
    o("prop", (4.4, 6.6, -1.6), (7.6, 7.6, 1.6), "gold")
    o("prop", (4.7, 3.4, -1.3), (7.3, 6.6, 1.3), "lamp")
    o("prop", (4.4, 2.6, -1.6), (7.6, 3.4, 1.6), "gold")

    # the three smiths: goggles and pauldrons / an eye patch and a big hammer / a tool belt
    o, mi = b("armorer"), m("armorer")
    apron(o, mi, "leather", "gold")
    o("head", (-4.5, 31, -4.6), (4.5, 32.4, 4.6), "leather")
    for s in (-1, 1):
        o("head", (s * 2 - 1.7, 30.4, -5.6), (s * 2 + 1.7, 33.4, -4.5), "steel")
        o("head", (s * 2 - 1.1, 31, -5.8), (s * 2 + 1.1, 32.8, -5.5), "lamp")
    mi("right_arm", (3.6, 21.6, -2.9), (9, 25, 2.9), "iron")
    mi("right_arm", (6, 20, -2.7), (9.4, 22.4, 2.7), "steel")
    mi("right_arm", (3.8, 12.8, -2.4), (8.3, 17, 2.4), "leather")
    z = tool(o, 12, 3)
    o("prop", (3.4, 11.6, z - 1.6), (8.6, 14, z + 1.6), "iron")
    o("prop", (3, 11.4, z - 1.8), (4, 14.2, z + 1.8), "steel")

    o, mi = b("weaponsmith"), m("weaponsmith")
    apron(o, mi, "apron", "iron")
    o("head", (0.7, 27.8, -4.5), (3.4, 30.4, -4.05), "black")
    o("head", (-4.2, 29.8, -4.3), (4.2, 30.5, 4.3), "black", rot=("z", -6, (0, 30, 0)))
    o("head", (-4.4, 32.8, -4.4), (4.4, 34.4, 4.4), "red")
    o("head", (-5.6, 31.6, 3.2), (-4.2, 34, 4.6), "red")
    mi("right_arm", (3.8, 13, -2.4), (8.3, 15.6, 2.4), "steel")
    o("body", (-1, 12, 2.2), (1, 27, 3), "iron", rot=("z", 38, (0, 19, 2.6)))
    o("body", (-2.6, 25.4, 2), (2.6, 26.6, 3.2), "gold", rot=("z", 38, (0, 19, 2.6)))
    o("body", (-0.7, 26.6, 2.1), (0.7, 30, 3.1), "leather", rot=("z", 38, (0, 19, 2.6)))
    z = tool(o, 14, 3)
    o("prop", (2.6, 11, z - 2.2), (9.4, 14.6, z + 2.2), "steel")
    o("prop", (9.2, 10.8, z - 2.4), (10.2, 14.8, z + 2.4), "line")

    o, mi = b("toolsmith"), m("toolsmith")
    apron(o, mi, "hide", "iron")
    o("head", (-4.4, 32.6, -4.4), (4.4, 34.8, 4.4), "suit")
    o("head", (-4.4, 32.4, -7), (4.4, 33.2, -4), "suit")
    o("head", (-1, 33.4, -4.8), (1, 34.8, -4.3), "glow")
    for i, (x, mt) in enumerate(((-3.4, "iron"), (-1.6, "gold"), (1.8, "steel"), (3.4, "iron"))):
        o("body", (x - 0.5, 11.6 - i % 2, 2.1), (x + 0.5, 16, 3.1), mt)
        o("body", (x - 0.8, 15.4, 2.1), (x + 0.8, 17.4, 3.4), "leather")
    o("body", (4.1, 12, -1.6), (6, 16.4, 1.6), "leather")
    z = tool(o, 12, 3)
    o("prop", (4, 11.8, z - 1.4), (8, 13.8, z + 1.4), "iron")
    o("prop", (3, 12.4, z - 0.8), (4, 13.2, z + 0.8), "iron")

    # butcher: a paper hat, a white apron with stains, a cleaver
    o, mi = b("butcher"), m("butcher")
    apron(o, mi, "white", "red")
    o("head", (-4.5, 32.6, -4.5), (4.5, 36, 4.5), "white")
    o("head", (-4.7, 32.4, -4.7), (4.7, 33.6, 4.7), "blue")
    o("head", (-3.6, 36, -2), (3.6, 37, 2), "white")
    o("body", (-2.8, 13, -2.75), (-0.6, 14.8, -2.6), "red")
    o("right_leg", (1, 7, -2.65), (2.6, 8.6, -2.5), "red")
    mi("right_arm", (3.8, 12.6, -2.4), (8.3, 14.4, 2.4), "white")
    tool(o, 6, 3)
    o("prop", (5.6, 9.4, -10), (6.4, 14, -3), "iron")
    o("prop", (5.7, 9, -10), (6.3, 9.6, -3), "white")

    # leatherworker: a wide leather hat, hides rolled on the back, stitched vest
    o, mi = b("leatherworker"), m("leatherworker")
    brim(o, 32.4, 6, "leather")
    o("head", (-4.4, 33.2, -4.4), (4.4, 35.8, 4.4), "leather")
    o("head", (-2.4, 35.6, -4), (2.4, 36.6, 4), "leather")
    o("head", (-4.55, 33.3, -4.55), (4.55, 34.2, 4.55), "gold")
    mi("body", (1, 12.4, -2.6), (4.5, 24.3, 2.6), "hide")
    for i, (y, mt) in enumerate(((20.4, "hide"), (16.8, "leather"), (13.2, "wool"))):
        o("body", (-6.4, y, 2.6), (6.4, y + 3.4, 6), mt)
        mi("body", (3, y - 0.2, 2.4), (4, y + 3.6, 6.2), "leather")
    tool(o, 5, 3)
    o("prop", (5.6, 12.1, -8), (6.4, 13.6, -2), "steel")

    # mason: a dust scarf, a stone-grey apron, a block hod on the back
    o, mi = b("mason"), m("mason")
    apron(o, mi, "steel", "iron")
    o("head", (-4.4, 22.8, -5.2), (4.4, 25, 4.6), "blue")
    o("head", (-4.4, 32.8, -4.4), (4.4, 34.6, 4.4), "gold")
    o("head", (-5, 32.4, -6), (5, 33, 5), "gold")
    o("head", (-1, 34.4, -4.2), (1, 35.4, 4.2), "gold")
    o("body", (-5, 12, 2.2), (5, 13.2, 7.4), "oak")
    mi("body", (3.4, 12, 2.2), (4.6, 24, 3.2), "oak")
    o("body", (-4.6, 13.2, 3.4), (-0.2, 17, 7.2), "stone")
    o("body", (0.2, 13.2, 3.4), (4.6, 17, 7.2), "stone")
    o("body", (-2.4, 17, 3.4), (2, 20.8, 7.2), "stone")
    z = tool(o, 12, 3)
    o("prop", (3.2, 11.4, z - 1.8), (8.8, 14.2, z + 1.8), "steel")

    # the coachman: a three-cornered hat, a long coat with a split tail, gloves, a lamp at the belt
    o, mi = b("coachman"), m("coachman")
    o("head", (-4.6, 32.4, -4.6), (4.6, 35.4, 4.6), "suitd")
    o("head", (-4.75, 32.4, -4.75), (4.75, 33.4, 4.75), "gold")
    mi("head", (4.4, 32.6, -5), (6.2, 35.6, 5.6), "suitd", rot=("z", -14, (5, 32.6, 0)))
    o("head", (-5.4, 32.6, 4.4), (5.4, 35.8, 6), "suitd", rot=("x", 12, (0, 32.6, 5)))
    o("head", (-4.4, 32.2, -6.6), (4.4, 33, -4.4), "suitd")
    o("head", (-2.4, 32.4, -8), (2.4, 33.2, -6.4), "suitd")
    o("head", (3.4, 34.4, 1), (4, 40, 5), "line", rot=("x", -26, (3.7, 34, 2)))
    o("body", (-4.6, 10.6, -2.6), (4.6, 24.4, 2.6), "suitd", faces={"n": "suitd", "s": "suitd"})
    o("body", (-1.6, 11, -2.9), (1.6, 23.4, -2.5), "white")
    mi("body", (1.4, 11, -3.1), (2.4, 24, -2.5), "gold")
    for y in (13, 16, 19, 22):
        mi("body", (2.8, y, -3), (3.6, y + 0.9, -2.5), "gold")
    o("body", (-5.2, 22.4, -3.2), (5.2, 25.2, 3.4), "blue")
    o("body", (-5, 19, 2.5), (5, 24.4, 3.8), "blue")
    o("body", (-1.8, 22.2, -3.9), (1.8, 24.2, -3), "white")
    mi("right_arm", (3.6, 13.4, -2.5), (8.5, 24.5, 2.5), "suitd")
    mi("right_arm", (3.4, 13.2, -2.8), (8.7, 15.6, 2.8), "gold")
    mi("right_arm", (3.8, 11.6, -2.3), (8.2, 13.6, 2.3), "white")
    mi("right_leg", (-0.4, 1.6, 1.6), (4.4, 12.4, 3), "suitd")
    mi("right_leg", (3.4, 3, -2.6), (4.5, 12.4, 2.6), "suitd")
    mi("right_leg", (-0.2, 0, -2.4), (4.1, 4.6, 2.4), "black")
    moves(r)
    return r


def lean(a, twist=0, side=0):
    """Bends body, head and arms forward by a degrees about the hips (feet stay put)."""
    q = quat(a, twist, side)
    hip = (0, 12, 0)

    def at(p):
        v = qrot(q, [p[i] - hip[i] for i in range(3)])
        return tuple(v[i] + hip[i] - p[i] for i in range(3))
    return at


def pose(head=(0, 0, 0), ra=(0, 0, 0), la=(0, 0, 0), rl=(0, 0, 0), ll=(0, 0, 0), bend=0, twist=0, side=0, root=(0, 0, 0), up=0, dz=0):
    at = lean(bend, twist, side)

    def lift(a, out):
        """A raised arm tips the other way for the same turn: keep it clear of the head and the hat brim."""
        x, y, z = a
        if x < -140:
            return x, y, -out * max(24, abs(z))
        return (x, y, -z) if x < -95 else a
    ra, la = lift(ra, 1), lift(la, -1)
    return {
        "root": tuple(root) + (0, up, dz),
        "body": (bend, twist, side) + at((0, 24, 0)),
        "head": tuple(head) + at((0, 24, 0)),
        "right_arm": tuple(ra) + at((5, 22, 0)),
        "left_arm": tuple(la) + at((-5, 22, 0)),
        "right_leg": rl, "left_leg": ll,
    }


def moves(r):
    P = pose

    def loop(name, length, *ps, **k):
        n = len(ps)
        r.clip(name, length, [(length * i / n, p) for i, p in enumerate(ps)] + [(length, ps[0])], True, **k)

    def keyed(name, length, ks, lp=False, **k):
        r.clip(name, length, ks, lp, **k)

    # ---- standing ---------------------------------------------------------------------------
    loop("idle", 4, P(ra=(2, 0, 3), la=(2, 0, -3)), P(head=(2, 6, 0), ra=(-2, 0, 5), la=(-2, 0, -5), bend=1.5), P(head=(0, -5, 0), ra=(2, 0, 3), la=(3, 0, -3)),
         P(head=(-2, 0, 0), ra=(-2, 0, 5), la=(-1, 0, -5), bend=1))
    keyed("idle_ring", 3.4, [(0, P()), (0.6, P(head=(16, -14, 0), ra=(-72, -34, 0), la=(0, 0, -4))), (1.5, P(head=(20, -16, 4), ra=(-80, -38, 10), la=(0, 0, -4), bend=3)),
                             (2.3, P(head=(14, -12, -3), ra=(-76, -34, -8), la=(0, 0, -4))), (2.9, P(head=(-6, 0, 0), ra=(-40, -10, 0))), (3.4, P())])
    keyed("idle_stretch", 3, [(0, P()), (0.5, P(head=(8, 0, 0), ra=(-30, 0, 10), la=(-30, 0, -10), bend=6)), (1.2, P(head=(-24, 0, 0), ra=(-172, 0, 14), la=(-172, 0, -14), bend=-9)),
                              (1.9, P(head=(-20, 8, 0), ra=(-168, 0, 24), la=(-166, 0, -20), bend=-8, side=5)), (2.5, P(head=(6, 0, 0), ra=(-20, 0, 22), la=(-20, 0, -22))), (3, P())])
    # ---- on foot --------------------------------------------------------------------------------
    a = 34
    loop("walk", 1, P(rl=(a, 0, 0), ll=(-a, 0, 0), ra=(-26, 0, 3), la=(26, 0, -3), bend=3, twist=-5, up=-0.9), P(rl=(0, 0, 0), ll=(0, 0, 0), ra=(0, 0, 4), la=(0, 0, -4), bend=3, up=0.1),
         P(rl=(-a, 0, 0), ll=(a, 0, 0), ra=(26, 0, 3), la=(-26, 0, -3), bend=3, twist=5, up=-0.9), P(ra=(0, 0, 4), la=(0, 0, -4), bend=3, up=0.1))
    a = 52
    loop("run", 0.6, P(head=(-8, 0, 0), rl=(a, 0, 0), ll=(-a, 0, 0), ra=(-66, 0, 6), la=(50, 0, -6), bend=13, twist=-9, up=-3.4), P(head=(-8, 0, 0), rl=(6, 0, 0), ll=(-6, 0, 0), ra=(-6, 0, 8), la=(-6, 0, -8), bend=13, up=1.2),
         P(head=(-8, 0, 0), rl=(-a, 0, 0), ll=(a, 0, 0), ra=(50, 0, 6), la=(-66, 0, -6), bend=13, twist=9, up=-3.4), P(head=(-8, 0, 0), rl=(-6, 0, 0), ll=(6, 0, 0), ra=(-6, 0, 8), la=(-6, 0, -8), bend=13, up=1.2))
    # ---- with people --------------------------------------------------------------------------
    loop("talk", 3.2, P(head=(0, 0, 0), ra=(-38, -12, 4), la=(-8, 0, -4)), P(head=(8, 4, 0), ra=(-64, 10, 12), la=(-12, 0, -5), bend=3), P(head=(-4, -6, 4), ra=(-30, -14, 2), la=(-46, 12, -6)),
         P(head=(8, 0, 0), ra=(-44, 4, 10), la=(-60, -8, -14), bend=4), P(head=(0, 6, -3), ra=(-12, 0, 4), la=(-38, 10, -4)))
    loop("trade", 2.8, P(head=(10, 0, 0), ra=(-58, -16, 0), la=(-58, 16, 0), bend=5), P(head=(14, 8, 0), ra=(-64, -10, 4), la=(-54, 18, -2), bend=6), P(head=(6, -8, 3), ra=(-52, -18, 0), la=(-68, 8, -6), bend=3),
         P(head=(16, 0, 0), ra=(-60, -14, 2), la=(-60, 14, -2), bend=8))
    keyed("wave", 2, [(0, P()), (0.35, P(head=(-6, 0, 5), ra=(-160, 0, 18), bend=-2, side=-3)), (0.6, P(head=(-6, 0, 6), ra=(-162, 0, 44), bend=-2, side=-4)), (0.85, P(head=(-6, 0, 4), ra=(-162, 0, 8), bend=-2, side=-2)),
                      (1.1, P(head=(-6, 0, 6), ra=(-162, 0, 44), bend=-2, side=-4)), (1.35, P(head=(-6, 0, 4), ra=(-160, 0, 8), bend=-2, side=-2)), (1.6, P(head=(0, 0, 3), ra=(-120, 0, 26))), (2, P())])
    loop("cheer", 1, P(head=(-14, 0, 0), ra=(-150, 0, 22), la=(-150, 0, -22), rl=(10, 0, 0), ll=(-10, 0, 0), up=0), P(head=(-22, 0, 0), ra=(-178, 0, 12), la=(-178, 0, -12), rl=(22, 0, 4), ll=(22, 0, -4), bend=-6, up=5),
         P(head=(-14, 0, 0), ra=(-150, 0, 22), la=(-150, 0, -22), rl=(-10, 0, 0), ll=(10, 0, 0), up=0), P(head=(-22, 0, 0), ra=(-170, 0, 30), la=(-170, 0, -30), rl=(-18, 0, 6), ll=(22, 0, -6), bend=-6, up=5))
    # ---- work, one move per trade ------------------------------------------------------------------
    k = dict(prop=True)
    loop("work_till", 1.6, P(head=(10, 0, 0), ra=(-96, -8, 0), la=(-88, 24, 0), rl=(-16, 0, 0), ll=(14, 0, 0), bend=4), P(head=(0, 0, 0), ra=(-148, -8, 0), la=(-132, 24, 0), rl=(-16, 0, 0), ll=(14, 0, 0), bend=-5),
         P(head=(22, 0, 0), ra=(-52, -8, 0), la=(-46, 24, 0), rl=(-20, 0, 0), ll=(18, 0, 0), bend=26), P(head=(20, 0, 0), ra=(-40, -8, 0), la=(-36, 24, 0), rl=(-18, 0, 0), ll=(16, 0, 0), bend=20), **k)
    keyed("work_cast", 5, [(0, P(head=(6, 0, 0), ra=(-60, 0, 0), la=(-20, 10, 0))), (0.5, P(head=(-6, 0, 0), ra=(-158, 0, 0), la=(-24, 10, 0), bend=-6)), (0.8, P(head=(4, 0, 0), ra=(-44, 0, 0), la=(-20, 10, 0), bend=9)),
                           (1.1, P(head=(8, 0, 0), ra=(-58, 0, 0), la=(-40, 20, 0), bend=2)), (2.2, P(head=(10, 5, 0), ra=(-62, 2, 0), la=(-44, 22, 0), bend=3)), (3.3, P(head=(8, -4, 0), ra=(-57, -2, 0), la=(-40, 20, 0), bend=1)),
                           (3.6, P(head=(14, 0, 0), ra=(-40, 0, 0), la=(-44, 24, 0), bend=10)), (4.1, P(head=(-8, 0, 0), ra=(-112, 0, 0), la=(-80, 24, 0), bend=-9)), (5, P(head=(6, 0, 0), ra=(-60, 0, 0), la=(-20, 10, 0)))], True, **k)
    loop("work_shear", 1.2, P(head=(22, 0, 0), ra=(-66, -18, 0), la=(-58, 26, 0), bend=14), P(head=(24, -6, 0), ra=(-74, -28, 8), la=(-58, 28, 0), bend=15), P(head=(22, 0, 0), ra=(-62, -12, -4), la=(-62, 22, 0), bend=14),
         P(head=(24, 6, 0), ra=(-72, -30, 8), la=(-60, 26, -4), bend=16), **k)
    loop("work_whittle", 1, P(head=(24, -4, 0), ra=(-58, -30, 0), la=(-62, 32, 0), bend=8), P(head=(26, 0, 0), ra=(-70, -20, 6), la=(-60, 34, 0), bend=8), P(head=(24, 4, 0), ra=(-48, -36, 0), la=(-64, 30, 0), bend=10), **k)
    keyed("work_read", 5, [(0, P(head=(22, 0, 0), ra=(-62, -24, 0), la=(-62, 30, 0), bend=2)), (1.2, P(head=(22, -9, 0), ra=(-63, -24, 0), la=(-62, 30, 0), bend=2)), (2.4, P(head=(22, 9, 0), ra=(-62, -24, 0), la=(-62, 30, 0), bend=3)),
                           (2.9, P(head=(20, 4, 0), ra=(-62, -24, 0), la=(-84, 12, 0), bend=3)), (3.3, P(head=(22, -6, 0), ra=(-62, -24, 0), la=(-64, 42, 0), bend=3)), (4.2, P(head=(6, 12, 4), ra=(-60, -22, 0), la=(-60, 30, 0))),
                           (5, P(head=(22, 0, 0), ra=(-62, -24, 0), la=(-62, 30, 0), bend=2))], True, **k)
    loop("work_map", 3.6, P(head=(20, -8, 0), ra=(-70, -16, 0), la=(-70, 30, 0), bend=5), P(head=(24, 8, 0), ra=(-74, -14, 4), la=(-66, 14, 6), bend=8), P(head=(-4, 18, 0), ra=(-66, -16, 0), la=(-72, 30, 0)),
         P(head=(22, 0, 0), ra=(-72, -16, -3), la=(-66, 38, -4), bend=7), **k)
    loop("work_pray", 5, P(head=(26, 0, 0), ra=(-74, -26, 0), la=(-74, 34, 0), bend=10), P(head=(30, 0, 0), ra=(-70, -26, 0), la=(-70, 34, 0), bend=14), P(head=(-16, 0, 0), ra=(-118, -10, 16), la=(-118, 10, -16), bend=-5),
         P(head=(-20, 0, 0), ra=(-128, -10, 24), la=(-128, 10, -24), bend=-7), **k)
    keyed("work_hammer", 1.1, [(0, P(head=(16, 0, 0), ra=(-70, -10, 0), la=(-54, 26, 0), bend=12)), (0.42, P(head=(4, 0, 0), ra=(-164, -6, 4), la=(-50, 26, 0), bend=-4, twist=-8)), (0.55, P(head=(6, 0, 0), ra=(-160, -6, 4), la=(-50, 26, 0), bend=-4, twist=-8)),
                               (0.7, P(head=(20, 0, 0), ra=(-46, -12, 0), la=(-56, 26, 0), bend=20, twist=6)), (0.82, P(head=(18, 0, 0), ra=(-62, -12, 0), la=(-54, 26, 0), bend=16, twist=3)), (1.1, P(head=(16, 0, 0), ra=(-70, -10, 0), la=(-54, 26, 0), bend=12))], True, **k)
    keyed("work_chop", 0.8, [(0, P(head=(20, 0, 0), ra=(-70, -14, 0), la=(-48, 30, 0), bend=10)), (0.3, P(head=(16, 0, 0), ra=(-118, -12, 0), la=(-48, 30, 0), bend=4)), (0.45, P(head=(22, 0, 0), ra=(-48, -16, 0), la=(-48, 30, 0), bend=16)),
                             (0.8, P(head=(20, 0, 0), ra=(-70, -14, 0), la=(-48, 30, 0), bend=10))], True, **k)
    # ---- on the carriage (the seat carries them; the Builder's file drops them to the ground) ---------
    sit = dict(rl=(-84, -8, 0), ll=(-84, 8, 0))
    loop("sit", 4, P(ra=(-34, -8, 4), la=(-34, 8, -4), **sit), P(head=(2, 14, 0), ra=(-32, -8, 4), la=(-35, 8, -4), bend=2, side=2, **sit), P(head=(-2, -16, 0), ra=(-35, -8, 4), la=(-32, 8, -4), side=-2, **sit), ground=True)
    loop("sit_wave", 1, P(head=(-4, 0, 5), ra=(-150, 0, 46), la=(-34, 8, -4), side=-3, **sit), P(head=(-4, 0, 2), ra=(-150, 0, 24), la=(-34, 8, -4), side=-1, **sit), ground=True)
    loop("drive", 2, P(head=(4, 0, 0), ra=(-58, -10, 0), la=(-58, 10, 0), bend=6, **sit), P(head=(2, 3, 0), ra=(-50, -10, 0), la=(-64, 10, 0), bend=4, side=1.5, **sit), P(head=(4, 0, 0), ra=(-58, -10, 0), la=(-58, 10, 0), bend=7, **sit),
         P(head=(2, -3, 0), ra=(-64, -10, 0), la=(-50, 10, 0), bend=4, side=-1.5, **sit), ground=True)
    loop("drive_fast", 0.8, P(head=(-6, 0, 0), ra=(-74, -8, 0), la=(-74, 8, 0), bend=22, up=0.8, **sit), P(head=(-2, 0, 0), ra=(-50, -8, 0), la=(-50, 8, 0), bend=14, **sit), ground=True)
    keyed("drive_start", 0.9, [(0, P(head=(4, 0, 0), ra=(-58, -10, 0), la=(-58, 10, 0), bend=6, **sit)), (0.3, P(head=(-6, 0, 0), ra=(-122, -6, 0), la=(-122, 6, 0), bend=-6, **sit)), (0.48, P(head=(6, 0, 0), ra=(-40, -10, 0), la=(-40, 10, 0), bend=16, **sit)),
                               (0.9, P(head=(4, 0, 0), ra=(-58, -10, 0), la=(-58, 10, 0), bend=6, **sit))], ground=True)
    keyed("drive_stop", 1.1, [(0, P(head=(4, 0, 0), ra=(-58, -10, 0), la=(-58, 10, 0), bend=6, **sit)), (0.35, P(head=(10, 0, 0), ra=(-34, -16, 0), la=(-34, 16, 0), bend=-16, **sit)), (0.7, P(head=(6, 0, 0), ra=(-38, -14, 0), la=(-38, 14, 0), bend=-10, **sit)),
                              (1.1, P(head=(4, 0, 0), ra=(-58, -10, 0), la=(-58, 10, 0), bend=6, **sit))], ground=True)
    keyed("board", 0.7, [(0, P(head=(0, 0, 0), ra=(-120, 0, 20), la=(-30, 0, -10), rl=(-70, 0, 0), ll=(20, 0, 0), bend=14, up=-6)), (0.35, P(head=(6, 0, 0), ra=(-80, 0, 14), la=(-40, 0, -8), rl=(-95, -4, 0), ll=(-50, 4, 0), bend=20, up=3)),
                         (0.7, P(ra=(-34, -8, 4), la=(-34, 8, -4), **sit))], ground=True)
    # ---- water, air, rest, pain -----------------------------------------------------------------------
    loop("swim", 1.4, P(head=(-38, 0, 0), ra=(-165, 0, 8), la=(-60, 0, -40), rl=(22, 0, 0), ll=(-22, 0, 0), bend=30, twist=8), P(head=(-38, 10, 0), ra=(-80, 0, 50), la=(-120, 0, -20), rl=(-10, 0, 0), ll=(26, 0, 0), bend=32),
         P(head=(-38, 0, 0), ra=(-60, 0, 40), la=(-165, 0, -8), rl=(-22, 0, 0), ll=(22, 0, 0), bend=30, twist=-8), P(head=(-38, -10, 0), ra=(-120, 0, 20), la=(-80, 0, -50), rl=(26, 0, 0), ll=(-10, 0, 0), bend=32))
    loop("fall", 0.7, P(head=(14, 0, 0), ra=(-150, 0, 40), la=(-120, 0, -46), rl=(20, 0, 6), ll=(-26, 0, -6), bend=8), P(head=(14, 0, 0), ra=(-118, 0, 56), la=(-156, 0, -34), rl=(-26, 0, 6), ll=(20, 0, -6), bend=10))
    loop("fly", 3, P(head=(0, 0, 0), ra=(-14, 0, 8), la=(-14, 0, -8), rl=(22, 0, 3), ll=(8, 0, -3), up=6), P(ra=(-20, 0, 10), la=(-9, 0, -8), rl=(14, 0, 3), ll=(14, 0, -3), up=7.4), P(ra=(-14, 0, 8), la=(-18, 0, -10), rl=(8, 0, 3), ll=(22, 0, -3), up=6))
    loop("build", 2, P(head=(-8, 0, 0), ra=(-104, -12, 0), la=(-92, 12, 0), bend=-3), P(head=(-10, 0, 0), ra=(-98, -14, 2), la=(-98, 14, -2), bend=-1), P(head=(-8, 0, 0), ra=(-108, -10, 0), la=(-90, 10, 0), bend=-4))
    keyed("fire", 0.8, [(0, P(ra=(-88, 0, 0), la=(10, 0, -8), rl=(10, 0, 0), ll=(-14, 0, 0), bend=4, twist=-10)), (0.12, P(head=(-4, 0, 0), ra=(-108, 0, 0), la=(16, 0, -12), rl=(16, 0, 0), ll=(-14, 0, 0), bend=-6, twist=-2)),
                        (0.8, P(ra=(-88, 0, 0), la=(10, 0, -8), rl=(10, 0, 0), ll=(-14, 0, 0), bend=4, twist=-10))], True)
    loop("sleep", 4, P(head=(0, 0, 4), ra=(-18, -34, 0), la=(-18, 34, 0)), P(head=(-3, 0, 4), ra=(-24, -34, 0), la=(-24, 34, 0)), lying=True)
    keyed("hurt", 0.5, [(0, P()), (0.1, P(head=(-18, 10, 0), ra=(-40, 0, 34), la=(-30, 0, -40), rl=(-16, 0, 0), ll=(10, 0, 0), bend=-14, twist=10)), (0.28, P(head=(12, 4, 0), ra=(-50, -20, 6), la=(-44, 20, -6), bend=14, twist=4)), (0.5, P())])
    keyed("death", 1, [(0, P()), (0.2, P(head=(-10, 0, 0), ra=(-30, 0, 30), la=(-30, 0, -30), rl=(-10, 0, 0), ll=(-6, 0, 0), bend=-8)), (0.45, P(head=(30, 0, 0), ra=(-20, -10, 4), la=(-24, 10, -4), rl=(62, 0, 0), ll=(62, 0, 0), bend=12, up=-7)),
                       (0.72, P(head=(20, 10, 0), ra=(-120, 0, 14), la=(-130, 0, -10), rl=(62, 0, 0), ll=(50, 0, 0), root=(62, 0, 6), bend=10, up=0.5, dz=3)), (0.85, P(head=(4, 30, 0), ra=(-176, 0, 26), la=(-172, 0, -28), rl=(6, 0, 4), ll=(0, 0, -4), root=(88, 0, 0), up=4.4, dz=8)),
                       (1, P(head=(0, 34, 0), ra=(-178, 0, 30), la=(-176, 0, -34), rl=(2, 0, 5), ll=(0, 0, -5), root=(90, 0, 0), up=4.2, dz=8))])


def suit_boxes():
    """The suit's own boxes with the mod's own texture, for the Builder's file: (bone, normal, corners, uvs)."""
    from rig import Rig as R
    t = R("x")
    out = []
    for bone, lo, hi, (u, v) in (("head", (-4, 24, -4), (4, 34, 4), (0, 0)), ("head", (-1, 23, -6), (1, 27, -4), (24, 0)), ("body", (-4, 12, -2), (4, 24, 2), (0, 20)),
                                 ("right_arm", (4, 12, -2), (8, 24, 2), (24, 20)), ("left_arm", (-8, 12, -2), (-4, 24, 2), (40, 20)),
                                 ("right_leg", (-0.1, 0, -2), (3.9, 12, 2), (0, 36)), ("left_leg", (-3.9, 0, -2), (0.1, 12, 2), (16, 36))):
        w, hh, d = round(hi[0] - lo[0]), round(hi[1] - lo[1]), round(hi[2] - lo[2])
        uv = dict(u=(u + d, v, w, d), d=(u + d + w, v, w, d), e=(u, v + d, d, hh), n=(u + d, v + d, w, hh), w=(u + d + w, v + d, d, hh), s=(u + 2 * d + w, v + d, w, hh))
        for f, (n, vs) in t.corners(dict(lo=lo, hi=hi, rot=None)).items():
            a, b, c, e = uv[f]
            u0, v0, u1, v1 = a / 64, b / 64, (a + c) / 64, (b + e) / 64
            if f == "u":  # the game's top face runs the other way round
                u0, v0, u1, v1 = u0, v0, u1, v1
            out.append((bone, n, vs, ((u0, v0), (u1, v0), (u1, v1), (u0, v1))))
    return out
