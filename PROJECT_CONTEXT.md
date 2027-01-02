# Primordia: project context (handoff)

Last updated: 28 Dec 2026 (small fixes between the stages; the rule, limits by time played, beads on any armour). Paste or upload this into the Claude Project's knowledge so a new chat starts
with full context. Read `docs/glossary.md` before writing any player-facing text.

## The rule

**Minecraft is the world and your hands. Spore is who you are. Bannerlord is who you lead.**

- Minecraft owns the land, its materials, time, and everything done by hand: mining, crafting, building, farming, exploring.
- Spore owns the self: your body, your species, and how every living thing feels about you.
- Bannerlord owns other people: heroes, troops, lords, cities, wars, and learning by doing.

A new feature passes three tests:

1. **Hands.** Something from Minecraft goes in, and something is left standing in the world. Nothing works from a screen alone.
2. **Self.** Getting stronger comes from the body or from what was learnt. Minecraft's gear is material for the body, never its rival.
3. **People.** Anyone you lead or face follows Bannerlord's rules. A Minecraft trick may never beat them, and a Bannerlord scene
   may never switch the hands off without giving them a job.

Which game is loudest changes by stage: Spore in Tide Pool and Creature, Spore handing over to Bannerlord in Tribe, Bannerlord
in Civilization, Spore again in Space. Minecraft is never the loudest and never absent.

## What it is
A Minecraft Java mod inspired by Spore (no Spore names, art or sounds). Players design a creature, evolve it
with DNA earned in survival, and any body they build walks procedurally. Working title "Primordia" (placeholder).
Design doc: https://claude.ai/artifact/Fw11EbYKpyBbmWn3JuDFKi

## Target and build
- Minecraft 1.21.1, NeoForge 21.1.268, ModDevGradle 2.0.150, Gradle 9.2.1, Java 21.
- Project folder on the owner's Mac: ~/Projects/primordia. The owner tests in Prism Launcher (NeoForge 1.21.1 instance).
- Build: in the cloud workspace (build hosts are allowed in the Default environment). `./gradlew build` → build/libs/primordia-<version>.jar. Core tests: `./gradlew coreTests`.
  In-game tests (headless server): `./gradlew runGameTestServer`.
