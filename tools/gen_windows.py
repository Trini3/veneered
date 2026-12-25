#!/usr/bin/env python3
"""Generates the window, window pane and framed glass models, blockstates, item models and textures, loot tables and
recipes.

Frame faces use #frame (repainted with the held block in the world), glass faces use vanilla's glass texture and are
never repainted: block/Windows.java decides which is which from each face's position, so every glass face must lie
in the glass area and every frame face in the frame area (2-pixel border, plus the + for grids). Faces are split into
separate elements along those lines for that reason.
- Windows are flat like vanilla glass: every face of the cube is glass in a border, made of zero-thickness elements.
  Their empty frame uses textures/block/<name>_frame.png (the frame texture's border, plus a + for grids), which is
  also the top layer of the pane item icons.
- Framed glass is the inset version: a full-depth frame around the block with the glass in its middle plane.
- Pane models follow vanilla's glass pane templates (post, side, side_alt, noside, noside_alt) with the same multipart
  blockstate.
Run from the repo root: python3 tools/gen_windows.py
"""
import json
from pathlib import Path

from PIL import Image

RES = Path("src/main/resources")
ASSETS = RES / "assets/veneer"
DATA = RES / "data/veneer"
TEXTURES = {"frame": "veneer:block/frame", "glass": "minecraft:block/glass", "particle": "veneer:block/frame"}
BORDER, BAR_MIN, BAR_MAX = 2, 7, 9


GUI_YAW = 190


def write(path, obj):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(obj, indent=2) + "\n")


def el(frm, to, faces):
    """faces: {name: (texture, cullface or None)}"""
    out = {}
    for name, (texture, cull) in faces.items():
        f = {"texture": "#" + texture}
        if cull:
            f["cullface"] = cull
        out[name] = f
    return {"from": frm, "to": to, "faces": out}


def face_rects(grid):
    """(u0, v0, u1, v1, texture) rectangles making up one face of a flat window, in pixels."""
    lo, hi = BORDER, 16 - BORDER
    rects = [(0, 0, 16, lo, "frame"), (0, hi, 16, 16, "frame"), (0, lo, lo, hi, "frame"), (hi, lo, 16, hi, "frame")]
    if not grid:
        return rects + [(lo, lo, hi, hi, "glass")]
    rects += [(lo, BAR_MIN, hi, BAR_MAX, "frame"), (BAR_MIN, lo, BAR_MAX, BAR_MIN, "frame"), (BAR_MIN, BAR_MAX, BAR_MAX, hi, "frame")]
    for u0, u1 in ((lo, BAR_MIN), (BAR_MAX, hi)):
        for v0, v1 in ((lo, BAR_MIN), (BAR_MAX, hi)):
            rects.append((u0, v0, u1, v1, "glass"))
    return rects


def flat_window_elements(grid):
    """Every face of the cube is a window: zero-thickness elements on the block's surface, culled like a full block.
    u, v across each face are the same axes Windows.flatSlot uses (x/y on north and south, z/y on west and east, x/z
    on up and down)."""
    places = {
        "north": lambda u, v: [u, v, 0], "south": lambda u, v: [u, v, 16],
        "west": lambda u, v: [0, v, u], "east": lambda u, v: [16, v, u],
        "down": lambda u, v: [u, 0, v], "up": lambda u, v: [u, 16, v],
    }
    elements = []
    for face, place in places.items():
        for u0, v0, u1, v1, texture in face_rects(grid):
            elements.append(el(place(u0, v0), place(u1, v1), {face: (texture, face)}))
    return elements


def framed_glass_elements(grid):
    """Framed glass looked through along z: a 2-pixel frame around the block, glass in the middle plane."""
    F = "frame"
    elements = [
        el([0, 0, 0], [16, 2, 16], {"down": (F, "down"), "up": (F, None), "north": (F, "north"), "south": (F, "south"),
                                    "west": (F, "west"), "east": (F, "east")}),
        el([0, 14, 0], [16, 16, 16], {"up": (F, "up"), "down": (F, None), "north": (F, "north"), "south": (F, "south"),
                                      "west": (F, "west"), "east": (F, "east")}),
        el([0, 2, 0], [2, 14, 16], {"west": (F, "west"), "east": (F, None), "north": (F, "north"), "south": (F, "south")}),
        el([14, 2, 0], [16, 14, 16], {"east": (F, "east"), "west": (F, None), "north": (F, "north"), "south": (F, "south")}),
    ]
    glass = {"north": ("glass", None), "south": ("glass", None)}
    if not grid:
        elements.append(el([2, 2, 8], [14, 14, 8], glass))
        return elements
    for x0, x1 in ((2, 7), (9, 14)):
        for y0, y1 in ((2, 7), (9, 14)):
            elements.append(el([x0, y0, 8], [x1, y1, 8], glass))
    # The +: a vertical bar and two horizontal halves, 2 pixels deep in the middle of the block.
    elements.append(el([7, 2, 7], [9, 14, 9], {"north": (F, None), "south": (F, None), "west": (F, None), "east": (F, None)}))
    for x0, x1 in ((2, 7), (9, 14)):
        elements.append(el([x0, 7, 7], [x1, 9, 9], {"north": (F, None), "south": (F, None), "up": (F, None), "down": (F, None)}))
    return elements


