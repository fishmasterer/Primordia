# Tide Pool stage

The optional first stage. A player who picks **Begin in the sea** at a crafted Nest hatches as a **Spawnling**, a
swimmer about 0.18 blocks long, in the water by that Nest. They eat Drift Food, grow through five steps, evolve in
the Swim Editor, and at full size crawl onto land as their first creature body. **Begin on land** skips it.

## Rules (in `dev.primordia.core.tidepool` and `dev.primordia.core.stage.StageRules`)

| Rule | Value |
| --- | --- |
| Growth | 5 steps, 60 / 90 / 120 / 150 / 180 growth (600 in all), about 12 to 16 minutes. Saves from when it was 750 keep their step and their share of the way to the next |
| Size | 0.18, 0.24, 0.30, 0.36, 0.43, 0.50 blocks tall at each step, a little more with every size-up between; full size is the smallest land body |
| Food | Any morsel 6 growth and half a heart, no DNA (size-ups, steps, kills and crawling out pay). Eaten within 0.4 blocks, and pulled in from 0.9 (1.8 on a phone) if your mouth takes it |
| Size-ups | One every 30 growth (5 bites), 20 to full size. Nothing takes one back |
| DNA | 20 / 25 / 30 / 35 / 40 per step, 60 for crawling out (210), plus 4 for each size-up, counting what hunting has paid since the last (80 in all) |
| Diet | 65% or more meat: carnivore. 35% or less: herbivore. Otherwise omnivore |
| Swim parts | Grown: step 0 tail fin, basic mouth, basic eyes; 1 side fins, filter mouth; 2 stalk eyes; 3 dorsal fin; 4 compound eyes. Found (40% per kill, only from a swimmer that wears it): jet fin from a Glimmerfry, fangs from a Needlemaw, quills from a Stingbell, back spikes from a Shellmite, snout barb from a Lurkjaw, spark gland from a Ringfin, sucker mouth from a Leechling, ink sac from a Bloatfin, cilia from a Nipper; the Old One's crest from beating the Old One (a 40% roll for each fighter) |
| Drying out | 10 seconds out of water, then 1 damage a second |
| Sea start | Needs 24 water blocks within 12 blocks of the Nest |

## Size-ups and what they pay

A step is up to 30 bites apart, so a Spawnling also grows a little every fifth bite (`TidePoolRules.SIZE_GROWTH`): 2, 3, 4, 5
and 6 times in the five steps, the last being the step itself. Each has a ring of bubbles and a note, one higher each time through the step.
Dying, a Leechling or another's sucker mouth can cost growth but never a size-up, so none is ever earned twice.

**Every diet is paid at one pace.** A swimmer you kill leaves its own bits plus 4 (`killBits`), because a hunter has to catch its food,
and of plants if your mouth takes nothing else. A size-up pays 4 DNA less what hunting has paid since the last one (`sizeDna`), so a
grazer earns what a hunter does. A swimmer-bot that ate only plants, only meat, or both reached full size in 44 to 62, 47 to 68 and 61 to 76
seconds, with 230 to 236 DNA each (a person takes far longer; it is the ratio that counts).

**Driving a hunter off pays what killing it does**: the same DNA, once for each swimmer, and the same food, of the kind you eat. Back spikes that prick
it, quills that poison it, a zap while it is after you, a part it fears and shaking a Leechling off all count. It flees for 5 seconds
and leaves the water once it is out of sight. A Spawnling that has held still for 10 seconds earns nothing this way.

**The small ones scatter** for 2 seconds when you kill something or drive it off within 6 blocks of them.

**One rule of size.** Smaller than you is food or flees, your size is a fight, bigger is danger. The step a kind starts to flee you at is
worked out from its height (`Kind.fearsStep`), so what you see is what you get. The Nipper, Leechling and Linkworm are the exceptions: they
are small or thin but dangerous for longer.

## The show (`core/tidepool/PoolJoy`, `client/PoolJoys`)

What pays off is seen and heard by the player it happened to, each bigger moment with a bigger show: a bite, a kill or a hunter driven off,
a size-up, a glowing morsel, a growth step. Sparks fly, the body swells and springs back, the edge of the screen glows in the body's
colour, the view widens for a moment and DNA flies to its count. The glow only ever eases, so moments close together make one long glow and never a flicker.
The client setting `spawnlingRewards` (0 to 200, usually 100) says how strong it all is; at 0 only the sounds are left.

- **Runs of bites.** Bites within 3 seconds of each other ring up the scale, with richer colours, up to 8. A run that ends says nothing and costs nothing.
- **Glowing morsels** (`GlowMorsels`). Two in each step, a tenth and just over half of the way through it, always. Each is put by the nearest hunter
  (or brings one), shines from 20 blocks off, stays until it is eaten, and is worth three bites to any mouth. It says nothing about the diet.
