package dev.primordia.neoforge;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Client settings (config/primordia-client.toml). */
public final class PrimordiaClientConfig {
    private PrimordiaClientConfig() {}

    public static final ModConfigSpec SPEC;
    public static final ModConfigSpec.BooleanValue MENU_SKIN;
    public static final ModConfigSpec.BooleanValue SHOW_ARMOUR;
    public static final ModConfigSpec.BooleanValue FIRST_PERSON_LIMB;
    public static final ModConfigSpec.BooleanValue SCREEN_SHAKE;
    public static final ModConfigSpec.ConfigValue<String> KEY_NAMES_SHOWN;
    public static final ModConfigSpec.BooleanValue LOOK_MORE_KNOWN;
    public static final ModConfigSpec.ConfigValue<String> BOX_SORT;
    public static final ModConfigSpec.BooleanValue BOX_BUNCHED;
    public static final ModConfigSpec.ConfigValue<java.util.List<? extends String>> MOMENTS_SEEN;
    /** Your own body over the hotbar in place of hearts, hunger and armour ({@code BodyHud}). */
    public static final ModConfigSpec.BooleanValue BODY_BAR;
    public static final ModConfigSpec.BooleanValue INSTINCT_PROMPTS;
    public static final ModConfigSpec.BooleanValue SHIP_OUTLOOK;
    /** Which empires' ships may call this pilot. */
    public static final ModConfigSpec.EnumValue<dev.primordia.core.voyage.errand.ErrandRules.Radio> SHIP_RADIO;
    public static final ModConfigSpec.BooleanValue SHIP_LEANS;
    public static final ModConfigSpec.BooleanValue GLIDE_LEANS;
    public static final ModConfigSpec.BooleanValue SMOOTH_STEPS;
    public static final ModConfigSpec.BooleanValue MOMENTUM;
    public static final ModConfigSpec.BooleanValue SCRAMBLE;
    public static final ModConfigSpec.BooleanValue POUNCE;
    public static final ModConfigSpec.BooleanValue WALL_CATCH;
    public static final ModConfigSpec.EnumValue<ShipDoors> SHIP_DOORS;
    public static final ModConfigSpec.BooleanValue STEER_BY_LOOKING;
    public static final ModConfigSpec.BooleanValue THROTTLE_STAYS;
    public static final ModConfigSpec.BooleanValue LOOK_AROUND_TOGGLE;
    public static final ModConfigSpec.BooleanValue OWN_CONTROLLER;
    public static final ModConfigSpec.BooleanValue SHIP_FLAMES;
    public static final ModConfigSpec.BooleanValue SHIP_WIND;
    public static final ModConfigSpec.BooleanValue SHIP_LIGHT;
    public static final ModConfigSpec.BooleanValue SHIP_SOUND;
    public static final ModConfigSpec.BooleanValue PLACE_SOUND;
    /** The creature editor's No clipping switch, as the player left it. */
    public static final ModConfigSpec.BooleanValue NO_CLIPPING;
    public static final ModConfigSpec.BooleanValue WALK_DARK;
    public static final ModConfigSpec.BooleanValue HAZARD_EDGES;
    public static final ModConfigSpec.BooleanValue GLOW_LIGHT;
    public static final ModConfigSpec.ConfigValue<String> MOODS_LEARNED;
    public static final ModConfigSpec.BooleanValue PLANET_COMPASS, PHONE_COORDS;
    /** How late this player's taps are in a song match, in milliseconds ({@code client.SongClient}), at a computer and on a phone. */
    public static final ModConfigSpec.IntValue SONG_DELAY, SONG_DELAY_PHONE;
    public static final int SONG_DELAY_UNSET = -1000;

    public static final ModConfigSpec.EnumValue<CreatureGraphics> CREATURE_GRAPHICS;
    /** Whether the world's bodies are posed on several threads and drawn together ({@code BodyQueue}). */
    public static final ModConfigSpec.BooleanValue BODY_QUEUE;
    /** Whether the queue's poses are built on helper threads, or all on the game's own. */
    public static final ModConfigSpec.BooleanValue BODY_THREADS;
    public static final ModConfigSpec.ConfigValue<Integer> TIMING_HELP;
    public static final ModConfigSpec.EnumValue<FaceAttacker> FACE_ATTACKER;
    /** See a battle from behind your own body. */
    public static final ModConfigSpec.BooleanValue BATTLE_FROM_BEHIND;

    /** How much is drawn around creatures' bodies. */
    public enum CreatureGraphics { PLAIN, RICH }

    /** How a ship's open door shows what is behind it. */
    public enum ShipDoors { AUTO, SEE_THROUGH, SIMPLE }

    /** When bracing turns the view to the attacker. */
    public enum FaceAttacker { CONTROLLER, ON, OFF }