def pane_side(grid, alt):
    """Vanilla's pane arm ([7,0,0]-[9,16,7], or [7,0,9]-[9,16,16] for alt) split into frame and glass parts."""
    F = "frame"
    end = "south" if alt else "north"

    def z(a, b):  # z range measured from the arm's outer end
        return (16 - b, 16 - a) if alt else (a, b)

    def arm(y0, y1, z0, z1, faces):
        za, zb = z(z0, z1)
        return el([7, y0, za], [9, y1, zb], faces)

    elements = [
        arm(0, 2, 0, 7, {"west": (F, None), "east": (F, None), "down": (F, None), end: (F, end)}),
        arm(14, 16, 0, 7, {"west": (F, None), "east": (F, None), "up": (F, None), end: (F, end)}),
        arm(2, 14, 0, 2, {"west": (F, None), "east": (F, None), end: (F, end)}),
    ]
    glass = {"west": ("glass", None), "east": ("glass", None)}
    if grid:
        elements.append(arm(2, 7, 2, 7, glass))
        elements.append(arm(7, 9, 2, 7, {"west": (F, None), "east": (F, None)}))
        elements.append(arm(9, 14, 2, 7, glass))
    else:
        elements.append(arm(2, 14, 2, 7, glass))
    return elements


def pane_noside(grid, alt):
    """The post's face on a side with no neighbour: north face, or east face for alt (like vanilla)."""
    face = "east" if alt else "north"
    if grid:
        return [el([7, 0, 7], [9, 16, 9], {face: ("frame", None)})]
    return [
        el([7, 0, 7], [9, 2, 9], {face: ("frame", None)}),
        el([7, 2, 7], [9, 14, 9], {face: ("glass", None)}),
        el([7, 14, 7], [9, 16, 9], {face: ("frame", None)}),
    ]


def model(elements, ao=True, textures=TEXTURES):
    m = {"parent": "minecraft:block/block", "textures": textures, "elements": elements}
    if not ao:
        m["ambientocclusion"] = False
    return m


def frame_texture(grid):
    """A window's empty frame: the frame texture's 2-pixel border (and a shaded + for grids) around a transparent
    middle. Used by the flat window models and as the top layer of the pane item icons."""
    frame = Image.open(ASSETS / "textures/block/frame.png").convert("RGBA")
    out = Image.new("RGBA", (16, 16), (0, 0, 0, 0))
    for x in range(16):
        for y in range(16):
            if x < 2 or x > 13 or y < 2 or y > 13:
                out.putpixel((x, y), frame.getpixel((x, y)))
            elif grid and (x in (7, 8) or y in (7, 8)):
                light = frame.getpixel((1, 1)) if (x == 7 or y == 7) else frame.getpixel((14, 14))
                out.putpixel((x, y), light)
    return out


