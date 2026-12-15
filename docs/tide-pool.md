# Tide Pool stage

The optional first stage. A player who picks **Begin in the sea** at a crafted Nest hatches as a **Spawnling**, a
swimmer about 0.18 blocks long, in the water by that Nest. They eat Drift Food, grow through five steps, evolve in
the Swim Editor, and at full size crawl onto land as their first creature body. **Begin on land** skips it.

## Rules (in `dev.primordia.core.tidepool` and `dev.primordia.core.stage.StageRules`)

| Rule | Value |
| --- | --- |
| Growth | 5 steps, 40 / 60 / 90 / 130 / 180 growth (500 in all) |
| Size | 0.18, 0.24, 0.30, 0.36, 0.43, 0.50 blocks tall; full size is the smallest land body |
| Food | Plant morsel: 3 growth, 1 DNA. Meat morsel: 5 growth, 2 DNA |
| DNA | 20 / 25 / 30 / 35 / 40 per step, 60 for crawling out. A run pays about 400, like 45 minutes on land |
| Diet | 65% or more meat: carnivore. 35% or less: herbivore. Otherwise omnivore |
| Swim parts | Step 0: tail fin, basic mouth, basic eyes. 1: side fins, filter mouth. 2: fangs, stalk eyes. 3: back spikes, dorsal fin. 4: compound eyes, quills |
| Drying out | 10 seconds out of water, then 1 damage a second |
| Sea start | Needs 24 water blocks within 12 blocks of the Nest |

## Crawling out

Side fins become paddle legs; a body without side fins grows a pair of stout legs. The mouth follows what the
Spawnling ate: a swim mouth of that diet is kept, otherwise it becomes the grazer, fangs or basic mouth. Everything
else carries over. The land body becomes the species' founder body, and the stage moves to creature.

## Sharing the world with other stages

- `StageRules.allows(stage, feature)` is the one place that says which systems a stage has. Spawnlings get the
  Swim Editor, Drift Food and revive only: no raids, migrations, ability keys, social stance, pack, land editor,
  gear bonuses, creature goals or land DNA.
- `StageRules.canHurt`: Spawnlings and land players (and what they own) never damage each other.
- A species record never moves back a stage, and a late-joining Spawnling never replaces a shared species' body.
