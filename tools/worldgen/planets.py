#!/usr/bin/env python3
"""Writes each planet's own terrain: its noises, its density functions and the noise router in its noise settings.

docs/planet-terrain-plan.md, layers 1 and 2. A planet is tuned by changing the numbers in PLANETS below and running

    python3 tools/worldgen/planets.py

from the repository root. Only the noise router of a planet's noise_settings file is rewritten; its blocks, fluid,
sea level and surface rule stay as they are in the file.

Heights are in the game's "offset" units: ground stands at y = 128 + 128 * offset (so -0.5 is y 64, 0 is y 128).
A noise is seeded by its name, so primordia:hush/base and primordia:scald/base give unrelated ground from one seed.
The stamps and pads are laid by the mod's primordia:terrain_script density function (TerrainScriptFunction.java).
"""
import json
import os

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "..", "src", "main", "resources", "data", "primordia", "worldgen")


def y_of(offset):
    return 128 + 128 * offset


def noise(name, xz=1.0, y=0.0):
    return {"type": "minecraft:noise", "noise": name, "xz_scale": xz, "y_scale": y}


def spline(coordinate, points):
    """A curve over a density function: points are (location, value) pairs, flat at each point."""
    return {"type": "minecraft:spline", "spline": {
        "coordinate": coordinate,
        "points": [{"location": float(l), "value": float(v), "derivative": 0.0} for l, v in points]}}


def add(*args):
    out = args[0]
    for a in args[1:]:
        out = {"type": "minecraft:add", "argument1": out, "argument2": a}
    return out


def mul(a, b):
    return {"type": "minecraft:mul", "argument1": a, "argument2": b}


# Each planet: its noises (name -> first octave, amplitudes) and the parts of its ground height. "ground" is a curve
# over the slow base noise; "hills" a small rolling noise on top; "rough" how much 3D noise bends the ground into
# overhangs (in density, so 1.0 moves ground about 8 blocks). The planet's stamps, its signature shapes, are in SCRIPTS below.
PLANETS = {
    "hush": {
        # Airless moon: smooth grey dust plains, calcite highlands over y 110, crater basins with raised rims,
        # pock craters, and fields of tall thin spires.
        "noises": {"base": (-10, [1, 1, 1]), "hills": (-7, [1, 1]), "rough": (-5, [1, 1])},
        "ground": [(-1.0, -0.55), (0.0, -0.45), (0.3, -0.36), (0.5, -0.16), (1.0, -0.1)],
        "hills": 0.03,
        "rough": 0.25,
    },
    "selke": {
        # Storm ocean (sea at y 96): a deep floor with island rises poking out of it.
        "noises": {"base": (-9, [1, 1, 1]), "hills": (-7, [1, 1]), "rough": (-5, [1, 1])},
        "ground": [(-1.0, -0.6), (0.0, -0.4), (0.35, -0.3), (0.55, -0.16), (1.0, -0.1)],
        "hills": 0.04,
        "rough": 0.4,
    },
    "scald": {
        # Lava and ash (lava sea at y 40): broken high ground with low basins that fill with lava.
        "noises": {"base": (-9, [1, 1, 1]), "hills": (-6, [1, 1]), "rough": (-5, [1, 1])},
        "ground": [(-1.0, -0.8), (-0.3, -0.66), (0.0, -0.5), (0.5, -0.36), (1.0, -0.22)],
        "hills": 0.06,
        "rough": 0.9,
    },
    "brumal": {
        # Heavy ice (frozen sea at y 62): high cold ground over a frozen sea.
        "noises": {"base": (-10, [1, 1, 1]), "hills": (-7, [1, 1]), "rough": (-5, [1, 1])},
        "ground": [(-1.0, -0.62), (0.0, -0.42), (0.5, -0.3), (1.0, -0.12)],
        "hills": 0.05,
        "rough": 0.5,
    },
    "fallow": {
        # Dead world: low worn ground, wide and dry.
        "noises": {"base": (-10, [1, 1]), "hills": (-7, [1, 1]), "rough": (-5, [1, 1])},
        "ground": [(-1.0, -0.56), (0.0, -0.46), (0.6, -0.36), (1.0, -0.3)],
        "hills": 0.03,
        "rough": 0.4,
    },
    "verdance": {
        # Overgrown, always dusk (water at y 63): rolling wet ground with pools in its hollows.
        "noises": {"base": (-9, [1, 1, 1]), "hills": (-7, [1, 1]), "rough": (-5, [1, 1])},
        "ground": [(-1.0, -0.56), (-0.2, -0.47), (0.4, -0.36), (1.0, -0.2)],
        "hills": 0.06,
        "rough": 0.7,
    },
    "loft": {
        # Islands over an endless drop. "ground" is the height of an island's top; "isles" says where an island
        # is and how thick: a curve over the isles noise, in blocks, negative for open sky.
        "noises": {"base": (-9, [1, 1]), "hills": (-7, [1, 1]), "rough": (-5, [1, 1]), "isles": (-8, [1, 1, 0.5])},
        "ground": [(-1.0, -0.4), (0.0, -0.25), (1.0, -0.05)],
        "hills": 0.04,
        "rough": 0.5,
        "isles": [(-1.0, -14), (0.02, -14), (0.16, 12), (0.5, 44), (1.0, 62)],
        "pad_isle": 34,
    },
}