- CI: `.github/workflows/tests.yml` runs `./gradlew build` (all plain tests, incl. the lang-key check) and `runGameTestServer`, split into six groups that run side by side, on PRs and once a day on main. Wait for the green `test` check before merging: it is green only if every job ended as planned and the groups' reports show each in-game test passed.
  A change that can't affect the in-game tests (pictures, models, client code, plain tests) skips them, and one to a single game test class runs only its tests; anything else runs them all (`.github/ci/plan_tests.py`). A release PR changes the version, so it always gets every test.
  To run a group as CI does: `-PgameTestGroup=2/6`. If one group gets much slower than the rest, download the reports of a run and refresh `src/test/resources/game-test-seconds.txt` with `check_game_tests.py --times`.
  `./gradlew build --configuration-cache` runs the plain tests several at a time, here too.
  A PR with only docs (`*.md`, `docs/`, `tools/`; not `docs/glossary.md`, which a test reads) gets no Tests check and can merge without one. Merges to main are not tested
  again: if main moved a lot since your last push, merge it in and run `./gradlew build` first.
  Push when a piece of work is ready rather than after each commit, since every push to a PR is a run on seven machines at once, and all open PRs share the 20 that GitHub gives.
  The game tests run once, with no retry: a flaky test is a bug to fix at its cause (fixed seeds, no wall-clock or
  tick-order guesses, only the test's own entities and players), never a reason to skip it. `TestPlayers.mock(helper)`
  makes a mock player that leaves when its test is done (vanilla's stay for the whole run).
  `SteadyTests` keeps each tick waiting until all forced chunks (and three round each, in the overworld) are loaded and
  ticking, and gives the arenas and entities a fixed seed, so a slow machine gives the same result as a fast one. A test that
  needs far ground calls `setChunkForced` and can count on it from the next tick. To repeat a CI run, delete `run/world` first.
  To look for flaky tests: `-PgameTests=<regex> -PgameTestRepeat=20`, and `-PgameTestSeed=<n>` for another layout.
- Only some parts of the release run: `SHOT_PARTS=22,23,24` (looks, mob powers, fights in the apexes' arenas; numbers in `DevShots.tick`), and `SHOT_ROWS=29` for the looks from that row on. About 8 minutes here.
- Each release looks at the real client once: `xvfb-run -a -s "-screen 0 1708x960x24" ./gradlew runClient -Pshots=release` goes
  through the galaxy map (all of `-Pshots=galaxy`), the Tide Pool at three sizes and crawling out (`PoolShots`, alone with `-Pshots=pool`), the ready-made vehicles driven and stood on, a Workshop's pad (nobody has seen it drawn yet: go through "To look at" in `docs/vehicles.md` before the release after 0.41.0 goes out), the Test menu, travel between Nests, ranged parts, planet creatures, talks with empires, flying, the body editor, the Shipyard, money, boss fights (a picture every 12 ticks, with each move in the log), a rival city that is played to and besieged (`VehicleShots`), and a ship's rooms and windows.
  What the release itself added is not all in there: put its new screens in `NewShots` (`-Pshots=new`, on flat land; it also walks a big body through a door and up a ladder with the real keys and logs which of the mod's sounds played) and look at a new world with `-Pshots=valley`. Put last release's `primordia-client.toml`
  in `run/config` first, to see that old settings still start the game.
- `-Pshots=live` (`client/LiveShots`) goes on with whatever is asked of it: one client stays up and plays the lines added to the file in `LIVE_CMD` (`/tmp/live/cmd`), such as `world`, `/command`, `shot`, `film`, `press` and `quit`.
  Its doc comment lists them. Never build in the same folder while it runs: it reads its classes from there, and crashes on one that is gone.
- `-Pshots=tour` (`client/TourShots`) is the list of scenes for a release's one run: add yours to `SCENES`, one method each. `SHOT_ONLY=bar,death` plays only those.
- Owed to the release after 0.42.0: a full-size battle, 130 a side with 200 on the field, which nobody has seen drawn yet.
  `-Pshots=battle` fights it second; read "frames a second" in the log for `battle-crowd-*` beside the first battle's 32 a side
  (a machine without a graphics card is slow at both, so compare them), and look at the count of those waiting. Take this line out once it is done.
- Owed to the next release: moving on foot (`docs/movement.md`) has been filmed without the game only. In the real client look at a big and a small body
  going up a ladder, and at the view on stairs from the eyes and from outside. Glide down onto a lake too, and look at the skid and its spray. Walk, sprint, turn and stop with a small body and a big four-legged one, for the momentum and the gallop, go over a two-block ledge, and slide and pounce. Take this line out once it is done.
- The creature editor's looks: `-Pshots=editor` goes through every mode, setting, hour and window size, then clicks about at random
  and logs what threw. The scene is a slice of real blocks chosen in `core/diorama` (`Setting`, `Diorama`, `Backdrop`, `StageLight`,
  `GroundShadow`, all tested without the game) and drawn by `EditorStage`; `EditorStage.draw` works in the screen's own space, with
  the creature's transform passed in. Controls are the hide, bone and cord pieces of `client/ui/Hide` (art: `tools/art/make_ui_hide.py`) round one `Shelf` of part tiles, and the panel's sentences come from
  `core/editor/BodyReading`. Its light is painted per corner, so a new setting is a row in `Setting` and one in `Diorama.makings`.
  What moves in it is worked out without the game and tested in `EditorFeelTests`: `EditorPops` (parts springing out and dropping off, found by
  comparing drafts, so every edit gets it), `EditorCamera`, `PaintWash` and the test pen's `PracticeDummy`. The mouse always picks from where
  parts really are, never from where they are drawn on the way.
- Other screens can use that scenery: `new EditorStage(setting).scene(WIDE | NEST | SHORE)` stands a creature in open country, a Nest or on a
  beach, seen through a lens (`core/diorama/Country`, `NestBed`, drawn by `WideGround`); `dark(true)` makes it a dark shape. Give `draw` a
  view that looks down 7 to 15 degrees. `-Pshots=scenes` pictures them all.
- Controllers, splitscreen and what a new screen needs for them: `docs/controllers.md`.
- Shader packs (Iris): what is drawn differently with one on, and how to look at it: `docs/shader-packs.md`. Anything new in a sky goes through `PackSky`.
- Shader packs (Iris): what is drawn differently with one on, and how to look at it: `docs/shader-packs.md`. Anything new in a sky goes through `PackSky`.
- The creature editor's mouse has its own check: `-Pshots=drag` drags and resizes parts with the game's own mouse input on a plain and a sculpted
  body and logs what each did. What a drag does is `core/editor/PartDrag`, tested on every home body (`EditorDragTests`): new art or a new
  body has to keep each part's boxes its own, and Size, Shape and a drag showing on screen.
- The owner prefers being handed a finished .jar; they don't want to run build scripts or give screen control.
  Chat can't deliver .jar files, so copy jars into ~/Projects (the desktop app's folder access).
- Playtesters (the owner's brother) get builds automatically: after each release, run
  `./gradlew desktopUpdaterJar`, then `tools/play/publish-build.sh hand-over build/libs/primordia-<version>.jar "what's new"`, wait for
  the Release job in the public repo fishmasterer/primordia-builds, and run the same with `publish`. Set `BRANCH` if you may only push
  one branch. Then merge a pull request from that branch there. The jar itself is a file of the GitHub release `v<version>`, never
  in git again (git takes no file over 100 MiB); `latest.txt` names the newest, and `tools/play/Play Primordia.command` gets it on every
  launch. Android phones with the phone pack do the same. What lies in `builds/` since 0.50.0 is a small jar for old copies of
  Play Primordia, which fetches the real one (`docs/phone-pack.md`, "Old copies").

## Status
All four earlier stages are built and on main: Tide Pool, Creature, Tribe and Civilization. Voyage is being built
in the steps of `research/space-stage-plan.md` (project files); step 1 (Launch Pad, ship, flying at home) is 0.25.0; step 2 (star chart, jumps, Hush, hazards, Landing Beacons) is 0.25.1; Selke, Scald, Brumal and drive tuning are 0.25.2. The Ship Editor (hull, drive, tank, bay, two tools, at the Launch Pad) and outposts (Outpost Kit, built with the Town Blueprint, goods sent home each dawn) are 0.25.3. Terraforming (Emitter blocks by an outpost move its land from Barren to Living, shifting the biome and greening the ground) is 0.25.4. Spice, rival empires and the Gloam (Trade Posts, envoys, diplomacy through the relations ledger, war parties, the cordon at the Kiln) are in `docs/empires-and-spice.md`. A town's mood (links, food, homes, work, entertainment, civic objects, safety, parties) sets its daily wealth and work speed, and unhappy citizens protest: `core/civ/mood`, `neoforge/civ/Moods`, `docs/town-mood.md`; a town's anthem, selling and the stage's difficulty: `docs/anthem.md` (`core/civ/Anthem`, `neoforge/civ/Anthems`, world data `primordia_anthems`, `SellBack`); what cities ask of a town: `docs/city-missions.md` (`core/civ/rival/CityMissions`, `CityAsks`, `TraderEscort`, world data `primordia_missions`); scenes citizens act out: `docs/scenes.md` (`core/civ/Scene`, `Scenes`, `neoforge/civ/TownScenes`, `SceneStands`, `data/primordia/scenes`); the Civilization stage's own numbers are in `data/primordia/civ_tuning.json`. The Hall, square and avenues citizens build, a town's look and colour, and how a held city takes them on: `docs/city-look.md` (`TownDress`, `TownDressLayer`, `TownRefits`, `CityLooks`, world data `primordia_city_looks`; the ground is levelled first by `TownGroundLayer`, world data `primordia_town_ground`). Buildings raised to levels 2 and 3: `docs/building-levels.md` (`core/civ/BuildingLevels`). The money of Civilization and Voyage is credits, a balance and never an item: every price goes through `neoforge/money/Money` (world data `primordia_money`). A ship's tools that change a planet (air and heat, ground, colours) are in `docs/planet-tools.md`; whatever paints or shapes a chunk must mark it through `PlanetChanges`, or a prune drops it. The galaxy map (0.27.0) replaces the ringed star chart: about 300 stars worked out from the world seed (`core/galaxy`, nothing about a star is saved but its address), drive range, and charting per town with first-charter credit (`voyage/Galaxies`, world data `primordia_galaxy`), and ships fly between planets in the Deep (`voyage/space`, world data `primordia_deep`, `docs/the-deep.md`). `GalaxyTests` holds a fingerprint of one galaxy: changing the generator moves every world's stars, so don't. The design is https://claude.ai/artifact/QoaraWuDb3yFELXZi8xmwr; phases 1 and 2 are approved. Ships are built from modules in the Shipyard, which replaced the Ship Editor: `docs/shipyard.md` (steps 1 to 4: modules, classes, power in flight, the dry dock, Ship Plans, the hangar, crew rights, empire makers and hulks; step 6: paint by section, and Walk mode, building in first person on a plan the server holds and every builder shares, `neoforge/voyage/Walks`; step 5: rooms inside each ship, docking, and rooms that feel like the flying ship they are in, though they are a world of their own: `docs/ship-interiors.md`). Hails are conversations (a speaker with moods, lines as data in `data/primordia/empire_lines`, first words, memory, and empires that hail the pilot and warn before war: `docs/empires-and-spice.md`, "Talking with empires"). Planets with life fall sick now and then (an epidemic: destroy the sick creatures with the ship before time runs out), and empires offer jobs to raise their worlds, cure planets, fetch creatures, plants or spice and escort their ships (`docs/empires-and-spice.md`, "Jobs" and "Sick planets"). At the Kiln the Forgeheart speaks to a town that rekindles it and gives the Kindling, 42 uses of raising a planet to Living (`docs/empires-and-spice.md`, "What waits at the Kiln"; Spore parity, project folder `handoff/spore-parity`). Relics lie on the planets in sets of five (`docs/relics.md`). A town may keep one Living planet as a sanctuary for creatures of other worlds (`voyage/Sanctuaries`, world data `primordia_sanctuaries`, `docs/young-worlds.md`). Ship fights (boarding design, project folder `handoff/shipyard-parts/boarding`) live in `core/voyage/fight`: a ship's kind (`ShipKind`, after Spore's) and Spore's money drop from downed ships (`DropRules`, `docs/shipyard.md`); an AI ship with its engines out and shield down is adrift and offers terms, and the team that stopped it holds the claim (`AdriftRules`, kept only on the ship, never saved); the claiming team can board it, its rooms drawn in a hostile plot that is never saved (`BoardRules`, `voyage/Boarding`, `docs/ship-interiors.md`), where its crew and captain fight back and nobody dies (`CrewPlan`, `voyage/PrizeCrew`, `CloseRules`). Envoy favours and stocking planets with life are planned next (project file `research/voyage.md`). Planets can now be made while the server runs, from a recipe and with no data pack (0.26.8): `docs/runtime-planets.md`. The planets of every star without a planet file can be read from orbit and landed on, by flying down or from the map (`core/galaxy/StarPlanets`, `voyage/Landings`). Their land, blocks, rocks and plants are rolled and quality-checked in `core/planetgen`: `docs/generated-planets.md`. Between the big things lie small finds underfoot, a hazard meter eased by pods and by being shut in, and a compass strip: `docs/small-finds.md`. On the home world's new land lie home finds (bone fields, empty nests, crashed ships, giant's bone heaps), one to a 320-block cell, each with a share for every player once: `core/home`, `neoforge/home`, world data `primordia_home_finds`, `docs/home-finds.md`. A tribe world's camps (P5-a) are a record by planet (`core/galaxy/people`, world data `primordia_planet_peoples`) that the camp's blocks and members show, with a mood toward each team made of memories (P5-b: gifts, needs, trade, raids, rewards): `docs/planet-peoples.md`. City and nation worlds (P6-a) keep their cities, nations, wars and space program in the same record, and a team deals with them on foot (P6-b: gate, chief, market, requests, peace, assault and tribute, `CityDeals`, `CityVisits`). A Monolith (`UpliftRules`, `voyage/people/Monoliths`) raises a camp or a city to space, and a people that gets there founds a saved empire (`voyage/YoungEmpires`). Water is a planet's third gauge beside air and heat (`docs/colonies.md`, "Water"): `Climate`, `WaterRules`, `SideEffect` and `Marks` in core; `Climates`, `PlanetRain` and `Seas` in the game, and seas only move in land not yet made. The version is `mod_version` in `gradle.properties`; release notes
are in the merged pull requests.

| Stage | Built | Played in a real client |
| --- | --- | --- |
| Tide Pool | Spawnling, Drift Food, micro-swimmers, Swim Editor, crawling ashore | Not yet |
| Creature | 83 parts, editor, diet, abilities, social stance, standing, pack and bond, a working Nest (0.28.0: five levels with goals, residents in seven roles, needs, Stores, raids with warning, screens under five tabs; `docs/nest.md`), migration, alphas, apex, giants, Daily Instincts, play style, Nether life | Parts of it, at several releases |
| Tribe | Totem, kin, roles, huts, food, rival tribes befriended by music (three instruments) or conquered, a carving on the Totem for each one won, tribe marks | Not yet |
| Civilization | Town Hall, goods, streets and buildings, jobs, vehicles, rival cities won by influence, trade or force, charters, Unity Spire, Star Core | Partly, at 0.35.0 (`-Pshots=civ`): screens, streets and buildings, two rival cities, vehicles standing; not sieges, grand acts, levels 2 and 3, or vehicles on the move |

Shared across stages: one UI kit with a skin per stage (`docs/ui-kit.md`), one journal, one goal tracker on the HUD,
two currencies (DNA is what a body grows with, in every stage; credits, from the Tribe stage on, buy goods, troops and ships), one sheet of 15 skills
under five attributes for players and heroes alike, a lineage mark from every stage into the next (all of them, with everything each stage gave, are on the Journal's
Your past page: `core/lineage/YourPast`), one word for how anyone sees you (standing, in five bands: `docs/glossary.md`), land claims and the world clock.

A player who dies leaves their old bones, which keep what they carried until they dig them up (`docs/old-bones.md`, `neoforge/remains/OldBones`, player data `old_bones`).
Hearts, hunger and armour are Minecraft's own icons in our colours (`docs/hearts.md`, `client/HeartsHud`), and a hatched player's death is a scene of its own
(`docs/death-scene.md`, `client/death`). The numbers stay Minecraft's.

The Journal's Your records page has numbers of every stage (`docs/records.md`, `core/journal/LifeStats`, `neoforge/progress/PlayerStats`).

The Journal's Catalogue (`docs/catalogue.md`) reads what the other systems keep and writes down only what they
don't: ships, vehicles, outfits and buildings a player came near.

What a body is to the seat it sits in (fit, hands, senses, wrecks), for vehicles and ships alike: `core/craft`, described in `docs/vehicles.md` and `docs/shipyard.md`, "Built around your body".

Ties to vanilla Minecraft (menu setting, c: tags, smelting, redstone, chest finds, the wandering trader, ship keys): `docs/vanilla-ties.md`.
Minecraft's monsters read a player's body (size, parts, health against their own): `docs/monsters.md`, `core/wild/MonsterSight`, `neoforge/vanilla/MonsterReads`, setting `monstersReadBodies`.
Its villagers do too: a herd that fears hunters, with Minecraft's own reputation shown as standing: `docs/villagers.md`, `core/people/Villagers`, `neoforge/vanilla/VillagerPeople`, setting `villagersReadBodies`. `core/people/Chain` says who is prey to whom between any two peoples. What they ask of a player: `core/people/VillagerNeeds`, `neoforge/vanilla/VillagerAsks`, sharing `neoforge/civ/rival/GapAsks` with the cities' and the camps' asks.
Its pillagers are the hunting side of the same kind: patrols and outposts hold back from a body too big for them and respect whoever beats their captain: `docs/pillagers.md`, `core/people/Pillagers`, `neoforge/vanilla/PillagerPeople`, setting `pillagersReadBodies`. What a player earned with them is in the player's persisted data (`primordia_pillagers`).
Bridges borrowed from other mods (vanilla prey, wolves and foxes, grazing, c: biome tags, and more as they are built): `docs/vanilla-bridges.md`.

With no tool in hand a player's body does a tool's work by its parts (the `"work"` list of a part file): `docs/body-work.md`, `core/work/BodyWork`,
`neoforge/form/BareWork`. Its Lunge and Heavy move fell trees, crack stone and reap (`WorkMoves`, `WorkStrikes`), and grazing mouths eat grass (`Grazing`, `Grazes`).

Adventures (`docs/adventures.md`) are data-driven missions on foot, taken as an empire's job or found at a relic site. Each site is a closed ruin with three ways in (`core/voyage/adventure/Way`, `SitePlan`, `SitePieces`, `neoforge/voyage/AdventureWays`).

The Atlas is a painted map of the land a town has explored (`docs/atlas.md`, `core/civ/rival/AtlasLand` and `AtlasPainter`, `neoforge/civ/rival/AtlasLands`, world data `primordia_atlas_land`). Every city runs on one sheet of Food, Order, Garrison and Militia; rival garrisons are squads: `docs/city-sheet.md`. Cities make, use and trade real stock, and prices follow it: `docs/city-prices.md` (world data `primordia_city_markets`; ask `CityMarket`, move stock with `Markets.move`).

Rival cities stand in civilizations of two or three under one ruler (`docs/civilizations.md`, world data `primordia_civilizations`). Ask `Civilizations.seat` which city speaks for another; never assume a city stands alone.

Big rival cities (`docs/big-cities.md`, `core/civ/CityShape` and `BigCityBuilder`) come in six plans, none of them square. No city is built on one yet, but each saves the ground it has (`CityGround`). Ask `RivalCity.beyond` and `reach` how far a city goes, never `RivalCityLayout.footprint`.

The ending of the Creature stage is the King of creatures: the apex of each of the twelve lands beaten or befriended (`docs/crowns.md`, `core/crown/Crown`, `neoforge/progress/Crowns`). An Overworld apex can't be fought at its lair: right-clicking it opens the gate to its arena (`neoforge/arena/Gates`, `Challenges`).

Beaten foes are taken captive, kept beside the troops, taken in or sold (`docs/captives.md`, `core/civ/war/Captives`); what a won fight brings and its screen are `docs/loot.md`; what a party carries for its leader is `docs/party-goods.md`.
Heroes are kin and companions with the same 15 skills as their player, kept apart from troops (`docs/heroes.md`, `neoforge/civ/hero/Heroes`, world data `primordia_heroes`).
What players and heroes learn is on one sheet each (`docs/skills.md`, `core/skill/Sheet`, `neoforge/skill/Skills`, world data `primordia_skills`).

Rival sides go to war and make peace by themselves (`docs/wars.md`, `core/civ/rival/WarRules` and `Wars`, `neoforge/civ/war/RealmWars`, world data `primordia_realm_wars`); ask `RealmWars.atWar` whether two cities' sides are at war and tell `RealmWars.count` what one lost to the other. Rival lords gather armies to besiege (`docs/lord-armies.md`, `core/civ/war/ArmyRules`, `neoforge/civ/war/LordArmies`, world data `primordia_lord_armies`). Each rival city's lord or ruler is a saved person who can fall in battle and be followed by an heir (`docs/leaders.md`, `core/civ/roam/Leader`, `neoforge/civ/war/Leaders`, world data `primordia_leaders`); ask `Leaders.of(server, city)` for name and look seeds. Lords and robbers travel the roads by themselves, each always with a purpose (`docs/roaming-parties.md`, `core/civ/roam`, `neoforge/civ/war/Roamers`, world data `primordia_roamers`). A new kind of party that travels goes there, and fights nobody sees use `core/civ/war/UnseenFight`. A town of players with its allies is a side too (`docs/town-wars.md`, `TownSides`, `TownWarRules`, world data `primordia_town_sides`): `RealmWars.side` of a town or a held city is its players' side, and `RealmWars.atWar` is false while such a war stands still or has not begun.

Battlefields for field battles are made in `core/field` and `neoforge/civ/field`: `docs/battlefields.md`. A player's army that meets a hostile rival city's on the map (`neoforge/civ/field/Meetings`) goes there, or fights where it stands if either is small. Or the player sends it to fight without them (`SentTroops`, one call for any two `FieldForce`s), settled at once. Operators can also go with `/primordia battlefield fight`.
Who fights there and how is `core/battle` (`docs/battle-ai.md`): commander, groups, soldiers. Pure, and it moves nobody: the game moves bodies and deals blows.

A world starts with three free tribes and two sleeping villages (`docs/early-peoples.md`, world data `primordia_early_peoples`). One more tribe lives on the sea floor and one in the caves (`docs/low-tribes.md`), each with Meeting Stones on dry land to trade at (`MeetingStones`, world data `primordia_meeting_stones`): ask a tribe's `dwelling()` before you take its camp for dry land. Any loop over all
rival tribes must skip the free ones (`RivalTribe.isFree`); any loop where cities act on each other must skip the sleeping (`EarlyCities.asleep`).
What a creature did to them is in `primordia_creature_deeds`; tribe contracts (`civ/rival/TribeContracts`) are in `primordia_contracts`.
One free city stands on the sea floor and one in the caves (`docs/low-cities.md`, `neoforge/civ/rival/LowCities`): any loop where cities march, trade by road or need open ground must skip what `LowCities.is` says yes to. They trade with the land through a door each (`docs/doors.md`, `neoforge/civ/rival/Doors`): a new good goes at the end of `RivalCityRules.GOODS`, and into `LayerGoods` if only one home makes it.
Each rival city has two or three free tribes that belong to it, feed it and go with it (`docs/villages.md`, `neoforge/tribe/Villages`, world data `primordia_villages`). For free tribes that belong to nobody ask `Villages.onTheirOwn`.
What happens on the roads near a rival city is felt in it (`docs/city-safety.md`, `neoforge/civ/rival/Safety`): call `Safety.robbed` or `Safety.beaten` where somebody robs or beats robbers, and ask `Safety.of` for the number.

Where a creature or a people is at home (land, water, underground, air) is its `Dwelling`: `docs/dwellings.md`. Creatures live by it; a world has one
tribe of the sea and one of the caves and no such city yet, and anything that puts or moves a people by dry land asks `dwelling().buildable()` first, and every copy of their records keeps it.

Roads between a town and its cities, and Waystations that grow, and the roads civilizations build by themselves: `docs/roads.md`. The same town
crew does the Shaper's Hall's landshaping: `docs/landshaping.md`. Ships and towns move ground through one place, `voyage/Sculpting`.

In-world ways beside the Tribe and Civilization screens (an egg on the Totem, tools on kin, a crafted Hut Stake, items on the Hall, a cake for a party) and hand-built buildings that count as town buildings: `docs/in-world-actions.md`. A screen button and its in-world way go through the same code and price.

The galaxy map: `docs/galaxy-map.md`. The Crossing board on the galaxy map says what the trip to the Kiln would be like now (`docs/crossing.md`): whoever changes a rule of that trip changes its line.

Captain's gear (`docs/captains-gear.md`) is worn on foot in three slots beside armour; weapons on foot are body parts.

Weapons for the arms (`docs/weapon-parts.md`, `core/weapon`, `neoforge/weapon`) are made of four pieces in the editor's Shape view (`client/editor/ShapeScreen`),
won from raiders and rival chiefs, and taken apart to learn from. Saved per player in `primordia_weapons`. Pictures: `-Pshots=shape`, or all pieces without the game: `./gradlew weaponSheet`.
What a part's tier and a pair of arms add to a Heavy move or mob power: `docs/move-power.md` (`core/part/MovePower`).
Championships (`docs/championships.md`, `core/contest`, `neoforge/contest`): three bouts at the Totem for a weapon on show. Saved per chief in `primordia_contests`.

Tests: the plain core suites run in `./gradlew build` (see `build.gradle` for the list), and about 400 game tests
run with `./gradlew runGameTestServer`. Both run in CI on every pull request.

Cohesion work in progress (design: https://claude.ai/artifact/KTAyCU5TWdoUDxrmPphxdT): one glossary, one colour per
path, one message helper, one relationship bar, the journal as the one book, fewer keys, merged twin items and a
recap card at each stage change.

## Architecture (key decisions)
- `dev.primordia.core` has **no Minecraft imports**: genome, stats, validator, edits, gait planner, foot cycle,
  two-bone IK, rig (terrain fit, crouch, bend, bob), box mesher. Tested with `CoreTests` (main-based runner).
- `dev.primordia.neoforge`: entity, Nest block, codecs, datapack part loader, player data attachment,
  payloads, renderer, editor screen, game tests.
- Genome = spine segments + part placements + paint; stats are always recomputed server-side, never stored.
- Parts are data-driven: `data/<ns>/parts/*.json` (slot, complexity, cost, stats, abilities, reach).
  Shapes come from the slot (`BodyMesher`); per-part shapes could become an optional JSON field.
- **You play as your creature** (owner's decision, 15 Dec 2026). The player's genome is a data attachment
  (`PlayerForm`), synced with `SyncFormPayload`; the player renders as the box mesh; stats are attribute
  modifiers (`Forms`). Befriended wild creatures (`CreatureEntity`) are the pack, up to 3.
- Rendering: creatures are oriented boxes generated every frame; F3+B shows the rig.
- Stuck bosses: wild alphas, giants and apexes never walk, charge or get knocked over a drop deeper than 3 blocks, leap
  out of holes up to 12 deep, break thin walls when shut in, and after 20 seconds with no way to their target go back to
  their lair at full health (`core/companion/BossStuck`, `neoforge/entity/BossUnstick`). New boss spawns go through
  `progress/LairSites.settle`, which picks ground they fit on and saves the lair.
- Siege engines (`core/civ/war/EngineRules`, `neoforge/civ/war/CityEngines`): a walled city's ballistae, catapults and
  fire pots are display entities, never blocks, and each is worked by one of the city's own people. Counts follow the
  city's size and trait only. What is hit or knocked out is saved with the siege; crews mend it before the assault. Towns hang the
  same engines on Guard Posts (`TownEngines`). All shots go through `EngineShots`, which marks them before they land.
  A town's vehicle beaten in a siege or raid is knocked out and towed home (`vehicle/KnockOuts`), elsewhere wrecked.
- Empires' own ships are `Voids.CorsairEntity`s of the type `empire_ship` (`corsair()` is false, `empire()` names whose);
  `voyage/EmpireFleets` makes them near players and never saves them. Anything that fires by itself asks `hostileTo(player)`.
- An empire's own cities are a planet people's cities (`PlanetPeoplesData`) that `voyage/people/EmpireCities` founds and `voyage/StarWars` ties to who
  holds the star. Every way a star passes to a town goes through `EmpireRealms.give`, which hands the cities over.
- What Spore reads the player's level for goes through `core/voyage/fight/RankScale` with `Deeds.rankAround(player)` (the highest rank of
  the town's members in the same world) or `Deeds.topRank`. Don't scale a fight by ring, party size or ship.
- `Climate.water()` is what a planet shows; `ownWater()` is what is saved. Only air and heat set a level.
- How hostile a server is, is one setting, `hostility` (`core/team/Hostility`): CO_OP (default), RIVALS (packs may fight other
  players' packs) or WAR (and towns may war). Read `PrimordiaConfig.creaturePvp()` and `townWar()`, never the old switches,
  which only stay so older configs keep working. The server's own PvP is never changed; a mismatch is logged at start-up.
- Wars between player towns (setting `hostility = "WAR"`, off by default): `docs/player-wars.md`. Ask `TownWars.between`, never the ledger's stance.
- Grand acts (`docs/grand-acts.md`, `core/civ/act`, `neoforge/civ/act/GrandActs`, `neoforge/civ/war/SiegeActs`): Spore's super weapons, called from
  anywhere on a city no town holds. In the town's own siege an act waits, saved, until `SiegeActs.fall` finds the siege being fought. A last act only ever takes cities no town holds.
- A town's big moments (`docs/city-moments.md`, `core/moment/LightRing`, `core/moment/CityBeats`, `neoforge/civ/rival/CityMoments`): the ring of light, the card,
  and the scenes for a city won or lost. They only look on: the city is won and saved first. Reuse `RingPayload.run` and `MomentCard` for a new moment.
- Sieges (`docs/sieges.md`, `core/civ/war/AssaultRules`, `neoforge/civ/war/Storm`): a rival city no other town holds is stormed on the town's
  own signal, with gate health, and creatures that climb the wall or ram the gate by their own parts (`core/part/SiegeBody`, `Climbs`, `Charges`), and won once every defender is down or has run (`Assault`, `core/civ/war/AssaultEnd`, `core/battle/Nerves`). Its troops form up first, hear their leader (`StormOrders`, sent by `Fields.order` and `Storm.order`) and work the engines (`EngineCrews`). A war between towns keeps `SiegeRules`' night. Anything new in a siege asks `Storm.on` which it is.
- War parties (`Sieges.inParty`, `SiegeCamp`, `Sortie`): four vehicles with a siege job or plating count in a siege (three in a war
  between towns), first come. The camp at the War Banner builds them (saved with the siege); before the siege opens the engines' crews shoot at
  vehicles and at what the camp builds only. Anything new that a vehicle does in a siege asks `Sieges.inParty` first. The city's war wagon is a
  townless `VehicleEntity` with a `sortie` city, and is discarded when its night is over or the world closed on it.
- Preaching (`docs/preaching.md`, `core/civ/vehicle/PreachRules`, `neoforge/civ/vehicle/Preaching`): crewed horns and stages win a rival city's
  citizens over into the Influence bar, never a player town's. A town's vehicles are limited by the cities it holds (`FleetRules`).
  A set for a crowd (`PreachSets`, `PreachSongs`) and the Tribe's performances share one server clock for the rhythm game, `neoforge/rhythm/Songs`.
- Song match (`docs/song-match.md`, `core/tribe/SongMatchRules`, `neoforge/tribe/SongMatches`): two players play the same song at a Totem, for fun or for a wager.
  Stakes are only ever moved by `neoforge/tribe/Wagers`, whose order of writing files keeps a crash from losing or copying anything.
- Crew orders (`docs/vehicle-orders.md`, `core/civ/vehicle/ErrandRules`, `neoforge/civ/vehicle/Errands`): guards take a vehicle to a city or a
  wellspring by themselves, driving while seen and arriving in the time the road takes when not.
- Rival cities acting (`docs/rivals-act.md`, `core/civ/rival/RivalAims`, `neoforge/civ/rival/RivalMinds`): they score the sides in reach and raid,
  preach or trade by their leaning. Anything new a rival does to a town asks `RivalMinds.on` first, so nothing happens to one that is offline.
- Wellsprings (`docs/wellsprings.md`, `core/civ/WellspringRules`, `WellspringDeals`, `WellspringHaul`): each has a store that vehicles
  fetch from, and a city's is bought, bribed, preached or fought for. What a vehicle has aboard is saved with the wellsprings, by vehicle.
- Harbours (`core/civ/war/HarbourRules`, `neoforge/civ/war/Harbours`): nothing is dug or built. When a siege starts, a walled
  city with open water within 20 blocks of a gate has its harbour there, and that is saved with the siege. The chain is a
  row of entities that boats collide with; a boat's ram on it fills that gate's meter.
  One new city in three looks for a shore near its first pick (`core/civ/rival/CoastRules`), read from the world's noise. A
  city that already has its place is never moved.
- Arena lairs: a new Overworld lair is a levelled floor 14 blocks out to a ring two high with four gaps
  (`core/companion/ArenaRules`, `neoforge/progress/Arenas`), with stone pillars (badlands), trunks and tall ferns
  (jungle) or ice ridges (snow) inside. It leaves claimed land and anything people built, and two blocks round that. Rings
  7 blocks out from before keep standing (`LairSites.ringNear` tells the two apart). New Waymarks have the same floor. The
  fight stays within 6 blocks of the ring (`neoforge/entity/LairRing`): past that the apex turns back, targets nobody, and
  takes no harm from a player's side. The ring is saved on the apex when it is put down (`PrimordiaRing`), so an apex
  already out in an older save has none. Giants and alphas never have one. A stomp's ring stops at anything two blocks high.
  Round the ring stands the apex's home (`docs/apex-homes.md`), and an apex at home stays inside it. A ring's bones stay the top of their columns, or the lair isn't found again.
- Planet arenas (`neoforge/progress/PlanetArenas`, laid over the plain floor by `PlanetLife.build`): a new Waymark on Selke
  stands in a tide pool (3 deep in the middle, wading water with four sandbars, dry shore from 9 out), and one on Loft has
  four stone arches and, where the island ends near the ring, a catch ledge 3 below it. One already found keeps its floor.
  Work in or under the pool that would let the water out leaves it dry. A surge ends where it comes out on dry ground, a
  dive on someone under a roof lands on the roof, and then it won't dive at anyone under one until it has struck somebody (`ApexRush`), and pack creatures that can't swim stay on dry ground
  while Undertow is in the water (`neoforge/entity/DryFeet`), unless their owner sends them all in.
- Boss brain: once blows are exchanged, a wild alpha, giant or apex goes for the fighter with the most threat
  (`core/companion/ThreatRules`, `neoforge/entity/BossThreat`), which stands in for its target goals until the fight is
  over. All its moves start in `neoforge/entity/BossBrain`, by the ordered checks in `core/companion/BossMoves`; other
  creatures' moves still go off by themselves (`PartMoves`, `CreatureMoves`, the pounce and the charge). New sources
  of healing or getting someone up call `BossThreat.healed` / `gotUp`.
- Moves only one apex has (`core/companion/ApexMoves`, `neoforge/entity/ApexKit`): the Ravager's furrow, club whirl and dust kick,
  and the rubble a pillar of its lair drops when it charges into it. A new one is a `Kind` at the end of the list, with its shape in `MoveRules`.
- Sculpted apexes (`core/look/ApexLook`, `core/wild/ApexDesign`): a design file in `data/primordia/apex` can name a `body`, drawn from
  the art `kit_apex_<name>` with `leg_apex_<name>` and `arm_apex_<name>`. The body is not a part (no part file, nobody can find it);
  the parts the design lists still set its moves, stats and rewards, and only its legs and arms are drawn from them. How it moves in
  each of its attacks is a list of held poses in `core/anim/ApexMotion`.
- Boss hide (`core/companion/BossHide`, `neoforge/entity/BossWeakness`): wild giants and apexes take 30% on an armoured
  side and nothing at all from shots there, 50% from shots on a plain side, and 150% from everything while spent or
  stunned. The Ravager, Colossus, Ribwalker and giants have hides of their own (`BossHide.Body`). Anything that hurts
  from a distance without a projectile must use `BossWeakness.Ranged` as its damage source, as ship weapons do.
- Boss reach (`core/companion/BossReach`): a boss's hide closes to a fighter it has had no way to for 3 seconds
  (`neoforge/entity/ClosedHide`, which asks `BossUnstick.canReach`; a flier within 12 blocks counts as in reach), and
  that fighter no longer holds off its recovery. Giants and stout-legged apexes shake anyone off a column up to 2 wide
  (`Kind.QUAKE`). An alpha led more than 32 blocks from its herd walks back, recovering, closed to everyone
  (`neoforge/entity/AlphaLeash`). Bosses take nothing from falls, cactus, berries, drowning and walls, a quarter from fire.
- Healers and turtles (`core/companion/HealerRules`): two heals in a boss's sight in 10 seconds mark the healer
  (`neoforge/entity/HealerMark`, fed by `BossThreat.healed`, `gotUp` and meals); caught, they are Shaken
  (`neoforge/form/Shaken`, an effect that cancels every `heal`). New ways of healing someone else ask `Shaken.stops`.
  Two braced hits in 6 seconds make its next move a shield breaker (`Kind.BREAK_CRUNCH` or `SHOVE`).
- Boss phases (`core/companion/BossPhases`, `neoforge/entity/BossPhase`): a giant's second starts at half health (a second
  stomp ring, earth thrown at shooters), an apex's at 66% and 33% (chains of two moves; its signature and shorter rests),
  each with a roar (`Kind.FURY`). `CombatState.strikeDone` asks `BossBrain.carriesOn` whether to rest or go straight on.
  Lair apexes have a `Signature` each; any other apex design makes its heaviest part move twice, so give its parts one.
  Undertow and Highwing have a charge of their own (`core/companion/WaterAndAir`, `neoforge/entity/ApexRush`): a surge in water
  that beaches it on land, and a dive. Both leave it spent for 40 ticks on land, and nothing chains after them. Alphas call their herd at half health (`HerdLives.calledBy`). Each player after
  the first who takes 5% of a boss's health from it (`BossPhases.COUNTS`) adds 80% to its health and stagger bar until that fight ends (`neoforge/entity/BossCoop`), and
  has a hurt cooldown of their own on it, shared with their pack (`neoforge/entity/BossSides`).
- Swapping goods with a rival tribe (`core/tribe/TribeMarket`, `neoforge/tribe/TribeTrade`; `docs/tribe-market.md`): a city's
  market without money. It wins nobody and warms nobody. `RivalTribe.Route.TRADE` is only for rivals won that way in old saves.
- Champions (`core/companion/ChampionRules`, `neoforge/entity/Champion`, one per creature; `docs/rival-chiefs.md`): a rival
  tribe's unwon chief, or a city's chief in its last stand, fights as a boss from the first blow with a player's side until
  that fight is over. Ask `CreatureEntity.fightsAsBoss()`, not its rank, for anything a boss does; only giants and apexes
  have the hide. Whatever a vehicle does to one goes through `Champion.shotByVehicle`, `lobbed` or `rammed`, never `hurt`.
- Boss numbers (`StageGoals.APEX_*`, `GiantRules`, `StaggerRules.HIDE_CAPACITY_SHARE`) come from `FightModel` in the tests,
  which plays whole fights by the game's own rules. After changing a boss's moves, hide, phases or numbers, run its `main`
  and keep the core tests' bands: 60 to 120 seconds for an apex, 30 to 75 for a giant,
  30 to 45 for a tribe's chief (`RivalRules.CHIEF_MIN_*`) and 45 to 75 for a city's (`ChampionRules.CITY_*`).
- Wind-ups (`core/companion/MoveRules`): wild moves warn for 10, 20 or 30 ticks (light, heavy, signature), a boss's (wild
  alpha, giant or apex) for 14, 24 or 36, a pack creature's signature move for 8, 16 or 24. When the aim locks (4 ticks
  before a light strike, 6 before a heavier one) the head glints (`neoforge/entity/Glints`): white for a move whose
  `Shape.blockable` is true, red for the charge, the stomp, the quake, the shield breakers, the roar and Undertow's pull. The server setting `relaxedFights` makes wild wind-ups
  25% longer. The length of each phase is synced with it, so the animation needs no rules of its own.
- Evade (`core/companion/EvadeRules`, `neoforge/form/Evade`, `client/EvadeClient`): one key (Left Alt; left bumper on
  foot). Down starts a brace at once, up within 4 ticks turns it into a sidestep, and a hit within 6 ticks of the start
  (plus up to 4 for ping and the client setting `timingHelp`) is parried. A sidestep lets anyone's hits through; brace
  and parry use `Shape.blockable`; other mobs' blows and arrows can be braced as light hits, not parried. All of it, Dash and Blink included, costs
  stamina, which isn't saved. What a body's parts change is read from their JSON by `EvadeRules.Build`: its guard, moves,
  abilities and family, so a new part needs no code. `relaxedFights` also takes 30% off the cost.
- The pack in a fight (`neoforge/entity/PackFight`, one per creature): a wild wind-up (`CombatState.tell`) tells every pack
  creature within 16 blocks, and each picks an answer (`core/companion/PackAnswers`, run by `AnswerGoal`): out of a wide
  move's shape, a sidestep, a brace (by the player's own `EvadeRules.meet`, stamina aside), or backing away. The one aimed at answers once every 8 s, 6 or 4 by bond. Around
  alphas, giants and apexes only, `PlaceGoal` holds the places of `core/companion/PackPlaces`, by `Might.word`.
- Companions read their owner (`docs/companion-natures.md`): `PackStalk` (one per player) sees a stalk, `StalkGoal` holds each low in its
  place until the owner strikes. Each creature's `Temper` holds its nature, read from its body, and what a companion has lived
  through (saved as the bond's `lived`). Never tell the player any of it in words.
- Pack plays (`neoforge/entity/PackPlan`, one per player with a pack, looked at once a second; rules in `core/companion/PackPlays`):
  against a boss `AllyMoves` asks before each signature whether it is saved for a better moment, 20 s at most. The fight
  commands (Focus, All in, Fall back) are the wheel's `FIGHT` group: they need a fight (`PackPlan.fighting`, sent to the
  client by `PackFightPayload`), not a whistle. All in turns places and falling back off; both end 5 s after the fight.
- Rig space: +z forward, +y up, +x the creature's right; the renderer mirrors x.
- DNA is for your kind in every stage. Levels 1 to 5 are the Creature stage's (`DnaRewards.level`, what every rule goes by). Later growth
  is kept as keys on the player and raises the complexity cap (`core/progress/BodyGrowth`: 110, rivals won to 125, town levels to 140, five
  kinds of planet to 155), shown as evolution levels 6 to 8 (`BodyGrowth.Ladder`, `EvolutionData.shownLevel`). `EvolutionData.creatureCap` is the
  Creature's own room, for the arenas. In Space DNA trains colonists (`docs/colonies.md`). Civilization pays for firsts only: a city won (10 at most), a first rival lord beaten and a first battle on each kind of land (`core/progress/CivFirsts`).
- Save versioning (stage foundation): every player attachment (form, evolution, journal, nest progress) carries
  `data_version`, world files carry `DataVersion`. All upgrade chains are in `neoforge/save/SaveFormats.java`;
  to change a format, append a step and add a case to `SaveGameTests`. Genomes keep their own `format` field.
- Save corpus (golden saves): `src/test/resources/save-corpus/<release>/` holds what each release writes, as SNBT:
  `world/primordia_*.snbt` (the tag each world file's loader gets), `player.snbt` (a player's attachments) and
  `creatures/<state>.snbt` (a whole saved creature in each state; `SaveGameTests.corpusCreaturesRoundTrip` loads,
  saves and loads each again and needs every state in `CREATURE_STATES`).
  `SaveGameTests.goldenSavesLoad` loads every file through its upgrade chain and loader and fails on a decode
  error, a newer version or any field lost on saving again; `goldenSavesCoverEveryFormat` needs the newest release
  to have a file for every format in `neoforge/save/SaveFiles.java` and a hand-built file for every older version
  an upgrade step reads. **Each release adds its folder**, which CI writes: on a PR
  that changes `mod_version`, the test groups keep the fullest copy of each file they save, and the `saves` job puts them together on the
  branch `saves/pr-<number>` (copies that show other fields than the fullest go in `<release>-more`; its log warns of any the last release had and this one lacks). Don't wait for it to release: once the release is merged, open a PR from that branch (only the tests that
  read the saves run on it). By hand it takes over 17 minutes: delete `run/world`, run `./gradlew runGameTestServer -PwriteSaveCorpus`. A format the tests
  leave empty gets a hand-filled file in a `<release>-filled` folder; older shapes go in `*-hand-built` folders.
  No test writes `chunks/`: CI copies that folder from the last release (edit it if a chunk format changed).
  A new saved format must be added to `SaveFiles` and to the corpus.
- Server state in memory: a server-side static map, set, list or queue goes in a `neoforge/util/ServerScoped`
  (`ServerScoped.of(...)`, or `perPlayer(...)` when entries are keyed by player and should go when they log out).
  It is made fresh for each server and dropped on `ServerStoppedEvent`, so a second world opened in the same game
  starts clean. Each holder's comment says `memory-only` (by design) or `should be saved` (lost on restart today).
  `FoundationTests.noStaticServerState` fails the build on a new static mutable collection outside one; true
  registries, constants and seed-keyed caches go in its allow list with a reason.
- Wild species and their land (`core/wild/Land`, `neoforge/progress/WildLooks`, `docs/habitats.md`): in worlds begun since 0.46 a
  species' kind of animal, mouth, legs, coat and smallness follow its biome's land; older worlds keep theirs (world data
  `primordia_wild_looks`). Rule from Sky: no wild species is bigger than the 3 x 2 x 2 limit, so giants and apexes stay the menacing ones.
- Species registry: `SpeciesRegistry` (world data `primordia_species`) holds every species by UUID (the founder
  genome id): name, founder, founder body, current body + revision, owners, stage. Readable with players offline.
  It replaced `primordia_raid_species` (imported on first load).
- Stages: the order is `core/stage/Stage.ALL`; the current stage is `PlayerForm.stage`; finished stages and each
  stage's own progress are `EvolutionData.stages` (`StageProgress`, creature fields in `CreatureProgress`).
  `Stages.completeCurrent` is the transition step; the creature goal triggers it once. Finishing a stage whose
  next stage isn't built records it and keeps the player there; `StageFlow.catchUp` moves them on when it ships.
- World services (0.12.0): land claims (`neoforge/claim/Claims`, world data `primordia_claims`: one chunk→owner map
  for all dimensions with the single `Claims.may(player, dim, pos, action)` check) and the world clock
  (`neoforge/clock/WorldClock`, world data `primordia_clock`: game tick, day, repeating work, saved jobs, cooldowns).
  Add-on events are in `dev.primordia.api.event`; see `docs/events.md`.
- Worn armour on creature bodies (`docs/creature-armour.md`, `core/look/Barding`, `BardingPainter`, `WearPoints`, `client/ArmourRenderer`): cut to each body at rest, painted in the armour's own colours, then only moved.
- Creatures in the world (`docs/creature-graphics.md`, `core/ground`, `neoforge/client/ground/Grounding`): shaped shadows, footprints, dust, wet and
  muddy hides, glow on the ground, bending plants, and for small bodies plants out of the view's way, a higher view from behind and
  rearing up to look (`core/anim/Lookout`, `form/Lookouts`: the one part of this the server knows). Client only otherwise; the setting `creatureGraphics` turns it off.
- Space weapon parts and knocking creatures out: `docs/space-weapon-parts.md` (`core/companion/WeaponRules`, `neoforge/entity/Stuns`).

### No creature-part items (Sky's rule, 23 Dec 2026)

Creatures never drop or give their parts as items. Keepsakes, Trophy Racks and Keepsake tool tips were removed, and nothing
like them may be added back. A part taken from remains gives vanilla items (bone, leather, feathers) and may unlock that
part in the editor; what you learn of a body is written straight into the journal (`BodyStudy`). The one exception is the Genetic
Sample a player gets before they hatch, which unlocks a part later (`Samples`). `RetiredKeepsakes` only
keeps old saves loading. Ship and wreck parts from Space (`SpaceParts`) are a different thing and stay.

## Multiplayer model
Teams and settlements (Sky's decision, 24 Dec 2026, audit https://claude.ai/artifact/Js8ZFbAQE5YevXP1ZSoN6b, option C): a team
is the co-op party (revive, Nests, pack defence, ship crew) and no longer owns the settlement. Any teammate may found their
own tribe and town; one who leads none lives in the oldest town a teammate leads (`RivalCities.townOf`, `members`). Towns
and tribes whose leaders share a team stand allied for as long as they do (`neoforge/civ/TeamTowns`; `Relations.get` shows
it over the ledger, nothing is saved), can't name each other rival or go to war, and players whose towns are at war can't
team up. Ask `RivalCities.members` for who lives in a town, never the roster, and `Teams.membersWith(server, player)` for a
team's players, which also works on a server that follows scoreboard teams.
Only a team's leader brings in a new player (`TeamRoster.Result.NOT_LEADER`, `ASK_LEADER`), and whoever joins is a guest
for their first day online (`Teams.isGuest`, 24,000 ticks counted while they are on, saved with the team as `Guest`): a
teammate in everything, but on a teammate's tribe and town land they only use doors (`Claims.guestDecision`), hold no rank
in the town (`Roles.may`) and take nothing from the Totem's stores. The leader's Trust button on the team menu ends it early.
Anything new that hands out a team's goods asks `Teams.isGuest` first.
Allied towns' people use doors on each other's land and nothing else (`ClaimPolicy.DEFAULT`, `Claims.townAlly`); a leader
opens the town's chests to allies with `/town allychests on`. Allies don't live in the town: `Towns.friendly` stays false.
Beside the ranks a leader gives out three offices, one member each (`TownRoles.Office`, `/town office`, buttons on `/town citizens`,
kept in `primordia_town_roles` v3): the Marshal plants banners and runs the camp, the Envoy deals with cities, the Treasurer
spends the fund. An office is a steward's power over that area only. Deeds that mark the town's name (breaking a pact or a promise,
besieging a city under treaty) are `Act.BREAK_WORD` and `Act.BESIEGE_FRIEND`: the leader's or that officer's, never a steward's, and
asked twice (`Roles.sure`). A town of one or two has neither rule. New deeds of that kind, such as sacking a city, get an act of the same shape.
The team menu shows what leaving or being removed costs before it is done (`Teams.loses`).
A town has a saved member list (`neoforge/civ/Residents`, kept in `primordia_town_roles` v2 as `Residents`): a player who
leads no town may have a home saved in one, and that comes before the oldest-town rule, which stays as the fallback for
everyone who never chose (so older worlds load unchanged). A home is saved when a teammate picks a town ("Live here" on
the team menu) and when a team changes around them: leaving a team is not leaving a town, so nobody loses a home because
they or its leader left. Only the player a team's leader removes loses a home on that team's land, a town's leader can turn
out a resident who is no teammate (`/town citizens`), and a guest saves no home. A resident who is no teammate has a
member's rights on the town's land (`Claims.resident`) and none of the team's.

Server-authoritative. Each player owns their creatures; DNA and unlocks are per player (data attachment) and
synced only to that player. Part definitions are synced to all clients on login and /reload. Saves are checked
for ownership, distance (16 blocks), unlocks, complexity cap, size and DNA. Sends skip clients without the mod.
Open decisions (planned as server config, default off): creature-vs-creature PvP, team-shared DNA.
"Sporepedia" equivalent: export/import creature files, server gallery later.

## Commands (op level 2)
**The Test menu** (`U`, or `/primordia test`) is one screen: a list of guided tests from the first creature to Space, each with a one-tap
setup and one step at a time to mark as working or broken (`core/debug/TestGuides`), and tools for everything else: `docs/test-tools.md`. A pull request that adds a system a player
can try adds its entry there; `./gradlew testChecklist` writes the release checklist `docs/test-checklist.md` from the same list.
`/primordia spawn starter|biped|hexapod|crawler`, `/primordia edit`, `/primordia dna add <n>`,
`/primordia unlock all|<part>`, `/primordia parts`, `/primordia dna`, `/primordia sample <part>`. The Nest block hatches a starter or opens the editor.

## Next steps
1. Owner plays the newest release once; findings go into ROADMAP.md before more is built on top.
2. Cohesion pass, in the design's build order (glossary, path colours, message helper, relationship bar, journal tabs,
   keys, item merges, recap card, sound palette, pacing).
3. Design rule from the owner: it must feel like Minecraft (Cobblemon-style): crafted items over commands, natural
   spawns, vanilla resources.
