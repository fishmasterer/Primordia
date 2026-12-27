package dev.primordia.core.voice;

import dev.primordia.core.companion.MoveRules.Kind;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.random.RandomGenerator;

/**
 * The voices of the apexes, each made for one body ({@link dev.primordia.core.look.ApexLook}) and shared with nothing else
 * (tools/sounds/apexes.py). They are made at the pitch of the animal, so size doesn't change them. A warning is only ever a
 * warning: nothing it does between fights sounds like one, so whoever fights it can go by ear.
 */
public final class ApexVoice {
    private ApexVoice() {}

    /** Every repeat wobbles by up to this much either way: less than other voices, so that each stays itself. */
    static final float JITTER = 0.04f;
    /** How often a wild one that is left alone calls out over its land instead of stirring. */
    static final double CALLS = 0.3;

    /** What each hits with when it uses a blow that isn't its own: teeth, a swing, its weight. */
    private record Blows(String bite, String swing, String weight) {}

    private static final Map<String, Blows> BODIES = Map.ofEntries(
            Map.entry("ravager", new Blows("gore", "gore", "whirl")),
            Map.entry("stalker", new Blows("rake", "rake", "drop")),
            Map.entry("colossus", new Blows("hug", "hug", "boulder")),
            Map.entry("mire", new Blows("tongue", "tongue", "flop")),
            Map.entry("hart", new Blows("toss", "toss", "roots")),
            Map.entry("mantis", new Blows("scythe", "scythe", "mow")),
            Map.entry("sun", new Blows("swat", "swat", "pounce")),
            Map.entry("dune", new Blows("clamp", "sting", "sand")),
            Map.entry("scree", new Blows("slates", "slates", "slam")),
            Map.entry("wreck", new Blows("claw", "claw", "door")),
            Map.entry("bellow", new Blows("rake", "rake", "stones")),
            Map.entry("ribwalker", new Blows("reap", "reap", "grasp")),
            Map.entry("undertow", new Blows("snap", "snap", "wave")),
            Map.entry("elder", new Blows("snap", "snap", "surge")),
            Map.entry("highwing", new Blows("feathers", "feathers", "gale")),
            Map.entry("warden", new Blows("stilt", "stilt", "step")),
            Map.entry("cinder", new Blows("rock", "rock", "rock")),
            Map.entry("rime", new Blows("plough", "plough", "stomp")),
            Map.entry("gloam", new Blows("hood", "hood", "hood")),
            Map.entry("keeper", new Blows("hammer", "hammer", "hammer")));

    /** The bodies with a voice of their own. */
    public static Set<String> bodies() { return BODIES.keySet(); }

    /** The sound event of one of a body's sounds. */
    public static String id(String body, String slot) { return "primordia:apex." + body + "." + slot; }

    /** The sound of a blow that any creature might strike, on this body, or null for one that is heard some other way. */
    public static String blow(String body, Kind k) {
        Blows b = BODIES.get(body);
        if (b == null) return null;
        String slot = switch (k) {
            case CRUNCH, BREAK_CRUNCH, HUG, DEATH_ROLL -> b.bite;
            case SHOVE, GORE_SWEEP, HAMMER, REAP, DOUBLE_SWIPE, RAKE, CLEAVE, STUN_JAB, STUN_SWEEP -> b.swing;
            case SNARE -> body.equals("stalker") ? "snare" : b.swing;
            case TAIL_SLAM, WHIRL, DROP, STOMP, QUAKE -> b.weight;
            default -> null;
        };
        return slot == null ? null : id(body, slot);
    }

    /** What is heard, and how far: a call carries over its whole land, a warning over the fight. Null: it bites or eats, as its mouth does. */
    static List<Voice.Layer> speak(String body, Voice.Utterance u, RandomGenerator rng) {
        String slot;
        float volume; // over 1 it is as loud, and carries that many times 16 blocks
        switch (u) {
            case IDLE, CURIOUS, HAPPY, ANNOYED -> { slot = "idle"; volume = 1; }
            case CALL -> { slot = "far"; volume = 5; }
            case CHALLENGE -> { slot = "roar"; volume = 4; }
            case ROAR -> { slot = "cry"; volume = 3; }
            case GROWL -> { slot = "idle"; volume = 2; }
            case WARN_LIGHT -> { slot = "light"; volume = 2; }
            case WARN_HEAVY -> { slot = "heavy"; volume = 2.5f; }
            case HURT -> { slot = "hurt"; volume = 1.5f; }
            case DEATH -> { slot = "death"; volume = 4; }
            default -> { return null; }
        }
        return List.of(new Voice.Layer(id(body, slot), volume, 1 + (float) ((rng.nextDouble() * 2 - 1) * JITTER), 0));
    }

    /** What a wild one says on its own, with nobody to fight: now and then it calls. */
    public static Voice.Utterance alone(Voice.Profile v, RandomGenerator rng) {
        return v.apex() != null && rng.nextDouble() < CALLS ? Voice.Utterance.CALL : Voice.Utterance.IDLE;
    }
}
