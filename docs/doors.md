# Doors: trade between the land, the sea and the caves

Each of the two cities below ([low-cities.md](low-cities.md)) has a door on the land side, where goods are traded without anybody going down. Players see a **Sea Gate** and a **Cave Gate**.
Rules: `core/civ/rival/{LayerGoods, DoorRules}` and `core/civ/DoorShape`, tested by `./gradlew lowCityTests`. World side: `neoforge/civ/rival/Doors`,
tested by `LowCityGameTests`. World data `primordia_doors`. It is the first part of step E of the design for the sea and the caves.

## What each home makes

`LayerGoods` says what a city makes by its home and what nobody of that home can. A city gets as little of what it can't make as of what it wants
(`CityGoods.share`), so its price there stays at about twice the usual one. Meat is in neither list of what is made and both of what can't be. What its people eat and wear counts too: "Whose body" in [city-prices.md](city-prices.md), where the rest is as well.
A city below makes only what its home gives, however its people live.

| | Makes | Can't make |
| --- | --- | --- |
| Sea | cod, prismarine, ink | wood, wheat, leather, wool, pumpkins, glass, metal, coal, amethyst, beef, porkchops |
| Caves | iron, copper, coal, cobblestone, redstone, amethyst | wood, wheat, leather, wool, pumpkins, sugar cane, cod, ink, prismarine, beef, porkchops |
| Land | by its biome | prismarine, amethyst |

A city below sells one of what it makes and wants three of what it can't. Prismarine, ink and amethyst came into `RivalCityRules.GOODS` with this. A contract
keeps its good by its place in that list, so new goods go at its end.

## The door

- **Its keeper** (role `door_keeper`) does all that a market keeper does: `RivalCityWorld.keeps` is true for both. In the sea it stands in a pool let into the landing stage.
- **Toll:** `DoorRules.TOLL`, a tenth of what goods are worth, is added to the keeper's cut each way. Who trades within 24 blocks of it, and not under it, trades at the door
  (`Doors.at`); who carries goods down to the market pays none. A Market crew's crates go by the door. The town that holds the city pays no toll and has everybody else's in its fund.
- **Its own traffic:** each dawn the city sends a load to its 2 nearest land cities and gets one from each (`Markets.send`). They count, and pay the holder.
- **It grows** with the crates that pass: at 20 a rest stop (awning, bed, fire), at 60 a small market (a quay or a wall, a crane, two guards). Each adds one crate a day to
  every route to the city (`TradeRoutes.left`).
- **Laid** when somebody is near, and again if its barrel is gone. It never replaces what somebody built or anything on another's claim, and with `rivalCityBuilds` off it lays nothing. The yard
  before the gatehouse is levelled once: 8 blocks cleared over it and up to 12 filled in under it.
- Its people are shown, never saved.

`/primordia sites water|underground grow_gate` sends enough crates through for it to grow. Test guide: `low_cities`.

## Still to come

Doors that a town builds or finds, one between the sea and the caves, ways of their own for the sea and the caves (lit buoys, tunnels, currents, canals), and Atlas sheets.
