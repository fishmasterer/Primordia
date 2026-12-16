package dev.primordia.core.voice;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.social.Display;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * A creature's voice, built from its body. What other games do, and what is copied here:
 * <ul>
 *   <li>The mouth sets the voice, and a second, different mouth mixes its voice in. In the original creature
 *       game "most of the sounds associated with the creatures are based on the type of mouth", and "you can
 *       make interesting sounds by combining different kinds of mouths" (Mix, "The Magical World of Spore").</li>
 *   <li>Small bodies sound higher. Vanilla Minecraft already does this: baby animals' voices play at about 1.5
 *       instead of 1.0 ({@code LivingEntity.getVoicePitch}). Here the pitch follows body scale instead.</li>
 *   <li>Every repeat wobbles a little, as vanilla's voice pitch does, so calls never sound copied.</li>
 *   <li>A wild creature performs the display it wants to see, so you can copy it by ear as well as by eye.</li>
 * </ul>
 * Sounds are vanilla sound ids played with new pitch and volume: no new audio and nothing from other games.
 * The Minecraft side only looks the ids up and plays them; everything that decides what is heard lives here.
 */
public final class Voice {
    private Voice() {}

    /** What a creature is saying. */
    public enum Utterance {
        /** Now and then, when nothing is happening. */
        IDLE,
        /** The Call display; also a wild creature asking for one, and a pack answering your call. */
        CALL,
        /** The Roar ability, an apex charging. */
        ROAR,
        /** A short warning before a bite. */
        GROWL,
        /** A questioning sound when an Impress encounter starts. */
        CURIOUS,
        /** A display it liked. */
        HAPPY,
        /** A display it didn't want. */
        ANNOYED,
        HURT,
        DEATH,
        /** A biting attack: each mouth snaps, crunches or pecks its own way. */
        BITE,
        /** Eating. */
        EAT
    }

    /** One sound to play: a vanilla sound id at a volume and pitch, after {@code delay} ticks. */
    public record Layer(String sound, float volume, float pitch, int delay) {}

    /** The sound set of one mouth family. Pitches are multipliers on top of the body's own pitch. */
    public record Timbre(String name, String idle, String call, String roar, String growl, String hurt, String death,
                         float callPitch, float roarPitch, String bite, String eat) {
        List<String> sounds() { return List.of(idle, call, roar, growl, hurt, death, bite, eat); }
    }

    /** A creature's voice: its main timbre, an optional second one from another kind of mouth, and its pitch. */
    public record Profile(Timbre timbre, Optional<Timbre> second, float pitch) {}

    /** Pitch limits Minecraft accepts. */
    public static final float MIN_PITCH = 0.5f, MAX_PITCH = 2.0f;
    /** Each utterance wobbles by up to this much either way (vanilla voices wobble by up to 0.2). */
    public static final float JITTER = 0.1f;
    /** How loud a second mouth's voice is under the first. */
    public static final float SECOND_VOLUME = 0.45f;

    // ---- timbres (one per mouth) -------------------------------------------------------------------------

    public static final Timbre CRITTER = new Timbre("critter", "minecraft:entity.fox.ambient", "minecraft:entity.fox.screech",
            "minecraft:entity.fox.aggro", "minecraft:entity.fox.aggro", "minecraft:entity.fox.hurt", "minecraft:entity.fox.death", 1.0f, 0.8f,
            "minecraft:entity.fox.bite", "minecraft:entity.fox.eat");
    public static final Timbre BIRD = new Timbre("bird", "minecraft:entity.parrot.ambient", "minecraft:entity.parrot.ambient",
            "minecraft:entity.goat.screaming.ambient", "minecraft:entity.parrot.hurt", "minecraft:entity.parrot.hurt", "minecraft:entity.parrot.death", 1.2f, 1.1f,
            "minecraft:block.bamboo.hit", "minecraft:entity.parrot.eat");
    public static final Timbre HUNTER = new Timbre("hunter", "minecraft:entity.wolf.ambient", "minecraft:entity.wolf.howl",
            "minecraft:entity.ravager.roar", "minecraft:entity.wolf.growl", "minecraft:entity.wolf.hurt", "minecraft:entity.wolf.death", 1.0f, 1.25f,
            "minecraft:entity.evoker_fangs.attack", "minecraft:entity.fox.eat");
    public static final Timbre BRUTE = new Timbre("brute", "minecraft:entity.ravager.ambient", "minecraft:entity.ravager.celebrate",
            "minecraft:entity.ravager.roar", "minecraft:entity.ravager.ambient", "minecraft:entity.ravager.hurt", "minecraft:entity.ravager.death", 1.0f, 0.9f,
            "minecraft:entity.ravager.attack", "minecraft:block.bone_block.break");
    public static final Timbre TUSKER = new Timbre("tusker", "minecraft:entity.hoglin.ambient", "minecraft:item.goat_horn.sound.0",
            "minecraft:entity.hoglin.angry", "minecraft:entity.hoglin.angry", "minecraft:entity.hoglin.hurt", "minecraft:entity.hoglin.death", 1.0f, 0.9f,
            "minecraft:entity.hoglin.attack", "minecraft:entity.generic.eat");
    public static final Timbre GRAZER = new Timbre("grazer", "minecraft:entity.camel.ambient", "minecraft:entity.goat.ambient",
            "minecraft:entity.goat.screaming.ambient", "minecraft:entity.camel.ambient", "minecraft:entity.camel.hurt", "minecraft:entity.camel.death", 0.9f, 0.8f,
            "minecraft:entity.goat.ram_impact", "minecraft:entity.camel.eat");
    public static final Timbre DRIFTER = new Timbre("drifter", "minecraft:entity.axolotl.idle_air", "minecraft:entity.dolphin.ambient",
            "minecraft:entity.guardian.ambient", "minecraft:entity.axolotl.idle_air", "minecraft:entity.axolotl.hurt", "minecraft:entity.axolotl.death", 0.6f, 0.7f,
            "minecraft:entity.axolotl.attack", "minecraft:entity.dolphin.eat");
    /** No mouth at all: a dry chitter. */
    public static final Timbre CHITTER = new Timbre("chitter", "minecraft:entity.silverfish.ambient", "minecraft:entity.silverfish.ambient",
            "minecraft:entity.spider.ambient", "minecraft:entity.spider.ambient", "minecraft:entity.silverfish.hurt", "minecraft:entity.silverfish.death", 1.3f, 0.9f,
            "minecraft:entity.evoker_fangs.attack", "minecraft:entity.generic.eat");

