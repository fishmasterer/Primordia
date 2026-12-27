# Test checklist

What to try in each release, and what should happen. The same steps are in the game: press U, then **Try it**. Pick a
system, press **Set it up**, and its steps stay on screen while you play. Needs a world with cheats on.

If something else happens, press U, then Show, then Bug report, and say which step it was.

Written by `./gradlew testChecklist` from `core/debug/TestGuides`: change it there.

## 0.42.0

### Every time

- [ ] Open a world from the last release.
  - **Should happen:** It loads, and your body, tribe, town and ship are as you left them.
- [ ] Start a new world and hatch.
  - **Should happen:** The first minutes play without a stutter or an error.
- [ ] Save, quit and load again after trying the new systems.
  - **Should happen:** Nothing is lost.

### Captives

Foes you beat are taken alive: keep them, take them in, or sell them.

**Set it up:** A town with a level 2 Barracks. Your party stands at the Hall with 6 captives it has just taken, and the Jail holds 4 more.

- [ ] Press the Party key (O) and choose Captives.
  - **Should happen:** The Jail is on the left with 4 of 16, and those with you on the right with 6 of 8. Bars and a grey back mark them.
- [ ] Move some across with the arrows, then press Done.
  - **Should happen:** They change places. No more fit with you than one for every 2 troops.
- [ ] Press Next dawn a few times and look again.
  - **Should happen:** Some rows say how many will serve. Click the gold + and press Done, and they are troops.
- [ ] Press To the city, use its chief and choose Recruits and captives, then Sell captives.
  - **Should happen:** Each row has a price. What you sell goes over to the city, and the fund grows by it.
- [ ] Choose Captives again away from your Hall.
  - **Should happen:** The left side says that there is no Jail here, and that any city buys them.

### After the battle

A won fight shows what it cost, and brings captives, money and food.

**Set it up:** Your party of 16 stands out in the open near your town, and a small army of a rival city is 30 blocks away.

- [ ] Walk up to the army's banner bearer and choose Fight.
  - **Should happen:** They fight on the spot, or on a battlefield if both sides are big enough.
- [ ] Win. On a battlefield, leave it afterwards.
  - **Should happen:** Back in the world a screen opens: your stacks on the left, what you won on the right.
- [ ] Point at the rows and the numbers.
  - **Should happen:** Each says what it means: who died, who is hurt, who can be upgraded, and where the money went.
- [ ] Press Party there, then choose Captives.
  - **Should happen:** The same captives are with your party.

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
  - **Should happen:** It turns back, and a message says it waits for you ashore. Whistle it round to follow and it comes in after you.
- [ ] Press Born to the sea, take off the gills if you have them, and stand on dry land.
  - **Should happen:** A row of drops over your hunger bar dries up in 30 seconds, then it hurts. Feet in water fill it in 3 seconds.
- [ ] Press Born to land and shut yourself in without a light.
  - **Should happen:** The screen closes in dark, and names are hidden past 6 blocks. A torch lifts it.

### Shaping weapons

Weapons for your arms, made of four pieces in the editor.

**Set it up:** A tribe, a body with arms, materials for two weapons, and two won ones. You stand at a Nest.

- [ ] Open the editor at the Nest and press Shape weapon. Pick a blade, a knuckle, a bone and a spur.
  - **Should happen:** The weapon changes as you pick, and each number says what it was.
- [ ] Press Try it, and put diamond on the post.
  - **Should happen:** Your creature hits the post. Pierce loses less to armour than Cut.
- [ ] Press Make, then Make it, then Wear it.
  - **Should happen:** It says how well it came out. Your arms have the weapon in the world too, and your plain blows hit harder with an empty hand.
- [ ] Press a dark piece of tier II. Then open Yours and take a weapon apart.
  - **Should happen:** The piece says how much of it you know. The weapon is gone, some materials come back, and its pieces fill in.
- [ ] Beat a raid on your tribe, or a rival chief for the first time.
  - **Should happen:** A message says you won a weapon. It is under Yours.

### A championship

Fight three bouts at your Totem for a weapon that is on show.

**Set it up:** A tribe with a championship open, a body with arms, and a weapon to wear. You stand at your Totem.

