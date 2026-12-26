# The Atlas

![The Atlas, zoomed in](atlas.png)

A painted map of the town's home world. It shows everything and orders nothing.

- **Land**: chunks within 96 blocks of a member of the town are read as they walk (only chunks already loaded, 12 a
  second for each player, nearest first) and saved for the whole town. Anywhere else is blank paper. The chunk underfoot is
  read again, so new buildings and dug land show up in time.
- **Older worlds**: land round the Hall, met cities, tribes, Claim Posts and roads that was never recorded is guessed from
  its biomes when the Atlas opens, without loading a chunk, and replaced once someone goes there.
- **Borders**: each nation's land is washed in its colour. Yours is your town's colour and takes in every city that answers
  to you; so do other towns' you have met. The cities of one civilization share a colour and a border (`docs/civilizations.md`). A border reaches 120 blocks round a
  village, 160 round a town and 200 round a city or a Hall. It only shows who answers to whom: no rule reads it. Rumoured
  cities have none, since a border would give away where they are.
- **City sheets**: a met city's card shows its Food, Order, Garrison and Militia, or how it looks from outside; your Hall's
  tooltip shows your own (`docs/city-sheet.md`).
- **Using it**: drag to move, scroll or + and - to zoom, ? for the key, click a city for its card. The War tab is the town's war map (`docs/civilizations.md`).

`AtlasLand` packs a chunk into 16 bytes (`Kind` is saved by its place in the list: add new ones at the end). `AtlasPainter`
turns the land, borders, roads and pictures into pixels, with no Minecraft in it. The screen paints again only when the view
or the news changes. `-Pshots=atlas` founds a town in natural land, visits three cities and takes four pictures.
