# The city sheet

Every city, yours, held or rival, runs on the same four numbers. For all five of the town sheet, with why they move, see `docs/town-sheet.md`. The Atlas shows them on a met city's card, and on your own
Hall's tooltip. It is step 1 of the Bannerlord plan: nothing else in the game reads the squads or the voices yet.

| Number | A rival or held city | Your town |
| --- | --- | --- |
| Food | days its stock of food lasts | days its store lasts |
| Order | its people's mood (`PreachRules.mood`) | its Mood; left out with moods off |
| Garrison | its guards fit to fight, in squads, and how many are hurt | its Guards |
| Militia | those who join a siege's rally: half the garrison (`GuardRules.militia`) | on the town sheet only |

Order is the mood under one name, not a third number beside mood and loyalty. A held city's loyalty is still its own thing.

**What you can tell.** A town knows a city's true numbers if it holds it, if the city is Friendly (30), or for 3 online days after
a member was there. Otherwise the card says how it looks from outside: "Looks well fed and Content, with a strong garrison".

**The crowd** (`core/civ/rival/CrowdTalk`, `civ/rival/CityCrowd`). Use a citizen with an empty hand and it says one true thing
about its city: the food, the mood, the guards, its ways, what it wants or sells, or what it thinks of your town. The next person
says something else. Three different people in a day and the town knows the numbers for 10 online days. In a hungry,
starving, Weary or Angry city the third may ask to come home with you and bring 1 to 3 others, once every 3 online days, if a House has room:
sneak-use it to agree. They come for nothing, and the city thinks 5 less of you unless it is Kindred. Someone in a scene
says what the scene is about instead. The days are kept in the standing's progress under `crowd`.

Rules: `core/civ/rival/CitySheet`, `Garrisons` and `Voice`, tested by `./gradlew civTests`.

## Garrisons

`RivalCity.roster().garrison()` is a list of squads (`docs/squads.md`) of the city's own species. For now the count worked out
from the city's size leads (`RivalCity.guards`), and the squads follow whenever its size, ways or losses change, and
when it is loaded (`Garrisons.fit`), so sieges and raids meet the same number as before. A village has Levies, a city from level 2 Guards, one
from level 4 a squad of Veterans first; a Martial city is one rank better. A squad's
kind comes from its species' body and is left empty until something needs it. Ranks and kinds change no fight yet, so the card
doesn't show them.

The step that lets squads be taken, sent out or lost turns this round: the squads lead and `guards` counts them. It must then
stop calling `fit`, give new squads random ids (`fit` numbers them), and raise the save version with a step that changes nothing.
What a choice after a win does to Order belongs in the holder's standing progress, as a lean does. Clamp a lean when it is written.

## Voices

Four people speak for each city: its chief, market keeper, captain and speaker. Each has two tempers, on two of the three marks
a town's name will be measured on, and an opinion of its own chief, 0 at first.

What a voice thinks of a town is the city's relation to it plus the voice's lean, which is kept per town in the standing's
progress under `voices`. Nothing sets a lean yet, so every voice thinks as its city does.

## Saving

`primordia_rival_cities` v3: each city has `Garrison` and `Voices` (v5: a squad's `Xp` in place of fights won and days drilled). A city from before is given both as it is read, from its id
and size, the same every time.