- **Weeds.** Swimming fast through kelp, seagrass or sea pickles shakes 3 bits loose at once, every 8 seconds at most. The weeds then shed nothing
  by themselves for 6, so it is the same food, sooner.
- **Hunters** driven off pale and yelp, deeper the bigger they are. Small swimmers scatter in a shimmer.

Nothing here is a draw of luck, a countdown or a streak to keep, and it must stay so.

**The zoom-out test** (`core/tidepool/SeaZoom`, client setting `spawnlingZoom`, off). The drawn seabed is 2.8 times its own size to a hatchling and eases
down with each step to its own at full size. Fewer pieces are drawn while they are big. Blocks and swimmers keep their size.

## How it plays

- **Hatching.** The first use of a Nest offers Begin in the Sea or Begin on Land. The sea needs a pool by the Nest.
  A ship takes them there (`docs/opening.md`).
- **The Spawnling body.** 3 hearts at hatching, 8 at full size. Fast in water and slow on land, it dries out after
  10 seconds out of water (rain keeps it damp). Armour does nothing, and its bite is its own size whatever it holds (see "Fights a Spawnling can win").
  It respawns in its pool, or hatches on land if the pool is gone.
- **Drift Food.** Plant bits drift off kelp, seagrass and sea pickles (plankton in open water), at most 10 around
  you. Fish and squid leave meat when killed nearby. Swim into a bit to eat it, if your mouth allows.
- **Micro-swimmers.** Glimmerfry grazers race you for plant bits and flee you. Needlemaw hunters chase Spawnlings
  below growth step 2 and grazers. Killing one pays hunt DNA (3 or 6) and meat. They exist only around Spawnlings.
- **Giants.** Cod and salmon brushing past a Spawnling below step 4 sometimes snap at it (1 heart). Pufferfish,
  drowned and guardians hit twice as hard.
- **The Swim Editor.** Meeting a called mate (V, then swim to it) opens it; after that B reopens it until you save, as in Spore, where the editor follows a mate call. It offers swim parts reached by growth, at
  the usual DNA cost.
- **HUD** (`client/TidePoolHud`, in the thin style of `docs/ui-kit.md`). It stands where the Creature stage's does: one growth bar in
  five parts over the hotbar, gold at full size, with the creature's own face, "Growth 2 of 5" and its DNA to the left, and its zap and
  ink to the right. The icon by the food is the diet its meals point to. Minecraft's air bubbles are
  gone, as a Spawnling never runs out of air: drops of moisture have their place while it dries out. A line over the hotbar has the
  key that calls a mate, once there is DNA for it, and at full size the way out. There is no pack roster or goals.

## The life of the sea

The pool fills up as a Spawnling grows, so the extra length brings something new instead of only more food
(cell-stage research, points 1, 2 and 4). Code: `core/tidepool/MicroSwimmers`, `FeedingSpots`, `SeaFlora`;
`neoforge/tidepool/MicroSwimmer`, `FeedingSpot`; `client/SeaLifeClient`.

