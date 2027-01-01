# The Shipyard: ships built from modules

A ship is a grid of modules: cockpit, reactor, drive, engines, holds and so on. The Shipyard is the screen the Launch
Pad opens to build it. The design is https://claude.ai/artifact/LNmsbNXS6V5q6TzSxsTiEG; these are its steps 1 to 4.

![The Shipyard with nothing open. The plan it was built from, drawn outside the game](shipyard-build.png)

| Part | Where |
| --- | --- |
| The grid, share codes, old designs as modules | `core/voyage/ship/ShipLayout`, `Starters` |
| A module's data | `ModuleVariant`, `Modules`; files in `data/<ns>/ship_modules/` |
| Numbers | `ShipStats.of` |
| What is wrong with a ship | `FlightCheck.of` |
| Where a module can go, Mirror | `Snap` |
| Items to pay and items given back | `ShipCost` |
| Drawing | `ShipMesh.of(layout)`, `ModuleSkin`, `client/ShipClient` |
| Classes, the body, power | `ShipClass`, `ShipBody`, `PowerRules` |
| The screen (the Vehicle Workshop's editor is the same with other parts, numbers and words: `docs/vehicles.md`) | `client/ShipBuilderScreen` on top of `client/ShipEditorScreen`, `ShipHangar` and `HangarBay` (the hall), `ui/Board` (its panels); on a controller `ShipEditorScreenProcessor` |
| Why a number is what it is, what to do about a line of the check | `ShipReasons`, `ShipFixes` |
| Asking for a ship on the server | `Voyage.build` |
| The dry dock | `ShipJob` (pure), `voyage/DryDock`, `client/DockScreen`, `DryDockArm` |
| Ship Plans | `voyage/ShipPlans` |
| Makers, licences, the ships on offer | `Maker`, `Makers`, `Yards` (pure); files in `data/<ns>/ship_makers/`; `voyage/EmpireYards`, `HailScreen` |
| Hulks | `voyage/Hulks`, `client/HulkScreen` |
| The hangar, crew rights | `HangarRules`, `CrewRights` (pure), `voyage/Hangars`, `client/DockScreen`, `client/ShipCrewScreen` |

## The grid

- A cell is four blocks across and along and two high, about the shape of the cells in the games whose ships people rebuild. Everything that measures one asks
  `ShipLayout.WIDE` (64) and `HIGH` (32), or `ShipLayout.side(axis)`. Up to 0.34 it was two blocks each way: ships kept their cells and grew. Cells count from the left, bottom, back
  corner of a class A ship; the nose points along z. Bigger classes also have cells before 0 (class C from -2 across and -4 along). A share code writes -1 as 9.
- The reactor sets the class (`ShipClass`), and the class sets the build space:

  | Class | Cells wide, high, long | Blocks | Reactor makes | Opens at rank |
  | --- | --- | --- | --- | --- |
  | A | 5 x 5 x 7 | 20 x 10 x 28 | 10 | 1 |
  | B | 5 x 6 x 9 | 20 x 12 x 36 | 16 | 4 |
  | C | 9 x 8 x 15 | 36 x 16 x 60 | 22 | 7 |

  Nothing else has a limit of its own for each class.
- Two modules are joined when each lets the other's side snap (`join` in both files). Everything has to be joined, by
  some chain, to the cockpit.
- `open` is the side that must stay clear: behind an engine, in front of a hardpoint, outside a bay door.

## Numbers

| Number | How |
| --- | --- |
| Speed | 25 + thrust - mass / 10, from 6 to 26 blocks a second |
| Turn | 80 degrees a second plus what modules add, less 1 for each 4 mass over 130 + 100 an engine; 30 to 120 |
| Reach | the drive's range, shorter in proportion once mass passes 480. Hops, warps and the galaxy map all go by it; home is always open, and so is a planet the ship is beside |
| Hull, cargo, seats, energy, belt | added up; at most 600, 54 slots, 12, 12 and 9 |
| Power | made by the reactor against wanted by everything. Being short is a warning: some system then runs slower |

More mass never makes anything better, and a test checks it. The scale is set so that a Dart, Hauler or Ark, with any
of the old parts, has exactly the hull, speed, cargo, seats and energy it had before modules. The docking collar is light and
adds nothing, so having to have one changes none of them.

## The flight check

`FlightCheck.of(layout, found, now, aboard)` runs live in the screen and again on the server.

- **Errors stop a build**: no cockpit, reactor, drive, cell, engine, bay door, docking collar or gear; two of something a ship has one
  of; a loose module; a module outside the class's box, or of a higher class than the reactor; two modules in one cell; gear that can't carry the mass; too little energy for the drive's
  longest hop; a module or tool you haven't found; more tools than belt slots.
- **Warnings don't**: short of power, too few seats, a blocked engine, hardpoint or door, no shield, cargo that won't fit.
- A ship from before every ship needed a docking collar still flies, lands, hops and can be flown out of the hangar: the check
  only runs for a new ship or a refit. Its next refit has to add one. The plain collar needs nothing found, and every new
  Dart, Hauler and Ark has one.
- What a ship already has is never locked, so nobody is stuck with a ship they can't change.
- Each line offers what helps (`ShipFixes`), on the button under its line in Check: what is missing is put on at its best place, where it
  shows see-through until then; the one clear change is made; or the view turns to the module at fault. Only ever with modules the
  pilot can build, and nothing changes until they press it. Undo takes it back.

The server also refuses a refit that leaves a rider without a seat, or cargo or specimens without a slot. It says so and
drops nothing.

## The screen

![The flight check: what is wrong has a number on the panel and on the ship. The plan it was built from, drawn outside the game](shipyard-check.png)

The ship stands in its hangar (`client/ShipBuilderScreen`), lit the same at any hour, with one bar over it and one under it and nothing else.
The hall is geometry of its own (`HangarBay`, pure: its faces, and where the eye stands), drawn by `ShipHangar` through its own lens. The base,
`ShipEditorScreen`, has all that is done to a ship or a vehicle; the Vehicle Workshop's editor puts its own things round the same base.

- **The four places** along the top, each on a key: Parts (1), Ship (2), Paint (3) and Check (4). Each opens one panel at the right, and the ship
  moves over for it (`HangarBay.Free`), so nothing ever stands over the ship. Esc, or a click beside the ship, closes it. Esc always goes one step
  back, and only from the bare ship does it leave, with a second press where changes aren't built.
- **Parts**: fifteen kinds with a picture each (`Sort`; every `ModuleKind` is in one), then a list of one kind with its class and the one number
  that kind is chosen by. Pointing at a part tells the rest under the list and shows along the foot what it would change. Search looks through all of
  them, Mine hides what isn't open yet, and Help me choose asks what the ship is for (`ShipGoals`). What isn't yours yet is dim and says in red
  how to get it. Whole ships has the starters, Ship Plans and the ship as it is.
- **A part in the hand**: the panel goes, and a card at the left says what power it wants, what the reactor has to spare and what it costs. The view
  turns to its best place. Each face it could join glows a faint gold, brighter near the mouse, and its ghost sits where it would go. R turns it, F flips
  it, Q takes the next mark, Esc puts it back. One that a ship has only one of is offered in the old one's place.
- **A click on the ship** picks a part, and a card says what it is, with Move, Paint and Take off. G copies it. Double-click to look closer. Shift
  picks more than one, by clicks or with a box, and they move as one: `Snap.moved` says where they may go, never onto a module or out of the build space,
  and never leaving more loose than before.
- **Ship**: the power each system asks of the reactor, what is aboard (press a line to see it on the ship), the tool belt, share codes, Ship Plans and
  Build on foot.
- **Check**: what stops the ship and what could be better, each with a number that also stands at the place on the ship. The chosen one says why it
  matters and has a button that mends it (F). C goes on to the next. The tab carries how many there are.
- **Build** appears at the top right once something has changed. It shows what is needed and how much there is, counting the chests by the pad
  (`DryDock.near`, sent with the screen), and what comes back.
- **The foot**: the nine numbers in one line, with what changed in green or red; with a part in the hand only those that change. Point at one for where
  it comes from and what would better it (`ShipReasons`, tested against `ShipStats`); click it, or press N, to keep that open. Under them are the few keys that do
  something just now, and each is a button too. H shows all the keys.
- **The view**: a drag from beside the ship turns it, and so does the right button; the wheel zooms. V opens the ways to look at it (free, top, side, front), which
  deck is shown and the mirror. Page Up and Page Down go from deck to deck.
- **Lines of marks** (`Lines`): modules that are one design in several marks take one row, opening on the best mark the ship takes and the player has found.
  Q, or Shift and the wheel, goes to the next. In Walk mode's list a right-click does (Shift for back).
- **Small windows**: the numbers go in two lines, the places lose their keys, and panels scroll.
- **On a controller** there is no pointer to push about: bumpers go from place to place, the left stick goes over what is on the panel (left and right on a list
  turn a part to another mark) and then the places on the ship, A opens, takes and places, B goes one step back, X and Y turn and flip (or undo and redo with an empty hand), the
  right stick turns the ship, the triggers zoom, the d-pad changes deck and a click of the left stick takes a module off.

## Paint

![Paint for the whole ship, drawn outside the game](shipyard-paint.png)

A ship has three colours: plates, trim and glow. Paint (3, or J with parts picked) sets them for the whole ship, or for any modules clicked on
(Shift adds, and with Mirror on the twin follows), so a section can have its own (`ShipLayout.Coat`, at most 64).
"Like the ship" takes a section's paint off again. Eight paints can be kept to use again (`ShipPalettes`, saved with what
the player has learnt of the Shipyard): a right-click keeps, a click uses. Try the lights plays the gear, the ramp and the engine light in the view. Ships from before
keep their two colours.