def layer(name, kind, cell, chance, radius, relief, max_relief, bias=1.0, wobble=0.0, width=0.0, field=1.0, field_scale=0,
          paint=(), fill=None):
    """One kind of stamp scattered over a planet (TerrainScript.Layer says what each number means).

    paint is the stamp's own blocks: (zone, block, depth, cover) for each, zones being floor, wall, rim, skirt, top
    and side. fill is (block, share): what stands in its bowl and how full.
    """
    out = {"name": name, "kind": kind, "cell": cell, "chance": chance, "min_radius": radius[0], "max_radius": radius[1],
           "bias": bias, "relief": relief, "max_relief": max_relief}
    if wobble:
        out["wobble"] = wobble
    if width:
        out["width"] = width
    if field < 1:
        out["field"] = field
        out["field_scale"] = field_scale
    if paint:
        out["paints"] = [{"zone": z, "block": "minecraft:" + b, "depth": d, "cover": c} for z, b, d, c in paint]
    if fill:
        out["fill"] = {"block": "minecraft:" + fill[0], "share": fill[1]}
    return out


# The terrain scripts: each planet's stamps, largest first.
SCRIPTS = {
    "hush": [
        # Old impact basins a few hundred blocks across, with a central peak.
        layer("basins", "crater", 512, 0.5, (90, 190), 0.16, 30, bias=1.6, wobble=0.07,
              paint=[("floor", "smooth_basalt", 3, 0.9), ("rim", "calcite", 2, 0.6), ("skirt", "calcite", 1, 0.3)]),
        # The craters you see from the ship.
        layer("craters", "crater", 176, 0.6, (20, 64), 0.32, 20, bias=2.0, wobble=0.05,
              paint=[("floor", "smooth_basalt", 2, 0.8), ("rim", "calcite", 2, 0.85), ("skirt", "calcite", 1, 0.45)]),
        # Pocks underfoot.
        layer("pocks", "crater", 40, 0.6, (5, 14), 0.42, 6, bias=2.0, field=0.6, field_scale=180,
              paint=[("rim", "calcite", 1, 0.5)]),
        # Winding channels where the ground split.
        layer("rilles", "rille", 448, 0.45, (120, 300), 0.06, 12, bias=1.0, wobble=0.25, width=0.035,
              paint=[("floor", "smooth_basalt", 2, 0.9)]),
        # Needle rocks, standing together in fields.
        layer("spires", "spire", 36, 0.7, (8, 14), 3.6, 52, bias=1.3, field=0.28, field_scale=260,
              paint=[("top", "calcite", 56, 0.92), ("top", "diorite", 56, 1.0), ("skirt", "calcite", 2, 0.5)]),
    ],
    "scald": [
        # Volcanoes, each with a bowl in its summit.
        layer("volcanoes", "cone", 448, 0.5, (60, 140), 0.55, 70, bias=1.5, wobble=0.08,
              paint=[("floor", "magma_block", 3, 1.0), ("rim", "obsidian", 2, 0.7), ("side", "smooth_basalt", 2, 0.55)],
              fill=("lava", 0.45)),
        # Channels cut down to the lava level, so they run molten.
        layer("lava channels", "rille", 384, 0.55, (150, 320), 0.2, 30, wobble=0.3, width=0.04,
              paint=[("floor", "magma_block", 2, 0.7), ("wall", "obsidian", 2, 0.35)]),
        # Walls of basalt.
        layer("basalt ridges", "ridge", 288, 0.5, (80, 200), 0.15, 24, wobble=0.3, width=0.08,
              paint=[("top", "smooth_basalt", 8, 1.0), ("side", "smooth_basalt", 4, 0.8)]),
        # Tables of old ash, standing together.
        layer("ash mesas", "mesa", 128, 0.6, (30, 80), 0.4, 18, bias=1.5, wobble=0.25, field=0.4, field_scale=320,
              paint=[("top", "tuff", 4, 0.9), ("side", "tuff", 18, 0.75)]),
        # Holes where a lava tube's roof fell in.
        layer("collapse pits", "pit", 48, 0.5, (6, 14), 1.5, 16, wobble=0.15, field=0.3, field_scale=200,
              paint=[("floor", "magma_block", 2, 0.8), ("wall", "obsidian", 2, 0.4)]),
    ],
    "selke": [
        # Volcano islands, standing in arcs.
        layer("islands", "cone", 320, 0.6, (50, 120), 0.5, 48, bias=1.4, wobble=0.12, field=0.45, field_scale=520,
              paint=[("floor", "prismarine", 2, 1.0), ("rim", "stone", 3, 0.9), ("side", "stone", 3, 0.5)],
              fill=("water", 0.6)),
        # Reef tables that reach the surface or stop just short of it.
        layer("reef tables", "mesa", 144, 0.45, (30, 70), 1.0, 21, bias=1.5, wobble=0.28, field=0.5, field_scale=380,
              paint=[("top", "calcite", 2, 0.7), ("side", "prismarine", 21, 0.8)]),
        # Sea stacks.
        layer("stacks", "spire", 40, 0.6, (8, 14), 3.6, 44, bias=1.3, field=0.22, field_scale=240,
              paint=[("top", "dark_prismarine", 48, 0.85), ("top", "prismarine", 48, 1.0)]),
        # Trenches in the sea floor.
        layer("trenches", "rille", 448, 0.5, (200, 400), 0.12, 34, wobble=0.3, width=0.07,
              paint=[("floor", "magma_block", 1, 0.12), ("floor", "cobbled_deepslate", 2, 0.85)]),
    ],
    "brumal": [
        # Glacier plateaus with sheer edges.
        layer("glaciers", "mesa", 512, 0.6, (80, 200), 0.3, 26, bias=1.3, wobble=0.3,
              paint=[("top", "packed_ice", 6, 0.8), ("side", "blue_ice", 26, 0.85)]),
        # Fields of crevasses.
        layer("crevasses", "rille", 192, 0.6, (90, 160), 0.3, 22, wobble=0.2, width=0.04, field=0.4, field_scale=300,
              paint=[("floor", "blue_ice", 3, 1.0), ("wall", "blue_ice", 8, 0.9)]),
        # Ridges where the ice was pushed together.
        layer("pressure ridges", "ridge", 176, 0.5, (60, 140), 0.1, 10, wobble=0.3, width=0.08,
              paint=[("top", "packed_ice", 6, 1.0), ("side", "packed_ice", 3, 0.6)]),
        # Ice domes.
        layer("ice domes", "dome", 96, 0.4, (20, 50), 0.4, 14, bias=1.4, wobble=0.1,
              paint=[("top", "blue_ice", 4, 0.8)]),
    ],
    "fallow": [
        # Mesas and buttes, worn and standing in groups.
        layer("mesas", "mesa", 256, 0.5, (24, 110), 0.6, 30, bias=2.0, wobble=0.28, field=0.55, field_scale=400,
              paint=[("top", "terracotta", 3, 0.85), ("side", "brown_terracotta", 30, 0.6), ("side", "terracotta", 30, 1.0)]),
        # River beds, long dry.
        layer("dry rivers", "rille", 512, 0.55, (200, 420), 0.05, 9, wobble=0.35, width=0.05,
              paint=[("floor", "packed_mud", 2, 0.85)]),
        # Dune crests.
        layer("dunes", "ridge", 112, 0.7, (40, 100), 0.12, 7, wobble=0.15, width=0.2, field=0.5, field_scale=350,
              paint=[("top", "smooth_sandstone", 2, 0.85), ("side", "sandstone", 2, 0.6)]),
        # Craters almost worn away.
        layer("old craters", "crater", 256, 0.3, (40, 120), 0.1, 9, bias=1.5, wobble=0.1,
              paint=[("floor", "packed_mud", 1, 0.4)]),
    ],
    "loft": [
        # Flat-topped rises on the islands.
        layer("terraces", "mesa", 160, 0.5, (24, 70), 0.3, 12, bias=1.5, wobble=0.28,
              paint=[("side", "stone", 12, 0.9)]),
        # Standing stones, in groups.
        layer("tors", "spire", 40, 0.6, (8, 13), 2.6, 30, bias=1.3, field=0.25, field_scale=220,
              paint=[("top", "andesite", 34, 0.8), ("top", "stone", 34, 1.0), ("skirt", "mossy_cobblestone", 1, 0.35)]),
        # Soft hills.
        layer("knolls", "dome", 96, 0.5, (18, 44), 0.35, 12, bias=1.3, wobble=0.15,
              paint=[("top", "moss_block", 1, 0.25)]),
    ],
    "verdance": [
        # Great rounded hills, as if over buried roots.
        layer("root domes", "dome", 192, 0.6, (30, 80), 0.5, 30, bias=1.3, wobble=0.2,
              paint=[("top", "podzol", 1, 0.5), ("top", "rooted_dirt", 1, 0.3), ("skirt", "moss_block", 1, 0.5)]),
        # Sinkholes.
        layer("sinkholes", "pit", 64, 0.5, (8, 22), 1.4, 24, wobble=0.15, field=0.35, field_scale=260,
              paint=[("floor", "mud", 2, 1.0), ("wall", "moss_block", 3, 0.7)], fill=("water", 0.35)),
        # Wide winding valleys where the mist gathers.
        layer("mist valleys", "rille", 448, 0.55, (150, 350), 0.1, 20, wobble=0.35, width=0.1,
              paint=[("floor", "moss_block", 1, 0.6), ("floor", "mud", 1, 0.4)]),
    ],
}

