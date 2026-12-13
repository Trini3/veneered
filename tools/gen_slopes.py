#!/usr/bin/env python3
"""Generates the diagonal frame (slope) models, blockstates, item models, loot tables and recipes.

In the world these frames are drawn from code (client/SlopeGeometry.java, exact triangles). The JSON models here are
only used for items, the block-breaking overlay and moving pistons, so they approximate the triangles: the diagonal is
one plane (a flat element turned 45 degrees with rescale) and each triangular side is 16 one-pixel steps.
One model per orientation, like the checkered frames, so the geometry here is built with the same transforms as
SlopeGeometry instead of relying on blockstate rotations. VeneerClientGameTest checks both against Slopes.java.
Run from the repo root: python3 tools/gen_slopes.py
"""
import json
from pathlib import Path

RES = Path("src/main/resources")
ASSETS = RES / "assets/veneer"
DATA = RES / "data/veneer"

FACINGS = ["north", "east", "south", "west"]
TURN = {"north": "east", "east": "south", "south": "west", "west": "north", "up": "up", "down": "down"}
FLIP = {"up": "down", "down": "up"}
TEXTURES = {"frame": "veneer:block/frame", "dark": "veneer:block/checkered_frame_dark", "particle": "veneer:block/frame"}
# Sign of the 45-degree turn that puts the diagonal plane where Slopes.java expects it.
ANGLE = 45


def write(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + "\n")


def element(frm, to, faces, rotation=None):
    e = {"from": list(frm), "to": list(to), "faces": faces}
    if rotation:
        e["rotation"] = rotation
    return e


def face(texture, cull=None):
    f = {"texture": "#" + texture}
    if cull:
        f["cullface"] = cull
    return f


def ramp_elements(texture, upper):
    """Canonical slope rising toward north (solid where y <= 16 - z). upper=True gives the other half of the block."""
    elements = []
    # Triangular sides: 16 one-pixel columns along z whose height matches the diagonal at their middle.
    for i in range(16):
        h = 15.5 - i
        y0, y1 = (h, 16) if upper else (0, h)
        elements.append(element([0, y0, i], [16, y1, i + 1], {"west": face(texture, "west"), "east": face(texture, "east")}))
    if upper:
        elements.append(element([0, 16, 0], [16, 16, 16], {"up": face(texture, "up")}))
        elements.append(element([0, 0, 16], [16, 16, 16], {"south": face(texture, "south")}))
    else:
        elements.append(element([0, 0, 0], [16, 0, 16], {"down": face(texture, "down")}))
        elements.append(element([0, 0, 0], [16, 16, 0], {"north": face(texture, "north")}))
    # The diagonal: a flat element through the middle, turned about x. Its up side faces up-south.
    elements.append(element([0, 8, 0], [16, 8, 16], {"down" if upper else "up": face(texture)},
                            {"origin": [8, 8, 8], "axis": "x", "angle": ANGLE, "rescale": True}))
    return elements


def corner_elements(texture, other):
    """Canonical vertical slope filling the north-east corner (solid where x >= z). other=True: the south-west half."""
    elements = []
    for i in range(16):
        d = i + 0.5
        z0, z1 = (d, 16) if other else (0, d)
        elements.append(element([i, 0, z0], [i + 1, 16, z1], {"up": face(texture, "up"), "down": face(texture, "down")}))
    if other:
        elements.append(element([0, 0, 16], [16, 16, 16], {"south": face(texture, "south")}))
        elements.append(element([0, 0, 0], [0, 16, 16], {"west": face(texture, "west")}))
    else:
        elements.append(element([0, 0, 0], [16, 16, 0], {"north": face(texture, "north")}))
        elements.append(element([16, 0, 0], [16, 16, 16], {"east": face(texture, "east")}))
    # The diagonal: a flat element through the middle, turned about y. Its west side faces south-west.
    elements.append(element([8, 0, 0], [8, 16, 16], {"east" if other else "west": face(texture)},
                            {"origin": [8, 8, 8], "axis": "y", "angle": ANGLE, "rescale": True}))
    return elements


AXES = {"x": (1, 0, 0), "y": (0, 1, 0), "z": (0, 0, 1)}


def transform_point(p, flip, turns):
    x, y, z = p
    if flip:
        y = 16 - y
    for _ in range(turns):
        x, z = 16 - z, x
    return [x, y, z]


