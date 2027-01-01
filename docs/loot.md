# After a won fight

What a beaten army leaves, and how its leader chooses from it, as in Mount & Blade II: Bannerlord. Rules: `core/civ/war/LootRules` (how much
there is), `FieldSpoils` (what can be carried) and `CaptiveRules`, tested by `./gradlew civTests`. World side: `neoforge/civ/field/AfterBattle`.
On the screen: `client/WonField` (the scene and the view), `WonScreen` and `TakeScreen`. None of the numbers is playtested.

## What there is

- **Money:** a fifth of the recruit prices of the foes who fell (`MONEY`), dead or knocked out, before the money scale. It goes to the town's
  fund as the fight ends. Those who ran took theirs with them.
- **Captives:** all of the knocked out who live are caught (`docs/captives.md`).
- **Weapons:** one for every 8 beaten, 6 at most, of a tier that fits who carried them, mostly of a kind the leader's body can wear (`CarvingRules.spoils`).
- **Food:** 2 for each who fell (`FOOD`).
- **Goods:** the good the beaten city is known for, one for every 2 who fell (`GOODS`).
- **What a beaten lord carried** (`FieldLedger.carried`): his money is counted with the money found; every kind of goods in his pack lies
  there too, a pile of each (`FieldSpoils.more`), a load apiece like any goods; and those he held are free. They are shown after the beaten
  foes, marked as freed, and those the leader takes along are captives who have already offered to serve (`Captured.serve`), within the same
  room. The others go home. An army without its player takes the money only.
- **Not** from an army made up to try a battle, and between two players only captives change hands, so that nothing is made from nothing.

## With friends

Friends who won a battle together (`docs/battlefields.md`, "Friends") each choose from their own part, on their own screen. `core/civ/war/LootShares` deals each sort
of thing one at a time to whoever is furthest behind their share, the best first, so that all of it is given and nothing twice.

- **The share** is what the troops of theirs who stood on the field were worth, never a head each, and only for those still there at the end. Troops who only waited don't count.
- **The money** is the town's, as always, and isn't split.
- **A lord they fought beside** (`docs/joining-battles.md`) has his part of everything, the money too, by the same measure. It is gone with him.
- **By hand:** the foes a player brought down with their own blows count for that player's weapons and nobody else's. One who came with no troops has those weapon pieces
  at once, and nothing of the rest. So has a friend in a fight on the spot.

## What can be taken

- A player's party takes all that its goods still have room for, up to twice what it can carry (`PartyGoods.loads`, `docs/party-goods.md`): a weapon, 8 food (`FOOD_LOAD`) or one of the good has the room of one
  item that stacks to 64. A party led by a hero takes one of these for each healthy troop. What isn't taken is gone.
- Captives: one for every 2 troops, those the party already had counted too. The others go free.
- **Take all**, and what the screens start with, is the best that fits: weapons, the dearest first, then food, then goods. For captives, the best troops.
- **Whoever never chooses gets that too**: sent home early, killed, logged off, or with the server stopped. The best captives go along as soon as the
  fight ends, and choosing others swaps them, so nobody is missing from both sides in between.
- Captives go to the party, food to its pack, goods to what the party carries, and to the player's bag where that has no room, and weapons to their own (`docs/weapon-parts.md`). A won weapon is
  only brought home. It is put on or salvaged at a Nest, like any other, and sold at a market (`docs/city-prices.md`).

## The scene

- **When:** on a battlefield, when the leader asks to go home after the battle is won. Two seconds after a small fight, on the spot. Only if there is
  anything to choose. Out in the world it closes as soon as the player is hurt.
- **What:** the player before their banner at dusk, their best troops beside them, captives on the left and spoils on the right, on the flattest ground
  near them. All of it exists on that player's screen only: creatures and displays with ids of their own that no server knows, plants taken away for
  the picture and put back after it, and whoever really stands there isn't drawn.
- **The view** glides from all of it to the captives, then to the spoils. It is drawn at about half the player's GUI scale.
- **The screens:** what is there on the left, what is taken on the right, and in the world between them the picked captive, or the spoils on
  the ground. A click picks, the arrow or
  a second click moves one, Shift 5, Ctrl all. Pointing at a weapon compares it with the one
  the player wears for the same way of attacking (`WeaponCompare`, as at a market).
- The choice goes to the server in one message as the last screen closes, and it is held to the same rules there. One that breaks them gets the best load.

Tests: `GarrisonGameTests.aWonFieldIsChosenFrom`, `captivesAreTakenHeldAndSold`, `FriendsGameTests.friendsShareWhatTheyWon`, `CivTests`. Pictures: `./gradlew runClient -Pshots=won`.
