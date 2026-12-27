package dev.primordia.core.debug;

import dev.primordia.core.debug.TestGuides.Guide;
import dev.primordia.core.debug.TestGuides.Shortcut;

import java.util.List;

import static dev.primordia.core.debug.TestGuides.CLEAR;
import static dev.primordia.core.debug.TestGuides.DAWN;
import static dev.primordia.core.debug.TestGuides.GOD;
import static dev.primordia.core.debug.TestGuides.HEAL;
import static dev.primordia.core.debug.TestGuides.NIGHT;
import static dev.primordia.core.debug.TestGuides.step;

/** What to test before there is a town: your creature, the Nest and pack, and the tribe. Set up in {@code debug.EarlyTests}. */
final class EarlyGuides {
    private EarlyGuides() {}

    private static final String BODY = "Your creature", NEST = "Nest and pack";
    private static final String NEXT = "0.42.0";

    private static final Shortcut DNA = new Shortcut("1,000 DNA", "dna add 1000", "DNA to spend in the editor");

    static final List<Guide> ALL = List.of(
            new Guide("hatching", "Hatching", BODY, NEXT, "The first minute of a new game: place a Nest and become a creature.",
                    "A new player's body, a Nest to place and some food. Only before you have a tribe.",
                    List.of(step("Place the Nest and use it.", "You hatch as a small creature. The Nest is your home from then on."),
                            step("Eat the bread, then the raw meat.", "What suits your mouth fills you up. The wrong food barely does, and makes you sick."),
                            step("Use the Nest with food in your hand.", "The food goes into its store."),
                            step("Look at the line at the top of the screen.", "It says your next goal, in words a new player understands.")),
                    List.of(DNA, NIGHT, DAWN)),
            new Guide("tide_pool", "Tide Pool", BODY, NEXT, "The start in the sea, as a tiny swimmer.",
                    "A Spawnling in a pool, with DNA for swim parts. Only before you have a tribe.",
                    List.of(step("Swim to the bits of food in the water and eat them.", "You grow, and each growth step pays DNA and opens new swim parts."),
                            step("Sprint and swim into a Glimmerfry with your mouth first.", "You bite it without a click, and it dies in one bite."),
                            step("Press the social stance key to call a mate, then swim to it.", "The Swim Editor opens. You can put a new part on."),
                            step("Climb out of the water while you are still small.", "You dry out, and are washed back to the pool."),
                            step("At full size, climb onto dry ground and hold sneak. Or press Crawl ashore.", "You come ashore as a creature with legs and the mouth your meals chose.")),
                    List.of(DNA, new Shortcut("Crawl ashore", "test stage creature", "Ends the Tide Pool at once, as a creature on land"))),
            new Guide("editor", "Body editor", BODY, NEXT, "Shape your body, add parts, paint it and try it out.",
                    "A Nest beside you, every part unlocked and 1,000 DNA.",
                    List.of(step("Use the Nest and open the editor. Hold the mouse over a part, then add it.", "The stat bars show what it would change, then the part sits on the body."),
                            step("Drag the part along the body, and scroll to resize it.", "It follows the mouse and stays joined to the body."),
                            step("Open Paint and hold the mouse over a colour scheme.", "Your creature wears it until you move away. A click keeps it."),
                            step("Open Test and walk about.", "The new body walks, and its moves work. No DNA is spent yet."),
                            step("Save, and look at yourself in third person.", "The DNA for each new part is gone, and you look as you did in the editor.")),
                    List.of(new Shortcut("Open the editor", "edit", "Opens it without a Nest"), DNA)),
            new Guide("friends", "Making friends", BODY, NEXT, "Win a wild creature over with displays and food.",
                    "Three wild creatures of one kind beside you.",
                    List.of(step("Sneak up to one and press the social stance key.", "Your ability keys become displays, and it shows what it wants."),
                            step("Answer with the display or food it asks for.", "Its rapport fills. A wrong answer doesn't fill it."),
                            step("Keep answering until the rapport is full.", "It is your friend: it follows you, and stands on the left of your screen."),
                            step("Hit one of the others.", "Their kind likes you less, and the herd turns on you or runs.")),
                    List.of(new Shortcut("Another herd", "test herd", "Three more wild creatures beside you"), HEAL, GOD, CLEAR)),
            new Guide("fighting", "Fighting", BODY, NEXT, "Dodge, brace, parry and stagger.",
                    "You at evolution level 3 beside your Nest, and an alpha in front of you.",
                    List.of(step("Wait for its head to glint, then tap the evade key.", "You sidestep, and its blow goes through you."),
                            step("Hold the evade key just as a white glint strikes.", "You parry: no damage, and it is wide open for a moment."),
                            step("Hit it until its stagger bar is full.", "It falls over, stunned, and takes more from your hits."),
                            step("Bring it to half health.", "It calls its herd to help.")),
                    List.of(new Shortcut("Another alpha", "test boss alpha", "A herd's leader from this biome"), HEAL, GOD, CLEAR)),
            new Guide("apex", "The apex", BODY, NEXT, "The boss at the end of the Creature stage.",
                    "You at evolution level 5 with three companions, and the badlands apex in front of you.",
                    List.of(step("Look at it.", "It has a health bar and a stagger bar, and you see how you and your pack compare."),
                            step("Dodge a big move, then hit it while it pants.", "Its hide stops most of a hit, but not while it pants with its head down."),
                            step("Fight on until it roars.", "Everyone is thrown back, the stagger bar empties, and it fights differently from then on."),
                            step("Beat it.", "You get DNA and two part samples, and a message says the Creature stage is done.")),
                    List.of(new Shortcut("Jungle apex", "test boss jungle", "The apex of the jungle"), new Shortcut("Snowy apex", "test boss snowy", "The apex of the snowy peaks"), new Shortcut("Sea apex", "test boss reef", "The apex of the open sea. Be in deep water first"),
                            HEAL, GOD, CLEAR)),
            new Guide("land_apexes", "Apexes of other lands", BODY, NEXT, "Every kind of land has an apex of its own, with its own attacks.",
                    "You at evolution level 5 with three companions, and the desert apex in front of you.",
                    List.of(step("Step aside when its sting hangs over you.", "It sticks in the ground, and the apex is open for two seconds."),
                            step("Bring in the forest apex, and stand in the gap of each row of roots.", "The roots go past you on both sides."),
                            step("Wear it down until it bows its head, then hit the saplings round it.", "Each one comes up in a single hit. Those left standing heal it."),
                            step("Bring in the swamp apex, and strike at its bubbles before they reach you.", "They burst without hurting anyone.")),
                    List.of(new Shortcut("Desert apex", "test boss desert", "The apex of the desert"), new Shortcut("Forest apex", "test boss forest", "The apex of the forest"),
                            new Shortcut("Swamp apex", "test boss swamp", "The apex of the swamp"), HEAL, GOD, CLEAR)),
            new Guide("giants", "Giants", BODY, NEXT, "A huge creature that wanders in and roams for days.",
                    "A giant near you, and three companions.",
                    List.of(step("Stand still near it, then sneak past it.", "The ground shakes as it walks. It doesn't notice you while you sneak."),
                            step("Hit it, and shoot at it or run far off.", "It comes after you, and throws earth at whoever stays far away."),
                            step("Fill its stagger bar, and bring it to half health.", "It falls over. After that it roars, and its stomp lands twice."),
                            step("Beat it.", "It leaves DNA, a part sample and bones.")),
                    List.of(new Shortcut("Another giant", "test boss giant", "A roaming giant. In deep water a drifting one, in a high cave a burrowing one"), HEAL, GOD, CLEAR)),
            new Guide("wild_events", "Wild events", BODY, NEXT, "The shows the wild puts on: hunters, falling stars, a ship that takes a creature.",
                    "Night, and wild creatures beside you. Each shortcut starts an event, if the land suits it.",
                    List.of(step("Press Night Lurker, away from any Nest.", "A warning first. Then eyes in the dark, a growl and a big hunter. Torchlight holds it off."),
                            step("Press Falling stars.", "Rings on the ground show where they land. Each leaves a shard to break for DNA."),
                            step("Press Ship.", "A ship lifts one creature of the herd. Hit the ship and it lets go."),
                            step("Press Hunters.", "Howls from two sides, then hunters from both.")),
                    List.of(new Shortcut("Night Lurker", "test event night_lurker", "Night only, away from Nests and light"), new Shortcut("Falling stars", "test event starfall", "A clear night only"),
                            new Shortcut("Ship", "test event visitors", "Needs a wild herd near you"), new Shortcut("Hunters", "test event creature_attack", "In the open only"), NIGHT, GOD)),

            new Guide("nest", "The Nest", NEST, NEXT, "Your home: food, beds, jobs and its next level.",
                    "A level 3 Nest full of food, with a bed for each of the creatures that live in it.",
                    List.of(step("Use the Nest.", "You see who lives there, how much food there is and what the next level needs."),
                            step("Open Work and give one creature another job.", "It goes off to do that job."),
                            step("Press Next dawn.", "Each worker has eaten, and the store has less food and more of what they gathered."),
                            step("Press Empty its food, then Next dawn.", "The Nest says that they went hungry, and work slows down.")),
                    List.of(DAWN, new Shortcut("Fill its food", "test food 200", "200 food"), new Shortcut("Empty its food", "test food 0", "No food"), new Shortcut("Level 5", "test nest 5", "The same Nest at level 5"))),
            new Guide("pack", "Pack and orders", NEST, NEXT, "Creatures that follow you, and the whistle that tells them what to do.",
                    "Three companions, a Bone Whistle, and an alpha to call when you are ready.",
                    List.of(step("Hold the Bone Whistle and use it, then use it again.", "Each use gives the next order, and the word on each companion's card changes."),
                            step("Order them to stay, then walk 30 blocks away and back.", "They wait where you left them."),
                            step("Press Alpha. In the fight hold the order wheel's key and pick Focus.", "They all go for the one you look at."),
                            step("Hold the key again and pick Fall back.", "They leave the fight and come to you.")),
                    List.of(new Shortcut("Alpha", "test boss alpha", "Something to fight"), HEAL, GOD, CLEAR)),
            new Guide("eggs", "Eggs and young", NEST, NEXT, "Two companions of a kind lay an egg, and their young takes after both.",
                    "Four grown companions of one kind, and food they eat.",
                    List.of(step("Crouch and feed one companion, then another.", "Hearts show over both. They walk to each other."),
                            step("Wait a few seconds.", "They lay an egg, sometimes two or three."),
                            step("Look at the egg, then press Next dawn until it hatches.", "It says how long is left. A small creature comes out that looks like its parents.")),
                    List.of(DAWN, CLEAR)),
            new Guide("nest_raid", "Nest raids", NEST, NEXT, "Wild creatures come for your Nest's food.",
                    "A level 3 Nest with creatures living in it, and a raid that comes in a few seconds.",
                    List.of(step("Stay by the Nest.", "A warning says who is coming, and they come from outside for the food."),
                            step("Watch the creatures that live there.", "The guards among them fight the raiders."),
                            step("Beat the raiders.", "A message says the raid is over and what was lost.")),
                    List.of(new Shortcut("Another raid", "test raid nest", "A raid on your nearest Nest"), HEAL, GOD, CLEAR)),

            new Guide("found_tribe", "Founding a tribe", TestGuides.TRIBE, NEXT, "The step from one creature to a people.",
                    "The Creature stage done, DNA to found with, a Nest and a Totem to place. Only without a tribe.",
                    List.of(step("Place the Nest, if you have none here, then the Totem on top of it.", "The Nest becomes the foot of the Totem."),
                            step("Use the Totem, name your tribe and found it.", "300 DNA are gone, and a message welcomes the tribe."),
                            step("Wait a few seconds by the Totem.", "Your first kin come out, with your own body.")),
                    List.of(DNA, DAWN)),
            new Guide("kin", "Kin, jobs and huts", TestGuides.TRIBE, NEXT, "Your kin work, eat, sleep and build.",
                    "A tribe with food, wood and stone in reach. You stand at its Totem.",
                    List.of(step("Use the Totem and open Jobs. Press + beside a job.", "One more of your kin takes that job, and goes off to do it."),
                            step("Plan a hut on the Totem's screen, then place its stake on your land.", "Builders raise it block by block. Press Finish builds to skip the wait."),
                            step("Press Night.", "They gather at the fire at dusk, then go to sleep. Guards keep watch."),
                            step("Press Next dawn.", "Everybody has eaten, and the store has less food.")),
                    List.of(new Shortcut("Fill the food", "stock food 500", "Food for the tribe"), new Shortcut("Finish builds", "finish", "Everything being built within 64 blocks"), NIGHT, DAWN)),
            new Guide("rivals", "Rival tribes", TestGuides.TRIBE, NEXT, "Win five tribes by music, trade or force.",
                    "All five rivals settled, and you near the camp of the closest with instruments and food. It takes a moment to build.",
                    List.of(step("Walk into the camp and use the chief with an empty hand.", "A talk opens. You can ask who they are and what they want."),
                            step("Use their Totem with the food in your hand.", "They like you more. The number changes on the Totem's screen."),
                            step("Use their Totem with the Hide Drum.", "The chief plays a beat and you play it back. The first song begins with three slow lessons."),
                            step("Hit the chief.", "It fights back as a champion, its guards join in, and none of them leaves the camp.")),
                    List.of(HEAL, GOD, DAWN, new Shortcut("Raid on you", "test raid tribe", "A rival tribe raids your village"), CLEAR)));
}
