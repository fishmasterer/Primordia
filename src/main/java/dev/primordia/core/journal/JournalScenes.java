package dev.primordia.core.journal;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * The How-to tab's short scenes (0.17.5), after Create's Ponder: each guide page gets 3 or 4 steps that play on a
 * strip of ground in the journal, with your own creature, a wild one or your kin, the items involved, and the key or
 * display to use, plus one caption per step. The page's paragraphs stay one click away ("Read").
 *
 * <p>Pure data: the screen places each {@link Prop} at its {@link Spot} and slides an actor that moves between steps.
 * Captions may hold {@code [key:name]} tokens, resolved like the guide's.
 */
public final class JournalScenes {
    private JournalScenes() {}

    /** Where a prop stands in the scene: on the ground at the left, middle or right, or floating above one. */
    public enum Spot { LEFT, MID, RIGHT, ABOVE_LEFT, ABOVE_MID, ABOVE_RIGHT }

    /**
     * What a prop is. YOU, WILD and KIN are creatures (yours, a wild one, your kin, who share your body). ITEM is an
     * item or block id ("primordia:nest"). GLYPH is a Tidepool sprite ("display_dance"). KEY is a key token
     * ("stance"). BAR is a rapport-style bar filled to {@code id} (0 to 1).
     */
    public enum Kind { YOU, WILD, KIN, ITEM, GLYPH, KEY, BAR }

    public record Prop(Kind kind, String id, Spot spot) {}

    public record Step(String caption, String sub, List<Prop> props) {
        public Step {
            props = List.copyOf(props);
        }
    }

    public record Scene(String page, List<Step> steps) {
        public Scene {
            steps = List.copyOf(steps);
        }
    }

    private static Prop you(Spot s) { return new Prop(Kind.YOU, "", s); }
    private static Prop wild(Spot s) { return new Prop(Kind.WILD, "", s); }
    private static Prop kin(Spot s) { return new Prop(Kind.KIN, "", s); }
    private static Prop item(String id, Spot s) { return new Prop(Kind.ITEM, id, s); }
    private static Prop glyph(String id, Spot s) { return new Prop(Kind.GLYPH, id, s); }
    private static Prop key(String id, Spot s) { return new Prop(Kind.KEY, id, s); }
    private static Prop bar(double fill, Spot s) { return new Prop(Kind.BAR, String.valueOf(fill), s); }

    private static Step step(String caption, String sub, Prop... props) { return new Step(caption, sub, List.of(props)); }

