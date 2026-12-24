# Tribe tools (Spore parity, brief T)

Spore's tribal stage gives a village twelve tool huts. Primordia's huts already cover gathering, building, healing,
the pen and the drums; brief T adds the rest. Part T-a: the three weapons, the chief's staff, the alarm drum and Show.
Part T-b: the instrument stands, fishing, the firepit and the food pile.

## Weapons: Club Rack, Axe Rack, Spear Rack

Three small huts, one of each per tribe, staked from the Huts tab and raised by builders like any hut (30 food each).
Code: `core/tribe/Weapon`, `TribeGear`, `HutKind.RACK_*`, `neoforge/tribe/TribeTools`.

| Weapon | Spore's | Ours |
| --- | --- | --- |
| Club | best in a close fight | +20% attack |
| Hand Axe | best against buildings | +10% attack; a blow on a rival's Totem counts 2 |
| War Spear | ranged | +15% attack (the Watch Post spear's old bonus); thrown at 3.5 to 10 blocks every 2.5 s |

- Who takes one: hunters and guards (a rack set for anyone arms guards too, so they gain its attack). A rack is set by the chief using it with an empty hand: anyone, hunters only, or
  guards only. A member takes the nearest rack set for its job, else the nearest rack set for anyone.
- A member with a weapon who follows the chief hacks at a rival's Totem it stands next to (chief within 16 blocks),
  only while the tribe means to attack that rival: it is hostile, one of its guards has fallen, or the chief struck
  one of its members in the last 30 seconds. A camp visited with a gift is never touched.
  The Totem falls after 24 points of blows (club and spear 1, axe 2). Only the rival's own player tribe can do this.
- Tribes saved before the racks that had a Watch Post own a spear rack that needs no building (save `tribe_work` v3),
  so their hunters hit exactly as hard as before. The guard's shield stays at the Watch Post.

## Chief's Staff

Crafted (sticks, a bone block, a feather, a gold nugget). The chief uses it on the Totem once to raise it. From then
on members within 16 blocks of the chief, or of the Totem while the chief is away or offline, work 10% better (every
job skill +0.1) and take a tenth less from each blow. Players never: PvP is untouched.

Held out at a rival's Totem by someone who may command the tribe, once its staff is raised, the staff demands
tribute, once a day per rival. A rival yields when the tribe's Show is
at least 1.5 times its own: it hands over up to 30 food and the meter drops 3. Otherwise it refuses and the meter
drops 6.

## Alarm Drum

Crafted (leather, planks, a note block) and put down on the tribe's land. Any player of the tribe's side may strike
it; others only hear a boom. When a raid begins, a guard strikes it by itself if the tribe has a drum and a guard. With
a raid on, the alarm sets the Defend order and every grown member, whatever its job, takes the nearest weapon. When the
raid ends the tribe goes back to the order it had, and the weapons go back on their racks.

## Show

`TribeRules.standingShow`: 1 per rack or instrument stand owned, 0.5 per member, the members' average outfit points,
2 for the raised staff. Shown on the Totem's Tribe tab beside the member count. Used in exactly three places:

1. A rival that settles near the tribe starts up to 15 meter points warmer (1 per 2 Show).
2. A full band's good performance counts for two only with Show 8 or more (switched on with T-b's instrument
   stands, which add to Show). When it counts once for want of Show, the chief is told the Show it has and needs.
3. The staff's demand: whether a rival yields (a wild rival's Show is its members, its instruments and its chief).

It never changes a fight number. Worked out on the server and sent with the Totem screen.

## Instrument stands: Drum Stand, Flute Stand, Horn Stand

Three small huts beside the Drum Circle, one of each, 20 food each. Spore's rival asks for instruments in turn and
members holding the one named play it; ours already had the rival chief call for the Hide Drum, Reed Flute or Tusk
Horn, four calls a performance. The stands add the members' part. Code: `HutKind.STAND_*`, `TribeWork.stands`,
`MusicRules.bandAnswers`, `neoforge/tribe/RivalMusic`.

- A stand at home counts as bringing its instrument: the chief no longer has to carry all three.
- With kin playing along (the band, `MusicRules.BAND_FULL`) and a stand for the instrument called, the band answers
  the call itself if the chief hasn't after 3 seconds. With one stand a band answers about a third of a big rival's
  calls, with three all of them.