    public static final List<Timbre> TIMBRES = List.of(CRITTER, BIRD, HUNTER, BRUTE, TUSKER, GRAZER, DRIFTER, CHITTER);

    private static final Map<String, Timbre> MOUTHS = Map.of(
            "primordia:mouth_basic", CRITTER,
            "primordia:mouth_beak", BIRD,
            "primordia:mouth_fangs", HUNTER,
            "primordia:mouth_crusher", BRUTE,
            "primordia:mouth_tusks", TUSKER,
            "primordia:mouth_grazer", GRAZER,
            "primordia:mouth_filter", DRIFTER);

    /** The timbre a mouth part gives. Mouths from add-ons sound like the basic mouth. */
    public static Timbre timbre(String mouthId) {
        return MOUTHS.getOrDefault(mouthId, CRITTER);
    }

    // ---- profile ---------------------------------------------------------------------------------------

    /**
     * Base pitch for a body of this scale (1.0 is the starter size): bigger is lower, by the inverse square root,
     * so a creature at half size sounds about like a vanilla baby (1.4) and one at double size about 0.7.
     */
    public static float sizePitch(double scale) {
        return clamp((float) (1.0 / Math.sqrt(Math.max(0.1, scale))), 0.6f, 1.8f);
    }

    /** The voice of a body at a scale. */
    public static Profile of(Genome g, PartLookup parts, double scale) {
        // Mouths in order: the one furthest forward on the spine first, the bigger one on a tie.
        List<PartPlacement> mouths = new ArrayList<>();
        for (PartPlacement p : g.parts()) {
            if (parts.get(p.partId()).map(PartDefinition::slot).map(s -> s.kind() == PartSlot.Kind.MOUTH).orElse(false)) mouths.add(p);
        }
        mouths.sort((a, b) -> a.seg() != b.seg() ? Double.compare(b.seg(), a.seg()) : Double.compare(b.scale(), a.scale()));
        Timbre first = mouths.isEmpty() ? CHITTER : timbre(mouths.get(0).partId());
        Optional<Timbre> second = mouths.stream().map(p -> timbre(p.partId())).filter(t -> t != first).findFirst();
        return new Profile(first, second, sizePitch(scale));
    }

    /** A body with no genome yet (a creature before it loads): the critter voice at a size. */
    public static Profile plain(double scale) {
        return new Profile(CRITTER, Optional.empty(), sizePitch(scale));
    }

    // ---- what is heard ---------------------------------------------------------------------------------

    /** The layers to play for an utterance. */
    public static List<Layer> speak(Profile v, Utterance u, RandomGenerator rng) {
        float base = v.pitch() * (1 + (float) ((rng.nextDouble() * 2 - 1) * JITTER));
        List<Layer> out = new ArrayList<>(voice(v.timbre(), u, base, 1.0f));
        // A second kind of mouth joins in on the loud utterances, quieter and a moment later.
        if (v.second().isPresent() && (u == Utterance.CALL || u == Utterance.ROAR || u == Utterance.HURT)) {
            for (Layer l : voice(v.second().get(), u, base, SECOND_VOLUME)) out.add(new Layer(l.sound(), l.volume(), l.pitch(), l.delay() + 3));
        }
        return out;
    }