def transform(elements, flip, turns):
    """Mirror upside down (y -> 16 - y), then turn clockwise seen from above (north -> east), like SlopeGeometry."""
    out = []
    for e in elements:
        a = transform_point(e["from"], flip, turns)
        b = transform_point(e["to"], flip, turns)
        frm = [min(a[i], b[i]) for i in range(3)]
        to = [max(a[i], b[i]) for i in range(3)]
        faces = {}
        for name, f in e["faces"].items():
            if flip:
                name = FLIP.get(name, name)
                if "cullface" in f:
                    f = dict(f, cullface=FLIP.get(f["cullface"], f["cullface"]))
            for _ in range(turns):
                name = TURN[name]
                if "cullface" in f:
                    f = dict(f, cullface=TURN[f["cullface"]])
            faces[name] = f
        rotation = e.get("rotation")
        if rotation:
            vx, vy, vz = AXES[rotation["axis"]]
            angle = rotation["angle"]
            if flip:
                vy, angle = -vy, -angle  # a mirror reverses the sense of rotation
            for _ in range(turns):
                vx, vz = -vz, vx
            axis = next(name for name, v in AXES.items() if abs(v[0]) == abs(vx) and abs(v[1]) == abs(vy) and abs(v[2]) == abs(vz))
            if vx + vy + vz < 0:
                angle = -angle
            rotation = dict(rotation, axis=axis, angle=angle)
        out.append(element(frm, to, faces, rotation))
    return out


TURNS = {"north": 0, "east": 1, "south": 2, "west": 3}
OPPOSITE = {"north": "south", "south": "north", "east": "west", "west": "east"}


def model(elements):
    return {"parent": "minecraft:block/block", "textures": TEXTURES, "elements": elements}


def ramp(facing, top):
    return transform(ramp_elements("frame", False), top, TURNS[facing])


def corner(facing):
    return transform(corner_elements("frame", False), False, TURNS[facing])


def main():
    blockstates = {name: {} for name in ("frame_slope", "split_frame_slope", "frame_vertical_slope", "split_frame_vertical_slope")}

    for facing in FACINGS:
        for top in (False, True):
            suffix = f"{facing}_top" if top else facing
            key = f"facing={facing},top={str(top).lower()}"
            write(ASSETS / f"models/block/frame_slope_{suffix}.json", model(ramp(facing, top)))
            # Slot 0 is this slope, slot 1 (dark when empty) the opposite slope turned upside down.
            split = transform(ramp_elements("frame", False), top, TURNS[facing]) + transform(ramp_elements("dark", True), top, TURNS[facing])
            write(ASSETS / f"models/block/split_frame_slope_{suffix}.json", model(split))
            blockstates["frame_slope"][key] = {"model": f"veneer:block/frame_slope_{suffix}"}
            blockstates["split_frame_slope"][key] = {"model": f"veneer:block/split_frame_slope_{suffix}"}

        write(ASSETS / f"models/block/frame_vertical_slope_{facing}.json", model(corner(facing)))
        split = transform(corner_elements("frame", False), False, TURNS[facing]) + transform(corner_elements("dark", True), False, TURNS[facing])
        write(ASSETS / f"models/block/split_frame_vertical_slope_{facing}.json", model(split))
        blockstates["frame_vertical_slope"][f"facing={facing}"] = {"model": f"veneer:block/frame_vertical_slope_{facing}"}
        blockstates["split_frame_vertical_slope"][f"facing={facing}"] = {"model": f"veneer:block/split_frame_vertical_slope_{facing}"}

    for name, variants in blockstates.items():
        write(ASSETS / f"blockstates/{name}.json", {"variants": variants})

    # Item icons: slopes rising toward the east like the vanilla stairs icon, vertical slopes filling the south-east
    # corner so the diagonal faces the viewer (inventory icons show the north and west sides).
    items = {
        "frame_slope": "frame_slope_east",
        "split_frame_slope": "split_frame_slope_east",
        "frame_vertical_slope": "frame_vertical_slope_east",
        "split_frame_vertical_slope": "split_frame_vertical_slope_east",
    }
    for name, model_name in items.items():
        write(ASSETS / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": f"veneer:block/{model_name}"}})
        write(DATA / f"loot_table/blocks/{name}.json", {
            "type": "minecraft:block",
            "pools": [{
                "condition": {"type": "minecraft:survives_explosion"},
                "entries": [{"type": "minecraft:item", "name": f"veneer:{name}"}],
                "rolls": 1,
            }],
            "random_sequence": f"veneer:blocks/{name}",
        })

    def stonecutting(file, ingredient, result, count):
        write(DATA / f"recipe/{file}.json", {
            "type": "minecraft:stonecutting",
            "ingredient": f"veneer:{ingredient}",
            "result": {"id": f"veneer:{result}", "count": count},
        })

    stonecutting("frame_slope_from_stonecutting", "frame_block", "frame_slope", 2)
    stonecutting("frame_vertical_slope_from_stonecutting", "frame_block", "frame_vertical_slope", 2)
    stonecutting("split_frame_slope_from_stonecutting", "frame_block", "split_frame_slope", 1)
    stonecutting("split_frame_vertical_slope_from_stonecutting", "frame_block", "split_frame_vertical_slope", 1)
    # Two slopes placed together make a split block, which breaks as one item: cut it back into two.
    stonecutting("frame_slope_from_split_frame_slope_stonecutting", "split_frame_slope", "frame_slope", 2)
    stonecutting("frame_vertical_slope_from_split_frame_vertical_slope_stonecutting", "split_frame_vertical_slope", "frame_vertical_slope", 2)


if __name__ == "__main__":
    main()
