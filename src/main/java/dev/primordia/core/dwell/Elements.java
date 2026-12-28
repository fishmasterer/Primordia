package dev.primordia.core.dwell;

import dev.primordia.core.companion.Abilities;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * What water, dry land, the dark and the sun do to a body ({@code docs/elements.md}). A body is born to land, water or
 * the underground, which gives it one way to breathe and maybe eyes for the dark, and its parts add the rest. Breath
 * and Wet are clocks that hurt when they run out; Dark and Glare never hurt, they only take sight away. Pure.
 */
public final class Elements {
    private Elements() {}

    /** Seconds under water for a body with no gills, and for one with a swim part. */
    public static final int BREATH_SECONDS = 30, FIN_BREATH_SECONDS = 120;
    /** Seconds out of water for a body with no lungs, and for one with slime skin. */
    public static final int WET_SECONDS = 30, SLIME_WET_SECONDS = 120;
    /** Seconds with wet feet to have it all back. */
    public static final int WET_REFILL_SECONDS = 3;
    /** Health lost each second to a clock of Wet that has run out. */
    public static final float WET_HURT = 1f;
    /** Relaxed, every clock lasts this much longer. */
    public static final int RELAXED = 2;

    /** Light at the eyes under this is Dark. */
    public static final int DARK_BELOW = 4;
    /** Names, health bars and the glint before a strike aren't seen beyond this many blocks. */
    public static final double DARK_SIGHT = 6, GLARE_SIGHT = 12;
    /** How much wider shots spread while you can't see well. */
    public static final double BLIND_SPREAD = 1.5;
    /** A part that glows lifts the Dark this far around it, and its body is noticed from this much further. */
    public static final double GLOW_RANGE = 8, GLOW_NOTICED = 2;
    /** Seconds after a creature's blow in which its next one from out of your sight is no surprise. */
    public static final int SURPRISE_SECONDS = 30;

    /** Echo: how far it reaches, how long it shows and how often it comes, in ticks. */
    /** What a side line feels under water: how far, schools of so many within so many blocks of each other, and bodies this big. Looks every so many ticks. */
    public static final double SIDE_RANGE = 32, SCHOOL_WIDE = 12;
    public static final int SCHOOL = 3, SIDE_EVERY = 5;

    public static boolean felt(double width, double height) { return width * width * height >= 2; }

    public static final double ECHO_RANGE = 24;
    public static final int ECHO_TICKS = 60, ECHO_EVERY = 400;

    /** What the light does to a body's sight. */
    public enum Sense {
        CLEAR(0), DARK(DARK_SIGHT), GLARE(GLARE_SIGHT);

        /** How far names and warnings are seen, in blocks; 0 for as far as ever. */
        public final double sight;

        Sense(double sight) { this.sight = sight; }

        public String id() { return name().toLowerCase(java.util.Locale.ROOT); }

        public static Sense byId(String id) {
            for (Sense s : values()) if (s.id().equals(id)) return s;
            return CLEAR;
        }

        public boolean hides(double distance) { return this != CLEAR && distance > sight; }
    }

    /** A body as the elements see it: where it was born, and what its parts let it do. */
    public record Body(Dwelling born, Set<String> abilities) {
        public Body {
            if (born == null) born = Dwelling.LAND;
            abilities = Set.copyOf(abilities);
        }

        private boolean has(String ability) { return abilities.contains(ability); }

        /** Whether it breathes in the open air for good. */
        public boolean breathesAir() { return born != Dwelling.WATER || has(Abilities.LUNGS); }

        /** Whether it breathes under water for good: by gills, or because it keeps its own air. */
        public boolean breathesWater() { return born == Dwelling.WATER || has(Abilities.GILLS) || has(Abilities.SEALED); }

        /** Whether the dark takes nothing from it. */
        public boolean seesInDark() { return born == Dwelling.UNDERGROUND || has(Abilities.NIGHT_EYES) || has(Abilities.GLOW); }

        /** Whether dark water takes nothing from it: whatever swims has eyes for the sea, if not for a cave. */
        public boolean seesUnderWater() { return born == Dwelling.WATER || has(Abilities.GILLS) || has(Abilities.SWIM); }

        /** The same body with its own light put out. Eyes made for the dark still see. */
        public Body snuffed() {
            Set<String> left = new java.util.HashSet<>(abilities);
            left.remove(Abilities.GLOW);
            return new Body(born, left);
        }

        /** Whether open daylight takes nothing from it. */
        public boolean bearsGlare() { return born != Dwelling.UNDERGROUND || has(Abilities.LIDDED_EYES); }

        /** Whether it can stay in a layer with no clock running. The dark and the glare have none, so they stop nobody. */
        public boolean canStay(Dwelling layer) { return layer == Dwelling.WATER ? breathesWater() : breathesAir(); }

        /** Whether nothing about a layer is hard on it. */
        public boolean atHome(Dwelling layer) {
            return switch (layer) {
                case LAND -> breathesAir() && bearsGlare();
                case WATER -> breathesWater();
                case UNDERGROUND -> breathesAir() && seesInDark();
                case AIR -> false; // on hold
            };
        }

        /** Every layer it is at home in, in the order they are told. */
        public List<Dwelling> reach() {
            List<Dwelling> out = new ArrayList<>();
            for (Dwelling d : Dwelling.values()) if (atHome(d)) out.add(d);
            return out;
        }

        /** Seconds its breath lasts under water, or 0 for ever. */
        public int breathSeconds(boolean relaxed) {
            if (breathesWater()) return 0;
            return (has(Abilities.SWIM) ? FIN_BREATH_SECONDS : BREATH_SECONDS) * (relaxed ? RELAXED : 1);
        }

        /** Seconds it lasts out of water, or 0 for ever. */
        public int wetSeconds(boolean relaxed) {
            if (breathesAir()) return 0;
            return (has(Abilities.SLIME_SKIN) ? SLIME_WET_SECONDS : WET_SECONDS) * (relaxed ? RELAXED : 1);
        }

        /**
         * What the light where it is does to its sight.
         *
         * @param light    the light at its eyes, 0 to 15
         * @param glowNear whether something that glows is within {@link #GLOW_RANGE}
         * @param sun      whether the open, clear daytime sky is over it
         */
        public Sense sense(int light, boolean glowNear, boolean sun) {
            if (light < DARK_BELOW && !glowNear && !seesInDark()) return Sense.DARK;
            return sun && !bearsGlare() ? Sense.GLARE : Sense.CLEAR;
        }
    }

    /** Minecraft's own breath, in ticks of air. */
    private static final int AIR = 300;

    /** Of so many ticks under water, one uses up breath: this makes Minecraft's own bubbles last {@code seconds}. */
    public static int breathEvery(int seconds) { return Math.max(1, seconds * 20 / AIR); }

    /** Where a body with no lungs is. */
    public enum Footing {
        /** Out of water. */
        DRY,
        /** In the rain, which keeps it as it is. */
        RAIN,
        /** In water, if only its feet. */
        WATER
    }

    /**
     * How dried out a body is after another second, 0 (wet through) to 1 (dry, and it hurts).
     *
     * @param seconds how long it lasts out of water ({@link Body#wetSeconds}), 0 for ever
     */
    public static double dry(double before, int seconds, Footing footing) {
        double after = seconds <= 0 ? 0 : switch (footing) {
            case DRY -> before + 1.0 / seconds;
            case RAIN -> before;
            case WATER -> before - 1.0 / WET_REFILL_SECONDS;
        };
        return after < 1e-6 ? 0 : after > 1 - 1e-6 ? 1 : after;
    }
}
