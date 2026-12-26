# Allied towns at war together

War pacts, calls to arms and gifts of cities. Rules in `core/civ/war/PactRules`, tested by `./gradlew civTests`. The world side is
`neoforge/civ/war/WarPacts`, with the buttons in `TownsMenu` and the fight in `Sieges`. Game test: `SiegeGameTests.alliedTownsTakeACityTogether`.

Two rules hold everywhere. **A city has one holder**, never two. And **only a city no town holds is fought for together**: a war between
towns stays between the two that are in it, so nothing here changes `docs/player-wars.md`.

## A war pact

On a city's card (the Hall's Towns button), before anyone besieges it. The leader or the Envoy chooses an ally, who will hold the city and
whether the other takes a quarter or half of the spoils. The ally's leader or Envoy signs on the same card.

- When either town plants a War Banner there, both are at war with the city. Every member of the other town is told, those who are off the server when they next log in.
- When it falls, the town the pact names holds it, whoever's banner stood.
- The loot is split by the share. So is the city's tribute, goods and money, for as long as the two stay allied and the holder keeps the city.
  The share is over for good when the city rebels, is taken or is given away, or the alliance ends.
- Until the siege starts, either town may end the pact. A town that has made a treaty with the city since is out of it, and keeps its word.
- A pact is for one city. A war on a whole civilization is one of these for each of its cities.

## A call to arms

With no pact, a town that has planted its banner may call an ally from the ally's card. The leader, a steward or the Marshal answers.

| Answer | What it does |
| --- | --- |
| Join, before the assault | The ally is at war with the city as if the banner were its own. The town that called holds the city, and the loot is split by the most fighters each had there at once |
| Stay out | Nothing between the towns. The city forgets the 10 relation it took |

Every ally the city has met loses 10 relation with it when the banner goes up, once in 7 of its online days. It is told, and may say it stays
out from the same card for as long as the siege stands, whether or not it was called.

## In the fight

An ally in the siege counts as a besieger: its players, companions, giants and vehicles, at the gates, on ladders and in the square. The war party is still 6 companions (7
for a Martial town) for the whole side. The banner's town fills it first and leaves each ally a quarter. The camp, the assault and the
banner stay with the town that planted it. An ally whose alliance ends leaves the siege.

Afterwards a helper buys families and the city's goods at the price its holder pays, while the two are allied.

## A gift

A leader may give a city to an ally, on the city's card, asked twice. The ally's leader takes it on the giver's card. It arrives Occupied at 50 loyalty and
counts toward the cities the receiver can run. It is never one of the receiver's safe first wins.

It must not be a way out of trouble, so a city can't be given while it is below 50 loyalty, besieged or fought for, being won over by
another town, or sharing its tribute with a third. It can't be given again for 7 of the receiver's online days. A rival can still win it by contest or
war in that time: otherwise passing a city back and forth would make it safe for good. A Charter city is never given.

## Leaving an alliance

It takes a day's notice, which both towns are told of. Until then they are allies in full, and the one leaving may change its mind.
There is no quicker way: war can't be declared on an ally. An alliance between teammates' towns ends only with the team.