    private static List<Layer> voice(Timbre t, Utterance u, float base, float vol) {
        return switch (u) {
            case IDLE -> List.of(layer(t.idle(), 0.6f * vol, base, 0));
            // A second, higher note makes it read as a call, not a grunt.
            case CALL -> List.of(layer(t.call(), vol, base * t.callPitch(), 0), layer(t.idle(), 0.5f * vol, base * t.callPitch() * 1.25f, 6));
            case ROAR -> List.of(layer(t.roar(), 1.2f * vol, base * t.roarPitch(), 0));
            case GROWL -> List.of(layer(t.growl(), 0.45f * vol, base * 0.85f, 0));
            // Rising, like a question.
            case CURIOUS -> List.of(layer(t.idle(), 0.7f * vol, base, 0), layer(t.idle(), 0.6f * vol, base * 1.3f, 5));
            case HAPPY -> List.of(layer(t.idle(), 0.8f * vol, base * 1.3f, 0), layer(t.idle(), 0.6f * vol, base * 1.5f, 4));
            case ANNOYED -> List.of(layer(t.growl(), 0.7f * vol, base * 0.8f, 0));
            case HURT -> List.of(layer(t.hurt(), vol, base, 0));
            case DEATH -> List.of(layer(t.death(), vol, base * 0.9f, 0));
            case BITE -> List.of(layer(t.bite(), 0.7f * vol, base * 1.1f, 0));
            case EAT -> List.of(layer(t.eat(), 0.8f * vol, base, 0));
        };
    }

    /** The display sounds (the same as the player's own displays) a wild creature makes when it wants one. */
    public static final String DANCE_SOUND = "minecraft:block.note_block.basedrum", FLARE_SOUND = "minecraft:item.armor.equip_elytra",
            GLOW_SOUND = "minecraft:block.amethyst_block.chime", SNIFF_SOUND = "minecraft:entity.fox.sniff";

    /**
     * What a wild creature does to ask for a display: it performs it, so you can copy it by ear. It calls in its
     * own voice for a call, stomps for a dance, rustles for a flare and chimes for a glow. An empty wish is food:
     * it sniffs.
     */
    public static List<Layer> ask(Profile v, Optional<Display> wish, RandomGenerator rng) {
        float p = v.pitch();
        if (wish.isEmpty()) return List.of(layer(SNIFF_SOUND, 0.8f, p, 0), layer(SNIFF_SOUND, 0.8f, p, 6));
        return switch (wish.get()) {
            case CALL -> speak(v, Utterance.CALL, rng);
            case DANCE -> List.of(layer(DANCE_SOUND, 0.9f, p, 0), layer(DANCE_SOUND, 0.9f, p, 5), layer(DANCE_SOUND, 0.9f, p * 1.2f, 10));
            case FLARE -> List.of(layer(FLARE_SOUND, 0.8f, 1.3f, 0));
            case GLOW -> List.of(layer(GLOW_SOUND, 0.8f, 1.0f, 0), layer(GLOW_SOUND, 0.6f, 1.5f, 5));
        };
    }

    // ---- footsteps ----------------------------------------------------------------------------------------

    /**
     * How a body's feet change the ground's step sound. From the original creature game's sound team: "the bigger
     * the foot is", the more low end comes through, and many feet make it "skitter" (Mix, "The Magical World of
     * Spore"). Minecraft has no filters on world sounds, so low end is pitch and loudness here.
     *
     * @param pitch   multiplier on the block's step pitch
     * @param volume  multiplier on the block's step volume
     * @param skitter many legs: each step is followed by a quick, quieter second tap
     */
    public record Footfall(float pitch, float volume, boolean skitter) {
        public static final Footfall PLAIN = new Footfall(1, 1, false);
    }

    /** Legs at or above this count skitter. */
    public static final int SKITTER_LEGS = 6;

    /** Footsteps for a body at a scale: the size of its feet is body scale times its legs' average part scale. */
    public static Footfall footfall(Genome g, PartLookup parts, double scale) {
        int legs = 0;
        double legScale = 0;
        for (PartPlacement p : g.parts()) {
            boolean leg = parts.get(p.partId()).map(PartDefinition::slot).map(s -> s.kind() == PartSlot.Kind.LEG).orElse(false);
            if (!leg) continue;
            legs += p.instances();
            legScale += p.scale() * p.instances();
        }
        if (legs == 0) return new Footfall(sizePitch(scale), 0.6f, false); // no legs: it slithers, softly
        double foot = scale * legScale / legs;
        boolean skitter = legs >= SKITTER_LEGS;
        float pitch = sizePitch(foot) * (skitter ? 1.15f : 1f);
        float volume = clamp((float) Math.sqrt(foot), 0.5f, 2.0f) * (skitter ? 0.8f : 1f);
        return new Footfall(clamp(pitch, MIN_PITCH, MAX_PITCH), volume, skitter);
    }

    private static Layer layer(String sound, float volume, float pitch, int delay) {
        return new Layer(sound, volume, clamp(pitch, MIN_PITCH, MAX_PITCH), delay);
    }

    private static float clamp(float v, float lo, float hi) {
        return Math.max(lo, Math.min(hi, v));
    }

    /** Every sound id this class can ask for, so a game test can check each one exists in the game. */
    public static List<String> allSounds() {
        List<String> out = new ArrayList<>();
        for (Timbre t : TIMBRES) out.addAll(t.sounds());
        out.addAll(List.of(DANCE_SOUND, FLARE_SOUND, GLOW_SOUND, SNIFF_SOUND));
        return out.stream().distinct().toList();
    }
}
