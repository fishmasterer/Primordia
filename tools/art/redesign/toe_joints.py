"""Gives the toes of the nine leg families drawn in fine.py and fine_legs.py joints of their own, for FootMotion to move.

Not one box or texel changes: boxes are only moved from ik_foot to bones of their own (toe_, tip_, web_, prop_, spur_; see FootMotion for
what each does). Run it after those parts, or their second and third tiers, have been made again:  python3 tools/art/redesign/toe_joints.py
"""
import json
import math
import os

PARTS = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../../src/main/resources/assets/primordia/parts")

# leg: [(kind, boxes of the toe, boxes of its tip, where it is joined or None for where its first box is turned about)]
TOES = {
    "leg_fast": [("toe", [2], [3], None), ("toe", [4], [5], None), ("toe", [6], [7], None)],
    "leg_padded": [("toe", [6], [], (-1.68, 0, -3.2)), ("toe", [7], [], (0.02, 0, -3.2)), ("toe", [8], [], (1.72, 0, -3.2))],
    "leg_stout": [("toe", [2], [3], None), ("toe", [4], [5], None), ("toe", [6], [7], None)],
    "leg_jumper": [("toe", [4], [5], None), ("toe", [6], [7], None)],
    "leg_armored": [("toe", [2], [], None), ("toe", [3], [], None), ("toe", [4], [], None)],
    "leg_strider": [("toe", [1, 2], [3], None), ("toe", [4, 5], [6], None), ("toe", [7, 8], [9], None), ("prop", [10, 11], [], (0, 0, 1))],
    "leg_paddle": [("web", [1], [], (0, 0, -2)), ("toe", [2], [3], None), ("toe", [4], [5], None), ("toe", [6], [7], None), ("toe", [8], [9], None)],
    "leg_talon": [("toe", [1], [2], None), ("toe", [3], [4], None), ("spur", [5, 6, 7], [], None), ("prop", [8], [], (0, 0, 1.6))],
    "leg_insect": [("toe", [2], [], None), ("toe", [3], [], None), ("prop", [4], [], (0, 0, 1))],
}


def joint(path, toes):
    with open(path) as f:
        text = f.read()
    geo = json.loads(text)
    bones = geo["minecraft:geometry"][0]["bones"]
    if any(b["name"].startswith("toe_") for b in bones):
        return False
    foot = next(b for b in bones if b["name"] == "ik_foot")
    box, taken = foot["cubes"], set()
    for n, (kind, main, tip, at) in enumerate(toes):
        first = box[main[0]]
        at = list(at or first["pivot"])
        bones.append({"name": f"{kind}_{n}", "parent": "ik_foot", "pivot": at, "cubes": [box[i] for i in main]})
        if tip:
            claw, yaw = box[tip[0]], math.radians(first.get("rotation", [0, 0, 0])[1])
            out = at[2] - (claw["origin"][2] + claw["size"][2] - 0.4)  # just inside the toe's end
            bones.append({"name": f"tip_{n}", "parent": f"{kind}_{n}",
                          "pivot": [round(at[0] - math.sin(yaw) * out, 3), 0.5, round(at[2] - math.cos(yaw) * out, 3)], "cubes": [box[i] for i in tip]})
        taken.update(main + tip)
    foot["cubes"] = [c for i, c in enumerate(box) if i not in taken]
    with open(path, "w") as f:
        f.write(json.dumps(geo) + ("\n" if text.endswith("\n") else ""))
    return True


if __name__ == "__main__":
    for leg, toes in TOES.items():
        for tier in ("", "_2", "_3"):
            path = os.path.join(PARTS, leg + tier, "geo.json")
            print(leg + tier, "jointed" if joint(path, toes) else "had joints already")