- [ ] Use the Totem and press Championship.
  - **Should happen:** You see the prize, what it teaches, all eight fighters, and whom you meet first.
- [ ] Press Enter and win the first bout.
  - **Should happen:** The rival yields and isn't killed. Your health is full again for the next bout.
- [ ] Win the last bout.
  - **Should happen:** The prize you saw is under Yours in the Shape view.
- [ ] Use From scratch, open one again and walk out of the ring of fire.
  - **Should happen:** You have lost, and a message says who won and when the next is.

### Your troops and party

Troops at home and on the road are stacks on one screen, as in Bannerlord.

**Set it up:** A town with a Barracks and a dozen troops, some of them ready for an upgrade. You stand at its Hall.

- [ ] Press the Party key (O).
  - **Should happen:** The garrison is on the left and your party on the right. You and your companions are navy cards, troops are cream rows.
- [ ] Click the arrow on a row, then try it with Shift and Ctrl held.
  - **Should happen:** One, five or all of them move across, and the numbers at the bottom change.
- [ ] Click a gold arrow, then press Done.
  - **Should happen:** One of them becomes the better troop, and the fund pays for it. A banner bearer and some of the troops walk behind you.
- [ ] Walk 100 blocks away and use one of those troops.
  - **Should happen:** The Party screen opens with orders on the left: follow, camp or go home.
- [ ] Press Next dawn.
  - **Should happen:** The party has eaten, and wages have left the town's fund.

### Recruiting

Cities, villages and tribes offer their own troops, as Bannerlord's notables do.

**Set it up:** A friendly city with every recruit's place open, and money in your town's fund. You stand before its Hall.

- [ ] Use the city's chief and choose Recruits.
  - **Should happen:** Four people of the city are on the left, each with three places. Your party is on the right.
- [ ] Click some recruits, then point at the numbers below.
  - **Should happen:** They show green in your party. The fund and the wages show what will change.
- [ ] Press Recruit.
  - **Should happen:** The fund pays, their places are empty, and a banner bearer with your troops walks behind you.
- [ ] Press Troops, click one of the tree and press an arrow by the title.
  - **Should happen:** The card shows that troop's numbers, whom it is strong and weak against, and other lands' troops.
- [ ] Press Back and Cancel, press Next dawn and ask the chief again.
  - **Should happen:** Each of the four has found one new recruit.

## 0.39.0

### Every time

- [ ] Open a world from the last release.
  - **Should happen:** It loads, and your body, tribe, town and ship are as you left them.
- [ ] Start a new world and hatch.
  - **Should happen:** The first minutes play without a stutter or an error.
- [ ] Save, quit and load again after trying the new systems.
  - **Should happen:** Nothing is lost.

### Founding a town

The ground is checked before a Town Hall goes down.

**Set it up:** A tribe that is ready to found a town, and a Town Hall to place. Only without a town: else use From scratch.

- [ ] Place the Town Hall right beside your Totem, on flat ground, and use it.
  - **Should happen:** You can name your town and found it. No warning.
- [ ] Or try it with a hill or water close by.
  - **Should happen:** It warns you how many plots are level and dry. Placing it again builds there anyway.
- [ ] Wait a few minutes near the Hall.
  - **Should happen:** Citizens raise the big Hall north of the square. If something is in the way, a message says what and where.

### Town planner

A map of your town for placing, moving and changing buildings.

**Set it up:** A town with full stores. You stand at its Hall.

- [ ] Use the Hall, then open Plan.
  - **Should happen:** A map with north at the top: streets, square, wall, Hall and every building.
- [ ] Pick a House, then point at free plots.
  - **Should happen:** Plots turn green where it is worth more and red where less, with a line to each neighbour that matters.
- [ ] Click a green plot.
  - **Should happen:** The House is ordered. It stands pale on the map until the builders finish.
- [ ] Click a finished building.
  - **Should happen:** You can Raise, Move, Turn or Take down. Take down asks once.

### Town drafts

Pencil in the town to come, and the builders work through it.

**Set it up:** The same town as the Town planner.

