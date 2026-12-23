# Adventures (Spore parity F3)

Small written missions on foot, as Spore's captains go on. Rules are in `core/voyage/adventure`, the game side in
`neoforge/voyage/Adventures`, the ruins in `neoforge/worldgen/SiteBuilder`.

## Where they come from

- **An empire** asks for one under Missions, as one of its three jobs (`EmpireJob.Kind.ADVENTURE`), on a planet of a star
  the town knows. It pays money and standing when it is handed in there.
- **A relic site**: taking the relic of a ruin starts one close by, at one ruin in two. It pays no money.

## Playing one

It begins when one of the party lands on the planet. A party is a town, or a player with none. It has **a site of its own**:
a ruin put up from the planet's own blocks 90 to 170 blocks or more from the landing, on dry, level ground. A site is never within 48
blocks of claimed land or of the ground an Outpost works, 64 of a planet people's camp or city, or 200 of another party's site, so two towns with the
same adventure play apart. When it ends and nobody is within 40 blocks, the ruin is taken away and the ground is as it was,
but for what a player has put there since. None of it counts as a change to the planet (`PlanetChanges.byItself`).
Until then its blocks drop nothing when broken, and blasts leave them standing. A sanctuary planet has no adventures.

| Goal | What to do | Lost when |
| --- | --- | --- |
| `reach` | Get to the site, or go aboard | |
| `defend` | Stay within 16 blocks for the time asked. A wave comes every 20 seconds; a foe nobody fights gnaws at the thing | It is gnawed through |
| `escort` | Somebody follows whoever of the party is nearest, to the green light | They die (a player can't hurt them) |
| `defeat` | Beat a named beast, one of the planet's own hunters as an alpha. Knocked out by a stunning part counts too | |
| `carry` | Take a thing up by walking to it and bring it to the green light. Its carrier is slowed | It breaks: it takes every blow its carrier takes |

What comes grows with the planet's ring, never with how many players there are, and there are at most 8 at once. A carrier
who dies or leaves puts the thing back where it was. With nobody of the party there for a minute the creatures go, and
come again when somebody returns.

**Aboard a ship** (`"site": "derelict"`): a Hauler that came down lies at the site. Use it to go in by its Bay door. Its rooms
are a boarding's plot, with a boarding's rules (`Boarding.enterWreck`): players never hurt each other, a player who falls wakes
outside at half health and can go back once. The rooms are cleared when it ends,
and given back to other boardings ten seconds after the last player leaves them. The ship can't be claimed, stripped or flown.

A foe or beast somebody wins over, or knocks out, is theirs to keep trying for: it isn't taken away with the rest.

## What it pays

Every player of the party within 160 blocks, or aboard, is paid: DNA in full the first time, a third after that, and none twice
in a day. The first time also gives a piece of captain's gear where the file names one: the tier after the player's own, up to
tier II. Each different adventure counts toward the **Adventurer** badge (1, 4, 10).

A party has the days its file says, counting only days one of them played. A lost adventure from an empire can be
tried again the next day.

## A file

`data/<ns>/adventures/<name>.json`, read by `Adventure.read`; a file with a mistake is refused with the reason.

```json
{
  "name": "The Glass Heart",
  "text": "What the party is told as it starts.",
  "site": "hall",
  "relic": true,
  "days": 3, "dna": 80, "pay": 1300, "standing": 6,
  "gear": "glider",
  "goals": [
    {"act": "reach"},
    {"act": "carry", "who": "the glass heart", "distance": 80, "strength": 4, "foes": 2}
  ]
}
```

`site` is `stones`, `hall`, `wreck`, `bones`, `tower`, `idol` or `derelict`. The first goal is always `reach`, and there are two to
five. A derelict has no `escort` or `defeat`: its rooms are too small. A name in `who` is at most 24 letters for a creature.

Save: world data `primordia_adventures` (format `adventures` v1): what is on, the ground to put back, and who has finished what.
A planet that is dropped takes its adventures and their saved ground with it.