# The regions (layer 4): each planet's biomes and where they lie. "home" is the planet's first biome, which its
# species and habitat are keyed on; every other region is that biome's file with "effects" changed and its own ground.
# A region lies where the planet's own shapes are: "erosion" and "ridges" each name a layer of the terrain script and
# a measure of it ("field": where its stamps gather; "cover": on one of its stamps, out to a share of its radius),
# and "base" is the slow noise the plain ground is drawn from (high where the ground is high).
# Each region: (biome, base from-to, erosion, ridges, top block, block under it, effects). erosion and ridges are
# 0 (outside), 1 (inside) or None (either).
REGIONS = {
    "hush": {
        "home": "hush_plains",
        "erosion": ("spires", "field", 1.0),
        "ridges": ("basins", "cover", 0.95),
        "regions": [
            # Dust Plains: the grey ground between.
            ("hush_plains", (-2.0, 0.42), 0, 0, None, None, {}),
            # Calcite Highlands: the high pale ground.
            ("hush_highlands", (0.42, 2.0), 0, 0, "calcite", "diorite", {"fog_color": 0x23232A}),
            # Spire Reaches: where the needle rocks stand.
            ("hush_spires", (-2.0, 2.0), 1, 0, "dripstone_block", "tuff",
             {"fog_color": 0x1A1512, "particle": {"options": {"type": "minecraft:white_ash"}, "probability": 0.004}}),
            # Basin Floors: the dark seas inside the great craters.
            ("hush_basins", (-2.0, 2.0), None, 1, "smooth_basalt", "basalt", {"fog_color": 0x08080C}),
        ],
    },
    "scald": {
        "home": "scald_ash",
        "erosion": ("ash mesas", "field", 1.0),
        "ridges": ("volcanoes", "cover", 1.0),
        "regions": [
            # Ash Wastes: the broken ground between.
            ("scald_ash", (-0.28, 2.0), 0, 0, None, None, {}),
            # Ash Tables: where the mesas of old ash stand.
            ("scald_tables", (-0.28, 2.0), 1, 0, "tuff", "basalt",
             {"fog_color": 0x6A5A4A, "particle": {"options": {"type": "minecraft:white_ash"}, "probability": 0.12}}),
            # Lava Basins: the low ground the lava fills.
            ("scald_basins", (-2.0, -0.28), None, 0, "blackstone", "magma_block",
             {"fog_color": 0x7A2A10, "sky_color": 0x4A1808, "particle": {"options": {"type": "minecraft:ash"}, "probability": 0.08}}),
            # Cinder Slopes: the flanks of the volcanoes.
            ("scald_cinder", (-2.0, 2.0), None, 1, "cobbled_deepslate", "basalt",
             {"fog_color": 0x3A2A28, "particle": {"options": {"type": "minecraft:ash"}, "probability": 0.15}}),
        ],
    },
    "selke": {
        "home": "selke_sea",
        "erosion": ("reef tables", "field", 1.0),
        "ridges": ("islands", "cover", 1.0),
        "regions": [
            # Open Sea.
            ("selke_sea", (-0.35, 2.0), 0, 0, None, None, {}),
            # The Deeps: the low dark floor far under the storm.
            ("selke_deeps", (-2.0, -0.35), None, 0, "cobbled_deepslate", "deepslate", {"water_color": 0x1B2F6B, "water_fog_color": 0x02030A}),
            # Reef Shallows: bright water over the reef tables.
            ("selke_reef", (-0.35, 2.0), 1, 0, "sand", "sandstone", {"water_color": 0x3FD8D0, "water_fog_color": 0x0A3A3C}),
            # Storm Isles: the volcano islands.
            ("selke_isles", (-2.0, 2.0), None, 1, "andesite", "stone", {"fog_color": 0x3A4048, "sky_color": 0x2A3038}),
        ],
    },
    "brumal": {
        "home": "brumal_tundra",
        "erosion": ("crevasses", "field", 1.0),
        "ridges": ("glaciers", "cover", 1.0),
        "regions": [
            # Tundra.
            ("brumal_tundra", (-0.3, 2.0), 0, 0, None, None, {}),
            # Frozen Sea: the low ground the ice fills.
            ("brumal_sea", (-2.0, -0.3), None, 0, "packed_ice", "blue_ice", {"fog_color": 0x9FB8D8}),
            # Crevasse Fields.
            ("brumal_rifts", (-0.3, 2.0), 1, 0, "snow_block", "blue_ice",
             {"fog_color": 0x7F9FCF, "particle": {"options": {"type": "minecraft:snowflake"}, "probability": 0.02}}),
            # Glacier Plateau.
            ("brumal_glacier", (-2.0, 2.0), None, 1, "packed_ice", "blue_ice", {"fog_color": 0xDCE8F4, "sky_color": 0xB8D0EC}),
        ],
    },
    "fallow": {
        "home": "fallow_waste",
        "erosion": ("dunes", "field", 1.0),
        "ridges": ("mesas", "field", 1.0),
        "regions": [
            # Waste.
            ("fallow_waste", (-2.0, 2.0), 0, 0, None, None, {}),
            # Dune Sea.
            ("fallow_dunes", (-2.0, 2.0), 1, 0, "sand", "sandstone", {"fog_color": 0xC8B078, "sky_color": 0xA89868}),
            # Mesa Country.
            ("fallow_mesa", (-2.0, 2.0), None, 1, "red_sandstone", "terracotta", {"fog_color": 0xB07850, "sky_color": 0x987058}),
        ],
    },
    "verdance": {
        "home": "verdance_canopy",
        "erosion": ("sinkholes", "field", 1.0),
        "ridges": ("root domes", "cover", 1.0),
        "regions": [
            # Canopy.
            ("verdance_canopy", (-0.45, 0.45), 0, None, None, None, {}),
            # Bog: the low wet ground.
            ("verdance_bog", (-2.0, -0.45), None, None, "mud", "mud", {"fog_color": 0x2F3A26, "water_color": 0x617B64, "water_fog_color": 0x232317}),
            # Fungal Hollows: sinkhole country.
            ("verdance_hollows", (-0.45, 2.0), 1, None, "mycelium", "dirt",
             {"fog_color": 0x3A2A44, "particle": {"options": {"type": "minecraft:mycelium"}, "probability": 0.02}}),
            # Root Heights: the high ground.
            ("verdance_heights", (0.45, 2.0), 0, None, "podzol", "dirt", {"fog_color": 0x2A3A30}),
        ],
    },
    "loft": {
        "home": "loft_islands",
        "erosion": ("tors", "field", 1.0),
        "ridges": ("terraces", "cover", 1.0),
        "regions": [
            # Meadow Isles.
            ("loft_islands", (-2.0, 0.35), 0, None, None, None, {}),
            # Stone Isles: where the tors stand.
            ("loft_stone", (-2.0, 2.0), 1, None, "coarse_dirt", "stone", {"fog_color": 0xA8B0B8}),
            # High Isles: the highest islands, under snow.
            ("loft_high", (0.35, 2.0), 0, None, "snow_block", "stone", {"fog_color": 0xE0E8F4, "sky_color": 0x9FC0F0}),
        ],
    },
}


