package dev.primordia.core.journal;

/**
 * Instinct prompts (onboarding step 3): the one guiding voice for players who are stuck. A prompt is a key and at
 * most eight words in one fixed spot above the hotbar. It fires only on a stuck pattern, never on a timer, shows one
 * at a time, and retires for good the first time the player does the thing. A skilled player may see none.
 *
 * <p>Texts use the journal's key tokens ({@code [key:stance]}) so they print the bound key.
 */
public final class InstinctPrompts {
    private InstinctPrompts() {}

    /** Each prompt and its words. {@code text} is null for one that speaks without words (the Nest sparkles). */
    public enum Prompt {
        GREET("greet", "[key:stance]: greet it"),
        HIDE("hide", "Hide in the weeds"),
        ASHORE("ashore", "Hold [key:sneak] to crawl ashore"),
        NEST("nest", null),
        FRESH_SPECIES("fresh_species", "Little left to learn here. Meet new species."),
        DODGE("dodge", "Step aside when it winds up"),
        SIDESTEP("sidestep", "Tap [key:evade] to step aside"),
        BRACE("brace", "Hold [key:evade] to brace"),
        PARRY("parry", "Hold [key:evade] as it glints white"),
        STAGGER("stagger", "Staggered. Strike now"),
        STEALTH("stealth", "Stay crouched to fade from sight"),
        STYLE("style", "New move: %s. Hold [key:stance]"),
        ORDERS("orders", "Hold [key:orders] for orders"),
        TAKE_OFF("take_off", "Hold [key:jump] to climb"),
        CLIMB("climb", "Climb to height 320 to reach space"),
        PICK("pick", "[key:map]: pick a planet to fly to"),
        WARP("warp", "[key:map]: pick a star to warp to"),
        WAYMARK("waymark", "Use the lens: it points to the Waymark"),
        DIG("dig", "Hold [key:jump] to dig"),
        CAVE("cave", "Its spice lies in a cave below"),
        RAILS("rails", "A Rail car only goes fast on rails"),
        ARMFUL("armful", "Stand still here to load an armful"),
        WORKS("works", "A Works earns for each House beside it"),
        SEAT("seat", "Use the seat to drive");

        public final String id, text;

        Prompt(String id, String text) {
            this.id = id;
            this.text = text;
        }

        /** The journal mark set once the player has done the thing: "prompt:greet". */
        public String mark() { return "prompt:" + id; }
    }

    /** At most this many words on screen; a key token counts as one. */
    public static final int MAX_WORDS = 8;
    /** How long a prompt stays up. */
    public static final int SHOW_TICKS = 100;
    /** The same prompt waits this long before it may come back (it still hasn't been done). */
    public static final int REPEAT_TICKS = 1200;

    /** Words in a prompt, a key token or "%s" counting as one. */
    public static int words(String text) {
        if (text == null || text.isBlank()) return 0;
        return text.trim().split("\\s+").length;
    }

    /**
     * Whether a prompt may show now: not yet retired, nothing else on screen, and not shown in the last
     * {@link #REPEAT_TICKS}.
     *
     * @param lastShown when this prompt last showed, or a large negative number if never
     */
    public static boolean mayShow(boolean retired, long now, long showingUntil, long lastShown) {
        return !retired && now >= showingUntil && now - lastShown >= REPEAT_TICKS;
    }

    // ---- stuck patterns -----------------------------------------------------------------------------------

    /** Seconds near a calm wild creature, in combat stance, before "greet it". */
    public static final int GREET_SECONDS = 3;
    /** How close counts as near for the greeting. */
    public static final double GREET_RANGE = 6;

    /** Near a calm wild creature for 3 seconds, combat stance, never impressed one. */
    public static boolean greetStuck(int secondsNear, boolean socialStance, boolean everImpressed) {
        return !socialStance && !everImpressed && secondsNear >= GREET_SECONDS;
    }

    /** Weeds this close count for "hide in the weeds". */
    public static final int HIDE_WEED_RANGE = 8;

    /** A full-grown Spawnling on land this long, not sneaking, before "hold sneak". */
    public static final int ASHORE_TICKS = 40;

    public static boolean ashoreStuck(boolean fullGrown, int ticksOnLand, boolean sneaking) {
        return fullGrown && !sneaking && ticksOnLand >= ASHORE_TICKS;
    }

    /** Within this many blocks of the Nest, the Nest sparkles when a new body is affordable. */
    public static final int NEST_RANGE = 16;

    /** Hits by the same big-creature move before "step aside". */
    public static final int DODGE_HITS = 2;

    /** Seconds at the helm of a vehicle that could dig, or a rail car off its rails, before a word on it. */
    public static final int HELM_SECONDS = 6;

    /** Seconds on foot beside a town vehicle, while the first one is still to be driven, before "use the seat". */
    public static final int SEAT_SECONDS = 10;

    /** Ticks crouched near prey without fading before "stay crouched". */
    public static final int STEALTH_TICKS = 30;
    /** How close prey must be for the stealth prompt. */
    public static final double STEALTH_PREY_RANGE = 16;
}
