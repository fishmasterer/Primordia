# Tribe stage: design list (art, screens and the founding step)

For the "Build the Tribe stage" thread. Builds on the Tribe stage spec (https://claude.ai/artifact/Tp2A3T8xxFcNUnSY6tKkc2)
and keeps its rules and numbers. Only the places marked **Spec change** differ from it. All art is original and was
rendered offline from the repo's real UI sprites and fonts. `src/` holds the scripts, so the hut templates, the Totem
model and the icon pixel maps can be copied straight into `tools/art/`.

Where the ideas come from:
- **Spore, tribal stage:** a portrait roster, food as the one currency, tool huts that give roles visible tools, and a totem that records what the tribe did.
- **MineColonies:** a ghost preview while placing a build, and builders who raise it block by block.
- **Banished and Northgard:** plus and minus job counts, and a territory that grows with each building.

## 1. From creature to tribe (01, 01b)

1. **Ready.** When `StageGoals.complete` turns true:
   - A toast says "Your kind is ready to gather".
   - The goals tracker switches to a "Found a tribe" checklist: stripped logs 3, bone blocks 2, feathers 2, Craft a Totem, Place it near your Nest. The counts are read from the inventory.
   - The Totem recipe unlocks in the recipe book, and the journal's Founding page opens now (**Spec change:** the spec opens it only after the first Totem).
   - Optional, cosmetic only: at dusk the Nest herd shows the social-call thought bubble once.
2. **Place the Totem.** It goes down **uncarved**, after the same checks as the spec (gate, a Nest within 48 blocks, no tribe yet). Nothing is taken yet. Using it opens **Found a tribe**. Breaking it gives the item back. (**Spec change:** this replaces founding the moment it is placed, so nobody founds by accident.)
3. **Found a tribe screen (CAMP skin)** has three columns:
   - Left: the founder body on a floor disc ("Kin hatch with this body"), with an **Edit at Nest first** button.
   - Middle: what comes with you (pack, herd, Nest food, body, DNA and level) and what changes (Nest raids become tribe raids, migration turns off, the Nest stays your editor and respawn point).
   - Right: the trait card from your play style, the tribe name field (default "<Species> Tribe") and the claim size.
   - Footer: the 300 DNA cost, **Not yet**, and **Found the tribe** (primary). DNA is taken here.
4. **The founding (about 6 s, never moves the camera):**
   - 3 base-drum notes and wood-chip particles, and the face texture swaps to carved.
   - A ring of claim particles grows out to radius 24, then the faint claim line stays for 10 s.
   - The pack and herd walk in and sit in a ring 3 blocks out, and their collar layer appears.
   - A vanilla title "The Mossback Tribe" with the subtitle "Founded: Hearthbound", then the Chief advancement toast.
5. **First kin.** An egg appears at the Totem's foot, rendered by the block entity with crack stages that follow the hatch timer. The goals tracker switches to tribe goals: Hatch to 4 kin, Plan your first hut, Reach 8 members.

## 2. The Totem (02)

- **Shape:** 1x1x2, made of a stripped-log column, a dark foot, a woven band, bone tusks, a carved face on two sides and a feather crest that sticks out of the top of the model.
- **Blockstates:**
  - `carved` (false until founded).
  - `marks` 0 to 4: an ochre ring for each of first hut, 8 members, 12 members and Held the line. This is Spore's "the totem remembers".
  - `raid`: the eyes turn orange.
- **Colour:**
  - Paint and band use tintindex 0, from the tribe's species colour.
  - The eyes glow in the detail colour on the emissive layer, under 5% of pixels, as the style guide asks.
  - Teeth and tusks use the fixed off-white #EDE3C8.

## 3. Huts (03, 05, 06)

The templates are vanilla blocks only, with tag swaps as in the spec. The scripts count the blocks:

| Hut | Template blocks | Suggested cost (**Spec change**) |
| --- | --- | --- |
| Den 5x5x4 | 12 log, 33 planks, 16 slab, 9 hay (70 blocks) | 12 logs, 41 planks, 9 hay, 60 food (spec: 40 planks, 4 hay) |
| Larder 5x5x4, open front | 8 log, 12 planks, 25 slab, 13 cobble, 4 barrel | 8 logs, 25 planks, 13 cobble, 4 barrels, 40 food |
| Watch Post 3x3x7 | 24 log, 8 planks, 7 slab, 3 fence, 4 ladder, 2 torch (48) | Same as the spec: 24 logs, 16 planks, 4 ladders, 2 torches |
| Mender's Hut 5x5x4 (Dec 2026) | Wool lodge, moss hollow or stone hut, with wool bedding | 40 food. The healer heals twice as much. Optional |
| Drum Circle 5x5x2 (Dec 2026) | Note-block drums topped with hide, round a campfire | 30 food. A failed music performance for a rival can be tried again at once. Optional |

- Costs are counted in planks. Builders cut slabs (2 per plank) and fences (1 per plank) from them, so the Stores never need crafted parts.
- Five hut kinds since the density check; the Huts tab shows three cards at a time and pages with arrows.
- Doorways face the Totem. Rotate the template with the Hut Stake.
- **Hut Stake preview (06):** a green see-through outline over clear ground, red over player blocks, and the claim edge drawn as a dashed teal line. The action bar says "Hut Stake: Den. Sneak-use to turn, use to confirm."

## 4. Members (04)

**Replaced in Dec 2026** by paint, clothes and sculpted tools: see [kin-look.md](kin-look.md). Kept here for the thinking.

- **Kin** have the chief's saved body at **90% size**, so the chief reads as the biggest, plus two role marks:
  - A 2-voxel role **band** round the chest and cheek stripes, painted in body space.
  - A role **tool** drawn as a render layer, not an item: gatherer, a woven basket on the back (ochre #D9A441); builder, a stone mallet in the mouth (umber #8A5A34); hunter, a bone-tipped spear (clay #B8452E); guard, a round hide shield on the flank (chalk #E8E0CC); caller, a shell horn on a cord (woad #4C8FD0).
- **Companions** keep their own body, wear a teal-and-bone **bead collar**, and carry only the hunter or guard tool. They get no paint.
- **Chief:** a feather **mantle** at the neck and a crest, with a client config switch to hide it.
- **Name plates:** the role icon, then the name. When looked at, a second line shows the tribe name. Kin names come from a syllable list (Vessi, Oba, Ruk, Tamo, Lisk, Pemma).
- **Tribal tools and items:** the only new inventory items are the Totem and the Hut Stake. The Bone Whistle gains the tribe order (sneak-use, as in the spec). Role tools are visual only, so there are no items to manage, which keeps the spec's "no commands, little busywork".

## 5. Totem screen (07 to 11, CAMP skin, 400x226)

A tribe's Totem opens on the camp itself now: see [tribe-screens.md](tribe-screens.md). What follows is the first design; founding and a
town's pages still look like it.

There are five tabs: Tribe, Roles, Huts, Members and **Stores**. There is no Close button, because Esc closes it as it does vanilla container screens. One primary button per screen.

- **Tribe:**
  - Left column: the Totem portrait, "Founded day N" and the trait card.
  - Middle: members, food and claim bars, the 3-day food trend line, and the current order with a hint.
  - Right: "Next: a town" checklist and the Totem marks. Rename sits bottom right.
- **Roles:** a row per role with its icon, who can take it, what it does, the current count, and minus, target and plus. Locked rows are dimmed with a lock and the unlock hint. The footer shows placed and free members.
- **Huts:** three cards, each with the template thumbnail, built count against the limit, effects, materials as have/need (green or red), food cost and Plan. A Built card is disabled. A strip below shows the hut being built: blocks done of total, builders, time left and Cancel.
- **Members:** a list of portrait rows with name, role icon, a Kin, Companion or You chip and a health bar. The detail card shows the portrait on a floor disc, species, role, health, where they came from, and Send to herd for companions. The footer shows the hatch cost (food and DNA), population, and **Hatch kin** (primary).
- **Stores (Spec change):** the spec put the 27-slot material inventory under the tabs, but it does not fit at 427x240, so it gets its own tab with the player inventory under it. The side notes show what the next hut still needs and remind that food goes on the Totem, not in the Stores.

## 6. HUD (12)

- **Roster:** the pack roster stays as it is. Under it is a new **TRIBE n/cap** header with the order glyph, food and the order name (red during Defend). Below that is a horizontal strip of up to 6 nearest members as 24 px medallions, with a role icon badge, a thin health line, and the downed medallion with its countdown. This is one widget shared with the pack, as the spec asks.
- **Raid banner:** at the top centre, in the rapport banner's place: "RAID IN 0:42", the raiding species and direction, and a draining gauge.
- **Goals tracker:** switches to TRIBE GOALS (hatch kin, the hut being built, defend a raid).
- **Action bar:** shows the order change with its glyph.

## 7. New UI sprites (pixel maps in `src/icons.py`)

- 9x9 role icons: `role_gatherer`, `role_builder`, `role_hunter`, `role_guard`, `role_caller`, `role_idle`, plus `icon_food`.
- 16x16 glyphs: `order_work`, `order_rally`, `order_defend`.

All of them follow the kit rules: a 1 px #0B1316 outline and light from the top left. Add them to `tools/art/make_ui.py`. Do not edit the PNGs by hand.

## Files

| File | Shows |
| --- | --- |
| 01-founding-storyboard.png | The four beats from Ready to First kin |
| 01b-founding-screen.png | The Found a tribe confirm screen |
| 02-totem.png | Totem states: uncarved, founded, 4 marks, raid or other tribe |
| 03-huts.png | Den, Larder and Watch Post with block counts |
| 04-members.png | Chief, five roles, two companions |
| 05-village-concept.png | A founded village with name plates and the claim edge |
| 06-hut-stake-preview.png | Ghost placement: green clear ground, red player wall |
| 07 to 11 | Totem screen tabs |
| 12-hud-tribe-and-raid.png | HUD with the pack, tribe strip, raid banner and tribe goals |
| src/ | Offline renderer (`make_art.py`, `make_screens.py`); run with `python3 make_screens.py` |

---

# Update, 16 Dec: real assets and the rewritten spec

The Tribe spec has since been rewritten: the goal is now **three rival tribes**, each won by Raid, Trade or the
chief's Trials; the **Trader** replaces the Caller; and skills come from each member's body. This update follows it.
The real art is now in the repo (PR on top of `claude/tribe-totem`), made by `tools/art/make_tribe.py`. Previews
rendered from the real files are in `real/`.

## Asset names (all real files now)

| Kind | Names |
| --- | --- |
| Totem block models | `primordia:block/totem_lower`, `totem_lower_carved`, `totem_upper`, `totem_upper_carved` (the names the code uses), plus `totem_lower_carved_marks_1` to `_4` and `totem_upper_carved_raid` for the coming `marks` and `raid` states |
| Totem textures | `block/totem_side`, `totem_top`, `totem_foot`, `totem_bark`, `totem_band`, `totem_face`, `totem_paint`, `totem_eyes`, `totem_eyes_raid`, `totem_feathers`, `totem_feathers_painted`, `totem_tusk`, `totem_marks_1..4` |
| Totem tint | tintindex 0 = tribe paint, 1 = eye glow (full-bright faces). `PrimordiaClient.totemColours` registers a teal default; swap in the tribe's colours there |
| Totem item | `item/totem` (flat icon, like a door) |
| Tools (items) | `tribe_basket`, `tribe_mallet` (handheld), `tribe_spear` (handheld), `tribe_shield`, `tribe_pack` (Trader), `tribe_fishing_spear` (handheld), `tribe_healer_staff` (handheld) |
| Food and gifts | `berry_cake` (plant ration), `smoked_meat` (meat ration), `gift_bundle` |
| Member trappings | item models `tribe_collar` (companions; texture `item/tribe_beads`) and `chief_mantle` (tint 0 on painted feathers) for a render layer at the neck |
| Rival tribes | `block/rival_totem`, `block/rival_totem_top`, `item/rival_totem`; GUI `gui/sprites/tribe/`: `rival_friendly`, `rival_wary`, `rival_hostile`, `route_raid`, `route_trade`, `route_trials`, `trial_food`, `trial_alpha`, `trial_bluff`, `rival_won` (16x16) |
| Tribe UI | `gui/sprites/tidepool/`: `icon_role_gatherer`, `icon_role_builder`, `icon_role_hunter`, `icon_role_guard`, `icon_role_trader`, `icon_role_idle`, `icon_food` (9x9, `Tidepool.icon("role_trader")`), `order_work`, `order_rally`, `order_defend` (16x16 glyphs) |
| Hut blueprints | `data/primordia/blueprints/den.json`, `larder.json`, `watch_post.json` (the existing blueprint format, so Building Plans and the builders can use them now) |

The Caller is gone from the art (no horn, no caller icon). Roles are Gatherer, Builder, Hunter, Guard, Trader.

## Tools from huts (Spore's tool huts, made Minecraft)

In Spore each tool hut gave the tribe a new tool. Here each hut **stocks real items** that members use visibly and
the chief can take and use too, so huts mean more than a number:

| Hut | Stocks | What the tool does |
| --- | --- | --- |
| Den | Builder's mallet, healer's staff | Mallet: builders place blocks 25% faster. Staff: use on a downed or hurt member to heal 4 hearts (Spore's healing hut); members with it revive others |
| Larder | Gatherer's basket, trader's pack, fishing spear | Basket: gatherers carry twice as much. Pack: needed for a trade route. Fishing spear: use at water for fish; gatherers fish when farms are bare |
| Watch Post | Hunter's spear, guard's shield | Spear: hunters +25% damage, a thrown-like reach for the chief. Shield: guards take less damage |

Each hut holds 2 of each of its tools in a small hut chest; members pick one up when they take the role (as in
Spore, where members walked to the hut for their tool) and the HUD role badge shows it. Lost tools are remade from
the material store (1 log, 1 bone).

## Rival tribes (look)

- Rival members reuse the creature renderer with their own generated body (as the rival build thread does), plus a
  **red-ochre face stripe** on the rival's own band colour and the matching tool for their role, so a rival is never
  mistaken for kin.
- Rival camp: a `rival_totem` (pale bone-painted post with a red scowl, different from your carved wood one), a Den
  from `den.json` and a food store (barrels). Its eyes stay amber; they turn red when the rival is hostile.
- The rival chief wears the `chief_mantle` in the rival's colours.
- Stance shows on the rival screen and name plates with `rival_friendly / rival_wary / rival_hostile`; the chosen
  route with `route_*`; today's trial with `trial_*`; a won rival with `rival_won`.

## Food, gifts and trade goods

- **Rations:** gatherers turn harvests into `berry_cake`, hunters into `smoked_meat` at the Larder. They are what
  Traders carry and what the chief brings as gifts; a ration is worth more food points than the raw food (+25%), which
  makes the Larder worth building early.
- **Gift bundle:** craft a ration and a feather in a leaf (shapeless). Giving one to a rival raises the relation a
  little on every route, fading over a few days, as in Spore.
- Trial "bring its favourite food" asks for one of the two rations or a vanilla food, shown with `trial_food`.

## Tamed animals at the camp

Spore's tribes kept pets. Primordia already has the pack: companions are the tribe's tamed animals. Add only:
- the `tribe_collar` on every companion,
- a Den sleeps companions too, and companions on Hunter or Guard carry no tool but keep their natural weapons,
- vanilla farm animals penned in the claim count toward the hunters' breeding floor (already in the spec).
