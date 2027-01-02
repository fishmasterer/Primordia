# Test checklist

What to try in each release, and what should happen. The same steps are in the game: press U and pick
what to test, then press **Start this test**. The step you are at stays on screen while you play. Needs a world with cheats on.

If something else happens, press U, then **Broken** beside the step, then **Write bug report**.

Written by `./gradlew testChecklist` from `core/debug/TestGuides`: change it there.

## 0.51.0

### Every time

- [ ] Open a world from the last release.
  - **Should happen:** It loads, and your body, tribe, town and ship are as you left them.
- [ ] Start a new world and hatch.
  - **Should happen:** The first minutes play without a stutter or an error.
- [ ] Save, quit and load again after trying the new systems.
  - **Should happen:** Nothing is lost.

### Working without tools

Dig, gnaw, cut and break stone with your own body, with no tool in hand.

**Set it up:** A Survival body with claws, biting jaws and ram horns, and dirt, logs, stone, iron ore and gold ore in front of you.

- [ ] With an empty hand, break the dirt and the logs.
  - **Should happen:** The dirt goes as fast as with a stone shovel, the logs as with a wooden axe.
- [ ] Break the stone and the iron ore.
  - **Should happen:** You get cobblestone and raw iron. Your head swings at the block.
- [ ] Break the gold ore.
  - **Should happen:** It breaks slowly and drops nothing.
- [ ] Hold the wooden pickaxe and break stone.
  - **Should happen:** The tool does the work, as it always did.
- [ ] Use the Nest and open the editor.
  - **Should happen:** The panel at the left says what your body does to earth, wood and stone.

### Work moves and grazing

Fell a tree, crack stone and reap with your moves, dig as a tall body, and eat grass.

**Set it up:** A Survival body with biting jaws and ram horns. In front of you a small tree, stone with one iron ore in it, and a row of wheat.

- [ ] With an empty hand, look at the foot of the tree and use Lunge.
  - **Should happen:** Four logs fall at once. The leap ends at the tree.
- [ ] Look at the stone beside the iron ore and use the Heavy move.
  - **Should happen:** Three blocks of stone go, and the iron ore stays.
- [ ] Press Mower below, then use the Heavy move on the middle of the wheat.
  - **Should happen:** Three ripe ones are reaped and planted again. The green one beside them stays.
- [ ] Hold right-click on grass.
  - **Should happen:** Your head goes down. After a moment you are a little less hungry, and the grass is gone or is dirt.
- [ ] Press Tall body below and break the lower of two stone blocks by hand.
  - **Should happen:** The one above it goes too, and no more.

### Hearts and the last scene

The hearts a hit takes are clawed down to bone, and dying is a scene of its own.

**Set it up:** A Nest, armour to put on and something to eat. Play in survival.

- [ ] Get hurt a few times.
  - **Should happen:** The hearts you lose turn to white bone with claw marks for a second, then empty.
- [ ] Put the armour on, and eat.
  - **Should happen:** The icons are Minecraft's own: coral hearts, bone armour, and dark brown where they are empty.
- [ ] Be killed by a monster or a creature.
  - **Should happen:** The view rises round your body, the land turns grey, the hide blows away, and your hearts go out one by one under your name.
- [ ] Press the button to hatch.
  - **Should happen:** A shell breaks before your eyes, and you are at your Nest.
- [ ] Earn one of Minecraft's advancements.
  - **Should happen:** It comes at the right in a frame of bone, and its name writes itself.

### How monsters see you

Minecraft's monsters read your body: one alone holds back from a strong one, and each kind has something it keeps off.

**Set it up:** It is night, and you have a strong body with the legs to pounce and a fleece to Flare with.

- [ ] Press One zombie, stand still, then walk up to it.
  - **Should happen:** It stops six to eight blocks off and faces you, and within three blocks it fights. Left alone it waits 20 seconds, or 5 on Hard.
- [ ] Press Three zombies.
  - **Should happen:** They come straight at you.
- [ ] Press Creeper.
  - **Should happen:** It keeps away from you, as from a cat, and never hisses unless you corner it.
- [ ] Press Spider. In the social stance, use Flare once it is near.
  - **Should happen:** It backs away from you for five seconds. A second Flare does nothing for half a minute.
- [ ] Open the editor and hold the mouse over zombie hits survived.
  - **Should happen:** The last line says how far off the night sees you, and whether a lone zombie leaves you alone.

### How villagers see you

Minecraft's villagers fear a big meat-eater, and come round if you stand your ground or bring them their food.

**Set it up:** You eat only meat, and five villagers with a bell, beds and an iron golem are 24 blocks ahead. It is day, and you have the food they like.

- [ ] Walk up to the villagers.
  - **Should happen:** You read that they are Wary of you. The bell rings, they run to their beds, and the golem stands between you without striking.
- [ ] Right-click the golem with an empty hand, and hold Evade while it shoves you.
  - **Should happen:** It shoves you 3 times, without damage. Give up no more than 4 blocks in all, and it steps aside and your standing goes up.
- [ ] Press Villagers anew, and face the golem without bracing, and walk back between the shoves.
  - **Should happen:** It pushes you out, though you end where you began. Asked again, it waits until tomorrow.
- [ ] Sneak and right-click a farmer with their food, five times. Then right-click without sneaking.
  - **Should happen:** It takes four, with hearts. The fifth stays in your hand. Without sneaking, you trade as ever.
- [ ] Press Allied.
  - **Should happen:** Within a second you learn the Grasping arms, if you lacked them.

### What villagers ask

Minecraft's villagers ask for what hands alone can't do. Their bell is where you hear it, take it on and bring it back.

**Set it up:** Five villagers who are Neutral to you are 24 blocks ahead by their bell, and ask for a thing that lies 60 blocks past it.

- [ ] Walk up to the villagers and right-click their bell with an empty hand.
  - **Should happen:** You read that they have something to ask, then what, what it pays and by when. The bell doesn't ring. Sneaking, it does.
- [ ] Right-click the bell again. Follow the goal on the screen, stand by the thing that glows, then use the bell again.
  - **Should happen:** It fills in 24 seconds or less. At the bell a villager throws you 3 emeralds, and you get a step to the Grasping arms.
- [ ] Press Find, take it on, find the lost villager and walk it home.
  - **Should happen:** It walks after you. Within 10 blocks of the bell it is home, and stays there. You get 5 emeralds.
- [ ] Press Parcel, take it on, and use the bell of the villagers 112 blocks past these.
  - **Should happen:** You carry a parcel. The other bell takes it, and a villager there throws you 3 emeralds.
- [ ] Press Watch, take it on, press Nearly dusk and stay until dawn.
  - **Should happen:** You read that the watch begins. At dawn you get 4 emeralds. If a monster hurts a villager, it ends and they like you less.

### How pillagers see you

Pillagers hold back from a big body, and respect whoever beats their captain alone.

**Set it up:** You eat only meat, and a captain and three pillagers are 24 blocks ahead. It is day, and you have raw beef.

- [ ] Walk up to the pillagers.
  - **Should happen:** You read that they see a rival. They stop, face you with crossbows down, step back, and warn you near the captain.
- [ ] Right-click the captain, the one with the banner, with an empty hand, and fight him.
  - **Should happen:** The others look on. At a quarter of his health he yields, and you are Neutral to them. Nobody dies.
- [ ] Sneak and right-click one with raw beef, five times.
  - **Should happen:** It takes four. The fifth stays in your hand.
- [ ] Press Pillagers anew. Near them, in the social stance, use Flare.
  - **Should happen:** They turn and run from you, and your standing stays as it was.
- [ ] Press Pillagers anew, and hit one. Then press Allied.
  - **Should happen:** They all attack. Once Allied they stop, and you learn the Ravager horns within a second.

## 0.50.0

### Every time

- [ ] Open a world from the last release.
  - **Should happen:** It loads, and your body, tribe, town and ship are as you left them.
- [ ] Start a new world and hatch.
  - **Should happen:** The first minutes play without a stutter or an error.
- [ ] Save, quit and load again after trying the new systems.
  - **Should happen:** Nothing is lost.

### Mob powers

Six parts bred from a Minecraft mob carry its trick now, all on one button, M.

**Set it up:** You with all six parts on, and nothing to wait for.

- [ ] Crouch and press M and pick Fuse. Hold M beside some monsters for a second and a half and let go.
  - **Should happen:** You swell, burst and fly up, and land unhurt. The monsters are thrown. No block is broken.
- [ ] Pick Swap, look at a monster across a flat field and press M. Then try one beside lava.
  - **Should happen:** You trade places. Beside lava it says why it won't.
- [ ] Pick Rod Ring and press M, then press it four more times at a monster.
  - **Should happen:** Rods circle you, and each press throws one. Nothing is set alight.
- [ ] Let a monster hunt you and use Shed. Another time use Play Dead.
  - **Should happen:** It goes for the fleece you left. When you lie still it loses you, and you heal.
- [ ] Use Whirl as a skeleton shoots.
  - **Should happen:** Its arrows fly back to it.

## 0.48.0

### Every time

- [ ] Open a world from the last release.
  - **Should happen:** It loads, and your body, tribe, town and ship are as you left them.
- [ ] Start a new world and hatch.
  - **Should happen:** The first minutes play without a stutter or an error.
- [ ] Save, quit and load again after trying the new systems.
  - **Should happen:** Nothing is lost.

### Egg thieves

One of a Nest raid goes for an egg, and you can catch it, go after the egg or fool the thief.

**Set it up:** A level 3 Nest with an egg beside it, a Turtle Egg to use as a decoy, and a raid that comes in a few seconds.

- [ ] Stay by the Nest and let them come.
  - **Should happen:** A message says one of them is after an egg. It takes the egg and glows as it runs.
- [ ] Run after it and beat it.
  - **Should happen:** It drops the egg. The egg's tooltip says that it goes on from where it was.
- [ ] Set the egg down, press Egg raid and let the thief go this time.
  - **Should happen:** A message says where it set the egg down. The egg is there, with the thief near it.
- [ ] Go there and break the egg.
  - **Should happen:** You have it back.
- [ ] Set it by the Nest, put the Turtle Egg out ten blocks on each side in turn, and press Egg raid.
  - **Should happen:** If the Turtle Egg is nearer to the thief, it goes and your egg stays.

### Apex moves

Every apex teaches a move now: one if you befriend it, another if you defeat it.

**Set it up:** You with a tribe and every helpful move, and seeds, saplings and bone meal.