def regions(p, settings):
    """Writes a planet's region biomes, its biome source and tag, and the regions' own ground into its surface rule."""
    spec = REGIONS[p]
    data = os.path.join(ROOT, "..")
    with open(os.path.join(ROOT, "biome", spec["home"] + ".json")) as f:
        home = json.load(f)

    def measure(m):
        layer_name, kind, within = m
        return {"type": "minecraft:flat_cache", "argument": {"type": "primordia:stamp_region", "script": f"primordia:{p}/offset",
                                                             "layer": layer_name, "measure": kind, "within": within}}

    settings["noise_router"]["erosion"] = measure(spec["erosion"])
    settings["noise_router"]["ridges"] = measure(spec["ridges"])
    span = {0: [-1.0, 0.5], 1: [0.5, 2.0], None: [-2.0, 2.0]}
    biomes, ground = [], []
    for biome, base, erosion, ridges, top, under, effects in spec["regions"]:
        if biome != spec["home"]:
            made = json.loads(json.dumps(home))
            made["effects"].update(effects)
            write(os.path.join(ROOT, "biome", biome + ".json"), made)
        biomes.append({"biome": f"primordia:{biome}", "parameters": {
            "temperature": 0.0, "humidity": 0.0, "continentalness": [base[0], base[1]], "erosion": span[erosion],
            "weirdness": span[ridges], "depth": 0.0, "offset": 0.0}})
        if top:
            def floor(deep):
                return {"type": "minecraft:stone_depth", "offset": 0, "surface_type": "floor", "add_surface_depth": deep, "secondary_depth_range": 0}
            ground.append({"type": "minecraft:condition", "if_true": {"type": "minecraft:biome", "biome_is": [f"primordia:{biome}"]}, "then_run": {
                "type": "minecraft:sequence", "sequence": [
                    {"type": "minecraft:condition", "if_true": floor(False), "then_run": {"type": "minecraft:block", "result_state": {"Name": "minecraft:" + top}}},
                    {"type": "minecraft:condition", "if_true": floor(True), "then_run": {"type": "minecraft:block", "result_state": {"Name": "minecraft:" + under}}}]}})
    # The regions' ground goes in right after the bedrock floor, ahead of the planet's own ground. A rule already
    # there from an earlier run is replaced.
    rules = [r for r in settings["surface_rule"]["sequence"] if r.get("if_true", {}).get("type") != "minecraft:biome"]
    settings["surface_rule"]["sequence"] = rules[:1] + ground + rules[1:]
    with open(os.path.join(data, "dimension", p + ".json")) as f:
        dimension = json.load(f)
    dimension["generator"]["biome_source"] = {"type": "minecraft:multi_noise", "biomes": biomes}
    write(os.path.join(data, "dimension", p + ".json"), dimension)
    write(os.path.join(data, "tags", "worldgen", "biome", "is_" + p + ".json"), {"values": [b["biome"] for b in biomes]})


