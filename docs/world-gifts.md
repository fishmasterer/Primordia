# What each world is good for

Each of the eight kinds of world does one job of Minecraft's own better than any other, and has one hardship (Sky's choice
of 31 Dec 2026, "Build all eight at once"). So a second and a third colony are worth founding for what they make, and one
world makes what raises the next. Rules in `core/galaxy/WorldGifts`, the game side in `neoforge/voyage/GiftedWorlds`, with
small mixins only where the game has no event. Tests: `smallFindsTests`, `GiftedWorldGameTests`.

| Kind of world (story planet) | Near a colony, for good | Everywhere on it, until Settled |
| --- | --- | --- |
| Cratered moon (Hush) | Budding amethyst and pointed dripstone grow 4 times as fast | Furnaces and campfires don't burn |
| Volcano world (Scald) | A furnace, smoker or blast furnace on magma, or with lava at any side, needs no fuel and smelts 4 times as fast | Water poured from a bucket dries up |
| Dune sea | By day, sand laid in the open is glass after 10 seconds, and clay terracotta. Glass broken there drops itself | Farmland dries out unless water touches one of its sides |
| Archipelago (Selke) | Kelp and sugar cane grow 4 times as fast. Bone meal on living coral makes up to 4 more beside it, in water | Wheat and the like, and stems, grow only under a roof |
| Mesa badlands (Fallow) | TNT breaks 2 blocks further each way, about 4 times the blocks. As at home, every block it breaks drops | Saplings don't grow |
| Sinkhole karst (Verdance) | Crops can be planted and grow in the dark. Bone meal on a plant feeds every plant within 2 blocks | Furnace fuel lasts half as long |
| Broken ice shelf (Brumal) | Water poured in the open is ice after 3 seconds. A piston that pushes ice makes it packed ice | Wheat and the like, and stems, grow only under a roof |
| Strange highlands (Loft) | Brewing stands need no blaze powder and brew 4 times as fast | Animals don't breed |

- **Near a colony** is within 48 blocks of any colony's Outpost block there, whoever's it is, as for climate devices.
- **The kind** is the one that gives a planet its [mineral](minerals.md), so an anomaly has one of the eight by its seed. The
  hidden home planet, the Kiln and the End have none.
- **Raising a world never costs it anything.** The gift is the same at every level, and the hardship is gone at Settled and
  Living. A planet that slips back under Settled has its hardship again.
- **Goods only.** Nothing here touches Spice, Mood or prices. Goods travel by the cargo link of an Outpost block ([colonies](colonies.md)).
- **What stands stays.** Water, crops and trees that are there already are left alone, and nothing built is removed. Only furnaces go
  out on a moon. The bone meal used on a plant that can't grow is kept.
- **Only what is laid.** Frost and sun work on water, sand and clay put down by hand or by a piston, and on water that runs
  together, never on the sea or the dunes that were there. What waits is not saved: lay it again after a restart.
- **The wider hole** takes nothing with a block entity, no fluid and nothing harder than deepslate, and it is worked out before
  claims, sieges and finds have their say, so they keep it off what is theirs.
- **It works while the ground is loaded**, like any furnace.

## How a player learns of it

1. The galaxy map gives both, in a line each, for every planet it can read, before landing. The planet's page in the Journal does too.
2. The first colony on each kind of world brings a message with what it is good for, to each player of the town who is online.
3. The first time a hardship stops a player, a message says why, what lifts it and the way round it. After that a short line
   above the hotbar.
4. The Journal's page "What each world is good for", under Space.
5. The Cargo tab of an Outpost block: point at the link to see what each of the town's worlds is good for.

The Test menu has a guide for each kind, which takes you to such a planet beside a colony: `/primordia test try world_volcano`
and so on. "Settled" and "Barren" there show it with the hardship and without. A change of level shows after up to 5 seconds.
