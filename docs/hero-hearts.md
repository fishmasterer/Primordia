# What heroes think of your town

A hero has a heart of their own: they judge what the town of their player does, say so, and a hired one leaves if it goes on.
Rules: `core/civ/hero/HeroHeart`, tested by `HeroTests` in `./gradlew civTests`; world side: `neoforge/civ/hero/HeroHearts`, kept with each hero in `primordia_heroes`, tested by
`HeroGameTests.aHeroLeavesATownTheyCantBear`. None of the numbers is playtested.

## What they care for

Each cares for one of five things, for good. The page of a hero shows it, and so does the screen of somebody for hire, so that a player can choose who suits them. Kin and
companions, and heroes from before 0.45.0, have theirs by their id.

| Who | Likes | Can't bear |
| --- | --- | --- |
| Kind | Cities spared, leaders let go, people helped on the road, fallen foes buried | Raids, pillage, the dead robbed |
| Honest | What governors asked for done | Treaties, agreements and promises broken, governors let down, robbery |
| Generous | Gifts, troubles dealt with | Tribute, troops unpaid or hungry, people in need sent on |
| Brave | Cities taken, stronger foes beaten | Assaults called off, lords paid to let you pass |
| Fierce | Raids, pillage, the dead robbed | Cities spared, leaders let go |

The deeds are those that make a town's name (`docs/town-name.md`), and come from the same place, `TownNames.did`. All of the town's deeds count, a teammate's too.

## How they feel

From -100 to 100, 0 at first. A deed weighs twice what it does in the town's name, so a raid is 16 and devastating a city 70, and feelings settle by 1 a day.
Troops unpaid or hungry weigh 3 a day each, as in the town's name, and are a plight, not a choice: they can bring a hero to the last warning, but nobody leaves over them.

| From | They are | What it does |
| --- | --- | --- |
| 50 | Proud to follow | They learn a quarter faster |
| -14 | Content | Nothing |
| -15 | Unhappy | Nothing yet |
| -50 | Had enough | The last warning. After that a hired one leaves at the dawn after the next deed the town chose. Kin and companions of one's own never leave, but none of their skills help until it is made up |

- **They speak up** at most every 4 days, and always for a warning, a broken promise or when they go. Chat has their words, and their page asks for an answer for 7 days.
- **"Never again"** is worth 10 at once, and keeps whoever was about to go. It holds for 14 days. A deed they can't bear in that time weighs twice as much, and for 14 days more they believe no other. So nobody can be
  promised something twice in 14 days: a promise only answers a complaint, and the deed that brings a new one has broken the last.
- **"It had to be done"** changes nothing.
- **A taken city's choice names them.** Mercy, Pillage and Devastate each say which heroes of the town can't bear it, and who will have had enough after it.
- **Only the town's own days count**, those on which one of its people is on: for what a day costs, for settling, and for promises and warnings.
- **Nobody goes without warning.** Their player has to have heard the warning on an earlier day, and to have heard that they go. One who is away leading, trading or helping goes once they are back.

**From Bannerlord:** companions with a trait speak up about raided villages, hunger, late wages and battles run from, wait some days between two complaints, and mind it more when a settled matter comes up again.
**Ours:** one thing each, chosen when they are hired, and shown; fierce ones, so that a town that lives by raids has heroes as well; good deeds count too; and they really leave, which Bannerlord's only do
when they are sent away. **Left out:** quarrels between two heroes, and what they think of each other.

**Balance check, December 2026:** the sizes are right: devastating a city may leave a Kind friend no help for some 20 days, for it is the cruellest choice there is and good deeds mend it in under a week.
Unpaid and hungry troops were halved, as they strike a town that is losing already. Rival cities have no heroes with a heart, so no run covers any of this: it is tested by its rules only.
