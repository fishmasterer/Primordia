# The galaxy map

`client/GalaxyMapScreen` draws one galaxy, seen from near or far, and keeps the camera. What lies over it depends on where the camera is.

- **Out among the stars** (`client/GalaxyPage`): the whole window is the map, in the Atlas's style (`AtlasMarks`). Top left, the squares of your stars and the empires you have met. Top right, what presses and who is
  about: calls, colonies under threat, teammates, the best price today, hunts, and Empires and news. Bottom, two lines on the picked star, what to light (`core/galaxy/MapLight`), Crossing, and Come closer.
- **The Crossing board** (`client/CrossingPage`, docs/crossing.md): opened by the word Crossing, in the page's place.
- **Beside a star**: the side panel, with the buttons that fly there and hail. `GalaxyMapScreen.closer` is the one way in: whatever shows a star from near opens there.

Rules:
- The squares are `SpaceGoals.stars`, the same count as the goal "Hold four stars". An ally's star is in the ally's colour. `voyage/NationMap` sends them under `Nation`, with your worlds' levels and where your spice goes.
- Your own stars are gold on your own map, whatever colour your town has to others.
- A name shows a bar only for a way that is above 0. Force belongs to one star. Trade and Influence are filled with an empire as a whole, so they show at its star nearest to yours, and at the picked one.
- The Trade Post that pays best today is marked in gold ("Pays 320 for Emberpepper") and named at the top right, where a click shows it. It is where the whole hold brings most, or with no spice aboard, what waits in your colonies (`core/voyage/BestPost`). Only prices you could know count: of the spices your colonies give, and those you saw at a post today, or ever with a Price Radio. Posts at war with you, and stars not on your map, are left out.
- A star with the headquarters of an empire you have met flies a flag in that empire's colour, and its name says whether that is a station or a city. The foot, the side panel and the star's card name the world it is on or beside, once the star is charted. An empire you haven't met has no mark (`StarCards.empire` sends `Hq` and `HqAt` only for those you have).
- What to light never moves the view. Names of stars that matter to nobody are left out from far off.
- The dotted red circle is where the Gloam's space begins; it goes once your town has lit the Kiln.
- Pictures: `./gradlew runClient -Pshots=galaxy`, at most once a release.