| From step | Kind | What it does |
| --- | --- | --- |
| 0 | Glimmerfry (prey) | Schools of 1 to 4, races you for plant bits, flees you. 2 meat |
| 0 | Needlemaw (hunter) | Chases Spawnlings below step 2, then flees them. 2 meat |
| 1 | Stingbell (drifter) | Pulses slowly, never chases, stings anything touching it (half a heart). 1 meat |
| 2 | Shellmite (prey) | Armoured (10 health), creeps on the seabed. 4 meat |
| 3 | Lurkjaw (ambush) | Lies still on the bottom, lunges at Spawnlings below full size within 3.5 blocks. 3 meat |
| 4 | Gulper (apex) | 0.95 blocks, always bigger than you, hunts everything; everything small flees it. At most one nearby. 8 meat, 25 DNA |
| 1 | Ringfin (orbiter) | Circles the nearest Spawnling or Glimmerfry school at 2 blocks, closing 0.4 a lap; after 3 laps it darts through for half a heart and swims off for 2 seconds. Easy to bite as it passes. Flees you from step 3. 2 meat. Wears the spark gland |
| 2 | Leechling (parasite) | Small and fast. Latches onto your back and drains 1 growth every 2 seconds, never health and never below the size you have reached. A sprint-swim dash, brushing a block or weeds at speed, a zap or a friend's bite knocks it off, stunned for 3 seconds. At most one on you; back spikes keep it off. 1 meat, and 3 growth back when eaten. Wears the sucker mouth |
| 2 | Spitfry (shooter) | Keeps 5 to 7 blocks away and fires a slow spine every 3 seconds (half a heart). Spines fly straight, can be dodged and break on kelp, seagrass and blocks. Backs off inside 5 blocks and flees inside 3.5. 2 meat |
| 3 | Bloatfin (puffer) | Grazes and is harmless until bitten or crowded (3 others within 1.2 blocks), then swells to twice its size for 4 seconds: it can't be hurt and shoves everything about 2 blocks back. Bite it when it shrinks. 5 seconds before it can swell again. 4 meat. Wears the ink sac |
| 0 | Driftjaw (slow seeker) | Slow and never gives up (it follows from 32 blocks), but anything outswims it; it teaches fleeing. Chases Spawnlings at step 0, flees them after. 2 meat |
| 0 | Pebbleshell (pool ball) | Can't be eaten or hurt. Swim into it or bite it and it flies 1 second the way it was pushed, hitting each swimmer in its path for half a heart (credited to you, so a kill pays). Rests on the bottom. A toy and a weapon |
| 1 | Popbladder (water balloon) | A drifting sac. Bite it and it bursts: a shove about 2 blocks out, 3 plant bits, and a noise that wakes sleepers. Harmless food with a kick |
| 1 | Seepling (leak) | Grazes and flees you. A Spawnling's bite never kills it: it leaks a meat bit every half second for 4 seconds as it flees, so you can follow it and feed without killing |
| 2 | Nipper (mosquito) | Darts in, bites once for half a heart, flees for 6 seconds, comes back. One bite kills it. Wears cilia |
| 3 | Linkworm (caterpillar) | A head and a chain of 4 to 6 segments. Only the last piece can be bitten: each segment bitten off is 2 meat and makes it 15% faster; the head is last. Its head bites (1 heart) |
| 4 | Kelpcoil (apex) | 0.8 blocks, ribbon-thin. Lives in kelp and seagrass and sees you there (hiding no longer saves you at step 4), but lets go the moment you swim out of the weeds and drifts back to its bed. Only spawns in a weed bed. At most one nearby. 6 meat, 20 DNA |

**The size ladder.** Every step turns hunters into prey: they stop chasing you and flee you. Driftjaws from step 1, Needlemaws from 2,
Ringfins from 3, Nippers, Spitfry and Leechlings from 4. Lurkjaws and Linkworms hunt you until full size, the apexes always. As you
reach the step, every swimmer of a kind you just outgrew within 16 blocks turns and flees for 5 seconds, with one
sound, and a line above the hotbar names the kinds (`MicroSwimmers.outgrownAt`, `MicroSwimmer.outgrown`).

Hunters chase whatever is nearest, you or a fish. A kill no Spawnling made leaves one meat scrap that lasts 10
seconds and pays nothing, and a hunter that has eaten leaves fish alone for 30 seconds.

New kinds are not announced: you meet them (see "What a Spawnling sees and hears"). 6 micro-swimmers live around a hatchling, one more per step,
and one more again at steps 2 and 4 so the new kinds don't crowd out the old ones (`MicroSwimmers.maxNearby`).

**Every Spore cell mind has a swimmer** (decomp `eCellAI.h`): straight swimmer and eater (Glimmerfry), slow seeker
(Driftjaw), chomper (Needlemaw), orbiter (Ringfin), cannon (Spitfry), parasite (Leechling), caterpillar (Linkworm),
huff and puff (Bloatfin), sleeper (Lurkjaw), water balloon (Popbladder), mosquito (Nipper), pool ball (Pebbleshell),
leak (Seepling), and the dragon (the Old One, in its own pull request). The rest of each mind is data on the kind
(`Kind.mind()`): whether it schools (flocking: Glimmerfry), whether it ever attacks a Spawnling, whether it spares
Spawnlings below its own step (Spore's "won't attack the player while small"), and a sleep cycle.

**The sleeper.** A Lurkjaw is awake 30 seconds and asleep 20, from a random point in its cycle. Asleep, it lies on
the bottom trailing bubbles and ignores everything; a zap or a bursting Popbladder within 8 blocks, or a bite, wakes
it for a whole awake stretch.

**Parts-based minds.** Every swimmer acts by the parts it wears, so a datapack that gives one a part changes how it
plays: a spark gland zaps a Spawnling it is on (half a heart and a 1-second slow, 8-second recharge), an ink sac puffs
ink when bitten (Spawnlings close by are blinded 2 seconds), back spikes prick a Spawnling that bites it from above
(half a heart; a bite from below or the front is clean, so a Shellmite is still cheap for anyone who comes at its
belly), jet fins and cilia change its speed, and cilia sharpen its turns. Each kind's mind (flocking, the won't-attack
flags, its sleep cycle) is data on the kind, but kinds are still a fixed list: datapacks can change a swimmer's parts,
not add new kinds yet.