## Walk mode: building in first person

![Walk mode in the dark yard](shipyard-walk.png)

Tab in the Shipyard, for the ship on the pad: the screen closes and the builder hovers round the real ship, within 24
blocks of the pad (`WalkRules.RANGE`). Both ways of building change one **plan**, and nothing on the ship changes until
Build, which is the Shipyard's own Build: flight check, price and the dry dock (`Voyage.build`).

- **Hands**: the hotbar is nine module slots, drawn over the player's own, which is never touched. The face under the
  crosshair is found by `WalkRules.look`, and the module in hand shows beyond it as a ghost, gold where it may go and red
  where it may not. Use places, Attack takes off, Pick block takes up what is looked at. R turns, F flips, M is Mirror, Q
  steps through the modules of that kind. E opens the list, with Build, Overview, Go inside and Leave (keep the plan, or
  drop it).
- **The HUD** is laid out as the Overview is: what is planned top left, the flight check top right, the numbers the plan
  moves bottom left, the keys bottom right.
- **The dark yard**: the builder's own game hides the sky, darkens the land and draws a grid at the pad's height, so the
  ship and the plan stand out in full light, by day and by night. B turns it off (`walkDarkYard` in the client settings).
  Nothing in the world changes and nobody else sees it.
- **The plan in the world**: everyone who sees the ship sees what the plan adds in blue and what it takes off in red.
  A plan that is kept waits on the ship and is what the Shipyard opens on next time.
- **While building** a player can't break, place, use or hurt anything. They can be hurt, and can't start within five
  seconds of being hurt. Logging out, dying, changing world, going out of range, losing the right, or the ship leaving
  the pad ends it and keeps the plan. The hover is taken back with a slow fall, and only if Walk mode gave it.
- **Others in the ship** are not touched by a plan. Build treats them as it always has (see `ship-interiors.md`).

### One plan, many hands (`Walks`)

The server holds the plan (`Voyage.Data.plans`), and it is the only one. Anyone who may rebuild the ship may build it.

- A builder in first person sends what they did (this module here, that one off). The server does it to the plan as it
  stands at that moment, checks reach, rights and `WalkRules.place`, and tells everyone who sees the ship. Two builders
  never undo each other.
- The Overview works on a whole layout. While nobody builds in first person it keeps its layout to itself, as before.
  While somebody does, it sends its layout after each change with the number of the plan it was made from
  (`Walks.rev`). The server takes it only if the plan still has that number; otherwise it sends the plan back and the
  Overview carries on from that, with Undo started again so it can't take off what someone else put on.
- Build from an Overview that is behind the plan is held back, and that player gets the plan to look over first.
- A plan belongs to the ship as built. If another ship comes out of the hangar, or the ship is rebuilt some other way, the
  plan is gone (`Voyage.Data.plan` checks it against the design it was planned on).
- A player may send 30 messages a second about a plan; more are dropped.

## Paying

`ShipCost.refit(saved, wanted)` nets the two ships item by item: you pay for what is added and get back, in full, what is
taken off. The server works it out from the layout it saved, never from the client. Paint, the name and moving modules
are free.
A ship nobody paid for (a claimed hulk) keeps what it is worth on its record (`ShipRecord.owed`), and modules that come off
settle that before anything is given back. Without it, claiming and stripping hulks would make items.

## Learning it: First ship, goals and what is new

- **First ship** (`FirstShip`, pure; `ShipGuide` on the screen): nine steps, each done by doing it: pick Faster, take a
  module, join it, take the landing gear off, mend what the flight check says, point at a number, paint, have a deck, press
  Build. What to press is lit. The card of all keys (H) puts the guide away and takes it out again where it was left. Once it is
  over, that or the link on the Journal's Shipyard page starts it again.
- **Help me choose** (`ShipGoals`, pure): Faster, Tougher, More cargo, Farther, More crew, Fight or Live aboard. The list then is what
  helps from every group, best first, with what each would do on this ship or what it needs first. It never changes the
  ship. A module a ship has only one of is offered in the old one's place.
- **Each line of the check** has a second one on why it matters (`ShipFixes.why`).
- **New**: when a rank, a licence or a find opens modules, opening the Shipyard says so once and they are marked on the lists until
  they are pointed at. What a player could build already when they first get here isn't new.
- `ShipLessons` keeps the steps and the marks with the player's ships (`Learnt` in `primordia_voyage`).
- Your own creature sits in the cockpit while you build.

## The landing deck

