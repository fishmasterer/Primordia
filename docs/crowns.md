# The crowns

A crown is an ending of a stage. This page covers the **King of creatures**. It is built in steps; what is listed under "Built" is in the game.

## Built

- **The lands.** Twelve Overworld lands count (`core/crown/Crown.Land`, the same names as `ApexDesigns.Lair`). Apexes of the Nether and of other planets don't. Each land has a step, `HOME`, `HARD`, `FAR` or `DEEP`; change a land's step there and the page, the maps and the skulls follow.
- **The tally.** `CreatureProgress.Hunts` keeps, for each player, the lands dealt with and which way: `befriended` or `defeated`. The first way stands. A land from a save made before the crowns is only `dealt`, and counts all the same. The fields are optional, so old saves load.
- **The crown.** `Crowns.check` gives it when all twelve are dealt with while the player is still a Creature (`Crowns.open`). The mix of ways picks one of three (`StageGoals.style`): Kindred, Adaptive or Hunter. It is kept in later stages.
- **The Journal page** (`JournalScreen`, Crown) shows each land with its state, its step and what the body lacks to go there. The server makes the page (`Crowns.page`), the client only draws it.
- **What closes it.** Only a Totem of their own, or moving on with their team's tribe. So the Totem's screen says how many apexes are dealt with and asks for a second press (`FoundScreen`), and a team's tribe waits until they join it on the Journal's page, which warns the same way (`TeamStages.follow`, `Crowns.join`). Who has won the crown reads no warning and moves on with the team at once. The status screen shows how far the crown is.
- **The roll of kings.** `KingsData` (`primordia_kings`) keeps the world's kings in order, with their crown and the day. The Journal's page shows it, the first marked. The others online are told of a new king.
- **The crest.** A king wears a crest on the head: a wreath (Kindred), a gold crown (Adaptive) or a crown of fangs (Hunter), made by `core/anim/CrownMesh` for the head box that is really drawn. It does nothing, and goes on and off on the Journal's page. The King of the world's crown goes in its place while they wear it ([conquest](conquest.md)). Look at all four with `CrownSheet` (a main class of the core tests).
- **A king's right.** No wild creature of the home world attacks a king first, unless its species is Hostile to them (`Crowns.spares`). Apexes still do, and so do monsters.
- **The title.** A king's name reads "Fern the King" in chat, over their head and "Fern, King of creatures" in the player list (`Crowns.register`), in every later stage.
- **Maps at the Nest.** After the first apex, a Creature within 16 blocks of their own Nest asks there for the map to any land not dealt with (`Crowns.askMap`). The first map of all leads to the nearest home land (`StageGoals.FIRST_MAP_HOME`). Every map leads a walk away, never to where they stand. How they look: [lair maps](lair-maps.md).
- **Water and caves.** The reef needs a body that breathes water, the caves one that breathes air. Who can't go to the reef gets Gill slits at the Nest for DNA (`Crown.OFFER_DNA`).
- **Whose friend you must be** before an apex can be calmed: `ApexKin` gives the species that really live round its lair, in water and underground too.

## The arena world

Every challenge is fought in an arena of its own, made for it and gone afterwards. `neoforge/arena` follows the [battlefields](battlefields.md); the ground is `core/arena` ([arenas](arenas.md)); the numbers are `core/crown/ArenaRules`. Operators can look at one with `/primordia arena visit <land>`, and `leave`.

| Piece | What it does |
|---|---|
| `Arenas` | The challenges going on: asks, brings everyone, runs the fight, takes everyone home |
| `Arena` | One challenge, and what a handler works with: places, blocks, players, packs, the apex |
| `ArenaHandler` | Runs an arena's things. Set with `Arenas.handledBy`; one is made for each challenge |
| `ArenaWorld`, `ArenaLevel`, `ArenaChunks` | One world, `primordia:arena`, with a row of arenas 2,048 blocks apart, each with its own biome. It opens for the first challenge and closes 30 seconds after the last person leaves. Always noon, never rain |
| `ArenaPacks` | The companions that come along |
| `ArenaGuard` | What an arena never does to anyone |