    public static final List<Scene> SCENES = List.of(
            new Scene("start_here", List.of(
                    step("You start small.", "In the sea or on land.", item("primordia:nest", Spot.LEFT), you(Spot.MID)),
                    step("Earn DNA, change your body.", "Every part does something.", you(Spot.LEFT), glyph("gem_dna", Spot.ABOVE_LEFT), glyph("nest_evolve", Spot.ABOVE_RIGHT)),
                    step("Found a tribe, then a town.", "Your friends come with you.", you(Spot.LEFT), item("primordia:totem", Spot.MID), kin(Spot.RIGHT)),
                    step("Then fly to other worlds.", "And light the Kiln.", you(Spot.LEFT), item("primordia:launch_pad", Spot.RIGHT)))),
            new Scene("first_day", List.of(
                    step("Craft a Nest.", "2 seeds from grass and 2 sticks.", item("minecraft:wheat_seeds", Spot.LEFT), item("minecraft:stick", Spot.MID), item("primordia:nest", Spot.RIGHT)),
                    step("Right-click it to hatch.", "In the sea or on land.", you(Spot.LEFT), item("primordia:nest", Spot.MID)),
                    step("Eat, and make a friend.", "[key:stance] turns the social stance on.", you(Spot.LEFT), key("stance", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Change your body.", "At the Nest, for DNA.", item("primordia:nest", Spot.LEFT), you(Spot.MID), glyph("gem_dna", Spot.ABOVE_MID)))),
            new Scene("keys", List.of(
                    step("[key:journal] is this journal.", "Type in it to search all of it.", you(Spot.LEFT), key("journal", Spot.MID)),
                    step("[key:stance] to make friends.", "Then the ability keys are displays.", you(Spot.LEFT), key("stance", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("[key:evade] when something strikes.", "Tap to step aside, hold to brace.", you(Spot.LEFT), key("evade", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Hold [key:orders] to give orders.", "With a Bone Whistle, or in a fight.", you(Spot.LEFT), key("orders", Spot.ABOVE_MID), kin(Spot.RIGHT)))),
            new Scene("screen", List.of(
                    step("The top line is your goal.", "What to do next.", you(Spot.MID), glyph("gem_dna", Spot.ABOVE_MID)),
                    step("Your evolution level and DNA.", "Left of the hotbar.", you(Spot.LEFT), glyph("gem_dna", Spot.ABOVE_LEFT), bar(0.6, Spot.ABOVE_RIGHT)),
                    step("Look at a creature.", "A card says who it is.", you(Spot.LEFT), wild(Spot.RIGHT), bar(0.8, Spot.ABOVE_RIGHT)))),
            new Scene("stuck", List.of(
                    step("You wake at your Nest.", "Same body, same DNA.", item("primordia:nest", Spot.MID), you(Spot.LEFT)),
                    step("Fetch your things.", "They lie where you fell.", you(Spot.LEFT), item("minecraft:chest", Spot.RIGHT)),
                    step("Lost? Follow the scent.", "It leads to your goal.", you(Spot.LEFT), item("primordia:goal_scent", Spot.ABOVE_MID)))),
            new Scene("friends", List.of(
                    step("Sneak and right-click them.", "With an empty hand.", you(Spot.LEFT), key("sneak", Spot.ABOVE_LEFT), kin(Spot.RIGHT)),
                    step("They do it back.", "Now you are a team.", kin(Spot.LEFT), key("sneak", Spot.ABOVE_LEFT), you(Spot.RIGHT)),
                    step("Their tribe is yours too.", "You need no Totem.", you(Spot.LEFT), item("primordia:totem", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("trying", List.of(
                    step("Make a world with cheats on.", "Then press [key:testmenu].", you(Spot.LEFT), key("testmenu", Spot.MID)),
                    step("Pick a test.", "Start this test takes you there.", you(Spot.LEFT), item("minecraft:writable_book", Spot.MID)),
                    step("Do what the card says.", "The blue line should happen.", you(Spot.LEFT), item("minecraft:compass", Spot.ABOVE_MID), wild(Spot.RIGHT)))),
            new Scene("ask_creature", List.of(
                    step("Check what you can eat.", "The icon by the hunger bar.", you(Spot.LEFT), item("minecraft:sweet_berries", Spot.MID), item("minecraft:beef", Spot.RIGHT)),
                    step("Friends wait at the Nest.", "If your pack is full.", item("primordia:nest", Spot.LEFT), wild(Spot.RIGHT), key("sneak", Spot.ABOVE_LEFT)),
                    step("New things pay best.", "A first is worth the most DNA.", you(Spot.LEFT), glyph("gem_dna", Spot.ABOVE_MID), wild(Spot.RIGHT)))),
            new Scene("ask_tribe", List.of(
                    step("Join a team, join its tribe.", "No Totem needed.", you(Spot.LEFT), kin(Spot.MID), item("primordia:totem", Spot.RIGHT)),
                    step("Keep the Totem stocked.", "Hungry kin leave.", item("primordia:totem", Spot.LEFT), item("minecraft:bread", Spot.MID), kin(Spot.RIGHT)),
                    step("Win five rivals, reach 14.", "Then you can found a town.", kin(Spot.LEFT), you(Spot.MID), wild(Spot.RIGHT)))),
            new Scene("ask_town", List.of(
                    step("A gate half done?", "Citizens are still at work.", kin(Spot.LEFT), item("minecraft:stone_bricks", Spot.MID), item("minecraft:oak_stairs", Spot.ABOVE_MID)),
                    step("Stay near for a while.", "They build while you are close.", you(Spot.LEFT), kin(Spot.MID), item("minecraft:stone_bricks", Spot.RIGHT)),
                    step("Look at Needs you.", "The Hall says what is missing.", you(Spot.LEFT), item("primordia:town_hall", Spot.RIGHT)))),
            new Scene("ask_rivals", List.of(
                    step("A raid takes some goods.", "Never the town itself.", wild(Spot.LEFT), item("minecraft:chest", Spot.MID), kin(Spot.RIGHT)),
                    step("Man your posts.", "Or meet them on the road.", you(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)),
                    step("Or make peace.", "Gifts and trade cool them down.", you(Spot.LEFT), item("primordia:gift_bundle", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("ask_army", List.of(
                    step("Build a Barracks.", "It holds 50 troops.", item("minecraft:smithing_table", Spot.LEFT), kin(Spot.MID), kin(Spot.RIGHT)),
                    step("Press [key:party].", "Move troops to your party.", you(Spot.LEFT), kin(Spot.MID), key("party", Spot.ABOVE_LEFT)),
                    step("Meet a hostile army.", "Fight, scare it off or leave.", you(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)))),
            new Scene("ask_space", List.of(
                    step("Craft a Launch Pad.", "From the Star Core.", item("primordia:star_core", Spot.LEFT), item("primordia:launch_pad", Spot.RIGHT)),
                    step("Climb to y 320.", "Then you are in space.", you(Spot.LEFT), key("jump", Spot.ABOVE_MID), bar(1.0, Spot.ABOVE_RIGHT)),
                    step("Lost your ship?", "Use the pad to call it.", you(Spot.LEFT), item("primordia:launch_pad", Spot.RIGHT)))),
            new Scene("tidepool_grow", List.of(
                    step("Eat plants or meat.", "Kelp and seagrass, or fish and micro-swimmers.", you(Spot.LEFT), item("minecraft:kelp", Spot.MID), item("minecraft:cod", Spot.RIGHT)),
                    step("Every bite grows you.", "Five steps to full size.", you(Spot.MID), bar(0.6, Spot.ABOVE_MID)),
                    step("Each step pays DNA.", "Call a mate with [key:stance] to try new parts.", you(Spot.LEFT), glyph("gem_dna", Spot.ABOVE_LEFT), key("stance", Spot.RIGHT)),
                    step("Your meals pick your mouth.", "Mostly plants, mostly meat, or a mix.", you(Spot.MID), item("minecraft:seagrass", Spot.ABOVE_LEFT), item("minecraft:salmon", Spot.ABOVE_RIGHT)))),
            new Scene("tidepool_ashore", List.of(
                    step("Grow to full size.", "All five growth steps.", you(Spot.LEFT), bar(1.0, Spot.ABOVE_LEFT)),
                    step("Climb onto dry ground.", "Hold [key:sneak] there.", you(Spot.MID), item("minecraft:sand", Spot.RIGHT), key("sneak", Spot.ABOVE_MID)),
                    step("You crawl ashore.", "Legs, a land mouth and 60 DNA.", you(Spot.RIGHT), glyph("gem_dna", Spot.ABOVE_RIGHT)))),
            new Scene("nest", List.of(
                    step("Break grass for seeds.", "You need 2 seeds and 2 sticks.", item("minecraft:short_grass", Spot.MID), item("minecraft:wheat_seeds", Spot.ABOVE_MID)),
                    step("Craft a Nest and place it.", "2 sticks and 2 seeds make one.", item("minecraft:stick", Spot.LEFT), item("minecraft:wheat_seeds", Spot.MID), item("primordia:nest", Spot.RIGHT)),
                    step("Right-click it to hatch.", "You come out as your creature.", item("primordia:nest", Spot.MID), you(Spot.LEFT)),
                    step("It is your home.", "You respawn here. Feed its store with food.", item("primordia:nest", Spot.MID), you(Spot.RIGHT), item("minecraft:apple", Spot.ABOVE_MID)))),
            new Scene("editor", List.of(
                    step("Earn DNA.", "Hunt, eat right, explore, dig fossils, befriend.", you(Spot.LEFT), glyph("gem_dna", Spot.ABOVE_LEFT)),
                    step("Right-click your Nest.", "The editor opens.", you(Spot.LEFT), item("primordia:nest", Spot.MID)),
                    step("Add and paint parts, then save.", "Each new part costs DNA.", you(Spot.MID), glyph("nest_evolve", Spot.ABOVE_MID)),
                    step("Find locked parts.", "Fossils and samples. Your Journal says where, under Parts.", item("primordia:fossil", Spot.LEFT), item("primordia:genetic_sample", Spot.RIGHT), you(Spot.MID)))),
            new Scene("diet", List.of(
                    step("Your mouth sets your diet.", "Plants, meat, or both for omnivores.", you(Spot.LEFT), item("minecraft:sweet_berries", Spot.MID), item("minecraft:beef", Spot.RIGHT)),
                    step("Eat the right food.", "It fills you up and pays DNA.", you(Spot.LEFT), item("minecraft:sweet_berries", Spot.MID), glyph("gem_dna", Spot.ABOVE_LEFT)),
                    step("Herbivores can graze.", "Sneak close to a plant-eating herd.", you(Spot.LEFT), wild(Spot.RIGHT), key("sneak", Spot.ABOVE_LEFT)),
                    step("Stay a while.", "The herd takes you in as a friend.", you(Spot.MID), wild(Spot.RIGHT), bar(0.8, Spot.ABOVE_RIGHT)))),
            new Scene("elements", List.of(
                    step("Water is hard on a land body.", "Your breath lasts 30 seconds, or 2 minutes with fins.", you(Spot.LEFT), item("minecraft:water_bucket", Spot.RIGHT), bar(0.4, Spot.ABOVE_LEFT)),
                    step("Grow Gill slits.", "You stay under for good, and still live on land.", you(Spot.LEFT), item("minecraft:water_bucket", Spot.RIGHT), glyph("gem_dna", Spot.ABOVE_LEFT)),
                    step("The dark hides hunters.", "Any light helps. So do eyes for the night.", you(Spot.LEFT), item("minecraft:torch", Spot.MID), wild(Spot.RIGHT)),
                    step("Find the parts.", "Fossils in the sea, on shores, in swamps and caves.", you(Spot.LEFT), item("primordia:fossil", Spot.MID), item("primordia:genetic_sample", Spot.ABOVE_MID)))),
            new Scene("sea", List.of(
                    step("Bite what grows.", "Kelp, seagrass and sea pickles, with an empty hand.", you(Spot.LEFT), item("minecraft:kelp", Spot.MID), item("minecraft:sea_pickle", Spot.RIGHT)),
                    step("Crack a Shell Bed.", "A mouth that bites gets the meat.", you(Spot.LEFT), item("primordia:shell_bed", Spot.MID), item("primordia:shell_meat", Spot.ABOVE_MID)),
                    step("A school balls up.", "Go for one at its edge.", you(Spot.LEFT), wild(Spot.MID), wild(Spot.RIGHT)))),
            new Scene("caves", List.of(
                    step("Eat what grows in the dark.", "Gardens and fungus, with an empty hand.", you(Spot.LEFT), item("minecraft:mycelium", Spot.MID), item("minecraft:brown_mushroom", Spot.ABOVE_MID)),
                    step("Open a Grub Nest.", "A mouth that bites or a body that digs gets the grubs.", you(Spot.LEFT), item("primordia:grub_nest", Spot.MID), item("primordia:grubs", Spot.ABOVE_MID)),
                    step("Sneak past a blind hunter.", "It hears steps. Stand still and it loses you.", you(Spot.LEFT), wild(Spot.RIGHT), key("sneak", Spot.ABOVE_LEFT)))),
            new Scene("abilities", List.of(
                    step("Parts give abilities.", "Bite, roar, sprint and spit come from parts.", you(Spot.MID), glyph("ability_lunge", Spot.ABOVE_MID)),
                    step("A lunge bites what it hits.", "With a bite part.", you(Spot.LEFT), wild(Spot.RIGHT), key("ability1", Spot.ABOVE_LEFT), glyph("ability_lunge", Spot.ABOVE_MID)),
                    step("A roar.", "Intimidate scares enemies away.", you(Spot.LEFT), wild(Spot.RIGHT), key("ability2", Spot.ABOVE_LEFT), glyph("ability_roar", Spot.ABOVE_MID)),
                    step("See all your moves.", "Hold [key:stance] for the Moves page.", you(Spot.MID), key("stance", Spot.ABOVE_MID)))),
            new Scene("body_work", List.of(
                    step("Hold no tool.", "Claws dig, jaws gnaw, horns break stone.", you(Spot.LEFT), item("minecraft:dirt", Spot.MID), item("minecraft:oak_log", Spot.RIGHT), item("minecraft:cobblestone", Spot.ABOVE_MID)),
                    step("Use a move on a block.", "Jaws fell a tree, horns crack stone, blades reap.", you(Spot.LEFT), glyph("ability_lunge", Spot.ABOVE_LEFT), item("minecraft:oak_log", Spot.MID), item("minecraft:stone", Spot.RIGHT), item("minecraft:wheat", Spot.ABOVE_RIGHT)),
                    step("Graze with an empty hand.", "Hold right-click on grass. It is thin food.", you(Spot.LEFT), item("minecraft:short_grass", Spot.MID), item("minecraft:oak_leaves", Spot.RIGHT)),
                    step("Craft a pickaxe for the rest.", "Gold and diamonds are too hard for a body.", you(Spot.LEFT), item("minecraft:iron_pickaxe", Spot.ABOVE_LEFT), item("minecraft:diamond", Spot.RIGHT)))),
            new Scene("social", List.of(
                    step("Walk up to a wild creature.", "Not too fast: running scares it.", you(Spot.LEFT), wild(Spot.RIGHT)),
                    step("Press [key:stance] for social stance.", "Your ability keys become displays.", you(Spot.MID), wild(Spot.RIGHT), key("stance", Spot.ABOVE_MID), glyph("stance_social", Spot.ABOVE_LEFT)),
                    step("Its body shows its mood.", "A bow asks for a Dance, a song for a Call.", you(Spot.MID), wild(Spot.RIGHT), glyph("display_dance", Spot.ABOVE_RIGHT), key("ability2", Spot.ABOVE_MID)),
                    step("Good answers bring it closer.", "At last it trusts you. Three misses and it leaves.", you(Spot.MID), wild(Spot.RIGHT), bar(0.85, Spot.ABOVE_RIGHT), glyph("rapport", Spot.ABOVE_MID)))),
            new Scene("wild_minds", List.of(
                    step("Sneak, with food in hand.", "It lets you come closest.", you(Spot.LEFT), item("minecraft:sweet_berries", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("It growls? Step back.", "It gives you three seconds.", you(Spot.LEFT), wild(Spot.RIGHT), bar(0.3, Spot.ABOVE_RIGHT)),
                    step("It remembers you.", "Fed ones trust you, hurt ones fear you.", you(Spot.LEFT), item("minecraft:sweet_berries", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("pack", List.of(
                    step("Friends follow you.", "2 at first, up to 5 as you level.", you(Spot.LEFT), wild(Spot.MID), wild(Spot.RIGHT)),
                    step("Give orders with a Bone Whistle.", "Follow, stay, hunt or gather.", you(Spot.LEFT), item("primordia:bone_whistle", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("A full pack waits at the Nest.", "Sneak and right-click the Nest to call one out.", item("primordia:nest", Spot.MID), wild(Spot.RIGHT), you(Spot.LEFT)),
                    step("Revive a downed packmate.", "Feed it within 30 seconds.", you(Spot.LEFT), wild(Spot.RIGHT), item("minecraft:apple", Spot.ABOVE_MID)))),
            new Scene("team", List.of(
                    step("Sneak and right-click a player.", "With an empty hand, to invite them.", you(Spot.LEFT), key("sneak", Spot.ABOVE_LEFT), you(Spot.RIGHT)),
                    step("They do the same to accept.", "Within 60 seconds.", you(Spot.LEFT), glyph("team", Spot.ABOVE_MID), you(Spot.RIGHT)),
                    step("Share a Nest and a pack.", "Your team is in your Journal, under You.", you(Spot.LEFT), item("primordia:nest", Spot.MID), you(Spot.RIGHT), key("journal", Spot.ABOVE_MID)))),
            new Scene("growing", List.of(
                    step("Earn DNA to level up.", "Levels at 500, 1,350, 2,950 and 4,950.", you(Spot.MID), glyph("gem_dna", Spot.ABOVE_MID), bar(0.6, Spot.RIGHT)),
                    step("Go for firsts.", "Meet, impress, defeat, bond, beat the alpha.", you(Spot.LEFT), wild(Spot.RIGHT), glyph("rapport", Spot.ABOVE_RIGHT)),
                    step("Beat a herd's alpha.", "It carries a part from its biome.", you(Spot.LEFT), wild(Spot.MID), item("primordia:genetic_sample", Spot.ABOVE_MID)),
                    step("Sniff your Goal Scent.", "It points roughly to your next goal.", you(Spot.LEFT), item("primordia:goal_scent", Spot.ABOVE_LEFT), glyph("nest_home", Spot.RIGHT)))),
            new Scene("apex", List.of(
                    step("Reach evolution level 5.", "Then find the badlands apex.", you(Spot.MID), glyph("gem_dna", Spot.ABOVE_MID)),
                    step("Dig fossils for the lair map.", "From level 3. The Goal Scent helps too.", you(Spot.LEFT), item("primordia:fossil", Spot.MID), item("minecraft:map", Spot.ABOVE_MID)),
                    step("Fight it, or calm it.", "Calming needs an Ally from its biome.", you(Spot.LEFT), wild(Spot.RIGHT), bar(0.5, Spot.ABOVE_MID)),
                    step("300 DNA and two parts.", "Then the Tribe stage opens.", you(Spot.MID), item("primordia:genetic_sample", Spot.ABOVE_LEFT), item("primordia:totem", Spot.RIGHT)))),
            new Scene("nether", List.of(
                    step("Take a portal to the Nether.", "Optional. Your pack comes too.", you(Spot.LEFT), item("minecraft:obsidian", Spot.MID), wild(Spot.RIGHT)),
                    step("Dig Nether Fossils.", "Heat-adapted parts, found nowhere else.", you(Spot.LEFT), item("primordia:nether_fossil", Spot.MID), item("primordia:genetic_sample", Spot.ABOVE_MID)),
                    step("Eat fungus and wart.", "A Fungal Maw makes them full meals.", you(Spot.LEFT), item("minecraft:crimson_fungus", Spot.MID), item("minecraft:nether_wart", Spot.RIGHT)),
                    step("Face the soul sand apex.", "Its howl slows everything it hits.", you(Spot.LEFT), item("minecraft:bone_block", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("tribe", List.of(
                    step("Gather for a Totem.", "3 stripped logs, 2 bone blocks, 2 feathers.", item("minecraft:stripped_oak_log", Spot.LEFT), item("minecraft:bone_block", Spot.MID), item("minecraft:feather", Spot.RIGHT)),
                    step("Add a Species Card and craft it.", "Paper and an ink sac make the card.", item("primordia:species_card", Spot.LEFT), item("primordia:totem", Spot.RIGHT)),
                    step("Place it near your Nest and use it.", "Founding costs 300 DNA.", item("primordia:nest", Spot.LEFT), item("primordia:totem", Spot.MID), you(Spot.RIGHT)),
                    step("Your first kin hatch.", "4 of them, free, with your body.", item("primordia:totem", Spot.MID), kin(Spot.LEFT), kin(Spot.RIGHT)))),
            new Scene("kin", List.of(
                    step("Feed the Totem.", "Everyone eats each day. Hungry kin leave.", item("primordia:totem", Spot.MID), item("minecraft:bread", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Set jobs on the Totem screen.", "Gatherers, builders, hunters, guards.", kin(Spot.LEFT), glyph("icon_role_builder", Spot.ABOVE_LEFT), kin(Spot.RIGHT), glyph("icon_role_hunter", Spot.ABOVE_RIGHT)),
                    step("Give an order.", "Work, Follow, Charge or Hold.", you(Spot.LEFT), kin(Spot.MID), kin(Spot.RIGHT), glyph("order_rally", Spot.ABOVE_MID)))),
            new Scene("jobs", List.of(
                    step("Open the Work page.", "See who does what, and why anyone waits.", item("primordia:totem", Spot.LEFT), kin(Spot.RIGHT), glyph("icon_role_builder", Spot.ABOVE_RIGHT)),
                    step("Each job has its tasks.", "Builders fetch wood when there is nothing to build.", kin(Spot.LEFT), item("minecraft:oak_log", Spot.MID), item("minecraft:oak_sapling", Spot.RIGHT)),
                    step("The tribe keeps a day.", "Work, a midday break, the fire, then sleep.", kin(Spot.LEFT), item("minecraft:campfire", Spot.MID), kin(Spot.RIGHT)),
                    step("In a town, hang tools on boards.", "Up to six per board, one citizen each.", item("primordia:job_board", Spot.LEFT), item("minecraft:iron_pickaxe", Spot.MID), item("minecraft:note_block", Spot.RIGHT)))),
            new Scene("huts", List.of(
                    step("Pick a hut at the Totem.", "It is on the Huts page.", item("primordia:totem", Spot.LEFT), item("primordia:hut_stake", Spot.RIGHT)),
                    step("Click where it should stand.", "It takes some food to start.", you(Spot.LEFT), item("primordia:hut_stake", Spot.MID), item("minecraft:bread", Spot.ABOVE_MID)),
                    step("Builders raise it.", "Paid from the Totem's stores and chests.", kin(Spot.LEFT), item("minecraft:oak_planks", Spot.MID), glyph("icon_role_builder", Spot.ABOVE_LEFT)),
                    step("A Den makes room for 4 more.", "2 Dens at most. Huts grow your land.", kin(Spot.LEFT), kin(Spot.MID), kin(Spot.RIGHT)))),
            new Scene("tribe_tools", List.of(
                    step("Stake an Armoury.", "Your hunters and guards arm themselves.", item("minecraft:iron_axe", Spot.LEFT), kin(Spot.MID), kin(Spot.RIGHT)),
                    step("Raise the Chief's Staff.", "Use it on the Totem once.", you(Spot.LEFT), item("primordia:tribe_chief_staff", Spot.ABOVE_LEFT), item("primordia:totem", Spot.RIGHT)),
                    step("Strike the Alarm Drum.", "Everyone takes up arms.", item("primordia:alarm_drum", Spot.MID), kin(Spot.LEFT), wild(Spot.RIGHT)))),
            new Scene("drum_posts", List.of(
                    step("Put a drum at your gate.", "Ten blocks from the Totem is plenty.", item("primordia:alarm_drum", Spot.MID), item("primordia:totem", Spot.LEFT), you(Spot.RIGHT)),
                    step("Wire a tripwire to it.", "Or a plate, a lever or a sculk sensor.", item("minecraft:tripwire_hook", Spot.RIGHT), item("minecraft:redstone", Spot.MID), item("primordia:alarm_drum", Spot.LEFT)),
                    step("A raider trips it.", "Your tribe runs to that drum.", kin(Spot.LEFT), item("primordia:alarm_drum", Spot.MID), wild(Spot.RIGHT)),
                    step("They go another way?", "The line goes back to the Totem.", item("primordia:totem", Spot.MID), kin(Spot.LEFT), kin(Spot.RIGHT)))),
            new Scene("drum_crews", List.of(
                    step("Sneak and use a drum.", "Choose everyone, 3, 5 or 8.", you(Spot.LEFT), item("primordia:alarm_drum", Spot.RIGHT)),
                    step("Each way in has its drum.", "Guards go first, then whoever is near.", item("primordia:alarm_drum", Spot.LEFT), kin(Spot.MID), item("primordia:alarm_drum", Spot.RIGHT)),
                    step("The others hold the Totem.", "With no raid on, they go on working.", item("primordia:totem", Spot.MID), kin(Spot.LEFT), kin(Spot.RIGHT)))),
            new Scene("drum_ambush", List.of(
                    step("Wire the block under a drum.", "That signal means Charge.", item("primordia:alarm_drum", Spot.MID), item("minecraft:repeater", Spot.LEFT), item("minecraft:redstone", Spot.RIGHT)),
                    step("First the line forms.", "The tripwire calls it.", item("minecraft:tripwire_hook", Spot.LEFT), kin(Spot.MID), kin(Spot.RIGHT)),
                    step("Then it charges.", "Time it with repeaters.", kin(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)),
                    step("Beaten twice, they learn.", "The next raid comes another way.", wild(Spot.LEFT), item("primordia:totem", Spot.MID), item("primordia:alarm_drum", Spot.RIGHT)))),
            new Scene("camp_rooms", List.of(
                    step("Dig your camp anywhere.", "Kin walk its floors from the Totem.", kin(Spot.LEFT), item("primordia:totem", Spot.MID), item("minecraft:stone", Spot.RIGHT)),
                    step("Guard the way in.", "Raiders use your own entrance.", kin(Spot.LEFT), item("minecraft:oak_door", Spot.MID), wild(Spot.RIGHT)),
                    step("Turn a room into a hut.", "A bed makes it a Den.", you(Spot.LEFT), item("minecraft:red_bed", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("rivals", List.of(
                    step("Rival tribes live nearby.", "They settle the day you found your tribe.", kin(Spot.LEFT), wild(Spot.RIGHT)),
                    step("Win each your own way.", "Warm it until it joins, or conquer it.", you(Spot.LEFT), wild(Spot.RIGHT), item("primordia:hide_drum", Spot.ABOVE_MID)),
                    step("All won and 14 members?", "You are ready to found a town.", kin(Spot.LEFT), you(Spot.MID), kin(Spot.RIGHT), glyph("gem_dna", Spot.ABOVE_MID)),
                    step("Craft a Town Hall.", "Iron, a bell and a banner.", item("minecraft:iron_ingot", Spot.LEFT), item("minecraft:bell", Spot.MID), item("minecraft:white_banner", Spot.RIGHT)))),
            new Scene("rival_music", List.of(
                    step("Feed a hostile one first.", "The others listen at once.", you(Spot.LEFT), item("minecraft:bread", Spot.ABOVE_MID), item("primordia:totem", Spot.RIGHT)),
                    step("Listen to the chief.", "Then play the beat back.", wild(Spot.RIGHT), item("primordia:hide_drum", Spot.MID), you(Spot.LEFT)),
                    step("Drum, flute and horn.", "Press as the note lands on the ring.", key("ability1", Spot.LEFT), key("ability2", Spot.MID), key("ability3", Spot.RIGHT)),
                    step("Practise at home.", "Use an instrument on your own Totem.", you(Spot.LEFT), item("primordia:totem", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("rival_trade", List.of(
                    step("Load your Trader.", "Use whole crates of goods on it.", kin(Spot.LEFT), item("minecraft:barrel", Spot.MID), you(Spot.RIGHT)),
                    step("Greet their chief.", "Choose Trade.", you(Spot.LEFT), wild(Spot.RIGHT), glyph("rapport", Spot.ABOVE_RIGHT)),
                    step("Lay down crates.", "Bring what they are short of.", you(Spot.LEFT), item("minecraft:barrel", Spot.MID), wild(Spot.RIGHT)),
                    step("Trade when they nod.", "You both take the goods home.", kin(Spot.LEFT), item("primordia:trade_tally", Spot.ABOVE_LEFT), wild(Spot.RIGHT)))),
            new Scene("town", List.of(
                    step("Win every rival, reach 14.", "Then craft a Town Hall.", kin(Spot.LEFT), you(Spot.MID), kin(Spot.RIGHT)),
                    step("Place it on your land.", "Iron, a bell and a banner.", you(Spot.LEFT), item("primordia:town_hall", Spot.RIGHT)),
                    step("Kin become citizens.", "Your land grows to 7x7 chunks.", kin(Spot.LEFT), item("primordia:town_hall", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("town_hall", List.of(
                    step("Stand by your Totem.", "The first Hall goes within 2 blocks of it.", you(Spot.LEFT), item("primordia:totem", Spot.MID), item("primordia:town_hall", Spot.RIGHT)),
                    step("Look for flat, dry land.", "A city reaches 40 blocks each way.", you(Spot.LEFT), item("minecraft:grass_block", Spot.MID), item("minecraft:grass_block", Spot.RIGHT)),
                    step("Use it to found the town.", "Pick a name, a look and a colour.", you(Spot.LEFT), item("primordia:town_hall", Spot.MID), item("minecraft:white_banner", Spot.ABOVE_MID)),
                    step("Keep the north side clear.", "Your citizens raise the big Hall there.", kin(Spot.LEFT), item("minecraft:oak_planks", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("town_sheet", List.of(
                    step("Use the Hall.", "Four numbers, and what tomorrow does to them.", you(Spot.LEFT), item("primordia:town_hall", Spot.MID), bar(0.6, Spot.ABOVE_MID)),
                    step("Click a number.", "The right side says why it moves.", you(Spot.LEFT), item("minecraft:bread", Spot.MID), item("minecraft:shield", Spot.RIGHT)),
                    step("Give idle builders work.", "Feast, Drill, Fields or Coin.", kin(Spot.LEFT), item("minecraft:wheat", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("town_carried", List.of(
                    step("Kin become citizens.", "Jobs you gave them stay.", kin(Spot.LEFT), item("primordia:town_hall", Spot.MID), kin(Spot.RIGHT)),
                    step("Fighters become soldiers.", "Your orders work as before.", kin(Spot.LEFT), item("minecraft:shield", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Your Totem and huts stay.", "So does your food store.", you(Spot.LEFT), item("primordia:totem", Spot.MID), item("minecraft:bread", Spot.RIGHT)))),
            new Scene("civ_start", List.of(
                    step("Follow the light.", "Claim the wellspring under it.", you(Spot.LEFT), item("primordia:claim_post", Spot.RIGHT)),
                    step("Carry a load home.", "Your town is paid on arrival.", you(Spot.LEFT), item("primordia:town_hall", Spot.RIGHT), item("minecraft:gold_nugget", Spot.ABOVE_LEFT)),
                    step("Put a Works by a House.", "It pays at every dawn.", kin(Spot.LEFT), item("minecraft:bricks", Spot.MID), item("minecraft:white_bed", Spot.RIGHT)),
                    step("Build a vehicle, then go.", "The nearest city is your first.", you(Spot.LEFT), item("primordia:vehicle_workshop", Spot.MID), item("minecraft:white_banner", Spot.RIGHT)))),
            new Scene("anthem", List.of(
                    step("Write your town's tune.", "The town sheet, Mood, then Anthem.", you(Spot.LEFT), item("primordia:town_hall", Spot.MID), item("minecraft:note_block", Spot.RIGHT)),
                    step("Or play it in.", "8 to 16 note blocks by an Anthem Stand.", you(Spot.LEFT), item("minecraft:note_block", Spot.MID), item("primordia:anthem_stand", Spot.RIGHT)),
                    step("Hear it at the bell.", "And at festivals, and when you come home.", item("minecraft:bell", Spot.LEFT), you(Spot.MID), kin(Spot.RIGHT)))),
            new Scene("winning", List.of(
                    step("Read the city's card.", "Your Atlas shows what it likes.", you(Spot.LEFT), item("primordia:atlas", Spot.ABOVE_LEFT), bar(0.4, Spot.RIGHT)),
                    step("Trade.", "Open a route at its market keeper.", you(Spot.LEFT), item("primordia:trade_tally", Spot.MID), wild(Spot.RIGHT)),
                    step("Festivals.", "Invite it, then host at your Temple.", you(Spot.LEFT), item("minecraft:lectern", Spot.MID), wild(Spot.RIGHT)),
                    step("Force.", "Plant a War Banner by its gate.", you(Spot.LEFT), item("primordia:war_banner", Spot.MID), item("minecraft:iron_sword", Spot.ABOVE_MID)))),
            new Scene("festivals", List.of(
                    step("Build a Temple.", "Its lectern is the stage.", item("minecraft:lectern", Spot.MID), you(Spot.LEFT)),
                    step("Invite a city.", "On the town sheet: Your town, Towns.", you(Spot.LEFT), item("minecraft:paper", Spot.MID), wild(Spot.RIGHT)),
                    step("Feast or Song, at dusk.", "Many foods, or the right displays.", item("minecraft:cake", Spot.LEFT), you(Spot.MID), glyph("display_dance", Spot.ABOVE_MID)))),
            new Scene("dealings", List.of(
                    step("Talk to its governor.", "By the bell in its square.", you(Spot.LEFT), item("minecraft:bell", Spot.MID), wild(Spot.RIGHT)),
                    step("Give a gift.", "One a day for your town.", you(Spot.LEFT), item("minecraft:gold_ingot", Spot.MID), wild(Spot.RIGHT)),
                    step("Bargain.", "Ask for a war beside you, or an end to trade.", you(Spot.LEFT), item("minecraft:iron_sword", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("demands", List.of(
                    step("Visit a governor.", "Be hard on it shows what you can ask.", you(Spot.LEFT), item("minecraft:writable_book", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Demand tribute.", "The weaker they are, the sooner they pay.", wild(Spot.LEFT), item("minecraft:emerald", Spot.ABOVE_MID), you(Spot.RIGHT)),
                    step("Name an enemy.", "Their enemies like you more for it.", you(Spot.LEFT), item("minecraft:iron_sword", Spot.ABOVE_MID), wild(Spot.RIGHT)))),
            new Scene("scenes", List.of(
                    step("Watch your citizens.", "What they act shows how they feel.", you(Spot.LEFT), kin(Spot.MID), kin(Spot.RIGHT)),
                    step("Stand in a circle.", "Three seconds, and you have joined.", kin(Spot.LEFT), you(Spot.MID), kin(Spot.RIGHT)),
                    step("Place a Scene Stand.", "It plays the scene you choose.", you(Spot.LEFT), item("primordia:scene_stand", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("favours", List.of(
                    step("Ask a governor that likes you.", "Its favour, on the governor's screen.", you(Spot.LEFT), item("minecraft:bell", Spot.MID), wild(Spot.RIGHT)),
                    step("Each city its own way.", "Soldiers, coin, a blessing, stone, a secret.", item("minecraft:iron_sword", Spot.LEFT), item("minecraft:emerald", Spot.MID), item("minecraft:stone_bricks", Spot.RIGHT)),
                    step("Ask for news.", "Who has your town in its sights.", you(Spot.LEFT), item("minecraft:map", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("asks", List.of(
                    step("Hear what a governor asks.", "Hear its ask, on the governor's screen.", you(Spot.LEFT), item("minecraft:bell", Spot.MID), wild(Spot.RIGHT)),
                    step("Bring it, or see to it.", "A crate, a festival, a war or an escort.", you(Spot.LEFT), item("minecraft:barrel", Spot.MID), wild(Spot.RIGHT)),
                    step("See a trader home.", "It follows you to your Hall.", item("primordia:town_hall", Spot.LEFT), you(Spot.MID), wild(Spot.RIGHT)))),
            new Scene("city_tribes", List.of(
                    step("They feed their city.", "By cart, every two days.", kin(Spot.LEFT), item("minecraft:barrel", Spot.MID), item("minecraft:bell", Spot.RIGHT)),
                    step("In peace a tribe grows.", "It sends more food.", kin(Spot.LEFT), kin(Spot.MID), kin(Spot.RIGHT)),
                    step("A raid drives people away.", "The city gets less food.", kin(Spot.LEFT), wild(Spot.RIGHT)))),
            new Scene("town_name", List.of(
                    step("Your deeds make you a name.", "You spare a city, or pillage it.", you(Spot.LEFT), item("minecraft:bell", Spot.MID), wild(Spot.RIGHT)),
                    step("People talk about it.", "They tell each other what you did.", wild(Spot.LEFT), kin(Spot.RIGHT)),
                    step("They greet you by it.", "Some like it, some don't.", you(Spot.LEFT), glyph("display_dance", Spot.ABOVE_MID), wild(Spot.RIGHT)))),
            new Scene("hero_hearts", List.of(
                    step("Heroes watch what you do.", "Each cares for one thing.", you(Spot.LEFT), item("minecraft:bell", Spot.MID), kin(Spot.RIGHT)),
                    step("They tell you.", "Answer them on their page.", you(Spot.LEFT), key("party", Spot.ABOVE_LEFT), kin(Spot.RIGHT)),
                    step("Too much, and they go.", "They warn you first.", you(Spot.LEFT), kin(Spot.RIGHT)))),
            new Scene("march_events", List.of(
                    step("They ask you something.", "Right-click one of them.", you(Spot.LEFT), kin(Spot.MID), kin(Spot.RIGHT)),
                    step("Every answer has a price.", "Point at it to see.", you(Spot.LEFT), item("minecraft:bread", Spot.MID), kin(Spot.RIGHT)),
                    step("Don't wait too long.", "In a day they settle it themselves.", kin(Spot.LEFT), item("minecraft:clock", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("road_help", List.of(
                    step("Robbers near a cart.", "It is in danger.", item("minecraft:barrel", Spot.LEFT), wild(Spot.RIGHT)),
                    step("Beat them.", "Alone, or with your troops.", you(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)),
                    step("They remember you.", "The city likes your town more.", you(Spot.LEFT), item("minecraft:bell", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("goods", List.of(
                    step("Craft a Town Chest.", "Place it on your town's land.", you(Spot.LEFT), item("primordia:town_chest", Spot.RIGHT)),
                    step("Logs, stone and iron.", "They turn into materials.", item("minecraft:oak_log", Spot.LEFT), item("minecraft:stone", Spot.MID), item("minecraft:iron_ingot", Spot.RIGHT)),
                    step("Emeralds, gold, diamonds.", "They turn into money.", item("minecraft:emerald", Spot.LEFT), item("minecraft:gold_ingot", Spot.MID), item("minecraft:diamond", Spot.RIGHT)),
                    step("A little each day.", "2 materials a citizen. The rest waits.", item("primordia:town_chest", Spot.MID), bar(0.7, Spot.ABOVE_MID)))),
            new Scene("wealth", List.of(
                    step("Treasure in the Town Chest.", "Emeralds, gold and diamonds.", item("minecraft:emerald", Spot.LEFT), item("primordia:town_chest", Spot.MID), item("minecraft:diamond", Spot.RIGHT)),
                    step("Trade pays your town.", "Deliver crates on a route.", you(Spot.LEFT), item("minecraft:barrel", Spot.MID), item("minecraft:gold_ingot", Spot.RIGHT)),
                    step("Level up with money.", "The fund pays at the bell.", you(Spot.LEFT), item("minecraft:bell", Spot.MID), item("minecraft:emerald", Spot.RIGHT)))),
            new Scene("crews", List.of(
                    step("Place a building.", "Each one asks for citizens.", you(Spot.LEFT), item("primordia:town_hall", Spot.RIGHT)),
                    step("Citizens take up the work.", "They choose it by themselves.", kin(Spot.LEFT), item("minecraft:iron_axe", Spot.ABOVE_LEFT), kin(Spot.RIGHT), item("minecraft:iron_axe", Spot.ABOVE_RIGHT)),
                    step("Pick a leader.", "A creature you befriended makes the crew better.", wild(Spot.LEFT), item("minecraft:gold_ingot", Spot.ABOVE_LEFT), kin(Spot.RIGHT)),
                    step("Order a whole crew.", "Point at who, then at the order.", you(Spot.LEFT), item("primordia:bone_whistle", Spot.ABOVE_LEFT), key("orders", Spot.ABOVE_MID), kin(Spot.RIGHT)))),
            new Scene("crew_goals", List.of(
                    step("Set a goal in the morning.", "One crew a day, on the Work page.", item("primordia:town_hall", Spot.LEFT), you(Spot.RIGHT)),
                    step("Meet it by dusk.", "The crew works better tomorrow.", kin(Spot.LEFT), item("minecraft:wheat", Spot.ABOVE_LEFT), bar(0.9, Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Ten goals make a speciality.", "Pick one of two. The crew keeps it.", wild(Spot.LEFT), item("minecraft:gold_ingot", Spot.ABOVE_LEFT), kin(Spot.RIGHT)))),
            new Scene("mood", List.of(
                    step("Click Mood on the town sheet.", "It lists what lifts it and what hurts it.", you(Spot.LEFT), item("primordia:town_hall", Spot.MID), bar(0.6, Spot.ABOVE_MID)),
                    step("Food, beds and fun.", "These keep citizens happy.", item("minecraft:bread", Spot.LEFT), item("minecraft:red_bed", Spot.MID), item("minecraft:jukebox", Spot.RIGHT)),
                    step("Listen to protesters.", "Use one to hear what they want.", you(Spot.LEFT), kin(Spot.MID), kin(Spot.RIGHT)),
                    step("Throw a street party.", "Set a cake down by the Hall.", you(Spot.LEFT), item("minecraft:cake", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("townsfolk", List.of(
                    step("Finish a House.", "It has room for citizens.", item("minecraft:white_bed", Spot.LEFT), you(Spot.RIGHT)),
                    step("Fill the food store.", "Nobody comes to a hungry town.", kin(Spot.LEFT), item("minecraft:bread", Spot.ABOVE_MID), item("minecraft:barrel", Spot.RIGHT)),
                    step("They come at dawn.", "By the south avenue, for nothing.", wild(Spot.LEFT), item("minecraft:white_bed", Spot.RIGHT)),
                    step("Make their Houses comfortable.", "A Garden in the ward will do.", wild(Spot.LEFT), item("minecraft:poppy", Spot.ABOVE_MID), item("minecraft:white_bed", Spot.RIGHT)))),
            new Scene("building", List.of(
                    step("Streets grow from the Hall.", "Path at first, then stone.", item("primordia:town_hall", Spot.LEFT), item("minecraft:dirt_path", Spot.MID), item("minecraft:gravel", Spot.RIGHT)),
                    step("Take a Blueprint.", "Right-click a plot between streets.", you(Spot.LEFT), item("primordia:town_blueprint", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Ring the bell to level up.", "Bring the tier material yourself.", you(Spot.LEFT), item("minecraft:bell", Spot.MID), item("minecraft:copper_ingot", Spot.RIGHT)))),
            new Scene("land_styles", List.of(
                    step("The land shapes the town.", "Sand, snow, wood or reeds.", item("minecraft:sandstone", Spot.LEFT), item("minecraft:snow_block", Spot.MID), item("minecraft:mossy_cobblestone", Spot.RIGHT)),
                    step("Your colour stays.", "So do your lamps and halls.", item("minecraft:sandstone", Spot.LEFT), item("minecraft:red_banner", Spot.MID), item("minecraft:lantern", Spot.RIGHT)),
                    step("Turn it off if you like.", "On the Hall's Look page.", you(Spot.LEFT), item("primordia:town_hall", Spot.MID)))),
            new Scene("town_planner", List.of(
                    step("Press Plan on the town sheet.", "The map shows every plot.", item("primordia:town_hall", Spot.LEFT), item("minecraft:map", Spot.ABOVE_MID), you(Spot.RIGHT)),
                    step("Green is good, red is bad.", "It depends on the neighbours.", item("minecraft:lime_wool", Spot.LEFT), item("minecraft:red_wool", Spot.RIGHT)),
                    step("Pencil in a draft.", "It is free until a building starts.", item("minecraft:paper", Spot.LEFT), item("primordia:town_blueprint", Spot.ABOVE_MID), item("minecraft:white_bed", Spot.RIGHT)),
                    step("Press Start building.", "The builders go down the list.", kin(Spot.LEFT), item("minecraft:iron_axe", Spot.ABOVE_LEFT), item("minecraft:oak_planks", Spot.RIGHT)))),
            new Scene("wards", List.of(
                    step("Open the Wards page.", "It is in the Hall's planner.", item("primordia:town_hall", Spot.LEFT), item("minecraft:map", Spot.ABOVE_MID), you(Spot.RIGHT)),
                    step("Paint a ward.", "Pick what it is for, then click it.", item("minecraft:white_bed", Spot.LEFT), item("minecraft:brush", Spot.ABOVE_MID), item("minecraft:white_bed", Spot.RIGHT)),
                    step("Let the citizens fill it.", "They keep to the reserve you set.", kin(Spot.LEFT), item("minecraft:iron_axe", Spot.ABOVE_LEFT), kin(Spot.RIGHT)))),
            new Scene("great_city", List.of(
                    step("Fill a city.", "80 citizens, 4 districts, 2 Temples.", kin(Spot.LEFT), bar(0.8, Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Reach town level 5.", "The Hall lists what is missing.", item("primordia:town_hall", Spot.LEFT), item("minecraft:diamond", Spot.ABOVE_LEFT), you(Spot.RIGHT)),
                    step("A new wall goes up.", "20 more wards lie inside it.", item("minecraft:stone_bricks", Spot.LEFT), kin(Spot.MID), item("minecraft:stone_bricks", Spot.RIGHT)))),
            new Scene("own_buildings", List.of(
                    step("Take a Town Blueprint.", "From the town sheet, or use paper on the Hall.", you(Spot.LEFT), item("primordia:town_hall", Spot.MID), item("minecraft:paper", Spot.ABOVE_LEFT)),
                    step("Use it on a plot.", "Your Builders raise it.", you(Spot.LEFT), item("primordia:town_blueprint", Spot.ABOVE_LEFT), kin(Spot.RIGHT)),
                    step("Or build it by hand.", "Its work block makes it count.", you(Spot.LEFT), item("minecraft:oak_door", Spot.MID), item("minecraft:composter", Spot.RIGHT)),
                    step("Raise it to level 2 and 3.", "With iron, then diamonds.", item("primordia:town_blueprint", Spot.LEFT), item("minecraft:iron_ingot", Spot.MID), item("minecraft:diamond", Spot.RIGHT)))),
            new Scene("cities", List.of(
                    step("Open your Atlas.", "It maps the rival cities.", you(Spot.LEFT), item("primordia:atlas", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Trade, influence or force.", "Partner, Befriended or Occupied.", item("primordia:trade_tally", Spot.LEFT), item("minecraft:jukebox", Spot.MID), item("minecraft:iron_sword", Spot.RIGHT)),
                    step("Claim resource nodes.", "Sneak-use the Atlas to survey.", you(Spot.LEFT), item("primordia:claim_post", Spot.RIGHT)))),
            new Scene("held_cities", List.of(
                    step("Use the won city's Hall.", "It is yours to run now.", you(Spot.LEFT), item("primordia:town_hall", Spot.MID)),
                    step("Place a building in a ward.", "The city pays and builds it.", you(Spot.LEFT), item("minecraft:bricks", Spot.MID), kin(Spot.RIGHT)),
                    step("Or let a hero govern.", "Loyalty and income grow.", kin(Spot.LEFT), item("primordia:town_hall", Spot.MID), item("minecraft:gold_nugget", Spot.ABOVE_RIGHT)))),
            new Scene("ruler_visit", List.of(
                    step("A ruler comes to you.", "You won a city near theirs.", you(Spot.LEFT), wild(Spot.RIGHT)),
                    step("Look at the face.", "It says why they feel that way.", you(Spot.LEFT), item("minecraft:poppy", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Heed the warning.", "It names the city and the way.", wild(Spot.LEFT), item("minecraft:iron_sword", Spot.MID), item("primordia:trade_tally", Spot.RIGHT)))),
            new Scene("holding_city", List.of(
                    step("A rival wants your city.", "The Atlas shows how.", wild(Spot.LEFT), item("primordia:atlas", Spot.ABOVE_MID), item("primordia:town_hall", Spot.RIGHT)),
                    step("Answer the way they use.", "Goods, Mood or soldiers.", item("primordia:trade_tally", Spot.LEFT), item("minecraft:jukebox", Spot.MID), item("minecraft:shield", Spot.RIGHT)),
                    step("Push their flag off.", "The city holds.", you(Spot.LEFT), item("minecraft:white_banner", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("routes", List.of(
                    step("Fill a cart with crates.", "Give it a guard crew.", kin(Spot.LEFT), item("minecraft:chest", Spot.MID)),
                    step("Use the Bone Whistle on it.", "Pick the city to trade with.", you(Spot.LEFT), item("primordia:bone_whistle", Spot.ABOVE_LEFT), kin(Spot.RIGHT)),
                    step("They sell it for you.", "Then they come home.", kin(Spot.LEFT), item("primordia:trade_tally", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("boats", List.of(
                    step("Put a Vehicle Workshop by water.", "Its pad lies on the water.", you(Spot.LEFT), item("primordia:vehicle_workshop", Spot.MID), item("minecraft:water_bucket", Spot.RIGHT)),
                    step("Build a boat there.", "A hull, sails and a seat.", you(Spot.LEFT), item("minecraft:oak_boat", Spot.MID)),
                    step("Sail to a new shore.", "Step off and look around.", item("minecraft:oak_boat", Spot.LEFT), you(Spot.MID), wild(Spot.RIGHT)))),
            new Scene("what_flies", List.of(
                    step("Win four cities, yours counted.", "Now you may build what flies.", item("minecraft:white_banner", Spot.LEFT), you(Spot.MID)),
                    step("Build it at the Workshop.", "An airship or a biplane.", you(Spot.LEFT), item("primordia:vehicle_workshop", Spot.MID)),
                    step("Climb, and keep your speed.", "Come down gently.", you(Spot.LEFT), key("jump", Spot.ABOVE_LEFT), item("minecraft:feather", Spot.RIGHT)))),
            new Scene("city_sheet", List.of(
                    step("Visit a rival city.", "You learn its numbers for 3 days.", you(Spot.LEFT), wild(Spot.RIGHT)),
                    step("Read its card.", "Food, Order, Garrison and Militia.", you(Spot.LEFT), item("minecraft:filled_map", Spot.ABOVE_MID), item("minecraft:bread", Spot.RIGHT)),
                    step("Make it Friendly.", "Then you always know them.", you(Spot.LEFT), item("minecraft:poppy", Spot.ABOVE_MID), wild(Spot.RIGHT)))),
            new Scene("civilizations", List.of(
                    step("Two or three cities, one ruler.", "They share a name and a colour.", wild(Spot.LEFT), item("minecraft:white_banner", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Deal with the ruler.", "A pact holds for every city.", you(Spot.LEFT), item("minecraft:writable_book", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Win them one at a time.", "Each city has a mind of its own.", you(Spot.LEFT), item("minecraft:filled_map", Spot.ABOVE_MID), wild(Spot.RIGHT)))),
            new Scene("war_map", List.of(
                    step("Open the war map.", "Town sheet, Your town, War map.", item("primordia:town_hall", Spot.LEFT), item("minecraft:filled_map", Spot.ABOVE_MID), you(Spot.RIGHT)),
                    step("See what is due.", "Crossed swords mark a siege or a raid.", item("minecraft:iron_sword", Spot.LEFT), item("minecraft:filled_map", Spot.MID), wild(Spot.RIGHT)),
                    step("Pin a plan.", "Your whole town reads it.", you(Spot.LEFT), item("minecraft:writable_book", Spot.ABOVE_MID), kin(Spot.RIGHT)))),
            new Scene("city_prices", List.of(
                    step("Ask what a city needs.", "Its market keeper opens the market.", you(Spot.LEFT), item("minecraft:emerald", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Sell where it is short.", "Each crate makes the next one cheaper.", you(Spot.LEFT), item("minecraft:chest", Spot.MID), wild(Spot.RIGHT)),
                    step("Buy, carry and sell.", "Cheap in one city, dear in the next.", item("minecraft:chest", Spot.LEFT), you(Spot.MID), item("minecraft:emerald", Spot.RIGHT)))),
            new Scene("workshops", List.of(
                    step("Buy a workshop.", "Its market keeper sells one.", you(Spot.LEFT), item("minecraft:leather", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("It works at dawn.", "It buys, makes and sells right there.", item("minecraft:wheat", Spot.LEFT), item("minecraft:crafting_table", Spot.MID), item("minecraft:leather", Spot.RIGHT)),
                    step("Take your share.", "It comes to your purse each day.", item("minecraft:crafting_table", Spot.LEFT), item("minecraft:emerald", Spot.ABOVE_MID), you(Spot.RIGHT)))),
            new Scene("own_caravans", List.of(
                    step("Pick who leads it.", "One of your heroes, at a market keeper.", you(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)),
                    step("It trades by itself.", "Cheap in one city, dear in the next.", item("minecraft:chest", Spot.LEFT), kin(Spot.MID), item("minecraft:emerald", Spot.RIGHT)),
                    step("Take your share.", "A part of what it earns, each day.", kin(Spot.LEFT), item("minecraft:emerald", Spot.ABOVE_MID), you(Spot.RIGHT)))),
            new Scene("buy_city", List.of(
                    step("Trade a lot.", "Trading 300 opens this.", item("minecraft:chest", Spot.LEFT), you(Spot.MID), item("minecraft:emerald", Spot.RIGHT)),
                    step("Sit down with a ruler.", "Ask for one of their cities.", you(Spot.LEFT), kin(Spot.RIGHT)),
                    step("Money, or a city of yours.", "The scales say when it is fair.", item("minecraft:emerald", Spot.LEFT), item("minecraft:bell", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("trade_agreements", List.of(
                    step("Ask a ruler.", "At the bell of its capital, about trade.", you(Spot.LEFT), kin(Spot.RIGHT)),
                    step("Caravans come.", "Each visit to your cities pays.", item("minecraft:chest", Spot.LEFT), kin(Spot.MID), item("minecraft:emerald", Spot.RIGHT)),
                    step("Keep the peace.", "Only a war ends it early.", you(Spot.LEFT), item("minecraft:paper", Spot.ABOVE_MID), kin(Spot.RIGHT)))),
            new Scene("tidepool_dangers", List.of(
                    step("A hunter is coming.", "Bigger fish chase small ones.", you(Spot.LEFT), item("minecraft:cod", Spot.RIGHT)),
                    step("Hide in the weeds.", "It loses you in cover.", you(Spot.MID), item("minecraft:seagrass", Spot.ABOVE_MID)),
                    step("Call a mate.", "Press [key:stance], then swim to it.", you(Spot.LEFT), key("stance", Spot.ABOVE_LEFT), item("minecraft:tropical_fish", Spot.RIGHT)))),
            new Scene("fighting", List.of(
                    step("It winds up.", "Then it strikes.", you(Spot.LEFT), wild(Spot.RIGHT), glyph("ability_lunge", Spot.ABOVE_RIGHT)),
                    step("Step aside.", "A late sidestep makes a lunge miss.", you(Spot.ABOVE_LEFT), wild(Spot.MID)),
                    step("Fill its stagger bar.", "Then strike while it is down.", you(Spot.LEFT), wild(Spot.RIGHT), bar(0.9, Spot.ABOVE_RIGHT)))),
            new Scene("made_weapons", List.of(
                    step("Your body does the hitting.", "A sword adds a little.", you(Spot.LEFT), item("minecraft:iron_sword", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Shape a weapon at your Nest.", "Bone first, then iron.", you(Spot.LEFT), item("primordia:nest", Spot.MID), item("minecraft:bone", Spot.ABOVE_MID)),
                    step("Put a book on it.", "Sneak and use it on an anvil.", you(Spot.LEFT), item("minecraft:enchanted_book", Spot.ABOVE_LEFT), item("minecraft:anvil", Spot.MID)))),
            new Scene("skills", List.of(
                    step("You learn by doing.", "Hit what fights back.", you(Spot.LEFT), bar(0.6, Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Press [key:skills].", "Your skills hang around your creature.", you(Spot.MID), key("skills", Spot.ABOVE_MID)),
                    step("Pick one.", "It says what it does and how it trains.", you(Spot.LEFT), bar(0.4, Spot.ABOVE_MID), item("minecraft:iron_ore", Spot.RIGHT)))),
            new Scene("levels", List.of(
                    step("Whatever you do counts.", "A new level gives you points.", you(Spot.LEFT), bar(0.8, Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Pick a skill. Press Add focus.", "You learn it faster, and further.", you(Spot.MID), key("skills", Spot.ABOVE_MID)),
                    step("Or press an attribute.", "A point there helps three skills.", you(Spot.LEFT), bar(0.4, Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Choose a talent.", "Two are offered at every 50 points.", you(Spot.LEFT), glyph("icon_level", Spot.RIGHT)))),
            new Scene("tracks", List.of(
                    step("Somebody went by here.", "A good scout finds their tracks.", you(Spot.LEFT), item("minecraft:leather_boots", Spot.RIGHT)),
                    step("Stand by them.", "You read who, how many and how long ago.", you(Spot.MID), item("minecraft:leather_boots", Spot.ABOVE_MID)),
                    step("Look at the Atlas.", "The tracks are on it too.", you(Spot.LEFT), item("primordia:atlas", Spot.ABOVE_LEFT), wild(Spot.RIGHT)))),
            new Scene("evade", List.of(
                    step("Tap to sidestep.", "Press [key:evade] as you move.", you(Spot.ABOVE_LEFT), key("evade", Spot.LEFT), wild(Spot.RIGHT)),
                    step("Hold to brace.", "Face the hit.", you(Spot.LEFT), key("evade", Spot.ABOVE_LEFT), wild(Spot.MID)),
                    step("Hold as it strikes.", "A parry leaves it open.", you(Spot.LEFT), wild(Spot.RIGHT), glyph("ability_lunge", Spot.ABOVE_LEFT)))),
            new Scene("stealth", List.of(
                    step("Crouch and keep still.", "Hold [key:sneak].", you(Spot.MID), key("sneak", Spot.ABOVE_MID)),
                    step("You fade from sight.", "Hunters lose track of you.", you(Spot.LEFT), wild(Spot.RIGHT)),
                    step("Strike from hiding.", "An ambush hits twice as hard.", you(Spot.MID), wild(Spot.RIGHT), glyph("ability_lunge", Spot.ABOVE_MID)))),
            new Scene("giants", List.of(
                    step("The ground shakes.", "Wild creatures run from it.", wild(Spot.LEFT), wild(Spot.RIGHT)),
                    step("Sneak past it.", "It never notices a sneaking player.", you(Spot.LEFT), key("sneak", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Or fell it.", "DNA, a part sample and a bone.", you(Spot.LEFT), item("minecraft:bone", Spot.RIGHT), glyph("gem_dna", Spot.ABOVE_RIGHT)))),
            new Scene("wild_events", List.of(
                    step("A warning first.", "Ten seconds to get ready.", you(Spot.LEFT), glyph("gem_dna", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Light keeps the Lurker off.", "Stand by torches or a campfire.", you(Spot.LEFT), item("minecraft:torch", Spot.RIGHT)),
                    step("Break what falls.", "A Starfall Shard pays DNA.", you(Spot.LEFT), item("minecraft:amethyst_shard", Spot.RIGHT), glyph("gem_dna", Spot.ABOVE_RIGHT)))),
            new Scene("style", List.of(
                    step("Befriend or hunt.", "Each act counts toward your lean.", you(Spot.LEFT), wild(Spot.RIGHT)),
                    step("Your lean gives an ability.", "Late in the Creature stage.", you(Spot.MID), glyph("ability_style", Spot.ABOVE_MID)),
                    step("Hold [key:stance] to see its key.", "It locks when the stage ends.", you(Spot.MID), key("stance", Spot.ABOVE_MID)))),
            new Scene("downed", List.of(
                    step("A teammate is near.", "A killing blow downs you instead.", you(Spot.LEFT), you(Spot.RIGHT)),
                    step("They feed you.", "You get back up.", you(Spot.MID), item("minecraft:apple", Spot.ABOVE_MID)),
                    step("Or you die.", "You come back at your Nest.", you(Spot.LEFT), item("primordia:nest", Spot.RIGHT)))),
            new Scene("orders", List.of(
                    step("Hold the Bone Whistle.", "Your guards must be near.", you(Spot.MID), item("primordia:bone_whistle", Spot.ABOVE_MID)),
                    step("Hold [key:orders].", "Pick an order.", you(Spot.LEFT), key("orders", Spot.ABOVE_LEFT), kin(Spot.RIGHT)),
                    step("They go.", "Move and Charge go where you look.", you(Spot.LEFT), kin(Spot.MID), kin(Spot.RIGHT)))),
            new Scene("wellsprings", List.of(
                    step("Drops on your Atlas.", "Rich sites between the cities.", you(Spot.LEFT), item("primordia:atlas", Spot.ABOVE_LEFT), item("minecraft:gold_ingot", Spot.RIGHT)),
                    step("Plant a Claim Post there.", "Then carry an armful home.", you(Spot.LEFT), item("primordia:claim_post", Spot.MID), bar(1.0, Spot.ABOVE_MID)),
                    step("Rivals race you for them.", "They arrive in 3 days.", wild(Spot.LEFT), item("primordia:claim_post", Spot.MID), you(Spot.RIGHT)),
                    step("Buy it, bribe, preach or fight.", "Then it is yours.", you(Spot.LEFT), item("minecraft:iron_sword", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("spice_cave", List.of(
                    step("A cave lies under the vent.", "About 40 blocks down.", item("minecraft:orange_terracotta", Spot.ABOVE_MID), item("minecraft:shroomlight", Spot.MID), you(Spot.LEFT)),
                    step("Tunnel down to it.", "3 wide, 3 high, with slabs to climb.", you(Spot.LEFT), item("minecraft:iron_pickaxe", Spot.ABOVE_LEFT), item("minecraft:spruce_slab", Spot.RIGHT)),
                    step("Drive in and stop.", "It loads, and crews know the way.", you(Spot.LEFT), item("minecraft:shroomlight", Spot.RIGHT), bar(1.0, Spot.ABOVE_MID)),
                    step("Rival cities dig too.", "Their ramp takes 3 days.", wild(Spot.LEFT), item("minecraft:iron_pickaxe", Spot.MID), item("minecraft:shroomlight", Spot.RIGHT)))),
            new Scene("travel", List.of(
                    step("Open a trade route.", "At a rival city's market.", you(Spot.LEFT), item("primordia:trade_tally", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Better roads, more deliveries.", "Trail 1, Road 2, Rail 3 a day.", item("minecraft:dirt_path", Spot.LEFT), item("minecraft:gravel", Spot.MID), item("minecraft:rail", Spot.RIGHT)),
                    step("Signal Posts link your cities.", "Sneak-use and stand still 5 seconds.", item("primordia:signal_post", Spot.LEFT), you(Spot.MID), item("primordia:signal_post", Spot.RIGHT)),
                    step("Waystations keep robbers off.", "20 materials guard the road.", you(Spot.LEFT), item("primordia:waystation", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("vehicles", List.of(
                    step("Build a Workshop first.", "Its Blueprint is at the Town Hall.", item("primordia:town_hall", Spot.LEFT), item("primordia:town_blueprint", Spot.MID), you(Spot.RIGHT)),
                    step("Design at the Vehicle Workshop.", "A body, a bench and wheels, then a job.", you(Spot.LEFT), item("primordia:vehicle_workshop", Spot.MID), item("minecraft:oak_planks", Spot.RIGHT)),
                    step("Pay the materials in person.", "Ready in 20 seconds, or 40 if heavy.", you(Spot.LEFT), item("minecraft:iron_ingot", Spot.ABOVE_MID), item("primordia:vehicle_workshop", Spot.RIGHT)),
                    step("Heavy needs pulling power.", "A large body or an engine.", you(Spot.LEFT), item("minecraft:piston", Spot.MID), item("minecraft:redstone", Spot.RIGHT)))),
            new Scene("own_vehicles", List.of(
                    step("Set down a Field Workshop.", "Clear ground before it, 9 by 11 blocks.", you(Spot.LEFT), item("primordia:field_workshop", Spot.MID)),
                    step("Build up to 2 of your own.", "They cost nothing a day.", you(Spot.LEFT), item("primordia:field_workshop", Spot.MID), item("minecraft:oak_planks", Spot.RIGHT)),
                    step("Your town and team may drive them.", "Only you can change them.", you(Spot.LEFT), kin(Spot.MID), item("minecraft:chest", Spot.RIGHT)),
                    step("They carry no weapons.", "Only a town at war with yours can hurt them.", you(Spot.LEFT), item("minecraft:shield", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("hauling", List.of(
                    step("Drive on roads.", "2 faster, and up to 10 with crates.", you(Spot.LEFT), item("minecraft:gravel", Spot.MID), item("minecraft:cobblestone", Spot.RIGHT)),
                    step("A Loading Post by a chest.", "Park within 7 blocks of it.", you(Spot.LEFT), item("primordia:loading_post", Spot.MID), item("minecraft:chest", Spot.RIGHT)),
                    step("Use it to turn it round.", "It fills holds or empties them.", you(Spot.LEFT), item("primordia:loading_post", Spot.MID), item("minecraft:wheat", Spot.RIGHT)),
                    step("Your crew runs the loop.", "Whistle, then pick two posts.", you(Spot.LEFT), item("primordia:bone_whistle", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("farm_vehicles", List.of(
                    step("Reap and sow as you drive.", "Tap jump to start and stop.", you(Spot.LEFT), item("minecraft:wheat", Spot.MID), item("minecraft:wheat_seeds", Spot.RIGHT)),
                    step("Drive a saw at a tree.", "Logs aboard, a sapling in its place.", you(Spot.LEFT), item("minecraft:oak_log", Spot.MID), item("minecraft:oak_sapling", Spot.RIGHT)),
                    step("Stop by animals and tap jump.", "A pen carries 4 of them.", you(Spot.LEFT), item("minecraft:oak_fence", Spot.MID), wild(Spot.RIGHT)),
                    step("A net fills as you sail.", "The fish go to the hold.", you(Spot.LEFT), item("minecraft:cod", Spot.MID), item("minecraft:chest", Spot.RIGHT)))),
            new Scene("road_vehicles", List.of(
                    step("Lay a road as you drive.", "Stone or bricks from the hold.", you(Spot.LEFT), item("minecraft:stone_bricks", Spot.MID), item("minecraft:oak_planks", Spot.RIGHT)),
                    step("Dig a tunnel through a hill.", "It lays rails and hangs torches.", you(Spot.LEFT), item("minecraft:rail", Spot.MID), item("minecraft:torch", Spot.RIGHT)),
                    step("Sleep and cook on the way.", "Press the power key aboard.", you(Spot.LEFT), item("minecraft:red_bed", Spot.MID), item("minecraft:furnace", Spot.RIGHT)))),
            new Scene("low_cities", List.of(
                    step("Two cities lie below.", "One on the sea floor, one in the caves.", you(Spot.LEFT), item("primordia:atlas", Spot.ABOVE_LEFT), kin(Spot.RIGHT)),
                    step("The sea: look for a lit mast.", "Swim down. By a conduit you can breathe.", you(Spot.LEFT), item("minecraft:conduit", Spot.MID), kin(Spot.RIGHT)),
                    step("The caves: look for a gatehouse.", "Its stair goes down to the streets.", you(Spot.LEFT), item("minecraft:deepslate_brick_stairs", Spot.MID), kin(Spot.RIGHT)),
                    step("Or trade up here, at the gate.", "Wood and wheat go down, prismarine comes up.", you(Spot.LEFT), item("minecraft:barrel", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("charters", List.of(
                    step("Levels 3 and 5 grant a Charter.", "Ring the Town Hall's bell to level up.", item("primordia:town_hall", Spot.LEFT), item("minecraft:bell", Spot.MID), item("primordia:charter", Spot.RIGHT)),
                    step("Find a node far away.", "256 blocks from your Hall and any city.", you(Spot.LEFT), item("primordia:atlas", Spot.ABOVE_LEFT), item("primordia:claim_post", Spot.RIGHT)),
                    step("Use the Charter on the post.", "A city of your own grows there.", item("primordia:charter", Spot.LEFT), item("primordia:claim_post", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("defence", List.of(
                    step("A Barracks gives 4 Guard Posts.", "Place them on town land.", item("primordia:guard_post", Spot.MID), kin(Spot.RIGHT)),
                    step("Guards fight with their own parts.", "Those that shoot take the high posts.", item("primordia:guard_post", Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)),
                    step("Put an engine on a bare post.", "Its guard works it when raiders come.", item("primordia:ballista", Spot.MID), kin(Spot.LEFT), wild(Spot.RIGHT)))),
            new Scene("squads", List.of(
                    step("Build a Barracks.", "It holds 50 troops a level.", item("primordia:guard_post", Spot.LEFT), kin(Spot.MID), kin(Spot.RIGHT)),
                    step("Give them a leader.", "A companion makes them learn faster.", wild(Spot.LEFT), item("minecraft:gold_ingot", Spot.ABOVE_LEFT), kin(Spot.RIGHT)),
                    step("Order them from the wheel.", "They hold posts, follow or charge.", you(Spot.LEFT), item("primordia:bone_whistle", Spot.ABOVE_LEFT), key("orders", Spot.ABOVE_MID), kin(Spot.RIGHT)))),
            new Scene("heroes", List.of(
                    step("Raise one of your kin.", "Pick them under People and press Hero.", item("primordia:town_hall", Spot.LEFT), you(Spot.MID), kin(Spot.RIGHT)),
                    step("They learn by doing.", "Six skills, each from its own work.", kin(Spot.LEFT), bar(0.6, Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Choose a talent.", "Two are offered at every 50 points.", you(Spot.LEFT), key("party", Spot.ABOVE_LEFT), kin(Spot.RIGHT)),
                    step("Knocked out, not lost.", "They are back after a day.", item("primordia:nest", Spot.LEFT), kin(Spot.RIGHT)))),
            new Scene("captains", List.of(
                    step("Give a hero some troops.", "Choose Lead a party on their page.", you(Spot.LEFT), key("party", Spot.ABOVE_LEFT), kin(Spot.RIGHT)),
                    step("Give them a duty.", "Click their tent on the war map.", you(Spot.LEFT), item("primordia:war_banner", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("They fight by themselves.", "Armies and robbers, but none too strong.", kin(Spot.LEFT), item("primordia:war_banner", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Or have them govern.", "Your town, or a city it holds.", item("primordia:town_hall", Spot.LEFT), kin(Spot.MID)))),
            new Scene("recruits", List.of(
                    step("Speak to a governor or a chief.", "Choose Recruits.", you(Spot.LEFT), item("minecraft:bell", Spot.MID), wild(Spot.RIGHT)),
                    step("Choose some.", "The better they know you, the better the troops.", you(Spot.LEFT), item("minecraft:emerald", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("They join you at once.", "The town's fund pays.", you(Spot.LEFT), wild(Spot.MID), item("primordia:war_banner", Spot.ABOVE_MID)))),
            new Scene("squad_upgrades", List.of(
                    step("Fight or drill.", "Troops learn from both.", kin(Spot.LEFT), bar(0.8, Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Click those who are ready.", "The bar is full: one is ready.", item("primordia:town_hall", Spot.LEFT), item("minecraft:emerald", Spot.ABOVE_MID), you(Spot.RIGHT)),
                    step("Pick a way for each.", "Some go one way, some the other.", kin(Spot.LEFT), item("minecraft:shield", Spot.MID), item("minecraft:bow", Spot.RIGHT)))),
            new Scene("march", List.of(
                    step("Press [key:party].", "Near your Hall, move troops across.", you(Spot.LEFT), item("primordia:town_hall", Spot.MID), kin(Spot.RIGHT)),
                    step("They walk behind you.", "The flag says how many.", you(Spot.LEFT), kin(Spot.MID), item("primordia:war_banner", Spot.ABOVE_MID)),
                    step("Hold [key:orders] to order them.", "Follow, camp or go home.", you(Spot.LEFT), key("orders", Spot.ABOVE_LEFT), kin(Spot.RIGHT)))),
            new Scene("party_goods", List.of(
                    step("Click Party over your inventory.", "Personal is yours, Party is theirs.", you(Spot.LEFT), item("minecraft:chest", Spot.MID), kin(Spot.RIGHT)),
                    step("Shift-click to hand things over.", "They are counted, with no slots.", you(Spot.LEFT), item("minecraft:iron_ingot", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Animals carry more.", "Lead them near and bring them along.", you(Spot.LEFT), item("minecraft:lead", Spot.MID), item("minecraft:chest", Spot.RIGHT)))),
            new Scene("meeting", List.of(
                    step("Look for the banner.", "The flag says how many they are.", you(Spot.LEFT), wild(Spot.RIGHT), item("minecraft:red_banner", Spot.ABOVE_RIGHT)),
                    step("Its bearer speaks.", "Fight, scare them off or turn away.", you(Spot.LEFT), wild(Spot.RIGHT), bar(0.5, Spot.ABOVE_MID)),
                    step("Win, and there is no raid.", "Their city is weaker for days.", you(Spot.LEFT), kin(Spot.MID), glyph("gem_dna", Spot.ABOVE_MID)))),
            new Scene("hideouts", List.of(
                    step("Find their hideout.", "By a road, or on your Atlas.", you(Spot.LEFT), item("minecraft:campfire", Spot.MID), wild(Spot.RIGHT)),
                    step("Ten go in with you.", "Right-click one of them to attack.", you(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)),
                    step("Face their chief.", "Alone, or all together.", you(Spot.LEFT), wild(Spot.RIGHT), bar(0.5, Spot.ABOVE_RIGHT)),
                    step("Take back what they stole.", "The road is quiet for 5 days.", you(Spot.LEFT), item("minecraft:barrel", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("deserters", List.of(
                    step("A battle is lost.", "Some of the beaten run.", kin(Spot.LEFT), wild(Spot.RIGHT)),
                    step("They rob a road near by.", "Ask the captain where.", item("minecraft:barrel", Spot.LEFT), wild(Spot.RIGHT)),
                    step("Drive them off.", "The city likes your town more.", you(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)))),
            new Scene("captives", List.of(
                    step("Win a fight.", "The foes knocked out are yours.", you(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)),
                    step("Put them in the Jail.", "A level 2 Barracks has one.", item("minecraft:iron_bars", Spot.LEFT), wild(Spot.MID), kin(Spot.RIGHT)),
                    step("Take them in, or sell them.", "Any city pays for them.", you(Spot.LEFT), wild(Spot.MID), item("minecraft:emerald", Spot.ABOVE_RIGHT)))),
            new Scene("won_field", List.of(
                    step("Win a battle.", "Your banner stands on the field.", you(Spot.LEFT), item("primordia:war_banner", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Choose what comes along.", "Captives first, then the spoils.", you(Spot.LEFT), wild(Spot.MID), item("minecraft:barrel", Spot.RIGHT)),
                    step("Put a weapon on at your Nest.", "You, or a companion.", you(Spot.LEFT), item("primordia:nest", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("colosseum", List.of(
                    step("Speak to the keeper by the gate.", "Sixteen enter. The prize is on show.", you(Spot.LEFT), kin(Spot.MID), item("primordia:war_banner", Spot.RIGHT)),
                    step("Fight beside your side.", "Half the sides go on each round.", you(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)),
                    step("Win all four rounds.", "The last is one against one.", you(Spot.LEFT), item("minecraft:goat_horn", Spot.ABOVE_LEFT), wild(Spot.RIGHT)))),
            new Scene("battles", List.of(
                    step("Form up behind the line.", "You have a minute.", you(Spot.LEFT), kin(Spot.MID), item("minecraft:yellow_carpet", Spot.RIGHT)),
                    step("The horn sounds.", "Now cross it.", kin(Spot.LEFT), item("minecraft:goat_horn", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Strike from the side.", "Blows from there hurt far more.", wild(Spot.MID), kin(Spot.RIGHT), you(Spot.LEFT)))),
            new Scene("battle_peoples", List.of(
                    step("Pick your hour.", "Meet them when they should be asleep.", you(Spot.LEFT), item("minecraft:clock", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Pick your ground.", "Water slows whoever can't swim.", kin(Spot.LEFT), item("minecraft:water_bucket", Spot.MID), wild(Spot.RIGHT)),
                    step("Bring their leader down.", "A Herd runs when its leader falls.", you(Spot.LEFT), wild(Spot.MID), item("primordia:war_banner", Spot.RIGHT)))),
            new Scene("battle_defences", List.of(
                    step("Lay them before the horn.", "Right-click in your own zone.", you(Spot.LEFT), item("primordia:field_stakes", Spot.MID), item("primordia:field_barricade", Spot.RIGHT)),
                    step("Stakes stop a charge.", "A row stops 3 chargers.", kin(Spot.LEFT), item("primordia:field_stakes", Spot.MID), wild(Spot.RIGHT)),
                    step("Barricades halve shots.", "Stand right behind one.", kin(Spot.LEFT), item("primordia:field_barricade", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("battle_orders", List.of(
                    step("Hold [key:orders].", "1 to 7 pick troops, 0 picks all.", you(Spot.LEFT), key("orders", Spot.ABOVE_LEFT), kin(Spot.MID)),
                    step("Click where they should go.", "Drag to draw their line.", you(Spot.LEFT), kin(Spot.MID), item("minecraft:yellow_carpet", Spot.RIGHT)),
                    step("Go round the side.", "Then charge from both.", kin(Spot.LEFT), wild(Spot.MID), kin(Spot.RIGHT)))),
            new Scene("siege", List.of(
                    step("Plant a War Banner.", "By day, near a rival city's gate.", you(Spot.LEFT), item("primordia:war_banner", Spot.MID), wild(Spot.RIGHT)),
                    step("Sound the assault.", "Use the banner when your camp is ready.", item("primordia:war_banner", Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)),
                    step("Watch for the wind-up.", "Step aside, then strike back.", you(Spot.LEFT), item("minecraft:shield", Spot.ABOVE_LEFT), wild(Spot.RIGHT)))),
            new Scene("siege_orders", List.of(
                    step("Form up.", "The horn begins it.", kin(Spot.LEFT), item("minecraft:goat_horn", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Click a way in.", "A gate, the wall or a tower.", you(Spot.LEFT), key("orders", Spot.ABOVE_LEFT), kin(Spot.MID), item("minecraft:stone_bricks", Spot.RIGHT)),
                    step("They work the engines.", "Four to a tower, two to a catapult.", kin(Spot.LEFT), kin(Spot.MID), item("minecraft:iron_block", Spot.RIGHT)))),
            new Scene("siege_ends", List.of(
                    step("Fight your way in.", "Whoever you beat is missing next time.", you(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)),
                    step("Or keep your camp.", "They eat a day of food each day.", you(Spot.LEFT), item("primordia:war_banner", Spot.MID), item("minecraft:bread", Spot.RIGHT)),
                    step("Or draw them out.", "They come when your camp is weak.", item("primordia:war_banner", Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)))),
            new Scene("city_taken", List.of(
                    step("Say what becomes of it.", "Mercy, pillage or devastate.", you(Spot.LEFT), item("minecraft:bell", Spot.MID), wild(Spot.RIGHT)),
                    step("Deal with its troops.", "Captives, or guards of yours.", kin(Spot.LEFT), item("minecraft:iron_bars", Spot.MID), wild(Spot.RIGHT)),
                    step("Leave enough of them there.", "One for every 6 citizens.", kin(Spot.LEFT), item("minecraft:shield", Spot.ABOVE_MID), kin(Spot.RIGHT)))),
            new Scene("conquest", List.of(
                    step("Raise the last banner.", "Space opens, and so does this.", you(Spot.LEFT), item("minecraft:yellow_banner", Spot.MID), kin(Spot.RIGHT)),
                    step("Look for land.", "About ten minutes, at no cost.", you(Spot.LEFT), item("primordia:atlas", Spot.MID)),
                    step("Open the conquest.", "Once in a world.", you(Spot.LEFT), item("primordia:town_hall", Spot.MID), wild(Spot.RIGHT)),
                    step("Take every city and castle.", "What you came with stays safe.", you(Spot.LEFT), item("primordia:war_banner", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("town_wars", List.of(
                    step("Name a town your rival.", "Both towns must be Open.", you(Spot.LEFT), item("minecraft:white_banner", Spot.MID), kin(Spot.RIGHT)),
                    step("Declare war a full day later.", "For tribute, or for one city.", you(Spot.LEFT), item("primordia:atlas", Spot.MID), kin(Spot.RIGHT)),
                    step("Hold the square at dusk.", "Dawn means they held.", you(Spot.LEFT), item("primordia:war_banner", Spot.MID), kin(Spot.RIGHT)),
                    step("One siege ends the war.", "Nobody dies, nothing is dropped.", you(Spot.LEFT), item("minecraft:bell", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("allies", List.of(
                    step("A newcomer is a guest.", "For one day of play: doors, no chests.", you(Spot.LEFT), item("minecraft:oak_door", Spot.MID), wild(Spot.RIGHT)),
                    step("Pick your home town.", "Live here, on the team menu.", you(Spot.LEFT), item("primordia:town_hall", Spot.RIGHT)),
                    step("Help an ally.", "Your Signal Post takes you to their Hall.", you(Spot.LEFT), item("primordia:signal_post", Spot.MID), item("primordia:town_hall", Spot.RIGHT)))),
            new Scene("offices", List.of(
                    step("Three players or more?", "Share the work of leading.", you(Spot.LEFT), kin(Spot.MID), kin(Spot.RIGHT)),
                    step("Give each an office.", "Marshal, Envoy or Treasurer.", item("minecraft:iron_sword", Spot.LEFT), item("minecraft:writable_book", Spot.MID), item("minecraft:emerald", Spot.RIGHT)),
                    step("They act for the town.", "Each in one area only.", kin(Spot.LEFT), item("primordia:war_banner", Spot.ABOVE_MID), wild(Spot.RIGHT)))),
            new Scene("endings", List.of(
                    step("See the three ways to finish.", "On the Towns page, from 6 cities.", you(Spot.LEFT), item("primordia:town_hall", Spot.MID), item("primordia:spire_stone", Spot.RIGHT)),
                    step("Win every city yourselves.", "Then raise the last banner.", you(Spot.LEFT), item("minecraft:white_banner", Spot.MID), item("primordia:spire_stone", Spot.RIGHT)),
                    step("Or pay for a last act.", "Every city left joins in one night.", item("minecraft:bell", Spot.LEFT), item("minecraft:white_banner", Spot.MID), kin(Spot.RIGHT)),
                    step("Or make them all your allies.", "Each keeps its ruler and colour.", you(Spot.LEFT), item("minecraft:poppy", Spot.ABOVE_MID), wild(Spot.RIGHT)))),
            new Scene("spire", List.of(
                    step("Win the cities on your Atlas.", "Each one is a banner.", item("primordia:atlas", Spot.LEFT), item("minecraft:white_banner", Spot.MID), wild(Spot.RIGHT)),
                    step("Build the Unity Spire.", "Its Blueprint is at the Town Hall.", item("primordia:town_blueprint", Spot.LEFT), item("primordia:spire_stone", Spot.MID), you(Spot.RIGHT)),
                    step("Raise the last banner.", "Your leader uses the Spire Stone.", you(Spot.LEFT), item("primordia:spire_stone", Spot.MID), item("minecraft:white_banner", Spot.ABOVE_MID)),
                    step("A star falls at nightfall.", "Take the Star Core from the crater.", you(Spot.LEFT), item("primordia:star_core", Spot.RIGHT), glyph("gem_dna", Spot.ABOVE_LEFT)))),
            new Scene("grand_acts", List.of(
                    step("Win cities for your town.", "How you played sets what you get.", item("minecraft:white_banner", Spot.LEFT), item("primordia:spire_stone", Spot.MID), wild(Spot.RIGHT)),
                    step("Pick a grand act on the Towns page.", "Your leader or a steward calls it.", you(Spot.LEFT), item("primordia:spire_stone", Spot.MID)),
                    step("Strike a city at any time.", "In your siege, once the fight starts.", item("primordia:war_banner", Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)),
                    step("A last act needs a vote.", "More than half of you must say yes.", you(Spot.LEFT), kin(Spot.MID), kin(Spot.RIGHT)))),
            new Scene("voyage", List.of(
                    step("Craft a Launch Pad from the Star Core.", "Place it on your town's land.", item("primordia:star_core", Spot.LEFT), item("minecraft:crafting_table", Spot.MID), item("primordia:launch_pad", Spot.RIGHT)),
                    step("Use the pad to build a Dart.", "Iron, glass and more.", you(Spot.LEFT), item("primordia:launch_pad", Spot.MID), item("minecraft:iron_ingot", Spot.ABOVE_MID)),
                    step("Step in and fly.", "W where you look. Jump climbs.", you(Spot.LEFT), item("primordia:launch_pad", Spot.RIGHT), key("sneak", Spot.ABOVE_LEFT)),
                    step("Use the pad to call it back.", "A dock mends its hull.", item("primordia:launch_pad", Spot.LEFT), kin(Spot.RIGHT), item("minecraft:chest", Spot.ABOVE_RIGHT)))),
            new Scene("galaxy", List.of(
                    step("Open the galaxy map from the helm.", "Press [key:map].", you(Spot.LEFT), key("map", Spot.ABOVE_LEFT), item("minecraft:spyglass", Spot.RIGHT)),
                    step("Pick a planet to set a course.", "Scroll out to see the stars.", you(Spot.LEFT), item("minecraft:spyglass", Spot.MID), item("minecraft:compass", Spot.RIGHT)),
                    step("Warp to a dim star to chart it.", "It counts toward a badge.", you(Spot.LEFT), item("minecraft:nether_star", Spot.MID), glyph("gem_dna", Spot.ABOVE_MID)),
                    step("Warp home from anywhere.", "Going home is free.", item("minecraft:nether_star", Spot.LEFT), you(Spot.MID), item("primordia:launch_pad", Spot.RIGHT)))),
            new Scene("deep", List.of(
                    step("Climb to y 320.", "You come out beside your planet.", you(Spot.LEFT), item("primordia:launch_pad", Spot.RIGHT), item("minecraft:elytra", Spot.ABOVE_LEFT)),
                    step("Follow the gold mark on the strip.", "It is your course.", you(Spot.LEFT), item("minecraft:compass", Spot.MID), item("minecraft:ender_pearl", Spot.RIGHT)),
                    step("Fly into the planet's air to land.", "You come down over that side of it.", you(Spot.LEFT), item("minecraft:ender_pearl", Spot.MID), item("minecraft:grass_block", Spot.RIGHT)),
                    step("Leave the ship to mine an asteroid.", "There is no air. Be quick.", you(Spot.LEFT), item("minecraft:iron_pickaxe", Spot.ABOVE_LEFT), item("minecraft:iron_ore", Spot.RIGHT)))),
            new Scene("planets", List.of(
                    step("Look at a creature and use the lens.", "Each species pays DNA once.", you(Spot.LEFT), item("primordia:survey_lens", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Use it on nothing to find the Waymark.", "The planet's apex guards it.", you(Spot.LEFT), item("primordia:survey_lens", Spot.MID), wild(Spot.RIGHT)),
                    step("Survey every species to calm the apex.", "Each apex answers one display.", you(Spot.LEFT), glyph("display_glow", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Take the Waymark's mark.", "The apex leaves the planet's parts.", you(Spot.LEFT), item("primordia:genetic_sample", Spot.MID), glyph("gem_dna", Spot.ABOVE_MID)))),
            new Scene("small_finds", List.of(
                    step("Use what you find.", "Each player gets a share.", you(Spot.LEFT), item("minecraft:amethyst_cluster", Spot.MID)),
                    step("Look at cave walls.", "Seams show where rock is open.", you(Spot.LEFT), item("primordia:moonpearl_seam", Spot.RIGHT)),
                    step("Six pieces make gear.", "Or blocks and lamps.", item("primordia:moonpearl", Spot.LEFT), item("primordia:moonpearl_lamp", Spot.RIGHT)))),
            new Scene("tribes", List.of(
                    step("Find a camp by its smoke.", "Nobody may build inside its ring.", you(Spot.LEFT), item("minecraft:campfire", Spot.MID), item("primordia:survey_lens", Spot.ABOVE_LEFT)),
                    step("Give the chief food, or drop it by the fire.", "Gifts win them as far as Friendly.", you(Spot.LEFT), item("minecraft:bread", Spot.MID), wild(Spot.RIGHT)),
                    step("Do what the chief asks.", "A need met is the best thing you can do.", you(Spot.LEFT), item("minecraft:fern", Spot.MID), wild(Spot.RIGHT)),
                    step("Win every camp over.", "Friendly camps join you as allies.", you(Spot.LEFT), glyph("gem_dna", Spot.ABOVE_MID), wild(Spot.RIGHT)))),
            new Scene("planet_cities", List.of(
                    step("Walk up to the gate unarmed.", "It opens unless the city dislikes you.", you(Spot.LEFT), item("minecraft:iron_bars", Spot.MID), wild(Spot.RIGHT)),
                    step("Talk to the governor in the hall.", "Do its requests, and it will think better of you.", you(Spot.LEFT), item("minecraft:bundle", Spot.MID), wild(Spot.RIGHT)),
                    step("Trade at the market.", "At Friendly it sells you its own good.", you(Spot.LEFT), item("minecraft:emerald", Spot.MID), wild(Spot.RIGHT)),
                    step("Win every city over.", "Its people start as your allies in space.", you(Spot.LEFT), glyph("gem_dna", Spot.ABOVE_MID), wild(Spot.RIGHT)))),
            new Scene("kiln", List.of(
                    step("Earn a Rift drive.", "Chart stars and buy it, or ally with an empire.", you(Spot.LEFT), item("primordia:survey_lens", Spot.MID), glyph("display_glow", Spot.ABOVE_MID)),
                    step("Wear a part from every planet.", "The Kiln is every hazard at once.", you(Spot.LEFT), item("primordia:genetic_sample", Spot.ABOVE_LEFT), item("primordia:kiln_fire", Spot.RIGHT)),
                    step("Answer the Keeper in all four displays.", "Or fight it.", you(Spot.LEFT), glyph("display_glow", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Use the hearth to rekindle the Kiln.", "You get the Starseed and a Kiln Fire.", you(Spot.LEFT), item("primordia:kiln_fire", Spot.MID), item("primordia:starseed", Spot.RIGHT)))),
            new Scene("pack_senses", List.of(
                    step("It stops and stares.", "There is danger you haven't seen.", you(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)),
                    step("Night eyes see in the dark.", "Eyes need a clear view.", kin(Spot.LEFT), item("minecraft:spyglass", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Ears hear beyond a wall.", "And what is behind it.", kin(Spot.LEFT), item("minecraft:stone", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("pack_fight", List.of(
                    step("Look at a creature for its Might.", "One number for how strong it is.", you(Spot.LEFT), glyph("icon_level", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Each takes its place round a boss.", "Bruisers in front, Healers far out.", kin(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)),
                    step("Hold [key:orders] for fight commands.", "A tap sends all at your target.", you(Spot.LEFT), key("orders", Spot.ABOVE_LEFT), wild(Spot.RIGHT)))),
            new Scene("creature_care", List.of(
                    step("Brush your creature.", "It sheds something once a day.", you(Spot.LEFT), item("minecraft:brush", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Give a hauler saddlebags.", "Use a chest on it.", you(Spot.LEFT), item("minecraft:chest", Spot.MID), wild(Spot.RIGHT)),
                    step("Carry Pack Rations.", "Each heals 4 hearts.", you(Spot.LEFT), item("primordia:pack_ration", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("tidepool_boss", List.of(
                    step("A great shadow glides past.", "From step 3. It leaves you be.", you(Spot.LEFT), item("minecraft:kelp", Spot.MID), wild(Spot.RIGHT)),
                    step("Bite it at step 4 to start.", "Watch for its gulp and sweep.", you(Spot.LEFT), glyph("ability_lunge", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Bite the weak spot that glows.", "Only that bite counts.", you(Spot.LEFT), glyph("gem_dna", Spot.ABOVE_MID), wild(Spot.RIGHT)))),
            new Scene("bosses", List.of(
                    step("Dodge its big move.", "Red glints can't be braced.", you(Spot.LEFT), glyph("ability_roar", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Strike while it pants.", "Its head is down, its hide open.", you(Spot.LEFT), item("minecraft:iron_sword", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("A roar starts a new phase.", "It throws everyone back.", kin(Spot.LEFT), glyph("ability_roar", Spot.ABOVE_RIGHT), wild(Spot.RIGHT)),
                    step("Share the work.", "Each extra player makes it tougher.", you(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)))),
            new Scene("unrest", List.of(
                    step("Lords conquer a city.", "Its people don't forget.", kin(Spot.LEFT), wild(Spot.RIGHT)),
                    step("Hunger and robbers.", "They blame their ruler.", item("minecraft:bread", Spot.LEFT), wild(Spot.RIGHT)),
                    step("They throw the ruler out.", "A new war begins.", kin(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)))),
            new Scene("siege_vehicles", List.of(
                    step("Open the siege camp.", "Use your War Banner.", you(Spot.LEFT), item("primordia:war_banner", Spot.MID), item("primordia:vehicle_workshop", Spot.RIGHT)),
                    step("A catapult breaks the gate.", "It silences engines too.", kin(Spot.LEFT), item("minecraft:stone", Spot.MID), item("minecraft:iron_door", Spot.RIGHT)),
                    step("A siege tower takes you over.", "Hold the winch for 10 seconds.", you(Spot.LEFT), item("minecraft:ladder", Spot.MID), item("minecraft:iron_door", Spot.RIGHT)),
                    step("Knocked out vehicles come home.", "Mend them at the Workshop.", item("primordia:vehicle_workshop", Spot.LEFT), you(Spot.MID), item("minecraft:iron_ingot", Spot.ABOVE_MID)))),
            new Scene("last_stand", List.of(
                    step("Take the square.", "The governor steps up to the bell.", you(Spot.LEFT), kin(Spot.MID), wild(Spot.RIGHT)),
                    step("Fill its stagger bar.", "Stones and rams shake it too.", you(Spot.LEFT), item("minecraft:stone", Spot.ABOVE_RIGHT), wild(Spot.RIGHT)),
                    step("At a quarter health it yields.", "Then hold the bell rope.", you(Spot.LEFT), item("minecraft:bell", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("flight", List.of(
                    step("Look where you want to go.", "W goes, jump climbs.", you(Spot.LEFT), item("primordia:launch_pad", Spot.RIGHT), item("minecraft:compass", Spot.ABOVE_LEFT)),
                    step("Hold [key:look] to look about.", "The ship keeps its heading.", you(Spot.LEFT), key("look", Spot.ABOVE_LEFT), item("minecraft:spyglass", Spot.RIGHT)),
                    step("Friends take the other seats.", "[key:seat] moves you along.", you(Spot.LEFT), key("seat", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Press [key:inside] to get up.", "Walk about the ship in flight.", you(Spot.LEFT), key("inside", Spot.ABOVE_LEFT), item("minecraft:chest", Spot.RIGHT)))),
            new Scene("planet_tools", List.of(
                    step("Fit a planet tool to the belt.", "From rank 3.", item("primordia:launch_pad", Spot.LEFT), item("minecraft:piston", Spot.MID), item("primordia:moonsalt", Spot.RIGHT)),
                    step("Push air, heat or water.", "Once a day for each.", you(Spot.LEFT), item("minecraft:water_bucket", Spot.ABOVE_MID), item("minecraft:grass_block", Spot.RIGHT)),
                    step("Shape the ground below.", "Scroll for raise, lower, level, smooth.", you(Spot.LEFT), item("minecraft:piston", Spot.ABOVE_MID), item("minecraft:dirt", Spot.RIGHT)),
                    step("Dig a river line.", "Use it at each end.", you(Spot.LEFT), item("minecraft:water_bucket", Spot.MID), item("minecraft:sand", Spot.RIGHT)))),
            new Scene("friendly_tools", List.of(
                    step("Badges open these tools.", "The Shipyard names which.", item("primordia:launch_pad", Spot.LEFT), item("minecraft:amethyst_shard", Spot.MID), item("minecraft:firework_rocket", Spot.RIGHT)),
                    step("Cheer a people from the sky.", "They like your town more.", you(Spot.LEFT), item("minecraft:firework_rocket", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Work on a wild creature.", "Look at it, then use the tool.", you(Spot.LEFT), item("minecraft:golden_carrot", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Make a species of your own.", "Up to five go in the hold.", you(Spot.LEFT), item("minecraft:egg", Spot.ABOVE_MID), wild(Spot.RIGHT)))),
            new Scene("first_flights", List.of(
                    step("Fly through the marks.", "Seven, over your town.", you(Spot.LEFT), item("primordia:launch_pad", Spot.MID), item("minecraft:glowstone_dust", Spot.ABOVE_MID)),
                    step("Scan the wreck.", "It holds a drive for the stars.", you(Spot.LEFT), item("primordia:survey_lens", Spot.ABOVE_MID), item("minecraft:iron_block", Spot.RIGHT)),
                    step("Beat the drones, fly home.", "They come for you alone.", you(Spot.LEFT), item("minecraft:blaze_rod", Spot.MID), item("primordia:launch_pad", Spot.RIGHT)))),
            new Scene("world_breaker", List.of(
                    step("Fit a World breaker.", "Buy a Breaker charge.", item("primordia:launch_pad", Spot.LEFT), item("primordia:breaker_charge", Spot.RIGHT)),
                    step("Look at a planet, hold use.", "Keep still for 10 seconds.", you(Spot.LEFT), item("primordia:breaker_charge", Spot.ABOVE_MID)),
                    step("Empires remember it.", "They never forget.", you(Spot.LEFT), item("minecraft:fire_charge", Spot.ABOVE_MID), kin(Spot.RIGHT)))),
            new Scene("hailing", List.of(
                    step("Press Hail at an empire's star.", "Or talk to its envoy.", you(Spot.LEFT), item("minecraft:compass", Spot.ABOVE_LEFT), kin(Spot.RIGHT)),
                    step("Greet them your way.", "Friendly, proud or plain.", you(Spot.LEFT), glyph("display_dance", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Ask about their people.", "Learn what they honour.", you(Spot.LEFT), item("primordia:atlas", Spot.MID), kin(Spot.RIGHT)),
                    step("Answer their hails with [key:map].", "They warn before a war.", you(Spot.LEFT), key("map", Spot.ABOVE_LEFT), kin(Spot.RIGHT)))),
            new Scene("empire_jobs", List.of(
                    step("Open Jobs when you hail.", "Three are open at once.", you(Spot.LEFT), item("primordia:trade_tally", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Do the work together.", "Jobs belong to your town.", you(Spot.LEFT), item("primordia:survey_lens", Spot.MID), kin(Spot.RIGHT)),
                    step("Hand it in where you got it.", "For [money] and good will.", you(Spot.LEFT), item("primordia:glowmace", Spot.ABOVE_MID), kin(Spot.RIGHT)))),
            new Scene("diplomacy", List.of(
                    step("Sign a pact at standing 20.", "Their posts pay more.", you(Spot.LEFT), item("minecraft:paper", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Ally at 70.", "An ally lends you a ship.", you(Spot.LEFT), item("primordia:launch_pad", Spot.MID), kin(Spot.RIGHT)),
                    step("Buy a star along a pact.", "Your stars are never taken.", you(Spot.LEFT), item("minecraft:nether_star", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Beat three war parties.", "Then they cede a star.", you(Spot.LEFT), item("minecraft:blaze_rod", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("star_war", List.of(
                    step("At war, bomb their cities.", "Until the white flag goes up.", you(Spot.LEFT), item("minecraft:tnt", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Hold your fire 10 seconds.", "Then the city is your town's.", you(Spot.LEFT), item("minecraft:white_banner", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Take every city there.", "The star is your town's.", you(Spot.LEFT), item("minecraft:nether_star", Spot.ABOVE_MID)))),
            new Scene("raiders", List.of(
                    step("Corsairs circle and shoot.", "Fight, or fly until they give up.", you(Spot.LEFT), item("minecraft:blaze_rod", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Your colony calls for help.", "Get there within 5 minutes.", you(Spot.LEFT), item("primordia:outpost_kit", Spot.MID), wild(Spot.RIGHT)),
                    step("The Gloam guard the Kiln.", "Beat their cordon or make peace.", you(Spot.LEFT), item("primordia:kiln_fire", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("boarding", List.of(
                    step("Join collars and walk over.", "Its engines must be out.", you(Spot.LEFT), item("minecraft:iron_door", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Keep the engineer from the engines.", "Or the ship gets away.", you(Spot.LEFT), item("minecraft:redstone", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Beat the captain at the helm.", "They yield, and it is yours.", you(Spot.LEFT), wild(Spot.RIGHT), bar(0.25, Spot.ABOVE_RIGHT)))),
            new Scene("adventures", List.of(
                    step("Take one under Missions.", "Or find it by a relic.", you(Spot.LEFT), item("primordia:journal", Spot.ABOVE_MID)),
                    step("Follow the way to its site.", "The bar says what to do.", you(Spot.LEFT), item("minecraft:compass", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Finish it together.", "Everyone there is paid.", you(Spot.LEFT), kin(Spot.RIGHT), glyph("gem_dna", Spot.ABOVE_MID)))),
            new Scene("adventure_ways", List.of(
                    step("Each way suits a body.", "Chat names all three.", you(Spot.LEFT), item("minecraft:water_bucket", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Crouch to push or open.", "Then anybody walks through.", you(Spot.LEFT), item("minecraft:copper_door", Spot.ABOVE_MID)),
                    step("Bring the body you lack.", "A friend opens it for you.", you(Spot.LEFT), kin(Spot.RIGHT), item("minecraft:copper_door", Spot.ABOVE_MID)))),
            new Scene("gear", List.of(
                    step("Earn a badge on foot.", "It gives a piece of gear.", you(Spot.LEFT), item("primordia:gear_jump_pack", Spot.ABOVE_MID), glyph("gem_dna", Spot.RIGHT)),
                    step("Use it to put it on.", "It sits beside your armour.", you(Spot.LEFT), item("primordia:gear_shield_band", Spot.ABOVE_MID), item("minecraft:iron_chestplate", Spot.RIGHT)),
                    step("Use it from its key.", "Your helper gets to work.", you(Spot.LEFT), key("stance", Spot.ABOVE_LEFT), item("primordia:gear_mender", Spot.ABOVE_MID), kin(Spot.RIGHT)))),
            new Scene("catalogue", List.of(
                    step("Go near what you want to keep.", "It gets a card by itself.", you(Spot.LEFT), wild(Spot.RIGHT)),
                    step("Look under Story.", "Type anywhere to find one.", you(Spot.LEFT), item("primordia:journal", Spot.ABOVE_MID)),
                    step("Share a design you made.", "Others can copy it.", you(Spot.LEFT), item("primordia:ship_plan", Spot.ABOVE_MID), kin(Spot.RIGHT)))),
            new Scene("ranks", List.of(
                    step("Every badge tier adds points.", "Points make your rank.", you(Spot.LEFT), glyph("gem_dna", Spot.ABOVE_MID), item("primordia:survey_lens", Spot.RIGHT)),
                    step("Rank 3 opens planet tools.", "And the Beam and Seeker.", you(Spot.LEFT), glyph("icon_level", Spot.ABOVE_MID), item("minecraft:piston", Spot.RIGHT)),
                    step("Ranks 4 and 7 open bigger ships.", "Class B, then class C.", item("primordia:launch_pad", Spot.LEFT), glyph("icon_level", Spot.ABOVE_MID), you(Spot.RIGHT)))),
            new Scene("money", List.of(
                    step("Sell spice, or do a job.", "It goes straight into your purse.", you(Spot.LEFT), item("primordia:glowmace", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Pay into your town's fund.", "Stewards buy stars with it.", you(Spot.LEFT), item("primordia:town_hall", Spot.MID), kin(Spot.RIGHT)),
                    step("Change emeralds at a Trade Post.", "50 [money] each, with a daily limit.", you(Spot.LEFT), item("minecraft:emerald", Spot.ABOVE_MID), kin(Spot.RIGHT)))),
            new Scene("deeds", List.of(
                    step("Your four lives settle your philosophy.", "It is fixed when Voyage begins.", you(Spot.LEFT), item("primordia:launch_pad", Spot.MID), glyph("order_defend", Spot.ABOVE_MID)),
                    step("Press [key:power] at the helm.", "Your ship power, once a day.", you(Spot.LEFT), key("power", Spot.ABOVE_LEFT), wild(Spot.RIGHT)),
                    step("Earn badges for your deeds.", "Each tier pays DNA once.", you(Spot.LEFT), item("primordia:survey_lens", Spot.MID), glyph("gem_dna", Spot.ABOVE_MID)))),
            new Scene("past_powers", List.of(
                    step("How you played stays with you.", "One power for each stage.", you(Spot.MID), glyph("gem_dna", Spot.ABOVE_MID)),
                    step("They are always on.", "No key, no cost.", you(Spot.LEFT), item("primordia:launch_pad", Spot.RIGHT)),
                    step("Look under Space in your Journal.", "It shows all four.", you(Spot.LEFT), key("journal", Spot.MID)))),
            new Scene("shipyard", List.of(
                    step("Use the pad with your ship on it.", "The Shipyard opens.", you(Spot.LEFT), item("primordia:launch_pad", Spot.MID), kin(Spot.RIGHT)),
                    step("Take a part, then click a gold place.", "Mirror builds both sides.", item("primordia:launch_pad", Spot.LEFT), item("minecraft:blaze_rod", Spot.MID), item("minecraft:chest", Spot.RIGHT)),
                    step("Clear the red numbers of the flight check.", "Check shows you where.", you(Spot.LEFT), glyph("order_defend", Spot.ABOVE_MID), item("primordia:launch_pad", Spot.RIGHT)),
                    step("Pay for what you add.", "What comes off comes back.", you(Spot.LEFT), item("minecraft:iron_ingot", Spot.ABOVE_MID), item("primordia:launch_pad", Spot.RIGHT)))),
            new Scene("dry_dock", List.of(
                    step("Put materials in a chest by the pad.", "Then press Build.", you(Spot.LEFT), item("minecraft:chest", Spot.MID), item("primordia:launch_pad", Spot.RIGHT)),
                    step("Write a Ship Plan on paper.", "A friend can build from it.", you(Spot.LEFT), item("primordia:ship_plan", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Keep more ships in the hangar.", "One is out at a time.", item("primordia:launch_pad", Spot.LEFT), you(Spot.MID), item("primordia:ship_plan", Spot.RIGHT)))),
            new Scene("ship_makers", List.of(
                    step("Hail an empire at its star.", "Open its Shipyard.", you(Spot.LEFT), glyph("order_defend", Spot.ABOVE_MID), kin(Spot.RIGHT)),
                    step("Buy a licence with [money].", "Then build that module.", you(Spot.LEFT), item("primordia:trade_tally", Spot.ABOVE_MID), item("primordia:launch_pad", Spot.RIGHT)),
                    step("Claim a hulk, or strip it.", "You have five minutes.", you(Spot.LEFT), item("minecraft:iron_ingot", Spot.MID), item("primordia:ship_plan", Spot.RIGHT)))),
            new Scene("ship_inside", List.of(
                    step("Use the bay door to go in.", "Or press [key:inside] in your seat.", you(Spot.LEFT), key("inside", Spot.ABOVE_LEFT), item("primordia:launch_pad", Spot.RIGHT)),
                    step("Make the rooms your own.", "They travel with the ship.", you(Spot.LEFT), item("minecraft:chest", Spot.MID), item("minecraft:furnace", Spot.RIGHT)),
                    step("Use the door to go out.", "Sneak and use it for the pad.", you(Spot.LEFT), key("sneak", Spot.ABOVE_LEFT), item("primordia:launch_pad", Spot.RIGHT)))),
            new Scene("docking", List.of(
                    step("Bring two collars together.", "Within 24 blocks, and hold still.", item("primordia:launch_pad", Spot.LEFT), item("primordia:launch_pad", Spot.RIGHT)),
                    step("Press [key:dock] to ask.", "Your friend presses it to agree.", you(Spot.LEFT), key("dock", Spot.ABOVE_LEFT), kin(Spot.RIGHT)),
                    step("Use the hatch to cross.", "Undock, and you are back home.", you(Spot.LEFT), item("minecraft:iron_door", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("ship_power", List.of(
                    step("Fit a bigger reactor.", "It opens the next class.", item("primordia:launch_pad", Spot.LEFT), item("minecraft:iron_ingot", Spot.MID), item("minecraft:ender_eye", Spot.RIGHT)),
                    step("Pick a system, then move a pip.", "Two past full is a boost.", you(Spot.LEFT), item("minecraft:glowstone_dust", Spot.ABOVE_MID), item("primordia:launch_pad", Spot.RIGHT)),
                    step("Press [key:seat] to change seats.", "The engineer shares the power.", kin(Spot.LEFT), key("seat", Spot.ABOVE_LEFT), you(Spot.RIGHT)))),
            new Scene("ship_tools", List.of(
                    step("Fit tools onto the ship's belt.", "A bigger hull holds more.", item("primordia:launch_pad", Spot.LEFT), item("minecraft:iron_ingot", Spot.MID), item("minecraft:ender_eye", Spot.RIGHT)),
                    step("Pick a tool and use it.", "Attack fires, use works tools.", you(Spot.LEFT), item("minecraft:blaze_rod", Spot.MID), wild(Spot.RIGHT)),
                    step("Hold the Lift beam over a creature.", "Attack sets it down again.", you(Spot.LEFT), item("minecraft:ender_pearl", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Charge at your pad.", "Or slowly, in daylight.", item("primordia:launch_pad", Spot.LEFT), you(Spot.MID), item("minecraft:daylight_detector", Spot.RIGHT)))),
            new Scene("space_weapons", List.of(
                    step("Shoot down ships, or strip hulks.", "They teach weapon parts for your body.", item("primordia:launch_pad", Spot.LEFT), item("primordia:genetic_sample", Spot.ABOVE_MID), you(Spot.RIGHT)),
                    step("Ranged mode, then attack to fire.", "Blue parts stun and never kill.", you(Spot.LEFT), wild(Spot.RIGHT), key("ability4", Spot.ABOVE_LEFT), glyph("ability_stun", Spot.ABOVE_MID)),
                    step("At 1 health it is knocked out.", "It lies there for a minute.", you(Spot.LEFT), wild(Spot.RIGHT), bar(0.05, Spot.ABOVE_RIGHT)),
                    step("Greet it and win it over.", "Displays and food, as usual.", you(Spot.MID), wild(Spot.RIGHT), glyph("display_dance", Spot.ABOVE_MID), glyph("rapport", Spot.ABOVE_RIGHT)))),
            new Scene("colonies", List.of(
                    step("Use an Outpost Kit on a planet.", "Better planets hold more colonies.", you(Spot.LEFT), item("primordia:outpost_kit", Spot.MID), kin(Spot.RIGHT)),
                    step("Build it with your Town Blueprint.", "Paid from your town's stockpile.", you(Spot.LEFT), item("primordia:town_blueprint", Spot.ABOVE_LEFT), kin(Spot.MID), kin(Spot.RIGHT)),
                    step("Goods come home every dawn.", "To the chests by your Launch Pad.", item("primordia:outpost_kit", Spot.LEFT), item("minecraft:quartz", Spot.ABOVE_MID), item("minecraft:chest", Spot.RIGHT)),
                    step("Park your ship to carry more.", "It charges there for free.", kin(Spot.LEFT), item("primordia:launch_pad", Spot.MID), item("minecraft:chest", Spot.ABOVE_RIGHT)))),
            new Scene("colony_soldiers", List.of(
                    step("Use the Outpost block.", "Open Soldiers and send some.", you(Spot.LEFT), item("primordia:outpost_kit", Spot.MID), kin(Spot.RIGHT)),
                    step("They are there at dawn.", "Up to 12 at one colony.", kin(Spot.LEFT), item("primordia:outpost_kit", Spot.MID), kin(Spot.RIGHT)),
                    step("Use food on the block.", "If it runs out, spice pays.", you(Spot.LEFT), item("minecraft:bread", Spot.ABOVE_LEFT), item("primordia:outpost_kit", Spot.MID), kin(Spot.RIGHT)),
                    step("They fight when raiders come.", "You need not be there.", kin(Spot.LEFT), item("primordia:outpost_kit", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("colony_vehicles", List.of(
                    step("Finish a Works at a colony.", "It builds your designs.", you(Spot.LEFT), item("primordia:town_blueprint", Spot.ABOVE_LEFT), item("primordia:outpost_kit", Spot.RIGHT)),
                    step("Open Vehicles and press Build.", "Paid from the barrels there.", you(Spot.LEFT), item("minecraft:barrel", Spot.MID), item("primordia:outpost_kit", Spot.RIGHT)),
                    step("It hauls every dawn.", "Spice or minerals, as you pick.", item("minecraft:barrel", Spot.LEFT), item("primordia:outpost_kit", Spot.MID), kin(Spot.RIGHT)))),
            new Scene("gloam_raids", List.of(
                    step("A raid is called a day ahead.", "Near the Gloam's space.", you(Spot.LEFT), item("primordia:outpost_kit", Spot.RIGHT)),
                    step("Post soldiers for tomorrow.", "Defence 3 holds them off.", kin(Spot.LEFT), item("minecraft:bread", Spot.MID), item("primordia:outpost_kit", Spot.RIGHT)),
                    step("Or be there and beat them.", "3 wins thin their stops.", you(Spot.LEFT), item("primordia:outpost_kit", Spot.RIGHT)))),
            new Scene("terraforming", List.of(
                    step("Stand climate devices by your colony.", "Within 48 blocks of it.", you(Spot.LEFT), item("primordia:air_pump", Spot.MID), item("primordia:outpost_kit", Spot.RIGHT)),
                    step("The gauges move every dawn.", "Bring all three close to 50.", item("primordia:heater", Spot.LEFT), item("minecraft:dirt", Spot.MID), item("minecraft:grass_block", Spot.RIGHT)),
                    step("Fill a row of life for each level.", "Three plants and three herds.", item("minecraft:sweet_berries", Spot.LEFT), item("minecraft:oak_sapling", Spot.MID), wild(Spot.RIGHT)),
                    step("A Living planet is safe ground.", "Walk there with no gear.", you(Spot.LEFT), item("minecraft:oak_sapling", Spot.MID), item("minecraft:poppy", Spot.RIGHT)))),
            new Scene("world_gifts", List.of(
                    step("Pick a kind of world.", "The galaxy map says what each is good for.", you(Spot.LEFT), item("minecraft:spyglass", Spot.MID), item("minecraft:magma_block", Spot.RIGHT)),
                    step("Work close to your colony.", "Within 48 blocks of its Outpost block.", you(Spot.LEFT), item("primordia:outpost_kit", Spot.MID), item("minecraft:furnace", Spot.RIGHT)),
                    step("Send what it makes to the next world.", "Glass and packed ice make climate devices.", item("minecraft:glass", Spot.LEFT), item("minecraft:packed_ice", Spot.MID), item("primordia:cooler", Spot.RIGHT)),
                    step("Settle the planet.", "Its hardship is gone, and its gift stays.", you(Spot.LEFT), item("minecraft:grass_block", Spot.MID), item("minecraft:oak_sapling", Spot.RIGHT)))),
            new Scene("planet_peoples", List.of(
                    step("Some planets have people.", "Look for fires and city lights.", you(Spot.LEFT), item("minecraft:campfire", Spot.MID), item("minecraft:bell", Spot.RIGHT)),
                    step("Come in peace.", "A crowd comes out to stare.", item("primordia:launch_pad", Spot.ABOVE_LEFT), wild(Spot.MID), wild(Spot.RIGHT)),
                    step("Hurt a city and it shoots back.", "For three days, at your team's ships.", item("minecraft:stone_bricks", Spot.LEFT), item("minecraft:arrow", Spot.ABOVE_MID), item("primordia:launch_pad", Spot.ABOVE_RIGHT)),
                    step("Cities trade, or go to war.", "The one that wins reaches for space.", item("minecraft:red_banner", Spot.LEFT), item("minecraft:iron_sword", Spot.MID), item("minecraft:yellow_banner", Spot.RIGHT)))),
            new Scene("sickness", List.of(
                    step("A planet falls sick.", "The map marks its star.", wild(Spot.LEFT), item("minecraft:slime_ball", Spot.ABOVE_LEFT), item("minecraft:compass", Spot.RIGHT)),
                    step("Find the sick herds.", "They cough green.", you(Spot.LEFT), wild(Spot.MID), item("minecraft:slime_ball", Spot.ABOVE_MID)),
                    step("Destroy 6 with the ship's weapons.", "The Lift beam counts too.", item("primordia:launch_pad", Spot.LEFT), item("minecraft:fire_charge", Spot.ABOVE_MID), wild(Spot.RIGHT)),
                    step("Cured, it pays.", "Run out of days and the species is gone.", you(Spot.LEFT), item("minecraft:emerald", Spot.MID), item("minecraft:poppy", Spot.RIGHT)))),
            new Scene("empires", List.of(
                    step("Your outpost gathers spice.", "Collect it at the Outpost block.", kin(Spot.LEFT), item("primordia:outpost_kit", Spot.MID), item("primordia:moonsalt", Spot.ABOVE_RIGHT)),
                    step("Sell it at a Trade Post.", "By the lot of 4, for [money].", you(Spot.LEFT), item("primordia:glowmace", Spot.ABOVE_MID), item("primordia:trade_tally", Spot.RIGHT)),
                    step("Far spice pays more.", "Prices drop as you sell.", item("primordia:moonsalt", Spot.LEFT), item("primordia:launch_pad", Spot.MID), item("primordia:trade_tally", Spot.ABOVE_RIGHT)),
                    step("Befriend an empire, or fight it.", "Gifts of spice raise your standing.", you(Spot.LEFT), item("primordia:frostclove", Spot.MID), wild(Spot.RIGHT)))),
            new Scene("migration", List.of(
                    step("You catch a Migration Scent.", "At levels 2, 3 and 4.", you(Spot.LEFT), item("primordia:migration_scent", Spot.ABOVE_LEFT), glyph("icon_level", Spot.RIGHT)),
                    step("Follow it with your pack.", "At least half of them.", you(Spot.LEFT), wild(Spot.MID), wild(Spot.RIGHT)),
                    step("Place a Nest within 3 days.", "DNA and more room. The old Nest stays.", you(Spot.LEFT), item("primordia:nest", Spot.MID), glyph("gem_dna", Spot.ABOVE_MID)))),
            new Scene("herd_nests", List.of(
                    step("Every herd has a home nest.", "Out in the wild.", item("primordia:herd_nest", Spot.MID), wild(Spot.LEFT), wild(Spot.RIGHT)),
                    step("Friendly herds heal you there.", "And may leave you a gift.", you(Spot.LEFT), item("primordia:herd_nest", Spot.MID), glyph("icon_health", Spot.ABOVE_LEFT)),
                    step("Hostile herds defend it.", "Keep your distance.", you(Spot.LEFT), item("primordia:herd_nest", Spot.MID), wild(Spot.RIGHT), glyph("ability_roar", Spot.ABOVE_RIGHT)))),
            new Scene("home_finds", List.of(
                    step("You come upon a find.", "Out in new land.", you(Spot.LEFT), item("minecraft:bone_block", Spot.MID), glyph("gem_dna", Spot.ABOVE_MID)),
                    step("Win the guards over, or beat them.", "Not both.", you(Spot.LEFT), wild(Spot.RIGHT), glyph("rapport", Spot.ABOVE_RIGHT)),
                    step("Dig the ribs, then the skull.", "A part, once for each player.", you(Spot.LEFT), item("minecraft:suspicious_gravel", Spot.MID), item("minecraft:bone", Spot.ABOVE_MID)),
                    step("Sneak bones from a sleeping giant.", "Or fell it.", you(Spot.LEFT), item("minecraft:bone", Spot.MID), wild(Spot.RIGHT), key("sneak", Spot.ABOVE_LEFT)))),
            new Scene("low_finds", List.of(
                    step("Follow the hint.", "Within 56 blocks of a find below.", you(Spot.LEFT), item("minecraft:nautilus_shell", Spot.RIGHT)),
                    step("Under the sea, look for bubbles.", "Warm chimneys heal you.", you(Spot.LEFT), item("minecraft:basalt", Spot.RIGHT), glyph("icon_health", Spot.ABOVE_LEFT)),
                    step("In the rock, look for a hollow.", "Three ways lead in.", you(Spot.LEFT), item("minecraft:amethyst_block", Spot.MID), glyph("gem_dna", Spot.ABOVE_MID)))),
            new Scene("free_peoples", List.of(
                    step("Find a free tribe.", "Three live near where you began.", you(Spot.LEFT), item("minecraft:campfire", Spot.MID), wild(Spot.RIGHT)),
                    step("Keep the peace, or don't.", "It fights back, but won't chase you far.", you(Spot.LEFT), wild(Spot.RIGHT)),
                    step("City folk shove you out.", "It never hurts.", wild(Spot.LEFT), item("minecraft:stone_bricks", Spot.ABOVE_LEFT), you(Spot.RIGHT)))),
            new Scene("meeting_stones", List.of(
                    step("Find a ring of stones.", "On dry land, near a camp below.", you(Spot.LEFT), item("minecraft:prismarine_bricks", Spot.RIGHT)),
                    step("Right-click who waits there.", "By day only.", you(Spot.LEFT), wild(Spot.RIGHT)),
                    step("Swap what they can't make.", "Glass for the sea, string for the caves.", item("minecraft:glass", Spot.LEFT), item("primordia:air_sac", Spot.ABOVE_LEFT), item("minecraft:string", Spot.RIGHT), item("primordia:glow_jar", Spot.ABOVE_RIGHT)))),
            new Scene("handy", List.of(
                    step("Compass on a sign.", "It points to your home and more.", you(Spot.LEFT), item("minecraft:compass", Spot.ABOVE_LEFT), item("minecraft:oak_sign", Spot.RIGHT)),
                    step("Brush a Fossil.", "Slower, but better odds of a part.", you(Spot.LEFT), item("minecraft:brush", Spot.ABOVE_LEFT), item("primordia:fossil", Spot.RIGHT)),
                    step("Place a Fossil Bench in a village.", "A Paleontologist sets up shop there.", you(Spot.LEFT), item("primordia:fossil_bench", Spot.MID), item("minecraft:emerald", Spot.ABOVE_MID)))),
            new Scene("eggs", List.of(
                    step("Crouch-feed two of a kind.", "Adults of the same species.", wild(Spot.LEFT), item("minecraft:apple", Spot.ABOVE_MID), wild(Spot.RIGHT), key("sneak", Spot.ABOVE_LEFT)),
                    step("Keep their egg warm.", "Moss, a Nest or a fire.", item("primordia:creature_egg", Spot.LEFT), item("minecraft:moss_block", Spot.MID), item("minecraft:campfire", Spot.RIGHT)),
                    step("What is near changes it.", "In snow it grows fur.", item("primordia:creature_egg", Spot.LEFT), item("minecraft:snow_block", Spot.MID), item("minecraft:ice", Spot.RIGHT)),
                    step("You raise the hatchling.", "Feed it to grow it up.", you(Spot.LEFT), wild(Spot.RIGHT), item("minecraft:apple", Spot.ABOVE_MID)))),
            new Scene("hatchery", List.of(
                    step("Snow gives it fur.", "In its first third.", item("minecraft:snow_block", Spot.LEFT), item("primordia:creature_egg", Spot.MID), item("minecraft:ice", Spot.RIGHT)),
                    step("Fire makes it slim.", "In its second third. Cold makes it bulky.", item("primordia:creature_egg", Spot.LEFT), item("minecraft:campfire", Spot.RIGHT)),
                    step("A bell calls a Guard.", "In its last third, it hears work.", item("primordia:creature_egg", Spot.LEFT), item("minecraft:bell", Spot.RIGHT)))),
            new Scene("egg_thieves", List.of(
                    step("A thief takes your egg.", "It glows as it runs.", wild(Spot.LEFT), item("primordia:creature_egg", Spot.ABOVE_LEFT), item("primordia:nest", Spot.RIGHT)),
                    step("Catch it.", "It drops the egg, as far along as it was.", you(Spot.LEFT), wild(Spot.RIGHT), item("primordia:creature_egg", Spot.ABOVE_MID)),
                    step("Put a decoy out.", "A Turtle Egg nearer to them goes first.", wild(Spot.LEFT), item("minecraft:turtle_egg", Spot.MID), item("primordia:creature_egg", Spot.RIGHT)))),
            new Scene("remains", List.of(
                    step("Take a part from remains.", "Look at it and right-click.", you(Spot.LEFT), wild(Spot.RIGHT), item("minecraft:bone", Spot.ABOVE_RIGHT)),
                    step("Your journal learns it.", "After a clean kill, or from a friend.", you(Spot.LEFT), item("primordia:journal", Spot.RIGHT)),
                    step("Learn the whole body.", "Then wear its colours.", wild(Spot.LEFT), item("primordia:journal", Spot.RIGHT)))),
            new Scene("territory", List.of(
                    step("Raise a Scent Post.", "Strangers know whose ground it is.", item("primordia:scent_post", Spot.MID), you(Spot.LEFT), wild(Spot.RIGHT)),
                    step("Fly a Species Banner.", "Your colours and your name.", item("primordia:species_banner", Spot.MID), you(Spot.LEFT)),
                    step("Fill a Feeding Trough.", "Hurt creatures eat from it.", item("primordia:feeding_trough", Spot.MID), wild(Spot.RIGHT), item("minecraft:beef", Spot.ABOVE_MID)),
                    step("Share a Feast Cake.", "Each slice heals your creatures.", item("primordia:feast_cake", Spot.MID), you(Spot.LEFT), wild(Spot.RIGHT)))),
            new Scene("gifts", List.of(
                    step("Wrap a Gift Bundle.", "Click items onto it.", you(Spot.LEFT), item("primordia:gift_bundle", Spot.MID), item("minecraft:sweet_berries", Spot.ABOVE_MID)),
                    step("Give it.", "A player, a creature or a rival Totem.", you(Spot.LEFT), item("primordia:gift_bundle", Spot.ABOVE_MID), item("primordia:totem", Spot.RIGHT)),
                    step("Play the Hide Drum.", "A strong Dance, or a show for rivals.", you(Spot.LEFT), item("primordia:hide_drum", Spot.ABOVE_LEFT), wild(Spot.RIGHT), glyph("display_dance", Spot.ABOVE_RIGHT)),
                    step("Trade at a Barter Stump.", "Hold the price and use it.", you(Spot.LEFT), item("primordia:barter_stump", Spot.MID), item("minecraft:emerald", Spot.ABOVE_MID)))),
            new Scene("outfits", List.of(
                    step("Craft a Hide outfit.", "Leather, string and feathers.", you(Spot.LEFT), item("primordia:hide_mantle", Spot.MID), item("minecraft:leather", Spot.ABOVE_MID)),
                    step("Thread a bead at a Smithing Table.", "Copper, gold or an emerald sets its grade.", item("primordia:fang_bead", Spot.LEFT), item("minecraft:smithing_table", Spot.MID), item("minecraft:emerald", Spot.RIGHT)),
                    step("Three beads, three strengths.", "Fighting, rivals and gathering.", item("primordia:fang_bead", Spot.LEFT), item("primordia:feather_bead", Spot.MID), item("primordia:seed_bead", Spot.RIGHT)),
                    step("Dress your kin.", "Use a piece on one; shears take it off.", you(Spot.LEFT), item("primordia:hide_headdress", Spot.ABOVE_MID), kin(Spot.RIGHT)))),
            new Scene("journal", List.of(
                    step("Press [key:journal] to open this Journal.", "Or use it from your hand.", you(Spot.MID), item("primordia:journal", Spot.ABOVE_MID)),
                    step("You: what to do next.", "The compass points to your goal.", you(Spot.MID), glyph("nest_home", Spot.ABOVE_MID)),
                    step("Species: everyone you met.", "Find a herd leads you to one.", wild(Spot.MID), glyph("rapport", Spot.ABOVE_MID)))),
            new Scene("monsters", List.of(
                    step("A small body slips by.", "Monsters notice it later.", you(Spot.LEFT), item("minecraft:zombie_head", Spot.RIGHT)),
                    step("One holds back from a big body.", "It waits until two more come.", you(Spot.LEFT), bar(1, Spot.ABOVE_LEFT), item("minecraft:zombie_head", Spot.RIGHT)),
                    step("Each kind has a fear.", "Creepers keep off a body with Pounce.", you(Spot.LEFT), item("minecraft:creeper_head", Spot.RIGHT)),
                    step("Flare at a living one.", "It backs off for 5 seconds.", you(Spot.LEFT), glyph("display_flare", Spot.ABOVE_LEFT), item("minecraft:spider_eye", Spot.RIGHT)))),
            new Scene("villagers", List.of(
                    step("Villagers fear a big hunter.", "They run, and a golem steps in.", you(Spot.LEFT), item("minecraft:bell", Spot.MID), item("minecraft:emerald", Spot.RIGHT)),
                    step("Stand your ground.", "Right-click the golem, empty hand.", you(Spot.LEFT), key("evade", Spot.ABOVE_LEFT), item("minecraft:iron_block", Spot.MID)),
                    step("Or bring their food.", "Sneak and right-click one.", you(Spot.LEFT), key("sneak", Spot.ABOVE_LEFT), item("minecraft:bread", Spot.MID), item("minecraft:emerald", Spot.RIGHT)),
                    step("Allied, they teach you.", "You learn the Grasping arms.", you(Spot.LEFT), item("minecraft:emerald", Spot.RIGHT), bar(1, Spot.ABOVE_RIGHT)))),
            new Scene("villager_asks", List.of(
                    step("They ask at their bell.", "Right-click it, empty hand.", you(Spot.LEFT), item("minecraft:bell", Spot.MID), item("minecraft:emerald", Spot.RIGHT)),
                    step("They can't go down there.", "You gather it for them.", you(Spot.LEFT), item("minecraft:kelp", Spot.RIGHT)),
                    step("One of them is lost.", "You lead them home.", you(Spot.LEFT), item("minecraft:lead", Spot.MID), item("minecraft:bell", Spot.RIGHT)))),
            new Scene("pillagers", List.of(
                    step("Pillagers hold back.", "A big body is no easy prey.", you(Spot.LEFT), bar(1, Spot.ABOVE_LEFT), item("minecraft:crossbow", Spot.RIGHT)),
                    step("Ask the captain for a fight.", "Right-click him, empty hand.", you(Spot.LEFT), item("minecraft:white_banner", Spot.RIGHT)),
                    step("Or bring raw meat.", "Sneak and right-click one.", you(Spot.LEFT), key("sneak", Spot.ABOVE_LEFT), item("minecraft:beef", Spot.MID), item("minecraft:crossbow", Spot.RIGHT)),
                    step("Allied, they teach you.", "You learn the Ravager horns.", you(Spot.LEFT), item("minecraft:crossbow", Spot.RIGHT), bar(1, Spot.ABOVE_RIGHT)))));

    public static Optional<Scene> forPage(String pageId) {
        for (Scene s : SCENES) if (s.page().equals(pageId)) return Optional.of(s);
        return Optional.empty();
    }

    /** Every item id the scenes use, for the tests. */
    public static List<String> itemIds() {
        List<String> out = new ArrayList<>();
        for (Scene s : SCENES) for (Step st : s.steps()) for (Prop p : st.props()) if (p.kind() == Kind.ITEM) out.add(p.id());
        return out;
    }
}
