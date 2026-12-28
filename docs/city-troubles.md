# What is wrong in a city

As with Bannerlord's issues, the people of a rival city ask for help with something that is really wrong there. It weighs on the city until it is over,
anybody can see to it, and whoever does is remembered. Players read "trouble" and "ask for help".

Rules: `core/civ/rival/CityTroubles`, tested by `./gradlew civTests`. World side: `neoforge/civ/rival/Troubles`, `neoforge/civ/hero/Helpers` for a hero
who is sent; tested by `RoamGameTests.whatIsWrongInACityHasACause` and `CaptainGameTests.aCityInTroubleIsHelped`.

## The troubles

| | Who asks | Because | Over when | What helps | Most Security lost |
| --- | --- | --- | --- | --- | --- |
| Robbers | Captain | A hideout stands by one of its roads. Both cities of the road have it. Or deserters rob its road (`docs/deserters.md`) | The hideout falls, or the robbers leave it. The deserters are beaten or give up | Clearing it out, or beating the deserters | 8 |
| Guards | Captain | Less than half of the garrison it fills by itself is left | Half is there again | 12 iron ingots, which arm a quarter of it at once, 2 at least | 5 |
| Hunger | Market keeper | Its market has less than 60% of the food its people buy | It has 90% | 1 to 4 crates of the food it is shortest of, which go on its shelves | 5 |
| Raid | Priest | One of its tribes was raided and has not mended | It has mended, or will in 2 days | 128 oak logs, and it needs half the days it still had, 2 at least, and one of those who left comes back | None beside what the raid itself takes |

- They are looked for at dawn, after the markets and tribes. Nobody has two on their mind at once; robbers come before guards.
- One takes 2 Security on its first day and one more each day after. It counts inside the most its cause may take, so that it is no second price for the same
  thing: a hideout with robberies (20), thin guards inside what guards give (20). A raid takes what raided tribes take anyway. Only the empty market is a cause of its own.
  What Security does is in `docs/city-safety.md`.
- A besieged city is not short of guards or food in this sense: that is the siege. Castles have no people who ask.
- A town's selling food to the market, a trader's caravan or a quiet week end a trouble as well. Then nobody is thanked.
- The same trouble doesn't come again for 8 days to a city that was helped with it. A new hideout does.
- Nothing starts, goes on or ends in a city whose town has nobody on.

## Who sees to it

- **A player** hears of it from whoever asks, and from people in the street. Whoever hears of a hideout knows where it is, and it is on their Atlas. Goods are
  handed over on the page. The town's fund gets what a person's job pays (`pay_voice`, 250), the city likes the town 3 more, and whoever asked 10 more, for which
  they offer better troops. A city the town holds gives 3 loyalty and no money.
- **A hero** who is sent takes goods along that the town's fund pays for (250). They are away for 4 days, one less for every 50 levels of the skill it takes, and
  may fail: a half with no skill, never from level 75. Leading for guards, Trading for food, Providing for a tribe. The city is as grateful, but pays nothing.
  They learn a governor's day by it, half of that if they fail. They can be called back; the goods are lost. No hero goes alone against robbers.
- **A lord** of the city's own ruler sees to one that is 3 days old on one dawn in three, if their party stands within 160 blocks of the city. A hideout takes a
  lord within 400 blocks of it who dares to fight all who are there, and goes as any fight nobody sees. No lord sets out for it.

Where nothing is wrong, the captain, priest and market keeper still ask for small favours (`docs/city-folk.md`). A trouble comes before those.

## Remembered

Who helped is kept for 14 days, and people in the street say so by name. How often a town helped one of them is kept as for their jobs.

World data `primordia_city_troubles`: what is wrong in each city and for how many days, and who put the last ones right. A city that isn't in it has none.

**From Bannerlord:** a cause, a daily drag (there on prosperity, security, loyalty or food by the kind), a companion who can be sent for some days with a risk that
falls with their skill, and lords who may solve one. **Ours:** the four kinds, that all of them weigh on Security, and the sizes.