- [ ] Hold ` and pick Mow. Face some ripe crops and tap `. Then pick Fell, look at the trunk of a tree and tap `.
  - **Should happen:** The crops are picked and sown again. The whole tree comes down as logs, and a sapling stands there.
- [ ] Use Pride Call near some animals and walk. Then use Clamp on a full chest, walk, and use it again.
  - **Should happen:** The animals follow you. You carry the chest over your head, and it stands there with all that was in it.
- [ ] Look at a ledge or over a gap and use Snow Ramp. Then stand under a cliff and use Vine, and after it Bubble.
  - **Should happen:** You can walk up the snow and climb the vine, and the bubble floats you up. The snow is gone after a minute.
- [ ] Go underground and use Click. Then pick Grasp and build something.
  - **Should happen:** Ores and cave floors show through the rock. You reach blocks much further away for 30 seconds.
- [ ] Press Fighting moves, then try each on monsters.
  - **Should happen:** Each does what the ring says of it, and none breaks a block.

### Ambush at a drum

Redstone under an Alarm Drum sends the line that stands there charging, and rivals beaten at your drums try another way in.

**Set it up:** Four kin, who grow up in a minute, a drum, two levers and redstone.

- [ ] Put the drum ten blocks from your Totem. Put one lever beside it, and one on the side of the block under it.
  - **Should happen:** Nothing sounds yet.
- [ ] Press Raid that learnt.
  - **Should happen:** The warning says you beat them twice, and where they come from now. It gives you a minute.
- [ ] When they are close, flip the lever beside the drum.
  - **Should happen:** Your kin take weapons and line up there.
- [ ] Flip the lever under it.
  - **Should happen:** A horn sounds, the line charges, and forms up again a few seconds later.

### Cratered moon

Amethyst and dripstone grow fast, and nothing burns.

**Set it up:** You beside a colony of yours on such a planet, which is Barren. You have amethyst, a furnace, coal and iron.

- [ ] Put the furnace down and use it.
  - **Should happen:** A message says that fire needs air here. Coal and iron in it don't burn.
- [ ] Put the budding amethyst down in the open and wait two minutes.
  - **Should happen:** Buds show on its sides and grow, four times as fast as at home.
- [ ] Press Settled, then use the furnace again.
  - **Should happen:** It burns after a few seconds. The amethyst still grows fast.

### Volcano world

Furnaces on hot ground need no fuel, and water dries up.

**Set it up:** You beside a colony of yours on such a planet, which is Barren. You have magma, a furnace, raw iron and a water bucket.

- [ ] Pour the water out.
  - **Should happen:** It hisses away, and a message says that it stays once the planet is Settled.
- [ ] Put the furnace on the magma block and only the raw iron in it.
  - **Should happen:** It burns with no fuel, and an ingot takes under 3 seconds.
- [ ] Press Settled and pour a bucket again.
  - **Should happen:** The water stays, and the furnace is as fast as before.

### Dune sea

The sun bakes sand and clay, and farmland dries out.

**Set it up:** You beside a colony of yours on such a planet, which is Barren. You have sand, clay, a hoe, dirt and a water bucket.

- [ ] By day, lay sand and clay on firm ground in the open.
  - **Should happen:** After 10 seconds the sand is glass and the clay is terracotta.
- [ ] Break the glass by hand.
  - **Should happen:** You get the glass.
- [ ] Put dirt down and use the hoe on it, away from water.
  - **Should happen:** A message says that water must touch farmland here.
- [ ] Press Settled, and till dirt 3 blocks from water.
  - **Should happen:** It turns dark and wet, with no message.

### Archipelago

Water plants grow fast and coral spreads. Crops need a roof.

**Set it up:** You beside a colony of yours on such a planet, which is Barren. You have coral, kelp, bone meal, wheat seeds, a hoe and dirt.

- [ ] Put a coral block in water and use bone meal on it.
  - **Should happen:** Up to four more coral blocks grow beside it.
- [ ] Plant kelp in deep water and wait a few minutes.
  - **Should happen:** It grows four times as fast as at home.
- [ ] Plant wheat under the open sky and use bone meal on it.
  - **Should happen:** It doesn't grow, the bone meal is kept, and a message says to put a roof over it.
- [ ] Put a block over the wheat and use bone meal again.
  - **Should happen:** It grows.

### Mesa badlands

TNT breaks a far wider hole, and saplings don't grow.

**Set it up:** You beside a colony of yours on such a planet, which is Barren. You have TNT, flint and steel, saplings and bone meal.

- [ ] Dig down 4 blocks, put TNT there, light it and step back.
  - **Should happen:** The hole is about four times as big as at home, and the blocks lie in it.
- [ ] Plant a sapling and use bone meal on it.
  - **Should happen:** Nothing grows, the bone meal is kept, and a message says why.
- [ ] Press Settled and use bone meal on the sapling until it grows.
  - **Should happen:** It grows into a tree.

### Sinkhole karst

Crops grow in the dark and bone meal spreads. Fuel lasts half as long.

**Set it up:** You beside a colony of yours on such a planet, which is Barren. You have seeds, bone meal, a hoe, dirt, a furnace, coal and iron.

- [ ] In a dark hole, till dirt and plant wheat on several blocks side by side.
  - **Should happen:** The wheat stands there, though no light reaches it.
- [ ] Use one bone meal on the wheat in the middle.
  - **Should happen:** All the wheat within 2 blocks grows.
- [ ] Put the furnace down and smelt iron with one piece of coal.
  - **Should happen:** A message says that fuel lasts half as long. One coal smelts 4, and 8 once you press Settled.

### Broken ice shelf

Water freezes in seconds and pistons pack ice. Crops need a roof.

**Set it up:** You beside a colony of yours on such a planet, which is Barren. You have ice, a water bucket, a piston, a lever and wheat seeds.

- [ ] Pour water out under the open sky.
  - **Should happen:** After 3 seconds it is ice.
- [ ] Put ice in front of the piston, a lever on the piston, and pull it.
  - **Should happen:** The ice it pushes is packed ice.
- [ ] Plant wheat under the open sky.
  - **Should happen:** A message says that the frost stops crops, and that a roof helps.

### Strange highlands

Brewing stands are fast and need no blaze powder. Animals don't breed.

**Set it up:** You beside a colony of yours on such a planet, which is Barren. You have a brewing stand, water bottles, nether wart, cows and wheat.

- [ ] Put the bottles and the nether wart in the brewing stand.
  - **Should happen:** It brews with no blaze powder and is done in 5 seconds.
- [ ] Feed wheat to both cows.
  - **Should happen:** No calf is born, and a message says why.
- [ ] Press Settled. The cows can be fed again after 5 minutes.
  - **Should happen:** A calf is born, and brewing is as fast as before.

## 0.47.0

### Every time

- [ ] Open a world from the last release.
  - **Should happen:** It loads, and your body, tribe, town and ship are as you left them.
- [ ] Start a new world and hatch.
  - **Should happen:** The first minutes play without a stutter or an error.
- [ ] Save, quit and load again after trying the new systems.
  - **Should happen:** Nothing is lost.

### Apexes in their arenas

Fight any of the twelve apexes in its own arena, alone, with companions or with others. Nothing in it counts.

**Set it up:** You in the arena of the badlands apex, with companions of yours or lent ones.

- [ ] Fight it, and leave or win.
  - **Should happen:** You are back where you stood, with the same things, health and companions as before.
- [ ] In the plains apex's arena, as a body one block tall, stand in the wheat and attack the apex behind it.
  - **Should happen:** Every blow lands on the apex, not on the wheat.
- [ ] Switch Companions off with the button below, then press Snowy apex.
  - **Should happen:** You face it alone.
- [ ] Under Bosses and raids, light another player's name, then pick an apex.
  - **Should happen:** They are asked in chat. When they join, you are brought to the arena together.
- [ ] Go down in that fight, with the other player near.
  - **Should happen:** They can help you up, even if you aren't on one team.

### Eggs and the land

What stands round an egg in its first third gives the hatchling one part.

**Set it up:** Three eggs, snow and water to put round them, and the four parts found that the land can give.

- [ ] Set an egg down and put four snow blocks round it. Use it with an empty hand.
  - **Should happen:** It says the cold is giving it fur, and snowflakes rise from it.
- [ ] Pour a bucket of water by the egg, and use it again.
  - **Should happen:** It says that water and cold cancel out. Take the water away again.
- [ ] Press Hurry the egg three times.
  - **Should happen:** It cracks twice and hatches. The hatchling has fur, and a message says the cold gave it.
- [ ] Set another down in a closed, dark hole, and hurry it.
  - **Should happen:** The hatchling has glowing eyes.
- [ ] Press Lightning by a third, new egg.
  - **Should happen:** Sparks fly, and it says it took a spark gland.

### Eggs and warmth

In its second third, fire or cold round an egg shapes the hatchling's build.

**Set it up:** Three eggs, snow, and a campfire to put beside them.

- [ ] Set an egg down and press Hurry the egg once. Put a lit campfire beside it, and use it with an empty hand.
  - **Should happen:** It cracks. It says the fire is making it slimmer.
- [ ] Press Hurry the egg twice.
  - **Should happen:** It hatches, and a message says it is slimmer: quicker, but frailer.
- [ ] Do the same with a new egg, but put four snow blocks round it instead.
  - **Should happen:** It says the cold slows it down, with more minutes left. The hatchling is bulkier.
- [ ] Hurry a third egg once, then put both the campfire and the snow by it.
  - **Should happen:** It says that fire and cold cancel out.

### Eggs and work

In its last third, the work an egg hears gives the hatchling a head start in a Nest job.

**Set it up:** Three eggs, a bell, a chest and wool.

- [ ] Set an egg down and press Hurry the egg twice. Put the bell close by and ring it every two seconds, ten times.
  - **Should happen:** A note rises from the egg each time it counts.
- [ ] Use the egg with an empty hand.
  - **Should happen:** It says it hears enough to become a Guard.
- [ ] Press Hurry the egg.
  - **Should happen:** It hatches, and a message says it has 5 of the 10 days that make it Seasoned.
- [ ] With a second egg, open and close the chest as often as you ring the bell.
  - **Should happen:** It says it hears too many kinds of work to choose one.
- [ ] With a third, put wool between it and the bell, then ring.
  - **Should happen:** No notes rise.

### Eggs, redstone and family

A comparator reads an egg's thirds, and a part taken two generations in a row stays in the family.

**Set it up:** Three eggs that had a furry parent, snow, a comparator and lamps.

- [ ] Hold an egg and read its tooltip.
  - **Should happen:** It says a parent took fur as an egg, and that it stays in the family if taken again.
- [ ] Set it down with four snow blocks round it. Put a comparator beside it, pointing away, and a line of redstone and lamps behind.
  - **Should happen:** The redstone reaches 5 blocks.
- [ ] Press Hurry the egg, twice.
  - **Should happen:** At each crack the redstone reaches further: 10 blocks, then 15.
- [ ] Press Hurry the egg again.
  - **Should happen:** It hatches with fur, and a message says that it can pass it on.

### Drum posts

Redstone at an Alarm Drum calls your tribe to that drum.

**Set it up:** Four kin, who grow up in a minute, a drum, a lever and a lamp.

- [ ] Put an Alarm Drum ten blocks from your Totem and a lever beside it. Give the order Work and flip the lever.
  - **Should happen:** The drum booms. Kin near by and your guards line up before it, facing out.
- [ ] Wait 15 seconds, then flip the lever off and on.
  - **Should happen:** They went back to work, and a message said the drum called them for nobody. The lever does nothing yet.
- [ ] Press Raid on you and flip the lever off and on.
  - **Should happen:** Everyone takes a weapon and stands by that drum. A lamp beside it is lit.
- [ ] Stay by the Totem until the raiders come from another side, or pass the line.
  - **Should happen:** Your tribe runs back before the Totem.

### Several drums

Each Alarm Drum can call a few of your tribe, so several ways in are watched at once.

**Set it up:** Four kin, who grow up in a minute, two drums and two levers.

- [ ] Put two Alarm Drums ten blocks from your Totem, on opposite sides, each with a lever. Sneak and use one with an empty hand.
  - **Should happen:** It says this drum now calls 3 of your tribe.
- [ ] Give the order Work and flip that drum's lever.
  - **Should happen:** Three come, guards first. The others go on working.
- [ ] Set the second drum to 3 too. Press Raid on you, then flip both levers off and on.
  - **Should happen:** Three stand at the first drum, and whoever is left at the second.
- [ ] Watch as the raiders come.
  - **Should happen:** Those on the far side run back before the Totem.

## 0.46.0

### Every time

- [ ] Open a world from the last release.
  - **Should happen:** It loads, and your body, tribe, town and ship are as you left them.
- [ ] Start a new world and hatch.
  - **Should happen:** The first minutes play without a stutter or an error.
- [ ] Save, quit and load again after trying the new systems.
  - **Should happen:** Nothing is lost.

### Food too big, eggs and ice

Things in the Tide Pool that have to be opened.

**Set it up:** A Spawnling in a pool, with a lump of food, eggs and ice in the water ahead. Only before you have a tribe.

- [ ] Bite the red or green lump with a click.
  - **Should happen:** A line says it is too big for you, and it is pushed away.
- [ ] Sprint and swim into the lump, mouth first.
  - **Should happen:** Bits come off. After three times it falls apart, and you can eat the bits.
- [ ] Stay within 3 blocks of the eggs for 20 seconds.
  - **Should happen:** They hatch into two small swimmers that hurt nobody.
- [ ] Swim against the ice and stay there for 9 seconds.
  - **Should happen:** It gets smaller, then breaks. There is food in it, and sometimes a part.

### Dances, clips and postcards

See your creature dance, and send a picture of it.

**Set it up:** A Nest beside you, every part unlocked and 8 paper.

- [ ] Open the editor, then Test, and press Dance.
  - **Should happen:** Your creature dances to a tune. Try the other tunes, and three of them.
- [ ] Press Young.
  - **Should happen:** It is as small as when it hatches, and still dances.
- [ ] Go back to Build and open Picture. Choose the dancing pose and press Clip.
  - **Should happen:** It turns about once. A GIF of that is in your screenshots folder.
- [ ] Press Postcard, then leave the editor.
  - **Should happen:** One paper is gone and you have a map with the picture on it. It hangs in an item frame.

### Free tribes and carts

Rob a free tribe or a cart as a creature, or make friends, and they remember it later.

**Set it up:** A creature body, with a free tribe settling 40 blocks ahead.

- [ ] Go to the camp and use its barrel with a member close by.
  - **Should happen:** They chase you, and remember a thief.
- [ ] Press Free tribe for another camp. Use the barrel with nobody within 6 blocks.
  - **Should happen:** Food drops at your feet, once a day.
- [ ] Greet a member with an empty hand and win it over.
  - **Should happen:** It stays with its tribe. Use Next dawn twice, winning one over each day: then they are friends, and feed you at their Totem.
- [ ] Press Hunters and strike them until they all fall.
  - **Should happen:** The tribe thanks you with food and a part to learn from.
- [ ] Press Cart, and beat the cart that rolls by.
  - **Should happen:** Its guards throw spears. Food and a crate drop. Use the crate on a free tribe's Totem as a gift.

### Companions keep up

Companions that follow you find you again after a sea, a glide or a death.

**Set it up:** A level 3 Nest with creatures and the parts for sea, land and caves. Call three companions out, and add wings for the glide.

- [ ] Swim or take a boat right across a sea with three companions.
  - **Should happen:** They swim beside you, and are put beside you when you get far ahead. None goes to the Nest.
- [ ] Glide a long way over trees with companions that have no wings, then land.
  - **Should happen:** None shows up in a treetop on the way. About 2 seconds after you land they are beside you, unhurt.
- [ ] Leave a following companion far away, die and respawn.
  - **Should happen:** It comes to you within a few seconds. One told to stay doesn't.

### Stalk with your companions

Companions read your stalk, wait for your strike and each has a nature that fits its body.

**Set it up:** A level 3 Nest and a full party that trusts you.

- [ ] Find a wild herd. Crouch and look at it for a second, within 24 blocks.
  - **Should happen:** They stop following and drop low. Those that trust you creep round to their own places. No message shows.
- [ ] Keep low for a minute, then hit one of the herd.
  - **Should happen:** Nobody goes in before you. The herd runs as one and turns from any of yours in its way.
- [ ] Stalk again, then stand up for 2 seconds. Stalk once more and use the Bone Whistle.
  - **Should happen:** Both times they get up and come back, or do what the whistle said.
- [ ] Walk about with companions of different builds.
  - **Should happen:** Big slow ones trail you, quick hunters run ahead, small slow ones stop to look, small quick ones keep close.

### Your creatures' box

The box shows your creatures whole, and friends grow parts you pick.

**Set it up:** A level 3 Nest, a full party, eight creatures in the box, and one companion that can grow a part.

- [ ] Open Creatures at the Nest. Tap a New card, then its star. Turn Bunch kinds off and on.
  - **Should happen:** It stands at the left. New and starred ones stay first. Bunched kinds lie in one pile with a number.
- [ ] Pick one in the box, press Swap in, then tap one of your party.
  - **Should happen:** The two change places at once.
- [ ] Close it. Groom the companion the message named with an empty hand, tap a part and press Grow this one.
  - **Should happen:** You see its body with each part first. It has the part in the world at once.
- [ ] Press A new friend and play on. Press it again and choose Swap.
  - **Should happen:** A small pop-up asks at the right. After ten seconds the creature goes to the box. After Swap, the one you tap rests instead.
- [ ] Press A wild alpha.
  - **Should happen:** It is darker than its kind with gold markings and one big part, stands proud, and has a gold crown by its name.

### Badges before Space

Your first stages have badges of their own.

**Set it up:** A grown creature that is one short of three badges.

- [ ] Open your Journal, then Badges under Story.
  - **Should happen:** Each badge shows how far you are, how it is earned and what its three tiers pay.
- [ ] Press Earn three.
  - **Should happen:** One message says three badge tiers were earned, and your DNA goes up.
- [ ] Open Badges again.
  - **Should happen:** Small hunter, Bone digger and Nest guard have one more tier.

### Level camp

Kin fill the holes and cut the bumps of their camp, and the ground under its huts.

**Set it up:** Your camp as one from before this, with bumps and holes round its Totem. Best on a hillside.

- [ ] Use the Totem. Pick Level the camp, then Level it.
  - **Should happen:** A message says they start. Not now leaves the camp as it is, and you can still pick it later.
- [ ] Put a few blocks of your own on a bump, then watch the Totem.
  - **Should happen:** Kin with nothing to do walk to the bumps and holes, dig and fill. The ground under your blocks stays.
- [ ] Wait for the message that the camp is level, then dig a hole.
  - **Should happen:** They leave your hole alone.
- [ ] Place a hut on a slope and press Finish builds.
  - **Should happen:** They fill the gaps under it, then even out the ground round it.

### Tribe contracts

Rival cities hire your tribe before it has a town: walk a cart, clear a lair, hold a waystation or raid.

**Set it up:** Your tribe by its Totem, with more kin and full food, and no town yet.

- [ ] Press Lair and wait by the Totem. Use the messenger who walks up.
  - **Should happen:** It says what the work is and what it pays.
- [ ] Take the contract and follow the map.
  - **Should happen:** A pack waits there. Beat it for food, an axe and Standing with that city's people.
- [ ] Press Escort, take it, and walk within 32 blocks of the cart.
  - **Should happen:** Robbers come once. The pay comes when the cart arrives.
- [ ] Press Waystation, take it, go there and press Night.
  - **Should happen:** Robbers come twice. Hold it until morning for the pay.
- [ ] Press Raid and use the messenger.
  - **Should happen:** It names one of your rival tribes to conquer, and a veteran joins you for it.

### Soldiers eat in place of pay

Your fighters are your first soldiers, your Houses raise more, and all of them eat from your store.

**Set it up:** A town with a Barracks and a dozen troops. You stand at its Hall.

- [ ] Press the Party key (O) and read the line over the garrison.
  - **Should happen:** It says how much food they eat a day, and names no wages.
- [ ] Hold the mouse over Recruit a citizen.
  - **Should happen:** It says how many more can join today, or that you need a House or a Barracks first.
- [ ] Press Next dawn.
  - **Should happen:** The store has less food, and the town's fund paid no wages.
- [ ] Shape a body for fighters at the Nest, then look at your garrison.
  - **Should happen:** Your own soldiers wear it.

## 0.45.0

### Every time

- [ ] Open a world from the last release.
  - **Should happen:** It loads, and your body, tribe, town and ship are as you left them.
- [ ] Start a new world and hatch.
  - **Should happen:** The first minutes play without a stutter or an error.
- [ ] Save, quit and load again after trying the new systems.
  - **Should happen:** Nothing is lost.

### What people say of your town

Your deeds give your town a name, and people like you for it or don't.

**Set it up:** You at the bell of a big city, in the morning. The city takes a while to build the first time.

- [ ] Use a stall-holder, a soldier or a shrine keeper with a gold name.
  - **Should happen:** A line says what two things they like in a town.
- [ ] Press Good name, then use the same one again.
  - **Should happen:** Chat says what people call your town now. They speak of it, and the face's list has a line for what is said of you.
- [ ] Use the governor, and point at the face.
  - **Should happen:** Unless it is a Hermit's city, they say what they think of your name, and the list says what you are known as.
- [ ] Press Bad name and use them again.
  - **Should happen:** Whoever liked your name minds it now, and the other way round.
- [ ] Open the Journal's Town tab.
  - **Should happen:** Known as says cruel and faithless.

### A city rises against its ruler

A city that has had enough of its ruler throws them out.

**Set it up:** The capital of the lords test. You stand outside it by day. The cities take a while to build the first time.

- [ ] Press Restless city, then go to the city it names and talk to people in the street.
  - **Should happen:** One of them says it can't go on much longer under the city that rules them.
- [ ] Look at that city on the Atlas.
  - **Should happen:** A line says its people are restless and may rise.
- [ ] Press Revolt.
  - **Should happen:** Chat says the city has thrown its ruler out and that they are at war. On the Atlas it no longer belongs to that civilization.

### Civilizations as allies

Two civilizations who fear a stronger one stand together, and one goes to war for the other.

**Set it up:** The same land as in Civilizations at war: you stand outside the capital by day. The cities take a while to build the first time.

- [ ] Press An ally comes.
  - **Should happen:** Chat says who is whose ally. A pop-up says that the ally goes to war to help, if it is strong enough for it.
- [ ] Press Open the war map and point at the line at the bottom left.
  - **Should happen:** It says who the civilization's ally is.
- [ ] Open your Journal at Rulers and click the civilization.
  - **Should happen:** Its page has the ally, over its trade agreements.
- [ ] Press Make peace.
  - **Should happen:** Two green lines: the ally has peace as well.

### What heroes think

A hero says so when your town does what they can't bear, and a hired one leaves if it goes on.

**Set it up:** A town with a hired hero beside you who is Kind. You stand at its Hall.

- [ ] Press the Party key (O), click the hero and press Meet.
  - **Should happen:** By their face it says Kind and Content. Point at it to read what they can't bear.
- [ ] Press Raid, then open their page again.
  - **Should happen:** Chat has what they say of it. The page asks for your answer.
- [ ] Press It had to be done, then Fed up, then Raid.
  - **Should happen:** They warn you that once more is too much. Their page says Had enough.
- [ ] Press Next dawn, then Raid.
  - **Should happen:** They say that they leave at dawn, unless you answer them.
- [ ] Press Next dawn.
  - **Should happen:** They are gone, and your Party screen shows them no more.

### Troops ask for a word

Now and then your troops ask you something on the road, and every answer has its price.

**Set it up:** A town with a party behind you. You stand at its Hall.

- [ ] Press After a win.
  - **Should happen:** A line says that your troops want a word with you, and what about.
- [ ] Right-click the banner bearer.
  - **Should happen:** One of your troops speaks to you. There are three answers.
- [ ] Point at each answer.
  - **Should happen:** It says what it costs and what it does. One without enough money for it is grey.
- [ ] Choose one, then right-click the bearer again.
  - **Should happen:** Chat says what came of it. The second click opens the Party screen as before.
- [ ] Press Anything a few times and answer.
  - **Should happen:** It is always about something else, such as old food, a quarrel or a debt.

## 0.44.0

### Every time

- [ ] Open a world from the last release.
  - **Should happen:** It loads, and your body, tribe, town and ship are as you left them.
- [ ] Start a new world and hatch.
  - **Should happen:** The first minutes play without a stutter or an error.
- [ ] Save, quit and load again after trying the new systems.
  - **Should happen:** Nothing is lost.

### Your town made grand

The Hall, wall, square and raised buildings grow with the town's level.

**Set it up:** A City of level 5 with every building raised to level 3. It takes up to a minute to set up.

- [ ] Look at the Hall from the square.
  - **Should happen:** Two end towers and a clock tower with a lit face stand over its roof. Fountains and three stalls stand on the square.
- [ ] Walk down an avenue.
  - **Should happen:** Houses are three storeys or more, in different colours, with bay windows and awnings over the street. You can walk under them.
- [ ] Look at the Market, Workshop and Temples.
  - **Should happen:** Each has a turret or a lit tip on its roof.
- [ ] Go out of a gate and look back.
  - **Should happen:** The stone wall is about 9 blocks high, with towers.
- [ ] Load a world with an older town of level 3 or more, and wait by the Hall.
  - **Should happen:** The citizens rebuild its raised buildings two at a time, then the wall and Hall grow. Blocks you placed stay.

### Citizens fill empty wards

From town level 3, empty wards become gardens, orchards, yards and homes.

**Set it up:** The same City of level 5 as Your town made grand. It takes up to a minute to set up.

- [ ] Walk past the wards with no buildings.
  - **Should happen:** Some are flower gardens with a pond, orchards inside a fence or market yards. Others are crop fields.
- [ ] Press Fill the stores, then wait a few seconds.
  - **Should happen:** A message says the citizens start homes in an empty ward. A House goes up on a field, paid from the stockpile.
- [ ] Use the Hall, open Plan, press the four squares, then press I choose.
  - **Should happen:** The text at the top left says that you choose. They start no homes in other empty wards.
- [ ] Place a building in a garden.
  - **Should happen:** It goes up as on open ground, and the trees in its way are felled.

### Capital

The largest size, for your own town only, after a Great City.

**Set it up:** A town of level 5 with 120 citizens, 4 districts and 4 Temples, grown into a Capital. It takes a minute or two to set up, on flat land.

- [ ] Walk down an avenue to its gate.
  - **Should happen:** It is about 90 blocks from the Hall. The older walls are gone, and streets and lamps run all the way.
- [ ] Go to the south-west corner, inside the wall.
  - **Should happen:** The Great Market stands there: rows of stalls, a fountain and a market hall.
- [ ] Go to the south-east and the north-west corners.
  - **Should happen:** There is a park with a pond in the first, and a big Temple with a cloister in the other.
- [ ] Use the Hall, then open Plan.
  - **Should happen:** The town has 84 wards. The three corners hold no plots.
- [ ] Try to place a building on the Great Market.
  - **Should happen:** It is refused. Beside it, buildings go up as anywhere.

### Thanks for help on the road

Whoever you save from robbers or a raiding lord thinks better of your town, though nobody asked you.

**Set it up:** The capital of the lords test. You stand outside it by day. The cities take a while to build the first time.

- [ ] Press Caravan here, then Robbers here, and right-click the robbers' bearer.
  - **Should happen:** They talk to you, with the caravan's cart on the road near by.
- [ ] Choose Fight and beat them.
  - **Should happen:** Two lines in chat say you beat the robbers who were after a caravan, and that the city's market keeper thanks you.
- [ ] Go into that city and talk to people in the street.
  - **Should happen:** One of them speaks of the cart and names your town.
- [ ] Press Robbers here again with no caravan near, and beat them.
  - **Should happen:** They are gone, and nobody thanks you.

### Deserters after a battle

Troops of a beaten lord run for good and rob a road near by.

**Set it up:** The capital of the lords test. You stand outside it by day. The cities take a while to build the first time.

- [ ] Press Deserters here and read the name above their bearer.
  - **Should happen:** It says they are deserters of the nearest city.
- [ ] Press Next dawn, then find that city's captain and talk to them.
  - **Should happen:** The captain says how many deserters rob a road and where they wait, and what it costs the city.
- [ ] Go back, right-click the bearer, choose Fight and beat them.
  - **Should happen:** Chat says they are gone from the road, that the city's captain is grateful, and what your town's fund gets.

### A robbers' hideout

Go into a robbers' hideout with ten troops, face their chief and take back what they stole.

**Set it up:** Your party of 16 stands out in the open near your town, and a hideout with 4 stolen crates is 25 blocks away.

- [ ] Walk up to the fire.
  - **Should happen:** Three tents, a fire with logs, two barrels and four robbers. The one with a flag is their chief.
- [ ] Right-click the chief.
  - **Should happen:** The talk says how many they are, that 4 crates lie there, and that only your best 10 go in.
- [ ] Choose Attack and fight until few are left.
  - **Should happen:** Your ten fight beside you. The chief comes out last with three others, and all of them stop.
- [ ] Choose Fight the chief alone, and win.
  - **Should happen:** The offer shows both healths. Nobody else strikes or is hurt. When the chief falls the others give up.
- [ ] Look at the fire and read the chat.
  - **Should happen:** The camp is gone, 64 leather lies there, and the chat names the chest's money and two glad cities.

## 0.43.0

### Every time

- [ ] Open a world from the last release.
  - **Should happen:** It loads, and your body, tribe, town and ship are as you left them.
- [ ] Start a new world and hatch.
  - **Should happen:** The first minutes play without a stutter or an error.
- [ ] Save, quit and load again after trying the new systems.
  - **Should happen:** Nothing is lost.

### Shaping weapons

Weapons for your arms, made of four pieces and put on in the creature editor.

**Set it up:** A tribe, a body with arms, materials for two weapons, and two won ones. You stand at a Nest.

- [ ] Open the editor at the Nest and press Shape weapon. Pick a blade, a knuckle, a bone and a spur, then press Try it.
  - **Should happen:** The weapon changes as you pick, and each number says what it was. Your creature hits a post with it.
- [ ] Press Make, then Make it, then Put it on. Press Save.
  - **Should happen:** The editor has the weapon on your arms, with Made parts open. After Save your arms have it in the world too, and hit harder.
- [ ] Open the editor and Made parts. Click another weapon, press Undo, then Take off on its card, then Leave and Discard.
  - **Should happen:** Each click shows on your body and in the numbers at once. After Discard you still wear the first weapon.
- [ ] Press Shape weapon and a dark piece of tier II. Then open Yours and take a weapon apart.
  - **Should happen:** The piece says how much of it you know. The weapon is gone, some materials come back, and its pieces fill in.
- [ ] Beat a raid on your tribe, or a rival chief for the first time.
  - **Should happen:** A message says you won a weapon. It is under Yours.

### A championship in the colosseum

A colosseum's keeper takes you to a far larger one, made for the city's land. Fight four rounds there for a weapon that is on show, or practise for money.

**Set it up:** You by the keeper of a friendly city's colosseum, with a championship open, a hero beside you, claws and money. The ground is made first, which takes a moment.

- [ ] Use the keeper. Click Send with your hero's name, then Enter yourself. Press The sides, bet with + and press Enter.
  - **Should happen:** Each says how that body suits the contest. The sides are shown. On the sand yours is blue, with an arrow over each.
- [ ] Flick the mouse to a side, hold attack and let go. Hold Evade, flicking to the side of a white arrow.
  - **Should happen:** The blow is drawn back to that side and lands as you let go. On the right side a brace stops theirs, for no stamina.
- [ ] Win four rounds, with God mode if you like.
  - **Should happen:** Beaten fighters yield and are gone. The prize is under Yours in the Shape view, and your bet is paid.
- [ ] Use the keeper again and press Practise.
  - **Should happen:** Six come at a time, all in orange, and fight one another too.
- [ ] Hold Backspace to leave.
  - **Should happen:** The practice ends, and you are back where you stood. A message says how many you beat.

### A city whose roads aren't safe

Robberies near a rival city make it less safe, and its people feel it.

**Set it up:** The capital of the lords test. You stand outside it by day. The cities take a while to build the first time.

- [ ] Go in, talk to three of its people, then use the Hall and press Its numbers in Towns.
  - **Should happen:** Security says Calm, and lists its walls and its guards.
- [ ] Press Rob its road four times and look at its numbers again.
  - **Should happen:** Security is 20 lower and says Uneasy, with a line for the robberies. Its people are less happy.
- [ ] Talk to its people again.
  - **Should happen:** One of them is afraid of the robbers.
- [ ] Press Beat the robbers and look once more.
  - **Should happen:** A line for robbers beaten gives 5 back.

### Rival lords besiege a city

A strong lord besieges an enemy city, takes it, and it belongs to their side.

**Set it up:** The same land as in Civilizations at war: you stand outside the capital by day. The cities take a while to build the first time.

- [ ] Press Besiege it.
  - **Should happen:** Chat names a lord and the city. The lord ahead of you walks to its gate, and the name above their bearer says besieging.
- [ ] Wait until they stand before the gate.
  - **Should happen:** A pop-up says they besiege the city. Tents and a fire go up, and a bar at the top says what they build.
- [ ] Press Engines ready, then wait up to two minutes.
  - **Should happen:** A tower and a catapult or two catapults stand there. A pop-up says they storm the city, and troops fight at the gate.
- [ ] Watch the bar until the fight ends.
  - **Should happen:** Both numbers go down step by step. Then pop-ups say who won, how many fell and how many stay as the garrison.
- [ ] Once it is taken, press Open the war map.
  - **Should happen:** The other side's name stands under the city's name now.

### Rival lords gather an army

A lord at war calls the other lords of their side, waits for them, and they march as one.

**Set it up:** The same land as in Civilizations at war: you stand outside the capital by day, its lord beside you. The cities take a while to build the first time.

- [ ] Press Gather an army.
  - **Should happen:** A red pop-up says who gathers an army, at which city, and against whom.
- [ ] Right-click the bearer before you.
  - **Should happen:** The line says they are gathering an army at that city.
- [ ] Press All have come, and wait ten seconds.
  - **Should happen:** A pop-up says the army marches. The called lord's column now walks right behind the leader's.
- [ ] Follow them for a while.
  - **Should happen:** They go to the enemy city together. If it is too strong for them, a pop-up says the army has broken up.

### Conquer the world

A town that has finished its Civilization stage opens a far map of about 46 cities and 64 castles under eight empires.

**Set it up:** You lead a town whose Civilization stage is over, and stand at its Town Hall. Use a new world: the far map stays in it for good.

- [ ] Use the Hall, press Your town, then Towns, then Your own town. Pick Conquer the world and press it.
  - **Should happen:** Chat says your people are looking for land. The button now says how many cities and castles they have found.
- [ ] Wait about two minutes, then press Stop looking.
  - **Should happen:** Chat says there is land for the conquest, with the numbers.
- [ ] On the Towns page, under Your own town, press Open the conquest, twice.
  - **Should happen:** Chat says your town has opened the conquest, with its cities, castles and eight empires.
- [ ] Open the Atlas.
  - **Should happen:** Many rumoured cities lie far outside the ones you know.
- [ ] Press Go to one of them, and wait a little.
  - **Should happen:** A city of an empire is built, with its walls.

### Your town at war with a rival

Your town is a side in the rivals' wars: its leader declares war and makes peace at a chief's, and rivals may declare war on it.

**Set it up:** You lead a town and stand in a city it has met, by day. Nothing is agreed between you. The city takes a while to build the first time.

- [ ] Right-click the chief, press Be hard on it, then Declare war, twice.
  - **Should happen:** A red pop-up says your town has declared war. The chief says it is war.
- [ ] Right-click the chief again and press Ask for peace.
  - **Should happen:** It is the first button. The chief says yes or no. After a no the button tells you when to ask again.
- [ ] If the war goes on, press They offer peace. Then right-click the chief.
  - **Should happen:** A green line says they offer peace. The chief now has Accept the peace and Refuse the peace.
- [ ] Press Accept the peace.
  - **Should happen:** A pop-up says the two have made peace. Declare war is greyed out, and says the truce still holds.

### Weapons for your troops

Troops learn from the crafted weapons you give them, as with Bannerlord's quartermaster.

**Set it up:** A town with a Barracks and a dozen troops. You stand at its Hall with five won weapons.

- [ ] Press the Party key (O), click some of the garrison, then Give weapons.
  - **Should happen:** A small panel lists your weapons with the experience each gives.
- [ ] Click two weapons, then Give.
  - **Should happen:** The panel said how many could be upgraded, and the name over them says so too.
- [ ] Press Cancel and look at Yours in the Shape view.
  - **Should happen:** You still have all your weapons.
- [ ] Do it again and press Done.
  - **Should happen:** The weapons are gone, and the troops keep what they learned.
- [ ] Take some troops with you, walk 100 blocks away and open the Party screen. Try it, then press Camp and try again.
  - **Should happen:** Give weapons is there for your own troops only while you camp.

### Skills and tracks

Fifteen skills learned by doing, shown on your creature, and tracks to read.

**Set it up:** A town with a hero beside you. You stand at its Hall, and nothing is learned yet.

- [ ] Hit a zombie with your bare claws until it falls.
  - **Should happen:** Claws and jaws goes up at the right of the screen, one point at a time.
- [ ] Press the Skills key (I) and click a few skills.
  - **Should happen:** Your creature stands before a Hall at dusk, with its skills around it. The bottom left says what each does and how it trains.
- [ ] Press All at 100, then click Leading, Choose a talent, Stand firm and Choose Stand firm. Press Back.
  - **Should happen:** The first bead of Leading glows and the second is carved. The name of the other talent is dim.
- [ ] Press All at 100 and Level 10, open the page, then click a skill and Add focus.
  - **Should happen:** Each cord has four beads. The skill's first square turns gold and its knot moves down.
- [ ] Close it, press Robbers here, then Tracks here.
  - **Should happen:** Footprints lie on the ground around you, with words about who made them. The Atlas shows them too.

### Vehicles of your own

A Field Workshop builds vehicles that are yours and not your town's.

**Set it up:** A town with a rover of your own beside the Hall, a Field Workshop to place, and what a cart takes.

- [ ] Hold the Field Workshop and place it on clear ground, then use it.
  - **Should happen:** An outline shows its pad. You look at the pad as at a Vehicle Workshop, which says that you have 1 of 2 vehicles.
- [ ] Pick the Cart and Change it first. Look for the weapons.
  - **Should happen:** They are greyed, and a line says that a vehicle of your own can't carry them.
- [ ] Build the Cart, then open the Yard again and try to build one more.
  - **Should happen:** It says that you have 2 of 2.
- [ ] With a second player, not of your team or town, use the rover and strike it.
  - **Should happen:** A line says whose it is. They can't open it, drive it or hurt it.

### Hauling

Loading posts fill and empty a vehicle, and a crew runs between two of them.

**Set it up:** A town with a cart that a guard crews, a post that fills holds from a chest of wheat beside it, and a post with an empty chest 40 blocks off.

- [ ] Look at the post beside the cart and wait.
  - **Should happen:** Its arrow points up. The wheat goes into the cart's hold, a stack every half second.
- [ ] Use the post with an empty hand, then again.
  - **Should happen:** The arrow turns down and the wheat comes back out. Then it fills the cart again. A line says what it does.
- [ ] Use the post with wheat in your hand, then sneak and use it with empty hands.
  - **Should happen:** It says that it moves only wheat, then anything.
- [ ] Use the Bone Whistle on the cart and pick Run between two loading posts, then each post.
  - **Should happen:** The cart drives to the far post.
- [ ] Follow it, and wait by the far post.
  - **Should happen:** It empties there and goes back for more.

### Farm and animals

Vehicles that reap and sow, fell trees and carry animals.

**Set it up:** Three wagons of your own: a farm wagon before a ripe field, a stock wagon by two cows, and a logging wagon before an oak.

- [ ] Board the farm wagon, tap jump and drive through the wheat.
  - **Should happen:** It cuts a strip 3 wide and plants it again. The reel turns.
- [ ] Sneak and use the wagon, then drive out over the grass.
  - **Should happen:** The wheat is in its hold. Behind it the grass is tilled and sown.
- [ ] Board the stock wagon, stop by the cows and tap jump.
  - **Should happen:** Both get in, and you see them stand in the pen.
- [ ] Drive a little way, stop and tap jump.
  - **Should happen:** The cows walk out behind it.
- [ ] Board the logging wagon, tap jump and drive at the oak.
  - **Should happen:** It saws, the tree falls and the logs are in its hold.

### Roads and comfort

Vehicles that lay roads, and ones to live in on the way.

**Set it up:** Two wagons of your own at dusk: a caravan, and a road wagon before a ditch 6 blocks wide.

- [ ] Board the caravan, hold the power key (N) and pick Sleep aboard.
  - **Should happen:** You lie in the bunk, still aboard, and wake there in the morning.
- [ ] Hold the power key and pick Cook.
  - **Should happen:** Raw iron cooks over coal, and goes on while you drive.
- [ ] Hold the power key and pick Craft.
  - **Should happen:** A crafting table opens.
- [ ] Board the road wagon, tap jump and drive at the ditch.
  - **Should happen:** Stone bricks lie 3 wide behind it. Planks lie over the ditch before its wheels.

## 0.42.0

### Every time

- [ ] Open a world from the last release.
  - **Should happen:** It loads, and your body, tribe, town and ship are as you left them.
- [ ] Start a new world and hatch.
  - **Should happen:** The first minutes play without a stutter or an error.
- [ ] Save, quit and load again after trying the new systems.
  - **Should happen:** Nothing is lost.

### Hatching

The first minute of a new game: place a Nest and become a creature.

**Set it up:** A new player's body, a Nest to place and some food. Only before you have a tribe.

- [ ] Place the Nest and use it.
  - **Should happen:** You hatch as a small creature. The Nest is your home from then on.
- [ ] Eat the bread, then the raw meat.
  - **Should happen:** What suits your mouth fills you up. The wrong food barely does, and makes you sick.
- [ ] Use the Nest with food in your hand.
  - **Should happen:** The food goes into its store.
- [ ] Look at the line at the top of the screen.
  - **Should happen:** It says your next goal, in words a new player understands.

### Tide Pool

The start in the sea, as a tiny swimmer.

**Set it up:** A Spawnling in a pool, with DNA for swim parts. Only before you have a tribe.

- [ ] Swim to the bits of food in the water and eat them.
  - **Should happen:** You grow, and each growth step pays DNA and opens new swim parts.
- [ ] Sprint and swim into a Glimmerfry with your mouth first.
  - **Should happen:** You bite it without a click, and it dies in one bite.
- [ ] Press the social stance key to call a mate, then swim to it.
  - **Should happen:** The Swim Editor opens. You can put a new part on.
- [ ] Climb out of the water while you are still small.
  - **Should happen:** You dry out, and are washed back to the pool.
- [ ] At full size, climb onto dry ground and hold sneak. Or press Crawl ashore.
  - **Should happen:** You come ashore as a creature with legs and the mouth your meals chose.

### Body editor

Shape your body, add parts, paint it and try it out.

**Set it up:** A Nest beside you, every part unlocked and 1,000 DNA.

- [ ] Use the Nest and open the editor. Hold the mouse over a part, then add it.
  - **Should happen:** The stat bars show what it would change, then the part sits on the body.
- [ ] Drag the part along the body, and scroll to resize it.
  - **Should happen:** It follows the mouse and stays joined to the body.
- [ ] Open Paint and hold the mouse over a colour scheme.
  - **Should happen:** Your creature wears it until you move away. A click keeps it.
- [ ] Open Test and walk about.
  - **Should happen:** The new body walks, and its moves work. No DNA is spent yet.
- [ ] Save, and look at yourself in third person.
  - **Should happen:** The DNA for each new part is gone, and you look as you did in the editor.

### Making friends

Win a wild creature over with displays and food.

**Set it up:** Three wild creatures of one kind beside you.

- [ ] Sneak up to one and press the social stance key.
  - **Should happen:** Your ability keys become displays, and it shows what it wants.
- [ ] Answer with the display or food it asks for.
  - **Should happen:** Its rapport fills. A wrong answer doesn't fill it.
- [ ] Keep answering until the rapport is full.
  - **Should happen:** It is your friend: it follows you, and stands on the left of your screen.
- [ ] Hit one of the others.
  - **Should happen:** Their kind likes you less, and the herd turns on you or runs.

### Fighting

Dodge, brace, parry and stagger.

**Set it up:** You at evolution level 3 beside your Nest, and an alpha in front of you.

- [ ] Wait for its head to glint, then tap the evade key.
  - **Should happen:** You sidestep, and its blow goes through you.
- [ ] Hold the evade key just as a white glint strikes.
  - **Should happen:** You parry: no damage, and it is wide open for a moment.
- [ ] Hit it until its stagger bar is full.
  - **Should happen:** It falls over, stunned, and takes more from your hits.
- [ ] Bring it to half health.
  - **Should happen:** It calls its herd to help.

### The apex

The boss at the end of the Creature stage.

**Set it up:** You at evolution level 5 with three companions, and the badlands apex in front of you.

- [ ] Look at it.
  - **Should happen:** It has a health bar and a stagger bar, and you see how you and your pack compare.
- [ ] Keep looking at it for five seconds, look away and back, then hold Shift.
  - **Should happen:** How you compare fades out and stays gone. Shift brings it back.
- [ ] Dodge a big move, then hit it while it pants.
  - **Should happen:** Its hide stops most of a hit, but not while it pants with its head down.
- [ ] Fight on until it roars.
  - **Should happen:** Everyone is thrown back, the stagger bar empties, and it fights differently from then on.
- [ ] Beat it.
  - **Should happen:** You get DNA and two part samples, and a message says the Creature stage is done.

### Apexes of other lands

Every kind of land has an apex of its own, with its own attacks.

**Set it up:** You at evolution level 5 with three companions, and the desert apex in front of you.

- [ ] Step aside when its sting hangs over you.
  - **Should happen:** It sticks in the ground, and the apex is open for two seconds.
- [ ] Bring in the forest apex, and stand in the gap of each row of roots.
  - **Should happen:** The roots go past you on both sides.
- [ ] Wear it down until it bows its head, then hit the saplings round it.
  - **Should happen:** Each one comes up in a single hit. Those left standing heal it.
- [ ] Bring in the swamp apex, and strike at its bubbles before they reach you.
  - **Should happen:** They burst without hurting anyone.

### Giants

A huge creature that wanders in and roams for days.

**Set it up:** A giant near you, and three companions.

- [ ] Stand still near it, then sneak past it.
  - **Should happen:** The ground shakes as it walks. It doesn't notice you while you sneak.
- [ ] Hit it, and shoot at it or run far off.
  - **Should happen:** It comes after you, and throws earth at whoever stays far away.
- [ ] Fill its stagger bar, and bring it to half health.
  - **Should happen:** It falls over. After that it roars, and its stomp lands twice.
- [ ] Beat it. If you have a tribe, stand by its Totem at dusk.
  - **Should happen:** You get DNA, a part sample and a giant's bone. The tribe's store is full, and the great feast costs no food.
- [ ] With a tribe, play an instrument about 20 blocks from another one, then walk home.
  - **Should happen:** It follows you, and settles by the camp until morning. Raiders that night turn back.

### Giant's bone

A blade that sleeps until you fight well, and then makes one Heavy move a giant's.

**Set it up:** A Nest, every part unlocked, two giant's bones and what a weapon costs.

- [ ] Give your creature claws at the Nest. In Shape weapon, pick Blade, Cut, then Giant's claws. Make it and wear it.
  - **Should happen:** It is pale with dark tips. Making it takes one giant's bone.
- [ ] Press Alpha. Parry it, or sidestep its blows, three times.
  - **Should happen:** Above the hotbar the bone stirs, then wakes. Sparks rise round you.
- [ ] Press your Heavy key beside several creatures.
  - **Should happen:** It hits all the way round. The ground flies up, and small ones are thrown down.
- [ ] Press it again when it is ready.
  - **Should happen:** It is your plain Heavy move. The bone sleeps again.
- [ ] With a tribe and an Armoury, use the other bone on a hunter or guard.
  - **Should happen:** They carry a weapon of giant's bone. In a fight its trick takes in everyone round them.

### Finds below

Places to come upon on the sea floor and in the caves, with something for each player once.

**Set it up:** A creature body, inside a hollow with crystal in it.

- [ ] Right-click the three brightest crystals.
  - **Should happen:** 10 DNA for each, and it goes dull for you alone.
- [ ] Press Bone pit. Dig the four ribs, then the skull.
  - **Should happen:** 5 DNA for each rib. The skull gives a part, or 25 DNA.
- [ ] Press Painted wall, and right-click the middle of the painting.
  - **Should happen:** It tells an old tale and gives 20 DNA.
- [ ] Swim out over the sea, 10 blocks deep or more, and press Warm chimneys.
  - **Should happen:** Bubbles rise from them. The warm water heals you, and three crusts give DNA.

### Tribes below

A free tribe that lives on the sea floor, and one that lives in the caves.

**Set it up:** A creature body, at the gate of a camp on the sea floor.

- [ ] Swim through the camp, over its huts and into one.
  - **Should happen:** Its people swim about, pick what grows there and gather at the vent. They leave you alone.
- [ ] Strike one of them, then swim off.
  - **Should happen:** The camp turns on you, and lets you go once you are 48 blocks away.
- [ ] Press Cave tribe. Walk in through the gate.
  - **Should happen:** A hall of rock with a carved face, rooms in the wall and mushroom huts round a crack of lava.
- [ ] Walk out by the gate again.
  - **Should happen:** A dug way leads on to a cave.
- [ ] Press Meeting Stones. By day, right-click who stands in the pool.
  - **Should happen:** One of the tribe trades with you, and a message says where its camp lies.

### Your tribe in the sea

A tribe of your own on the sea floor.

**Set it up:** A creature body with no tribe yet. Press Your own tribe first.

- [ ] Press Your own tribe. Look round.
  - **Should happen:** You stand by a Totem on a Reef Nest. Your body has Gill slits and your first kin hatch and swim.
- [ ] Look beside the Totem.
  - **Should happen:** A warm vent stands where a camp on land has its fire.
- [ ] Use the Totem, open Huts and plan a Den.
  - **Should happen:** Builders raise it of coral and shell, full of water.

### Wild events

The shows the wild puts on: hunters, falling stars, a ship that takes a creature.

**Set it up:** Night, and wild creatures beside you. Each shortcut starts an event, if the land suits it.

- [ ] Press Night Lurker, away from any Nest.
  - **Should happen:** A warning first. Then eyes in the dark, a growl and a big hunter. Torchlight holds it off.
- [ ] Press Falling stars.
  - **Should happen:** Rings on the ground show where they land. Each leaves a shard to break for DNA.
- [ ] Press Ship.
  - **Should happen:** A ship lifts one creature of the herd. Hit the ship and it lets go.
- [ ] Press Hunters.
  - **Should happen:** Howls from two sides, then hunters from both.

### The Nest

Your home: food, beds, jobs and its next level.

**Set it up:** A level 3 Nest full of food, with a bed for each of the creatures that live in it.

- [ ] Use the Nest.
  - **Should happen:** You see who lives there, how much food there is and what the next level needs.
- [ ] Open Work and give one creature another job.
  - **Should happen:** It goes off to do that job.
- [ ] Press Next dawn.
  - **Should happen:** Each worker has eaten, and the store has less food and more of what they gathered.
- [ ] Press Empty its food, then Next dawn.
  - **Should happen:** The Nest says that they went hungry, and work slows down.

### Pack and orders

Creatures that follow you, and the whistle that tells them what to do.

**Set it up:** Three companions, a Bone Whistle, and an alpha to call when you are ready.

- [ ] Hold the Bone Whistle and use it, then use it again.
  - **Should happen:** Each use gives the next order, and the word on each companion's card changes.
- [ ] Order them to stay, then walk 30 blocks away and back.
  - **Should happen:** They wait where you left them.
- [ ] Press Alpha. In the fight hold the order wheel's key and pick Focus.
  - **Should happen:** They all go for the one you look at.
- [ ] Hold the key again and pick Fall back.
  - **Should happen:** They leave the fight and come to you.

### Eggs and young

Two companions of a kind lay an egg, and their young takes after both.

**Set it up:** Four grown companions of one kind, and food they eat.

- [ ] Crouch and feed one companion, then another.
  - **Should happen:** Hearts show over both. They walk to each other.
- [ ] Wait a few seconds.
  - **Should happen:** They lay an egg, sometimes two or three.
- [ ] Use the egg with an empty hand, then press Hurry the egg until it hatches.
  - **Should happen:** It says how long is left. A small creature comes out that looks like its parents.

### Nest raids

Wild creatures come for your Nest's food.

**Set it up:** A level 3 Nest with creatures living in it, and a raid that comes in a few seconds.

- [ ] Stay by the Nest.
  - **Should happen:** A warning says who is coming, and they come from outside for the food.
- [ ] Watch the creatures that live there.
  - **Should happen:** The guards among them fight the raiders.
- [ ] Beat the raiders.
  - **Should happen:** A message says the raid is over and what was lost.

### Founding a tribe

The step from one creature to a people.

**Set it up:** The Creature stage done, DNA to found with, a Nest and a Totem to place. Only without a tribe.

- [ ] Place the Nest, if you have none here, then the Totem on top of it.
  - **Should happen:** The Nest becomes the foot of the Totem.
- [ ] Use the Totem, name your tribe and found it.
  - **Should happen:** 300 DNA are gone, and a message welcomes the tribe.
- [ ] Wait a few seconds by the Totem.
  - **Should happen:** Your first kin come out, with your own body.

### Kin, jobs and huts

Your kin work, eat, sleep and build.

**Set it up:** A tribe with food, wood and stone in reach. You stand at its Totem.

- [ ] Use the Totem and open Jobs. Press + beside a job.
  - **Should happen:** One more of your kin takes that job, and goes off to do it.
- [ ] Plan a hut on the Totem's screen, then place its stake on your land.
  - **Should happen:** Builders raise it block by block. Press Finish builds to skip the wait.
- [ ] Press Night.
  - **Should happen:** They gather at the fire at dusk, then go to sleep. Guards keep watch.
- [ ] Press Next dawn.
  - **Should happen:** Everybody has eaten, and the store has less food.

### Rival tribes

Win five tribes by music or force, and swap goods with them.

**Set it up:** All five rivals settled, and you near the camp of the closest with instruments, food and goods. It takes a moment to build.

- [ ] Walk into the camp and use the chief with an empty hand.
  - **Should happen:** A talk opens. You can ask who they are and what they want.
- [ ] Use their Totem with the food in your hand.
  - **Should happen:** They like you more. The number changes on the Totem's screen.
- [ ] Use their Totem with the Hide Drum.
  - **Should happen:** The chief plays a beat and you play it back. The first song begins with three slow lessons.
- [ ] Use the chief again and press Trade. Lay crates on both mats with + until it nods, then press Trade.
  - **Should happen:** It turns away or tilts its head at less. The goods change hands, and its number stays as it was.
- [ ] Hit the chief.
  - **Should happen:** It fights back as a champion, its guards join in, and none of them leaves the camp.

### Tail weapons

A crafted weapon for your tail, used with the Heavy move.

**Set it up:** A tribe, a body with arms and a tail club, a won tail, two won pairs of claws, and materials. You have a Nest, if none is near.

- [ ] Open the editor at a Nest, press Shape weapon and choose Tail. Pick a tip, a collar, a tail and a root.
  - **Should happen:** The tail changes as you pick, and so do its damage, reach, arc and recharge.
- [ ] Press Try it.
  - **Should happen:** Your creature slams the post behind it.
- [ ] Press Done and open Made parts. Click the won tail, then a pair of claws, and press Save.
  - **Should happen:** Both stay on. Your creature has the new tail in the world too.
- [ ] Stand with your back to an animal and press the Heavy move key.
  - **Should happen:** The tail hits it. The key is ready again after the time the tail's recharge says.

### Jaw weapons

Crafted jaws for your plain blow, which hold on to what they bite.

**Set it up:** A tribe, a body with arms and a mouth, a won pair of jaws, two won pairs of claws, and materials. You have a Nest, if none is near.

- [ ] Open the editor at a Nest, press Shape weapon and choose Jaws. Pick teeth, a brow, a jaw bone and a hinge.
  - **Should happen:** The jaws change as you pick. They bite harder than claws, and less often.
- [ ] Press Try it.
  - **Should happen:** Your creature bites the post.
- [ ] Press Done and open Made parts. Click a pair of claws, then the won jaws, and press Save.
  - **Should happen:** The claws come off, because both are for your plain blow. Your creature has the new jaws in the world too.
- [ ] Wait until your blow is ready, then bite a moving animal.
  - **Should happen:** It stands still for half a second. The next hold on the same one comes 10 seconds later.

### Shooters

A crafted weapon for a part that shoots, in three kinds.

**Set it up:** A tribe, a body with arms and a part that shoots, a won shooter, two won pairs of claws, and materials. You have a Nest, if none is near.

- [ ] Open the editor at a Nest, press Shape weapon and choose Shooter. Pick a dart, a muzzle, a barrel and a sac.
  - **Should happen:** The shooter changes as you pick, and so do its damage, reach, shots and how far off it goes.
- [ ] Press Try it.
  - **Should happen:** Your creature shoots the post, stops while it is too hot, and goes on.
- [ ] Make a cut, a pierce and a blunt shooter. Put each on in turn, save and shoot.
  - **Should happen:** Cut scatters splinters. Pierce is one dart that flies far. Blunt lobs a lump that also hurts whatever stands near.
- [ ] Keep shooting.
  - **Should happen:** It overheats after as many shots as the Shape view said.

### Diamond weapons

A town lets you learn and make tier III weapons.

**Set it up:** A town, a body with arms, three won weapons, the best of them of diamond, and materials. You have a Nest, if none is near.

- [ ] Open the editor at a Nest and press Shape weapon. Open Yours and take the diamond weapon apart.
  - **Should happen:** A dark piece of tier III fills in part of the way, and a diamond comes back.
- [ ] Press a dark piece of tier III, then one of tier IV.
  - **Should happen:** The first says how much of it you know. The second says your town must win a rival city first.
- [ ] Use From scratch, put the diamond weapon on under Made parts, save, and strike an animal.
  - **Should happen:** It strikes harder than bare hands, and from a little further.

### Weapons a city orders

A city asks for a certain weapon every 3 days, and pays six times what its market does.

**Set it up:** You in a friendly city, with three won weapons. One of them fits an order.

- [ ] Use the market keeper with an empty hand. Press Open the market, then click Orders.
  - **Should happen:** Up to three weapons on the counter, with what each pays. It is green where you have one that fits.
- [ ] Click each order.
  - **Should happen:** It says how long it stays open, and whether you have one, can make one, or haven't learned to.
- [ ] Click the green one, press Put it in the trade, then Trade.
  - **Should happen:** You were paid what it said, and the order is gone. The keeper still has as much to spend.
- [ ] Press Next dawn three times, then open the market again.
  - **Should happen:** There is a new order.

### Workshops in other cities

Buy a workshop from a market keeper. It uses and makes goods there each day and pays you a share.

**Set it up:** You in a friendly city with a trade route to it and money to spend. You own no workshop yet.

- [ ] Use the market keeper, by the stall, with an empty hand. Press Buy a workshop and point at the kinds.
  - **Should happen:** Each says what it makes, from what, and about how much a day at today's prices.
- [ ] Press the one that would make the most.
  - **Should happen:** It is yours, and your purse went down by its price.
- [ ] Close, press Next dawn, then use the keeper and press the button with your workshop's name.
  - **Should happen:** It says what it made yesterday, or why it stood still, and what it holds.
- [ ] Press Make something else, then a kind.
  - **Should happen:** Your purse pays for the tools, and it says that it starts work at dawn.
- [ ] Press Sell it, then Sell it for.
  - **Should happen:** The money is in your purse, and the keeper offers you a workshop again.

### Your own caravan

Send out a caravan with a hero to lead it. It trades from city to city and pays you.

**Set it up:** You in a friendly city with money to spend and a free hero beside you.

- [ ] Use the market keeper, by the stall, with an empty hand. Press Send out a caravan, then a small one.
  - **Should happen:** Your purse went down by its price, and your hero is gone from beside you.
- [ ] Open that hero's page and look at what they do.
  - **Should happen:** It says that they lead your caravan.
- [ ] Press Next dawn, then look at your purse.
  - **Should happen:** It pays you 100, a tenth of the 1,000 it has over 2,000, less if it has bought goods already.
- [ ] On the hero's page press Give a duty.
  - **Should happen:** It says which city the caravan is in or goes to, and what it has.
- [ ] Press Call the caravan in and wait a moment.
  - **Should happen:** The money for all it has comes to your purse, and your hero is back, or waits in Storage if you are far away.

### Trade agreements

Agree to trade with a ruler's land. Caravans on both sides then prefer each other's cities.

**Set it up:** You by the bell of a capital whose ruler likes you and is about as rich as your town.

- [ ] Use the governor, by the bell, and press Trade.
  - **Should happen:** It says what an agreement does. You can press Offer a trade agreement.
- [ ] Press it.
  - **Should happen:** The governor agrees, and a pop-up says for how many days.
- [ ] Press Trade again.
  - **Should happen:** It says that the agreement stands and how many days are left. The offer is gone.
- [ ] Press Open the war map, click that city and point at the line at the bottom left.
  - **Should happen:** It says that its side has a trade agreement with your town.

### Buying a city from its ruler

At Trading 300 a ruler's cities can be bought at the bargaining table, or swapped for one of yours.

**Set it up:** You by the bell of a capital, with Trading 300 and enough in your town's fund for its cheapest city.

- [ ] Use the governor, by the bell, and press Bargain. Press Ask for, then A city.
  - **Should happen:** Its cities are listed, each with a price. All of them are far over 100,000.
- [ ] Pick the cheapest, then press Make it fair.
  - **Should happen:** The price lies on your side, and the scales are level.
- [ ] Press Offer.
  - **Should happen:** The governor says that the city is yours. A message says that it joined your town, and the fund went down by the price.
- [ ] Open the war map and find that city.
  - **Should happen:** Yours stands under its name.
- [ ] Go to that city. Break a block of a house, put down one of yours and open a door.
  - **Should happen:** All of it works, as in your own town.

### Lords and robbers on the roads

Every city's lord is out for a reason, and so are the robbers who wait for its traders.

**Set it up:** A town that has met two cities of one civilization. You stand outside its capital by day, and its lord has just set out beside you. The cities take a while to build the first time.

- [ ] Look at the party before you.
  - **Should happen:** A cloaked lord carries the banner before a short column. A ruler has a crown too. The name says who it is and what they are doing.
- [ ] Right-click the bearer.
  - **Should happen:** A line above your hotbar says who leads, how many they are and what they are about.
- [ ] Walk beside them for a while.
  - **Should happen:** They keep to their way towards the city they named, and go round your town's land and ravines.
- [ ] Press Robbers here, a little ahead of the lord.
  - **Should happen:** Robbers with a dark red name stand by the road. When the lord comes near they run, or are scattered and gone.
- [ ] Fly 100 blocks away and come back.
  - **Should happen:** The party is gone while nobody is near and stands on its road again when you return, further along.

### A leader falls in battle

A lord or ruler can die in a battle, and somebody else then leads their city.

**Set it up:** The capital of the lords test. You stand outside it by day, and its ruler has just set out beside you. The cities take a while to build the first time.

- [ ] Read the name above the bearer before you.
  - **Should happen:** It names the ruler and what they are doing.
- [ ] Press Leader falls.
  - **Should happen:** The one in front falls and lies there. Two gold pop-ups say who has fallen and who leads in their place.
- [ ] Watch the party.
  - **Should happen:** A soldier without a cloak carries the banner now. Its name says they go home without a leader.
- [ ] Press Lord here.
  - **Should happen:** A new party sets out under the new leader, who looks different from the one who fell.

### Civilizations at war

Rival sides go to war and make peace by themselves, and their lords fight it on the roads.

**Set it up:** The capital of the lords test, now at war with the nearest city of another side. You stand outside it by day, its lord beside you. The cities take a while to build the first time.

- [ ] Watch for the pop-up.
  - **Should happen:** It says which side has gone to war with which. The Journal's News keeps it.
- [ ] Press Open the war map, click the capital and point at the line at the bottom left.
  - **Should happen:** It says who the civilization is at war with.
- [ ] Close the map and press Why that?
  - **Should happen:** The lord's list now has raiding the enemy in it, with what it is worth.
- [ ] Press Enemy lord.
  - **Should happen:** Their lord stands ahead. The two go for each other or the weaker runs home. After a fight a pop-up says who beat whom.
- [ ] Press Make peace.
  - **Should happen:** A green line says so, and the lords go back to their roads.

### Caravans that choose their road

A city's caravan sells where goods are dear, buys where they are cheap, and picks its next city by that.

**Set it up:** A town that has met two cities. You stand outside one by day, and its caravan has just set out before you. The cities take a while to build the first time.

- [ ] Look at the cart before you, and at the names over its crew.
  - **Should happen:** They say which city it is from and which it is going to.
- [ ] Walk beside it for a while.
  - **Should happen:** It drives towards the city it named, and doesn't turn round.
- [ ] Press Robbers here, a little ahead of it.
  - **Should happen:** If they are more than its guards they go for it, and the caravan is gone. Otherwise they let it by.
- [ ] Press Caravan here, then hit the cart until it breaks.
  - **Should happen:** Its crates lie on the road. Its city holds it against you.

### The tribes of a city

Two or three tribes round each rival city feed it, send it goods and go with it.

**Set it up:** A town that has met two cities. You stand outside one by day, and one of its tribes settles 40 blocks ahead. The city takes a while to build the first time.

- [ ] Walk ahead to the camp and use its chief.
  - **Should happen:** They say which city they answer to, how to win them over, and what your town has done so far.
- [ ] Open the Atlas, point at the camp, then at the line under its city's name.
  - **Should happen:** The camp says whom it belongs to and what it brings. The line is for what all its tribes bring.
- [ ] Take 32 of what they are short of and give the chief two loads. Then look at the raid.
  - **Should happen:** They are won over, and Trade at their city goes up. They are friends now, so no raid.
- [ ] Press City tribe here for another one. Go to its chief, press Raid them and beat everyone in the camp.
  - **Should happen:** They fight back, and your party helps if it is near. A red bar says to beat them first.
- [ ] Stay by the Totem for 8 minutes, then look at the city's food again.
  - **Should happen:** The bar counts down. The camp smokes, its tribes bring less, and chat says how many left it.

### Raids at dawn

Your garrison raids a city for captives and loot.

**Set it up:** A town with a strong garrison and a level 2 Barracks, and a city nearby with fewer guards.

- [ ] Open the Atlas, click the city named in the message, press Come closer, then Raid at dawn.
  - **Should happen:** It shows your troops, what you know of its garrison and what the raid costs.
- [ ] Press Set out at dawn, then Call it off, then Set out at dawn again.
  - **Should happen:** The page says each time whether they go.
- [ ] Press Next dawn.
  - **Should happen:** A message says what they brought home and how many captives.
- [ ] Press the Party key (O) at your Hall and choose Captives.
  - **Should happen:** The captives are in the Jail. Some of your own troops may be hurt.

### A city you took

Say what becomes of a city and its beaten garrison, then hold it.

**Set it up:** You have just taken a rival city, with your party of 16 beside you.

- [ ] Pick Mercy, Pillage or Devastate, then press Decide.
  - **Should happen:** A line says what your town took. Pillage and Devastate cost loyalty.
- [ ] Press the Party key (O).
  - **Should happen:** The city's garrison is on the left, and above it what its troops are worth and how many keep it quiet.
- [ ] Click some of its troops and press Take as captives, leave some of your own there, then press Done.
  - **Should happen:** Its troops are your captives now, and yours stay there.
- [ ] Press + by what its troops are worth.
  - **Should happen:** The limit goes up by one step.
- [ ] Press Next dawn, then the Party key.
  - **Should happen:** Troops can go both ways now, and they cost your fund nothing.

### Captives

Foes you beat are taken alive: keep them, take them in, or sell them.

**Set it up:** A town with a level 2 Barracks. Your party stands at the Hall with 6 captives it has just taken, and the Jail holds 4 more.

- [ ] Press the Party key (O) and choose Captives.
  - **Should happen:** The Jail is on the left with 4 of 16, and those with you on the right with 6 of 8. Bars and a grey back mark them.
- [ ] Click some and press Take with you or Put in the Jail, then Done.
  - **Should happen:** They walk across. No more fit with you than one for every 2 troops.
- [ ] Press Next dawn a few times and look again.
  - **Should happen:** Some rows say how many will serve. Click the gold + and press Done, and they are troops.
- [ ] Press To the city, use its governor and choose Recruits and captives, then Sell captives.
  - **Should happen:** Each row has a price. What you sell goes over to the city, and the fund grows by it.
- [ ] Choose Captives again away from your Hall.
  - **Should happen:** The left side says that there is no Jail here, and that any city buys them.

### A won field

Look over a won field and choose captives and spoils.

**Set it up:** Your party of 16 stands out in the open near your town, and a small army of a rival city is 30 blocks away.

- [ ] Walk up to the army's banner bearer and choose Fight.
  - **Should happen:** They fight on the spot, or on a battlefield if both sides are big enough.
- [ ] Win. On a battlefield, hold the orders key and F to leave.
  - **Should happen:** You see your troops at their banner at dusk, the captives on the left and the spoils on the right.
- [ ] Press Choose and move some captives with the arrows.
  - **Should happen:** The one you click stands in front. The number at the top right never goes over what you can guard.
- [ ] Press Next, point at a weapon, then move some things with the arrows.
  - **Should happen:** Its numbers show beside what you fight with now. Nothing there puts it on, and the load bar never goes over its end.
- [ ] Press Done, then open the Party screen (O).
  - **Should happen:** The captives and food you chose are there. The weapon is under Yours in the Shape view, at a Nest.

### Field battles

Two armies on a field of their own, with you in the middle.

**Set it up:** A battle of 24 against 24. You are taken to the field.

- [ ] Look about behind the gold line until the horn sounds.
  - **Should happen:** Your army forms up by kinds. Nobody crosses the line before the horn.
- [ ] Hold the order wheel's key, press a number and left click a spot. Still holding it, press E.
  - **Should happen:** That kind of troop goes there and the others stay, then they charge.
- [ ] Order a line to face another way, then send a group round the side of one that is fighting.
  - **Should happen:** Each soldier walks to its new place on its own. The group that is struck from the side loses heart and may run.
- [ ] Watch some that carry a horn, a club and a shield fight.
  - **Should happen:** They strike with it, from above, below and both sides. Horns strike from furthest off, clubs are slow, and shields go up.
- [ ] Win, lose or press Leave.
  - **Should happen:** The battle says how it ended. You are back where you were, with all your items.

### Vehicles

Build a vehicle from parts on the Workshop's pad and drive it.

**Set it up:** A town with a Workshop, a Vehicle Workshop to place, and what a cart takes.

- [ ] Hold the Vehicle Workshop, then place it on your town's land and use it.
  - **Should happen:** An outline shows its pad, 9 by 11 blocks. Then you look at the pad from beside it, with ready vehicles in a row below.
- [ ] Pick the Cart and press Try it. Get off after a while.
  - **Should happen:** You drive it for a minute at most and pay nothing. Then you are back at the Workshop.
- [ ] Pick the Cart and Change it first. Add a part, then press Build it.
  - **Should happen:** What it costs leaves your bags. The cart goes up on the pad in four stages, and stands there when it is done.
- [ ] Drive it 30 blocks over road and grass and get out. Pick it under Vehicles in the Workshop and press Tow home.
  - **Should happen:** It is faster on the road. It is towed home to the pad in 10 seconds, the only place to change or scrap it.
- [ ] Use the Bone Whistle on it.
  - **Should happen:** One of your town's guards climbs aboard.

### Wrecks and mending

A wrecked vehicle keeps its cargo where it lies, and a mallet mends one on the road.

**Set it up:** A town with a wagon wrecked 40 blocks east of the Hall and a damaged one beside it, a Builder's Mallet, a compass and an Atlas.

- [ ] Hold the compass and turn round.
  - **Should happen:** A strip at the top of the screen has a mark for the wreck. Look at it to read its name and how far it is.
- [ ] Open the Atlas and point at the broken wheel.
  - **Should happen:** It says whose wreck it is and how many days it stays.
- [ ] Walk to the wreck and use it. Take the wheat, and try to put something in.
  - **Should happen:** It lies on its side with parts gone. Things come out, but nothing goes in.
- [ ] Take everything out and close it.
  - **Should happen:** The wreck is gone within a second.
- [ ] Use the Builder's Mallet on the damaged wagon until it is whole, then once more.
  - **Should happen:** Each use takes some of what it is made of and mends a tenth. On a whole one it reads its plate.

### First flights

Take off, and learn to fly over your own town.

**Set it up:** A town with a Launch Pad, and a Dart on it with a full tank. You stand beside it.

- [ ] Step into the ship and hold jump.
  - **Should happen:** It lifts off, and the line at the top shows the first step of flight school.
- [ ] Fly through the marks of light.
  - **Should happen:** Each goes out as you pass, and the line counts them.
- [ ] Do the next steps that the line gives you.
  - **Should happen:** Each tool you need is on your ship already, and the line says what to do with it.
- [ ] Land beside the pad and get out.
  - **Should happen:** The ship slows down by itself and stands level.

### Inside your ship

Rooms you can walk about in, even in flight.

**Set it up:** Your ship on its pad, and you beside it with a chest and a torch.

- [ ] Use the ship's bay door.
  - **Should happen:** You stand inside, in rooms that follow the ship's design.
- [ ] Put the chest and the torch down, then try to break a wall.
  - **Should happen:** Your blocks stay. The wall doesn't break.
- [ ] Use the helm in the cockpit and take off.
  - **Should happen:** You fly the ship.
- [ ] High up, press the key to get up from your seat.
  - **Should happen:** You are inside again while the ship is in the air, and your blocks are where you put them.

### Shipyard

Build your own ship from modules.

**Set it up:** Your ship on its pad, and you beside it.

- [ ] Use the Launch Pad and open the Shipyard.
  - **Should happen:** Your ship stands there, with a list of modules and its numbers.
- [ ] Press a module, then click a gold face.
  - **Should happen:** It joins the ship, and the numbers that change are shown before and after.
- [ ] Take the landing gear off.
  - **Should happen:** A red line in the flight check says what is wrong, and you can't build.
- [ ] Press Fix or put it back, then close without building.
  - **Should happen:** The red line is gone, and your ship is as it was.

### Space and warps

Leave the sky, cross space and warp to another star.

**Set it up:** Your ship on its pad with a full tank, every drive and the stars around you charted.

- [ ] Fly straight up past the clouds.
  - **Should happen:** At a height of 320 you are in space, with your planet below you.
- [ ] In the pilot's seat, press the galaxy map key.
  - **Should happen:** The map opens on your star and its planets.
- [ ] Press Galaxy, pick a star inside the circle and warp there.
  - **Should happen:** It takes ten seconds, then you are at that star.
- [ ] Fly into the air of a planet there.
  - **Should happen:** You come down over its land. A mark shows where you will land.

### Exploring a planet

What is on another world, and what its air does to you.

**Set it up:** You on Hush, on foot, with a Survey Lens and a Turtle Shell to wear against the thin air.

- [ ] Walk about with the Turtle Shell on, then take it off.
  - **Should happen:** Without it a mark over your hunger bar fills up. When it is full it hurts.
- [ ] Look at a wild creature and use the Survey Lens.
  - **Should happen:** Its kind is written into the journal's Planets page, and the first pays DNA.
- [ ] Use the lens on nothing.
  - **Should happen:** It points to the planet's Waymark, and says how far.
- [ ] Jump, and drop from a high place.
  - **Should happen:** You jump higher and fall more slowly than at home.

### Colonies

A second home for your town, and a planet you make green.

**Set it up:** You on Hush with an Outpost Kit and a Turtle Shell, and a ship at home.

- [ ] Use the Outpost Kit on level ground.
  - **Should happen:** An Outpost block stands there, with plots round it. A message says your colony is founded.
- [ ] Use the Outpost block.
  - **Should happen:** It shows the colony's plots, goods, cargo and the planet's level.
- [ ] Press Living planet, then look about.
  - **Should happen:** The ground turns green round the colony, and the air no longer hurts you.
- [ ] Press Colony raid and stay close.
  - **Should happen:** Raiders come down and shoot at the buildings, and a message says how it ended.

### Empires

Talk, trade and make friends or enemies among the stars.

**Set it up:** A town with a ship. An empire is on the line as soon as you start.

- [ ] Greet them: friendly, proud or plain.
  - **Should happen:** They answer in their own way, and their mood shows in how they stand.
- [ ] Open Ask, and ask about their people.
  - **Should happen:** They tell you what they honour and what they won't forgive.
- [ ] Hold the mouse over the meter under them.
  - **Should happen:** It shows how you stand, and why.
- [ ] Open Trade and Diplomacy.
  - **Should happen:** What you can't do from here is dim, and says that it takes a visit.

### Corsairs

A fight between ships.

**Set it up:** Your ship on its pad with a full tank. Get in and climb before you press Two Corsairs.

- [ ] Take off, then press Two Corsairs.
  - **Should happen:** Two ships come at you, and a warning says so.
- [ ] Pick a weapon on the tool belt and hold attack at one.
  - **Should happen:** A panel shows its shield, then its hull. The white cross is where your shots land.
- [ ] Destroy one.
  - **Should happen:** It breaks up, and sometimes leaves loot.
- [ ] Let them hit you until your hull is gone.
  - **Should happen:** Your ship is crippled and never destroyed. You are offered a tow home.

## 0.41.0

### Every time

- [ ] Open a world from the last release.
  - **Should happen:** It loads, and your body, tribe, town and ship are as you left them.
- [ ] Start a new world and hatch.
  - **Should happen:** The first minutes play without a stutter or an error.
- [ ] Save, quit and load again after trying the new systems.
  - **Should happen:** Nothing is lost.

### Sea, land and deep

Water, dry land, the dark and the sun are hard on a body that isn't made for them. Parts make it at home.

**Set it up:** A level 3 Nest with creatures, the parts for sea, land and caves, and 1,000 DNA. Stand near deep water for the first steps.

- [ ] Dive in Survival with no fins or gills, and wait.
  - **Should happen:** Your bubbles last 30 seconds, then you begin to drown.
- [ ] Use the Nest, add Gill slits and save. Read the line under the body's numbers, then dive again.
  - **Should happen:** It says At home in: Land, Sea (small window: point at the last number). You stay under for good, and walk on land as before.
- [ ] Call a companion out of the Nest, swim out over deep water with it and stay there for a minute.
  - **Should happen:** By the shore it turns back, and a message says it waits for you ashore. Whistle it round to follow and it comes in after you.
- [ ] Press Born to the sea, take off the gills if you have them, and stand on dry land.
  - **Should happen:** A row of drops over your hunger bar dries up in 30 seconds, then it hurts. Feet in water fill it in 3 seconds.
- [ ] Press Born to land and shut yourself in without a light.
  - **Should happen:** The screen closes in dark, and names are hidden past 6 blocks. A torch lifts it.

### Town sheet

Five numbers for your town, why each moves, and work for idle builders.

**Set it up:** A town with full stores and nothing left to build. It holds one city and has seen another. Start as a new player.

- [ ] Use the Hall and click each of the five numbers.
  - **Should happen:** Each hangs over its place in town. The lines at the bottom say why it moves, and add up to the change under the number.
- [ ] Press Nothing to build at the top right, then Coin and Fields.
  - **Should happen:** The change under Food goes down with Coin and up again with Fields. The money a day at the top right does the opposite.
- [ ] Note Security, close the sheet, press Next dawn and use the Hall again.
  - **Should happen:** Security moved a fifth of the way to where it was heading.
- [ ] Press > by the town's name.
  - **Should happen:** The city you hold, with the same five numbers, its governor and what it works for.
- [ ] Go back, press Your town, then Towns. Click who stands for the city you don't hold and press Its numbers.
  - **Should happen:** Words such as Looks well fed, and no numbers.

### The bargaining table

Sit down with a governor: credits and goods one way, credits, goods, a war or an end to trade the other.

**Set it up:** You by the bell of a city that likes you and trades with your enemy, with 8 crates of goods and money in your town's fund.

- [ ] Use the governor, by the bell, and press Bargain.
  - **Should happen:** A hall with a table, you on the left and the governor on the right, both alive.
- [ ] Press Ask for, then An end to trade, and pick the city.
  - **Should happen:** A paper lies on the table, the scales tip to the governor's side and it leans back.
- [ ] Press Make it fair.
  - **Should happen:** Credits lie on your side, the scales are level and the governor leans in.
- [ ] Press Offer.
  - **Should happen:** The governor agrees, your fund went down by that much, and those two cities stop trading.
- [ ] Press Bargain again.
  - **Should happen:** It has bargained enough for now and only takes a gift. After three dawns it bargains again.

### Your troops and party

The garrison and your party stand in your town's yard.

**Set it up:** A town with a Barracks and a dozen troops, some of them ready for an upgrade. You stand at its Hall.

- [ ] Press the Party key (O).
  - **Should happen:** The garrison stands in the town's yard on the left and your party on the right, with a number over each kind of troop.
- [ ] Click some of the garrison and press Take with you, then try it with 5 and All, or with Shift and Ctrl held.
  - **Should happen:** They walk across, and the numbers over both sides change.
- [ ] Click some whose name says they can be upgraded, press the button with the better troop's name, then Done.
  - **Should happen:** One of them becomes the better troop, and the fund pays for it. A banner bearer walks behind you.
- [ ] Walk 100 blocks away and use one of those troops.
  - **Should happen:** Your party stands round where you are, with the orders at the top left: follow, camp or go home.
- [ ] Press Next dawn.
  - **Should happen:** The party has eaten, and the town's fund is as it was.

### Heroes

Kin and companions with a name learn six skills and are never troops.

**Set it up:** A town with a hero beside you, whose Leading is at 150, and one of your kin to raise. You stand at its Hall.

- [ ] Press the Party key (O), click the hero and press Meet.
  - **Should happen:** One panel opens over the Party screen, with their skills, task and outfit. There are no tabs.
- [ ] Click Leading, which is gold, and choose one of the two talents.
  - **Should happen:** The pop-up closes and Leading is still gold: three levels offered two each. The other talent is gone for good.
- [ ] At your Hall open People, pick one of your kin and press Hero, then Raise to hero.
  - **Should happen:** Their page shows all six skills at 0. They still live in your town.
- [ ] Press Knock out, then Heal.
  - **Should happen:** The hero disappears, is shown as hurt on the Party screen, then comes back.
- [ ] Go to the nearest city, ask the governor for Recruits and press Playhouse.
  - **Should happen:** You face somebody with legs and two skills. Hire takes money from the fund and they join you.

### Captains and governors

A hero leads a second party with a duty from the war map, or governs.

**Set it up:** A town with a dozen troops in its garrison, a hero beside you, and one of your kin to raise. You stand at its Hall.

- [ ] Press the Party key (O), move all troops to your party and press Done.
  - **Should happen:** A banner bearer walks behind you.
- [ ] Press O, click the hero's card, then Give a duty, Lead a party. Move 6 over and press Done.
  - **Should happen:** The hero leaves your side, and a second banner with their troops follows you.
- [ ] On the war map click their tent, press Give a duty and Guard a place, then click the map.
  - **Should happen:** They set out for it. Point at their tent to read what they do.
- [ ] Click them again and choose Go home.
  - **Should happen:** They walk home, their troops join the garrison, and the hero is free again.
- [ ] Raise your kin under People, then Give a duty, Govern.
  - **Should happen:** Their page says that they govern your town.

### What your party carries

Troops and animals carry goods for you, counted by kind, as in Bannerlord.

**Set it up:** A town with a dozen troops in its garrison and some goods on you. You stand at its Hall.

- [ ] Press the Party key (O), move all troops to your party and press Done. Open your inventory and click Party.
  - **Should happen:** Your own things are on the left and the party's on the right. The bar shows its load.
- [ ] Shift-click a stack of yours, then press Store all I carry.
  - **Should happen:** They show on the right as one row for each kind, with a number. Your hotbar stays as it was.
- [ ] Click a row and press Take 1, Take a stack, then Keep.
  - **Should happen:** Each comes back to you, and the row is marked as kept. Point at the bar: a list says who carries how many stacks.
- [ ] Have bread, cooked beef and cookies in the party, press O and point at Morale.
  - **Should happen:** One line says how much different kinds of food add: 6 for three kinds.
- [ ] Close it, press O and send the party home. Open Party again.
  - **Should happen:** Everything lies at your Hall. You can take things out and put nothing in.

### Recruiting

Cities, villages and tribes offer their own troops, as Bannerlord's notables do.

**Set it up:** A friendly city with every recruit's place open, and money in your town's fund. You stand before its Hall.

- [ ] Use the city's governor and choose Recruits.
  - **Should happen:** Four people of the city stand there with their recruits, and you stand in front.
- [ ] Click a recruit twice, then another.
  - **Should happen:** They walk over to you. At the top right your party, the fund and the wages show what will change.
- [ ] Press Hire.
  - **Should happen:** The fund pays and they stay with you. Once you close it, a banner bearer with your troops walks behind you.
- [ ] Press Troops, click one of the tree and press an arrow by the title.
  - **Should happen:** The card shows that troop's numbers, whom it is strong and weak against, and other lands' troops.
- [ ] Press Back and Cancel, press Next dawn and ask the governor again.
  - **Should happen:** Each of the four has found one new recruit.

## 0.39.0

### Every time

- [ ] Open a world from the last release.
  - **Should happen:** It loads, and your body, tribe, town and ship are as you left them.
- [ ] Start a new world and hatch.
  - **Should happen:** The first minutes play without a stutter or an error.
- [ ] Save, quit and load again after trying the new systems.
  - **Should happen:** Nothing is lost.

### Your body's blow

Your body does the hitting, whatever you hold, and enchanted books go on made weapons.

**Set it up:** A tribe, a body with arms, two won pairs of claws, an anvil, two enchanted books, 30 experience levels, an iron sword and a diamond sword. You have a Nest, if none is near.

- [ ] Point at the diamond sword in your inventory.
  - **Should happen:** It says your body does the hitting, and that it adds 0.5.
- [ ] Strike an animal with an empty hand, then another with the diamond sword.
  - **Should happen:** Both take as many blows, or one fewer with the sword.
- [ ] Use the Nest, put claws on under Made parts and save. Then sneak and use the Sharpness book on an anvil.
  - **Should happen:** A line says the book is on your weapon, and 15 levels are gone. The card under Made parts names it.
- [ ] Do the same with the Smite book.
  - **Should happen:** It says the weapon has a book that adds damage already. The book and your levels stay.
- [ ] Open the Journal's Guide at Your blow and your weapons.
  - **Should happen:** It tells all of this.

### Founding a town

The ground is checked before a Town Hall goes down.

**Set it up:** A tribe that is ready to found a town, and a Town Hall to place. Only without a town: else use Start as a new player.

- [ ] Place the Town Hall right beside your Totem, on flat ground, and use it.
  - **Should happen:** You can name your town and found it. No warning.
- [ ] Name it and press Found. Watch, then wait for the cards.
  - **Should happen:** A flame leaps from the Totem to the Hall and your kin cheer. Then a card says what came with you.
- [ ] Or try it with a hill or water close by.
  - **Should happen:** It warns you how many plots are level and dry. Placing it again builds there anyway.
- [ ] Wait a few minutes near the Hall.
  - **Should happen:** Citizens raise the big Hall north of the square. If something is in the way, a message says what and where.

### Town planner

Your town from above, for placing, moving and changing buildings.

**Set it up:** A town with full stores and a finished Town Hall. You stand on its square.

- [ ] Use the little bell house, then open Plan.
  - **Should happen:** The Town Hall is whole, north of it. The view rises over your town. Drag moves it, right-drag turns it, scrolling comes closer.
- [ ] Pick a House, then point at free plots.
  - **Should happen:** Plots turn green where it is worth more and red where less. A see-through House shows on the plot.
- [ ] Click a green plot.
  - **Should happen:** The House is ordered, and the builders start on it.
- [ ] Click a finished building.
  - **Should happen:** A small menu beside it: Raise, Move, Turn or Take down. Take down asks once. Escape closes it.

### Town drafts

Pencil in the town to come, and the builders work through it.

**Set it up:** The same town as the Town planner.

- [ ] Use the Hall, open Plan, then press the pencil. Pencil in three buildings.
  - **Should happen:** Each shows a number, its place in the order. Your stores don't change.
- [ ] Click one of them, then Build sooner.
  - **Should happen:** The numbers change places.
- [ ] Press Start building.
  - **Should happen:** They start one by one, at least 5 seconds apart. Each is paid for when it starts.
- [ ] Pencil in more than you can pay for.
  - **Should happen:** It waits, and says what for at the top left.

### Wards

Say what each block of four plots is for, and let citizens fill it.

**Set it up:** The same town as the Town planner. It has empty wards round the middle.

- [ ] Use the Hall, open Plan, then press the four squares. Pick Homes and Citizens fill it, then click an empty ward.
  - **Should happen:** The ward takes the colour of Homes. Point at it and it says what they raise next.
- [ ] Wait a few seconds.
  - **Should happen:** Citizens start a House there by themselves, two plans at once at most.
- [ ] Raise the reserve above what your town has.
  - **Should happen:** They stop starting buildings, and the ward says they are saving up.
- [ ] Take down something they built there.
  - **Should happen:** The ward is left to you: they don't put it back.

### Level town

Citizens fill the holes and cut the bumps of a town, from its square out.

**Set it up:** A small town from before this, with bumps and holes round its square. Best as a new player, on hills.

- [ ] Use the Hall. Pick May the citizens level the town, then Level it.
  - **Should happen:** A message says they start. Not now leaves the town as it is, and you can still ask later.
- [ ] Put a few blocks of your own on a bump, then watch the square.
  - **Should happen:** Citizens walk to the bumps and holes, dig and fill. The ground under your blocks stays.
- [ ] Wait, or walk round.
  - **Should happen:** The square comes first. A step in the ground gets a low stone wall, and streets climb it.
- [ ] Look at the camp's huts and the Totem.
  - **Should happen:** The huts are raised again in one ward, one at a time, for free. The Totem gets a stone step.

### Great City

A fourth size, for your own town only.

**Set it up:** A town with all a Great City needs: level 5, 80 citizens, 4 districts and 2 Temples. It takes up to a minute to set up.

- [ ] Wait 5 seconds.
  - **Should happen:** A message says your town is a Great City and how much land it took.
- [ ] Walk out to the old wall.
  - **Should happen:** A bigger wall goes up further out, then the old one comes down. New streets are laid between them.
- [ ] Use the Hall, then open Plan.
  - **Should happen:** The town has 32 wards, with a new ring of them outside.
- [ ] Watch the game's speed with everybody out by day.
  - **Should happen:** No stutter as you walk about.

### Newcomers

People come to live in your empty Houses by themselves, more to a happy town.

**Set it up:** Your town with empty Houses, food and a Garden, and you at its Hall by day.

- [ ] Press Newcomers arrive.
  - **Should happen:** They walk in by the south avenue, and a message says how many came to live in your town.
- [ ] Go to your Hall and open People.
  - **Should happen:** Your friends stand in the street before one of your Houses. The lines at the top say how many come at the next dawn.
- [ ] Press Houses, then the arrows.
  - **Should happen:** The view goes to each House. Its people stand before it, and the top lines say its level and comfort.
- [ ] Press Change places, pick another House with the arrows, then press Change with these.
  - **Should happen:** The people of the two Houses change places.
- [ ] Press Next dawn a few times.
  - **Should happen:** More come each day, until the Houses are full. The Hall then says it needs more Houses.

### Town offices

The leader gives members an office: Marshal, Envoy or Treasurer.

**Set it up:** A town. The offices need three players in it, so ask two friends to join. Alone you can only check the first step.

- [ ] Type /town citizens while you are alone in the town.
  - **Should happen:** It lists you, says that everyone acts as a steward, and has no buttons for offices.
- [ ] With three players in the town, type it again and press Make Marshal beside one.
  - **Should happen:** Everybody hears who the Marshal is.
- [ ] Let the Marshal run the camp of a siege, and another member try it.
  - **Should happen:** The Marshal can. The other hears who may.
- [ ] Press the office again.
  - **Should happen:** The office is taken back.

### Crews

Citizens find their own work from your buildings, in crews with a leader, a goal and a speciality.

**Set it up:** A town of 24 with three friends who can lead, early in the morning. Its builders are one goal short of a speciality.

- [ ] Use the Hall, click People, then Work, and pick the Miners.
  - **Should happen:** It says how many your buildings ask for, or which building asks. There is no - or + to press.
- [ ] Place a Works, press Finish builds, and look at the Miners after half a minute.
  - **Should happen:** Your buildings ask for 3 more, and miners have taken it up.
- [ ] Sneak-use the Bone Whistle on a citizen who moved in, then on a friend.
  - **Should happen:** The first finds their own work. The friend gets the wheel of jobs.
- [ ] Pick Builders and choose a leader. Press More, set the goal, then press Finish builds.
  - **Should happen:** The crew works better with a leader. Goal met, and it can pick a speciality.
- [ ] Hold the Bone Whistle, hold the order wheel's key and pick a crew on the inner ring.
  - **Should happen:** The outer ring has that crew's orders, and only that crew follows them.

### City sheet

Every city runs on the same four numbers: Food, Order, Garrison and Militia.

**Set it up:** A town that knows one city well and has only seen another from outside. The Atlas opens.

- [ ] Click the friendly city, press Come closer and point at the line under its name.
  - **Should happen:** It has true numbers for Food, Order, Garrison and Militia.
- [ ] Press Back to the land and do the same with the other city that you have met.
  - **Should happen:** It only says how it looks from outside, such as well fed, with a strong garrison.
- [ ] Go back, click your own town and press Come closer.
  - **Should happen:** The same numbers for your town, at the bottom. Militia is left out for now.

### City crowds

Rival cities show up to 80 people living their day.

**Set it up:** You at the bell of a big city, in the morning. The city takes a while to build the first time.

- [ ] Walk the streets for a minute.
  - **Should happen:** People all over the city: working, shopping, strolling and talking. About one in six is on the square.
- [ ] Use three different citizens with an empty hand.
  - **Should happen:** Each opens a talk with something true about the city. After the third you know its numbers on the Atlas.
- [ ] Press Night and wait.
  - **Should happen:** They go home through their doors. Only the watch stays out, with spears.
- [ ] Watch the game's speed on the square.
  - **Should happen:** No stutter with everybody out.
- [ ] Look for anyone on a roof, a scaffold or stuck in a wall.
  - **Should happen:** Nobody is.

### Talking to a city's people

Everybody in a rival city can be talked to, and those at work do something for you.

**Set it up:** You at the bell of a big city, in the morning. The city takes a while to build the first time.

- [ ] Use someone in the street with an empty hand. Press Ask the way.
  - **Should happen:** A talk like the governor's opens. The way to each trade is right.
- [ ] Find a soldier and press Recruits.
  - **Should happen:** The city's troops are shown, as at the governor.
- [ ] Use a stall-holder and press Open the market.
  - **Should happen:** The same goods and prices as at the market keeper.
- [ ] Go to the smith and press Use the forge.
  - **Should happen:** Weapons are made there as at a Nest.
- [ ] Take a candle to a shrine keeper and press Light a candle.
  - **Should happen:** One candle is gone and you heal. It works once a day.

### A city's tavern

Every town and city has a Playhouse with a tavern in it, to hire people and sell captives.

**Set it up:** You at the bell of a big city, with money in your town's fund. The city takes a while to build the first time.

- [ ] Ask anybody at work the way, and go to the tavern keeper.
  - **Should happen:** The Playhouse stands there. The keeper is behind the counter, also at night.
- [ ] Press What's new?
  - **Should happen:** You hear which city pays best for what this one makes.
- [ ] Hire the soldiers.
  - **Should happen:** They are in your party at once and your town's fund has paid.
- [ ] Press Meet, and look at who it is.
  - **Should happen:** Somebody with two skills, a price and a wage.

### A city's back street

Every town and city has a back street, where a gang's leader has jobs for you.

**Set it up:** You at the bell of a big city, with what a leader may ask for. The city takes a while to build the first time.

- [ ] Ask anybody at work the way, and go to the gang leader.
  - **Should happen:** A walled yard with a dark den behind it. The leader stands at the table, also at night.
- [ ] Do the job: hand over what they ask, or press Fight the thugs.
  - **Should happen:** Money for your town's fund. In a fight, thugs come into the yard and go for you.
- [ ] Talk to the leader again.
  - **Should happen:** They know your town now, and have nothing more for a few days.

### A city's jail

Every town and city has a jail, where its jailer buys your captives and sells your people back.

**Set it up:** You at the bell of a big city that holds 6 of your town's troops, with money in your town's fund. The city takes a while to build the first time.

- [ ] Ask anybody at work the way, and go to the jailer.
  - **Should happen:** A stone house with cells behind bars. The jailer stands by the door, also at night.
- [ ] Press Buy your people back.
  - **Should happen:** The money leaves your town's fund, and 6 troops are in your town's garrison.
- [ ] Look round the cells.
  - **Should happen:** Nothing floats or blocks the way.

### A lord's great hall

A big city's keep and every castle has a great hall, where its lord sits with family, guests and guards who can be talked to.

**Set it up:** You at the bell of a big city that likes your town. The city takes a while to build the first time.

- [ ] Ask anybody at work the way, then go up to the keep.
  - **Should happen:** The lord is in the list, unless they are out on the road. The keep has four towers, and two guards stand at the hall's open door.
- [ ] Go into the hall and look round.
  - **Should happen:** A long clear floor, tables under a gallery on both sides, and a high seat at the far end. Nothing floats or blocks the way.
- [ ] Talk to the lord, then press Where are the other lords?
  - **Should happen:** Each lord of the same ruler, and where they are. A city on its own has no such button.
- [ ] Talk to the family, a guest and a guard.
  - **Should happen:** Each answers, and says whether the lord is in.
- [ ] Go up a stair to the gallery.
  - **Should happen:** The stairs are behind the front wall. You can walk along both sides.

### Getting into a lord's hall

The guards of a great hall let in those they know, take a bribe from others, and keep enemies out.

**Set it up:** You before the great hall of a big city that thinks little of your town, with money in your purse. The city takes a while to build the first time.

- [ ] Walk in through the open door.
  - **Should happen:** You are back on the doorstep, and told to talk to a guard.
- [ ] Talk to a guard and pay.
  - **Should happen:** The money leaves your purse.
- [ ] Walk in again.
  - **Should happen:** Nobody stops you.

### Cities below

One city in the caves and one on the sea floor, for you to visit and trade with.

**Set it up:** You before a gatehouse, over a friendly city in the caves, with 4 crates of wheat and a trade route to it. It takes a while to build the first time.

- [ ] Turn round. In the yard, use the gatekeeper with the wheat, then with an empty hand.
  - **Should happen:** It takes the crate. Then it names a toll of one part in ten.
- [ ] Press Grow the gate twice, and look at the yard each time.
  - **Should happen:** First an awning, a bed and a fire, then a crane, a wall and two guards.
- [ ] Go through the gatehouse and down the stair. Look round.
  - **Should happen:** A great cavern with a walled city in it. Its people live in the caves, and nothing drips from the rock.
- [ ] Press Sea city. Swim down through its opening.
  - **Should happen:** A city of prismarine and coral. Its people swim, and you can breathe. Bubbles lift you back up.
- [ ] Open the Atlas, come closer to each of the two and point at the line under its name.
  - **Should happen:** It says that it is a free city, where it lies and how one gets in.

### City prices

A city makes and uses goods every day. What it is short of is dear, and every sale moves the price.

**Set it up:** You in a friendly city with a trade route to it, 4 crates of something it wants, three won weapons and money to spend.

- [ ] Use the market keeper, by the stall. Press Open the market, pick a crate and press + a few times. Then click wheat and beef.
  - **Should happen:** The price drops with each crate. If its people eat only one of wheat and beef, a line under the price says so.
- [ ] Click Weapons, then a weapon, and press Put it in the trade. Then press Trade.
  - **Should happen:** It is compared with what you fight with now. The city paid what it said, and the weapon is gone from Yours in the Shape view.
- [ ] Press Next dawn, then open the market again.
  - **Should happen:** The keeper's purse has filled by a quarter of what was missing. What you sold stays cheap, and may get cheaper still.
- [ ] Press Another market and use its keeper. Go back to the first and click a crate of the same good.
  - **Should happen:** It names the other city and what it paid. Before you went there it said that you had seen no other price.
- [ ] Use the governor, by the bell, then pick News.
  - **Should happen:** After the news comes one line about prices in the cities you have met.

### Roost and Burrow markets

Wing people and burrowers trade at home outside their city, where there is no toll.

**Set it up:** You in a friendly city with a trade route to it, 4 crates of something it wants, and money to spend.

- [ ] Press Roost, then look up.
  - **Should happen:** A tower with three perches and a striped roof. Its floor is 16 blocks up.
- [ ] Fly up from perch to perch, on wings or in creative mode. Use the keeper.
  - **Should happen:** It says that there is no toll up here. Note what a crate pays.
- [ ] Press City, then use the market keeper there.
  - **Should happen:** A crate pays about a tenth less, and a line says where the Roost market is.
- [ ] Press Burrow. Dig in between the two lanterns, and use the keeper.
  - **Should happen:** A lit room under a mound, and no toll. Claws that dig go through twice as fast.
- [ ] Walk 30 blocks away, wait 2 seconds and come back.
  - **Should happen:** The way in is stopped up with earth again.

### Rival civilizations

Rival cities stand in groups of two or three under one ruler.

**Set it up:** A civilization you have met and like, and you at the bell of its capital. You have a treaty with its ruler.

- [ ] Use the governor, by the bell.
  - **Should happen:** It is called Governor of the city: the ruler sits in the great hall. Bargain can ask it for a war.
- [ ] Press Its other city, then use the governor there.
  - **Should happen:** It is called Governor of its city. Bargain offers no war here: the ruler decides that, in the capital.
- [ ] Open the Atlas and come closer to both cities.
  - **Should happen:** Their land has the same colour, and the line under each name, pointed at, names the civilization and its capital.
- [ ] Place a War Banner near a gate of the other city, by day.
  - **Should happen:** It warns you that the city is under treaty. Placing it again breaks the treaty with the ruler.

### People who need help

A city's captain, priest and market keeper ask for help with what is really wrong there.

**Set it up:** The capital of the lords test. You stand outside it by day. The cities take a while to build the first time.

- [ ] Press Cause trouble, then use the Hall and press Its numbers in Towns.
  - **Should happen:** Security is 8 lower: its guards count for 4 less, and a line for too little food at its market takes 4.
- [ ] Go to the market keeper.
  - **Should happen:** They say the shelves are empty and ask for 32 Wheat. Below it says what it costs the city.
- [ ] Give yourself 32 Wheat and press Hand over.
  - **Should happen:** The town's fund is paid, a line in chat says they are grateful, and the wheat is on the market's shelves.
- [ ] Find the captain, press Send a hero and pick one.
  - **Should happen:** Each hero shows the days they need and how sure they are. The one you send is gone and their page says they help the city.
- [ ] Talk to people in the street.
  - **Should happen:** One of them says who filled the market.

### The war map

The Hall's map of who holds what, where fights are due and what your town plans.

**Set it up:** A town that has met two cities of one civilization. The war map opens.

- [ ] Look at the names on the map.
  - **Should happen:** Whose side a city is on stands under its name. Each side's borders have their own colour.
- [ ] Click a city of a civilization and point at the line at the bottom left.
  - **Should happen:** It says who rules the civilization and how it stands to you.
- [ ] Press Pin a plan, click the map, write a short plan and press Pin it.
  - **Should happen:** It is pinned there with your name, and members who are on hear of it.
- [ ] Click the plan's banner and press Take it down.
  - **Should happen:** It is gone from the map.
- [ ] Close it, use the Hall, press Your town, then War map.
  - **Should happen:** The same map.

### Lords raid tribes

In a war a lord raids the tribes of the enemy's cities, and another comes to help if one is near.

**Set it up:** The same land as in Civilizations at war: you stand outside the capital by day. The cities take a while to build the first time.

- [ ] Press Raid a tribe.
  - **Should happen:** A tribe settles 40 blocks ahead, and chat names the enemy lord who comes for it.
- [ ] Use the lord's bearer as they come.
  - **Should happen:** They say that they are going to raid that tribe.
- [ ] Watch the camp once they stand in it.
  - **Should happen:** Some of its people are gone, and the lord stays.
- [ ] Wait for 6 minutes.
  - **Should happen:** A pop-up says who raided the tribe. The camp smokes, and the lord leaves.

### Tribes' carts on the road

A tribe's goods go to its city by cart, and whoever takes the cart has them.

**Set it up:** A town that has met two cities. You stand outside one by day. The city takes a while to build the first time.

- [ ] Press Tribe's cart here and look at the names over its crew.
  - **Should happen:** They say which tribe's cart it is and which city it goes to.
- [ ] Walk beside it for a while.
  - **Should happen:** It drives to its city, and is gone at the gate.
- [ ] Press Tribe's cart here again, and hit the cart until it breaks.
  - **Should happen:** 2 crates lie on the road. A pop-up says its city thinks 10 less of your town.
- [ ] Come closer to the city on the Atlas and point at the line under its name.
  - **Should happen:** Its tribes bring less than before.

### Laying siege

Take a city by force: camp, assault, Hall, governor.

**Set it up:** Your War Banner outside a walled city by day, with full stores and three companions. The city takes a while to build the first time.

- [ ] Use the War Banner. Click Build on a plot, choose Siege tower and press Build.
  - **Should happen:** You see your camp before the real gate. It is built up on the plot you clicked, or press Camp ready.
- [ ] Sound the assault at the banner.
  - **Should happen:** The bell rings, the gates close and a bar says how many of each side still fight.
- [ ] Watch your troops. If your body climbs, walk into the outer face of the wall too.
  - **Should happen:** Those that climb go up the wall, and a guard at the top throws them down. Those that ram charge the gate.
- [ ] Fight your way in and beat the defenders.
  - **Should happen:** Some of both sides lose heart and run. If enough of theirs ran, a last fight at the Hall follows, with the governor.
- [ ] Win, then go through Mercy, Pillage and Devastate.
  - **Should happen:** The governor stands before you, and crates show what each would take.

### Leading an assault

Order your troops in a siege and see them work the engines.

**Set it up:** Your War Banner outside a walled city by day, with 12 troops that climb, 12 that ram and a siege tower. The city takes a while to build the first time.

- [ ] Press Camp ready, then sound the assault at the War Banner.
  - **Should happen:** Your troops stand in ranks before the wall and the guards on it. Nobody shoots for up to a minute.
- [ ] Hold the orders key (H) and press B.
  - **Should happen:** The horn sounds and the assault begins. Some charge the gate, some climb the wall, and four push the tower there.
- [ ] Hold the orders key and left click the ground, then R, E and Q.
  - **Should happen:** They go there and stay, charge the city, and come to you.
- [ ] Hold the orders key, press 1, and left click the gate or a place where they climb.
  - **Should happen:** Only that kind of troop goes in there. G lets them think for themselves again.
- [ ] Use the tower while a troop drives it, then get off.
  - **Should happen:** They make room and you drive. When you leave, one of them takes over.

### A lord's castle

A walled place with a garrison, a lord and tribes, and no townspeople.

**Set it up:** You stand before the gate of a castle by day, with a War Banner and three companions. It takes a while to build the first time.

- [ ] Look at it, then open the Atlas.
  - **Should happen:** Guards watch from its walls. The Atlas marks it and says whose it is.
- [ ] Plant the War Banner where you stand, then press Camp ready and sound the assault.
  - **Should happen:** The guards man the wall before you first. Two gates are shut, one behind the other.
- [ ] Climb a plain stretch of wall with a body that can, or break the gate.
  - **Should happen:** From the wall you can walk down into the yard, past the second gate.
- [ ] Get in and beat the garrison.
  - **Should happen:** If enough of it ran, you go after them to the keep, where the castellan fights with them.
- [ ] Beat them all.
  - **Should happen:** The castle is your town's. It doesn't count as one of your cities.

### Town raids

A rival city raids your town by night.

**Set it up:** A town with a Barracks and a Watchtower. Night falls and a raid starts.

- [ ] Stay near your Hall.
  - **Should happen:** Raiders come from outside the wall, and a bar shows how the raid goes.
- [ ] Hold the Bone Whistle, hold the order wheel's key and pick the guards.
  - **Should happen:** The guards follow the order you give them.
- [ ] Beat the raiders, or press Next dawn.
  - **Should happen:** A message says how it ended. Citizens thank whoever stood near the Hall.
