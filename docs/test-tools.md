# Test tools

For playtesting. Everything here needs operator rights: cheats on in single player, or `/op` on a server. Without them
the key does nothing and the commands don't exist.

**Press U** (change it under Controls, "Test menu") or type `/primordia test`. Every button is a command, shown at the
bottom of the menu as you point at it. Tab or a click changes the page.

## A quick start

1. Make a new world with cheats on, in Creative or Survival.
2. Press U, then Stage, then the stage you want.
3. Turn on Show, then Bosses, Companions or Nest needs, to see the numbers while you play.
4. When you are done, press Reset, then Start over, and pick another stage.

## The menu

| Page | What it does |
|---|---|
| Stage | Jump to the Tide Pool, Creature, Nest, Tribe, Town or Space stage, set up to play. "Start over at a stage" forgets your progress first. Evolution level 1 to 5 |
| Nest | A Nest at level 1 to 5 with food, beds and creatures. Set its food, bring the next dawn, raid it |
| Give | DNA, parts, companions, town goods, ship fuel and drives, spice, Voyage ranks and badges, any item |
| Fight | God mode, heal, clean up. Every boss, every raid, Corsairs, war with any empire, an empire's ship at your side |
| Travel | Every story planet, generated planets and stars near you, space events |
| Time | Nightfall, next dawn, 5 or 20 days, weather, the climate of the planet you are on |
| Show | The overlay: bosses, companions, Nest needs, world. Inspect, and the bug report file |
| Reset | Clean up between tests, or start over as a new player |

## The commands

All start with `/primordia test`.

| Command | What it does |
|---|---|
| (nothing) | Open the menu |
| `stage <stage> [fresh]` | `tide_pool`, `creature`, `nest`, `tribe`, `civilization` or `space`, set up to play. `fresh` starts you over first |
| `nest <1-5>` | Your nearest Nest, or a new one, at that level with food, beds and creatures |
| `food <0-200>` | Your nearest Nest's food |
| `level <1-5>` | Raise your evolution level |
| `rank <1-10>` | Raise your Voyage rank |
| `badge <badge or all> [tier]` | Earn a badge, tier 1 to 3 |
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
| `show <boss, pack, nest, world or off>` | Turn a part of the overlay on or off |
| `clear` | Remove what these tools spawned near loaded land, and call off every raid and war party |
| `reset` | Start over as a new player. Your progress, companions nearby, Nests, tribe, town and ship go. Items and other buildings stay |

Older commands the menu also uses: `/primordia help` lists them (DNA, parts, stock, finish, days, inspect, report), and
`/primordia space help` lists the space ones. `/primordia money give <n>` adds credits to your purse.

## Good to know

- Ranks, badges and evolution level only go up. Start over to lower them.
- `clear` calls off raids for everyone on the server. `reset` only touches your own things.
- `reset` keeps creatures stored away, and any Nest on a planet that is closed.
- The first landing on a generated planet takes a few seconds, and only so many planets can be open at once.
- Peaceful difficulty stops bosses and raids from fighting.
- The overlay shows who a boss is after, who is fighting it, the damage each has done and each one's threat.

## Adding to it

A command goes in `debug/TestTools`, with a line in its `HELP` and in this file. A button is one line in
`debug/TestMenu`; the client draws whatever the server sends. A new number on the overlay is one line in
`debug/TestOverlay`. Everything these tools spawn carries the `primordia_test` tag, so `clear` can find it.
