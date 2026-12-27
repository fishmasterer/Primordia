# Squads

Up to eight trained citizens who serve together. A player's town and a rival city keep their garrisons as the same thing, after
Mount & Blade II: Bannerlord. A player's town has squads now (below); rival cities' garrisons still use their old guards.

Rules: `core/civ/war/Squad` and `SquadRules`, tested by `./gradlew civTests`. Saved with `neoforge/civ/war/SquadNbt`. Numbers:
the `squads` section of `civ_tuning.json` (`SquadTuning`). Wages, prices and experience follow Bannerlord's figures; drill, the
strengths and what weak foes teach are ours. None is playtested.

| Tier | Rank | Strength | Wage a day, each | Better parts, each | Experience to the next, a squad |
| --- | --- | --- | --- | --- | --- |
| I | Levy | 0.6 | 5 | | 2,400 |
| II | Guard | 1 | 7.5 | 37.5 | 4,400 |
| III | Veteran | 1.5 | 12.5 | 62.5 | 7,200 |
| IV | Elite | 2.25 | 20 | 125 | 10,400 |
| V | Champion | 3.2 | 30 | 250 | 13,600 |
| VI | Paragon | 4.5 | 42.5 | 250 | |

- **Experience.** A squad has one pool of points (`Squad.xp`), the only thing about its learning that is saved. Every blow that lands
  teaches the squad that struck it, won or lost: 0.4 x (its own power + 0.5) x (the foe's power + 0.5) x the hundredths of its health it took, and a hundred
  more for felling it, where a tier's power is (2 + tier) x (10 + tier) x 0.02 (`SquadRules.lesson`). A fight nobody sees gives 0.9 of that. A fight against foes less than half as strong,
  or a skirmish without a raid, gives a quarter. Points are added when the fight is over.
- **Drill** at the Barracks gives each fit member 100 a day as a Levy, 30 as a Guard or Veteran, and nothing above. A better
  Barracks and a good leader multiply it.
- **Upgrading** is the player's to do: enough experience, bodies that can be it, a part of that sort and tier found, a level 3
  Barracks from tier IV, and the price. What is left over of the experience is kept. A small squad needs as much as a full one.
  A newcomer costs all the steps the others were given.
- **Troop.** What its members are (`Troop`, from `data/primordia/troops.json`): a tree of names for each kind, each tier with its own.
  Their body decides which lines they can start on, and the player picks one at each fork, for good. The kind's traits say who
  beats whom (`SquadRules.edge`).
- **Braces from behind.** Every brace (the horn line of each land) grows its horn again over the hips from tier III: one, then two,
  then three (`troop_rump_3..5` on the `hips` seat), so that it can be told from behind. The art is the same for every species.
- **Grown, not stuck on.** A part of a troop's line is settled on the body it is drawn on (`CreatureLook.settle`): the middle of its
  root is moved into the skin of that species, and if the part hides an eye from ahead, from the side or from between the two, it is
  moved a little on the body and only then drawn smaller, until the eye shows. It is worked out once for a look and kept. `TroopSeats`
  (tests) checks every land's troops on every wild species: no piece of a part may hang clear of the body, and no part may hide an
  eye. `java dev.primordia.core.TroopSeats <land> <worlds>` prints the table by part with the worst cases.
- **Land troops.** A town raises its land's own twenty troops (Desert, Swamp, Snow, Plains, Forest, Badlands, Savanna, Jungle, Coast, Hills): that land's own twenty troops, five of them elites, instead
  of the common ones. The Snow has guards, jaw chargers, runners with a white wind crest, tusk rammers with a grey shoulder hump, and
  elites that are both. The Plains have guards, maulers, grapplers with red pincers and a row of hooked spines down the
  back, braces, and elites that guard and brace. A forest has guards, maulers, the Swamp's two kinds of spitter, and elites that
  spit from far off. The Badlands have guards, braces, jaw chargers, runners, and elites with jaws behind a shield. The Swamp has guards, braces, two lines of spitters (fast at 16 blocks, slow at 24) and elites that spit from
  behind a shield. The Savanna has runners, running
  quill throwers, braces, standing quill throwers and elites that throw on the run; throwers grow an orange fan of quills over the hips
  (`troop_quill_3..5`). The Jungle has runners, running maulers, guards, jaw chargers and fast elites with jaws. The Coast has guards,
  maulers, braces, pincers and elites with pincers behind a shield. The Hills have guards, maulers, rams, quill shooters at 24 blocks
  and elites that shoot and brace. Every land now has its own troops; the common ones serve only where no land is known.
- **Strength** is shared between health and damage: each is multiplied by its square root (`Rank.body`).
- **Wounds.** Who falls is hurt for 2 days, or 1 with a healer. When the fight is lost, a quarter of the fallen are gone for good.
- **Filling up.** One joins a day. At most a quarter of a town's citizens serve.
- **Pay.** After 3 days without, a squad stands down.
- **Militia** are citizens, not squads: a tenth of them at Order 50, twice that at 100, none at 0, each worth half a Guard.
- **Days** are whatever the owner counts by: a town's online days, a rival city's server days.
- **Species and home** stay with a squad when another side takes it in. Home says whether it is a rival city or a player's town.

## In a player's town

`neoforge/civ/war/Garrisons`, saved in `primordia_garrisons`; `core/civ/war/TownSquad` adds who the members are.

- **One Barracks, one squad.** A finished Barracks gets a squad of Levies. When the Barracks goes, its squad stands down.
- **Who serves.** Families only. At dawn of each online day one citizen joins each squad with room: a guard in no squad first, then
  someone with nothing to do, never one pinned to a job. A squad the player fills by hand stays as it is. A member's job is held at Guard (`Garrisons.pins`).
- **Leader.** A befriended creature, kept as the crew leader of the group `squad/<id>`. A good one drills the squad faster, as does
  a level 2 Barracks. It can be wounded, never lost.
- **Dawn** (`Garrisons.dawn`): wages from the town fund, wounds, drill, then one new member. The Hall's "Needs you" list names
  squads that went unpaid and squads that are ready for better parts.
- **At its post** (`GuardPosts.man`): squads take the Guard Posts before other guards, those who shoot first on the high ones. Who has a post holds it; the rest patrol. A siege engine's post always makes its crew Watchers. A guard with no troop
  fights as a Brawler. A post only says where a guard stands: it takes siege engines but no weapons, and a shield or bow hung on it before
  26 Dec 2026 goes back to the first of the town to come within 8 blocks.
- **Traits** (`SquadMoves`): the shielded take half from shots in front, the shock troops hit shields and spears harder, spears and
  shields stop a charge, a charge's first blow knocks down, and anyone struck from behind takes more.
- **Falls.** The first fall of a night is a 40 second rest, as before. The next takes the member out of the fight. When the raid is
  over the fallen are hurt, and if it was lost a quarter of them are gone.
- **Nobody home.** The town holds if its strength is at least half the number of raiders, and its strength decides how many fall
  (`SquadRules.fallenUnseen`).
- **Militia.** While the alarm lasts, the grown citizens nearest the Hall arm and stand before it. They go down, and never die.
- **Old saves.** The first time a town is seen, its guards fill its Barracks as squads of Guards. Guards who find no room go on as
  before and fill the next Barracks.
- **Army pages** (`client/TownArmyPage`, `ArmyCallUp`, `ArmyUpgrade`, sent by `TownArmyPayload`), beside the Citizens page, for the
  leader and stewards (`TotemActionPayload.ARMY`). Army lists the squads apart from the companions who lead them. Call up picks
  whose families serve and in which squad. Upgrade shows a squad's tree and what the next step still needs.
- **Order wheel.** The first four squads each have a wedge, with the guards' orders and two of their own: Close up and Spread out.
  On the town's own land a whole squad obeys; past its edge only a war party follows.
- **Sieges** are as they were: a siege still counts and fields the town's guards by number.
- **No weapons.** Troops carry no weapons or shields: their parts are their weapons. A shooter with no shot of its own fires what its
  troop's parts do. They take nothing from a weapon rack, and no sword from a player.
- **Your own species** is dressed like any other as troops. The player and their citizens keep the design.
- **Looks.** A cloth in the town's colour and the banner on one member (`core/anim/SquadMarks`). Land troops also grow the parts of
  their line (`core/look/TroopParts`, art only, `parts/troop_<name>`): shield, horn, jaws or tail club, in one of three bone styles
  by species, or a spitter's throat sac or trunk and the glands or stack on its shoulders, and the Snow's crest, tusks and hump, which are the same for all, and a mantle with shoulder horns on elites. `TroopLook` and `TroopBody` draw the body younger or older and bigger
  with the tier, 0.8 to 1.35 of its species' size; the hitbox stays the same.

## On the march

`neoforge/civ/war/Armies`, saved in `primordia_armies`; `core/civ/war/Party` and `PartyRules`.

- **An army is a record.** Up to 3 squads set out with a player from within 96 blocks of their Hall (March on the Army page). Whoever
  is well leaves the world: the whole creature is kept in the army's file. They stay citizens and squad members. `Garrisons` is
  the one place a squad lives, a `Party` only names it, and being away is looked up (`Armies.away`).
- **One banner bearer** walks behind the player, made anew from a member's body, never saved and never hurt. Its flag
  (`core/anim/ArmyFlag`) shows how many march, and the cloth turns to whoever looks, so the number reads from every side.
- **Pace.** As fast as the slowest troop, a third faster while its leader is ahead. With no player near, the record walks a straight
  line. It never changes dimension: it waits for its leader. Within 64 blocks it is with them (`Armies.with`).
- **Orders** on the order wheel off the town's land, for the whole army: Follow me, Hold (camp) and Back to posts (home).
- **Leader gone.** It waits 5 minutes for a leader who left the game, then goes home.
- **Meanwhile at home** those who march defend nothing, drill nothing and can't be changed. They are paid and heal. A squad whose
  Barracks went stands down when it is back.
- **Coming home.** They stand by the Hall as soon as somebody is there to load it, and stay in the file until their chunk has been
  saved with them. An old copy of one who marches, from before a crash, is dropped when it loads. Setting out writes the file at once,
  and each body says itself whether it is out.
- **For a battle:** `units` (each squad and who can fight), `fighter` (a new creature for the field, for a member or for a squad that
  knows nobody by name), `fell` and `learnt` as they happen, so a battle that never ends loses nothing but its ending, and
  `fought` at the end: a beaten army goes home.

## Rival armies

`neoforge/civ/war/RivalArmies`; `core/civ/rival/CityArmy`, kept by its city in `primordia_rival_cities`.

- **Raids walk.** On the day of a raid the city sends 1 to 3 squads of its garrison, about as many as the raid needs. It sets out
  early enough to be there by dusk. The raid begins at dusk, or in the night, once it stands outside the town, with no more
  raiders than it has left. From another dimension a raid comes as it did before.
- **The city misses them.** Those who are out don't count in `RivalCity.guards`. With two squads or more, one stays. A hurt soldier serves
  again after 2 days, and a dead one's place is filled after 6 (`CityRoster.wounds`).
- **On its way** it goes as fast as a troop walks, round the land of every town but the one it is after. For 40 seconds at most it goes
  for someone of that town within 48 blocks who is on nobody's land and leads no bigger army. Then it leaves them alone for 2 minutes, and after a talk or a battle for 5.
- **It turns back** when it is beaten or gives way (`docs/battlefields.md`), when the raid is barred (a truce, a treaty, a siege of its city), when nobody
  from the town is on, and when raids are switched off. Beaten, there is no raid. After a draw it goes on.
- **One banner bearer** in its city's colour carries the number, as with a player's army.
- **For a meeting or a battle:** `near`, `units`, `bearer`, `hold`, `fell`, `fought`, `giveWay`.

Tests: `GarrisonGameTests`, `CivTests`.
