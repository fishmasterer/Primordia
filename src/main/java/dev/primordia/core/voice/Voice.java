package dev.primordia.core.voice;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.look.ApexLook;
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
 * The land mouths' voices and bites are Primordia's own synthesised sounds; eating, and the voices of tiny sea bodies and
 * mouthless ones, are vanilla sound ids played with new pitch and volume. Mandibles and proboscis use Primordia's own
 * synthesised sounds. Nothing comes from other games.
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
        /** A fight begins: a boss has seen you. */
        CHALLENGE,
        /** It winds up something quick, or something you had better not be hit by. */
        WARN_LIGHT, WARN_HEAVY,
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
                         float callPitch, float roarPitch, String bite, String eat, String happy) {
        /** A mouth with no happy sound of its own murmurs higher instead (see {@link #voice}). */
        Timbre(String name, String idle, String call, String roar, String growl, String hurt, String death, float callPitch, float roarPitch, String bite, String eat) {
            this(name, idle, call, roar, growl, hurt, death, callPitch, roarPitch, bite, eat, idle);
        }

        List<String> sounds() { return List.of(idle, call, roar, growl, hurt, death, bite, eat, happy); }
    }

    /**
     * A creature's voice: its main timbre, an optional second one from another kind of mouth, and its pitch.
     *
     * @param apex the apex body whose own voice this is ({@link ApexVoice}), or null; it still bites and eats as its mouth does
     */
    public record Profile(Timbre timbre, Optional<Timbre> second, float pitch, String apex) {
        public Profile(Timbre timbre, Optional<Timbre> second, float pitch) { this(timbre, second, pitch, null); }
    }

    /** Pitch limits Minecraft accepts. */
    public static final float MIN_PITCH = 0.5f, MAX_PITCH = 2.0f;
    /** Each utterance wobbles by up to this much either way (vanilla voices wobble by up to 0.2). */
    public static final float JITTER = 0.1f;
    /** How loud a second mouth's voice is under the first. */
    public static final float SECOND_VOLUME = 0.45f;

    // ---- timbres (one per mouth) -------------------------------------------------------------------------
    // Everything but eating is Primordia's own, made for each mouth (tools/sounds/calls.py, bites in strikes.py).

    public static final Timbre CRITTER = new Timbre("critter", "primordia:creature.critter.idle", "primordia:creature.critter.call",
            "primordia:creature.critter.roar", "primordia:creature.critter.growl", "primordia:creature.critter.hurt", "primordia:creature.critter.death", 1.0f, 1.0f,
            "primordia:creature.bite.nip", "minecraft:entity.fox.eat", "primordia:creature.critter.happy");
    public static final Timbre BIRD = new Timbre("bird", "primordia:creature.bird.idle", "primordia:creature.bird.call",
            "primordia:creature.bird.roar", "primordia:creature.bird.growl", "primordia:creature.bird.hurt", "primordia:creature.bird.death", 1.0f, 1.0f,
            "primordia:creature.bite.beak", "minecraft:entity.parrot.eat", "primordia:creature.bird.happy");
    public static final Timbre HUNTER = new Timbre("hunter", "primordia:creature.hunter.idle", "primordia:creature.hunter.call",
            "primordia:creature.hunter.roar", "primordia:creature.hunter.growl", "primordia:creature.hunter.hurt", "primordia:creature.hunter.death", 1.0f, 1.0f,
            "primordia:creature.bite.fangs", "minecraft:entity.fox.eat", "primordia:creature.hunter.happy");
    public static final Timbre BRUTE = new Timbre("brute", "primordia:creature.brute.idle", "primordia:creature.brute.call",
            "primordia:creature.brute.roar", "primordia:creature.brute.growl", "primordia:creature.brute.hurt", "primordia:creature.brute.death", 1.0f, 1.0f,
            "primordia:creature.bite.crusher", "minecraft:block.bone_block.break", "primordia:creature.brute.happy");
    public static final Timbre TUSKER = new Timbre("tusker", "primordia:creature.tusker.idle", "primordia:creature.tusker.call",
            "primordia:creature.tusker.roar", "primordia:creature.tusker.growl", "primordia:creature.tusker.hurt", "primordia:creature.tusker.death", 1.0f, 1.0f,
            "primordia:creature.bite.gore", "minecraft:entity.generic.eat", "primordia:creature.tusker.happy");
    public static final Timbre GRAZER = new Timbre("grazer", "primordia:creature.grazer.idle", "primordia:creature.grazer.call",
            "primordia:creature.grazer.roar", "primordia:creature.grazer.growl", "primordia:creature.grazer.hurt", "primordia:creature.grazer.death", 1.0f, 1.0f,
            "primordia:creature.bite.chomp", "minecraft:entity.camel.eat", "primordia:creature.grazer.happy");
    public static final Timbre DRIFTER = new Timbre("drifter", "primordia:creature.drifter.idle", "primordia:creature.drifter.call",
            "primordia:creature.drifter.roar", "primordia:creature.drifter.growl", "primordia:creature.drifter.hurt", "primordia:creature.drifter.death", 1.0f, 1.0f,
            "primordia:creature.bite.slurp", "minecraft:entity.dolphin.eat", "primordia:creature.drifter.happy");
    /** No mouth at all: a dry chitter. */
    public static final Timbre CHITTER = new Timbre("chitter", "minecraft:entity.silverfish.ambient", "minecraft:entity.silverfish.ambient",
            "minecraft:entity.spider.ambient", "minecraft:entity.spider.ambient", "minecraft:entity.silverfish.hurt", "minecraft:entity.silverfish.death", 1.3f, 0.9f,
            "minecraft:entity.evoker_fangs.attack", "minecraft:entity.generic.eat");

    /*
     * Two mouths vanilla has nothing close to get sounds made for Primordia (tools/sounds/synth.py): insect jaws
     * click and rattle, and a feeding tube pipes like a reed. Hurt and death stay vanilla.
     */
    /** Mandibles: sharp chitters, and a rattle with a hiss as a threat. */
    public static final Timbre MANDIBLER = new Timbre("mandibler", "primordia:creature.mandibles.chitter", "primordia:creature.mandibles.chitter",
            "primordia:creature.mandibles.threat", "primordia:creature.mandibles.threat", "minecraft:entity.silverfish.hurt", "minecraft:entity.spider.death", 1.0f, 1.0f,
            "primordia:creature.mandibles.chitter", "minecraft:entity.generic.eat");
    /** A proboscis: reedy piping calls and a falling drone. */
    public static final Timbre PIPER = new Timbre("piper", "primordia:creature.proboscis.call", "primordia:creature.proboscis.call",
            "primordia:creature.proboscis.drone", "primordia:creature.proboscis.drone", "minecraft:entity.bee.hurt", "minecraft:entity.bee.death", 1.0f, 0.9f,
            "minecraft:entity.bee.sting", "minecraft:item.honey_bottle.drink");

    public static final List<Timbre> TIMBRES = List.of(CRITTER, BIRD, HUNTER, BRUTE, TUSKER, GRAZER, DRIFTER, CHITTER, MANDIBLER, PIPER);

    private static final Map<String, Timbre> MOUTHS = Map.ofEntries(
            Map.entry("primordia:mouth_basic", CRITTER),
            Map.entry("primordia:mouth_beak", BIRD),
            Map.entry("primordia:mouth_fangs", HUNTER),
            Map.entry("primordia:mouth_crusher", BRUTE),
            Map.entry("primordia:mouth_tusks", TUSKER),
            Map.entry("primordia:mouth_grazer", GRAZER),
            Map.entry("primordia:mouth_filter", DRIFTER),
            Map.entry("primordia:mouth_mandibles", MANDIBLER),
            Map.entry("primordia:mouth_proboscis", PIPER),
            Map.entry("primordia:mouth_long_bill", BIRD),
            Map.entry("primordia:mouth_duck_bill", BIRD),
            Map.entry("primordia:mouth_horn_beak", BRUTE),
            Map.entry("primordia:mouth_river_jaws", BRUTE),
            Map.entry("primordia:mouth_stag_jaws", MANDIBLER),
            Map.entry("primordia:mouth_gape", DRIFTER),
            Map.entry("primordia:mouth_tube", PIPER),
            Map.entry("primordia:mouth_snuffler", GRAZER));

    /** The timbre a mouth part gives. Mouths from add-ons sound like the basic mouth. */
    public static Timbre timbre(String mouthId) {
        return MOUTHS.getOrDefault(mouthId, CRITTER);
    }

    // ---- sea voices (Tide Pool) -------------------------------------------------------------------------

    /*
     * Tiny sea bodies get their own voices. The land voices above are made for dog- to bear-sized creatures; at
     * Spawnling size every one of them hit the top pitch, so a fox or wolf mouth came out as the same puppy yip.
     * Cell-stage games give their small swimmers squeaks, bubbles and clicks instead, so these come from
     * Minecraft's own water life: axolotls, tadpoles, squid, pufferfish, dolphins and bubbles.
     */
    /** A small, plain mouth: chirpy squeaks. */
    public static final Timbre SQUEAKER = new Timbre("squeaker", "minecraft:entity.axolotl.idle_water", "minecraft:entity.dolphin.ambient_water",
            "minecraft:entity.puffer_fish.blow_up", "minecraft:entity.puffer_fish.blow_out", "minecraft:entity.tadpole.hurt", "minecraft:entity.tadpole.death", 1.0f, 0.9f,
            "minecraft:entity.axolotl.attack", "minecraft:entity.generic.eat");
    /** A filter mouth: bubbly burbles. */
    public static final Timbre BURBLER = new Timbre("burbler", "minecraft:block.bubble_column.bubble_pop", "minecraft:entity.glow_squid.ambient",
            "minecraft:entity.squid.squirt", "minecraft:entity.squid.squirt", "minecraft:entity.squid.hurt", "minecraft:entity.squid.death", 1.1f, 0.8f,
            "minecraft:block.bubble_column.bubble_pop", "minecraft:entity.generic.eat");
    /** Fangs: croaks and snaps. */
    public static final Timbre SNAPPER = new Timbre("snapper", "minecraft:entity.frog.ambient", "minecraft:entity.dolphin.play",
            "minecraft:entity.puffer_fish.blow_up", "minecraft:entity.axolotl.attack", "minecraft:entity.puffer_fish.hurt", "minecraft:entity.puffer_fish.death", 1.0f, 0.8f,
            "minecraft:entity.axolotl.attack", "minecraft:entity.generic.eat");

    public static final List<Timbre> SEA_TIMBRES = List.of(SQUEAKER, BURBLER, SNAPPER);

    private static final Map<String, Timbre> SEA_MOUTHS = Map.of(
            "primordia:mouth_basic", SQUEAKER,
            "primordia:mouth_filter", BURBLER,
            "primordia:mouth_fangs", SNAPPER);

    /** Sea pitch at the smallest and largest Tide Pool sizes, in blocks tall. */
    public static final float SEA_PITCH_SMALL = 1.65f, SEA_PITCH_BIG = 1.1f;
    public static final double SEA_SMALL = 0.16, SEA_BIG = 0.5;
    /** How far one individual's voice sits from its size's pitch, either way. */
    public static final float INDIVIDUAL = 0.12f;

    /**
     * The voice of a tiny sea body (a Spawnling or a micro-swimmer), {@code height} blocks tall. The front mouth
     * picks a sea timbre. Pitch falls as it grows, spread over the whole Tide Pool range instead of all hitting
     * the ceiling, and each body has its own fixed offset from its id, so two of the same size still differ.
     */
    public static Profile sea(Genome g, PartLookup parts, double height) {
        List<PartPlacement> mouths = new ArrayList<>();
        for (PartPlacement p : g.parts()) {
            if (parts.get(p.partId()).map(PartDefinition::slot).map(s -> s.kind() == PartSlot.Kind.MOUTH).orElse(false)) mouths.add(p);
        }
        mouths.sort((a, b) -> Double.compare(b.seg(), a.seg()));
        Timbre first = mouths.isEmpty() ? CHITTER : SEA_MOUTHS.getOrDefault(mouths.get(0).partId(), SQUEAKER);
        Optional<Timbre> second = mouths.stream().map(p -> SEA_MOUTHS.getOrDefault(p.partId(), SQUEAKER)).filter(t -> t != first).findFirst();
        double t = Math.max(0, Math.min(1, (height - SEA_SMALL) / (SEA_BIG - SEA_SMALL)));
        float pitch = (float) (SEA_PITCH_SMALL + (SEA_PITCH_BIG - SEA_PITCH_SMALL) * t);
        return new Profile(first, second, clamp(pitch * individual(g.id()), MIN_PITCH, 1.85f));
    }

    /** A fixed pitch factor from an id, between 1 - INDIVIDUAL and 1 + INDIVIDUAL. */
    public static float individual(java.util.UUID id) {
        long h = id.getMostSignificantBits() ^ Long.rotateLeft(id.getLeastSignificantBits(), 17);
        h ^= h >>> 33; h *= 0xff51afd7ed558ccdL; h ^= h >>> 33;
        double u = (h >>> 11) * 0x1.0p-53;
        return (float) (1 - INDIVIDUAL + 2 * INDIVIDUAL * u);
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
        String apex = ApexLook.of(g);
        return new Profile(first, second, sizePitch(scale), apex != null && ApexVoice.bodies().contains(apex) ? apex : null);
    }

    /** A body with no genome yet (a creature before it loads): the critter voice at a size. */
    public static Profile plain(double scale) {
        return new Profile(CRITTER, Optional.empty(), sizePitch(scale));
    }

    // ---- what is heard ---------------------------------------------------------------------------------

    /** The layers to play for an utterance. */
    public static List<Layer> speak(Profile v, Utterance u, RandomGenerator rng) {
        List<Layer> own = v.apex() == null ? null : ApexVoice.speak(v.apex(), u, rng);
        if (own != null) return own;
        float base = v.pitch() * (1 + (float) ((rng.nextDouble() * 2 - 1) * JITTER));
        List<Layer> out = new ArrayList<>(voice(v.timbre(), u, base, 1.0f));
        // A second kind of mouth joins in on the loud utterances, quieter and a moment later.
        if (v.second().isPresent() && (u == Utterance.CALL || u == Utterance.ROAR || u == Utterance.WARN_HEAVY || u == Utterance.HURT)) {
            for (Layer l : voice(v.second().get(), u, base, SECOND_VOLUME)) out.add(new Layer(l.sound(), l.volume(), l.pitch(), l.delay() + 3));
        }
        return out;
    }

    private static List<Layer> voice(Timbre t, Utterance u, float base, float vol) {
        return switch (u) {
            case IDLE -> List.of(layer(t.idle(), 0.6f * vol, base, 0));
            // A second, higher note makes it read as a call, not a grunt.
            case CALL -> List.of(layer(t.call(), vol, base * t.callPitch(), 0), layer(t.idle(), 0.5f * vol, base * t.callPitch() * 1.25f, 6));
            case ROAR, WARN_HEAVY -> List.of(layer(t.roar(), 1.2f * vol, base * t.roarPitch(), 0));
            case GROWL, CHALLENGE, WARN_LIGHT -> List.of(layer(t.growl(), 0.45f * vol, base * 0.85f, 0));
            // Rising, like a question.
            case CURIOUS -> List.of(layer(t.idle(), 0.7f * vol, base, 0), layer(t.idle(), 0.6f * vol, base * 1.3f, 5));
            case HAPPY -> !t.happy().equals(t.idle()) ? List.of(layer(t.happy(), 0.8f * vol, base, 0)) : List.of(layer(t.idle(), 0.8f * vol, base * 1.3f, 0), layer(t.idle(), 0.6f * vol, base * 1.5f, 4));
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
        for (Timbre t : SEA_TIMBRES) out.addAll(t.sounds());
        out.addAll(List.of(DANCE_SOUND, FLARE_SOUND, GLOW_SOUND, SNIFF_SOUND));
        return out.stream().distinct().toList();
    }
}
