# Adventures (Spore parity F3)

Small written missions on foot, as Spore's captains go on. Rules are in `core/voyage/adventure`, the game side in
`neoforge/voyage/Adventures` and `AdventureWays`, the ruins in `core/voyage/adventure/SitePieces`, put up by `neoforge/worldgen/SiteBuilder`.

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
| `reach` | Get into the site's heart, or go aboard | |
| `defend` | Stay within 16 blocks for the time asked. A wave comes every 20 seconds; a foe nobody fights gnaws at the thing | It is gnawed through |
| `escort` | Somebody follows whoever of the party is nearest, to the green light | They die (a player can't hurt them) |
| `defeat` | Beat a named beast, one of the planet's own hunters as an alpha. Stunned or won over counts too | |
| `carry` | Take a thing up by walking to it and bring it to the green light. Its carrier is slowed unless strong, and hits weakly with fewer than three arms | It breaks: it takes every blow its carrier takes |

What comes grows with the planet's ring, never with how many players there are, and there are at most 8 at once. A carrier
who dies or leaves puts the thing back where it was. With nobody of the party there for a minute the creatures go, and
come again when somebody returns.

**Aboard a ship** (`"site": "derelict"`): a Hauler that came down lies at the site. Use it to go in ("Three ways in"). Its rooms
are a boarding's plot, with a boarding's rules (`Boarding.enterWreck`): players never hurt each other, a player who falls wakes
outside at half health and can go back once. The rooms are cleared when it ends,
and given back to other boardings ten seconds after the last player leaves them. The ship can't be claimed, stripped or flown.

A foe or beast somebody wins over, or knocks out, is theirs to keep trying for: it isn't taken away with the rest.

## Three ways in

A site is a closed room, the heart, where the goal's thing is, and three arms that lead to it (`SitePlan`). The front arm is always guarded.
The other two are two different ways out of six. Each way has three pieces, so there are 21, and the heart is dressed as the ruin the file names.

| Way | Easy for | Anyone else |
| --- | --- | --- |
| `flooded` | Swim, gills | Holds their breath |
| `gap` | Glide, or a jump of 0.6 | Ledges with gaps, and a ladder up from the fall |
| `crawl` | Dig, or a height of 1 block or less | Digs out the loose earth over the hole |
| `dark` | Night eyes, echo, glow | Sees hardly anything (Darkness) |
| `foul` | Heat, cold or bad air: a body that keeps it off | Half a heart every two seconds |
| `door` | Strength 9 (attack + a quarter of health + size) | Crouches against it to push, about half a minute. More pushers add up, creatures too |
| `guarded` | Everybody: fight the guard, stun it, win it over, or slip past | |

- **Opening one.** A shut way opens for good as a plain corridor: by pushing (a door), by crouching two seconds at its inner end, or when a
  pack member, kin or hero whose body it suits stands by its mouth with you for five seconds.
- **The guard** is one of the planet's hunters. It notices by sight: 16 blocks, 6 of who keeps low, 2.5 of who has faded. It goes back
  after 18. Killed, stunned or won over, the front stays open.
- **From outside** each way shows: water channels and a trough, a broken roof, earth heaped on it, lamps gone out, vents, pylons. Near by,
  particles at its mouth, and a chat line that names the three and marks those that suit your body.
- **The stone** is broken at a fifth of the speed within 24 blocks, so going round beats going through.
- **Aboard a ship** the three are the Bay door (guarded), a jammed hatch and a torn seam: what counts is the side you use it from.

## Three paths

Every goal can be met by what a body is to others, by wit, or by force (`AdventurePath`). All pay the same, and each player's count is in the
Journal's records, with the ways they have gone through.

| Goal | Green | Blue | Red |
| --- | --- | --- | --- |
| `defeat` | Win it over | Stun it | Kill it |
| `defend` | Roar each foe away: one roar if it is no bigger than you, up to three | Crouch to lift the thing and put it in one of two hollows. Each hides it from one wave only. Not aboard | Fight the waves |
| `escort` | A body of 1.5 blocks, or a strong one, crouches by them to take them on its back | Lead them without a fight | Beat what comes |
| `carry` | Get out with no foe ever seeing you | Use a party member or your own creature with it in hand | Fight your way out |

## What it pays

Every player of the party within 160 blocks, or aboard, is paid: DNA in full the first time, a third after that, and none twice
in a day. The first time also gives a piece of captain's gear where the file names one: the tier after the player's own, up to
tier II. The first time through each kind of way pays 20 DNA. Each finished adventure that pays is also a step to a part the planet's hunter wears, one of the planet's own
family before others; two steps teach it. Each different adventure counts toward the **Adventurer** badge (1, 4, 10).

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

The way of an `escort` or `carry` outside a ship is at least 29 blocks, so it ends outside the walls.

Save: world data `primordia_adventures` (format `adventures` v1): what is on with its layout (`Ways`) and which ways are open, the ground to put back, who has
finished what, and what each player has learnt. An adventure from before there were ways keeps its open ruin until it ends.

Pictures without the game: `AdventureSitePreview <folder>` (test sources) draws every ruin from outside and every piece cut open.
A planet that is dropped takes its adventures and their saved ground with it.

Not yet: the peoples of a planet asking for adventures themselves. It waits for the city asks, so that both follow one rule.
