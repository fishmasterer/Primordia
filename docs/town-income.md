# What a town earns

A town makes money by itself, all of it into the town's fund, where every member can see it. It is what pays for cities,
vehicles, gifts and grand acts. Numbers are in the `income` section of `data/primordia/civ_tuning.json`; the rules are in
`core/civ/TownIncome`. One of our days stands in for a minute of Spore's.

| Source | Pays | Number from |
| --- | --- | --- |
| Founding the town | 1,000, once. Towns founded before this get nothing | Spore |
| A finished Works | 400 a day for each House beside it, and for the Hall when it stands beside the square. A level 2 or 3 Works earns 1.5 or 2 times that | Spore; levels are ours |
| A held city | 400 a day for each level, as if it had one such link a level: 2,000 at most, what a guide gives for a well built city. One you have planned makes what its Works earn by their links when that is more (`docs/planner.md`). A Partner pays 1.5 times, a Kindred city half, an Occupied one half for its first 3 days, and all pay a tenth less for each city over the cap | Spore, shared out by us |
| A good fetched from a wellspring | 50, on top of the good. A full load of 20 brings 1,000 and the smallest 100 | Spore |
| A crate a city takes | 100, 150 for one it wants, half when it has plenty of the same, times the difficulty's pay | ours: no source gives Spore's |

**Staff.** A Works needs 5 citizens (7 and 10 when raised). With fewer, all Works earn the share that is staffed.

**Mood.** The town's mood raises or lowers what the Works and held cities pay, between half and double. A street party
doubles the Works' pay only.

**Days.** Everything daily is paid at dawn of a day a member was on. An offline town earns nothing and loses nothing.

The Hall's page shows what the Works earn, the building ghost shows it before you place one, and the fund's list names each
source.