- [ ] Use the Hall, open Plan, then Draft. Pencil in three buildings.
  - **Should happen:** Each shows a number, its place in the order. Your stores don't change.
- [ ] Move one up with the arrow.
  - **Should happen:** The numbers change places.
- [ ] Press Start building.
  - **Should happen:** They start one by one, at least 5 seconds apart. Each is paid for when it starts.
- [ ] Pencil in more than you can pay for.
  - **Should happen:** It waits, and the page says what for.

### Wards

Say what each block of four plots is for, and let citizens fill it.

**Set it up:** The same town as the Town planner. It has empty wards round the middle.

- [ ] Use the Hall, open Plan, then Wards. Pick Homes and Citizens fill it, then click an empty ward.
  - **Should happen:** The ward takes the colour of Homes, and says what they raise next.
- [ ] Wait a few seconds.
  - **Should happen:** Citizens start a House there by themselves, two plans at once at most.
- [ ] Raise the reserve above what your town has.
  - **Should happen:** They stop starting buildings, and the page says they are saving up.
- [ ] Take down something they built there.
  - **Should happen:** The ward is left to you: they don't put it back.

### Great City

A fourth size, for your own town only.

**Set it up:** A town with all a Great City needs: level 5, 80 citizens, 4 districts and 2 Temples. It takes up to a minute to set up.

- [ ] Wait 5 seconds.
  - **Should happen:** A message says your town is a Great City and how much land it took.
- [ ] Walk out to the old wall.
  - **Should happen:** A bigger wall goes up further out, then the old one comes down. New streets are laid between them.
- [ ] Use the Hall, then open Plan.
  - **Should happen:** The map has 32 wards, with a new ring of them outside.
- [ ] Watch the game's speed with everybody out by day.
  - **Should happen:** No stutter as you walk about.

### Newcomers

People come to live in your empty Houses by themselves, more to a happy town.

**Set it up:** Your town with empty Houses, food and a Garden, and you at its Hall by day.

- [ ] Press Newcomers arrive.
  - **Should happen:** They walk in by the south avenue, and a message says how many came to live in your town.
- [ ] Go to your Hall and open People.
  - **Should happen:** The top right says how many come at the next dawn. A House by the Garden says Comfortable.
- [ ] Click a House in the list, then press House.
  - **Should happen:** Its page shows its level, what makes it comfortable, and everybody who lives there.
- [ ] Press Move and pick another House.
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

Citizens work in crews, with a share of the hands, a leader, a goal and a speciality.

**Set it up:** A town of 24 with three friends who can lead, early in the morning. Its builders are one goal short of a speciality.

- [ ] Use the Hall, then open Jobs. Give one crew more blocks.
  - **Should happen:** With Auto on, its head count goes up and others go down.
- [ ] Pick Builders, then Choose a leader.
  - **Should happen:** Your friends who can build are listed. The crew works better with one.
- [ ] Under Goal, make it today's goal. Then press Finish buildings.
  - **Should happen:** Goal met: 1 Cheer, and the crew can pick a speciality.
- [ ] Hold the Bone Whistle, hold the order wheel's key and pick a crew on the inner ring.
  - **Should happen:** The outer ring has that crew's orders, and only that crew follows them.

### City sheet

Every city runs on the same four numbers: Food, Order, Garrison and Militia.

**Set it up:** A town that knows one city well and has only seen another from outside. The Atlas opens.

- [ ] Click the friendly city on the map.
  - **Should happen:** Its card has true numbers for Food, Order, Garrison and Militia.
- [ ] Click the other city that you have met.
  - **Should happen:** Its card only says how it looks from outside, such as well fed, with a strong garrison.
- [ ] Point at your own Hall on the map.
  - **Should happen:** The same numbers for your town. Militia is left out for now.

### City crowds

Rival cities show up to 80 people living their day.

**Set it up:** You at the bell of a big city, in the morning. The city takes a while to build the first time.

- [ ] Walk the streets for a minute.
  - **Should happen:** People all over the city: working, shopping, strolling and talking. About one in six is on the square.
- [ ] Use three different citizens with an empty hand.
  - **Should happen:** Each says something true about the city. After the third you know its numbers on the Atlas.
