# Your body over the hotbar

Once you have hatched, Minecraft's hearts, hunger shanks, armour and air bubbles are gone. Over the DNA strand lies your own creature instead: its real head at
the left, its coat and marking along the trunk, its real tail at the right. Only the picture is new. Health, food, saturation, armour, absorption and every
effect are still Minecraft's, so foods, potions and other mods work as before. An unhatched player, and whoever turns `bodyBar` off in the client settings, has
Minecraft's own. What you ride still shows its hearts.

| You see | It is |
|---|---|
| Hide from the head on | Health. One vertebra is a heart, so a stronger body has more and shorter ones. Where the hide ends the bones are bare |
| Raw flesh at the torn edge | What the last blow took |
| A heart that beats in the ribs, and heavy eyes | A quarter of the health or less |
| A gold band over the hide | Absorption |
| The belly | Hunger: one morsel for two points, green for plants, red for meat, grey for what this body can hardly use. It sags when full |
| Fat under the belly | Saturation: you are not getting hungry yet |
| Pale morsels | What the food in your hand would do for *this* body |
| Plates along the back | Armour, one for two points, in the make and metal of each piece you wear. Cracked: that piece is nearly through. Plates in the colour of its marking are its own hide |
| Green veins, black rot, rime, embers | Poison, wither, freezing, fire |
| A light that runs along it | Regeneration |
| Bubbles over the back | Air |

The face is alive: it blinks, squints at a blow, is glad of food and shuts its eyes when you are down.

## Where it is

- `core/body/BodyBar`: paints it from a `State`, without the game, at two dots to a GUI pixel. `BodyEnds` cuts the head and the tail from the body's own mesh,
  `Meals` remembers what was eaten, `core/look/CoatStrip` lays the real coat along it.
- `neoforge/client/BodyHud`: fills in the `State` and draws the layer. It keeps `leftHeight` and `rightHeight` true for other mods. Its place is the 182 pixels over
  the hotbar; right of that are the abilities.
- `./gradlew bodyBarSheet -Pout=/tmp/bars` draws it in many states. `./gradlew bodyBarTests` checks that every half heart and every point of hunger can be seen.
