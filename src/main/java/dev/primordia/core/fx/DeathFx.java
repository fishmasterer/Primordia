package dev.primordia.core.fx;

import java.util.List;
import java.util.Map;
import java.util.function.DoubleFunction;

/** What is seen round an apex as it dies, timed to {@link dev.primordia.core.anim.DeathMotion}. All of it is a picture: none of it touches anybody. */
public final class DeathFx {
    private DeathFx() {}

    /**
     * @param from  the tick of its death this begins
     * @param until the tick it is gone again, for one that lasts
     * @param ahead with side (to its right) and up: where, blocks from the middle of its feet
     * @param rises blocks a tick
     * @param v     as {@link ApexFx} has it, with any yaw from the way it faces
     */
    public record Cue(int from, int until, ApexFx what, Dye dye, double ahead, double side, double up, double rises, float... v) {
        /** The tick it is over. */
        public double ends() { return what.lasts ? until : from + what.ticks(v); }
    }

    /** By body, for one so many blocks from its middle to its side. */
    private static final Map<String, DoubleFunction<List<Cue>>> OWN = Map.of("mire", r -> List.of(
            new Cue(3, 0, ApexFx.BURST, Dye.MUD, r * 0.7, 0, 0, 0, 1.2f),
            // The croak that breaks: twice, and the second hardly comes out of it.
            new Cue(26, 47, ApexFx.FROTH, Dye.MUD, r + 0.4, 0, 0.3, 0, 0.8f),
            new Cue(48, 0, ApexFx.CROAK, Dye.MUD, 0, 0, 0, 0, (float) r, (float) r + 3.2f),
            new Cue(55, 0, ApexFx.CROAK, Dye.MUD, 0, 0, 0, 0, (float) r, (float) r + 1.3f),
            // Over it goes, and the mud with it.
            new Cue(71, 0, ApexFx.SPLASH, Dye.MUD, 0, r * 0.6, 0, 0, (float) r * 1.25f, (float) r * 2.4f),
            // What was left in it comes out, one after the other, and the last of them goes up on its own.
            new Cue(76, 85, ApexFx.BUBBLE, Dye.MUD, r * 1.2, r * 0.4, 0.7, 0.03),
            new Cue(85, 0, ApexFx.POP, Dye.MUD, r * 1.2, r * 0.4, 0.97, 0, 0),
            new Cue(80, 97, ApexFx.BUBBLE, Dye.MUD, r * 1.35, -r * 0.1, 0.7, 0.075),
            new Cue(97, 0, ApexFx.POP, Dye.MUD, r * 1.35, -r * 0.1, 1.98, 0, 0)),
            "ravager", r -> List.of(
                    new Cue(18, 0, ApexFx.BURST, Dye.CLAY, r, r * 0.4, 0, 0, 0.8f),
                    new Cue(26, 0, ApexFx.BURST, Dye.CLAY, r, r * 0.4, 0, 0, 0.9f),
                    new Cue(35, 0, ApexFx.FURROW, Dye.CLAY, 0, 0, 0, 0, 0, (float) r, (float) r * 2.6f, 0.5f),
                    new Cue(41, 0, ApexFx.BURST, Dye.CLAY, r * 2, 0, 0, 0, 1.6f),
                    new Cue(52, 0, ApexFx.SPLASH, Dye.CLAY, r * 0.6, r * 0.7, 0, 0, (float) r * 1.3f, (float) r * 2.8f),
                    new Cue(52, 0, ApexFx.CLOUD, Dye.CLAY, r * 0.4, r * 0.6, 0, 0, (float) r * 1.1f, 26),
                    new Cue(76, 0, ApexFx.BURST, Dye.CLAY, r * 2.2, 0.4, 0, 0, 0.5f)),
            "stalker", r -> List.of(
                    new Cue(4, 0, ApexFx.LEAF_BURST, Dye.LEAF, 0, 0, 0.8, 0, 1.2f),
                    new Cue(18, 0, ApexFx.BURST, Dye.EARTH, -r * 0.5, 0, 0, 0, 1),
                    new Cue(24, 0, ApexFx.LEAF_BURST, Dye.LEAF, 0, 0, 2.6, 0, 1.6f),
                    new Cue(32, 0, ApexFx.SPLASH, Dye.EARTH, 0, r * 0.6, 0, 0, (float) r * 1.1f, (float) r * 2.2f),
                    new Cue(33, 0, ApexFx.LEAF_BURST, Dye.LEAF, 0, r * 0.4, 0.3, 0, 2.2f),
                    new Cue(38, 87, ApexFx.LEAF_STORM, Dye.LEAF, 0, r * 0.4, 0, 0, 0, (float) r * 1.5f),
                    new Cue(56, 87, ApexFx.LEAF_RING, Dye.LEAF, 0, r * 0.4, 0, 0, (float) r * 1.5f, 0.5f)),
            "colossus", r -> List.of(
                    new Cue(20, 0, ApexFx.WAVE, Dye.SNOW, 0, 0, 0, 0, (float) r, (float) r + 4, 10, 0, 0, 1),
                    new Cue(20, 0, ApexFx.BURST, Dye.SNOW, r * 1.2, 0, 0, 0, 1.8f),
                    new Cue(38, 0, ApexFx.WAVE, Dye.SNOW, 0, 0, 0, 0, (float) r, (float) r + 2, 8, 0, 0, 0.55f),
                    new Cue(38, 0, ApexFx.BURST, Dye.SNOW, r * 1.2, 0, 0, 0, 1.2f),
                    new Cue(72, 0, ApexFx.SPLASH, Dye.SNOW, r * 0.8, 0, 0, 0, (float) r * 1.5f, (float) r * 3),
                    new Cue(72, 0, ApexFx.WAVE, Dye.SNOW, r * 0.8, 0, 0, 0, (float) r, (float) r + 3.5f, 11, 0, 0, 1.1f),
                    new Cue(73, 0, ApexFx.CLOUD, Dye.SNOW, r * 0.8, 0, 0, 0, (float) r * 1.2f, 26)),
            "dune", r -> List.of(
                    new Cue(12, 42, ApexFx.VORTEX, Dye.SAND, 0, 0, 0, 0, (float) r * 2.2f),
                    new Cue(18, 0, ApexFx.BURST, Dye.SAND, r, 0, 0, 0, 1.3f),
                    new Cue(28, 0, ApexFx.BURST, Dye.SAND, r, 0, 0, 0, 1.5f),
                    new Cue(38, 0, ApexFx.SPLASH, Dye.SAND, 0, 0, 0, 0, (float) r, (float) r * 2.2f),
                    new Cue(50, 0, ApexFx.SPLASH, Dye.SAND, 0, 0, 0, 0, (float) r * 1.3f, (float) r * 2.8f),
                    new Cue(66, 91, ApexFx.VORTEX, Dye.SAND, 0, 0, 0, 0, (float) r * 1.5f)),
            "hart", r -> List.of(
                    new Cue(18, 0, ApexFx.LEAF_BURST, Dye.RED_LEAF, r * 0.6, 0, 2.6, 0, 1.8f),
                    new Cue(20, 75, ApexFx.MOTES, Dye.GREEN, 0, 0, 0, 0, (float) r * 1.6f, 3),
                    new Cue(30, 100, ApexFx.LEAF_STORM, Dye.RED_LEAF, 0, 0, 0, 0, 0, (float) r * 2),
                    new Cue(48, 0, ApexFx.BURST, Dye.EARTH, r * 0.8, 0, 0, 0, 1),
                    new Cue(60, 0, ApexFx.LEAF_BURST, Dye.RED_LEAF, r * 1.4, 0, 0.6, 0, 1.2f),
                    new Cue(76, 0, ApexFx.SPLASH, Dye.EARTH, 0, r * 0.7, 0, 0, (float) r * 0.9f, (float) r * 1.9f),
                    new Cue(76, 0, ApexFx.LEAF_BURST, Dye.RED_LEAF, 0, r * 0.7, 0.3, 0, 2.2f),
                    new Cue(80, 103, ApexFx.STREAM, Dye.GREEN, 0, r * 0.6, 0.6, 0, 0, 4.5f, 0)),
            "mantis", r -> List.of(
                    new Cue(12, 0, ApexFx.SLASH, Dye.GOLD, 0, 0, 0, 0, 0, (float) r + 2, 100, -80, -8, 1.2f, 1),
                    new Cue(22, 0, ApexFx.SLASH, Dye.GOLD, 0, 0, 0, 0, 0, (float) r + 2, -100, 80, 8, 1.2f, 1),
                    new Cue(13, 0, ApexFx.LEAF_BURST, Dye.STRAW, r, 0, 0.5, 0, 1.4f),
                    new Cue(23, 0, ApexFx.LEAF_BURST, Dye.STRAW, r, 0, 0.5, 0, 1.4f),
                    new Cue(34, 64, ApexFx.LEAF_RING, Dye.STRAW, 0, 0, 0, 0, (float) r + 1, 0.4f),
                    new Cue(66, 0, ApexFx.SPLASH, Dye.EARTH, 0, r * 0.9, 0, 0, (float) r * 0.8f, (float) r * 1.8f),
                    new Cue(66, 0, ApexFx.LEAF_BURST, Dye.STRAW, 0, r * 0.9, 0.3, 0, 2.6f)));

    /** Those of the apex with this sculpted body, or none. */
    public static List<Cue> of(String body, double half) {
        var own = body == null ? null : OWN.get(body);
        return own == null ? List.of() : own.apply(half);
    }
}
