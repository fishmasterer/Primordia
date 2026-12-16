package dev.primordia.core.voice;

import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.PartDefinition;
import dev.primordia.core.part.PartLookup;
import dev.primordia.core.part.PartSlot;
import dev.primordia.core.social.Display;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.random.RandomGenerator;

/**
 * A creature's voice, built from its body: the mouth picks the timbre (a beak chirps, fangs snarl, a crusher
 * rumbles), size sets the pitch (big bodies are low), the species id nudges it so every species sounds a little
 * its own, and other parts add a layer on top (wings flap, quills rattle, glowing eyes chime).
 *
 * <p>Sounds are vanilla sound ids played with pitch and volume changes, so no new audio assets are needed. The
 * Minecraft side only looks the ids up and plays them; everything that decides what is heard lives here.
 */
public final class Voice {
    private Voice() {}

    /** What a creature is saying. */
    public enum Utterance {
        /** Now and then, when nothing is happening. */
        IDLE,
        /** The Call display, and a wild creature asking for one. */
        CALL,
        /** The Roar ability, an apex charging, a threat. */
        ROAR,
        /** A short warning before a bite. */
        GROWL,
        /** A display it liked. */
        HAPPY,
        /** A display it didn't want. */
        ANNOYED,
        HURT,
        DEATH
    }

    /** One sound to play: a vanilla sound id at a volume and pitch, after {@code delay} ticks. */
    public record Layer(String sound, float volume, float pitch, int delay) {}

    /**
     * The sound set of one mouth family. Pitches are multipliers on top of the body's own pitch.
     */
    public record Timbre(String name, String idle, String call, String roar, String growl, String hurt, String death,
                         float callPitch, float roarPitch) {}

    /** A part that adds a sound to some utterances. */
    public record Accent(String sound, float volume, float pitch, List<Utterance> on) {
        public Accent { on = List.copyOf(on); }
    }

    /** A creature's voice: its timbre, its base pitch and up to {@link #MAX_ACCENTS} accent layers. */
    public record Profile(Timbre timbre, float pitch, List<Accent> accents) {
        public Profile { accents = List.copyOf(accents); }
    }

    public static final int MAX_ACCENTS = 2;
    /** Pitch limits Minecraft accepts (0.5 to 2.0), kept a little inside so variation never clips. */
    public static final float MIN_PITCH = 0.5f, MAX_PITCH = 2.0f;
    /** A species' signature: its id moves the pitch by up to this much either way. */
    public static final float SPECIES_SPREAD = 0.08f;
    /** Each utterance wobbles by up to this much either way, so repeats don't sound copied. */
    public static final float JITTER = 0.05f;

    // ---- timbres (one per mouth) -------------------------------------------------------------------------

    public static final Timbre CRITTER = new Timbre("critter", "minecraft:entity.fox.ambient", "minecraft:entity.fox.screech",
            "minecraft:entity.fox.aggro", "minecraft:entity.fox.aggro", "minecraft:entity.fox.hurt", "minecraft:entity.fox.death", 1.0f, 0.8f);
    public static final Timbre BIRD = new Timbre("bird", "minecraft:entity.parrot.ambient", "minecraft:entity.parrot.ambient",
            "minecraft:entity.goat.screaming.ambient", "minecraft:entity.parrot.hurt", "minecraft:entity.parrot.hurt", "minecraft:entity.parrot.death", 1.2f, 1.1f);
    public static final Timbre HUNTER = new Timbre("hunter", "minecraft:entity.wolf.ambient", "minecraft:entity.wolf.howl",
            "minecraft:entity.ravager.roar", "minecraft:entity.wolf.growl", "minecraft:entity.wolf.hurt", "minecraft:entity.wolf.death", 1.0f, 1.25f);
    public static final Timbre BRUTE = new Timbre("brute", "minecraft:entity.ravager.ambient", "minecraft:entity.ravager.celebrate",
            "minecraft:entity.ravager.roar", "minecraft:entity.ravager.ambient", "minecraft:entity.ravager.hurt", "minecraft:entity.ravager.death", 1.0f, 0.9f);
    public static final Timbre TUSKER = new Timbre("tusker", "minecraft:entity.hoglin.ambient", "minecraft:item.goat_horn.sound.0",
            "minecraft:entity.hoglin.angry", "minecraft:entity.hoglin.angry", "minecraft:entity.hoglin.hurt", "minecraft:entity.hoglin.death", 1.0f, 0.9f);
    public static final Timbre GRAZER = new Timbre("grazer", "minecraft:entity.camel.ambient", "minecraft:entity.goat.ambient",
            "minecraft:entity.goat.screaming.ambient", "minecraft:entity.camel.ambient", "minecraft:entity.camel.hurt", "minecraft:entity.camel.death", 0.9f, 0.8f);
    public static final Timbre DRIFTER = new Timbre("drifter", "minecraft:entity.axolotl.idle_air", "minecraft:entity.dolphin.ambient",
            "minecraft:entity.guardian.ambient", "minecraft:entity.axolotl.idle_air", "minecraft:entity.axolotl.hurt", "minecraft:entity.axolotl.death", 0.6f, 0.7f);
    /** No mouth at all: a dry chitter. */
    public static final Timbre CHITTER = new Timbre("chitter", "minecraft:entity.silverfish.ambient", "minecraft:entity.silverfish.ambient",
            "minecraft:entity.spider.ambient", "minecraft:entity.spider.ambient", "minecraft:entity.silverfish.hurt", "minecraft:entity.silverfish.death", 1.3f, 0.9f);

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

