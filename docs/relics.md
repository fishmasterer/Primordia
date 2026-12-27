# Relics (Spore parity C2)

Rare things left on the planets, each one of a **set** of five, each with a few words of the galaxy's past. Rules are in
`core/voyage/Relics`, the game side in `neoforge/voyage/RelicHunt`. Names are placeholders.

## Where they lie

Placement follows from the world's seed and the planet's id (`Relics.on`), so the same world always has the same relics.
Each spot gives a **team** (a town, or a player with none) its relic once: teammates share it, and another team finds
its own, so nobody races. A player never gets a spot's relic twice, whichever team they are in: joining a town, leaving
it or founding another doesn't make a spot fresh, and a set pays a player once. In a town you see the town's relics
together with those you found before you joined.

| Where | How it is found |
| --- | --- |
| A generated planet's site (ruin, wreck, vault and so on) | 40 in 100 sites hold one. Reaching the site gives it |
| A story planet's Waymark | Each has one. Taking the mark gives it |
| Buried, on 1 in 3 generated planets with life | The Survey Lens points to it (crouch, or once there is nothing else to point to). Standing within 4 blocks and using the lens brings it up |
| Buried, on every generated planet without life | One, and a second on half of them, found the same way |

Derelicts and asteroid belts can be added as more `Where` kinds later. Taking the relic of a site sometimes starts an
adventure close by (`docs/adventures.md`).

## Sets and what they give

Ten sets of five: Star Maps, Fossils of Dead Empires, Gloam Machine Parts, Old Seeds, First Tools, Song Stones, Drift
Glass, Bone Flutes, Kiln Ash and Lost Ships. A finished set pays once: 150 DNA, a tier of the **Collector** badge, and
one thing nothing else gives:

- Gloam Machine Parts: a licence for every Gloam module, which nobody sells.
- Lost Ships: a licence for every Tessellate module, without the alliance it otherwise takes.
- The other eight: a line of the Forgeheart's speech at the Kiln (`primordia.kiln.voice.relic.<set>`).

Ship paint is already any colour and structure pieces are not unlocks, so the brief's paint and structure rewards became
speech lines. The relic item records which relic it is; its name and its words are in the lang file
(`primordia.relic.<set>.<n>` and `.text`).

## What to do with one

- **Keep it**, or **show it** in a Relic Case (glass panes, a gold ingot and polished blackstone): use the case with a
  relic to put it in, empty-handed to take it out. It works in a town or a ship's room.
- **Give it** to an empire as a rare gift: hold it and press Give relic on the hail screen's trade board. Scholars value
  it most (12 standing), Minstrels and Envoys 8, the Warlike 3, others 6. Empires that hear of rare gifts hear of it.
- **Sell it** at a Trade Post: 2,000 credits, 3,000 to a Scholar empire.

The Journal's **Relics**, under **Space** (from your first relic) lists the sets, each relic found with where and what it tells,
and what the whole set gives. Everything is saved in `primordia_voyage` (v10, `Relics`).
