package dev.primordia.core.civ;

import dev.primordia.core.civ.rival.RivalTrait;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Random;

/**
 * A town's tune: 8 to 16 notes on 16 steps, in the note block's two octaves, with a lead voice, a drum pattern and a
 * bed of ambient sound under it. Cities have one of their own, made from their seed and trait.
 *
 * @param steps the pitch on each step, 0 to 24 as a note block counts them, or {@link #REST}
 */
public record Anthem(List<Integer> steps, Tempo tempo, Voice voice, Drums drums, Bed bed) {
    public static final int STEPS = 16, PITCHES = 25, LEAST = 8, REST = -1;
    /** Notes a vehicle of the town sounds as its horn. */
    public static final int HORN = 4;
    /** It is played through this many times; the drums come in on the second. */
    public static final int TIMES = 2;
    /** How far it is heard, in blocks, and the least time between two playings in one place, in ticks. */
    public static final int RANGE = 48, GAP = 5 * 60 * 20;
    /** A member who was away from the Hall this long is played in when they come home. */
    public static final int AWAY = 24_000;

    /** How long a step is, in ticks. */
    public enum Tempo {
        SLOW(8), STEADY(6), QUICK(4);

        public final int ticks;

        Tempo(int ticks) {
            this.ticks = ticks;
        }
    }

    /** The lead: the note block's tuned voices, by their vanilla names. */
    public enum Voice {
        HARP, BASS, FLUTE, BELL, GUITAR, CHIME, XYLOPHONE, IRON_XYLOPHONE, COW_BELL, DIDGERIDOO, BIT, BANJO, PLING;

        public String sound() {
            return "minecraft:block.note_block." + id(this);
        }

        public static Optional<Voice> byId(String id) {
            return Arrays.stream(values()).filter(v -> Anthem.id(v).equals(id)).findFirst();
        }
    }

    /** Four steps of drums, over and over: b the base drum, s the snare, h the hat. */
    public enum Drums {
        MARCH("bhsh"), WALK("b-s-"), DANCE("bbsh"), HEART("bb--");

        final String beat;

        Drums(String beat) {
            this.beat = beat;
        }
    }

    /** What is heard under the tune. */
    public enum Bed {
        WIND("minecraft:entity.breeze.idle_air", 8, 0.5f, 0.4f), WATER("minecraft:block.water.ambient", 8, 1, 0.7f),
        CROWD("minecraft:entity.villager.celebrate", 8, 0.9f, 0.35f), BELLS("minecraft:block.amethyst_block.chime", 4, 0.8f, 0.8f);

        final String sound;
        final int every;
        final float pitch, volume;

        Bed(String sound, int every, float pitch, float volume) {
            this.sound = sound;
            this.every = every;
            this.pitch = pitch;
            this.volume = volume;
        }
    }

    /** One sound of it: when, from the start, and how. */
    public record Hit(int tick, String sound, float pitch, float volume) {}

    public Anthem {
        steps = List.copyOf(steps);
    }

    public static String id(Enum<?> e) {
        return e.name().toLowerCase(Locale.ROOT);
    }

    public int notes() {
        return (int) steps.stream().filter(n -> n != REST).count();
    }

    public boolean valid() {
        return steps.size() == STEPS && notes() >= LEAST && steps.stream().allMatch(n -> n >= REST && n < PITCHES);
    }

    // ---- as a line ----------------------------------------------------------------------------------------------

    /** The tune as a short line: a letter a step, then the tempo, voice, drums and bed. */
    public String encode() {
        StringBuilder b = new StringBuilder();
        for (int n : steps) b.append(n == REST ? '-' : (char) ('a' + n));
        return b + "|" + id(tempo) + "|" + id(voice) + "|" + id(drums) + "|" + id(bed);
    }

    /** Reads a line, whether the tune is long enough or not; empty if it isn't one at all. */
    public static Optional<Anthem> draft(String line) {
        String[] f = line == null ? new String[0] : line.split("\\|", -1);
        if (f.length != 5 || f[0].length() != STEPS) return Optional.empty();
        List<Integer> steps = new ArrayList<>();
        for (char c : f[0].toCharArray()) {
            if (c != '-' && (c < 'a' || c >= 'a' + PITCHES)) return Optional.empty();
            steps.add(c == '-' ? REST : c - 'a');
        }
        try {
            return Optional.of(new Anthem(steps, Tempo.valueOf(f[1].toUpperCase(Locale.ROOT)), Voice.valueOf(f[2].toUpperCase(Locale.ROOT)),
                    Drums.valueOf(f[3].toUpperCase(Locale.ROOT)), Bed.valueOf(f[4].toUpperCase(Locale.ROOT))));
        } catch (IllegalArgumentException e) {
            return Optional.empty();
        }
    }

    /** Reads a whole tune. */
    public static Optional<Anthem> decode(String line) {
        return draft(line).filter(Anthem::valid);
    }

    // ---- playing it ---------------------------------------------------------------------------------------------

    /** The pitch a note block sounds a note at. */
    public static float pitch(int note) {
        return (float) Math.pow(2, (note - 12) / 12.0);
    }

    /** Every sound of it, in order. */
    public List<Hit> hits() {
        List<Hit> out = new ArrayList<>();
        for (int i = 0; i < steps.size() * TIMES; i++) {
            int s = i % steps.size(), at = i * tempo.ticks;
            if (i % bed.every == 0) out.add(new Hit(at, bed.sound, bed.pitch, bed.volume));
            if (i >= steps.size()) switch (drums.beat.charAt(s % 4)) {
                case 'b' -> out.add(new Hit(at, "minecraft:block.note_block.basedrum", 1, 0.6f));
                case 's' -> out.add(new Hit(at, "minecraft:block.note_block.snare", 1, 0.4f));
                case 'h' -> out.add(new Hit(at, "minecraft:block.note_block.hat", 1, 0.4f));
                default -> {}
            }
            if (steps.get(s) != REST) out.add(new Hit(at, voice.sound(), pitch(steps.get(s)), 1));
        }
        return out;
    }

