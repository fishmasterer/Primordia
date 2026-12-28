# Thanks for help on the road

Whoever a player saves thinks better of their town, though nobody had asked. Harm on the road was always remembered (`docs/roaming-parties.md`,
`docs/villages.md`); this is the other half. Players read "help" and "thanks".

Rules: `core/civ/rival/Thanks`, tested by `./gradlew civTests`. Who is in danger: `Roamers.threatens` and `safe`, tested by `RoamGameTests.whoIsInDangerIsKnown`.
What becomes of it: `neoforge/civ/rival/Rescued`, tested by `GarrisonGameTests.whoeverIsSavedOnTheRoadIsGrateful`.

| Saved | When | City | Who remembers | Tribe |
| --- | --- | --- | --- | --- |
| A caravan or a city's trader | Robbers with nothing to carry yet are beaten within 96 blocks of it | +3 | Market keeper +6 | |
| A tribe's cart | The same | +2 | | +4 |
| A tribe | A lord who came to raid it is beaten within 128 blocks of it, and no other is left who did | +3 | Priest +5 | +8 |
| A city | The same for a raid on it or a siege | +5 | Captain +10 | |

- **In danger** is what they are when the fight begins, as a caravan goes on while others fight. Robbers are no danger to one that a lord guards or whose guards are
  too many for them, and a player's own caravan is no city's. A lord who turned aside to fight the player still counts as what they came for.
- **Any way of beating them** counts: a fight, troops sent, robbers who give themselves up. Robbers who pay to be left alone are not beaten.
- **The city's part** grows with the leader's Befriending, as every kind deed does. What the Market keeper, priest or captain thinks opens better troops with them, and what
  a tribe thinks opens more of its recruits (`docs/squads.md`).
- **Once a day**, for the largest of what a town did: later ones that day bring only what they are worth more. The same goes for each tribe, and the Market keeper, priest and
  captain each thank once a day. So robbers beside one road are no way to be liked without end: 3 a day at most, about what a helped trouble brings. Chat says so.
  Robbers who are beaten are gone, so nobody is thanked for the same ones twice.
- **A city the town holds** gives loyalty in place of the city's part, half as much.
- **Nobody thanks an enemy**, nor a town while another town holds the city. A player without a town is thanked by nobody.
- **People in the street** say so to anybody of that town for 14 days, each kind once.

Nothing new is saved: the day of the last of each kind is in the city's standing with the town (route `thanks`, and `thanks_tribe` for each tribe with what it thanked for), the rest is relation, lean and loyalty.

**From Bannerlord:** a caravan's owner thinks 6 better of whoever won the fight beside it; villagers' lord 4 and their notables 2; a notable of a village whose raid was beaten off 5.
**Ours:** a caravan or cart need not be in the fight itself, since ours only shows its guards; the thanks of a city that a raid or a siege was lifted from; street talk.
