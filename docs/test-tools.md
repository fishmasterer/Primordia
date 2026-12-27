# Test tools

For playtesting. Everything here needs operator rights: cheats on in single player, or `/op` on a server. Without them
the key does nothing and the commands don't exist.

**Press U** (change it under Controls, "Test menu") or type `/primordia test`. Every button is a command, shown at the
bottom of the menu as you point at it. Tab or a click changes the page. The box at the bottom right (or Ctrl+F) finds a
button on any page by its name or what it does.

## A quick start

1. Make a new world with cheats on, in Creative or Survival.
2. Press U. The first page, Try it, lists the newest systems. Pick one and press Set it up.
3. Do its steps. They stay at the top right while you play, each with what should happen.
4. Press U again for that system's shortcuts, or to set up the next one. From scratch starts you over first.
5. For an older stage, use the Set up page. Show has the numbers of bosses, companions and Nests.

[test-checklist.md](test-checklist.md) has every system's steps by release, to tick off.

## The menu

| Page | What it does |
|---|---|
| Try it | A list of systems. Each has a one-tap setup, what to try, what should happen, and its own shortcuts |
| Set up | Jump to the Tide Pool, Creature, Nest, Tribe, Town or Space stage, set up to play. "Start over at a stage" forgets your progress first. Evolution level 1 to 5. A Nest at level 1 to 5 with food, beds and creatures, and its food |
| Town | Go to your Hall, the nearest city or your War Banner. Town size, full stores, newcomers arriving, how cities see you |
| Give | DNA, parts, companions, town goods, ship fuel and drives, spice, Voyage ranks and badges, any item |
| Fight | God mode, heal, clean up. Every boss, every raid, Corsairs, war with any empire, an empire's ship at your side |
| Travel | Every story planet, generated planets and stars near you, space events |
| Time | Nightfall, next dawn, 5 or 20 days, weather, the climate of the planet you are on |
| Show | The overlay: the steps of the system you try, bosses, companions, Nest needs, world. Inspect, and the bug report file |
| Reset | Clean up between tests, or start over as a new player |

## The commands

All start with `/primordia test`.

| Command | What it does |
|---|---|
| (nothing) | Open the menu |
| `try <system> [fresh]` | Set a system up and show its steps. `fresh` starts you over first |
| `go <hall, city, sister, market, banner or valley>` | Go to your Town Hall, the nearest rival city (built whole if it isn't yet), another city under its ruler, another city that trades with you, your War Banner, or the ledge this world began on, before dawn |
| `town size <village, town, city or great_city>` | Bring your town, or a new one, to a size: level, buildings and citizens |
| `town stock` | Fill your town's stores and its fund |
| `hero <make, skill 50, skill 100, down or heal>` | Bring a hero to your side, set every skill of your first hero, hurt them for a day, or make your hurt companions well ([heroes.md](heroes.md)) |
| `town arrive` | Those the next dawn would bring come now |
| `town atlas` | Open your map of cities |
| `town war_map` | Open the war map |
| `town camp` | Finish everything at your siege camp |
| `stage <stage> [fresh]` | `tide_pool`, `creature`, `nest`, `tribe`, `civilization` or `space`, set up to play. `fresh` starts you over first |
| `nest <1-5>` | Your nearest Nest, or a new one, at that level with food, beds and creatures |
| `food <0-200>` | Your nearest Nest's food |
| `level <1-5>` | Raise your evolution level |
| `rank <1-10>` | Raise your Voyage rank |
| `badge <badge or all> [tier]` | Earn a badge, tier 1 to 3 |
| `born <land, water or underground>` | Your species is born to that element ([elements.md](elements.md)) |
| `clocks <full or empty>` | You and your pack have all your breath and wet, or none left |
| `boss <boss>` | `alpha`, `giant`, or an apex by where it lives |
| `raid <nest, tribe, prowlers or town>` | That raid comes now |
| `dealing <tribute, embargo or enemy>` | Sets rival cities near your town up so that you can demand tribute, ask for an embargo or name an enemy, and says which chief to visit |
| `war <empire>` | War with an empire, and its war party now |
| `land <planet> <star>` | Land on a generated planet: its number, then the star's name or number |
| `star <star>` | Take the ship you pilot to a star |
| `climate <0-3>` | Bring the planet you are on to a level |
| `night`, `dawn` | Move time on. Meals, pay and jobs all happen |
| `god` | Nothing hurts you or the ship you ride, and you don't get hungry. Again to stop. It ends when you log out |
| `heal` | Heal, feed and revive you and your companions nearby |
| `show <guide, boss, pack, nest, world or off>` | Turn a part of the overlay on or off |
| `clear` | Remove what these tools spawned near loaded land, and call off every raid, war party and your siege |
| `reset` | Start over as a new player. Your progress, companions nearby, Nests, tribe, town and ship go. Items and other buildings stay |

Older commands the menu also uses: `/primordia help` lists them (DNA, parts, stock, finish, days, inspect, report), and
`/primordia space help` lists the space ones. `/primordia money give <n>` adds credits to your purse.

## Good to know

- A setup adds what your town is missing and keeps what it has. It digs and fills
  free plots that are too uneven to build on, never one with something built on it. If there is still no room, it says what is short.
- A setup with a rival city builds the whole city at once. The game stands still for some seconds the first time.
- Ranks, badges and evolution level only go up. Start over to lower them.
- `clear` calls off raids for everyone on the server. `reset` only touches your own things.
- `reset` keeps creatures stored away, and any Nest on a planet that is closed.
- The first landing on a generated planet takes a few seconds, and only so many planets can be open at once.
- Peaceful difficulty stops bosses and raids from fighting.
- The overlay shows who a boss is after, who is fighting it, the damage each has done and each one's threat.

## Adding to it

`./gradlew runClient -Pshots=try` takes a picture of every page and sets every system up in turn on natural land; the log has
what each setup answered. `-Pshots=market` does the same for City prices alone and films the Market screen, also at the smallest size.

A new system is one entry in `core/debug/TestGuides` (its steps and what should happen) and one setup in
`civ/CivTests`. Then run `./gradlew testChecklist` to write `docs/test-checklist.md`; the build fails if you forget.

A command goes in `debug/TestTools`, with a line in its `HELP` and in this file. A button is one line in
`debug/TestMenu`; the client draws whatever the server sends. A new number on the overlay is one line in
`debug/TestOverlay`. Everything these tools spawn carries the `primordia_test` tag, so `clear` can find it.