    /** The horn of its vehicles: its first notes, close together. */
    public List<Hit> horn() {
        List<Hit> out = new ArrayList<>();
        for (int n : steps) if (n != REST && out.size() < HORN) out.add(new Hit(out.size() * Tempo.QUICK.ticks, voice.sound(), pitch(n), 1));
        return out;
    }

    // ---- played in on note blocks -------------------------------------------------------------------------------

    /** A note struck, and when. */
    public record Strike(int note, long tick) {}

    /**
     * A tune from notes as they were struck: the usual time between two is one step, and a longer wait leaves rests, as
     * far as the 16 steps have room for them. {@code before} gives what striking doesn't: the drums and the bed.
     */
    public static Optional<Anthem> played(List<Strike> strikes, Voice voice, Anthem before) {
        int n = strikes.size();
        if (n < LEAST || n > STEPS) return Optional.empty();
        long[] waits = new long[n - 1];
        for (int i = 1; i < n; i++) waits[i - 1] = Math.max(1, strikes.get(i).tick() - strikes.get(i - 1).tick());
        long[] sorted = waits.clone();
        Arrays.sort(sorted);
        double step = sorted[sorted.length / 2];
        List<Integer> steps = new ArrayList<>();
        int room = STEPS - n;
        for (int i = 0; i < n; i++) {
            if (i > 0) for (int rest = Math.min(room, (int) Math.round(waits[i - 1] / step) - 1); rest > 0; rest--, room--) steps.add(REST);
            steps.add(strikes.get(i).note());
        }
        while (steps.size() < STEPS) steps.add(REST);
        Tempo t = step <= 6 ? Tempo.QUICK : step <= 12 ? Tempo.STEADY : Tempo.SLOW;
        return Optional.of(new Anthem(steps, t, voice, before.drums, before.bed)).filter(Anthem::valid);
    }

    /** What a town that has none yet starts writing from. */
    public static Anthem blank() {
        List<Integer> none = new ArrayList<>();
        for (int i = 0; i < STEPS; i++) none.add(REST);
        return new Anthem(none, Tempo.STEADY, Voice.HARP, Drums.WALK, Bed.WIND);
    }

    // ---- a city's own -------------------------------------------------------------------------------------------

    /** Five notes that sound well in any order. */
    private static final int[] MAJOR = {0, 2, 4, 7, 9}, MINOR = {0, 3, 5, 7, 10};

    /** A rival city's tune: the same for ever for one seed, and in the manner of its trait. */
    public static Anthem ofCity(long seed, RivalTrait trait) {
        Random r = new Random(seed * 0x9E3779B97F4A7C15L + 17);
        return switch (trait) {
            case MARTIAL -> make(r, MINOR, 0, 8, Tempo.SLOW, r.nextBoolean() ? Voice.DIDGERIDOO : Voice.BASS, Drums.MARCH, Bed.CROWD);
            case MERCHANT -> make(r, MAJOR, 12, 14, Tempo.QUICK, r.nextBoolean() ? Voice.BANJO : Voice.XYLOPHONE, Drums.DANCE, Bed.CROWD);
            case DEVOUT -> make(r, MAJOR, 7, 9, Tempo.SLOW, r.nextBoolean() ? Voice.CHIME : Voice.BELL, Drums.HEART, Bed.BELLS);
            case BUILDER -> make(r, MAJOR, 5, 12, Tempo.STEADY, r.nextBoolean() ? Voice.IRON_XYLOPHONE : Voice.GUITAR, Drums.WALK, Bed.WATER);
            case HERMIT -> make(r, MINOR, 7, 8, Tempo.STEADY, r.nextBoolean() ? Voice.FLUTE : Voice.HARP, Drums.HEART, Bed.WIND);
        };
    }

    private static Anthem make(Random r, int[] scale, int from, int notes, Tempo t, Voice v, Drums d, Bed b) {
        // Half the tune, then the same half ending elsewhere, so that it is one tune and not a row of notes.
        Integer[] steps = new Integer[STEPS];
        List<Integer> at = new ArrayList<>(List.of(1, 2, 3, 4, 5, 6, 7));
        java.util.Collections.shuffle(at, r);
        List<Integer> sounded = new ArrayList<>(at.subList(0, notes / 2 - 1));
        sounded.add(0);
        int degree = r.nextInt(3);
        for (int i = 0; i < STEPS / 2; i++) {
            if (!sounded.contains(i)) {
                steps[i] = steps[i + STEPS / 2] = REST;
                continue;
            }
            steps[i] = note(scale, from, degree);
            steps[i + STEPS / 2] = note(scale, from, i >= STEPS / 4 ? Math.max(0, degree - 1) : degree);
            degree = Math.max(0, Math.min(6, degree + r.nextInt(5) - 2));
        }
        // An odd number of notes has one more, at the end.
        if (notes % 2 == 1) for (int i = STEPS - 1; i >= 0; i--) if (steps[i] == REST) {
            steps[i] = note(scale, from, 0);
            break;
        }
        return new Anthem(Arrays.asList(steps), t, v, d, b);
    }

    private static int note(int[] scale, int from, int degree) {
        return Math.min(PITCHES - 1, from + scale[degree % scale.length] + 12 * (degree / scale.length));
    }
}