- [ ] Press Nightfall and wait.
  - **Should happen:** They go home through their doors. Only the watch stays out, with spears.
- [ ] Watch the game's speed on the square.
  - **Should happen:** No stutter with everybody out.
- [ ] Look for anyone on a roof, a scaffold or stuck in a wall.
  - **Should happen:** Nobody is.

### City prices

A city makes and uses goods every day. What it is short of is dear, and every sale moves the price.

**Set it up:** You in a friendly city with a trade route to it, 4 crates of something it wants and money to spend.

- [ ] Use the market keeper, by the stall, with an empty hand. Press Open the market, then the arrow on your goods a few times.
  - **Should happen:** The price drops with each crate, and under the lists it shows the price now and after.
- [ ] Press Trade, then look at what the city asks for one of its own goods and what it pays.
  - **Should happen:** Your purse went up by what it said and the keeper has less to spend. It always asks more than it pays.
- [ ] Press Next dawn, then open the market again.
  - **Should happen:** The keeper's purse is full again, and the price of what you sold has begun to climb back.
- [ ] Press Another market and use its keeper. Go back to the first and look at Where to sell it.
  - **Should happen:** It names the other city and what it paid. Before you went there it said that you had seen no other price.
- [ ] Use the chief, by the bell, then pick News.
  - **Should happen:** After the news comes one line about prices in the cities you have met.

### Rival civilizations

Rival cities stand in groups of two or three under one ruler.

**Set it up:** A civilization you have met and like, and you at the bell of its capital. You have a treaty with its ruler.

- [ ] Use the chief, by the bell.
  - **Should happen:** It is called Ruler of the civilization, and Stand together can be asked here.
- [ ] Press Its other city, then use the chief there.
  - **Should happen:** It is called Chief of its city. Point at Stand together: the ruler decides that, in the capital.
- [ ] Open the Atlas and click both cities.
  - **Should happen:** Their land has the same colour, and each card names the civilization and its capital.
- [ ] Place a War Banner near a gate of the other city, by day.
  - **Should happen:** It warns you that the city is under treaty. Placing it again breaks the treaty with the ruler.

### The war map

The Hall's map of who holds what, where fights are due and what your town plans.

**Set it up:** A town that has met two cities of one civilization. The war map opens.

- [ ] Look at the map and the list beside it.
  - **Should happen:** Each side's borders have its own colour. The list says how each civilization stands to you.
- [ ] Click a row of the list.
  - **Should happen:** The map moves to that place.
- [ ] Press !, click the map and write a short plan.
  - **Should happen:** It is pinned there with your name, and members who are on hear of it.
- [ ] Take the plan down with its cross.
  - **Should happen:** It is gone from the map and the list.
- [ ] Close it, use the Hall, then open Realm and War map.
  - **Should happen:** The same map.

### Laying siege

Take a city by force: camp, assault, square, chief.

**Set it up:** Your War Banner outside a walled city by day, with full stores and three companions. The city takes a while to build the first time.

- [ ] Use the War Banner and order Ladders.
  - **Should happen:** A frame grows on a plot of the camp. It takes a minute, or press Camp ready.
- [ ] Sound the assault at the banner.
  - **Should happen:** The bell rings, the gates close and a 15 minute clock starts.
- [ ] Use a ladder on the outer face of the wall, away from gates and towers.
  - **Should happen:** It goes up to the top. A guard nearby comes to push it off.
- [ ] Fight your way to the square.
  - **Should happen:** Three waves come, and the bar at the top fills as you beat them.
- [ ] Beat the chief, then hold the bell rope for 5 seconds.
  - **Should happen:** The city joins your town as Occupied.

### Town raids

A rival city raids your town by night.

**Set it up:** A town with a Barracks and a Watchtower. Night falls and a raid starts.

- [ ] Stay near your Hall.
  - **Should happen:** Raiders come from outside the wall, and a bar shows how the raid goes.
- [ ] Hold the Bone Whistle, hold the order wheel's key and pick the guards.
  - **Should happen:** The guards follow the order you give them.
- [ ] Beat the raiders, or press Next dawn.
  - **Should happen:** A message says how it ended. A beaten raid cheers your town up.
