# Wellsprings

Rich resource sites that towns and rival cities race for. Rules are in `core/civ/Wellsprings`, the world side in
`neoforge/civ/rival/WellspringWorld`.

## What they are

- Each town's Atlas gets one wellspring for every two rival cities (at least one), placed between neighbouring cities
  and a little toward the Hall, on dry unclaimed land at least 160 blocks from cities, Halls and each other.
- Three kinds: Stone (materials), Green (food) and Gold (wealth).
- The Atlas marks them with a diamond: pale free, gold with a city on its way, red held, green yours. Within 32 blocks
  a town's member sees a column of light at the centre and reads its state above the hotbar.

## Taking one

- **A town** places an ordinary Claim Post within 12 blocks of the centre. No survey is needed. The post pays 8 of the
  good a day at any distance. The post's own rules apply: it counts toward the cap, costs upkeep, and fades after 5
  online days unvisited, which frees the wellspring.
- **A rival city** without one (Hermits excepted, and never a held or free city) sets out for the nearest free
  wellspring within 900 blocks and holds it 3 days later. Towns whose Atlas shows the city are told when it sets out
  and when it arrives. A post placed first turns the city back (relation -5).
- A city's wellspring adds 4 a day to its stock and is kept by 3 guards, who stand while a town's member is near and
  fight only when struck. Kill them all and the wellspring is free; the city loses 20 relation with the towns present
  and stays away from that wellspring for 4 days.
- Win the city and its wellspring pays your town 4 a day, with no guards and no post.

## Multiplayer

- Wellsprings are shared by every town on the server: the first post holds it.
- Another team's wellspring sits behind its Claim Post on claimed land, so the usual land rules protect it. Only towns
  at war can break each other's posts, so a Peaceful town's wellsprings are safe.
- A city one team holds works its wellspring for that team; other teams can't drive its guards off because it has none
  to fight. Taking it means taking the city.