![A ship on its deck, a deck with plates missing and a tree in the way, a class C deck, and the Shipyard's Lay button](landing-deck.png)

Ships are built and refitted over a deck: a square of deck plates with the Launch Pad in its middle, at the pad's height.
`DeckRules` (pure) has the sizes and what is painted where, and `Decks` looks at the world.

- 7 by 7 blocks for class A, 11 by 11 for B, 15 by 15 for C. A bigger deck serves smaller classes.
- A ship that reaches further than class C did before it grew (`ShipClass.far`) stands out over that deck, so it also wants 33 by 33 blocks
  clear over the ground round it. Nothing has to be laid there, and it may be anybody's land.
- Every place on it is a plate on the town's own land, with nothing solid over it for the height of the class's tallest hull
  and 16 blocks more. Open sky isn't needed. Plates may hang in the air. A water or lava
  source counts as in the way, so a deck never drains a lake.
- The first 48 plates of a town are free. They are laid as the pad is placed, or when a pad from before decks is next used,
  wherever there is room. More are made from 8 stone and an iron ingot, 16 at a time.
- The flight check says what is wanted for the class being built. Lay puts down the plates in chests by the pad and in the
  player's pockets. Show closes the Shipyard and draws ghosts for missing plates and red outlines round what is in the way,
  for a minute. The game never breaks a block for the player.
- Only building and refitting need the deck. Calling a ship back, mending and landing never do, and neither does an
  outpost's Workshop: a class B or C ship is built there with no deck at all. A plate broken under a ship changes nothing until the next build.
- **Dock Panel** (`DockPanel`): a post that does what using the Launch Pad does, for a pad that has a ship standing on it.
  It works for the nearest Launch Pad or Outpost within 12 blocks. The recipe is learned with the first use of a pad.
  Its look, a desk with a tilted screen and keys, comes from `tools/art/make_dock_panel.py`.

## The dock

Using the pad or a Dock Panel opens the dock (`client/DockScreen`), not the editor. The camera stands beside the pad
(`YardView`) and the ship is seen where it really stands, with little written over it.

- Along the bottom is a card for each ship the player owns, and one for a new ship. Picking a ship in the hangar shows it on the
  pad in place of the one that is out. Nothing changes until its button is pressed.
- The one button does what that ship is for: Change it opens the Shipyard with the ship that is out, Take it out swaps, Draw it
  up starts a new one. The words under it are Get in, Crew, Write a plan and Scrap it, which has to be pressed twice.
- While the dry dock works, the same page shows the ship growing, the step it is at, pictures of the items it waits for, and Stop.
- With no ship at all, and from the ship walk's overview, the Shipyard opens at once.

![The dock](shipyard-dock.png)

## The dry dock

Build starts a job at the pad (`ShipJob`: the ship as it was, the ship wanted, steps done, items taken, who pressed Build).

- One module every 2 seconds (`dryDockSeconds` in the config, 0 to 60; 0 builds at once and only with everything at hand).
  What comes off goes first, then the rest goes on from the bottom, the back and the middle outwards, then the belt.
- Items come from containers within 9 blocks of the pad (so beside the biggest landing deck) and on the same owner's land, nearest first, then from the builder within reach. Any block with
  NeoForge's item handler and more than 9 slots counts, so furnaces, hoppers and crafters are left alone, and so is every
  item with a name, an enchantment or other data of its own.
- Short of something, the job waits, tells the builder once, and looks again every second.
- Until it is done the record keeps the old design; the body only shows how far it is. Nobody can board, fly, recall or
  harm it. The dock shows the progress and Stop.
- Stop, or a broken pad, puts the ship back as it was and gives back everything taken: chests, then the builder, then on
  the pad. A new ship that is stopped is gone, and the one it replaced comes out again.
- What comes off a ship is counted against what goes on, and the rest is given back when the job ends, not on the way.
- Jobs are saved. A job whose pad isn't loaded waits.

Items are never made or lost: `ShipyardTests.dryDock` runs 1500 random jobs, some stopped, or short, and checks
the balance against `ShipCost` each time. The arm is drawn with the ship (`DryDockArm`), so the pad needs no renderer.

![A ship half built](shipyard-half-built.png)

## Ship Plans

A `ship_plan` holds a share code and its author (component `primordia:ship_plan`). Write plan in the Shipyard, or on the dock, takes one paper;
crafting a plan with paper copies it. Used on a pad, or picked in the Ships list, it becomes the design being worked on.
The code in an item is never trusted: `ShipPlans.read` decodes it like a pasted one, and Build checks it like any other.

## The hangar

A player owns up to 3 ships, 4 from rank 5 and 5 from rank 8, crippled ones included. One is out.

- `Voyage.Data.ship(player)` is the ship that is out, so the rest of the game knows nothing of hangars. The others are
  `Hangars.Stowed`: the record, the cargo, the specimens, the hull and the power sharing.
- Swapping needs the ship that is out on your own pad with nobody aboard. A new ship is a job, and the one that
  is out goes to the hangar when it starts.
- Scrapping gives back what the ship is worth less what it owes, so nothing for a claimed hulk, and is refused while anything is aboard.
- The screen names a ship by its place and its code, and the server refuses when they no longer agree.

## Who may fly and rebuild it

The owner sets both for each ship: only me, my team, or named players (up to 16, by name, who have to be online to be
added). Whoever has the helm flies on the owner's ship: its energy, drive, unlocks and pad. The Deep keeps ships by owner
too. Charting and first landings still go to the people aboard. A friend who may rebuild sneaks and uses the ship on its pad;
they pay, and what comes off goes to the chests or to them. They can't start, swap or scrap ships. When a right is taken
back in flight, the helm goes to the owner, or to the next one aboard who may fly. The pad doesn't call a ship back from
under a friend who has the helm, or from another world with anyone aboard. A friend who leaves the server gets off first,
so the ship stays in the world and doesn't go with them.

## Makers and licences

Five makers build variants of the modules everyone has. Each beats the plain one at something and pays for it in something
else (`ShipyardTests.makers` checks that none is better in everything). An empire's temperament picks its maker.

| Maker | Empires' temperaments | Makes | Better at | Licences from standing |
| --- | --- | --- | --- | --- |
| Exchange | trader, envoy, minstrel | holds, engines | cargo, thrust | any, unless at war |
| Choir | devout, scholar | cells, cabin, Ward shield | energy, seats, shield | 20 |
| Ascendancy | warlike | cockpit, plates, hardpoint, heavy gear | hull | 45 |
| Tessellate | builder, warden, any other | reactors, truss, landing gear | power, hull, lift | 70, and an alliance |
| Gloam | hoarder | one of each kind | the most of any | never sold: only from their hulks |

Every variant is heavier and dearer than its plain module, and many want more power too.

- The yard is a tab of the hail screen, and only at a star the empire holds.
- A licence is a find, `maker:<line>:<base>`. It costs 1,600 credits times the module's class, once, and the module is then
  built for its items like any other.
- Every empire has three ships of its own on offer (`Yards.offers`, from the seed and the empire's id): two of class A at
  12,000 credits and one of class B at 24,000. A bought ship comes to the hangar with its Ship Plan and its licences. A ship often
  brings more licences than its price would buy alone: that is the bargain, and why it takes a free place in the hangar. It owes all
  it is worth (`ShipRecord.owed`), so taking it apart gives nothing.
- Neither goes round a pilot rank.
- A variant has the boxes of its plain module in the maker's colours. The game asks what a ship has by `base`, so an
  Ascendancy cannon is still a cannon.

![An empire's Shipyard](shipyard-empire-yard.png)
![A ship of each maker](shipyard-makers.png)
- A Builder or Warden empire also licenses the ship's climate tools (`Yards.TOOLS`, 1,600 credits each, standing 20) to pilots
  whose rank is too low for them. The find is `tool:<id>`.

## Hulks

One Corsair or Gloam raider in four that a player beats is left as a hulk, and each player's first Gloam ship always is.
Corsairs fly a Dart with stolen parts of one of the four sold lines. A hulk hangs still in the Deep and sinks slowly over
a planet. Nothing harms it. It lasts 5 minutes and is never saved, so it is gone when its chunk unloads or the server stops.

Whoever beat it, or one of their team, decides once, from within 12 blocks of its hull:

- **Claim**: it joins the hangar crippled, if there is room. Your pad mends it, and it owes all it is made of (see Paying).
- **Strip**: it teaches one of its modules they can't build yet, or gives Corsair loot when there is nothing left to learn.

A pilot who comes alongside is asked by itself; on foot, use the hulk. Each choice fires a `DeedEvent`.

### The ships you meet (brief W1)

Corsairs come in Spore's raid kinds, each a data file in `data/primordia/ships/npc/` (hull and speed as a share of a
Corsair's, pulse, what it goes for, a bomber's charge, a raider's hold): **fighter** (hull 0.7, fast, ships then
turrets), **bomber** (hull 1.6, slow, buildings then turrets) and **raider** (hull 1.0, the spice store). Corsairs that
find a pilot in flight are fighters, with a raider among them when the pilot carries spice; it shadows the cargo and
takes nothing, because a player's ship is never robbed. Colony raids are in `docs/colonies.md`.

### How they fight (boarding brief B1, step 2)

Every ship that isn't a player's is a real ship (`core/voyage/fight`): its kind's file sets its hull and a Ward
shield pool, raised from the start, both growing over six strength steps by Spore's own curve: 1, 1.5, 2.5, 4, 6 and 8 times
(`data/primordia/space_tuning.json`, `core/voyage/SpaceTuning`). In Spore the step follows the player's level. Here it follows the place (`PlaceStrength`), and it sets the money a ship drops too (design 4.7):

| Where the star is | Raiders, and most empires | An empire of 6 stars or more |
| --- | --- | --- |
| as far from home as a level 2 drive hops (26) | first step, 1 time | second, 1.5 |
| as far as a level 4 drive hops (64) | second, 1.5 times | third, 2.5 |
| beyond | third, 2.5 times | fourth, 4 |
| the Gloam's ships, anywhere | third, 2.5 times | |

Two of its own ships circle an empire's planet, and three from the third step on. A captain's rank only sets how many ships raid a colony or find them in flight. The best guns do barely more than a plain Pulse cannon: a ship grows by its pair,
its turrets and its class, to about three times a starter's fire. So the last two steps are never met, and two raiders in the last ring
take a class C ship with a pair and a crew at four turrets as long as two near home take a starter. Eight times a heavy ship's hull is more than the 1,024 health vanilla allows, so the mod raises that limit to 16,384
(`Voids.MOST_HULL`). It is raised for every mob, other mods' too; nothing gets more health by it unless something asked for more
than 1,024. A wild boss three players fight does: it now has its full 1,300 (`BossCoop`). Its pool takes hits first by P4's weapon kinds and refills after 6 quiet seconds while its Shield has a
pip. Knocked-out Engines slow it, and with them all out it drifts. Every 2 seconds `ShipMind` picks a stance from its
hull, shield and systems: **Press**, **Pass** (a fighter's strafing run), **Guard**, **Mend** (shield under a third, or
Weapons out: break off to 30 blocks, inside a plain cannon's range), **Run** (at the kind's `runAt`, spooling 8 seconds to jump away; a hit sets the
spool back by half; no Drive, no run) and **Strike** (beaten, shield down and alone: it stops firing, for terms in
step 4). Its pips go to what the stance wants. Its hits are ballistic pulses, and one that gets past a player's shield
takes a pip from their Weapons or Shield one time in three, never their Engines or Drive, so a player can always run.

`FightModel` holds the design's bands (4.6 and 4.8) with the kinds' data, on time under fire: a fighter pair 62 s
(band 40 to 70), a merchant and two interceptors 149 s (110 to 160), a gunship party 190 s (120 to 200), a flagship
party 336 s (240 to 340). With a pair of guns they take 31, 75, 95 and 168 s. Gunships and flagships have a quarter more hull
and shield than the design's, for pairs' sake, and a pilot with a pair counts as two ships to Corsairs that find them. The pilot breaks away once a minute to fill their shield, and ends each fight with 42 to 59%
of their hull (band 40 to 70%). Heavy ships hit hard and slowly: a gunship 8 every 6 seconds, a flagship 18, each after
a charge that can be seen (1 and 1.5 seconds) so a pilot can break away. A lone Corsair fighter takes about 31
seconds, so the Corsair job for three pays 900 credits and 300 a ring. Corsairs that find a lone pilot come one at a time at ranks 1
and 2 and at most two after: three fighters beat an average starter pilot at every step (and the bands above are for the first step; beyond a level 4 drive's hop a ship has 2.5 times the hull and shield, so one takes over a minute with a plain cannon), so a lone pilot's pack
stays at two until players fly bigger ships (`VoidRules.MOST_IN_PACK`). Each more piloted ship within 64 blocks brings
one more, up to four. The pack is also held to a threat budget by kind (`RaidRules.threat`): a fighter is 2, a raider
1, a bomber or interceptor 3, a gunship 6, a flagship 12; a lone pilot's budget is 4, each more ship adds 2, 8 at
most. Packs met in flight are fighters (a raider among them when the pilot carries spice) today, so the budget starts
to bite when heavier kinds join them (W-b). Hit immunity on any ship, on its shield as on its hull, is each shooter's own
(`ShipEntity.hurt`): shots of two players, of a turret and its crew, of two Corsairs or of an allied ship in the same moment all
land. One shooter still can't land two hits within half a second.

### Aimed fire (B1 step 3)

The pilot's mark key (`key.primordia.mark`, V; on a controller B, at the helm) marks the ship on
their line. Pressed again with that ship marked, it steps the aim: Hull, Engines, Weapons, Shield, Drive. The action
bar names the aim and the pilot sees a ring at that system's module. The mark lives in one place, `voyage/Marks`, by
the pilot's ship, and turrets fire at it too. A player in the gunner's seat can press the key as well and keep a mark of
their own, which the turrets then follow, so two aboard can hold two ships; until they do, they share the pilot's.

**Shield first, then systems.** A raised shield with anything in its pool stops the Static lance and all aimed fire, on every
ship, a player's too. Past it, a hit aimed at the weapons, shield or drive always takes a pip from that system and does half the hull
damage, and the ship's weapons fire at 70% of their rate (`core/voyage/fight/AimRules`). A lance takes a pip from the system it is
aimed at.

**The engines are the toughest system** (`AdriftRules.stopPips`, `AimRules.pipStrain`). An AI ship stops at 2 engine pips out in class A, 4 in B and 6 in C,
and every pip wears out by hits worth a share of its hull: 1.35 times the hull for all of them together. An aimed hit counts
for what it would have done to the hull, a lance's bolt for 10. So stopping a ship takes 1.2 to 1.75 times as long as sinking it, at
any size and strength (`FightModel.secondsToStop`, held by `ShipFightTests.stopping`), and leaves it some hull. The crew's panel
shows the next pip wearing. A stray hit never takes a pip from an AI ship's engines, and 6 quiet seconds mend what was worn. An AI ship mends knocked pips only once it has gone 6 seconds without a hit. A player's ship can be marked
but never aimed at in its systems: it takes hits exactly as P4 says.

A hit marks the ship by itself (`Marks.follow`), so one press of the key aims at its engines. The pilot's hits move the
mark to another ship and keep its aim; a gunner's only mark a ship when there is no mark.

### What the crew sees of a fight

A shield takes hits without the ship flinching, so every hit by a ship's weapon goes through `voyage/Strikes`, which
tells the whole crew (`VoyagePayloads.Foe`), as the mark
does once a second. `FoeClient` draws it: a cross and a sound for each hit, brackets round the ship or a dot on the side it is
off, and a panel over the power panel with its distance (red past the weapon's range), shield, hull, the pips of the four
systems that can be aimed at, and one line on what to do next (`core/voyage/fight/FoeState`). A Corsair or an empire's ship
smokes under 40% hull.

Hits show on the ship itself, never as the game's red tint (`core/voyage/ship/HullWear`, tested in `ShipFightTests`; drawn by
`client/HurtLooks`, over the parts, which stay as they are). Each player's own game works it out from the hull and the shield it is
told of: a flash, sparks and embers where the shot lands, on the side it came from; a scorch mark there, more of them the less hull
is left, gone as it is mended; a ripple over the shield while it holds, and its plates flying apart as it breaks; thin smoke
under 60% hull; lamps that fail and sparks under 40%. Those aboard feel a jolt, harder for a harder hit (`screenShake`). The one
message sent is `VoyagePayloads.WardHit`, for the side a shield was hit from. Vehicles wear marks and lose splinters the
same way. `java dev.primordia.core.HullWearPreview outDir [hull] [film]` draws it all without the game.

A shot that only just goes by an enemy ship still hits it: 0.8 blocks and 0.04 more for each block of distance
(`AimRules.miss`), because both ships move and a pilot sees the other a moment late. Never a ship with no quarrel with the
pilot, a beaten one or a player's.

### Adrift and terms (B1 step 4)

An AI ship whose engines are out (as many pips as its class takes, or every pip they have) limps while its shield holds. Once its shield pool is empty too, it is adrift
(`core/voyage/fight/AdriftRules`): it stops, stops firing, throws sparks, and settles to the ground over a planet (in
the Deep it hangs where it is). Its knocked pips don't mend while it is adrift. After 3 minutes it mends and jumps
away. Hull hits still count, so it can still be shot down for its loot and the money drop. Ships that can't be
disabled give up their cargo when the Static lance stops them, as before: a ship a colony raid owns. The Gloam's can be
disabled and boarded too (design 4.9), for Gloam prizes.
A player's ship is never adrift.

**Escorts first.** While another ship of its party (the same side's, near enough to fight and with someone to fight, within 64
blocks) is still in the fight, a stopped ship is only covered: it isn't adrift, and its engines start again after 10 seconds. They wear out five times as fast from then on (`AimRules.PATCHED`), so it can be stopped again without sinking it. Beat the
others in that time and it goes adrift at once. A ship that runs, has struck, or is stopped itself covers nobody.

The claim: the team (the player's town, or the player with no town) that did the most system damage to it in the last
30 seconds holds it, and keeps holding it 60 seconds after its last hit leaves that window. Only the holder may take
its terms. B2's boarding reads the same claim.

Terms: when a ship goes adrift, or strikes its colours (its kind strikes, hull under 40%, shield down, nobody of its
side near), the players who marked it, hit it last or stopped it get a chat line with two buttons: **Cargo for
passage** or **Nothing**. Cargo for passage pays its whole strongbox, split evenly between the claiming team's players within 128 blocks of
the ship (reason `ship_terms`), and
drops half of its cargo in cases only the taker's town may open for a while (W's case rule). Then it leaves, and
nothing can hit it for 30 seconds while it climbs away. Terms pay once. The buttons run `/terms <ship> take|leave`,
which any player may use. On a controller, chat buttons need the pointer (View, with chat open); opening the offer from a key goes to B2.
The server option `boarding` (default on) is read by B2; off, an adrift ship only offers
terms.

### Money from downed ships (Spore's drop)

Spore's rule, whole: a ship shot down sometimes drops a little money, the chance set by its kind and the size by the
player's level (`core/voyage/fight/DropRules`, `ShipKind`). The money goes to the purse of whoever brought it
down, with the reason `ship_drop`; the item loot and the 1 in 4 hulk are unchanged.

| Kind | Chance | Class |
| --- | --- | --- |
| Fighter (every Corsair today) | 25% | A |
| Bomber | 40% | A |
| Raider | 60% | A |
| Interceptor | 30% | A |
| Gunship | 50% | B |
| Flagship | always | C |
| Merchant | never: it drops cargo | B |

The size is Spore's: a roll of 1,000 to 10,000 of its coins at the first step, then 1,500 to 12,000, 2,500 to 15,000,
4,000 to 20,000, 6,000 to 30,000, and 8,500 to 50,000 at the last, the same for every kind. The step is by the place the ship was met at ("How they fight"). A Corsair pays about 1,400 of them a kill on
average at first: pocket change beside a star, as in Spore. Nothing reads who fired last, their ship or how many they are. A
strongbox holds three times the drop, so a ship is always worth more taken whole than destroyed.
A ship taken by boarding can also be sold, and only its boarders decide about it (`docs/ship-interiors.md`, "What it gives").

What Spore does: a downed ship may drop money, the chance by kind, the size a roll between a least and a most looked up
by level. What we do: the same. Differences: Spore rounds to steps of 25 credits; the chances are ours; a merchant drops cargo, not money.

![A hulk](shipyard-hulk.png)

## Adding a module

A datapack or mod file, `data/<ns>/ship_modules/<name>.json`:

```json
{"kind": "engine", "name": "Ember engine", "description": "...", "class": "A", "mass": 30, "power": 1,
 "gives": {"thrust": 6, "hull": 4}, "cost": {"minecraft:iron_ingot": 1}, "unlock": "", "limit": 0,
 "join": ["front", "left", "right", "up", "down"], "open": "back",
 "boxes": [[2, 2, 0, 14, 14, 16, "ENGINE"]]}
```

`"size": [2, 1, 3]` makes it fill several cells as one piece: across, up and along, 1 to 7 each, with `boxes` over all of them (32 wide
and 48 long here). It joins and is open on whole sides. The work is done in one cell, the middle of its open side
(`ModuleVariant.heart`): that is where a wide cockpit's helm or a long door's way out is, so a big cockpit needs `"open": "front"`, or `"heart": [1, 1, 1]` to put its helm upstairs.
A ship saves only the first cell, the left, bottom, back one before it is turned, so never change the size of a module that is out:
ships that have it would have it over something else. The flight check lets those fly and be refitted, and refuses new ones.

A maker's variant also has `"maker": "choir", "base": "tank"` and `"unlock": "maker:choir:tank"`.

A mark of a line has `"line": "gourd_cell"`, the same in every mark, in the order of their ids. `"skin": {"hull": "E8DCC0",
"trim": ..., "engine": ..., "glow": ...}` gives any module its own metal, with or without a maker.

**The lines that come with the mod** are written by `python3 tools/ship-parts/make.py [sheet.png]` from
`tools/ship-parts/parts.csv` (every planned part and its numbers) and the shapes, words and prices in the script. A row's
`phase` is 1 when it is in the game, else the later phase it is planned for. Don't edit the files it writes, or
`primordia/ship_lines.txt`, by hand. An id is for good: ships are saved with it.

Every part is drawn by hand, whole and in metres (`metres.py`: a cell is 8 m wide and long and 3.5 m high), to the outline, size and
joining sides of the part it answers to, so that a ship people know can be laid out the same way. One shape serves a series: its
marks differ in their numbers and in a small tally on the back.

`blocks.py` then rebuilds every drawing from whole cubes on one grid (it needs numpy), so that the ships look like Minecraft: a
slope is a flight of stairs, and nothing is thinner than a few pixels. A cell is 64 pixels wide and long and 32 high, sixteen to
a block. What stands still is built from cubes of 4 pixels; guns, gear, shields and what moves from cubes of 2. A thin plate
that lies on a hull becomes the colour of the cubes under it. `ModuleSkin` paints the parts as walls of blocks, whose edges meet
from part to part, and `ShipMesh.shaded` darkens corners and gaps as the game does between blocks. A coat of paint is the colour a part gets, whatever its maker's own is; without one it keeps its maker's.

`whole_part` in `make.py` says where each is:

| File | What |
|---|---|
| `engines.py`, `drives.py`, `landers.py` | engines, star drives, landing gear and bay doors |
| `stores.py` | reactors, energy cells and holds |
| `arms.py` | guns and ward shields. A gun stands on what is below it, else hangs from what is at its left (flipped: at its right), else upside down from what is over it |
| `cabs_and_rooms.py` | cockpits, bridges, rooms and docking collars. What bulges out of a cockpit's cells shows only while nothing is there |
| `iron_and_dome.py`, `parlour_lantern_works.py` | the hull shapes of those makers |
| `from_pictures.py` | parts that no model shows, drawn from pictures and measured against the builder's own grid in them |
| `the_rest.py` | the first gears, the equipment, and the great bows and noses |
| `plates.py`, `hulls.py` | the words for every hull shape, cockpit and room, and which rooms each maker makes, with their cells (`KINDS`) |

Eight parts are held back, because nothing shows what their counterparts look like (`WITHHELD` in `make.py`): their find,
`withheld`, is never given, so no list shows them and no pad builds them, while a ship that has one keeps it.

Twenty-five rows of `parts.csv` are not built at all (their phase isn't 1), for the same reason: four Coffer and three Pantry holds, the five great
rooms, the three Lofts, the Dome frontier cabin, and all the equipment but the Baffles, the Hunch, the Grounding mesh, the Chaff pods, the Seed
reactor and the Outrigger mounts.

**Rooms**: the five makers each make the same sixteen, in the same sizes, and each does the work of the plain module it is copied from
(`hulls.ROOMS`). An armoury holds nine slots, and a stair is an empty landing: a ladder leads up or down from any room that is
joined to one over or under it. `insides.py` lays out what stands in a room only where there is a picture to go by; the
others have their maker's walls and floor and the pieces every such room has.

A part half a cell high still takes a whole one. A size or a joining side should not change once a part has been in a release. It
has changed three times so far, the second time when every part got its true size and the last when the makers' quarters became two cells long: ships built before fly on, and at their next refit
whatever no longer joins has to be put right. Hull shapes add hull and mass and nothing else. One for a flank joins to its left;
flipping it makes the other side's. A nozzle may stand up to 3 sixteenths out behind.

**Numbers and prices keep the order of the parts they answer to** (Sky, 24 Dec 2026): a stronger one there is stronger here and a dearer one dearer, on
our scale. `price` in `parts.csv` is that price in iron ingots, and `bill` in `make.py` makes items of it. A few parts have no number to go by and keep ours. The order is
kept inside a class for every kind; the level a star drive reaches, the ranks and the caps are ours. So some parts are plainly better than others and cost more:
`ShipyardTests.makes` checks that no part of a class opens as early, costs as little and does as well at every number as one of a line. Shields stop at 65.
Holds are whole rows, and energy whole units, so close neighbours there tie.

**What hundreds of modules cost**: faces painted alike share one spot on the modules' texture (`ModuleSkin.shared`), so it
grows with the number of different looks, not of modules. It is 4,096 wide (`ModuleSkin.WIDTH`), and a test keeps it under 4,096 high. A joining client is sent only the modules a datapack changed or
added (`ContentPipeline.syncPayload`), because it has the mod's own.

A maker is `data/<ns>/ship_makers/<name>.json`: `name`, `blurb`, `standing` (what a licence needs), `allies` (needs an
alliance), `sold` (false: never), `temperaments`, `rest` (takes the temperaments nobody lists), `skin` (four tints) and
`ships` (names for the ones on offer).

`gives` takes `thrust turn seats cargo pens hull energy make ring belt carry shield turret` (`turret`: a hardpoint that fires by itself, see Fighting), and four that change how a part works
against the plain one: a reactor's `mend` (how fast knocked-out pips come back), a drive's `throw` (the mass it carries its
whole range, plain 480) and `spool` (how long it charges), and a shield's `refill`. A cockpit's `stations` is how many of the crew, the pilot among them, can work a system, with none for no limit:
the crew stations are, in order, the gunner's seat, the operator's and the engine station's, and the first `stations - 1`
of them work (`ShipStats.works`). A seat past that still carries someone, but its belt and the engine station's power do nothing.
A vault or a Baffle has `found` (how often Corsairs find the ship on a planet), a Grounding mesh `em` (how long what an EM weapon
stunned stays out) and its own `refill`, which adds to any shield's, and Chaff pods have `lock` (how long a Seeker takes to lock onto the ship), and a Hunch has `aim` (how long the ship's own Seekers take to lock on).
Of each of those only the best part aboard counts. All but `throw` are in hundredths of the
plain part's, and one left out is plain. `unlock` is a find, such as `ring2`, `corsair` or `rank4`, or several that are all
needed: `corsair+rank9`. Any module of kind `shield` puts the Ward shield on the belt. `boxes` are sixteenths of the cell, then a `ShipMesh.Mat`, then `gear`, `ramp` or `gun` for one that moves (`gun`: a barrel, which turns after the pilot's eye and jumps back as it fires). A file that is wrong is
skipped with the reason in the log. A ship with a module nobody has any more keeps it: the flight check names it.

`joints` say how it looks beside others (`ShipMesh.shown`), so that a ship reads as one hull and not as a pile of boxes:

```json
"joints": [{"side": ["front"], "with": "open", "boxes": [[1.5, 1.75, 16, 14.5, 9.25, 16.75, "hull"]]},
           {"side": ["left"], "with": "joined", "hide": [1]}]
```

`with` is `open` (nothing there), `joined` (any module it joins), `room` (one people walk through) or a module's kind.
With `"unless": ["down"]` it isn't so while a module is joined below: a gun that stands on something doesn't also hang from the wall beside it.
`hide` leaves out some of its own boxes by number and `boxes` adds others, at most a sixteenth and a half outside the cell.
They are looks only: they never move a seat, a hit box or a number. A module on its own shows none of them, and a maker's
variant with as many boxes goes by its base's. Plates that face each other over a small gap run on across it
(`ShipMesh.plates`), and faces nobody can see aren't drawn.

Two faces in one plane that look the same way and share some of it would flicker through each other as the camera moves. Where
parts meet that can't be kept out of their files, so `ShipMesh.apart` sets one of them back by 0.06 pixels as the ship is put
together. One that is drawn a hair out from its plate stays in front, then the part before the piece that joins it to the next,
a lamp before plates, and the larger. `HullFlush` in the tests looks for any that are left: every part alone and with
another, and whole ships.

The ids of modules that were ship parts before are the old ids (`tank`, `fuel_scoop`), because the rest of the game
still asks for a `ShipPart`.

## Saves and share codes

`ShipLayout.encode()` is one line, on the ship's record, on its body and in Copy:
`m1|name|hull paint,trim paint|tool,tool|module=cells;module=cells`. `decode` also reads every design from before modules.
A layout with a glow colour or painted sections is written as `m2|name|plates,trim,glow|tools|modules|coats`; one without still as `m1`, and both are read.
Class C was 7 x 5 x 9 up to 0.33. A layout with a module or a painted section at a cell those codes had no digit for (under -1 or over 8) is written
as `m3`: as `m2`, with `z`, `y`, `x` for -2, -3, -4 and `a`, `b` for 9, 10. No older code reads or looks any different.
Plans from Walk mode are in `WalkPlans`, by owner, each with the design it was planned on: a tag older saves don't have, so no version step.
`primordia_voyage` is at version 5: the step from 4 puts each owner's one ship in a hangar, and the one from 3 turns each record's hull and design into a layout. The conversion
gives the same ship every time, so a body in an unloaded chunk and its record agree.

## The body in the world

`ShipBody.of(layout)` works out two things from the modules:

- **One square box to move with**, as wide as the ship's narrower side (3 to 7 blocks) and as high as its hull (1.2 to 5).
  It never turns.
- **Up to 16 boxes to be hit and clicked by** (`ShipHitBox`, a NeoForge `PartEntity`), each round the modules in 2 by 2 by
  2 cells. They follow the ship round every tick. A hit or a click on one is one on the ship.

The biggest ship covers 14 by 18 blocks. A ship called to a pad with no room over it comes down on the nearest open ground
instead, within the town's reach, and the owner is told how far and which way (`ShipEntity.settleAt`). With no such ground,
or when an older save loads it inside blocks, it goes straight up to the first free place, at most 24 blocks
(`ShipEntity.settle`). Either way it still counts as on the pad, the owner gets in with the Shipyard's Board button
(`Voyage.board`), and nothing aboard is lost. No block is ever broken to make room.

Boxes marked `gear` fold into the cell above once the ship is 6 blocks up, and those marked `ramp` lie down only when it
stands on the ground. Gear is each client's own and only looks; a ramp follows what the server says and is walked on while down.

## Standing on a ship

![Riding on top of an Ark in flight](ship-stand-on.png)

A ship is solid to players: they can walk, jump and stand on it, and go along with it as it flies and turns.

- `HullWalk` (pure) moves a body among the ship's boxes, one for each module as drawn, in the ship's own directions, so a
  ship that points between two compass points is no harder to stand on. `OnHull` does it on the walker's own client.
- Whoever jumps stays with the ship until they are over nothing for a moment. The view turns with the ship.
- The server lets someone who stands on a hull be off the ground (`ShipEntity.holdWalkers`), and a ship that leaves for
  space gives them slow falling.
- Only players: creatures and dropped things still go through.

## Flying smoothly

- **The view.** The game takes a rider's view from their head, which follows the mouse once a tick. `LocalPlayerMixin` takes it
  from the mouse itself for anyone aboard a ship. The chase view comes in at once when something is behind it and goes back out slowly.
- **Someone else's ship.** `Glide` (pure) is a spring that follows the server's messages, for place and heading, about four ticks
  behind. The game's own way lurches when a message is late, and shows headings in steps of 1.4 degrees.
- **The pilot's messages.** `VehicleSpeedMixin` lets a ship go as far between two ticks as it could have flown in up to two
  seconds (`ShipEntity.reach`), instead of ten blocks, so a pause on the line doesn't throw it back. A hit no longer stops it in the air.
- **Weight.** An ordinary ship takes 14 ticks to come to its full turning rate and as long to stop, and starts to stop in time
  (`SteerRules.turn`). Its bank and nose are drawn on a spring (`SteerRules.roll`), up to 32 degrees.
- **To measure it:** `./gradlew runClient -Pshots=smooth` flies a Dart in an even turn and logs how uneven the pictures were.

## The view from a seat

- **First person** (`HelmClient.view`, `ShipCockpit`): everyone in a cockpit looks out over its dash. Whoever shares the module or sits
  further forward isn't drawn for you (`ShipMesh.inTheWay`), so the gunner sees the target and the pilot sees the sky.
- **From behind**: the view stands over the ship (`SteerRules.over`), so the ship lies under the middle of the picture. The white cross is
  where a shot would land, orange on something it can hit; the small teal square is the way the ship really goes while it comes round.
- **The dash**: speed, height, coordinates, hull and energy on the left; on the right the places near the ship with the way to each from the
  nose. Inside the ship the console beside the helm has the same as a map. A dot on the compass is a place.
- **Places** (`Charted`): your pad, town, outposts and Nests, cities you have met, Trade Posts and Waymarks that have been found, and in
  space the bodies of the star. The Survey scanner adds camps, cities and Waymarks within 1024 blocks until the server stops.

![The dash](ship-dash.png)
![The view from behind](ship-behind.png)

## Mending

A ship that stands at a dock mends 2% of its hull a second (`Voyage.mend`), and the screen says when it starts and when it
is whole. Nothing mends it anywhere else but its own Repair pack.

| Dock (`ShipTools.atDock`) | Price |
| --- | --- |
| Its town's pad | free |
| Its town's outpost | free |
| The Trade Post of an ally | free |
| The Trade Post of an empire that trades with the town | credits, by the share of the hull that is missing and the ship's class (`Yards.mendPrice`), asked for on the yard page of the empire's screen |

A **Workshop** aboard (`Workshop`) mends a little away from a dock: while a player works at its Fitter's Bench or stands within
3 blocks of it, 1% of the hull every 3 seconds for one iron ingot from the hold, only after 30 seconds unhit, never past 60%,
and never a crippled ship. However many stand there, it is one mend at a time.

The **Repair pack** is a belt tool: a quarter of the hull for 0.9 energy, then two minutes before the next. It does nothing for a
crippled ship.

## Crippled

A player's ship is never destroyed. At no hull it is crippled (`ShipEntity.cripple`, `ShipRecord.crippled`), smokes, and everyone
aboard is told once. It stays where it is with everyone and everything aboard: cargo, creatures, rooms.

- It can't fight: weapons, the Ward shield and every other tool are off, but the Lift beam still sets creatures down.
- It flies at 40% of its speed, turns at 60%, and its drive takes twice as long. Energy still comes back.
- Nothing hurts it further. Corsairs and empire ships leave it, and nobody else can board it or open it.
- A ship with nobody aboard can't be hurt by other players while nobody of its owner's town is online (`ShipTools.spared`).
- One that falls out of the bottom of a world is set down as a tow does it, without using the day's tow.
- With a quarter of its hull back it is fit again (`ShipRules.stillCrippled`).
- **Tow** (`Tows`): the pilot presses the ship power key (N) at the helm. After 60 seconds, called off with the same key, the ship and
  everyone aboard are set down on the town's pad, or at an outpost if one is nearer. It is free, once a game day for each ship,
  and still leaves it to mend. With no pad and no outpost there is no tow.
- **Patched by a teammate** (`Crews.second`, `CrewRules`): a ship flown by someone of the owner's side that stays within 24 blocks
  for 5 seconds makes it fit again, with a quarter of its hull. It is free, once in 10 minutes for each owner, and a crippled ship
  can't patch another. A dock mends the rest.

![A crippled ship and what its pilot reads](ship-crippled.png)

Ships saved as wrecks before this load as crippled, with what they owed for the rebuilding cancelled. One that has no body stands on
the pad again the next time its owner uses it.
## How a ship flies

`FlightRules` (pure) is the whole model. The pilot's own game runs it once a tick and the server checks the result.

- **Throttle.** W and S move it from -30% to 100% and it stays (`throttleStays` in the client settings turns that off). It
  stops at nothing on its way back. X cuts it. With no throttle and no keys the ship brakes to a stop. The gauge left of the
  middle shows the throttle, how fast the ship really goes, and where it turns best.
- **Push.** Engines push along the nose. Top speed is `ShipStats.speed` as always. A light ship gets there in 1.2 seconds
  and the heaviest in 4, by mass against thrust. More mass is never quicker, and a test checks it.
- **Hold.** Everything else is the jets: sliding with A and D, rising and sinking with Space and Ctrl, stopping, and
  bringing the ship's way round to its nose. How well they do it goes by the Turn number. Air helps. In the Deep there is
  none, so ships drift through a turn, haulers most.
- **Turning.** Best between 40% and 70% of top speed, 60% of that flat out. A hauler takes longer to swing than a racer.
- **Boost.** R: 1.6 times the push, up to 1.35 times top speed, for 3 seconds (4.5 with an Afterburner), then 8 seconds'
  wait. It costs a tenth of a unit of energy. The server decides (`ShipEntity.boost`).
- **Landing.** Under 8 blocks the gear is out, the ship levels itself and, at 40% throttle or less, sinks no faster than
  `FlightRules.sink`. A touch-down over 7 blocks a second costs up to a twentieth of the hull, never the last tenth.
- **What the server allows.** 1.2 times what the ship can do now (with its boost if it has one), saved up for two seconds
  (`FlightRules.refill`). A message past that is refused and the ship set back.
- **No boost while crippled.** The server refuses it and says why. A ship crippled mid-boost loses it at once, and the wait for the next boost is saved with the ship.
- **Set back.** A pilot's message that takes the ship further than that allowance puts it back where it was. A ship the game
  moves itself (a tow, a dock, a world change) starts with a full allowance. Messages that come late and all at once
  are never judged a hard landing.

## Moving parts

A ship has channels that say what it is doing (`ShipAnim.On`): throttle, boost, turn, climb, drift, brake, speed, gear,
ramp, collar, spool, load, shield, hit, energy, and aim and tilt (where the pilot looks). Each module's file says what its
boxes do with them (`ShipAnim.Does`): glow, pulse, flicker, spin, swing, slide or stretch. So a maker's module moves without
code of its own. A box can wait for others with `"span": [0.2, 0.8]`, moving only while its channel is in that stretch, and
`"ease": true` starts and stops it gently. `"sided": true` turns it the other way on a flipped module, for a door hinged at
its edge or a flap that drops on one wing as it rises on the other. Boxes are drawn where they stand on a still ship.

- Every game works the channels out for itself from what the ship already sends (`ShipEntity.animate`) and eases them a
  little each tick (`ShipAnim.Running`). The only new synced value is the star drive's charge, `ShipEntity.setSpool`, in
  twentieths, which the star travel work feeds while a jump charges.
- Engines burn with a flame that grows with the throttle and flares on a boost, drawn see-through and glowing after the hull.
  Vanes swing with the turn and the climb. Reactors pulse faster with load, drive rings spin up with the spool, and lamps
  dim as the cells run low.
- Landing gear goes in steps, as on an aircraft: the doors swing open, the leg folds back and up into its well, and the
  doors shut under it. Coming down it runs the other way. A lamp on each leg is lit while it is down. Legs are full length: a
  landed ship's belly stands about a cell (two blocks) off the ground, and gear on a flank reaches a cell further down than gear
  under the belly.
- Every bay door has a **frame** round a doorway 2 blocks wide and 2.6 high (`ShipDoor`), taller than a deck, which is 2: it stands
  half a block out before the hinge and up past the module's cell, each in its maker's look (`landers.frame` draws it; the plain
  door's is in its file). The frame is a joint for the open side, which the flight check keeps clear, so it never changes a ship's
  size, seats or hit boxes, and it is not solid. Nothing of the module itself stands in the doorway before the hinge, and a ramp is
  no wider than the doorway (`ShipyardTests`). Something built over the cell the door opens to can stand in the frame's top.
- The bay door's ramp swings up shut before take-off and leans down to the ground once the ship has landed. `ShipRamp`
  lays it on the ground there is, looked at once a second: its leaves run out as far as they are needed, at up to 55 degrees.
  While it is all the way down it is solid (`ShipEntity.footing`). It follows `ShipEntity.landed`, which the server sends.
- Wings have a flap at the back that rises in a climb and works as an aileron in a turn, opposite on each side. A fin's rudder
  swings with the turn.
- Tools follow the pilot's eye: a turret under a tool mount all the way round and from a little above level to well down, a
  gun on a hardpoint or under the cockpit 25 degrees across and 15 up or down. They turn a little behind the eye, and the
  recoil kicks along the barrel wherever it points. Every game sees it from the pilot's head, which it already has.
- The ship gives on its legs when it touches down, harder the harder it lands, and shakes a little on a boost and before a jump.

## Speed you can feel

All drawn and played on each player's own game from the ship's speed (`SpeedFeel`, pure, and `client/ShipFeel`,
`client/ShipSounds`). The server sends nothing for it. Each part has a client setting: `shipFlames`, `shipWind`, `shipLight`
and `shipSound`.

- **Wind, in air.** From 40% of top speed streaks run past the glass, thicker and longer with speed, bluer in rain.
  Vapour comes off the wing tips in a hard turn or a steep climb, and a wake through cloud height. Within 6 blocks of the
  ground the ship blows up dust from the block below, snow, spray off water or leaves. The view widens up to 8
  degrees, scaled by the game's FOV effects.
- **Bent light, in the Deep.** From 60% of top speed the stars ahead bunch toward the nose and turn blue and those behind
  spread and redden, the way light really does it (`SpeedFeel.seen`, `shift`). On a boost each draws out into a short line.
  How hard they bend is eased and drawn between ticks, so a turn or a boost never moves the sky in steps.
  As a jump charges, lines run in from the edges of the picture toward its middle. Off with another mod's shaders.
- **Sound.** Layers, not one loop: an idle hum, a burn whose pitch and loudness follow the throttle, a roar on a boost, wind
  in air (louder from the cockpit), the hull's deep hum in the Deep, the spool's rising tone and a boom at the jump, and
  gear moving. Others hear a ship where it is, higher coming and lower going. The files are made by `tools/sounds/synth.py`.
  For those aboard, the engines and the Deep's hum fade out between 10 and 15 seconds of steady burn, and three seconds off
  the throttle bring them back (`SpeedFeel.droned`, `heard`). The boost, the wind and the spool are always heard.

## Fighting

Ship against ship (`core/voyage/ship/Combat`; design: project file `handoff/shipyard-parts/parts-and-flight.md`, section 3).

| Rule | What Spore does | What we do | Difference |
| --- | --- | --- | --- |
| Shield | a belt tool that soaks damage while it drains energy | the Ward shield is still a belt tool that drains energy, but while up it holds a **pool** of its module's `shield` in hundredths of the hull (50 on the plain Ward). Hits take the pool first; what it can't hold reaches the hull. After 6 quiet seconds (3 with a player at the engine station or an engineer of 2 pips or more, `Combat.calmSeconds`) it refills at 8% a second, scaled by the SHIELD pips (half with none, +25% for each boost pip). The belt shows how full it is | from a share off each hit to a pool (Starfield's shield generator) |
| Weapon kinds | the laser and pulse lines and the proton missile | each belt weapon has a kind: the Beam is light (1.5 on shields, 0.85 on hulls), the Pulse cannon and Ground bomb are slugs (0.6, 1.15), the Seeker a missile (1, 1.1) | ours |
| Missiles | the proton missile homes | the Seeker locks first: keep the target near the crosshair for 2 seconds and it launches, paid only then. Losing the target loses the lock. `ShipTools.shakeLocks` breaks every lock on a ship (for the boost) | ours |
| System damage | none | a hit that reaches the hull may knock a pip out of the system nearest the shooter (10%, more for big hits, never over half) for 20 seconds; crew at the engine station mend them four times as fast. Up to 3 pips a system. Knocked pips are taken off the power the system runs on, so the ship is slower, its spool longer, its shield refill slower | ours |
| EM | none | the **Static lance** (rank 3 tool) harms no hull and no shield, and a raised shield stops it. Past that it knocks a pip out of a player's ship, the engines' first, and wears an AI ship's engines ("Aimed fire"). A colony raid's ship whose engines stop gives up its cargo and limps away, and has nothing more to drop | ours |
| Particle beam | none | the late weapon (rank 6): hold attack to strike within 56 blocks, 1 on shields and 1 on hulls. Less a second than the Beam up close, and the thirstiest weapon there is | ours (Starfield's particle beams) |
| Turrets | none: the pilot fires one tool at a time | a **Turret** module (a hardpoint, rank 3) sits on the ship's top, sees all round and overhead but never down through its deck, and reaches 32 blocks. It never picks a target: it fires at the ship's **mark**, what a crew weapon last hit or locked (for 10 seconds), or a monster or Corsair the gunner in seat 2 looks at. Up to 4 a ship. All turrets that see the mark fire as one volley every 1.5 seconds (2.5 each, slugs; the WEAPONS pips set the pace), for 0.02 energy a turret, paid only when it lands; a volley waits while this crew has just hit the mark, so it never adds to the crew's own shot, and never costs them one. It counts as the crew's shot for standing and burns. Only with someone at the helm or the gunner's seat, never on a crippled ship | ours: turrets that follow the crew, so nothing aboard starts a fight by itself |
| Guns that are modules | none: a weapon is a belt tool shown on a hardpoint | a hardpoint with a `gun` (`{"tool", "energy", "cooldown", "range", "damage"}`) **is** its weapon: it puts that tool on the belt with its own numbers (`ShipLayout.tool`), and takes it along when it goes. One gun of each tool a ship, or a **pair**: the same gun twice (`ShipLayout.guns`), which fires as one shot from both barrels with twice the damage and the energy, and weighs, costs and draws power twice. A pair of launchers sends two missiles, and a pair of lances counts twice. Its cooldown is never under 10 ticks, as long as a hit protects, and its range never over 64. With `turret` instead of `belt` it fires by itself; turrets of different tools take turns, sooner after each other. The ship's guns share a trigger (`ShipLayout.waits`): changing guns doesn't skip a reload. Plain belt weapons keep their own. `ShipyardTests.balance` holds the best belt of every class and rank to 1.25 times what the best plain belt does, counting the time a hit protects, and with pairs to twice that | Starfield's 155 ship weapons by maker, class and style |
| Weapons by rank | stronger lasers, pulses and missiles are unlocked and bought | a ship gets stronger by its parts: nothing multiplies a gun's own numbers. Each rank from 3 to 10 opens weapons, and in every line a mark that opens later is no weaker than the ones before (`ShipyardTests.ranksOpenStronger`). Mark numbers go by class first, so a class B mark 3 can open before a class A mark 2 | Starfield's weapons, unlocked as Spore's are |
| Weapon groups | one tool at a time | every belt tool already has its own key, so each weapon is its own group, and they share the one WEAPONS system | Starfield's three groups are the belt's keys here |
| Multiplayer | single player | the gunner fires, the pilot may too; the engine station mends. A player's ship weapons do three quarters of their damage to another player's ship (`Combat.BETWEEN_PLAYERS`), so that a pair doesn't end a fight before a shield matters. PvP keeps its rules (`BeltRules.mayHurtOwned`) | none |

The Gunner station is the **Gunnery** room (`docs/ship-interiors.md`): it adds a seat, and its desk takes a player from inside to the gunner's seat.

## Power in flight

`PowerRules` (pure) shares the reactor's pips between five systems. Each wants as many as its modules draw.

| System | Short of pips | Each pip past full, up to 2 |
| --- | --- | --- |
| Engines | speed and turning down to half | +8% |
| Drive | the wait before a warp up to twice as long | -20% |
| Shield | mends down to half as fast, drains up to twice as much | the same two, by 20% of the wait |
| Weapons | cooldowns up to twice as long | -10% |
| Tools | Lift beam and scanner reach down to half | +10% |

Power fills engines, drive, shield, tools and weapons in that order until someone changes it. No ship from before modules
wants more than its reactor makes, so by itself each flies exactly as it did; a test goes through every one. To keep that
true the fittings and tool mounts draw nothing, so the tools column only ever shows a boost.

Many old ships now have power to spare (a Dart makes 10 and wants about 5), and it is theirs for free: two pips past full on
the engines puts one 16% over the speed its numbers show, and past `ShipStats.MAX_SPEED` if it was near it. The numbers in
the Shipyard are the ship with every system just full, not a hard limit.

The sharing is one packed number on the body, synced and saved, and `Jumps.carry` and a recall copy it to the new body. The
arrow keys move it (`ShipPowerClient`, all rebindable). The server checks that whoever asks sits at the helm or at the
engine station.

![Power in flight](ship-power-hud.png)

## Flying

![The cockpit](ship-cockpit-view.png)
![From behind](ship-chase-view.png)

- **Steering**: the ship comes round to where the pilot looks, at its Turn at most (`SteerRules`). A and D swing the view, W and S
  go and back off, jump climbs. Hold Left Alt (Evade's key on foot) to look about without steering; the view swings back when it is let go. On the
  ground the pilot looks round freely until they take off. `steerByLooking = false` in `primordia-client.toml` turns the ship with
  A and D only, and the view goes with the nose. `lookAroundToggle` makes the key a switch.
- Only the pilot's own view goes with the ship. Everyone else's stays where they turn it (a game test holds it to that).
- **First person** (`ShipCockpit`): the module the viewer sits in is left out of the ship and a frame with open glass is drawn in
  its place, with live screens at the helm and the engine station. It is the same for every maker's cockpit and every body.
  The frame fills the cell the seats are in and the eyes are at the middle of its dash (`ShipMesh.eye`), both measured from the cell's size. The
  picture tips with the ship unless `shipLeans` is off. Hands and what they hold aren't drawn.
- **Third person** (`HelmClient.view`): behind the middle of the ship, far enough for all of it, and never through blocks.
- A body is drawn smaller in its seat if it wouldn't fit, and tips with the ship. What it can be hit by stays as it is.
- The pilot's own game moves and turns the ship and tells the server, as with any ridden thing. Who that is, the server decides
  and writes on the ship (`ShipEntity.able`).

The pilot's own game turns the ship and tells the server, which holds it to half again its turning rate, with a second's worth
saved up for a late message (`ShipEntity.holdTurn`, `SteerRules.allow`). Past that the heading is set back.

## Seats

Nobody falls out of a seat. Sneaking gets off within 3 blocks of the ground and goes inside the ship higher up; a ship with
no bay door says to land first (`ShipEntity.letsOff`). In creative flight it lets go anywhere. Riders have air under water too.

The owner has the helm, or a friend who may fly the ship if they sit down first. Everyone else gets the first free seat and can move on with B: the second seat is the gunner, the
third the operator, and the last is the engineer's on a ship with an engine station. The engineer has no tools.

## Built around your body

Any body may fly any ship. How well it does comes from `core/craft/CraftRules` (as for vehicles, `docs/vehicles.md`).

- **Cockpits come in sizes** (`CockpitFit`). A module's `gives.fits` is how tall a body it holds, in tenths of a block: Pod cockpit 11, Great cockpit 25. One without it holds 1.85 blocks, or
  2.5 if it is longer than a cell or above class A. A pilot who is too tall turns up to 30% slower and sees dark edges. The flight check says so as a warning, and its Fix
  swaps the cockpit.
- **Arms.** With a hand to spare, or with somebody else aboard or a gunner, tools cool down as their numbers say. A pilot with one pair waits 15% longer, one with no arms 35%. A third job is the
  engine station, as if it were manned.
- **Senses.** Whoever sits at the engine station watches the map, and so does a pilot with a hand to spare, or one who is alone. Sharp eyes see places up to half as far again, pick out some nobody has
  scanned, widen the Survey scanner, and call out hostile ships with no lookout. A body with echo sense or a side line hears unmet places within 512 blocks.
- **Empires** build for their own people (`EmpireYards`): a ship you buy may have a cockpit that is small for you.

## Later

Step 5 is done: rooms inside each ship that follow its design, and docking (`docs/ship-interiors.md`). Step 5b makes the inside feel like it is in the ship: doors, sound and shaking, the sky in its windows and the crew at the helm are done; the land below comes next, and then step 6, a better editor.