At most two pure hazards (Pebbleshells, Popbladders) live around one Spawnling, a Linkworm's chain is cut short to fit
the room left under the cap, and the nearby cap rises by one more
at step 3.

**Fears.** Each kind has a list of what it fears, as data (`MicroSwimmers.Kind.fears`: zap, poison, mouths,
spikes). A hunter within 3 blocks of a Spawnling that shows one breaks off for 4 seconds: a spark gland for zap,
quills or an ink sac for poison, fangs or a snout barb for mouths, back spikes for spikes. Needlemaws fear zap and
spikes, Lurkjaws poison, the Kelpcoil zap, Ringfins poison, Leechlings spikes and Spitfry mouths. The Gulper fears
nothing, but a zap stuns anything.

**Parts with a key.** The spark gland and the ink sac are the Tide Pool's two active parts. In the water they sit on
the first and second ability keys, and the screen shows a two-slot strip with their recharge when the body has
one (`core/tidepool/TidePoolLife`, `neoforge/tidepool/WaterPowers`).

| Part | In the water | On land later (`SwimPartsAshore`) |
| --- | --- | --- |
| Spark gland | A burst 1.5 blocks round you: 1 heart and a 2-second stun to every swimmer, and a Leechling knocked off. 8-second recharge; sparks crawl over the body as it charges | Touch shock: the next bite stuns for 1 second, 12-second recharge |
| Ink sac | A cloud 2 blocks across for 5 seconds: half a heart a second to swimmers inside, and they lose you while you are in it. 12-second recharge | A puff when a mob hurts you, once every 20 seconds: it loses you for 3 seconds |
| Cilia (no key, found on Nippers) | Much sharper turns: bites miss 10% more often; 15% slower | Senses and swimming, like other fins |
| Sucker mouth (no key) | Swim into the side of a swimmer, fish or squid bigger than you: you ride it and gain 2 growth a second for up to 5 seconds, each meat's worth logged as meat; then 5 seconds' rest. It eats its host: half a heart off the host with each gain (a kill this way pays as any kill), and the host thrashes to throw you | Drain bite: a bite heals you for a quarter of its damage |

Zap, ink and sucker never touch another player unless the server's `creaturePvp` is on (and never an ally); with
it on, a sucker clings to a bigger Spawnling and drains it, but never below the size it has reached.

**Feeding spots.** Each Spawnling has one spot 10 to 20 blocks away: a glowing plankton **bloom** (plant bits) or
a sinking **carcass** (meat), picked by what its mouth eats (omnivores get a carcass a third of the time). It keeps
8 bits around itself, gives 30 in all (a carcass 12), and moves on after 90 seconds or when left 48 blocks behind. Its glow shows
from 12 blocks plus the eyes: basic +6, stalk +10, compound +14, a second pair a little more. Grazers gather there,
and hunters follow them. A hatchling's (steps 0 and 1) spot is closer, 6 to 12 blocks. Kelp beds count too: a shed
drops one bit per food plant found, up to 3, looking as far as 6 blocks below you so a deep seabed still feeds you.
In open water plankton never runs out: with fewer than 5 plant bits around you, every shed adds one.

**Staying alive without hunting** (`core/tidepool/SwimDefence`, `neoforge/tidepool/SeaDefence`). Back spikes prick
whatever bites you from the side they sit on (3 damage per facing set, at most 6): spikes by the tail guard your
back against a chaser, by the head your front, on top above and level, on a side that side (both when mirrored), so
where you put them in the Swim Editor matters, as in Spore's cell editor and the biter leaves Spawnlings alone for 10 seconds, like
Spore's defensive cell parts. A snout barb adds 0.75 to your bite (at most 1.5), and a jet fin adds 12% swim speed
(at most 24%): the attack and speed parts, so builds differ. Quills poison a hunter chasing you within 0.8 blocks (1 a second per set, at most 3)
and make it back off, like Spore's poison part. In kelp, seagrass or sea pickles, hunters lose sight of you unless
they are within 1.5 blocks, as small cells shelter by viruses in agar.io. Each plankton bloom from step 1 on comes
with a guard that keeps within 4 blocks of it: a Needlemaw at step 1, a Ringfin at step 2, a Lurkjaw on the bottom at steps 3 and 4.

**Every part does something in the water.** Before this, side fins, the dorsal fin and the filter mouth only
changed the look. Each now has one job, as each of Spore's cell parts does (cell-stage research, point 5), and the
Swim Editor's tooltip says what a part does in the water instead of listing land stats a Spawnling doesn't use.
Code: `core/tidepool/SwimParts`, `SwimDefence`; `neoforge/tidepool/SeaDefence`, `DriftFood.filter`.

