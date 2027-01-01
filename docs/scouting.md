# Scouting: sight, sound, scent, tracks and hideouts

What a party notices comes from the bodies in it: their eyes, noses, ears and feel for heat. How tracks are left and last, where hideouts are and what teaches the skill are Bannerlord's
rules, with one unit of its map as 8 blocks and one hour as 1,000 ticks. `core/skill/ScoutRules` has the numbers, `core/sense/Senses` is what a body brings, worked out from its parts and
never saved, `neoforge/skill/Tracks` does it and `client/TracksClient` draws it. The skill opens in Civilization, with the parties there are to see. Not playtested.

For the skill, the best of the player and the heroes with them counts. So it does for each sense: a party has every sense that one of them has, and the best eyes among them.
No body is shut out of anything: without a sense you notice less, later or from nearer by.

## The four senses

| Sense | Given by | What it does |
| --- | --- | --- |
| Eyes | Any part in the eyes' place | See others, find prints and read them |
| Nose | `antennae`, `detail_antennae`, `chin_barbels`, `head_jowls`, `mouth_snuffler`, `mouth_muzzle`, `mouth_tendrils`, `mouth_tusks`, `mouth_long_bill`, `arm_tentacle`, `leg_tentacle`, `leg_insect` | Finds tracks by scent, in the dark too, and reads the scent |
| Ears | `ears_long`, `ears_pointed`, `ears_round`, `ear_plates`, and every part with Echo: `antennae`, `detail_antennae` | Hear others that nobody sees |
| Heat | `eyes_slit`, `eyes_beads`, `strider_bristles`, and every part with Thermals: `thermal_sails` | Shows who is near at night |

A part says so in its file, in an optional list `"senses": ["nose"]` of `eyes`, `nose`, `ears` and `heat`; names nothing knows are left out. A tier of a part has the senses of its part.
What a part gives is on its card in the editor and on its page in the Journal. Of 5,200 wild species (100 worlds, 13 kinds of land, 4 each), all have eyes, 46% a nose, 26% ears and 8% feel heat.

## Sight

- **By day** a party sees 96 blocks times its eyes: 0.6 + 0.4 x perception / 17, from 0.6 to 1.6. 17 is the perception in the middle of those species (`ScoutRules.PERCEPTION`), so an ordinary
  body sees 96, as everybody did before. A body with no eyes counts 0.6. The body everybody begins with has a perception of 12 and sees 85.
- **By night** half of that, and all of it with Night eyes.
- **Scouting** adds 0.48 a point, and talents what they say.
- **Height** adds a block for each one over 4 that the player is above the ground below them, up to 64. The ground is the highest block under them that isn't leaves, so flying
  counts, and a hilltop or a tower doesn't.
- 480 at most in all. A body without eyes sees 57 by day and 28 by night before it has learnt anything.

Others are seen inside that times 1.1 less half of e^(-their number / 200), so few are seen later than many, and 0.7 times that in woods.

**Hearing** (only with ears): others are heard within 64 blocks and 0.24 more a point of Scouting, 1.5 times that with Echo, and half of it in rain or thunder. Neither night nor woods nor how few they are
changes it. Whoever is heard and not seen is **heard**: somebody is there, and about how many, as a track tells it.

**Heat** (only with a feel for it): at night, others within 48 blocks are seen as by day.

It decides when a leader is warned of an enemy (`Meetings`) and which lords, armies, robbers and caravans the players and their parties put on the [Atlas](atlas.md). Who is only heard is a ring there,
"Somebody, heard", with about how many they are, and the warning says "You hear somebody on the march". Once they are seen they get their name, and the leader is told again. The Hall and the cities and
castles a town holds see 200 blocks, whoever it is. Points add no pace: only talents do.

## Tracks

- Lords, robbers and caravans on the move leave one each hour, with odds of 0.5 and 0.01 more for each of them. Players' parties never do, nor lords in an
  army or before a city.