    // ---- accents (other parts) ---------------------------------------------------------------------------

    private static final List<Utterance> SHOW = List.of(Utterance.CALL, Utterance.ROAR);
    private static final List<Utterance> THREAT = List.of(Utterance.ROAR, Utterance.GROWL);

    public static final Accent RATTLE = new Accent("minecraft:entity.skeleton.ambient", 0.5f, 1.6f, THREAT);
    public static final Accent FLARE = new Accent("minecraft:item.armor.equip_elytra", 0.8f, 1.3f, SHOW);
    public static final Accent FLAP = new Accent("minecraft:entity.phantom.flap", 0.7f, 1.0f, SHOW);
    public static final Accent CHIME = new Accent("minecraft:block.amethyst_block.chime", 0.8f, 1.2f, List.of(Utterance.CALL, Utterance.HAPPY));
    public static final Accent SPLASH = new Accent("minecraft:entity.dolphin.splash", 0.5f, 1.0f, List.of(Utterance.CALL));
    public static final Accent CLACK = new Accent("minecraft:entity.goat.ram_impact", 0.6f, 1.1f, List.of(Utterance.ROAR));
    public static final Accent CLANK = new Accent("minecraft:item.armor.equip_chain", 0.6f, 0.8f, List.of(Utterance.ROAR, Utterance.HURT));
    public static final Accent THUD = new Accent("minecraft:entity.iron_golem.step", 0.7f, 0.8f, List.of(Utterance.ROAR));

    private static final Map<String, Accent> PART_ACCENTS = Map.ofEntries(
            Map.entry("primordia:spikes_back", RATTLE),
            Map.entry("primordia:detail_quills", RATTLE),
            Map.entry("primordia:detail_frill", FLARE),
            Map.entry("primordia:detail_horns", CLACK),
            Map.entry("primordia:detail_tail_club", THUD),
            Map.entry("primordia:eyes_glow", CHIME),
            Map.entry("primordia:body_plates", CLANK),
            Map.entry("primordia:body_shell", CLANK));

    /** The accent a part adds, if any. Wings and fins from add-ons still flap or splash. */
    public static Optional<Accent> accent(String partId, PartSlot slot) {
        Accent a = PART_ACCENTS.get(partId);
        if (a != null) return Optional.of(a);
        if (slot == null) return Optional.empty();
        return switch (slot.kind()) {
            case WING -> Optional.of(FLAP);
            case FIN -> Optional.of(SPLASH);
            default -> Optional.empty();
        };
    }

    // ---- profile ---------------------------------------------------------------------------------------

    /**
     * Base pitch for a body of this scale (1.0 is the starter size): bigger is lower, by the inverse square root,
     * so a creature twice as big is about a fifth lower, not half.
     */
    public static float sizePitch(double scale) {
        double s = Math.max(0.1, scale);
        return clamp((float) (1.0 / Math.sqrt(s)), 0.6f, 1.8f);
    }

    /** A species' fixed pitch nudge from its id, between -{@link #SPECIES_SPREAD} and +{@link #SPECIES_SPREAD}. */
    public static float speciesNudge(long seed) {
        long h = seed * 0x9E3779B97F4A7C15L;
        h ^= h >>> 31;
        double unit = (h >>> 11) / (double) (1L << 53); // 0..1
        return (float) ((unit * 2 - 1) * SPECIES_SPREAD);
    }