| Part | In the water |
| --- | --- |
| Side fins | Each pair gives a 15% chance that a bite misses (30% at most). Stingbell stings are contact and always land. In water only |
| Dorsal fin | Hunters and big fish judge you one growth step bigger: Needlemaws give up at step 1, snapping fish at step 3, Lurkjaws at step 4. The Gulper isn't fooled, and nothing starts chasing a hatchling because of it |
| Filter mouth | **Filter feeding**, a third way to eat besides bits and hunting (Thrive's filter feeders): held still in open deep water, it strains 1 growth every 2 seconds (about 30 a minute, against about 45 chasing plant bits), logging a plant for every 6. Not in cover, not at full size, so it is safe from the chase but not from being found |

**The Gulper's weak point.** Like Spore's epic cells, the apex has a weak point tied to a part: a Gulper that
bites a Spawnling with back spikes or quills chokes. For 3 seconds it hangs still coughing bubbles, can't bite, and
takes double damage, a window to bite back or swim off. Only the Gulper chokes.

**The Old One** (`core/tidepool/OldOneRules`, `neoforge/tidepool/OldOne`). The Tide Pool's optional boss, after
Spore's dragon cell. It is never rolled with the rest: now and then the server sends one past a Spawnling at step 3
or more, one per pool, out in deeper water. Until a step 4 Spawnling bites it, it is a shadow passing by that never
chases anyone; the only harm it does is to whatever swims into its mouth (2 hearts). A step 3 Spawnling's bite does
nothing, and land players can neither hurt it nor be hurt by it. A step 4 bite wakes the fight. It then cycles three
moves, each with a boss's tell of bubbles and a roar: a **gulp** (2 seconds, pulls what is in a cone before its mouth
and bites what reaches it: swim sideways out), a **tail sweep** (hits everything within 3.5 blocks at its own depth:
go over or under) and a **charge** along a line (get off the line). Its moves touch only Spawnlings in the fight: one who
never bit it is hurt only by swimming into its mouth, as with the shadow. After each move one of three weak spots on its
flank glows for 3 seconds, in turn from tail to head. Only a step 4 Spawnling's bite within 1.3 blocks of the open
spot counts; any other bite is turned by its hide. It has 90 health, plus 60% for each more Spawnling who joins, and
gives up, heals and swims off if no fighter is near for 10 seconds. A sucker mouth can ride its flank and feed there,
but never on a weak spot, and riding does it no harm. When it dies, everyone whose bite counted gets the same reward:
60 DNA, a line in the journal, and a 40% roll each for the **Old One's crest**, a swim part found nowhere else. The
pool it was sent to, and the pool of everyone paid, don't see it again for 3 days, which is the only thing saved (world data `primordia_tide_pool`).
Server config `tidePoolBoss` (default on) turns it off. All numbers are starting values for a playtest.

**Hunting** (`core/tidepool/SwimHunting`). The meat-eater's route has its own rules, so hunting is more than
swimming into things. A bite while sprint-swimming is a **strike** and lands 1.5 times as hard (the jet fin pays off
here). A Shellmite's **shell** halves a bite unless you have fangs or a snout barb to crack it, so those found parts
matter beyond the diet. A bitten Glimmerfry that survives **darts** away from the biter, so a school is chased down.

**Things to open** (`core/tidepool/PoolFinds`, `neoforge/tidepool/PoolFind`), Spore's food that is too big, its eggs and its ice. One lies 6 to 12
blocks from a Spawnling at a time, the next no sooner than 2 minutes after the last was opened, so they add little to the pace of growing. Only
Spawnlings can touch them, they are never saved, and each who helped in the last 10 seconds has their own roll for the part.

| Find | From step | By force | Without |
| --- | --- | --- | --- |
| Lump of food (of your diet) | 0 | 3 cracks. At steps 0 and 1 a plain bite only shoves it: charge it (1), or have fangs or a snout barb (1). From step 2 any bite cracks it. 5 bits in all | Swimmers that eat such food come to it from 8 blocks and gnaw a crack off every 4 seconds: eat its crumbs |
| Eggs | 1 | 3 bites, a bit each | Keep within 3 blocks for 20 seconds: two hatch, and there is a roll for the part of their kind (Glimmerfry; Shellmite from step 2, Bloatfin from 3) |
| Ice (cold water only) | 1 | 3 charges at step 4, or with fangs or a barb. 3 bits and a roll for the part of who is in it | Stay against it for 9 seconds, or zap it twice. Under the open sky it melts by day |

**A part at every step** (`SwimParts.OFFERS`, `neoforge/tidepool/PartOffers`). Each step from 1 to 4 offers one of two parts, a hunter's or a
grazer's, unlocked free: fangs or back spikes, a jet fin or quills, a snout barb or a spark gland, a sucker mouth or an ink sac. A small card at the right
edge shows both until you pick with the third or fourth ability key, which do nothing else in the sea. Choices wait, oldest first, and are
saved. If you already have one of the two, you just get the other. The one you left can still be found on its swimmer.