# How quickly density grows with depth below the ground. Vanilla's is about this near its plains.
SHARPNESS = 16.0


def write(path, data):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def slides(x):
    """Vanilla's floor and ceiling: solid at the bottom of the world, air at its top, whatever x says."""
    return add(0.1171875, mul({"type": "minecraft:y_clamped_gradient", "from_y": -64, "to_y": -40, "from_value": 0.0, "to_value": 1.0},
                              add(-0.1171875, -0.078125, mul({"type": "minecraft:y_clamped_gradient", "from_y": 240, "to_y": 256, "from_value": 1.0, "to_value": 0.0},
                                                              add(0.078125, x)))))


def caves(p, sloped):
    """Vanilla's cave carving round the planet's own ground (cheese, spaghetti, pillars and noodles)."""
    # No cave mouth opens on a landing pad: pad_solid is 0 on open land and large on a pad.
    entrances = add("minecraft:overworld/caves/entrances", f"primordia:{p}/pad_solid")
    deep = {"type": "minecraft:max",
            "argument1": {"type": "minecraft:min",
                          "argument1": {"type": "minecraft:min",
                                        "argument1": add(mul(4.0, {"type": "minecraft:square", "argument": noise("minecraft:cave_layer", 1.0, 8.0)}),
                                                         add({"type": "minecraft:clamp", "input": add(0.27, noise("minecraft:cave_cheese", 1.0, 0.6666666666666666)), "min": -1.0, "max": 1.0},
                                                             {"type": "minecraft:clamp", "input": add(1.5, mul(-0.64, sloped)), "min": 0.0, "max": 0.5})),
                                        "argument2": entrances},
                          "argument2": add("minecraft:overworld/caves/spaghetti_2d", "minecraft:overworld/caves/spaghetti_roughness_function")},
            "argument2": {"type": "minecraft:range_choice", "input": "minecraft:overworld/caves/pillars", "min_inclusive": -1000000.0, "max_exclusive": 0.03,
                          "when_in_range": -1000000.0, "when_out_of_range": "minecraft:overworld/caves/pillars"}}
    near = {"type": "minecraft:min", "argument1": sloped, "argument2": mul(5.0, entrances)}
    return {"type": "minecraft:range_choice", "input": sloped, "min_inclusive": -1000000.0, "max_exclusive": 1.5625,
            "when_in_range": near, "when_out_of_range": deep}