    /** The voice of a body at a scale. */
    public static Profile of(Genome g, PartLookup parts, double scale) {
        Timbre timbre = CHITTER;
        // The mouth on the spine's end wins, then the biggest one; the order of the part list is the tie-break.
        PartPlacement mouth = null;
        Map<Accent, Integer> weight = new LinkedHashMap<>();
        for (PartPlacement p : g.parts()) {
            Optional<PartDefinition> def = parts.get(p.partId());
            PartSlot slot = def.map(PartDefinition::slot).orElse(null);
            if (slot != null && slot.kind() == PartSlot.Kind.MOUTH) {
                if (mouth == null || p.seg() > mouth.seg() || (p.seg() == mouth.seg() && p.scale() > mouth.scale())) mouth = p;
                continue;
            }
            accent(p.partId(), slot).ifPresent(a -> weight.merge(a, p.instances(), Integer::sum));
        }
        if (mouth != null) timbre = timbre(mouth.partId());
        List<Accent> accents = new ArrayList<>(weight.keySet());
        accents.sort(Comparator.comparingInt((Accent a) -> -weight.get(a))); // stable: placement order breaks ties
        if (accents.size() > MAX_ACCENTS) accents = accents.subList(0, MAX_ACCENTS);
        long seed = g.id().getMostSignificantBits() ^ g.id().getLeastSignificantBits();
        float pitch = clamp(sizePitch(scale) * (1 + speciesNudge(seed)), MIN_PITCH, MAX_PITCH);
        return new Profile(timbre, pitch, accents);
    }

    /** A body with no genome yet (a plain player, a creature before it loads): the critter voice at a size. */
    public static Profile plain(double scale) {
        return new Profile(CRITTER, sizePitch(scale), List.of());
    }

    // ---- what is heard ---------------------------------------------------------------------------------

    /** The layers to play for an utterance. The voice comes first; accents follow a moment later. */
    public static List<Layer> speak(Profile v, Utterance u, RandomGenerator rng) {
        Timbre t = v.timbre();
        float jitter = 1 + (float) ((rng.nextDouble() * 2 - 1) * JITTER);
        float base = v.pitch() * jitter;
        List<Layer> out = new ArrayList<>();
        switch (u) {
            case IDLE -> out.add(layer(t.idle(), 0.6f, base, 0));
            case CALL -> {
                out.add(layer(t.call(), 1.0f, base * t.callPitch(), 0));
                // A second, higher answer note makes it read as a call, not a grunt.
                out.add(layer(t.idle(), 0.5f, base * t.callPitch() * 1.25f, 6));
            }
            case ROAR -> out.add(layer(t.roar(), 1.2f, base * t.roarPitch(), 0));
            case GROWL -> out.add(layer(t.growl(), 0.45f, base * 0.85f, 0));
            case HAPPY -> {
                out.add(layer(t.idle(), 0.8f, base * 1.3f, 0));
                out.add(layer(t.idle(), 0.6f, base * 1.5f, 4));
            }
            case ANNOYED -> out.add(layer(t.growl(), 0.7f, base * 0.8f, 0));
            case HURT -> out.add(layer(t.hurt(), 1.0f, base, 0));
            case DEATH -> out.add(layer(t.death(), 1.0f, base * 0.9f, 0));
        }
        for (Accent a : v.accents()) {
            if (!a.on().contains(u)) continue;
            out.add(layer(a.sound(), a.volume(), a.pitch() * jitter, 3));
        }
        return out;
    }

    /**
     * What a wild creature does to ask for a display, so the wish reads without the icon: it calls for a call,
     * stomps for a dance, rustles for a flare and chimes for a glow. An empty display is a wish for food: a sniff.
     */
    public static List<Layer> ask(Profile v, Optional<Display> wish, RandomGenerator rng) {
        if (wish.isEmpty()) {
            List<Layer> out = new ArrayList<>(speak(v, Utterance.IDLE, rng));
            out.add(layer("minecraft:entity.fox.sniff", 0.8f, v.pitch(), 8));
            return out;
        }
        float p = v.pitch();
        return switch (wish.get()) {
            case CALL -> speak(v, Utterance.CALL, rng);
            case DANCE -> List.of(layer("minecraft:block.note_block.basedrum", 0.9f, p, 0),
                    layer("minecraft:block.note_block.basedrum", 0.9f, p, 5),
                    layer("minecraft:block.note_block.basedrum", 0.9f, p * 1.2f, 10));
            case FLARE -> List.of(layer(FLARE.sound(), 0.8f, FLARE.pitch(), 0), layer(v.timbre().idle(), 0.5f, p, 4));
            case GLOW -> List.of(layer(CHIME.sound(), 0.8f, 1.0f, 0), layer(CHIME.sound(), 0.6f, 1.5f, 5));
        };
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
        for (Timbre t : TIMBRES) out.addAll(List.of(t.idle(), t.call(), t.roar(), t.growl(), t.hurt(), t.death()));
        for (Accent a : List.of(RATTLE, FLARE, FLAP, CHIME, SPLASH, CLACK, CLANK, THUD)) out.add(a.sound());
        out.add("minecraft:entity.fox.sniff");
        out.add("minecraft:block.note_block.basedrum");
        return out.stream().distinct().toList();
    }
}