**Your parts hunt for you.** A swimmer killed by your spikes, quills, zap or ink, or by a Pebbleshell you knocked, is your kill: its hunt DNA, and
6 growth (`TidePoolRules.PART_KILL_GROWTH`) that doesn't count toward your diet. So a plant eater can live by its defences.

**Mouth-first biting** (`neoforge/tidepool/MouthFirst`). Sprint-swim into a swimmer, fish or squid with your front (within
50 degrees of where you look) and you bite it, as a strike, at most twice a second. It is the same bite as a click, so shells, spikes and
the flinch all apply, and the charge carries on through. Clicking still works. It never bites mates or players, a
swollen Bloatfin, a Pebbleshell (that one is knocked), or an Old One you aren't fighting. A sucker mouth that is ready takes hold instead.

**Fights a Spawnling can win** (Sky's playtest: hunting was impossible). Numbers in `TidePoolRules` and `SwimHunting`.

| Rule | Value |
| --- | --- |
| Bite | 2 half-hearts, and half a point more each step (4.5 at full size). A bare melee bite always lands in full, however fast you click. A held weapon, a shot or a throw is still capped at it. From hatching on, a strike kills a Glimmerfry in one bite and a Needlemaw in two |
| Aim | Every swimmer is 0.25 blocks wider on each side to aim at, and you bite from 2 blocks. Not mates or the Old One, a Leechling on someone's back, or a Linkworm's pieces that can't be bitten |
| Chasers | One swimmer at a time chases a Spawnling at steps 0 and 1, two from step 2. When one dies, is shaken off or gives up, nothing new takes you for 6 seconds. The apexes don't count and don't care |
| Flinch | A swimmer you bite can't bite for half a second. The apexes don't flinch |
| Calm water | At most one Needlemaw and one Driftjaw near a Spawnling at steps 0 and 1 (a bloom's guard counts); more rolls become Glimmerfry |

Small swimmers have no armour from their parts: their health is all their toughness.

**A seabed at your size.** For Spawnlings only, the seabed within 10 blocks is covered in fine rippled sand, shells,
pebbles, tall algae, sea fans, anemones, coral twigs and tube sponges, with the odd bubbling vent. They are drawn, never
blocks, and the same for everyone from the block position. They have real shape, sway, lean away as you brush past, and
some glow at night. `core/tidepool/SeaFlora` says what grows where, `SeaSculpt` shapes it off the main thread and
`client/PoolGarden` draws it in 4-block patches. With `spawnlingSea` on plain, or a shader pack on, they are the old flat cards.

**Small life** (`core/tidepool/PoolLife`, `client/PoolMotes`, `client/PoolPasser`). Plankton hangs in the water, faint by day.
By night, and wherever no daylight reaches, it glows, so do anemones and coral, and whatever swims leaves a trail of sparks.
Vents send up tiny bubbles, and the game's own bubbles and dust are drawn small. Now and then a Gulper or a shoal of
Glimmerfry passes at the edge of the murk as a dark shape: only a picture on this client, it turns away before you reach it.
The game never ticks these pictures, so `PoolPasser` tells their bodies to swim itself, each of a shoal in its own beat,
and takes the colour out of them: a Spawnling's eyes would make even an unlit one bright by day.
All of it goes with `spawnlingSea` on plain, which brings back the game's own specks.

## What a Spawnling sees and hears

The water's colours and light go on after this stage, for creatures ([elements.md](elements.md)).

The stage has to feel tiny, not only have tiny numbers. All of this is on the Spawnling's own client: no rule reads it
and nothing is saved. Numbers: `core/tidepool/PoolSenses`.

- **A view that grows** (`client/PoolView`). A hatchling sees 12 blocks into green murk, at 78% of the player's field of
  view. Each step pushes the murk back (15, 19, 26, 38, 60 blocks) and widens the view, over 2.5 seconds, until full size
  has the player's own. Better eyes add 2 to 5 blocks. The feeding spot of a hatchling is always inside its murk; most
  swimmers start at its edge. The field of view follows the game's FOV Effects slider, and the client setting
  `spawnlingView` turns the whole view off.
- **Water and light** (`core/tidepool/PoolLight`, `client/PoolWater`). The murk is lighter above and darker below, green
  for a hatchling and clear blue at full size, with a little of the biome's own water colour, dark at night and in
  caves. The surface shows the sky overhead with bright ripples, shafts of sun stand in the water and sway with the
  waves, and a net of light moves over any seabed under open water. A Spawnling's eyes see its water a little brighter
  than the game's light (`mixin/PoolSightMixin`). All of it uses the game's own shaders, reaches 26 blocks, and is left
  out while a shader pack is on. The client setting `spawnlingSea` (RICH or PLAIN) turns off all but the colours.
- **Meeting, not announcing** (`client/PoolMeetings`). A kind you don't know calls once, in its own voice, as it
  reaches the edge of the murk, and is drawn as a dark shape. After a second in clear sight (45% of the murk) or right
  beside you it lights up, and the Journal's News page names it and says what it does. Like the News page, this starts
  over when you leave the world.
- **Sound** (`client/PoolSound`). Under water, sounds made in the air are quieter and lower (not truly filtered). Your
  pulse beats while a kind that chases your size swims straight at you within 10 blocks, faster as it closes; a Lurkjaw
  lying still gives no warning. Anything 1.8 times your length gets one deep note as it comes out of the murk, lower the
  bigger it is.
- **Music** (`client/PoolMusic`, `tools/sounds/pool.py`). Six loops that start together: one for a hatchling, one more
  each step. It plays about a minute and a half, rests for a little over a minute, and always comes back on a new step.
- **Crawling out.** Breaking the surface full grown opens the sound. Crawling ashore, the eyes rise to land height in dazzling light while the first breath is
  held for 2 seconds; then come the title, its music and the Journal's lines, and the recap card after them. The sea slides down the view and drops run off it, three
  heaves of the new legs move the camera (as far as Distortion Effects allows), and the mod's own HUD waits for the breath.

## Leaving the pool

At full size there are three ways out (`WayOut`). Each takes two seconds of holding sneak where it is, and decides the
element the species is born to ([dwelling](dwellings.md)).

| Way | Where | Body |
| --- | --- | --- |
| Shore | dry ground under the sky | fins become legs, born to land |
| Sea | the seabed, 14 or more blocks under the surface and as deep to three sides, so a shaft doesn't count | the swimmer as it is, one generation on, born to water |
| Sink | the floor of a cave | legs, Antennae and a Lure light, born underground |

**The sink** (`SinkCave`) is dug when a Spawnling in the pool grows to full size: a lit hole at the deepest point, 14
blocks down, to a cave half under water with a dry ledge, and a tunnel from there to a bigger cave (within 24 blocks) or
to the sky (within 48). It is dug whole or not at all, only out of natural rock and earth and never in another's claim, so
some pools have none; any cave the player finds works as well. A pool that has one never gets a second.

### Crawling ashore

Two seconds on dry ground crawls you ashore. Side fins become paddle legs; a body without side fins grows a pair of stout legs. The mouth follows what the
Spawnling ate: a swim mouth of that diet is kept, otherwise it becomes the grazer, fangs or basic mouth. Everything
else carries over, and a chat line spells out what did (legs from fins, the mouth kept or changed, how many other
parts came across), so the carry-over is seen (cell-stage research, point 3). The land body becomes the species' founder body, and the stage moves to creature.

## A new generation

A creature-stage player can go back to the sea. The Nest screen's **New Generation** card (click twice to confirm; on a phone a page of its own asks)
lays their body as an egg in the pool by their own Nest, and they hatch as a fed Spawnling of the same species, one
generation on, with the species' colours. They grow up through the Tide Pool as usual and, at full size, leave by any of the
three ways back into their own body. Another way than last time changes the element the species is born to, and adds
what the body lacks to live there (legs, a tail fin, or the sink's two parts). If what they ate points to a different diet, its mouth becomes the plain mouth of that diet
(and is unlocked). They keep their level, goals, DNA and unlocks, and earn the usual Tide Pool DNA. Their pack waits
in the Nest (or stays put if the Nest is full), since Spawnlings can't lead one. If the pool is gone when they
respawn, they go straight back to their own body. The species record stays a land species with its land body
throughout. Server config `newGenerations` (default on) turns it off.
`/primordia generation undo <player>` (op) puts somebody who started one by accident back in their own body by their Nest.

| Rule | From |
| --- | --- |
| Starting a new generation at your Nest, hatching fed as offspring, the pack staying yours | Spore, creature stage: mating at the nest leads to the editor, offspring hatch with a full hunger bar, and the pack still follows after you hatch ([Spore wiki](https://spore.fandom.com/wiki/Creature_Stage)) |
| What the young eat sets the diet | The Isle (Evrima): hatchlings inherit the diet of whoever feeds them ([nesting guide](https://www.theisle-game.com/en/info/nesting-guide)) |
| Only the Nest's owner starts one there | The Isle and Path of Titans: the nest owner accepts or invites who hatches ([Path of Titans nesting](https://pathoftitans.com/blog/nesting-released)) |

The pack waiting in the Nest differs from Spore on purpose: Spawnlings have no pack here (`StageRules`).

## Sharing the world with other stages

- `StageRules.allows(stage, feature)` is the one place that says which systems a stage has. Spawnlings get the
  Swim Editor, Drift Food and revive only: no raids, migrations, ability keys, social stance, pack, land editor,
  gear bonuses, creature goals or land DNA.
- `StageRules.canHurt`: Spawnlings and land players (and what they own) never damage each other.
- A species record never moves back a stage, and a late-joining Spawnling never replaces a shared species' body.

## Looks, voices and the mate call (0.15.2)

- **Every Spawnling hatches as its own creature.** The starter body is seeded from the player: one of five shapes
  (tadpole, blob, eel, big head, dart), its own proportions, part sizes and bright sea colours. It still uses only
  the step 0 parts, so nobody starts stronger. The same player always hatches looking like themselves.
- **Micro-swimmers are many small species, not one copied fish.** Grazers are round and pastel (minnow, puffball,
  ribbon, disc); hunters are long or all jaw, in warm or murky colours, so danger reads at a glance.
- **Sea voices.** Land voices were built for big bodies; at Spawnling size they all hit the top pitch, so fox and wolf
  mouths came out as the same puppy yip. Tiny sea bodies now use water-life sounds by mouth (basic: axolotl and
  tadpole squeaks; filter: bubbles and squid; fangs: frog croaks and pufferfish), pitch falls as they grow, and each
  body has its own fixed pitch offset.
- **Evolving takes a mate**, as in the original cell stage. With 20 DNA, press the call key (V) in water: a mate in
  your partner colours appears 6 to 10 blocks away, glowing and calling, and waits. It can't be hurt or hunted.
  Swim up to it (or to a teammate's Spawnling) and the Swim Editor opens; the next save hatches your new body from
  an egg. B still opens the editor to look around, but saving needs a mate.
- **Mate calls without the chore** (the 0.19 review's top Tide Pool risk). The mate always appears with open water
  between you, never across a sandbar or in the next pond. If you haven't reached it after 10 seconds, it swims to
  you. A met mate is saved with the player, so logging out or a restart doesn't lose it. A growth step that brings
  new parts says how to try them on (press V, or how much DNA is still needed).

## Water guardrails (0.15.2, from the Fable review)

- **Moisture meter, not drying damage.** Out of water a Spawnling's moisture drains over 30 seconds (boats and
  mounts too). Rain and shallow water (a puddle, a stream, a bucket splash) only pause it; it refills only in real
  water (12 or more water blocks around). At zero the Spawnling is washed back to its pool: no damage, no death.
  That closes the rain, Peaceful, food, puddle and teammate-revive escapes. Moisture is saved, so logging out
  doesn't refill it. The HUD shows a row of drops over the food once it starts draining, which shivers when low.
- **Beached means helpless.** On land a Spawnling loses its protection from land players and pets, and can't use
  items, eat, open blocks, interact with entities or break blocks.
- **Crawling ashore takes a choice.** A full-grown Spawnling crawls out only by holding sneak for 2 seconds on solid
  land in its pool's world: not in a boat or on a mount, not on a lily pad or ice.
- **Lost pool spot:** if the saved pool block isn't water at respawn, it looks for water within 6 blocks first.
- **The bite cap covers arrows and tridents** a Spawnling shoots or throws.
- **Small ones:** returning from the End puts a Spawnling back in its pool; dying costs 20 growth (never a step).

## Playing together (from Fable's multiplayer review)

- Micro-swimmers are capped per stretch of water, not per player: two Spawnlings together share one cap plus half
  (rounded up), and each more adds half again (`MicroSwimmers.areaCap`), so a crowded pool is not a soup.
- A Leechling never latches onto a player in the Swim Editor or one that has held still for 30 seconds, and
  Spitfry spines only hurt Spawnlings: a land player wading through the pool feels nothing.

- **Caps per Spawnling:** drift food and micro-swimmer caps multiply by the Spawnlings in the same water, as
  Minecraft's per-player mob caps do, so friends don't split one share.
- **Predators skip hatchlings:** a predator never chases a Spawnling below the step where it first appears, so a
  grown friend's Lurkjaws and Gulper leave a hatchling alone.
- **Revive by touch:** a downed teamed Spawnling is revived by a teammate's Spawnling staying against it for two
  seconds (Spawnlings carry no food to feed it).
- **Pools:** a teammate already in the sea within 32 blocks of your Nest shares their pool with you. A filled-in
  pool is searched for within 6, then 24 blocks, then a teammate's pool, before the stage ever ends on land.
- **Shared rewards:** teammates see each other's blooms and carcasses, and teamed Spawnlings within 16 blocks of a
  kill get half its hunt DNA.
