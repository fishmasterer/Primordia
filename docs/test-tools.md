# Test tools

For playtesting. Everything here needs operator rights: cheats on in single player, or `/op` on a server. Without them
the key does nothing and the commands don't exist.

**Press U** (change it under Controls, "Test menu") or type `/primordia test`.

## How to test something

1. Make a new world with cheats on, in Creative or Survival.
2. Press U. The list on the left has everything there is to test, in groups from your first creature to Space. Click a group to open it
   and pick a test.
3. Press **Start this test**. It gives you all it needs and takes you there. If you have no tribe, town or ship yet, you get one.
4. Do what the card at the top right says. The blue words are what should happen.
5. Press U and mark the step **Works** or **Broken**. The card goes on to the next step.
6. If a step is broken, **Write bug report** appears on the test's page. The file has every step you marked as broken, and
   everything about where you are.

**Start as a new player** does the same after forgetting your progress. It asks twice. For the start of the game, or founding a tribe or a
town, it is the only way once you are past that.

Your marks last from world to world (`config/primordia-tests.json` in your game folder). The list counts the tests you finished, with a red
cross at those with a broken step. Click a marked step to do it again. Starting a finished test again clears its marks, and a step whose
words change in a new release counts as new.

Along the bottom, whatever you test: God mode, Heal all, Night, Next dawn, Finish builds and Clean up. The search box (or Ctrl+F)
finds tests and buttons by what they are called and what they do.

[test-checklist.md](test-checklist.md) has every test's steps by release, to tick off on paper.

## The tools

Under the tests. Press a button and it happens to you. If it needs a Nest, a tribe or a town, you get one first.