def build(p, spec):
    df = os.path.join(ROOT, "density_function", p)
    for name, (first, amps) in spec["noises"].items():
        write(os.path.join(ROOT, "noise", p, name + ".json"), {"firstOctave": first, "amplitudes": amps})

    # The plain ground, then the planet's terrain script on it: its stamps, and a flat pad at each landing zone and
    # at the Waymark, kept clear of the planet's sea.
    plain = add(spline(noise(f"primordia:{p}/base"), spec["ground"]), mul(spec["hills"], noise(f"primordia:{p}/hills")))
    write(os.path.join(ROOT, "noise", p, "stamps.json"), {"firstOctave": 0, "amplitudes": [1]})
    with open(os.path.join(ROOT, "..", "planets", p + ".json")) as f:
        planet = json.load(f)
    with open(os.path.join(ROOT, "noise_settings", p + ".json")) as f:
        sea = json.load(f)["sea_level"]
    wide = 2 if p == "selke" else 1  # an island needs a longer shore than a levelled field
    spots = [(z, 16, 28 * wide) for z in planet["zones"]]
    if planet.get("life", {}).get("waymark"):
        spots.append((planet["life"]["waymark"], 10, 22 * wide))
    # Selke's pads stand as low islands; elsewhere a pad only has to clear the sea.
    pads = [{"x": x, "z": z, "radius": r, "ease": e, "min_y": sea + 3} for (x, z), r, e in spots]
    write(os.path.join(df, "offset.json"), {"type": "minecraft:cache_2d", "argument": {
        "type": "primordia:terrain_script", "plain": plain, "seed": f"primordia:{p}/stamps",
        "layers": SCRIPTS.get(p, []), "pads": pads}})
    write(os.path.join(df, "depth.json"), add(f"primordia:{p}/offset",
                                              {"type": "minecraft:y_clamped_gradient", "from_y": -64, "to_y": 320, "from_value": 1.5, "to_value": -1.5}))
    # The rough 3D ground is calmed on the pads, so they are level to the block.
    write(os.path.join(df, "open_ground.json"), {"type": "minecraft:cache_2d", "argument": {"type": "primordia:open_ground", "pads": pads}})
    write(os.path.join(df, "pad_solid.json"), mul(10.0, add(1.0, mul(-1.0, f"primordia:{p}/open_ground"))))
    write(os.path.join(df, "sloped_cheese.json"), add(mul(SHARPNESS, f"primordia:{p}/depth"),
                                                      mul(f"primordia:{p}/open_ground", mul(spec["rough"], noise(f"primordia:{p}/rough", 1.0, 1.0)))))

    path = os.path.join(ROOT, "noise_settings", p + ".json")
    with open(path) as f:
        settings = json.load(f)
    router = settings["noise_router"]
    router["continents"] = {"type": "minecraft:flat_cache", "argument": noise(f"primordia:{p}/base")}
    router["erosion"] = {"type": "minecraft:flat_cache", "argument": noise(f"primordia:{p}/hills")}
    router["ridges"] = {"type": "minecraft:flat_cache", "argument": noise(f"primordia:{p}/rough")}
    router["depth"] = f"primordia:{p}/depth"
    router["initial_density_without_jaggedness"] = slides(mul(SHARPNESS, f"primordia:{p}/depth"))
    if "isles" in spec:
        # An island: solid from its top (the scripted ground) down through its thickness, tapering to nothing at
        # its edge. Every pad has an island under it. "above" and "below" are in blocks, positive inside the rock.
        y = {"type": "minecraft:y_clamped_gradient", "from_y": -64, "to_y": 320, "from_value": -64.0, "to_value": 320.0}
        top = add(128.0, mul(128.0, f"primordia:{p}/offset"))
        thick = {"type": "minecraft:cache_2d", "argument": {"type": "minecraft:max",
                 "argument1": spline(noise(f"primordia:{p}/isles"), spec["isles"]),
                 "argument2": add(-14.0, mul(spec["pad_isle"] + 14.0, add(1.0, mul(-1.0, f"primordia:{p}/open_ground"))))}}
        write(os.path.join(df, "thickness.json"), thick)
        above = add(top, mul(-1.0, y))
        below = add(y, mul(-1.0, add(top, mul(-1.0, f"primordia:{p}/thickness"))))
        isle = add(mul(0.125, {"type": "minecraft:min", "argument1": above, "argument2": below}),
                   mul(f"primordia:{p}/open_ground", mul(spec["rough"], noise(f"primordia:{p}/rough", 1.0, 1.0))))
        router["final_density"] = {"type": "minecraft:squeeze", "argument": mul(0.64, {"type": "minecraft:interpolated", "argument": {
            "type": "minecraft:blend_density", "argument": isle}})}
    else:
        sloped = f"primordia:{p}/sloped_cheese"
        router["final_density"] = {"type": "minecraft:min",
                                   "argument1": {"type": "minecraft:squeeze", "argument": mul(0.64, {"type": "minecraft:interpolated", "argument": {
                                       "type": "minecraft:blend_density", "argument": slides(caves(p, sloped))}})},
                                   "argument2": add("minecraft:overworld/caves/noodle", f"primordia:{p}/pad_solid")}
    if p in REGIONS:
        regions(p, settings)
    write(path, settings)


if __name__ == "__main__":
    for planet, spec in PLANETS.items():
        build(planet, spec)
        low = min(v for _, v in spec["ground"])
        high = max(v for _, v in spec["ground"])
        print(f"{planet}: ground from y {y_of(low):.0f} to y {y_of(high):.0f} before hills and shapes")