def main():
    for name, grid in (("framed_window", False), ("grid_framed_window", True)):
        # Under block/ so the pane icons' two layers sit on the blocks atlas (item models may only use one atlas).
        texture = ASSETS / f"textures/block/{name}_frame.png"
        texture.parent.mkdir(parents=True, exist_ok=True)
        frame_texture(grid).save(texture)

        write(ASSETS / f"models/block/{name}.json", model(flat_window_elements(grid), textures={
            **TEXTURES, "frame": f"veneer:block/{name}_frame"}))
        write(ASSETS / f"blockstates/{name}.json", {"variants": {"": {"model": f"veneer:block/{name}"}}})
        write(ASSETS / f"items/{name}.json", {"model": {"type": "minecraft:model", "model": f"veneer:block/{name}"}})

        glass = "grid_framed_glass" if grid else "framed_glass"
        write(ASSETS / f"models/block/{glass}.json", model(framed_glass_elements(grid)))
        write(ASSETS / f"blockstates/{glass}.json", {"variants": {
            "axis=z": {"model": f"veneer:block/{glass}"},
            "axis=x": {"model": f"veneer:block/{glass}", "y": 90},
            "axis=y": {"model": f"veneer:block/{glass}", "x": 90},
        }})
        # The block model seen from the usual corner shows mostly solid frame sides, so the inventory icon is turned
        # to face the glass more.
        write(ASSETS / f"models/item/{glass}.json", {"parent": f"veneer:block/{glass}", "display": {"gui": {
            "rotation": [30, GUI_YAW, 0], "translation": [0, 0, 0], "scale": [0.625, 0.625, 0.625]}}})
        write(ASSETS / f"items/{glass}.json", {"model": {"type": "minecraft:model", "model": f"veneer:item/{glass}"}})

        pane = f"{name}_pane"
        write(ASSETS / f"models/block/{pane}_post.json", model([el([7, 0, 7], [9, 16, 9], {"down": ("frame", None), "up": ("frame", None)})], ao=False))
        write(ASSETS / f"models/block/{pane}_side.json", model(pane_side(grid, False), ao=False))
        write(ASSETS / f"models/block/{pane}_side_alt.json", model(pane_side(grid, True), ao=False))
        write(ASSETS / f"models/block/{pane}_noside.json", model(pane_noside(grid, False), ao=False))
        write(ASSETS / f"models/block/{pane}_noside_alt.json", model(pane_noside(grid, True), ao=False))
        m = f"veneer:block/{pane}"
        write(ASSETS / f"blockstates/{pane}.json", {"multipart": [
            {"apply": {"model": m + "_post"}},
            {"apply": {"model": m + "_side"}, "when": {"north": "true"}},
            {"apply": {"model": m + "_side", "y": 90}, "when": {"east": "true"}},
            {"apply": {"model": m + "_side_alt"}, "when": {"south": "true"}},
            {"apply": {"model": m + "_side_alt", "y": 90}, "when": {"west": "true"}},
            {"apply": {"model": m + "_noside"}, "when": {"north": "false"}},
            {"apply": {"model": m + "_noside_alt"}, "when": {"east": "false"}},
            {"apply": {"model": m + "_noside_alt", "y": 90}, "when": {"south": "false"}},
            {"apply": {"model": m + "_noside", "y": 270}, "when": {"west": "false"}},
        ]})
        write(ASSETS / f"models/item/{pane}.json", {"parent": "minecraft:item/generated", "textures": {
            "layer0": "minecraft:block/glass", "layer1": f"veneer:block/{name}_frame"}})
        write(ASSETS / f"items/{pane}.json", {"model": {"type": "minecraft:model", "model": f"veneer:item/{pane}"}})

        for block in (name, pane, glass):
            write(DATA / f"loot_table/blocks/{block}.json", {
                "type": "minecraft:block",
                "pools": [{
                    "condition": {"type": "minecraft:survives_explosion"},
                    "entries": [{"type": "minecraft:item", "name": f"veneer:{block}"}],
                    "rolls": 1,
                }],
                "random_sequence": f"veneer:blocks/{block}",
            })

        # Glass in the middle, 4 sticks: a diamond (plain) or the four corners (grid).
        write(DATA / f"recipe/{name}.json", {
            "type": "minecraft:crafting_shaped",
            "category": "building",
            "pattern": ["S S", " G ", "S S"] if grid else [" S ", "SGS", " S "],
            "key": {"S": "minecraft:stick", "G": "minecraft:glass"},
            "result": {"id": f"veneer:{name}", "count": 1},
        })
        # Window and framed glass turn into each other.
        for result, ingredient in ((glass, name), (name, glass)):
            write(DATA / f"recipe/{result}{'' if result == glass else '_from_' + glass}.json", {
                "type": "minecraft:crafting_shapeless",
                "category": "building",
                "ingredients": [f"veneer:{ingredient}"],
                "result": {"id": f"veneer:{result}", "count": 1},
            })
        # Panes like vanilla glass panes: 6 in two rows make 16.
        write(DATA / f"recipe/{pane}.json", {
            "type": "minecraft:crafting_shaped",
            "category": "building",
            "pattern": ["###", "###"],
            "key": {"#": f"veneer:{name}"},
            "result": {"id": f"veneer:{pane}", "count": 16},
        })


if __name__ == "__main__":
    main()