| Tool | What it does |
|---|---|
| Jump to a stage | The Tide Pool, Creature, Nest, Tribe, Town or Space stage, set up to play, from where you are or as a new player. Evolution level 1 to 5. A Nest at level 1 to 5 with food, beds and creatures, and its food. What element your species is born to, breath and wet. Starting over |
| Bosses and raids | A fight with any of the twelve apexes in its own arena ([below](#fights-in-the-apexes-arenas)), every boss, every raid, Corsairs, war with any empire, an empire's ship at your side |
| King and apex moves | King of creatures by friendship, by force or by both, or not king. Every apex's move, befriended or defeated, one at a time or all at once. An apex gives one or the other, as in the game |
| Go somewhere | Your town, your ship, the nearest cities, your War Banner, the valley the world began in, the nearest empire's headquarters that is a station and that is a city (at the helm of your ship, liked by that empire), every story planet, generated planets and stars near you, space events |
| Change your town | Its size, full stores, newcomers arriving, how cities see you and how they feel |
| Give me things | DNA, parts, money, companions, town goods, ship fuel and drives, spice, Voyage ranks and badges, any item |
| Time and weather | 5 or 20 days, weather, the climate of the planet you are on |
| Numbers on screen | Bosses, companions, Nest needs and the world, top right while you play. Inspect, and the bug report file |

## The commands

All start with `/primordia test`.

| Command | What it does |
|---|---|
| (nothing) | Open the menu |
| `try <system> [fresh]` | Start a test and show its steps. It first takes away what the last one spawned. `fresh` starts you over first |
| `mark <system> <step> <works or broken>` | What the menu's marks send, for the bug report |
| `egg`, `egg lightning` | The nearest egg is a third further along, or lightning strikes beside it |
| `powers` | Your body gets all six parts with a mob's power, rested ([mob-powers.md](mob-powers.md)) |
| `blocks` | Dirt, logs, stone, iron ore and gold ore in front of you, to break with your body ([body-work.md](body-work.md)) |
| `work <jaws, mower or tall>` | A body whose moves work on blocks, and a tree, stone and wheat in front of you ([body-work.md](body-work.md)) |
| `herd` | Three wild creatures of one kind in front of you |
| `monster <zombie, zombies, skeleton, creeper or spider>` | That monster twelve blocks ahead of you, or three zombies ([monsters.md](monsters.md)) |
| `villagers`, `villagers allied` | Five villagers, their bell and beds and an iron golem ahead of you by day, with the food they like; or the villagers near you Allied with you ([villagers.md](villagers.md)) |
| `villagers ask <watch, fetch, parcel or find>`, `villagers dusk` | Villagers ahead of you who are Neutral and ask for that, with the thing or the lost one 60 blocks past them or other villagers 112 past them; or twenty seconds before dusk ([villagers.md](villagers.md)) |
| `pillagers`, `pillagers allied` | A captain and three pillagers ahead of you by day, who know nothing of you yet, with raw beef; or pillagers Allied with you ([pillagers.md](pillagers.md)) |
| `event <night_lurker, starfall, visitors or creature_attack>` | One of the wild's events, if the land suits it |
| `go <hall, city, sister, market, banner, valley, ship or empire>` | Go to your Town Hall, the nearest rival city (built whole if it isn't yet), another city under its ruler, another city that trades with you, your War Banner, the ledge this world began on (before dawn) or your ship on its pad, or hail an empire |
| `town size <village, town, city, great_city or capital>` | Bring your town, or a new one, to a size: level, buildings and citizens |
| `town stock` | Fill your town's stores and its fund |
| `skill <number, skill number or tracks>` | Set all your skills or one of them, or lay tracks of somebody on the road where you stand ([skills.md](skills.md)) |
| `hero <make, skill 150, skill 300, down or heal>` | Bring a hero to your side, set every skill of your first hero, hurt them for a day, or make your hurt companions well ([heroes.md](heroes.md)) |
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
| `apex <land>` | Fight that land's apex in its own arena: `badlands`, `jungle`, `reef` and so on |
| `apex <companions, invite name, now or off>` | Whether companions come to those fights, who else is asked along, start without waiting for the answers, or call it off |
| `moves <friend, beaten, none or a move>` | Every move an apex teaches when befriended, or when defeated, or none. Or one by its name, such as `grass_fire`: again takes it away ([apex-moves.md](apex-moves.md)) |
| `king <friend, beaten, both or off>` | Be King of creatures, with every apex you haven't met befriended, defeated or half of each. `off` takes the crown away ([crowns.md](crowns.md)) |
| `raid <nest, eggs, tribe, learnt, prowlers or town>` | That raid comes now; `eggs` is a Nest raid with one that is after an egg (one is set down for you); `learnt` is a rival tribe beaten twice at a drum, which comes another way. You get the Nest, tribe or town it needs |
| `roam <lord, robbers, hideout, cart or scores>` | The nearest city's lord sets out a few steps before you, or robbers hide there by its road, or the cart of one of its tribes goes by. `hideout` has them settle 25 blocks ahead. `robbed` is another robbery on the nearest city's roads, `cleared` robbers beaten there. `scores` lists what the nearest lord could do and what each is worth |
| `dealing <tribute, embargo or enemy>` | Sets rival cities near your town up so that you can demand tribute, ask for an embargo or name an enemy, and says which chief to visit |
| `war <empire>` | War with an empire, and its war party now |
| `land <planet> <star>` | Land on a generated planet: its number, then the star's name or number |
| `star <star>` | Take the ship you pilot to a star |
| `climate <0-3>` | Bring the planet you are on to a level |
| `night`, `dawn` | Move time on. Meals, pay and jobs all happen |
| `god` | Nothing hurts you or the ship you ride, and you don't get hungry. Again to stop. It ends when you log out |
| `heal` | Heal, feed and revive you and your companions nearby |
| `show <guide, boss, pack, nest, world or off>` | Turn a part of the overlay on or off |
| `clear` | Remove what these tools spawned near loaded land, and call off every raid, war party, lord, band of robbers and your siege |
| `reset` | Start over as a new player. Your progress, companions nearby, Nests, tribe, town and ship go. Items and other buildings stay |

Older commands the menu also uses: `/primordia help` lists them (DNA, parts, stock, finish, days, inspect, report), and
`/primordia space help` lists the space ones. `/primordia money give <n>` adds credits to your purse.

## Fights in the apexes' arenas

Under **Bosses and raids**, pick an apex and you are brought to its arena (`arena/TestFights`). You need no lair, map or friends among its kin.

- **Companions** lit: up to three of yours near you come, two each for two players, one each for more. Whoever has too few gets lent ones,
  which exist only in the arena. Not lit: no companions.
- **Another player's name** lit: they are asked when you pick an apex, up to three of them, wherever they are in the overworld. They answer with Join or
  Not now in chat (`/apexfight join` and `no`), which needs no operator rights and works with a tap on a phone. It starts when all have answered, or after a minute
  with those who said yes. You needn't be a team: in there you are on one side.
- **Nothing counts.** No DNA, crown, apex move (**King and apex moves** gives those), skill or wait after losing. Everyone gets back their things, health, food and game mode as they were, and
  nothing happens to their companions, even if the game crashes in the middle of one. In Creative you fight in Survival. In the sea arena everyone can breathe.
- You need a hatched body. The apexes of the Nether and of other planets have no arena: call those with a boss button where you stand.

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

`./gradlew runClient -Pshots=try` takes pictures of the menu and sets every system up in turn on natural land; the log has
what each setup answered. `-Pshots=bargain` films the bargaining table. `-Pshots=market` does the same for City prices alone and films the Market screen, also at the smallest size.

`-Pshots=home` films an empire's headquarters, a trader's station and a warlike city: from far off, from where ships come in, before
the leader, and the three scenes of winning it at each. The trader's leader is also asked what ships are out. After them come one or two pictures each
of the board once the Kiln is lit, a colony at a star just won by war, what the worlds a cargo link joins are good for, a Depot, an ally's ship on
a union's first flight, and a relic on an empire's Trade page (`LastLooks`). What doesn't come in time is named in the log ("hung"). `-Pshots=release` plays it too, after the colony.

`-Pshots=meetings` films who is met in space, each at a computer's size and a phone's: the talk with a freighter, a settler ship and a patrol
after stolen spice, a war fleet, ships at a headquarters and one leaving, a pact's freighter landing, and a boarding from the collar to
the hulk's screen. A step that isn't done in time is done for the player and named in the log ("hung"). `-Pshots=release` plays it too, after `home`.

`-Pshots=space` films a town's first steps in space: the pad, the launch, space, the first landing, a colony by a vent, the market and
the first spice sale, each at a computer's size and a phone's with the goal showing. A step that isn't done in time is done for the
player and named in the log (search for `hung`), so the rest is still filmed. A scene that takes the view is played
to its end, a picture every 1.5 seconds. Last come the colony with buildings, its page, what to build, and its world coming to life.
`-Pshots=release` plays it too, and after it `-Pshots=colony`: Hush at each level and every page of a colony.

A new system is one entry in `core/debug/TestGuides` (what it is, its steps and what should happen) and one setup under the same id.
The stages before the town have their entries in `EarlyGuides` and their setups in `debug/EarlyTests`, battles and
space in `LateGuides` and `civ/CivTests` or `voyage/SpaceTests`, and everything else in `TestGuides` and `civ/CivTests`. Entries of one group stand together. Then run
`./gradlew testChecklist` to write `docs/test-checklist.md`; the build fails if you forget. A step is one thing to do and one thing to see:
the tester gets them one at a time.

A command goes in `debug/TestTools`, with a line in its `HELP` and in this file. A button of a tool is one line in
`debug/TestMenu`; the client draws whatever the server sends. A new number on the overlay is one line in
`debug/TestOverlay`. Everything these tools spawn carries the `primordia_test` tag, so `clear` can find it.