- One lasts up to 28 hours: longer after many, half as long in snow. They are kept in memory only, so a restart is a rain.
- Four times an hour each player's best scout looks as far as 0.8 blocks a point. They find one when their skill is over
  -75 + 100 x its age / 28 hours + 100 x how far / their reach + what the party has under 100.
- **By its prints**: the last of those counts ten times at night, unless the party has Night eyes. Without eyes the reach is 0.6 of that.
- **By its scent** (only with a nose): at night as by day, and 1.25 times as far. Never while it rains on the track.
- Prints are looked for first. Only the finder sees the track: what they found it by on the ground, a mark on the Atlas, and what it tells while they stand by it.

Footprints lie on the ground, more abreast where more went. A scent is one to three ribbons that drift low over the ground the way they went: red in long dashes for eaters of meat, green in short ones for
eaters of plants, and amber, long and short by turns, for eaters of both.

Each 25 points tell one thing more, if the party has the sense for it. Without it that takes 1.5 times the points, and what takes over 300 is never told.

| Told | Read by | With the sense | Without |
| --- | --- | --- | --- |
| How many | Eyes | 25 | 37.5 |
| How long ago | Nose | 50 | 75 |
| How fast | Eyes | 75 | 112.5 |
| How well trained | Eyes | 100 | 150 |
| Lord, robbers or traders | Eyes | 125 | 187.5 |
| A lord's food | Nose | 150 | 225 |
| Laden or not | Eyes | 175 | 262.5 |
| Enemies or not | Nose | 200 | 300 |
| Whose people | Nose | 225 | never |
| Who it was | Nose | 250 | never |

The line begins with what the track was found by: "By its prints" or "By scent". Bannerlord tells of horses and captives where ours tells of the
troops' tier and the name. Numbers are given from and to, ten wide at first and exact at 300. The colour of the prints tells friend from enemy once the track does.

Who a city has lost leaves a scent too (`docs/city-missions.md`): any nose finds it within 24 blocks, whatever its skill, and it teaches no Scouting.

## Hideouts

Each hour a player may spot a robbers' hideout inside 1.2 times their sight, with odds of 1 - (how far / that)^2. Their sight counts 1.5 times with the sense that fits the ground: a nose
in woods, ears in a cave biome or a world with a roof, a feel for heat at night, or, in the open by day, eyes of 1.2 or more (a perception of 25.5, such as two pairs of compound eyes give). Who feels heat also looks with the sight of day at night.
Anybody of a town who comes within 40 blocks sees it too. It stays on their Atlas until it is cleared or left ([roaming parties](roaming-parties.md#hideouts)).

## Who notices you

- **Your body.** Rival lords, robbers and raiders notice a player's party from as many times as far as its leader's body says: 0.6 + 0.4 x size / 1.45, from 0.8 to 1.25, and 0.8 times that if it has
  Stealth. Its size is the cube root of its width, height and length in blocks, and 1.45 is the one in the middle of the wild species (`ScoutRules.SIZE`). Caravans take no notice of players.
- **Their people.** A rival party sees as far as its [people](peoples.md) are awake. One of the day sees 72 blocks at any hour, as before. One of the night sees 96 at night and 48 by day. One of dusk and dawn
  sees 96 then (from 10,500 to 14,500 and from 22,000 to 3,000 of the day's ticks) and 72 otherwise. Everything a party on the roads notices others by is that much more or less: whom lords and patrols go
  for and run from, the robbers they see, and the traders and players robbers wait for. How strong friends near by count for is as it was.

## What teaches

| What | Experience |
| --- | --- |
| A track found, by eye or by nose | 4, more for an old one and for a small party, times 10 for an enemy lord, 4 for robbers and 3 for an enemy's caravan |
| A hideout spotted | 500 |
| An hour at the head of a party | By its pace and size, more in woods, deserts and snow |
| A city met | 400, for the town's leader |
| Land nobody has been near for a minute, a chunk | 10 |
| A structure on such land | 100 |
| An empty map used | 50 |
