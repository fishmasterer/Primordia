package dev.primordia.core.debug;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * What a tester can test from the Test menu: a one-tap setup, what to try and what should happen. One
 * list for three readers: the menu, the guide on screen while playing, and the checklist of each release
 * ({@code docs/test-checklist.md}, written by {@code ./gradlew testChecklist}), so they can't disagree. The titles are the
 * Journal's own names. A new system is one entry here and one setup in {@code civ.CivTests},
 * {@code debug.EarlyTests} or {@code voyage.SpaceTests}. {@link EarlyGuides} has the stages before the town and {@link LateGuides}
 * battles and space; the rest is here.
 */
public final class TestGuides {
    private TestGuides() {}

    /** One thing to do, and what the game should do then. */
    public record Step(String action, String expect) {}

    /** A shortcut beside the steps: its label, its command after {@code /primordia}, and what it does. */
    public record Shortcut(String label, String command, String tip) {}

    /**
     * @param id        what {@code /primordia test try} calls it
     * @param group     the heading it stands under in the menu
     * @param since     the release it first came with, so each release's checklist has its own
     * @param what      the system in a sentence
     * @param setup     what the setup gives you
     * @param shortcuts at most 6
     */
    public record Guide(String id, String title, String group, String since, String what, String setup, List<Step> steps, List<Shortcut> shortcuts) {
        public Guide {
            steps = List.copyOf(steps);
            shortcuts = List.copyOf(shortcuts);
        }
    }

    /** The headings of the menu's list. Entries that share one stand together, whatever their constant is called. */
    static final String TRIBE = "Tribe", TOWN = "Town", PEOPLE = "Town", CITIES = "Other cities", WAR = "War", BODY = "Your creature";
    /** The release being worked on. */
    private static final String NEXT = "0.39.0", ARMIES = "0.41.0", SPOILS = "0.42.0", MADE = "0.43.0", ROBBED = "0.44.0";

    /** The release after it. */
    private static final String ELEMENTS = "0.41.0";

    static Step step(String action, String expect) { return new Step(action, expect); }

    static final Shortcut HALL = new Shortcut("To my Hall", "test go hall", "Takes you to your Town Hall"),
            DAWN = new Shortcut("Next dawn", "test dawn", "Moves on to tomorrow morning"),
            NIGHT = new Shortcut("Night", "test night", "Moves on to tonight"),
            FINISH = new Shortcut("Finish builds", "finish", "Everything being built within 64 blocks"),
            CITY = new Shortcut("To the city", "test go city", "Takes you to the city this uses"),
            GOD = new Shortcut("God mode", "test god", "Nothing hurts you. Again to stop"),
            STOCK = new Shortcut("Fill the stores", "test town stock", "Food, materials and money for your town"),
            HEAL = new Shortcut("Heal all", "test heal", "You and your companions"),
            CLEAR = new Shortcut("Clean up", "test clear", "Removes what this menu brought in and calls off every raid");

