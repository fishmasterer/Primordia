# Heroes

A hero is somebody with a name who goes with a player: one of their kin, or a companion. Heroes are never troops (`docs/squads.md`):
no stack holds one, and they don't count for a party's size. The screens show them as navy cards.

Rules: `core/civ/hero` (`Hero`, `HeroRules`, `HeroSkill`, `HeroPerk`, `HeroGift`), tested by `HeroTests` in `./gradlew civTests`.
In the world: `neoforge/civ/hero/Heroes`. Saved in `primordia_heroes`, which holds who is a hero, whose, what they learnt and what
they chose. None of the numbers is playtested.

## Who is one

- A hero's id is the id of its creature. Where the body stands, is stored or recovers is kept where every creature's is.
- **1 kin and 3 companions** a player, until names have ranks. They belong to the player, not to their town.
- **Old worlds.** The first time a player with a town has companions about, those become heroes, as far as there is room: whoever goes
  with them first, the closest friends before the others. It happens once. The rest stay ordinary companions.
- **Kin** hatched at the player's Totem can be raised for nothing: People at the Hall, pick them, Hero. They stay in the town, as a companion does (`TribeMember.Kind`).
  Those who came to the town by themselves can't.
- **For hire.** In every city that is no village somebody of another people waits at the Playhouse for a week (Recruits, Playhouse), the
  same for every player, with one skill at 20 to 35 and one at 10 to 20. Hiring costs 200 and 5 for each level of the two, and 20 a day
  after that, both from the town's fund. Without pay for 3 dawns they leave, which is no death: they are a hero no more at
  once, so their place and their pay are free. One who is parked in land that isn't loaded is an ordinary companion there from then on,
  with no skills and no talents.
- One who is given away or set free is a hero no more.
- For now a hero can live only in the town its own player leads. One who is a member of any other, a teammate's too, leaves it at the
  next look (every 5 seconds) and goes with their player again. Visiting is no membership, so it moves nobody.
- So a player who leaves a team keeps their heroes: one who lived in the team's town goes with them.

## Skills

Six, 0 to 100, and each grows only by doing it. Level = the root of points / 5. A steady day teaches 1,000 points, and no day more than
1,500 in one skill, so 50 takes about 13 days and 100 about 50. The day's count is saved with the hero.

| Skill | Grows by | At 100 it gives |
| --- | --- | --- |
| Leading | Dawns on the road with a party (all of it with 16 troops), and fights won | 10 more troops in the party |
| Fighting | Blows at something that fights | 20% more damage of their own |
| Trading | Trades while they are with the player | 10% off recruits |
| Governing | Leading a crew or the garrison of the town | 2 loyalty a day in the place they govern |
| Healing | Being a town's Healer, and hurt troops in the party at dawn | A fifth more of the hurt mend each dawn |
| Scouting | The way they walk with the player | 10% more pace |

At 50 and at 100 a skill offers two talents (`HeroPerk` in code; players never read "perk"), of which one can be had, for good.

## Limits

- **Only the best hero with the party counts** for each thing, never the sum. With the party means within 64 blocks and on their feet.
- Their own damage: at most 40% more, and 20% against another player's side unless the server's war between players is on.
- Recruits: at most 25% off. Pace: at most 15% more. A party never has more than 64 troops, whatever adds to it.
- What Governing gives counts only for the place that hero governs.
- A perk that spares troops counts only in the fights that hero is in.

## The page

`client/HeroScreen`, one panel over the screen it was opened from: click a navy card on the Party screen, Hero on a citizen's page, or
Playhouse on the Recruits screen. It has their skills, what they do and what they wear, and no tabs. A gold skill opens a pop-up of its
two talents. The same page makes a companion a hero, raises kin and hires. The server's side is `HeroDesk`. Pictures:
`./gradlew runClient -Pshots=party`.

## Trading

A talent for selling pays a share on top of what goods bring, but never for the part bought in the same city that day (`HeroRules.bonus`):
a friendly city's prices are the same both ways, so buying and selling back would pay. The player's trade rank adds to it
([city prices](city-prices.md), "Trade rank"), 12% at most for both together.

## Knocked out

A hero beaten with nobody to help is hurt for a day and comes back: at the home Nest on its food, or in Storage. Heroes who live in a town
move back in after. The server setting `heroDeath` (off) lets one in ten of them die of it, and a Hardcore world always does.

## Still to come

- Captains with a party of their own, and governors. A governor whose player leaves the team gives up the place.
- On a battlefield a hero's body is a copy with a new id. It must carry the id of the original, so that the hero's record and crafted
  weapon are found. `SPARE`, `SIGHT`, `LOYALTY` and `INCOME` give nothing until then.