    public static final ModConfigSpec.EnumValue<BraceSide> BRACE_SIDE;

    /** How a brace finds the side a blow comes from, in the colosseum and other fights by sides. */
    public enum BraceSide { BY_LOOKING, BY_ITSELF }

    /** How loud towns' anthems and horns are, 0 to 100, and the towns and cities that are not to be heard at all. */
    public static final ModConfigSpec.IntValue ANTHEM_VOLUME;
    /** How much of the staged moments (the ship that takes you to the sea, and others) plays. */
    public static final ModConfigSpec.EnumValue<dev.primordia.core.moment.Opening.Length> STAGED_MOMENTS;
    /** The game has shown the ship's opening on this computer, so its skip hint shows from the start. */
    public static final ModConfigSpec.BooleanValue OPENING_SEEN;
    public static final ModConfigSpec.BooleanValue HIDE_BEHIND_WALLS;
    /** The Spawnling's narrow, murky view, which widens as it grows. */
    public static final ModConfigSpec.BooleanValue POOL_VIEW;
    /** The sea's own colours and light for a creature that has left the Tide Pool. */
    public static final ModConfigSpec.BooleanValue SEA_VIEW;
    /** Sunbeams, moving light and a bright surface in the sea. */
    public static final ModConfigSpec.EnumValue<CreatureGraphics> POOL_GRAPHICS;
    /** How strongly a Spawnling's rewards are shown, 0 to 200. */
    public static final ModConfigSpec.IntValue POOL_REWARDS;
    /** The drawn seabed bigger to a small Spawnling. */
    public static final ModConfigSpec.BooleanValue POOL_ZOOM;
    public static final ModConfigSpec.ConfigValue<String> ANTHEMS_MUTED;