- **Going.** The ground is made while everyone waits where they stand, then all are brought there. After 3 seconds, in which nobody can be hurt, the fight begins. It lasts 15 minutes at most.
- **Coming back.** To the very spot, by the same `FieldTrip` as a battlefield's, kept on the player. Logging out, being taken elsewhere, or 30 seconds past the edge ends it for that player, and counts as lost. When the server stops everyone goes home before the world is saved. After a crash they log in where they came from.
- **Nobody dies.** Whoever would is downed as anywhere if a teammate can still get them up, and else is taken home. When all are down it is lost. Who loses waits 2 minutes.
- **Nothing is lost.** What is thrown away goes back into the pack; no command, pearl or teleport leads in.
- **The pack.** A companion never leaves the world. It waits unseen where it stood (`CreatureEntity.away`, never saved), and a copy fights for it (`standFor`, as a hero's on a battlefield). So a crash can neither lose nor double one. A copy is never saved, can't leave the arena, isn't on the roster, and has an empty pouch; what it is given there goes to its owner. Its health and bond go to the companion afterwards, and one that fell comes home with a quarter of its health. Alone you bring three, two players two each, three or four one each.
- **The ground** changes only through `Arena.change`. Block and fluid ticks are never scheduled, so water and sand stay where they are put. Only `Arena.place` brings in creatures and falling blocks.
- **At most 4** challenges at once (`apexArenas` in the server config).

A fight from the Test menu (`TestFights`, `Arena.test`) uses the same arena, and counts for nothing ([test tools](test-tools.md#fights-in-the-apexes-arenas)).

## At the lair

The apex of a lair in the Overworld is a presence (`CreatureEntity.presence`): it can be found and walked up to, but it harms nobody, and nothing hurts, moves or calms it. So it never has to come back. The Nether's and the planets' apexes fight where they are, as before. Nobody builds or breaks blocks in the ring round one. Whoever is in a pit or a tunnel under its floor can still dig, so nobody is shut in, and claimed land there keeps its owner's rules.

It has a home there (`docs/apex-homes.md`): what stands round its ring, its bed, its air, and the way it lives in it.

| Piece | What it does |
|---|---|
| `Gates` | Those who gather at a lair: who comes, with which companions, to fight or to befriend, and who is ready. It checks everything `GateScreen` asks for |
| `GatheringPayload`, `GatheringAnswerPayload` | A `core/arena/Gathering` to each of them, and their answers back. It is sent only when something changed |
| `GateClient` | Opens, refreshes and closes the screen; the key held to leave an arena |
| `Challenges` | The apex in its arena, and who has dealt with it when it is over |

- **Coming along.** Right-click the apex. Teammates within 32 blocks can be asked, and join by right-clicking it too. The first to come chooses; when they leave, the next does. Any change (somebody comes or goes, fight or befriend) asks everyone to be ready again.
- **Who can't.** Each reason is a key under `primordia.ui.gate.stop`. Somebody past the Creature stage goes alone. A friend of the apex never comes along against it; it greets them. Befriending needs the first of them to be Allied with a species of the land. A land once beaten can't be befriended.
- **No room.** With every arena in use they stand in line, and the screen says how many groups are ahead.
- **The apex there** is made fresh from the lair's design, at full health, with more of it for a larger group (`ArenaRules.health`). It is worked out at the lair whose friend each of them is, because the arena is a biome of its own (`Challenges.Challenge`).
- **Beaten:** everyone still there who did at least a quarter of an even share of the harm, with their pack (`ArenaRules.shared`). Beaten again, it pays a little once a day.
- **Befriended:** whoever won their share of the trial's rows and is Allied with enough species of its land themselves: one, two in the hard lands, and all of them in the far and deep ones (`Crown.Step`). If anyone strikes it, it becomes a fight for all; spikes it runs into don't count.
- **The trial** (`Trial`, numbers in `TrialRules` and `Crown.Step.trial`). The apex attacks one player for a bout, with its usual moves. Then it turns to them and shows a row of moods, and the next bout is for the next player. Only the one it tests can answer, within 12 blocks and in its sight.

| | Home | Hard | Far | Deep |
|---|---|---|---|---|
| Attacks in a bout | 2 | 3 | 4 | 4 |
| Moods in a row, seconds for each | 1, 6 s | 2, 5 s | 3, 4.5 s | 3, 4 s |
| Clean rows to win, for one player | 6 | 6 | 6 | 7 |
| Failed rows running that lose it | 3 | 3 | 4 | 4 |

  Trust is counted in rows. A clean row is worth 0.85 to 1.25 by how the displays compare with its own, companions' help included. It is worth less if the apex made fewer attacks than it should, so hiding wins little; until it has made one the bout goes on, and they are told to come out. A slip costs a quarter of a row, a light blow half, a heavy one a whole one, and going down a whole one. A blow held off with a brace, parry or shield costs nothing. Its favourite food is worth half a row, twice at most. A larger group needs as much more trust as the apex has more health in a fight. Its phases come at a third and two thirds of the trust. It asks only for displays the player's body can do.
- **Leaving.** Hold Backspace (`key.primordia.leave_arena`). After a win everyone may stay for 30 seconds.
- **Only what is a Creature's.** `core/crown/ArenaBody`: a tier IV part counts as tier III, a made weapon above tier I does nothing, and a body more complex than its own DNA allows is cut to it. It holds for what a friend handed over too.
- **Steps.** `Crown.Step` holds what each step of land makes of its apex: health, attack, moves in a row, rests, held swings, when its signature starts, and how it comes on. They are set with `FightModel` for a grown body with no gear and three companions (`FightModel.bare`): a heavy blow takes about 33, 42, 54 and 66% of its health. A held swing lands half a second late; nothing ever lands early. No blow takes more than 85% of anyone's whole health.
- **Coming on** (`BossPhases.comesOn`, run by `CombatState.comeOn`). What made every step as forgiving as the first was that one walk backwards cleared every close blow, whatever it would have cost. So the apex of a harder land comes on while it winds up a close blow in front of it (snap, crunch, gore sweep, swipes, cleave, hammer, whirl, snare, rake): after whoever it aims at until its aim locks, and from then on straight ahead. It stops half a block short of them. No wind-up is shorter for it, and the glint comes when it did.

| | Home | Hard | Far | Deep |
|---|---|---|---|---|
| Comes on, blocks a second (a walk is 4.3, a sprint 5.6) | stands | 2.6 | 4 | 4.8 |
| A walk straight back | clears it | clears it, with less to spare | doesn't | doesn't |
| Rests, times the usual | 1.15 | 1 | 0.85 | 0.7 |

  What still clears it in every land: a step out of its line once it glints, a sidestep, a brace or parry of a white glint, and a sprint away begun early. Moves that mark the ground where they will land, waves, rings and charges are as they were.
- **Gear** (`ArenaGear`) helps a little: armour up to iron's 15 (`ArenaBody.ARMOUR`), and Protection not at all. The screen at the gate says what the body and what the gear is worth. Winning with neither armour nor weapon marks the land "by tooth and claw".
- **Potions** are left at the door: effects wait outside (`Arena.atTheDoor`) and potions, golden apples and tipped arrows can't be used. Food works.
- **One revive** for each player in a challenge (`ArenaRules.REVIVES`). Whoever falls again is out of it.
- **From outside,** those at the lair see the apex's health as a bar and hear how it went.

## Tests

`CreatureGameTests` (`everyLandsApexMakesAKing`, `everyApexHasKinThatLiveThere`), `PlanetArenaGameTests` (`lairMapsSuitTheBody`). `ArenaGameTests` goes to an arena and back alone, by logging out, and as a group of two. `ApexGateGameTests`: the presence, who gathers, a fight for two, and befriending. `crownTests` checks the numbers.

## Ships on the home world

Others there may still play the stages before space, so a ship leaves their contests alone (`voyage/HomeLimits`). The home world is the Overworld, the Nether and the End.

- Its weapons hurt only monsters and Corsairs (`ShipTools.mayHurt`): no wild creature, animal, tribe, city, troop, vehicle or player's ship.
- Its bombs never break a block there, whatever `shipWeaponsBreakBlocks` says.
- It brings nobody to a siege: nothing is set down on the ground a siege is on over, and no raiders are called there (`Sieges.over`).
- A creature of another planet can only be set down on land of your own team, unless it is a companion of yours.
- As before the crowns: a ship can't change the home world's climate, shape land there that isn't its town's, or enlarge, alter or end its creatures, and the Lift beam takes no apex.