- The rival's personality sets a favourite it calls more: plant-eaters the flute, meat-eaters the horn, omnivores the
  drum, mouthless kinds none.
- Each stand is 1 Show. Evening drums at the Drum Circle keep their Strength.

## Fishing: the Fisher

A tribe job opened by the Larder, which stocks its Fishing Spear. Code: `core/tribe/FishingRules`,
`neoforge/tribe/Fishers`, `data/primordia/jobs/fisher.json`.

- A fishing spot is found, not built: water at least 3 by 3 and 2 deep, open above, within 32 blocks of the Totem.
  The fisher stands at the bank, catches 3 food per catch at skill 1 (every 4 s, the pace of a gatherer fishing while
  it forages), carries up to 24 and brings it to the store. With no water in reach it looks again after a minute.
- Skill comes from speed, arms, paddle legs, side fins and grasping hands.
- Each spot (an 8 by 8 square of water) holds 24 food a day and refills at dawn, so a big tribe needs more water or
  other food. The day's catch is one number on the server: two tribes fishing one pond share it, first come. It is
  kept in memory only, so a server restart refills every spot early.
- A fisher keeps fishing when food runs short (it brings food already), like a hunter.
- Auto job counts leave the Fisher at 0; the chief sets it on the Jobs tab.

## Firepit

The camp's hearth campfire near the Totem is the Firepit. Code: `neoforge/tribe/Firepit`, `TribeGear.fueled`.

- At dusk (with the dusk meal, while the chief is on) it takes 2 logs from the Totem's stores and is stoked through
  the night: dawn meals cooked on it heal a quarter more. A camp with no campfire near the Totem gets one beside it at
  the first dusk with logs.
- Without logs it still burns as the hearth always has: members and healers light it, the dusk ring gathers round it,
  and lit fires keep night prowlers off. Only the meal bonus needs logs, so a tribe from before the firepit loses
  nothing. The chief hears once when a stoked fire first goes without, not every night.

## Food pile

The Larder shows the store as stacked bales, barrels and crops: one block per tenth of the food cap (at least one
while any food is kept). Code: `neoforge/tribe/FoodPile`. Display entities only, rebuilt every 5 seconds and at once
when raiders carry food off, so a raid visibly shrinks it. Nobody can pick it up. It moves with a rebuilt Larder,
goes when the tribe is disbanded, and blocks left by a tribe that is gone are swept from loaded worlds each minute.

## What Spore does and what we do (T-b)

| Mechanic | Spore | Ours | Why different |
| --- | --- | --- | --- |
| Instruments | Horn, maraca, didgeridoo huts; rival asks for each in turn | Drum, flute and horn stands; the rival chief calls, the band answers what has a stand | The game already ships three instruments as items; keeping them keeps saves and recipes |
| Favourite instrument | Some tribes prefer some | Set by the rival's diet trait | Players can read it from the body |
| Fishing | Fishing hut; members fish at the shore | Fisher job at any 3x3, 2-deep water; day's catch per spot | Minecraft water is everywhere, so a daily cap keeps it from replacing farms |
| Pinning spots | (none) | Not done | Brief's chief pins were optional; spots are found by the fisher |
| Firepit | Centre of the village | Campfire beside the Totem, fed 2 logs a night | Gives logs a tribe use |
| Food pile | Visible food pile, raided | Display blocks by tenths, shrinks on raids | Not real items, so no duplication and nothing to grief |

## Multiplayer

- Racks are huts: built inside the tribe's claim and protected as huts are. Setting one needs the right to command
  the tribe; raising the staff is the chief's; any member of the tribe's side may strike its drum.
- The alarm ends only when the raid ends, and raids already need the chief at home, so nothing here acts against an
  offline tribe.
- A rival's Totem can be felled only by members of the tribe it belongs to, as only that chief may break it by hand.
- Stands are huts like racks. The firepit's logs come only from the tribe's own stores.
- Fishing spots inside another side's land are never fished; unclaimed water is shared, one catch number per spot.
- The food pile is the store made visible: display entities, not items, so nobody can take from it. Taking food is a
  raid, under the same rules as now.
