# A galaxy of Spore's size

Steps 1 to 4 are built (December 2026). Target: 42,010 stars, the count a data-mining project found in Spore's own files
([starmap](https://github.com/TheOnlyZac/starmap/blob/main/README.md)); no figure from Maxis was found. It was 300, at most 1,000.

## How No Man's Sky does it, and what we take

| No Man's Sky | Here |
|---|---|
| Everything comes from a seed and an address; nothing is stored until touched | Stars, planets and life already do. The Reach adds stars without moving any |
| Ground is made near players only | Already so: a planet's level opens at a landing, closes 30 s after it empties, and only changed chunks stay |
| Only players' changes are saved | Already so, with no cap on edits. Addresses, recipes of landed planets, marked chunks |
| Distant life isn't simulated (not confirmed by a source) | Only empires near players take turns. Far ones must stop costing anything at all |
| Coarse ground far away | Doesn't fit block chunks. Our lever is the server's view distance |

## What broke past 1,000 stars

Before step 1, measured on a copy of the core code, on the cloud container:

| | 300 | 3,000 | 100,000 |
|---|---|---|---|
| Placing stars, with a lookup grid | 5 ms | 53 ms | 533 ms, 22 MB |
| `Charting.known`, once for every map open and hop | 9 ms | 119 ms | 132,000 ms |
| `StarReach`, first use | 8 ms | 46 ms | not run: it checks every pair |
| Sky message in the Deep | 2 KB | 24 KB | 800 KB |

- Star names ran out at 3,500 and empire names at 288, and both loops then never ended.
- A star's place depends on the galaxy's size, so a world can't simply be given a bigger size: every charted star would move.
- `Star.turn`, which planets are dealt by, counts over the whole galaxy, so adding stars changes unvisited planets.

## Design

**The old galaxy is the core of the new one.** Stars 0 to n-1 (n is the size the world was saved with) come from the same
generator as before. The new stars, the **Reach** (`core/galaxy/Reach`), lie round it and take the addresses from n on.
So old worlds can grow too, and the way to the centre, and with it the story's pace, stays as it is.

**What is worked out again at every start uses the core alone**: the first empires, the Gloam's border
(`Galaxy.radius()` is the core's; `extent()` is the whole galaxy's) and the hidden home. Otherwise they would move when a
world grows, since they aren't saved. `GalaxyTests.reachKeepsTheCore` holds this.

**The Reach is made in shells.** The plane is cut into 64-unit sectors, taken by distance from the centre; 64 sectors one
after another are a shell of about 600 stars. A shell depends on the world's seed, its number and the stars before it, never
on how many shells there are, so a bigger galaxy later adds shells at the end and moves nothing. The arms go on from the
core's, opening wider. Black holes pair within a shell. `turn` and `living` count on in address order.

**All stars are made at start**: about a third of a second for Spore's number.

**Lookups by place.** `Galaxy.near(star, far)` looks in a grid that never changes, so chunk threads may use it too.
Whatever wants the stars round a place uses it and never `stars()`. A sky in the Deep shows the nearest 1,000.

**The Deep.** Addresses up to 999 keep the cells they had. From 1,000 on there is a second block of cells beside the
first, 192 to a row. No parked ship's system moves, and the furthest star is about 2.1 million blocks out along either axis (4.3 at 100,000).

**Saves.** `primordia_galaxy` v2 has `Reach`, the number of shells. Missing means none. The config `galaxyReach` (how many
stars in all, 42,010 unless a server says otherwise) is read when a world starts and can only add to it, so charted stars never disappear.

**Empires (step 2).** The Reach's are worked out from the seed shell by shell, never saved, with ids from where they are.
That way nothing depends on who flew where first, and nothing has to be made again while people play. There is one for every
twelve stars of a shell, as in the core: about 3,500 in all, made in under a tenth of a second. An empire's id is its home star's address
(`primordia:realm_r1234`), and it begins only with stars of its own shell, so more shells later change
none of them and take no star from anyone. Nothing about where they are depends on the core's empires, which data packs may change.

- **Saved:** only what changed. `primordia_realms` v8 leaves out of `Land` each star of the Reach still held by whoever began with it,
  and `Freed` lists those nobody holds any more.
- **Dawn:** wars are looked for among the core's empires, those awake (near a player or a colony) and whoever those have met.
  The rest of the Reach costs nothing and changes nothing until somebody comes near.
- **Towns** have dealings with an empire of the Reach only once they meet.

**The map (step 3).** It still shows only what a team knows, but over the spiral of the whole galaxy. Its Galaxy button shows
the core and every star known; the wheel goes on out to the rim.

- **Sent as bytes** (`StarChart`): about 25 for a star that is only seen, 60 for one charted. As tags, about 3,500 known stars
  would have passed what the game reads in one tag, and the client would have been thrown out.
- **Routes** look at the stars in reach of each stop, in order of cost, and find the same route as before. Among all 42,010 known: about 30 ms.
- **Drawing:** borders are culled, and left out where they would be too small to see. Past 2,000 known stars, a far uncharted one is one glow.
- **How far it is:** the rim is about 25 of the best drive's hops from home, a route has 12 at most, and going home is free from anywhere.

**Open planets (step 4).** The limit is chunks and the one server thread, not the number of stars: 0.4 MB for an empty
planet, about 100 MB with a player at view distance 10. Sixteen in use took 14.5 ms of a tick's 50, before wildlife, and
1.6 GB ([measured](runtime-planets.md#measured)). So memory gives out first: a server left at the usual six opens up to 16 when it has the memory
(`PlanetRoom`). Planets keep the server's own view distance: a smaller one saves a third of the memory, but players would see less far.

## Order

1. **Built:** the stars, the lookups, the Deep's second block, the save field.
2. **Built:** empires in the Reach, and no more loops over every pair of them. The arrays as long as the galaxy in `EmpireMind`
   stay: one empire decides at a time, for about 420 KB each.
3. **Built:** the map, and the big galaxy on by default, for old worlds too.
4. **Built:** recipes looked up by id, and up to 16 planets open where there is memory. No view distance of their own.
5. One real-client check before the release.
