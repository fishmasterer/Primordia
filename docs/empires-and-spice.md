# Empires and spice

Voyage's trade and diplomacy. The plan and what comes next (envoy favours, stocking planets with life, relics) is
in the project's `research/voyage.md`, "Empires and spice". Every name here is a placeholder: empires are data
(`data/primordia/empires/*.json`, their people `data/primordia/empire/*.json`) and spice names are in the lang file.

## Spice

| Spice | Grows on | Ring | Base, emeralds a lot |
| --- | --- | --- | --- |
| Moonsalt | Hush | 1 | 4 |
| Brinepearl | Selke | 1 | 4 |
| Emberpepper | Scald | 2 | 6 |
| Frostclove | Brumal | 2 | 6 |
| Glowmace | Verdance | 3 | 8 |
| Skyanise | Loft | 3 | 8 |
| Dustroot | Fallow, once its land is Living | 3 | 14 |

- A lot is 4 items. A colony gathers 2 a dawn (more on better land), and more with a Works by a spice vent, into a
  store of 16 (see `docs/colonies.md`). Use the Outpost block to collect it or to set its route to a post.
- Every made planet grows one of the seven spices, rolled from the world seed and its address; dearer ones on fewer.
- A Trade Post also sells 4 lots a day of its own planet's spice.
- A post pays `base x demand x drift x glut` (`SpiceRules`): half on the planet where it grows, a quarter more for
  each ring between, half as much again if its empire craves it, a daily drift of a quarter either way, a tenth
  less for each lot sold there lately (floor 40%, clearing by a third each dawn), a quarter more for an ally.
- The first sale of each spice pays 40 DNA. Later sales pay emeralds only.

## Empires

| Empire | Trait | Posts at the start | Craves |
| --- | --- | --- | --- |
| the Vashti Exchange | Trader: starts at +10 | Hush, Loft | Frostclove |
| the Korrund Ascendancy | Warlike: starts at -10, declares war on you at -35 | Scald, Brumal | Skyanise |
| the Lumen Choir | Devout: gifts count half as much again, -10 when you declare a war | Selke | Glowmace |
| the Tessellate | Builder: gifts count a quarter less | Verdance | Emberpepper |
| the Gloam | At war with everyone from the start, at -100 | none: they hold the Kiln | nothing |

- Use a Trade Post or its envoy. Standing is the same meter and stances towns use (`RelationLedger`, side kind
  `empire`): alliance at 70, peace at -9, one stance change a day.
- **War:** its posts turn you away, and a war party (3 plus the planet's ring) meets you once a day where it has a
  post. Near your outpost the party is a strike: if it holds the Outpost block for 20 seconds it takes at
  most a quarter of the spice in the store and nothing else. Three beaten parties and the empire asks for peace with 16 spice.
- **Alliance:** 16 spice as a gift, a quarter more at its posts, and its enemies cool toward you by 15.
- **Each dawn** (`EmpirePolitics`) the empires' own meters drift by trait and chance; they ally at 70, go to war at
  -60 (-35 if one is Warlike), make peace after 6 days, and the winner takes one of the loser's posts (never its
  last). The galaxy map's Empires button lists stances, posts and the news.

## The Gloam

- Their cordon of 5 forms at the Kiln's hearth when a town at war with them comes near. While one guard stands the
  hearth can't be used. Beaten, it stays down until the next dawn; the first time pays 150 DNA.
- Their war party also meets a pilot landing on a ring 3 planet, once a day.
- They never come onto Living land, and never once the Kiln is rekindled.
- They alone take gifts from an enemy, at half worth. Peace at -9 lifts the cordon. Allying with them costs 40 with
  every other empire and ends those alliances.

## Debug commands (operators)

| Command | Does |
| --- | --- |
| `/primordia space empire list` | Every empire, its posts and how your town stands with it |
| `/primordia space empire meter <empire> <n>` | Set your town's meter with an empire |
| `/primordia space empire stance <empire> <neutral\|allied\|war>` | Set your town's stance |
| `/primordia space empire dawn [n]` | Run n dawns of empire politics now |
| `/primordia space empire party <empire>` | That empire's war party attacks you now (it fights only while at war) |
| `/primordia space empire cordon` | The Gloam's cordon forms round you |
| `/primordia space empire post` | Build this planet's Trade Post beside you |
| `/primordia space spice give <spice> [n]` | Give yourself spice |
| `/primordia space spice prices` | What every post pays your town today |