    private static final List<Guide> TOWNS = List.of(
            new Guide("elements", "Sea, land and deep", BODY, ELEMENTS, "Water, dry land, the dark and the sun are hard on a body that isn't made for them. Parts make it at home.",
                    "A level 3 Nest with creatures, the parts for sea, land and caves, and 1,000 DNA. Stand near deep water for the first steps.",
                    List.of(step("Dive in Survival with no fins or gills, and wait.", "Your bubbles last 30 seconds, then you begin to drown."),
                            step("Use the Nest, add Gill slits and save. Read the line under the body's numbers, then dive again.", "It says At home in: Land, Sea (small window: point at the last number). You stay under for good, and walk on land as before."),
                            step("Call a companion out of the Nest, swim out over deep water with it and stay there for a minute.", "It turns back, and a message says it waits for you ashore. Whistle it round to follow and it comes in after you."),
                            step("Press Born to the sea, take off the gills if you have them, and stand on dry land.", "A row of drops over your hunger bar dries up in 30 seconds, then it hurts. Feet in water fill it in 3 seconds."),
                            step("Press Born to land and shut yourself in without a light.", "The screen closes in dark, and names are hidden past 6 blocks. A torch lifts it.")),
                    List.of(new Shortcut("Born to the sea", "test born water", "Your species has gills and no lungs"), new Shortcut("Born to land", "test born land", "Your species has lungs and no gills"),
                            new Shortcut("Born to caves", "test born underground", "Your species sees in the dark and is dazzled by day"), new Shortcut("Fill the clocks", "test clocks full", "All your breath and wet, and your pack's"),
                            new Shortcut("Empty the clocks", "test clocks empty", "No breath or wet left, for your pack too"), NIGHT)),
            new Guide("claws", "Shaping weapons", TRIBE, MADE, "Weapons for your arms, made of four pieces and put on in the creature editor.",
                    "A tribe, a body with arms, materials for two weapons, and two won ones. You stand at a Nest.",
                    List.of(step("Open the editor at the Nest and press Shape weapon. Pick a blade, a knuckle, a bone and a spur, then press Try it.", "The weapon changes as you pick, and each number says what it was. Your creature hits a post with it."),
                            step("Press Make, then Make it, then Put it on. Press Save.", "The editor has the weapon on your arms, with Made parts open. After Save your arms have it in the world too, and hit harder."),
                            step("Open the editor and Made parts. Click another weapon, press Undo, then Take off on its card, then Leave and Discard.", "Each click shows on your body and in the numbers at once. After Discard you still wear the first weapon."),
                            step("Press Shape weapon and a dark piece of tier II. Then open Yours and take a weapon apart.", "The piece says how much of it you know. The weapon is gone, some materials come back, and its pieces fill in."),
                            step("Beat a raid on your tribe, or a rival chief for the first time.", "A message says you won a weapon. It is under Yours.")),
                    List.of(new Shortcut("Raid my tribe", "test raid tribe", "Rivals attack your village"), GOD, NIGHT)),
            new Guide("body_blow", "Your body's blow", TRIBE, NEXT, "Your body does the hitting, whatever you hold, and enchanted books go on made weapons.",
                    "A tribe, a body with arms, two won pairs of claws, an anvil, two enchanted books, 30 experience levels, an iron sword and a diamond sword. You have a Nest, if none is near.",
                    List.of(step("Point at the diamond sword in your inventory.", "It says your body does the hitting, and that it adds 0.5."),
                            step("Strike an animal with an empty hand, then another with the diamond sword.", "Both take as many blows, or one fewer with the sword."),
                            step("Use the Nest, put claws on under Made parts and save. Then sneak and use the Sharpness book on an anvil.", "A line says the book is on your weapon, and 15 levels are gone. The card under Made parts names it."),
                            step("Do the same with the Smite book.", "It says the weapon has a book that adds damage already. The book and your levels stay."),
                            step("Open the Journal's Guide at Your blow and your weapons.", "It tells all of this.")),
                    List.of(GOD, NIGHT)),
            new Guide("tails", "Tail weapons", TRIBE, SPOILS, "A crafted weapon for your tail, used with the Heavy move.",
                    "A tribe, a body with arms and a tail club, a won tail, two won pairs of claws, and materials. You have a Nest, if none is near.",
                    List.of(step("Open the editor at a Nest, press Shape weapon and choose Tail. Pick a tip, a collar, a tail and a root.", "The tail changes as you pick, and so do its damage, reach, arc and recharge."),
                            step("Press Try it.", "Your creature slams the post behind it."),
                            step("Press Done and open Made parts. Click the won tail, then a pair of claws, and press Save.", "Both stay on. Your creature has the new tail in the world too."),
                            step("Stand with your back to an animal and press the Heavy move key.", "The tail hits it. The key is ready again after the time the tail's recharge says.")),
                    List.of(GOD, NIGHT)),
            new Guide("jaws", "Jaw weapons", TRIBE, SPOILS, "Crafted jaws for your plain blow, which hold on to what they bite.",
                    "A tribe, a body with arms and a mouth, a won pair of jaws, two won pairs of claws, and materials. You have a Nest, if none is near.",
                    List.of(step("Open the editor at a Nest, press Shape weapon and choose Jaws. Pick teeth, a brow, a jaw bone and a hinge.", "The jaws change as you pick. They bite harder than claws, and less often."),
                            step("Press Try it.", "Your creature bites the post."),
                            step("Press Done and open Made parts. Click a pair of claws, then the won jaws, and press Save.", "The claws come off, because both are for your plain blow. Your creature has the new jaws in the world too."),
                            step("Wait until your blow is ready, then bite a moving animal.", "It stands still for half a second. The next hold on the same one comes 10 seconds later.")),
                    List.of(GOD, NIGHT)),
            new Guide("shooters", "Shooters", TRIBE, SPOILS, "A crafted weapon for a part that shoots, in three kinds.",
                    "A tribe, a body with arms and a part that shoots, a won shooter, two won pairs of claws, and materials. You have a Nest, if none is near.",
                    List.of(step("Open the editor at a Nest, press Shape weapon and choose Shooter. Pick a dart, a muzzle, a barrel and a sac.", "The shooter changes as you pick, and so do its damage, reach, shots and how far off it goes."),
                            step("Press Try it.", "Your creature shoots the post, stops while it is too hot, and goes on."),
                            step("Make a cut, a pierce and a blunt shooter. Put each on in turn, save and shoot.", "Cut scatters splinters. Pierce is one dart that flies far. Blunt lobs a lump that also hurts whatever stands near."),
                            step("Keep shooting.", "It overheats after as many shots as the Shape view said.")),
                    List.of(GOD, NIGHT)),
            new Guide("founding", "Founding a town", TOWN, NEXT, "The ground is checked before a Town Hall goes down.",
                    "A tribe that is ready to found a town, and a Town Hall to place. Only without a town: else use Start as a new player.",
                    List.of(step("Place the Town Hall right beside your Totem, on flat ground, and use it.", "You can name your town and found it. No warning."),
                            step("Or try it with a hill or water close by.", "It warns you how many plots are level and dry. Placing it again builds there anyway."),
                            step("Wait a few minutes near the Hall.", "Citizens raise the big Hall north of the square. If something is in the way, a message says what and where.")),
                    List.of(DAWN, NIGHT)),
            new Guide("diamond", "Diamond weapons", TOWN, "0.42.0", "A town lets you learn and make tier III weapons.",
                    "A town, a body with arms, three won weapons, the best of them of diamond, and materials. You have a Nest, if none is near.",
                    List.of(step("Open the editor at a Nest and press Shape weapon. Open Yours and take the diamond weapon apart.", "A dark piece of tier III fills in part of the way, and a diamond comes back."),
                            step("Press a dark piece of tier III, then one of tier IV.", "The first says how much of it you know. The second says your town must win a rival city first."),
                            step("Use From scratch, put the diamond weapon on under Made parts, save, and strike an animal.", "It strikes harder than bare hands, and from a little further.")),
                    List.of(HALL, GOD)),
            new Guide("planner", "Town planner", TOWN, NEXT, "Your town from above, for placing, moving and changing buildings.",
                    "A town with full stores and a finished Town Hall. You stand on its square.",
                    List.of(step("Use the little bell house, then open Plan.", "The Town Hall is whole, north of it. The view rises over your town. Drag moves it, right-drag turns it, scrolling comes closer."),
                            step("Pick a House, then point at free plots.", "Plots turn green where it is worth more and red where less. A see-through House shows on the plot."),
                            step("Click a green plot.", "The House is ordered, and the builders start on it."),
                            step("Click a finished building.", "A small menu beside it: Raise, Move, Turn or Take down. Take down asks once. Escape closes it.")),
                    List.of(HALL, STOCK, FINISH)),
            new Guide("town_sheet", "Town sheet", TOWN, ARMIES, "Five numbers for your town, why each moves, and work for idle builders.",
                    "A town with full stores and nothing left to build. It holds one city and has seen another. Start as a new player.",
                    List.of(step("Use the Hall and click each of the five numbers.", "Each hangs over its place in town. The lines at the bottom say why it moves, and add up to the change under the number."),
                            step("Press Nothing to build at the top right, then Coin and Fields.", "The change under Food goes down with Coin and up again with Fields. The money a day at the top right does the opposite."),
                            step("Note Security, close the sheet, press Next dawn and use the Hall again.", "Security moved a fifth of the way to where it was heading."),
                            step("Press > by the town's name.", "The city you hold, with the same five numbers, its governor and what it works for."),
                            step("Go back, press Your town, then Towns. Click who stands for the city you don't hold and press Its numbers.", "Words such as Looks well fed, and no numbers.")),
                    List.of(HALL, DAWN, STOCK)),
            new Guide("drafts", "Town drafts", TOWN, NEXT, "Pencil in the town to come, and the builders work through it.",
                    "The same town as the Town planner.",
                    List.of(step("Use the Hall, open Plan, then press the pencil. Pencil in three buildings.", "Each shows a number, its place in the order. Your stores don't change."),
                            step("Click one of them, then Build sooner.", "The numbers change places."),
                            step("Press Start building.", "They start one by one, at least 5 seconds apart. Each is paid for when it starts."),
                            step("Pencil in more than you can pay for.", "It waits, and says what for at the top left.")),
                    List.of(HALL, STOCK, FINISH)),
            new Guide("wards", "Wards", TOWN, NEXT, "Say what each block of four plots is for, and let citizens fill it.",
                    "The same town as the Town planner. It has empty wards round the middle.",
                    List.of(step("Use the Hall, open Plan, then press the four squares. Pick Homes and Citizens fill it, then click an empty ward.", "The ward takes the colour of Homes. Point at it and it says what they raise next."),
                            step("Wait a few seconds.", "Citizens start a House there by themselves, two plans at once at most."),
                            step("Raise the reserve above what your town has.", "They stop starting buildings, and the ward says they are saving up."),
                            step("Take down something they built there.", "The ward is left to you: they don't put it back.")),
                    List.of(HALL, STOCK, FINISH)),
            new Guide("town_ground", "Level town", TOWN, NEXT, "Citizens fill the holes and cut the bumps of a town, from its square out.",
                    "A small town from before this, with bumps and holes round its square. Best as a new player, on hills.",
                    List.of(step("Use the Hall. Pick May the citizens level the town, then Level it.", "A message says they start. Not now leaves the town as it is, and you can still ask later."),
                            step("Put a few blocks of your own on a bump, then watch the square.", "Citizens walk to the bumps and holes, dig and fill. The ground under your blocks stays."),
                            step("Wait, or walk round.", "The square comes first. A step in the ground gets a low stone wall, and streets climb it."),
                            step("Look at the camp's huts and the Totem.", "The huts are raised again in one ward, one at a time, for free. The Totem gets a stone step.")),
                    List.of(HALL, STOCK, FINISH)),
            new Guide("great_city", "Great City", TOWN, NEXT, "A fourth size, for your own town only.",
                    "A town with all a Great City needs: level 5, 80 citizens, 4 districts and 2 Temples. It takes up to a minute to set up.",
                    List.of(step("Wait 5 seconds.", "A message says your town is a Great City and how much land it took."),
                            step("Walk out to the old wall.", "A bigger wall goes up further out, then the old one comes down. New streets are laid between them."),
                            step("Use the Hall, then open Plan.", "The town has 32 wards, with a new ring of them outside."),
                            step("Watch the game's speed with everybody out by day.", "No stutter as you walk about.")),
                    List.of(HALL, STOCK, FINISH, DAWN)),
            new Guide("townsfolk", "Newcomers", PEOPLE, NEXT, "People come to live in your empty Houses by themselves, more to a happy town.",
                    "Your town with empty Houses, food and a Garden, and you at its Hall by day.",
                    List.of(step("Press Newcomers arrive.", "They walk in by the south avenue, and a message says how many came to live in your town."),
                            step("Go to your Hall and open People.", "Your friends stand in the street before one of your Houses. The lines at the top say how many come at the next dawn."),
                            step("Press Houses, then the arrows.", "The view goes to each House. Its people stand before it, and the top lines say its level and comfort."),
                            step("Press Change places, pick another House with the arrows, then press Change with these.", "The people of the two Houses change places."),
                            step("Press Next dawn a few times.", "More come each day, until the Houses are full. The Hall then says it needs more Houses.")),
                    List.of(new Shortcut("Newcomers arrive", "test town arrive", "Those the next dawn would bring come now"), HALL, DAWN, STOCK)),
            new Guide("offices", "Town offices", PEOPLE, NEXT, "The leader gives members an office: Marshal, Envoy or Treasurer.",
                    "A town. The offices need three players in it, so ask two friends to join. Alone you can only check the first step.",
                    List.of(step("Type /town citizens while you are alone in the town.", "It lists you, says that everyone acts as a steward, and has no buttons for offices."),
                            step("With three players in the town, type it again and press Make Marshal beside one.", "Everybody hears who the Marshal is."),
                            step("Let the Marshal run the camp of a siege, and another member try it.", "The Marshal can. The other hears who may."),
                            step("Press the office again.", "The office is taken back.")),
                    List.of(HALL, STOCK)),
            new Guide("crews", "Crews", PEOPLE, NEXT, "Citizens work in crews, with a share of the hands, a leader, a goal and a speciality.",
                    "A town of 24 with three friends who can lead, early in the morning. Its builders are one goal short of a speciality.",
                    List.of(step("Use the Hall, click People, then Work. Pick a crew and press + by its share.", "You see the town from above, with a name over each crew. With Auto on, that crew's number goes up and others go down."),
                            step("Pick Builders, then Choose a leader.", "Your friends who can build stand in the street, with stars for how good they are. The crew works better with one."),
                            step("Press More, then Set the goal. Then press Finish builds.", "Goal met: 1 Cheer, and the crew can pick a speciality."),
                            step("Hold the Bone Whistle, hold the order wheel's key and pick a crew on the inner ring.", "The outer ring has that crew's orders, and only that crew follows them.")),
                    List.of(HALL, FINISH, DAWN, STOCK)),
            new Guide("city_sheet", "City sheet", CITIES, NEXT, "Every city runs on the same four numbers: Food, Order, Garrison and Militia.",
                    "A town that knows one city well and has only seen another from outside. The Atlas opens.",
                    List.of(step("Click the friendly city on the map.", "Its card has true numbers for Food, Order, Garrison and Militia."),
                            step("Click the other city that you have met.", "Its card only says how it looks from outside, such as well fed, with a strong garrison."),
                            step("Point at your own Hall on the map.", "The same numbers for your town. Militia is left out for now.")),
                    List.of(new Shortcut("Open the Atlas", "test town atlas", "Opens your map of cities"), CITY, HALL, DAWN)),
            new Guide("crowds", "City crowds", CITIES, NEXT, "Rival cities show up to 80 people living their day.",
                    "You at the bell of a big city, in the morning. The city takes a while to build the first time.",
                    List.of(step("Walk the streets for a minute.", "People all over the city: working, shopping, strolling and talking. About one in six is on the square."),
                            step("Use three different citizens with an empty hand.", "Each opens a talk with something true about the city. After the third you know its numbers on the Atlas."),
                            step("Press Night and wait.", "They go home through their doors. Only the watch stays out, with spears."),
                            step("Watch the game's speed on the square.", "No stutter with everybody out."),
                            step("Look for anyone on a roof, a scaffold or stuck in a wall.", "Nobody is.")),
                    List.of(NIGHT, DAWN, CITY, HALL)),
            new Guide("city_folk", "Talking to a city's people", CITIES, NEXT, "Everybody in a rival city can be talked to, and those at work do something for you.",
                    "You at the bell of a big city, in the morning. The city takes a while to build the first time.",
                    List.of(step("Use someone in the street with an empty hand. Press Ask the way.", "A talk like the governor's opens. The way to each trade is right."),
                            step("Find a soldier and press Recruits.", "The city's troops are shown, as at the governor."),
                            step("Use a stall-holder and press Open the market.", "The same goods and prices as at the market keeper."),
                            step("Take a candle to a shrine keeper and press Light a candle.", "One candle is gone and you heal. It works once a day.")),
                    List.of(CITY, DAWN, HALL)),
            new Guide("low_cities", "Cities below", CITIES, NEXT, "One city in the caves and one on the sea floor, for you to visit and trade with.",
                    "You before a gatehouse, over a friendly city in the caves, with 4 crates of wheat and a trade route to it. It takes a while to build the first time.",
                    List.of(step("Turn round. In the yard, use the gatekeeper with the wheat, then with an empty hand.", "It takes the crate. Then it names a toll of one part in ten."),
                            step("Press Grow the gate twice, and look at the yard each time.", "First an awning, a bed and a fire, then a crane, a wall and two guards."),
                            step("Go through the gatehouse and down the stair. Look round.", "A great cavern with a walled city in it. Its people live in the caves, and nothing drips from the rock."),
                            step("Press Sea city. Swim down through its opening.", "A city of prismarine and coral. Its people swim, and you can breathe. Bubbles lift you back up."),
                            step("Open the Atlas and click each of the two.", "Its card says that it is a free city, where it lies and how one gets in.")),
                    List.of(new Shortcut("Sea city", "sites water build_city", "Builds the city on the sea floor, and takes you over it"), new Shortcut("Cave city", "sites underground build_city", "Takes you to its gatehouse"),
                            new Shortcut("Grow the gate", "sites underground grow_gate", "Sends enough crates through the Cave Gate for it to grow"),
                            new Shortcut("Open the Atlas", "test town atlas", "Opens your map of cities"), HALL)),
            new Guide("city_prices", "City prices", CITIES, NEXT, "A city makes and uses goods every day. What it is short of is dear, and every sale moves the price.",
                    "You in a friendly city with a trade route to it, 4 crates of something it wants, three won weapons and money to spend.",
                    List.of(step("Use the market keeper, by the stall, with an empty hand. Press Open the market, click a crate on your cart, then + a few times.", "The price drops with each crate, and the lines at the bottom say what it is now and after."),
                            step("Click Weapons, then a weapon, and press Put it in the trade. Then press Trade.", "It is compared with what you fight with now. The city paid what it said, and the weapon is gone from Yours in the Shape view."),
                            step("Press Next dawn, then open the market again.", "The keeper's purse has filled by a quarter of what was missing. What you sold stays cheap, and may get cheaper still."),
                            step("Press Another market and use its keeper. Go back to the first and click a crate of the same good.", "It names the other city and what it paid. Before you went there it said that you had seen no other price."),
                            step("Use the governor, by the bell, then pick News.", "After the news comes one line about prices in the cities you have met.")),
                    List.of(CITY, new Shortcut("Another market", "test go market", "Another city whose market you can see"), new Shortcut("Open the Atlas", "test town atlas", "Trade there has prices too"), DAWN, HALL)),
            new Guide("weapon_orders", "Weapons a city orders", CITIES, SPOILS, "A city asks for a certain weapon every 3 days, and pays six times what its market does.",
                    "You in a friendly city, with three won weapons. One of them fits an order.",
                    List.of(step("Use the market keeper with an empty hand. Press Open the market, then click Orders.", "Up to three weapons on the counter, with what each pays. It is green where you have one that fits."),
                            step("Click each order.", "It says how long it stays open, and whether you have one, can make one, or haven't learned to."),
                            step("Click the green one, press Put it in the trade, then Trade.", "You were paid what it said, and the order is gone. The keeper still has as much to spend."),
                            step("Press Next dawn three times, then open the market again.", "There is a new order.")),
                    List.of(CITY, DAWN, HALL)),
            new Guide("colosseum", "A championship in the colosseum", CITIES, "0.43.0", "Cities have a colosseum outside a gate. Fight four rounds there for a weapon that is on show, or practise for money.",
                    "You by the keeper of a friendly city's colosseum, with a championship open, a hero beside you, claws and money. The ground is made first, which takes a moment.",
                    List.of(step("Use the keeper, bet on yourself with + and press Enter.", "The prize, the sides and your hero in gold are shown first. Then you stand on the sand, before a crowd."),
                            step("Win the round, with God mode if you like.", "Beaten fighters yield and are gone. The sides of the next round are shown."),
                            step("Win the other three.", "The prize is under Yours in the Shape view, and your bet is paid."),
                            step("Use the keeper again and press Practise.", "Six come at a time and fight one another too."),
                            step("Walk out of the gate.", "The practice ends. A message says how many you beat.")),
                    List.of(GOD, CITY, HALL)),
            new Guide("workshops", "Workshops in other cities", CITIES, SPOILS, "Buy a workshop from a market keeper. It uses and makes goods there each day and pays you a share.",
                    "You in a friendly city with a trade route to it and money to spend. You own no workshop yet.",
                    List.of(step("Use the market keeper, by the stall, with an empty hand. Press Buy a workshop and point at the kinds.", "Each says what it makes, from what, and about how much a day at today's prices."),
                            step("Press the one that would make the most.", "It is yours, and your purse went down by its price."),
                            step("Close, press Next dawn, then use the keeper and press the button with your workshop's name.", "It says what it made yesterday, or why it stood still, and what it holds."),
                            step("Press Make something else, then a kind.", "Your purse pays for the tools, and it says that it starts work at dawn."),
                            step("Press Sell it, then Sell it for.", "The money is in your purse, and the keeper offers you a workshop again.")),
                    List.of(CITY, DAWN, HALL)),
            new Guide("own_caravan", "Your own caravan", CITIES, SPOILS, "Send out a caravan with a hero to lead it. It trades from city to city and pays you.",
                    "You in a friendly city with money to spend and a free hero beside you.",
                    List.of(step("Use the market keeper, by the stall, with an empty hand. Press Send out a caravan, then a small one.", "Your purse went down by its price, and your hero is gone from beside you."),
                            step("Open that hero's page and look at what they do.", "It says that they lead your caravan."),
                            step("Press Next dawn, then look at your purse.", "It pays you 100, a tenth of the 1,000 it has over 2,000, less if it has bought goods already."),
                            step("On the hero's page press Give a duty.", "It says which city the caravan is in or goes to, and what it has."),
                            step("Press Call the caravan in and wait a moment.", "The money for all it has comes to your purse, and your hero is back, or waits in Storage if you are far away.")),
                    List.of(CITY, DAWN, HALL)),
            new Guide("trade_agreement", "Trade agreements", CITIES, SPOILS, "Agree to trade with a ruler's land. Caravans on both sides then prefer each other's cities.",
                    "You by the bell of a capital whose ruler likes you and is about as rich as your town.",
                    List.of(step("Use the governor, by the bell, and press Trade.", "It says what an agreement does. You can press Offer a trade agreement."),
                            step("Press it.", "The governor agrees, and chat says for how many days."),
                            step("Press Trade again.", "It says that the agreement stands and how many days are left. The offer is gone."),
                            step("Press Open the war map and find that land.", "Its line says that it has a trade agreement with your town.")),
                    List.of(CITY, new Shortcut("Open the war map", "test town war_map", "Opens the Atlas with War chosen"), HALL)),
            new Guide("buy_city", "Buying a city from its ruler", CITIES, SPOILS, "At Trading 300 a ruler's cities can be bought at the bargaining table, or swapped for one of yours.",
                    "You by the bell of a capital, with Trading 300 and enough in your town's fund for its cheapest city.",
                    List.of(step("Use the governor, by the bell, and press Bargain. Press Ask for, then A city.", "Its cities are listed, each with a price. All of them are far over 100,000."),
                            step("Pick the cheapest, then press Make it fair.", "The price lies on your side, and the scales are level."),
                            step("Press Offer.", "The governor says that the city is yours. A message says that it joined your town, and the fund went down by the price."),
                            step("Open the war map and find that city.", "It has your town's colour.")),
                    List.of(CITY, new Shortcut("Open the war map", "test town war_map", "Opens the Atlas with War chosen"), HALL)),
            new Guide("bargain", "The bargaining table", CITIES, ARMIES, "Sit down with a governor: credits and goods one way, credits, goods, a war or an end to trade the other.",
                    "You by the bell of a city that likes you and trades with your enemy, with 8 crates of goods and money in your town's fund.",
                    List.of(step("Use the governor, by the bell, and press Bargain.", "A hall with a table, you on the left and the governor on the right, both alive."),
                            step("Press Ask for, then An end to trade, and pick the city.", "A paper lies on the table, the scales tip to the governor's side and it leans back."),
                            step("Press Make it fair.", "Credits lie on your side, the scales are level and the governor leans in."),
                            step("Press Offer.", "The governor agrees, your fund went down by that much, and those two cities stop trading."),
                            step("Press Bargain again.", "It has bargained enough for now and only takes a gift. After three dawns it bargains again.")),
                    List.of(CITY, DAWN, HALL)),
            new Guide("civilizations", "Rival civilizations", CITIES, NEXT, "Rival cities stand in groups of two or three under one ruler.",
                    "A civilization you have met and like, and you at the bell of its capital. You have a treaty with its ruler.",
                    List.of(step("Use the ruler, by the bell.", "It is called Ruler of the civilization, or Governor of the city while the ruler is out on the roads. Bargain can ask it for a war."),
                            step("Press Its other city, then use the governor there.", "It is called Governor of its city. Bargain offers no war here: the ruler decides that, in the capital."),
                            step("Open the Atlas and come closer to both cities.", "Their land has the same colour, and the line under each name, pointed at, names the civilization and its capital."),
                            step("Place a War Banner near a gate of the other city, by day.", "It warns you that the city is under treaty. Placing it again breaks the treaty with the ruler.")),
                    List.of(new Shortcut("Its other city", "test go sister", "Another city under the same ruler"), CITY, new Shortcut("Open the Atlas", "test town atlas", "Opens your map of cities"),
                            new Shortcut("Call it off", "test clear", "Ends your siege"))),
            new Guide("war_map", "The war map", WAR, NEXT, "The Hall's map of who holds what, where fights are due and what your town plans.",
                    "A town that has met two cities of one civilization. The war map opens.",
                    List.of(step("Look at the map and the list beside it.", "Each side's borders have its own colour. The list says how each civilization stands to you."),
                            step("Click a row of the list.", "The map moves to that place."),
                            step("Press !, click the map and write a short plan.", "It is pinned there with your name, and members who are on hear of it."),
                            step("Take the plan down with its cross.", "It is gone from the map and the list."),
                            step("Close it, use the Hall, press Your town, then War map.", "The same map.")),
                    List.of(new Shortcut("Open the war map", "test town war_map", "Opens the Atlas with War chosen"), HALL)),
            new Guide("lords", "Lords and robbers on the roads", WAR, "0.42.0", "Every city's lord is out for a reason, and so are the robbers who wait for its traders.",
                    "A town that has met two cities of one civilization. You stand outside its capital by day, and its lord has just set out beside you. The cities take a while to build the first time.",
                    List.of(step("Look at the party before you.", "A cloaked lord carries the banner before a short column. A ruler has a crown too. The name says who it is and what they are doing."),
                            step("Right-click the bearer.", "A line above your hotbar says who leads, how many they are and what they are about."),
                            step("Walk beside them for a while.", "They keep to their way towards the city they named, and go round your town's land and ravines."),
                            step("Press Robbers here, a little ahead of the lord.", "Robbers with a dark red name stand by the road. When the lord comes near they run, or are scattered and gone."),
                            step("Fly 100 blocks away and come back.", "The party is gone while nobody is near and stands on its road again when you return, further along.")),
                    List.of(new Shortcut("Lord here", "test roam lord", "The nearest city's lord sets out before you"), new Shortcut("Robbers here", "test roam robbers", "Robbers hide before you, by the nearest city's road"),
                            new Shortcut("Why that?", "test roam scores", "Lists everything the nearest lord could do and what each is worth"),
                            CITY, new Shortcut("Send them home", "test clear", "Takes every lord and robber off the roads"))),
            new Guide("leaders", "A leader falls in battle", WAR, "0.42.0", "A lord or ruler can die in a battle, and somebody else then leads their city.",
                    "The capital of the lords test. You stand outside it by day, and its ruler has just set out beside you. The cities take a while to build the first time.",
                    List.of(step("Read the name above the bearer before you.", "It names the ruler and what they are doing."),
                            step("Press Leader falls.", "The one in front falls and lies there. Two gold lines in chat say who has fallen and who leads in their place."),
                            step("Watch the party.", "A soldier without a cloak carries the banner now. Its name says they go home without a leader."),
                            step("Press Lord here.", "A new party sets out under the new leader, who looks different from the one who fell.")),
                    List.of(new Shortcut("Leader falls", "test roam fall", "The nearest lord dies, as one in 70 who go down in battle do"), new Shortcut("Lord here", "test roam lord", "The nearest city's lord sets out before you"),
                            new Shortcut("Send them home", "test clear", "Takes every lord and robber off the roads"))),
            new Guide("wars", "Civilizations at war", WAR, "0.42.0", "Rival sides go to war and make peace by themselves, and their lords fight it on the roads.",
                    "The capital of the lords test, now at war with the nearest city of another side. You stand outside it by day, its lord beside you. The cities take a while to build the first time.",
                    List.of(step("Read the chat.", "A red line says which side has gone to war with which."),
                            step("Press Open the war map.", "The civilization's line begins with who it is at war with."),
                            step("Close the map and press Why that?", "The lord's list now has raiding the enemy in it, with what it is worth."),
                            step("Press Enemy lord.", "Their lord stands ahead. The two go for each other or the weaker runs home. After a fight chat says who beat whom."),
                            step("Press Make peace.", "A green line says so, and the lords go back to their roads.")),
                    List.of(new Shortcut("Open the war map", "test town war_map", "Opens the Atlas with War chosen"), new Shortcut("Why that?", "test roam scores", "Lists everything the nearest lord could do and what each is worth"),
                            new Shortcut("Enemy lord", "test roam enemy", "A lord of the side at war with the nearest city's comes, 30 blocks ahead"),
                            new Shortcut("Make peace", "test roam peace", "The nearest city's side makes peace"), new Shortcut("Go to war", "test roam war", "The nearest city's side goes to war with the nearest other side"),
                            new Shortcut("Send them home", "test clear", "Takes every lord and robber off the roads"))),
            new Guide("tribe_raids", "Lords raid tribes", WAR, NEXT, "In a war a lord raids the tribes of the enemy's cities, and another comes to help if one is near.",
                    "The same land as in Civilizations at war: you stand outside the capital by day. The cities take a while to build the first time.",
                    List.of(step("Press Raid a tribe.", "A tribe settles 40 blocks ahead, and chat names the enemy lord who comes for it."),
                            step("Use the lord's bearer as they come.", "They say that they are going to raid that tribe."),
                            step("Watch the camp once they stand in it.", "Some of its people are gone, and the lord stays."),
                            step("Wait for 6 minutes.", "Chat says who raided the tribe. The camp smokes, and the lord leaves.")),
                    List.of(new Shortcut("Raid a tribe", "test roam raid", "A tribe of the nearest city settles 40 blocks ahead, and an enemy lord comes to raid it"),
                            new Shortcut("Why that?", "test roam scores", "Lists everything the nearest lord could do and what each is worth"),
                            new Shortcut("Send them home", "test clear", "Takes every lord and robber off the roads"))),
            new Guide("lord_sieges", "Rival lords besiege a city", WAR, "0.43.0", "A strong lord besieges an enemy city, takes it, and it belongs to their side.",
                    "The same land as in Civilizations at war: you stand outside the capital by day. The cities take a while to build the first time.",
                    List.of(step("Press Besiege it.", "Chat names a lord and the city. The lord ahead of you walks to its gate, and the name above their bearer says besieging."),
                            step("Wait until they stand at the gate.", "A red line in chat says that they besiege the city."),
                            step("Press Engines ready, then wait up to two minutes.", "Chat says that the city was taken and what they did with it, or that it held off an assault."),
                            step("Once it is taken, press Open the war map.", "The city is listed with the other side now.")),
                    List.of(new Shortcut("Besiege it", "test roam siege", "A strong lord of the enemy side goes to the nearest city"), new Shortcut("Engines ready", "test roam storm", "Everything the camp builds stands at once"),
                            new Shortcut("Open the war map", "test town war_map", "Opens the Atlas with War chosen"), new Shortcut("Send them home", "test clear", "Takes every lord and robber off the roads"))),
            new Guide("lord_armies", "Rival lords gather an army", WAR, "0.43.0", "A lord at war calls the other lords of their side, waits for them, and they march as one.",
                    "The same land as in Civilizations at war: you stand outside the capital by day, its lord beside you. The cities take a while to build the first time.",
                    List.of(step("Press Gather an army.", "A red line in chat says who gathers an army, at which city, and against whom."),
                            step("Right-click the bearer before you.", "The line says they are gathering an army at that city."),
                            step("Press All have come, and wait ten seconds.", "Chat says the army marches. The called lord's column now walks right behind the leader's."),
                            step("Follow them for a while.", "They go to the enemy city together. If it is too strong for them, chat says the army has broken up.")),
                    List.of(new Shortcut("Gather an army", "test roam army", "The nearest city's lord calls the other lords of their side against the enemy"), new Shortcut("All have come", "test roam join", "Everyone called stands with the leader, and the wait is over"),
                            new Shortcut("Why that?", "test roam scores", "Lists everything the nearest lord could do and what each is worth"), new Shortcut("Send them home", "test clear", "Takes every lord and robber off the roads"))),
            new Guide("conquest", "Conquer the world", WAR, "0.43.0", "A town that has finished its Civilization stage opens a far map of about 46 cities and 64 castles under eight empires.",
                    "You lead a town whose Civilization stage is over, and stand at its Town Hall. Use a new world: the far map stays in it for good.",
                    List.of(step("Use the Hall, press Your town, then Towns, then Your own town. Pick Conquer the world and press it.", "Chat says your people are looking for land. The button now says how many cities and castles they have found."),
                            step("Wait about two minutes, then press Stop looking.", "Chat says there is land for the conquest, with the numbers."),
                            step("On the Towns page, under Your own town, press Open the conquest, twice.", "Chat says your town has opened the conquest, with its cities, castles and eight empires."),
                            step("Open the Atlas.", "Many rumoured cities lie far outside the ones you know."),
                            step("Press Go to one of them, and wait a little.", "A city of an empire is built, with its walls.")),
                    List.of(new Shortcut("Stop looking", "test roam enough", "The search ends with what it has found, if that is 30 cities or more"), new Shortcut("Go to one of them", "test roam empire", "Takes you before the nearest city of an empire"))),
            new Guide("town_wars", "Your town at war with a rival", WAR, "0.43.0", "Your town is a side in the rivals' wars: its leader declares war and makes peace at a chief's, and rivals may declare war on it.",
                    "You lead a town and stand in a city it has met, by day. Nothing is agreed between you. The city takes a while to build the first time.",
                    List.of(step("Right-click the chief, press Be hard on it, then Declare war, twice.", "A red line in chat says your town has declared war. The chief says it is war."),
                            step("Right-click the chief again and press Ask for peace.", "It is the first button. The chief says yes or no. After a no the button tells you when to ask again."),
                            step("If the war goes on, press They offer peace. Then right-click the chief.", "A green line says they offer peace. The chief now has Accept the peace and Refuse the peace."),
                            step("Press Accept the peace.", "Chat says the two have made peace. Declare war is greyed out, and says the truce still holds.")),
                    List.of(new Shortcut("They declare war", "test roam townwar", "The nearest city's side declares war on your town, and chat says why"), new Shortcut("They offer peace", "test roam offer", "The side your town is at war with offers peace"),
                            new Shortcut("End every war", "test roam peace", "The nearest city's side makes peace"))),
            new Guide("caravans", "Caravans that choose their road", WAR, "0.42.0", "A city's caravan sells where goods are dear, buys where they are cheap, and picks its next city by that.",
                    "A town that has met two cities. You stand outside one by day, and its caravan has just set out before you. The cities take a while to build the first time.",
                    List.of(step("Look at the cart before you, and at the names over its crew.", "They say which city it is from and which it is going to."),
                            step("Walk beside it for a while.", "It drives towards the city it named, and doesn't turn round."),
                            step("Press Robbers here, a little ahead of it.", "If they are more than its guards they go for it, and the caravan is gone. Otherwise they let it by."),
                            step("Press Caravan here, then hit the cart until it breaks.", "Its crates lie on the road. Its city holds it against you.")),
                    List.of(new Shortcut("Caravan here", "test roam caravan", "The nearest city's caravan sets out before you"), new Shortcut("Robbers here", "test roam robbers", "Robbers hide before you, by the nearest city's road"),
                            CITY, new Shortcut("Send them home", "test clear", "Takes every party off the roads"))),
            new Guide("city_tribes", "The tribes of a city", WAR, SPOILS, "Two or three tribes round each rival city feed it, send it goods and go with it.",
                    "A town that has met two cities. You stand outside one by day, and one of its tribes settles 40 blocks ahead. The city takes a while to build the first time.",
                    List.of(step("Walk ahead to the camp and use its chief.", "They say which city they answer to and what they bring it. You can ask for recruits, but not trade or play for them."),
                            step("Open the Atlas and point at the camp.", "It has a tent in its city's colour, and says whom it belongs to and what it brings."),
                            step("Pick the city on the Atlas and look at its food.", "One line is for what its tribes bring."),
                            step("Go back to the chief and press Raid them. Beat everyone in the camp.", "They fight back. A red bar at the top says to beat them first."),
                            step("Stay by the Totem for 8 minutes, then look at the city's food again.", "Two kinds of crates lie there, the camp smokes, and its tribes bring less.")),
                    List.of(CITY, GOD)),
            new Guide("siege", "Laying siege", WAR, NEXT, "Take a city by force: camp, assault, square, governor.",
                    "Your War Banner outside a walled city by day, with full stores and three companions. The city takes a while to build the first time.",
                    List.of(step("Use the War Banner. Click Build on a plot, choose Ladders and press Build.", "You see your camp before the real gate. A frame grows on the plot you clicked, or press Camp ready."),
                            step("Sound the assault at the banner.", "The bell rings, the gates close and a 15 minute clock starts."),
                            step("Use a ladder on the outer face of the wall, away from gates and towers.", "It goes up to the top. Your party's troops climb it one behind another. A guard nearby comes to push it off."),
                            step("Fight your way to the square, and beat the governor there.", "Three waves come, and the bar at the top fills as you beat them. The governor comes last."),
                            step("Hold the bell rope for 5 seconds, then go through Mercy, Pillage and Devastate.", "The governor stands before you, and crates show what each would take.")),
                    List.of(new Shortcut("Camp ready", "test town camp", "The assault can be sounded now"), GOD, new Shortcut("Heal all", "test heal", "You and your companions"),
                            new Shortcut("To my banner", "test go banner", "Takes you back to your siege camp"), new Shortcut("Call it off", "test clear", "Ends every raid and removes what the menu spawned"))),
            new Guide("castle", "A lord's castle", WAR, NEXT, "A walled place with a garrison, a lord and tribes, and no townspeople.",
                    "You stand before the gate of a castle by day, with a War Banner and three companions. It takes a while to build the first time.",
                    List.of(step("Look at it, then open the Atlas.", "Guards watch from its walls. The Atlas marks it and says whose it is."),
                            step("Plant the War Banner where you stand, then press Camp ready and sound the assault.", "The guards man the wall before you first. Two gates are shut, one behind the other."),
                            step("Raise a ladder on a plain stretch of wall, or break the gate.", "From the wall you can walk down into the yard, past the second gate."),
                            step("Fight to the court before the keep and beat the three waves.", "The castellan steps out by the bell with five guards."),
                            step("Beat the castellan, then hold the bell rope for 5 seconds.", "The castle is your town's. It doesn't count as one of your cities.")),
                    List.of(new Shortcut("Camp ready", "test town camp", "The assault can be sounded now"), GOD, new Shortcut("Heal all", "test heal", "You and your companions"),
                            new Shortcut("To my banner", "test go banner", "Takes you back to your siege camp"), new Shortcut("Open the Atlas", "test town atlas", "Your map of the cities"))),
            new Guide("dawn_raid", "Raids at dawn", WAR, SPOILS, "Your garrison raids a city for captives and loot.",
                    "A town with a strong garrison and a level 2 Barracks, and a city nearby with fewer guards.",
                    List.of(step("Open the Atlas, pick the city named in the message, then press Raid at dawn.", "It shows your troops, what you know of its garrison and what the raid costs."),
                            step("Press Set out at dawn, then Call it off, then Set out at dawn again.", "The page says each time whether they go."),
                            step("Press Next dawn.", "A message says what they brought home and how many captives."),
                            step("Press the Party key (O) at your Hall and choose Captives.", "The captives are in the Jail. Some of your own troops may be hurt.")),
                    List.of(new Shortcut("Open the Atlas", "test town atlas", "Your map of the cities"), DAWN, HALL)),
            new Guide("city_taken", "A city you took", WAR, SPOILS, "Say what becomes of a city and its beaten garrison, then hold it.",
                    "You have just taken a rival city, with your party of 16 beside you.",
                    List.of(step("Pick Mercy, Pillage or Devastate, then press Decide.", "A line says what your town took. Pillage and Devastate cost loyalty."),
                            step("Press the Party key (O).", "The city's garrison is on the left, and above it what it costs a day and how many keep it quiet."),
                            step("Click some of its troops and press Take as captives, leave some of your own there, then press Done.", "Its troops are your captives now, and yours stay there."),
                            step("Press + by the wages.", "The limit goes up by one step."),
                            step("Press Next dawn, then the Party key.", "Troops can go both ways now. The fund has paid them.")),
                    List.of(DAWN, STOCK)),
            new Guide("party", "Your troops and party", WAR, ARMIES, "The garrison and your party stand in your town's yard.",
                    "A town with a Barracks and a dozen troops, some of them ready for an upgrade. You stand at its Hall.",
                    List.of(step("Press the Party key (O).", "The garrison stands in the town's yard on the left and your party on the right, with a number over each kind of troop."),
                            step("Click some of the garrison and press Take with you, then try it with 5 and All, or with Shift and Ctrl held.", "They walk across, and the numbers over both sides change."),
                            step("Click some whose name says they can be upgraded, press the button with the better troop's name, then Done.", "One of them becomes the better troop, and the fund pays for it. A banner bearer and some of the troops walk behind you."),
                            step("Walk 100 blocks away and use one of those troops.", "Your party stands round where you are, with the orders at the top left: follow, camp or go home."),
                            step("Press Next dawn.", "The party has eaten, and wages have left the town's fund.")),
                    List.of(HALL, DAWN, STOCK)),
            new Guide("arm_troops", "Weapons for your troops", WAR, "0.43.0", "Troops learn from the crafted weapons you give them, as with Bannerlord's quartermaster.",
                    "A town with a Barracks and a dozen troops. You stand at its Hall with five won weapons.",
                    List.of(step("Press the Party key (O), click some of the garrison, then Give weapons.", "A small panel lists your weapons with the experience each gives."),
                            step("Click two weapons, then Give.", "The panel said how many could be upgraded, and the name over them says so too."),
                            step("Press Cancel and look at Yours in the Shape view.", "You still have all your weapons."),
                            step("Do it again and press Done.", "The weapons are gone, and the troops keep what they learned."),
                            step("Take some troops with you, walk 100 blocks away and open the Party screen. Try it, then press Camp and try again.", "Give weapons is there for your own troops only while you camp.")),
                    List.of(HALL)),
            new Guide("skills", "Skills and tracks", WAR, "0.43.0", "Fifteen skills learned by doing, shown on your creature, and tracks to read.",
                    "A town with a hero beside you. You stand at its Hall, and nothing is learned yet.",
                    List.of(step("Hit a zombie with your bare claws until it falls.", "Claws and jaws goes up at the right of the screen, one point at a time."),
                            step("Press the Skills key (I) and click a few skills.", "Your creature stands before a Hall at dusk, with its skills around it. The bottom left says what each does and how it trains."),
                            step("Press All at 100, then click Leading, Choose a talent, Stand firm and Choose Stand firm. Press Back.", "The first bead of Leading glows and the second is carved. The name of the other talent is dim."),
                            step("Press All at 100 and Level 10, open the page, then click a skill and Add focus.", "Each cord has four beads. The skill's first square turns gold and its knot moves down."),
                            step("Close it, press Robbers here, then Tracks here.", "Footprints lie on the ground around you, with words about who made them. The Atlas shows them too.")),
                    List.of(HALL, new Shortcut("All at 100", "test skill 100", "Every skill of yours is at 100"), new Shortcut("Level 10", "test skill level 10", "You are level 10"), new Shortcut("All at 0", "test skill 0", "You have learned nothing"),
                            new Shortcut("Robbers here", "test roam robbers", "Robbers hide before you, by the nearest city's road"), new Shortcut("Tracks here", "test skill tracks", "Somebody went by here three hours ago"))),
            new Guide("heroes", "Heroes", WAR, ARMIES, "Kin and companions with a name learn six skills and are never troops.",
                    "A town with a hero beside you, whose Leading is at 150, and one of your kin to raise. You stand at its Hall.",
                    List.of(step("Press the Party key (O), click the hero and press Meet.", "One panel opens over the Party screen, with their skills, task and outfit. There are no tabs."),
                            step("Click Leading, which is gold, and choose one of the two talents.", "The pop-up closes and Leading is still gold: three levels offered two each. The other talent is gone for good."),
                            step("At your Hall open People, pick one of your kin and press Hero, then Raise to hero.", "Their page shows all six skills at 0. They still live in your town."),
                            step("Press Knock out, then Heal.", "The hero disappears, is shown as hurt on the Party screen, then comes back."),
                            step("Go to the nearest city, ask the governor for Recruits and press Playhouse.", "Somebody waits there with two skills. Hire takes money from the fund and they join you.")),
                    List.of(HALL, CITY, new Shortcut("Skill 150", "test hero skill 150", "Every skill of your first hero is at 150"), new Shortcut("Skill 300", "test hero skill 300", "Every skill of your first hero is at 300"),
                            new Shortcut("Knock out", "test hero down", "Your first hero is hurt for a day"), new Shortcut("Heal", "test hero heal", "Your heroes are well again"))),
            new Guide("captains", "Captains and governors", WAR, ARMIES, "A hero leads a second party with a duty from the war map, or governs.",
                    "A town with a dozen troops in its garrison, a hero beside you, and one of your kin to raise. You stand at its Hall.",
                    List.of(step("Press the Party key (O), move all troops to your party and press Done.", "A banner bearer and some of the troops walk behind you."),
                            step("Press O, click the hero's card, then Give a duty, Lead a party. Move 6 over and press Done.", "The hero leaves your side, and a second banner with their troops follows you."),
                            step("Open the war map (Hall, Realm), click them under Parties, choose Guard a place and click the map.", "Their banner moves there on the map, and the list says what they do."),
                            step("Click them again and choose Go home.", "They walk home, their troops join the garrison, and the hero is free again."),
                            step("Raise your kin under People, then Give a duty, Govern.", "Their page says that they govern your town.")),
                    List.of(HALL, DAWN)),
            new Guide("recruits", "Recruiting", WAR, ARMIES, "Cities, villages and tribes offer their own troops, as Bannerlord's notables do.",
                    "A friendly city with every recruit's place open, and money in your town's fund. You stand before its Hall.",
                    List.of(step("Use the city's governor and choose Recruits.", "Four people of the city stand there with their recruits, and you stand in front."),
                            step("Click a recruit twice, then another.", "They walk over to you. At the top right your party, the fund and the wages show what will change."),
                            step("Press Hire.", "The fund pays and they stay with you. Once you close it, a banner bearer with your troops walks behind you."),
                            step("Press Troops, click one of the tree and press an arrow by the title.", "The card shows that troop's numbers, whom it is strong and weak against, and other lands' troops."),
                            step("Press Back and Cancel, press Next dawn and ask the governor again.", "Each of the four has found one new recruit.")),
                    List.of(CITY, DAWN, STOCK)),
            new Guide("hideouts", "A robbers' hideout", WAR, ROBBED, "Go into a robbers' hideout with ten troops, face their chief and take back what they stole.",
                    "Your party of 16 stands out in the open near your town, and a hideout with 4 stolen crates is 25 blocks away.",
                    List.of(step("Walk up to the fire.", "Three tents, a fire with logs, two barrels and four robbers. The one with a flag is their chief."),
                            step("Right-click the chief.", "The talk says how many they are, that 4 crates lie there, and that only your best 10 go in."),
                            step("Choose Attack and fight until few are left.", "Your ten fight beside you. The chief comes out last with three others, and all of them stop."),
                            step("Choose Fight the chief alone, and win.", "The offer shows both healths. Nobody else strikes or is hurt. When the chief falls the others give up."),
                            step("Look at the fire and read the chat.", "The camp is gone, 64 leather lies there, and the chat names the chest's money and two glad cities.")),
                    List.of(HALL, GOD, new Shortcut("Hideout here", "test roam hideout", "Robbers settle 25 blocks ahead, with 4 stolen crates"), new Shortcut("Open the Atlas", "test town atlas", "Opens your map of cities"),
                            new Shortcut("Send them home", "test clear", "Takes every party and hideout off the map"))),
            new Guide("captives", "Captives", WAR, SPOILS, "Foes you beat are taken alive: keep them, take them in, or sell them.",
                    "A town with a level 2 Barracks. Your party stands at the Hall with 6 captives it has just taken, and the Jail holds 4 more.",
                    List.of(step("Press the Party key (O) and choose Captives.", "The Jail is on the left with 4 of 16, and those with you on the right with 6 of 8. Bars and a grey back mark them."),
                            step("Click some and press Take with you or Put in the Jail, then Done.", "They walk across. No more fit with you than one for every 2 troops."),
                            step("Press Next dawn a few times and look again.", "Some rows say how many will serve. Click the gold + and press Done, and they are troops."),
                            step("Press To the city, use its governor and choose Recruits and captives, then Sell captives.", "Each row has a price. What you sell goes over to the city, and the fund grows by it."),
                            step("Choose Captives again away from your Hall.", "The left side says that there is no Jail here, and that any city buys them.")),
                    List.of(HALL, CITY, DAWN, STOCK)),
            new Guide("loot", "A won field", WAR, SPOILS, "Look over a won field and choose captives and spoils.",
                    "Your party of 16 stands out in the open near your town, and a small army of a rival city is 30 blocks away.",
                    List.of(step("Walk up to the army's banner bearer and choose Fight.", "They fight on the spot, or on a battlefield if both sides are big enough."),
                            step("Win. On a battlefield, hold the orders key and F to leave.", "You see your troops at their banner at dusk, the captives on the left and the spoils on the right."),
                            step("Press Choose and move some captives with the arrows.", "The one you click stands in front. The number at the top right never goes over what you can guard."),
                            step("Press Next, point at a weapon, then move some things with the arrows.", "Its numbers show beside what you fight with now. Nothing there puts it on, and the load bar never goes over its end."),
                            step("Press Done, then open the Party screen (O).", "The captives and food you chose are there. The weapon is under Yours in the Shape view, at a Nest.")),
                    List.of(HALL, DAWN, new Shortcut("Heal all", "test heal", "You and your companions"))),
            new Guide("raid", "Town raids", WAR, NEXT, "A rival city raids your town by night.",
                    "A town with a Barracks and a Watchtower. Night falls and a raid starts.",
                    List.of(step("Stay near your Hall.", "Raiders come from outside the wall, and a bar shows how the raid goes."),
                            step("Hold the Bone Whistle, hold the order wheel's key and pick the guards.", "The guards follow the order you give them."),
                            step("Beat the raiders, or press Next dawn.", "A message says how it ended. A beaten raid cheers your town up.")),
                    List.of(HALL, GOD, DAWN, new Shortcut("Another raid", "test raid town", "Night falls and a raid starts"), new Shortcut("Call it off", "test clear", "Ends every raid"))));