    static {
        ModConfigSpec.Builder b = new ModConfigSpec.Builder();
        MENU_SKIN = b.comment("Give the title screen and Minecraft's own menus Primordia's look. Off: vanilla's title screen and menus, as other mods expect.",
                "The title screen and menu backdrops change at once; buttons and sliders change after a resource reload (F3+T) or a restart.")
                .define("menuSkin", true);
        SHOW_ARMOUR = b.comment("Draw worn armour on creature bodies. It still protects when hidden.").define("showArmour", true);
        FIRST_PERSON_LIMB = b.comment("Show your forelimb or jaw in first person instead of an empty view.").define("firstPersonLimb", true);
        SCREEN_SHAKE = b.comment("Shake the camera a little when your lunge lands or a roar goes off. Also scaled by vanilla's Damage Tilt setting.")
                .define("screenShake", true);
        BODY_BAR = b.comment("As a creature, see your health, hunger and armour on a drawing of your own body over the hotbar: hide, belly and plates.",
                "Off: Minecraft's hearts, food and armour, as other mods expect. It changes at once.").define("bodyBar", true);
        INSTINCT_PROMPTS = b.comment("Show short instinct prompts above the hotbar when you seem stuck. Each stops for good once you have done the thing.")
                .define("instinctPrompts", true);
        SHIP_OUTLOOK = b.comment("Show the land and other ships outside the windows of a ship you are inside. Off, there is only sky and haze, and the server sends less.")
                .define("shipOutlook", true);
        SHIP_RADIO = b.comment("Which empires' ships may call you while you fly. ALL: any that passes. HELP: ships in trouble, and your allies'. MINE: only those of a job your town has open.")
                .defineEnum("shipRadio", dev.primordia.core.voyage.errand.ErrandRules.Radio.ALL);
        SHIP_DOORS = b.comment("A ship's open door shows the land outside from its rooms, and its rooms from outside, and you walk through it.",
                "AUTO: on, unless the graphics are Fabulous. SEE_THROUGH: the same, and further out to the side the door faces.",
                "SIMPLE: off. Walking into the open door takes you through with the screen dark for a moment, and the server sends less.")
                .defineEnum("shipDoors", ShipDoors.AUTO);
        SHIP_LEANS = b.comment("Tip the view from a ship's seats and outside its windows as it turns, climbs and dives, and from a vehicle's seat as it banks or rocks. Turn it off if that makes you feel unwell.")
                .define("shipLeans", true);
        GLIDE_LEANS = b.comment("Tip the view a little as you turn on your own wings. How much it widens with speed follows Minecraft's FOV Effects setting.")
                .define("glideLeans", true);
        SMOOTH_STEPS = b.comment("The view rises smoothly as you walk up steps, slabs and blocks. Off: it jumps up with each, as Minecraft's does.")
                .define("smoothSteps", true);
        MOMENTUM = b.comment("A heavy body gathers speed over its first strides, turns wide and takes a few steps to stop, and four legs gallop on a long straight sprint. Off: every body starts, turns and stops at once.")
                .define("momentum", true);
        SCRAMBLE = b.comment("Sprint or jump at a ledge up to two blocks high and your body scrambles over it. Off: it stops at the wall, as in Minecraft.")
                .define("scramble", true);
        POUNCE = b.comment("Sneak while you sprint to slide, and jump out of a slide or a crouch to pounce. Off: Sneak and Jump do only what they do in Minecraft.")
                .define("pounce", true);
        WALL_CATCH = b.comment("Once you have the technique Wall catch, jump at a wall and your claws hold on to it. Off: you slide down it, as in Minecraft.")
                .define("wallCatch", true);
        STEER_BY_LOOKING = b.comment("A ship you fly turns to where you look. Off: only the side keys turn it, and your view turns with it.")
                .define("steerByLooking", true);
        THROTTLE_STAYS = b.comment("A ship's throttle stays where you put it. Off: the ship goes while you hold forward and stops when you let go.")
                .define("throttleStays", true);
        LOOK_AROUND_TOGGLE = b.comment("Press the look around key once to look about from the helm without steering, and again to stop. Off: hold it.")
                .define("lookAroundToggle", false);
        OWN_CONTROLLER = b.comment("Splitscreen, with Controlify: while several game windows are open on this computer, each keeps the controller first used in it.",
                "Off: every window follows whichever controller was pressed last.").define("ownController", true);
        SHIP_FLAMES = b.comment("Draw ships' engine flames, which grow with the throttle and flare on a boost.").define("shipFlames", true);
        SHIP_WIND = b.comment("In air, draw wind past a fast ship, vapour off its wing tips, a cone at its nose, and what it blows up from the ground.",
                "Turn it off on a slow computer.").define("shipWind", true);
        SHIP_LIGHT = b.comment("In the Deep, bunch and tint the stars ahead of a fast ship and pull the picture ahead as a jump charges.",
                "Always off while another mod's shaders are on.").define("shipLight", true);
        SHIP_SOUND = b.comment("Layered engine sound for ships: a hum, a burn that follows the throttle, a roar on a boost, wind, and ships going by.",
                "On a long flight the engines fade out for those aboard.")
                .define("shipSound", true);
        PLACE_SOUND = b.comment("Background sound for where you are: wind, insects, far-off calls, a town's crowd. Its loudness is Minecraft's Ambient/Environment slider.")
                .define("placeSound", true);
        NO_CLIPPING = b.comment("In the creature editor, keep the part you are placing, sizing or turning out of the body and out of the other parts. The editor's No clipping switch sets it.")
                .define("noClipping", true);
        WALK_DARK = b.comment("Building a ship in first person, fade the world out to a dark yard so the ship stands out. Off: the world as it is.")
                .define("walkDarkYard", true);
        HAZARD_EDGES = b.comment("On a planet that harms you, let the hazard close in from the edge of the screen: frost, heat, the dark. Off: only the row over the food bar.")
                .define("hazardEdges", true);
        GLOW_LIGHT = b.comment("Bodies with glowing parts, such as a Lure light, light up the dark around those parts. The light is only drawn: nothing spawns or grows by it.",
                "Off: they still keep the dark from hiding names and spoiling your aim.").define("glowLight", true);
        MOODS_LEARNED = b.comment("How often you have answered each mood of a wild creature well (it stops at 3, and then the line about it stays away). Clear it to see the lines again.")
                .define("moodsLearned", "");
        SONG_DELAY = b.comment("How many milliseconds late your taps are in a song match at a computer, from its timing test. -1000: not tested yet.").defineInRange("songDelay", SONG_DELAY_UNSET, -1000, 1000);
        SONG_DELAY_PHONE = b.comment("The same on a phone.").defineInRange("songDelayPhone", SONG_DELAY_UNSET, -1000, 1000);
        PLANET_COMPASS = b.comment("Show the compass strip at the top of the screen while you walk a planet, and everywhere while you play on a phone.").define("planetCompass", true);
        PHONE_COORDS = b.comment("On a phone, keep your coordinates on the screen under the compass. The pause menu has a button for it.").define("phoneCoordinates", false);
        POOL_VIEW = b.comment("As a Spawnling, see only a short way through murky water in a narrow view, both widening as you grow, and rise into bright light when you crawl out.",
                "Off: the game's own water and view.").define("spawnlingView", true);
        SEA_VIEW = b.comment("As a creature, see clear water under the sea, coloured by the time of day and how deep you are. Off: the game's own water.",
                "A shader pack's water always comes first.").define("seaView", true);
        POOL_REWARDS = b.comment("How big the show is when a Spawnling eats, grows and wins, 0 to 200: sparks, the swelling body, the glow round the screen and the widening view.",
                "0: only the sounds. It changes at once.").defineInRange("spawnlingRewards", 100, 0, 200);
        POOL_ZOOM = b.comment("A test: the drawn plants, shells and stones of the seabed look almost three times as big to a hatchling, and shrink to their own size as it grows.")
                .define("spawnlingZoom", false);
        POOL_GRAPHICS = b.comment("RICH: a Spawnling's and a creature's sea has sunbeams, light moving over the seabed and a bright, rippling surface.",
                "PLAIN: none of those, for a slow computer. It changes at once.").defineEnum("spawnlingSea", CreatureGraphics.RICH);
        STAGED_MOMENTS = b.comment("Scenes the game stages with a moving view, such as the ship that takes you when you begin in the sea: FULL, SHORT (a few seconds) or OFF.",
                "Screen Shake and Damage Tilt calm their shaking.").defineEnum("stagedMoments", dev.primordia.core.moment.Opening.Length.FULL);
        OPENING_SEEN = b.comment("Whether you have seen the ship's opening before. The game writes this.").define("openingSeen", false);
        CREATURE_GRAPHICS = b.comment("RICH: creatures have shadows of their own shape, leave footprints, raise dust, push plants aside and get wet, muddy and snowy.",
                "PLAIN: round shadows and none of that, for a slow computer. It changes at once.")
                .defineEnum("creatureGraphics", CreatureGraphics.RICH);
        BODY_QUEUE = b.comment("Creatures in the world are posed on spare processor cores and drawn in batches, which is faster in towns and battles and looks the same.",
                "Turn it off if creatures flicker or go missing. It changes at once.").define("bodyQueue", true);
        BODY_THREADS = b.comment("With bodyQueue on: creatures' poses are worked out on spare processor cores. Off, they are worked out one after another and still drawn in batches.",
                "Turn it off if creatures stand in wrong poses. It changes at once.").define("bodyThreads", true);
        KEY_NAMES_SHOWN = b.comment("How many times each ability and display slot has shown its name on a key press (it stops at 3). Clear it to see the names again.")
                .define("keyNamesShown", "");
        HIDE_BEHIND_WALLS = b.comment("Creatures that are wholly behind walls or hills are not drawn, which makes towns faster. Their names are still shown.",
                        "Turn it off if a creature is missing where you can see it. It changes at once.")
                .define("hideBehindWalls", true);
        LOOK_MORE_KNOWN = b.comment("Whether you have held Shift on what you look at. Until then its label says that there is more.")
                .define("lookMoreKnown", false);
        BOX_SORT = b.comment("What your creatures' box is sorted by: newest, bond, might or name. The words over the box change it.")
                .define("boxSort", "newest");
        BOX_BUNCHED = b.comment("Whether creatures of the same kind lie in one bunch in your box. The switch over the box changes it.")
                .define("boxBunched", true);
        MOMENTS_SEEN = b.comment("Which staged moments you have seen in which world, so that each is shown in full once. Clear it to see them again.")
                .defineListAllowEmpty("momentsSeen", java.util.List.of(), () -> "", o -> o instanceof String);
        TIMING_HELP = b.comment("Timing help: extra time to parry or sidestep a creature's hit, in ticks (0, 2 or 4; 20 ticks are a second).",
                        "For a wireless controller or a slow connection. It never applies against other players.")
                // Not List.of: that throws when a config file from before this setting is asked for it, and the game would not start.
                .defineInList("timingHelp", 0, java.util.Arrays.asList(0, 2, 4));
        FACE_ATTACKER = b.comment("Turn to face the attacker while you brace: CONTROLLER (only while a controller is in use), ON or OFF.")
                .defineEnum("faceAttackerWhileBracing", FaceAttacker.CONTROLLER);
        BRACE_SIDE = b.comment("In fights by sides, such as the colosseum's: BY_LOOKING braces on the side you last moved the mouse to, and costs no stamina when it is right.",
                        "BY_ITSELF braces on every side, for stamina, as elsewhere. With a controller it is always by itself.")
                .defineEnum("braceSide", BraceSide.BY_LOOKING);
        BATTLE_FROM_BEHIND = b.comment("Look from behind your own body when you come to a battlefield. The view you had comes back when you leave, and the perspective key works as always.")
                .define("battleFromBehind", true);
        ANTHEM_VOLUME = b.comment("How loud towns' anthems and their vehicles' horns are, 0 to 100. 0: never heard.").defineInRange("anthemVolume", 60, 0, 100);
        ANTHEMS_MUTED = b.comment("Towns and cities whose anthem you turned off, by id. The game writes this; clear it to hear them all again.").define("anthemsMuted", "");
        SPEC = b.build();
    }
}
