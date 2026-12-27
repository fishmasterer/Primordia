# The Influence route

Influence wins rival cities without entering them: they come to you. It follows
`research/civilization-win-routes.md` section 3, with Fable's recommended answers (Feast and Song first, visitors
capped like visible citizens). Code: `core/civ/influence/InfluenceRules` (numbers, tested by `./gradlew influenceTests`)
and `neoforge/civ/influence` (`Influence`, `Visitors`, `Festivals`, `InfluenceData`). Every change goes
through the shared hook `RivalCities.addLoyalty`, tagged MONUMENT, VISITOR, FEAST, SONG or PUSHBACK, so each city's
trait likes or resists it as the Atlas card says. At a city you don't hold they fill its Influence bar and no other
([city-bars.md](city-bars.md)); at one you hold they move its loyalty. Progress shows on the card's Influence line.

## Renown

Players know it as their town's "pull on rival cities": it is on hover over Influence on the town sheet under Your town, and in
`/festival`. Each finished Temple is a landmark (+10), each district +4,
each finished building +1, each town level +3, each point of cheer +2, plus the Renown of every Kindred city you hold.
Rival cities add theirs up the same way. `Influence.of(server, town)` gives the total (the Trade route's Builder check
uses it).

## Every online day

- Each landmark pulls +6 Influence a day from cities within 256 blocks, falling to nothing at 768. Only two count.
- If a rival city near the target has more Renown than your town, your pull there is halved.
- A more renowned rival near a city you hold pulls it away by 3 a day (1 for a Kindred city).
- Each met city in range sends 1 to 3 visitors.

## Visitors

They arrive at the town's edge on the side their city lies, only while a member is within 64 blocks of the Hall, at
most 6 at a time, and they are never saved. A visitor that walks past a Granary or Market, sees a Temple and isn't
hurt goes home impressed: +2 Influence, doubled if you greeted it with a display its species likes (social stance,
then a display key near it). Players can't hurt visitors. A chat line says why one went home unimpressed.

## Festivals

1. **Prepare.** Build a Temple: its lectern is the stage. The table takes 120 food from the town's store and 500
   credits from the fund (a Hearthbound town's first festival is free). Foods in a barrel or chest within 4 blocks of the lectern add
   variety (one of each kind is eaten); a jukebox or note block, a banner, and fireworks during the festival add +2 each.
2. **Invite.** Open the Towns menu (your Hall's Towns button, or a rival city's Hall), pick the city and press
   *Invite to next festival*; the same button withdraws it. `/festival invite` standing in the city still works. Up to
   two guests of honour get the full value; other met cities in range get half.
3. **Hold it** at dusk, standing at the lectern: use the lectern and click *Hold a Feast* or *Hold a Song*, or run
   `/festival feast|song`. A Feast lasts 30 seconds; its stars come from variety (4 foods one star, 6 two, 7 three),
   and variety counts double. A Song is 12 asks over about three minutes: the crowd (and visitors' wish bubbles)
   asks for Call, Dance, Flare or Glow, mostly what the guests' species like; answer with the same display. Your
   body's power for a display widens its window. Half answered is one star, 70% two, 85% three.

Value for a guest of honour: 10 base, +4 a star, extras, variety, and +2 for a Song if your body has a Call. The best
is about +30. Festivals are 2 online days apart. If the host leaves the stage, the festival breaks up with nothing won.

## The Grand Festival and Kindred cities

A city whose Influence bar is at 75 or more that has been a guest of honour twice sends an envoy. Hold a festival with it as the only
guest of honour and score two stars, and it joins that night as Kindred; its banner goes up on your stage. Otherwise
it joins at 100 as usual.

A Kindred city sends a grown migrant to your tribe every 2 online days, up to 6 (when there is room), adds its Renown
to yours, needs no garrison, resists pushback at double strength and pays the lowest tribute.

## Not built yet

Gatecrashers and Victory festivals (they need rival-city raids, from the Force route), the Games and Fair festivals,
banner-mast invitations (vehicles), and Kindred cities building in your palette.