    /** Every system, in the order of the game. */
    public static final List<Guide> ALL = java.util.stream.Stream.of(EarlyGuides.ALL, TOWNS, LateGuides.ALL).flatMap(List::stream)
            .collect(java.util.stream.Collectors.groupingBy(Guide::group, java.util.LinkedHashMap::new, java.util.stream.Collectors.toList())).values().stream().flatMap(List::stream).toList();

    /** What marks a step as tried: its words, so a step that is changed counts as new. */
    public static String key(Guide g, Step s) {
        return g.id() + "/" + Integer.toHexString((s.action() + s.expect()).hashCode());
    }

    public static Optional<Guide> byId(String id) {
        return ALL.stream().filter(g -> g.id().equals(id)).findFirst();
    }

    // ---- the checklist --------------------------------------------------------------------------------------------

    /** What every release is checked for, whatever is new. */
    private static final List<Step> ALWAYS = List.of(
            step("Open a world from the last release.", "It loads, and your body, tribe, town and ship are as you left them."),
            step("Start a new world and hatch.", "The first minutes play without a stutter or an error."),
            step("Save, quit and load again after trying the new systems.", "Nothing is lost."));

    /** The checklist, newest release first, as Markdown. */
    public static String checklist() {
        StringBuilder b = new StringBuilder("""
                # Test checklist

                What to try in each release, and what should happen. The same steps are in the game: press U and pick
                what to test, then press **Start this test**. The step you are at stays on screen while you play. Needs a world with cheats on.

                If something else happens, press U, then **Broken** beside the step, then **Write bug report**.

                Written by `./gradlew testChecklist` from `core/debug/TestGuides`: change it there.
                """);
        List<String> releases = new ArrayList<>(ALL.stream().map(Guide::since).distinct().sorted((x, y) -> compare(y, x)).toList());
        for (String r : releases) {
            b.append("\n## ").append(r).append("\n\n### Every time\n\n");
            steps(b, ALWAYS);
            for (Guide g : ALL) {
                if (!g.since().equals(r)) continue;
                b.append("\n### ").append(g.title()).append("\n\n").append(g.what()).append("\n\n**Set it up:** ").append(g.setup()).append("\n\n");
                steps(b, g.steps());
            }
        }
        return b.toString();
    }

    private static void steps(StringBuilder b, List<Step> steps) {
        for (Step s : steps) b.append("- [ ] ").append(s.action()).append("\n  - **Should happen:** ").append(s.expect()).append('\n');
    }

    /** Orders releases by their numbers. */
    static int compare(String a, String b) {
        String[] x = a.split("\\."), y = b.split("\\.");
        for (int i = 0; i < Math.max(x.length, y.length); i++) {
            int c = Integer.compare(i < x.length ? Integer.parseInt(x[i]) : 0, i < y.length ? Integer.parseInt(y[i]) : 0);
            if (c != 0) return c;
        }
        return 0;
    }
}
