# Wars between player towns

Off by default. The server setting `hostility = "WAR"` (in the mod's config) turns them on; the older `townWar = true` still does too. Players can only hurt each other if the
server also allows PvP; without it a siege is still won by who stands in the square. Rules: `core/civ/TownDiplomacy`,
`core/civ/war/PlayerSiegeRules`. Game side: `neoforge/civ/war/TownWars`, `PlayerSieges`, `Sieges`.

## The way to a war

1. Both leaders set their towns Open (3 online days). New towns are Peaceful and can't be warred on.
2. One leader names the other town their rival, which tells both towns.
3. A full day later that leader may declare war, on a town at most one level below their own.
4. Sieges start the day after the declaration.

A town with a Launch Pad and one without can't go to war with each other (`TownWars.refusal`), unless both are in the conquest and it is for one of its places. Otherwise a war between them ends when one of them places its pad. That town pays the other a tenth of its fund, as for a beaten siege, whoever declared. Only the leader places a pad, and is warned first. Nor do they fight as one side while they are allies.

All of it is on the Town Hall's Towns screen; `/town war|siege|peace` do the same.

## One aim, one siege

| Aim | Fought | The attacker wins | Beaten off |
| --- | --- | --- | --- |
| Tribute | The square by the defender's Hall. Lay siege by day within 160 blocks of it | A fifth of each good and of the money in the fund, 3,000 credits at most | The attacker pays a tenth of its money, 3,000 at most |
| A won city | That city, as any city siege, with a War Banner | The city, Occupied at 50. The old holder keeps 25 loyalty | The same tenth |

- Either result ends the war and starts a 3-day truce. Then the same attacker waits 7 of the defender's online days, and
  a defender that lost is safe from everyone for 3.
- A siege is fought at the first dusk after a defender was online at midday, or after 3 days without one. A Hall is then
  settled by its guards, at half stakes.
- A city siege in a war lasts one night. By day only the besiegers can take the banner down. The holder's players in the square stop
  the meter.
- A fighter who would die near the siege is knocked out: whole health, nothing dropped, back on their side's ground, and
  not counted in the square for 20 seconds.
- A war its attacker was kept from fighting (the defender is safe, or lost the city meanwhile) ends free.
- Peace needs both leaders and ends any siege with nothing taken. A war nobody fights for 5 days ends and costs its
  attacker the tenth, so declaring is no free way to stop a town's trade.

## What is never at stake

The Town Hall, town buildings, chests and land. Home cities: Charter cities, cities within 256 blocks of the Hall, and a
town's first two wins (`ContestRules.safe`). A city another town holds is closed to trade, influence and mop-up, at war or
not (`RivalCities.heldByAnother`): only the siege of a war declared for it can take it.

## For new code

Ask `TownWars.between(server, a, b)`, or `cityWar` for a city, and never the ledger's stance: it is empty with the setting
off, while the stance may stay WAR for up to a day after a war ends. A weapon used on another town's held city needs
`cityWar`; nothing may touch a Hall, a town building, a chest or land.
