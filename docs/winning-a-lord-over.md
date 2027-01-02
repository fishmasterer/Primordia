# Winning a lord over

A town's leader can ask a lord met on the road to leave their side and go with them, as a clan is talked over to another kingdom in
Bannerlord. Ours becomes a hero: a companion of the leader's, paid by the town. Rules: `core/civ/roam/WinOverRules`, tested by `WarTests`
in `./gradlew civTests`. In the world: `neoforge/civ/war/WonOver`, kept in `primordia_won_over`, tested by
`GarrisonGameTests.aLordIsWonOver`. None of the numbers is playtested.

## Who can be asked

In the talk with a lord on the road: "Ask them to join you", then a page that says what yes and no would mean, and "Ask". Only the town's
leader, and never one who rules a side. Not:

- one who took over in the last 10 days (a city's first lord has always led it),
- one who said no to anybody in the last 5 days,
- one who is with an army, at a siege, beaten and on their way home, in hiding or held,
- one who holds captives,
- by a leader with no room for one more companion, or a town whose fund has less than the price.

## The price and the chance

- **Price**: 150 and 100 for each level of their city (or of their family, if they have no city), times what an army costs in this
  world's money. Paid by the town's fund, and only if they say yes.
- **Chance**: none if their city thinks ill of the town. Otherwise 10 in 100, and 7 more for every 10 it thinks of the town; 20 less if
  their side is at war with the town, 10 less for a Martial lord, 10 more for a Merchant, and 10 more if the
  leader has beaten them at their people's contest ([roaming-parties.md](roaming-parties.md#challenging-a-lord)). Never under 5 or over 85 in 100. The page says
  slim, fair or good.

## Yes

- They are the leader's companion from then, under their own name and in the cloak they wore, with the skills of somebody for hire, and
  the town pays them as one who was hired (`docs/heroes.md`). With a full pack they go to Storage.
- Their troops offer to serve the town: as many as its Jail has room for wait there until somebody takes them in, as freed captives do.
  The rest go home. A town with no Jail gets none.
- Their party is off the roads. Somebody else leads their city from now, kin or not, as after a lord has fallen; the family of a lord who
  had no city ends. The towns that know the city hear of it.
- Their ruler thinks 30 less of the town.
- They never go back. When they die or are sent away they are gone, and their city keeps whoever leads it.

## No

Nothing is paid, and nobody asks them again for 5 days. If their side is at peace with the town, their ruler hears of it and thinks 10
less of the town. The page says so before the leader asks.

## Not as planned, and not built

- They are a hero of the leader, since heroes belong to players, not of the town as a whole.
- Their troops wait in the Jail and offer to serve. The plan had them join the garrison up to its room and wages; taking them in from
  the Jail is bound by the same room and wages.
- Which hero was a lord is kept in `primordia_won_over`, not on the hero, so the heroes' save is unchanged. At every dawn a lord
  who is somebody's hero and still leads anything (a save cut short) is replaced by an heir, and a hero who is gone is forgotten.
- Asking in the great hall or at the bell: only on the road for now.
