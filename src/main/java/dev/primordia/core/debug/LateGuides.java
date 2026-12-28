package dev.primordia.core.debug;

import dev.primordia.core.debug.TestGuides.Guide;
import dev.primordia.core.debug.TestGuides.Shortcut;

import java.util.List;

import static dev.primordia.core.debug.TestGuides.CLEAR;
import static dev.primordia.core.debug.TestGuides.DAWN;
import static dev.primordia.core.debug.TestGuides.GOD;
import static dev.primordia.core.debug.TestGuides.HALL;
import static dev.primordia.core.debug.TestGuides.HEAL;
import static dev.primordia.core.debug.TestGuides.STOCK;
import static dev.primordia.core.debug.TestGuides.step;

/** What to test last: battles, vehicles and the Space stage. Set up in {@code civ.CivTests} and {@code voyage.SpaceTests}. */
final class LateGuides {
    private LateGuides() {}

    private static final String SPACE = "Space", NEXT = "0.42.0";

    private static final Shortcut HOME = new Shortcut("Go home", "space tp home", "Your Launch Pad's world"),
            TANK = new Shortcut("Full tank", "space energy 99", "Fills your ship"),
            PAD = new Shortcut("To my ship", "test go ship", "Your Launch Pad, with your ship on it");

    static final List<Guide> ALL = List.of(
            new Guide("battle", "Field battles", TestGuides.WAR, NEXT, "Two armies on a field of their own, with you in the middle.",
                    "A battle of 24 against 24. You are taken to the field.",
                    List.of(step("Look about behind the gold line until the horn sounds.", "Your army forms up by kinds. Nobody crosses the line before the horn."),
                            step("Hold the order wheel's key, press a number and left click a spot.", "That kind of troop goes there, and the others stay."),
                            step("Still holding it, press E.", "They charge. The fight looks and sounds heavy, with no stutter."),
                            step("Send a group round the side of a group that is fighting.", "The one that is struck from the side loses heart and may run."),
                            step("Order a line to face another way, and watch it.", "Each soldier walks to its new place on its own. The line doesn't swing round like a board."),
                            step("Watch some that carry a horn, a club and a shield fight.", "They strike with it, from above, below and both sides. Horns strike from furthest off, clubs are slow, and shields go up."),
                            step("Win, lose or press Leave.", "The battle says how it ended. You are back where you were, with all your items.")),
                    List.of(new Shortcut("Sound the horn", "battlefield horn", "The battle starts now"), new Shortcut("Bigger battle", "battlefield fight 60 3", "60 against 60, better troops"),
                            new Shortcut("Leave", "battlefield leave", "Back to where you were"), GOD)),
            new Guide("vehicles", "Vehicles", TestGuides.WAR, "0.42.0", "Build a vehicle from parts on the Workshop's pad and drive it.",
                    "A town with a Workshop, a Vehicle Workshop to place, and what a cart takes.",
                    List.of(step("Hold the Vehicle Workshop, then place it on your town's land and use it.", "An outline shows its pad, 9 by 11 blocks. Then you look at the pad from beside it, with ready vehicles in a row below."),
                            step("Pick the Cart and press Try it. Get off after a while.", "You drive it for a minute at most and pay nothing. Then you are back at the Workshop."),
                            step("Pick the Cart and Change it first. Add a part, then press Build it.", "What it costs leaves your bags. The cart goes up on the pad in four stages, and stands there when it is done."),
                            step("Drive it 30 blocks over road and grass and get out. Pick it under Vehicles in the Workshop and press Tow home.", "It is faster on the road. It is towed home to the pad in 10 seconds, the only place to change or scrap it."),
                            step("Use the Bone Whistle on it.", "One of your town's guards climbs aboard.")),
                    List.of(HALL, STOCK)),

            new Guide("vehicle_wrecks", "Wrecks and mending", TestGuides.WAR, "0.42.0", "A wrecked vehicle keeps its cargo where it lies, and a mallet mends one on the road.",
                    "A town with a wagon wrecked 40 blocks east of the Hall and a damaged one beside it, a Builder's Mallet, a compass and an Atlas.",
                    List.of(step("Hold the compass and turn round.", "A strip at the top of the screen has a mark for the wreck. Look at it to read its name and how far it is."),
                            step("Open the Atlas and point at the broken wheel.", "It says whose wreck it is and how many days it stays."),
                            step("Walk to the wreck and use it. Take the wheat, and try to put something in.", "It lies on its side with parts gone. Things come out, but nothing goes in."),
                            step("Take everything out and close it.", "The wreck is gone within a second."),
                            step("Use the Builder's Mallet on the damaged wagon until it is whole, then once more.", "Each use takes some of what it is made of and mends a tenth. On a whole one it reads its plate.")),
                    List.of(HALL)),

            new Guide("own_vehicles", "Vehicles of your own", TestGuides.WAR, "0.43.0", "A Field Workshop builds vehicles that are yours and not your town's.",
                    "A town with a rover of your own beside the Hall, a Field Workshop to place, and what a cart takes.",
                    List.of(step("Hold the Field Workshop and place it on clear ground, then use it.", "An outline shows its pad. You look at the pad as at a Vehicle Workshop, which says that you have 1 of 2 vehicles."),
                            step("Pick the Cart and Change it first. Look for the weapons.", "They are greyed, and a line says that a vehicle of your own can't carry them."),
                            step("Build the Cart, then open the Yard again and try to build one more.", "It says that you have 2 of 2."),
                            step("With a second player, not of your team or town, use the rover and strike it.", "A line says whose it is. They can't open it, drive it or hurt it.")),
                    List.of(HALL, STOCK)),

            new Guide("hauling", "Hauling", TestGuides.WAR, "0.43.0", "Loading posts fill and empty a vehicle, and a crew runs between two of them.",
                    "A town with a cart that a guard crews, a post that fills holds from a chest of wheat beside it, and a post with an empty chest 40 blocks off.",
                    List.of(step("Look at the post beside the cart and wait.", "Its arrow points up. The wheat goes into the cart's hold, a stack every half second."),
                            step("Use the post with an empty hand, then again.", "The arrow turns down and the wheat comes back out. Then it fills the cart again. A line says what it does."),
                            step("Use the post with wheat in your hand, then sneak and use it with empty hands.", "It says that it moves only wheat, then anything."),
                            step("Use the Bone Whistle on the cart and pick Run between two loading posts, then each post.", "The cart drives to the far post."),
                            step("Follow it, and wait by the far post.", "It empties there and goes back for more.")),
                    List.of(HALL)),

            new Guide("farm_vehicles", "Farm and animals", TestGuides.WAR, "0.43.0", "Vehicles that reap and sow, fell trees and carry animals.",
                    "Three wagons of your own: a farm wagon before a ripe field, a stock wagon by two cows, and a logging wagon before an oak.",
                    List.of(step("Board the farm wagon, tap jump and drive through the wheat.", "It cuts a strip 3 wide and plants it again. The reel turns."),
                            step("Sneak and use the wagon, then drive out over the grass.", "The wheat is in its hold. Behind it the grass is tilled and sown."),
                            step("Board the stock wagon, stop by the cows and tap jump.", "Both get in, and you see them stand in the pen."),
                            step("Drive a little way, stop and tap jump.", "The cows walk out behind it."),
                            step("Board the logging wagon, tap jump and drive at the oak.", "It saws, the tree falls and the logs are in its hold.")),
                    List.of(HALL)),

            new Guide("road_vehicles", "Roads and comfort", TestGuides.WAR, "0.43.0", "Vehicles that lay roads, and ones to live in on the way.",
                    "Two wagons of your own at dusk: a caravan, and a road wagon before a ditch 6 blocks wide.",
                    List.of(step("Board the caravan, hold the power key (N) and pick Sleep aboard.", "You lie in the bunk, still aboard, and wake there in the morning."),
                            step("Hold the power key and pick Cook.", "Raw iron cooks over coal, and goes on while you drive."),
                            step("Hold the power key and pick Craft.", "A crafting table opens."),
                            step("Board the road wagon, tap jump and drive at the ditch.", "Stone bricks lie 3 wide behind it. Planks lie over the ditch before its wheels.")),
                    List.of(HALL)),

            new Guide("first_flights", "First flights", SPACE, NEXT, "Take off, and learn to fly over your own town.",
                    "A town with a Launch Pad, and a Dart on it with a full tank. You stand beside it.",
                    List.of(step("Step into the ship and hold jump.", "It lifts off, and the line at the top shows the first step of flight school."),
                            step("Fly through the marks of light.", "Each goes out as you pass, and the line counts them."),
                            step("Do the next steps that the line gives you.", "Each tool you need is on your ship already, and the line says what to do with it."),
                            step("Land beside the pad and get out.", "The ship slows down by itself and stands level.")),
                    List.of(PAD, TANK, GOD)),
            new Guide("ship_inside", "Inside your ship", SPACE, NEXT, "Rooms you can walk about in, even in flight.",
                    "Your ship on its pad, and you beside it with a chest and a torch.",
                    List.of(step("Use the ship's bay door.", "You stand inside, in rooms that follow the ship's design."),
                            step("Put the chest and the torch down, then try to break a wall.", "Your blocks stay. The wall doesn't break."),
                            step("Use the helm in the cockpit and take off.", "You fly the ship."),
                            step("High up, press the key to get up from your seat.", "You are inside again while the ship is in the air, and your blocks are where you put them.")),
                    List.of(PAD, TANK)),
            new Guide("shipyard", "Shipyard", SPACE, NEXT, "Build your own ship from modules.",
                    "Your ship on its pad, and you beside it.",
                    List.of(step("Use the Launch Pad and open the Shipyard.", "Your ship stands there, with a list of modules and its numbers."),
                            step("Press a module, then click a gold face.", "It joins the ship, and the numbers that change are shown before and after."),
                            step("Take the landing gear off.", "A red line in the flight check says what is wrong, and you can't build."),
                            step("Press Fix or put it back, then close without building.", "The red line is gone, and your ship is as it was.")),
                    List.of(PAD, new Shortcut("All drives", "space unlock", "The better drives, the Ark and the Ward shield"))),
            new Guide("warps", "Space and warps", SPACE, NEXT, "Leave the sky, cross space and warp to another star.",
                    "Your ship on its pad with a full tank, every drive and the stars around you charted.",
                    List.of(step("Fly straight up past the clouds.", "At a height of 320 you are in space, with your planet below you."),
                            step("In the pilot's seat, press the galaxy map key.", "The map opens on your star and its planets."),
                            step("Press Galaxy, pick a star inside the circle and warp there.", "It takes ten seconds, then you are at that star."),
                            step("Fly into the air of a planet there.", "You come down over its land. A mark shows where you will land.")),
                    List.of(PAD, TANK, HOME, new Shortcut("Chart stars", "space galaxy reveal 60", "Every star within 60"))),
            new Guide("planet", "Exploring a planet", SPACE, NEXT, "What is on another world, and what its air does to you.",
                    "You on Hush, on foot, with a Survey Lens and a Turtle Shell to wear against the thin air.",
                    List.of(step("Walk about with the Turtle Shell on, then take it off.", "Without it a mark over your hunger bar fills up. When it is full it hurts."),
                            step("Look at a wild creature and use the Survey Lens.", "Its kind is written into the journal's Planets page, and the first pays DNA."),
                            step("Use the lens on nothing.", "It points to the planet's Waymark, and says how far."),
                            step("Jump, and drop from a high place.", "You jump higher and fall more slowly than at home.")),
                    List.of(HOME, GOD, HEAL, new Shortcut("Its apex", "test boss hush", "The apex of Hush"))),
            new Guide("colony", "Colonies", SPACE, NEXT, "A second home for your town, and a planet you make green.",
                    "You on Hush with an Outpost Kit and a Turtle Shell, and a ship at home.",
                    List.of(step("Use the Outpost Kit on level ground.", "An Outpost block stands there, with plots round it. A message says your colony is founded."),
                            step("Use the Outpost block.", "It shows the colony's plots, goods, cargo and the planet's level."),
                            step("Press Living planet, then look about.", "The ground turns green round the colony, and the air no longer hurts you."),
                            step("Press Colony raid and stay close.", "Raiders come down and shoot at the buildings, and a message says how it ended.")),
                    List.of(new Shortcut("Living planet", "test climate 3", "Brings this planet to its best level"), new Shortcut("Barren planet", "test climate 0", "Brings this planet to its worst level"),
                            new Shortcut("Colony raid", "space climate threat raid", "Stand by your colony"), new Shortcut("Its next dawn", "space climate dawn 1", "One dawn for this planet and its colonies"), HOME, GOD)),
            new Guide("empires", "Empires", SPACE, NEXT, "Talk, trade and make friends or enemies among the stars.",
                    "A town with a ship. An empire is on the line as soon as you start.",
                    List.of(step("Greet them: friendly, proud or plain.", "They answer in their own way, and their mood shows in how they stand."),
                            step("Open Ask, and ask about their people.", "They tell you what they honour and what they won't forgive."),
                            step("Hold the mouse over the meter under them.", "It shows how you stand, and why."),
                            step("Open Trade and Diplomacy.", "What you can't do from here is dim, and says that it takes a visit.")),
                    List.of(new Shortcut("Hail again", "test go empire", "The same empire on the line"), PAD, DAWN)),
            new Guide("corsairs", "Corsairs", SPACE, NEXT, "A fight between ships.",
                    "Your ship on its pad with a full tank. Get in and climb before you press Two Corsairs.",
                    List.of(step("Take off, then press Two Corsairs.", "Two ships come at you, and a warning says so."),
                            step("Pick a weapon on the tool belt and hold attack at one.", "A panel shows its shield, then its hull. The white cross is where your shots land."),
                            step("Destroy one.", "It breaks up, and sometimes leaves loot."),
                            step("Let them hit you until your hull is gone.", "Your ship is crippled and never destroyed. You are offered a tow home.")),
                    List.of(new Shortcut("Two Corsairs", "space corsairs 2", "They attack you now"), new Shortcut("Five Corsairs", "space corsairs 5", "They attack you now"), TANK, PAD, GOD, CLEAR)));
}
