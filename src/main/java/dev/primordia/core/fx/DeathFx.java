package dev.primordia.core.fx;

import java.util.HashMap;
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
    private static final Map<String, DoubleFunction<List<Cue>>> OWN = new HashMap<>(Map.of("mire", r -> List.of(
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
                    new Cue(12, 0, ApexFx.LEAF_BURST, Dye.STRAW, 0, -r * 0.6, 0.2, 0, 1.2f),
                    new Cue(23, 0, ApexFx.LEAF_BURST, Dye.STRAW, 0, r * 0.6, 0.2, 0, 1.2f),
                    new Cue(35, 0, ApexFx.SLASH, Dye.GOLD, 0, 0, 0, 0, 0, (float) r + 1.6f, 60, -60, 80, 0.4f, 1),
                    new Cue(37, 0, ApexFx.SPLASH, Dye.EARTH, r + 1, 0, 0, 0, (float) r * 0.5f, (float) r * 1.2f),
                    new Cue(37, 0, ApexFx.LEAF_BURST, Dye.STRAW, r + 1, 0, 0.3, 0, 2),
                    new Cue(66, 0, ApexFx.SPLASH, Dye.EARTH, 0, r * 0.9, 0, 0, (float) r * 0.9f, (float) r * 2),
                    new Cue(66, 0, ApexFx.LEAF_BURST, Dye.STRAW, 0, r * 0.9, 0.3, 0, 2.8f),
                    new Cue(82, 110, ApexFx.LEAF_RING, Dye.STRAW, 0, r * 0.6, 0, 0, (float) r + 0.6f, 0.4f))));

    static {
        OWN.put("ribwalker", r -> List.of(
                new Cue(14, 0, ApexFx.SLASH, Dye.SOUL, 0, 0, 0, 0, 0, (float) r + 3, 110, -110, 10, 1.1f, 1.8f),
                new Cue(28, 58, ApexFx.SWIRL, Dye.SOUL, 0, 0, 0, 0, (float) r * 1.5f, 2.6f),
                new Cue(30, 60, ApexFx.FLAMES, Dye.SOUL, 0, 0, 0, 0, (float) r * 1.6f, 0, 0, 0.6f),
                new Cue(38, 66, ApexFx.STREAM, Dye.SOUL, 0, 0, 1.4, 0, 0, 5, 0),
                new Cue(50, 0, ApexFx.HAND, Dye.SOUL, 0, r * 2, 0, 0, 0.9f),
                new Cue(54, 0, ApexFx.HAND, Dye.SOUL, 0, -r * 2, 0, 0, 0.9f),
                new Cue(64, 0, ApexFx.SPLASH, Dye.ASH, 0, r * 0.6, 0, 0, (float) r, (float) r * 2.2f),
                new Cue(65, 0, ApexFx.CLOUD, Dye.ASH, 0, r * 0.6, 0, 0, (float) r, 26)));
        OWN.put("wreck", r -> List.of(
                new Cue(12, 0, ApexFx.BURST, Dye.SAND, 0, r, 0, 0, 1),
                new Cue(20, 0, ApexFx.BURST, Dye.SAND, 0, -r, 0, 0, 1),
                // What it kept in there comes out by itself.
                new Cue(24, 48, ApexFx.BARREL, Dye.SAND, r + 0.3, -r * 0.6, 0, 0, 0, 0.1f),
                new Cue(48, 0, ApexFx.STAVES, Dye.SAND, r + 0.3, -r * 0.6, 0, 0, 0),
                new Cue(56, 0, ApexFx.SPLASH, Dye.SAND, 0, 0, 0, 0, (float) r * 1.2f, (float) r * 2.6f),
                new Cue(56, 0, ApexFx.WAVE, Dye.SAND, 0, 0, 0, 0, (float) r, (float) r + 3, 9, 0, 0, 0.7f),
                new Cue(80, 0, ApexFx.BURST, Dye.SAND, 0, r, 0, 0, 1.3f),
                new Cue(82, 0, ApexFx.SPLASH, Dye.WATER, 0, 0, 0, 0, (float) r, (float) r * 1.8f)));
        OWN.put("scree", r -> List.of(
                new Cue(14, 0, ApexFx.SLATE, Dye.DUST, 0, r * 0.5, 1.8, 0, 0.4f, -1.8f, (float) r * 0.7f, 9, 84),
                new Cue(24, 0, ApexFx.SLATE, Dye.DUST, 0, -r * 0.5, 1.9, 0, 0.2f, -1.9f, (float) -r * 0.8f, 9, 74),
                new Cue(33, 0, ApexFx.SLATE, Dye.DUST, r * 0.4, 0, 1.8, 0, (float) r, -1.8f, (float) r * 0.5f, 9, 65),
                new Cue(40, 0, ApexFx.SLATE, Dye.DUST, -r * 0.4, 0, 1.7, 0, (float) -r, -1.7f, (float) r * 0.4f, 8, 58),
                new Cue(46, 0, ApexFx.SLATE, Dye.DUST, 0, 0, 1.7, 0, (float) r, -1.7f, (float) -r * 0.7f, 8, 52),
                new Cue(66, 0, ApexFx.SPLASH, Dye.DUST, 0, r * 0.4, 0, 0, (float) r, (float) r * 2.2f),
                new Cue(67, 0, ApexFx.ROCKS, Dye.DUST, 0, 0, 0, 0, (float) r, (float) r + 3.5f, 14),
                new Cue(70, 0, ApexFx.CLOUD, Dye.DUST, 0, 0, 0, 0, (float) r * 0.9f, 24),
                new Cue(92, 0, ApexFx.SPARKS, Dye.GOLD, 0, r * 0.4, 1, 0, 0.6f)));
        OWN.put("sun", r -> List.of(
                new Cue(6, 20, ApexFx.SUN, Dye.GOLD, r * 0.6, 0, 1.9, 0, 1.3f),
                new Cue(20, 0, ApexFx.SUNBURST, Dye.GOLD, r * 0.6, 0, 2.2, 0, 6),
                new Cue(21, 0, ApexFx.FIRE_RING, Dye.FIRE, 0, 0, 0, 0, (float) r * 1.6f, 0.5f, 1.4f),
                new Cue(29, 0, ApexFx.SUNBURST, Dye.GOLD, r * 0.6, 0, 2.2, 0, 3),
                new Cue(40, 78, ApexFx.FLAMES, Dye.FIRE, 0, 0, 0, 0, (float) r * 2, 0, 0, 0.45f),
                new Cue(50, 0, ApexFx.BURST, Dye.EARTH, 0, r, 0, 0, 0.8f),
                new Cue(58, 0, ApexFx.BURST, Dye.EARTH, 0, -r, 0, 0, 0.8f),
                new Cue(72, 0, ApexFx.CLOUD, Dye.EARTH, 0, 0, 0, 0, (float) r * 0.9f, 26),
                new Cue(74, 104, ApexFx.SUN, Dye.GOLD, r * 0.7, 0, 1.0, 0, 0.9f),
                new Cue(104, 0, ApexFx.FLASH, Dye.GOLD, r, 0, 0, 0, 1.4f),
                new Cue(84, 112, ApexFx.MOTES, Dye.GOLD, r * 0.8, 0, 0, 0, (float) r * 1.2f, 3)));
        OWN.put("warden", r -> List.of(
                new Cue(12, 0, ApexFx.BURST, Dye.DUST, 0, -r, 0, 0, 1),
                new Cue(28, 0, ApexFx.BURST, Dye.DUST, 0, r, 0, 0, 1.1f),
                new Cue(14, 24, ApexFx.BEAM, Dye.GOLD, 0, 0, 0, 0, 20, (float) r, 8, 1.6f, 1),
                new Cue(36, 42, ApexFx.BEAM, Dye.GOLD, 0, 0, 0, 0, -25, (float) r, 7, 1.6f, 0.7f),
                new Cue(47, 57, ApexFx.BEAM, Dye.GOLD, 0, 0, 0, 0, 0, (float) r, 6, 1.6f, 0.3f),
                new Cue(74, 0, ApexFx.SPLASH, Dye.DUST, 0, r, 0, 0, (float) r * 1.1f, (float) r * 2.6f),
                new Cue(74, 0, ApexFx.WAVE, Dye.DUST, 0, r * 0.8, 0, 0, (float) r, (float) r + 3, 9, 0, 0, 0.8f),
                new Cue(88, 0, ApexFx.FLASH, Dye.GOLD, r * 0.8, r, 0, 0, 0.9f)));
        OWN.put("undertow", r -> List.of(
                new Cue(12, 0, ApexFx.SPLASH, Dye.WATER, -r * 1.6, 0, 0, 0, 0.7f, 2),
                new Cue(20, 0, ApexFx.SPLASH, Dye.WATER, -r * 1.6, 0, 0, 0, 0.7f, 2),
                new Cue(28, 60, ApexFx.VORTEX, Dye.WATER, 0, 0, 0, 0, (float) r * 2.6f),
                new Cue(33, 0, ApexFx.SPLASH, Dye.WATER, 0, r * 0.4, 0, 0, (float) r, (float) r * 2.6f),
                new Cue(39, 0, ApexFx.SPLASH, Dye.WATER, 0, -r * 0.4, 0, 0, (float) r, (float) r * 2.4f),
                new Cue(46, 0, ApexFx.WAVE, Dye.WATER, 0, 0, 0, 0, (float) r, (float) r + 4, 11, 0, 0, 1.2f),
                new Cue(46, 0, ApexFx.SPLASH, Dye.WATER, 0, 0, 0, 0, (float) r * 1.3f, (float) r * 3)));
        OWN.put("elder", r -> List.of(
                new Cue(14, 0, ApexFx.SPLASH, Dye.WATER, -r * 1.4, 0, 0, 0, 0.7f, 2),
                new Cue(24, 0, ApexFx.SPLASH, Dye.WATER, -r * 1.4, 0, 0, 0, 0.7f, 2),
                new Cue(44, 80, ApexFx.STREAM, Dye.WATER, r * 1.4, 0, 1, 0, 0, 5, 0), // its last breath, up to the light
                new Cue(84, 0, ApexFx.SPLASH, Dye.EARTH, 0, r * 0.5, 0, 0, (float) r, (float) r * 2.2f),
                new Cue(84, 0, ApexFx.SPLASH, Dye.WATER, 0, 0, 0, 0, (float) r * 1.2f, (float) r * 2.6f)));
        OWN.put("cinder", r -> List.of(
                new Cue(16, 0, ApexFx.BURST, Dye.ASH, 0, 0, 2, 0, 1.1f),
                new Cue(30, 0, ApexFx.BURST, Dye.ASH, 0, 0, 2, 0, 1.3f),
                new Cue(30, 0, ApexFx.SPARKS, Dye.FIRE, 0, 0, 2, 0, 0.7f),
                new Cue(50, 0, ApexFx.BURST, Dye.MAGMA, 0, 0, 2.2, 0, 2.4f),
                new Cue(50, 0, ApexFx.FIRE_RING, Dye.FIRE, 0, 0, 0, 0, (float) r * 1.7f, 0.5f, 2.2f),
                new Cue(51, 0, ApexFx.SPARKS, Dye.FIRE, 0, 0, 2.2, 0, 2),
                new Cue(56, 0, ApexFx.PATCH, Dye.FIRE, r * 1.8, r, 0, 0, 0.8f, 50),
                new Cue(58, 0, ApexFx.PATCH, Dye.FIRE, -r, -r * 1.7, 0, 0, 0.7f, 44),
                new Cue(62, 0, ApexFx.SPLASH, Dye.ASH, 0, 0, 0, 0, (float) r, (float) r * 2.2f),
                new Cue(70, 0, ApexFx.BURST, Dye.ASH, 0, 0, 1.6, 0.01, 1.3f),
                new Cue(82, 0, ApexFx.BURST, Dye.ASH, 0, 0, 1.6, 0.01, 0.9f),
                new Cue(94, 0, ApexFx.BURST, Dye.ASH, 0, 0, 1.6, 0.01, 0.5f)));
        OWN.put("rime", r -> List.of(
                new Cue(22, 36, ApexFx.BREATH, Dye.SNOW, 0, 0, 0, 0, 0, (float) r, (float) r + 4, 40, 2.6f, 0.4f),
                new Cue(40, 0, ApexFx.HERD, Dye.ICE, 0, r * 2.4, 0, 0, 0, -9, 9, 0.5f, 0.9f),
                new Cue(47, 0, ApexFx.HERD, Dye.ICE, 0, -r * 2.5, 0, 0, 0, -9, 9, 0.5f, 0.8f),
                new Cue(54, 0, ApexFx.BURST, Dye.SNOW, r, 0, 0, 0, 1.6f),
                new Cue(80, 0, ApexFx.SPLASH, Dye.SNOW, 0, r * 0.7, 0, 0, (float) r * 1.3f, (float) r * 2.6f),
                new Cue(80, 0, ApexFx.WAVE, Dye.SNOW, 0, r * 0.6, 0, 0, (float) r, (float) r + 3.5f, 11, 0, 0, 1)));
        OWN.put("bellow", r -> List.of(
                new Cue(12, 0, ApexFx.BURST, Dye.DUST, r, 0, 0, 0, 0.9f),
                new Cue(38, 0, ApexFx.WAVE, Dye.DUST, 0, 0, 0, 0, (float) r, (float) r + 5, 12, 0, 0, 0.9f),
                // The hall answers: dust and grit come down from its roof.
                new Cue(42, 0, ApexFx.BURST, Dye.DUST, r * 1.6, r * 1.4, 3, -0.08, 1.1f),
                new Cue(45, 0, ApexFx.BURST, Dye.DUST, -r * 1.2, -r * 1.7, 3.4, -0.08, 1.3f),
                new Cue(49, 0, ApexFx.BURST, Dye.DUST, r * 2, -r, 3.2, -0.08, 0.9f),
                new Cue(52, 0, ApexFx.BURST, Dye.DUST, r * 1.2, 0, 0, 0, 1.1f),
                new Cue(78, 0, ApexFx.SPLASH, Dye.DUST, 0, r * 0.7, 0, 0, (float) r * 1.2f, (float) r * 2.5f),
                new Cue(86, 0, ApexFx.CLOUD, Dye.DUST, r * 1.7, r * 0.7, 0, 0, 0.8f, 24)));
        OWN.put("gloam", r -> List.of(
                new Cue(6, 14, ApexFx.LURE, Dye.GREEN, r + 0.3, 0, 2, 0, 1.2f),
                new Cue(20, 30, ApexFx.LURE, Dye.GREEN, r + 0.3, 0, 2, 0, 1),
                new Cue(36, 54, ApexFx.LURE, Dye.GREEN, r + 0.6, r * 0.5, 1.1, -0.02, 0.8f),
                new Cue(58, 0, ApexFx.SPLASH, Dye.EARTH, 0, r * 0.7, 0, 0, (float) r, (float) r * 2),
                new Cue(59, 0, ApexFx.SPORES, Dye.GREEN, r * 0.5, r * 0.5, 0, 0, (float) r * 1.6f),
                new Cue(64, 97, ApexFx.MOTES, Dye.GREEN, 0, r * 0.4, 0, 0, (float) r * 1.8f, 2.6f),
                new Cue(76, 82, ApexFx.LURE, Dye.GREEN, r, r * 0.6, 0.5, 0, 0.5f)));
        OWN.put("highwing", r -> List.of(
                new Cue(18, 0, ApexFx.WAVE, Dye.DUST, 0, 0, 0, 0, (float) r, (float) r + 3, 8, 0, 0, 0.5f),
                new Cue(18, 0, ApexFx.LEAF_BURST, Dye.FEATHER, 0, 0, 0.6, 0, 1),
                new Cue(28, 0, ApexFx.WAVE, Dye.DUST, 0, 0, 0, 0, (float) r, (float) r + 3, 8, 0, 0, 0.5f),
                new Cue(28, 0, ApexFx.LEAF_BURST, Dye.FEATHER, 0, 0, 1.4, 0, 1.2f),
                new Cue(38, 0, ApexFx.LEAF_BURST, Dye.FEATHER, 0, 0, 2.4, 0, 1.8f),
                new Cue(46, 0, ApexFx.SPLASH, Dye.DUST, 0, r * 0.5, 0, 0, (float) r * 1.2f, (float) r * 2.6f),
                new Cue(47, 0, ApexFx.LEAF_BURST, Dye.FEATHER, 0, r * 0.5, 0.4, 0, 2.6f),
                new Cue(52, 89, ApexFx.LEAF_STORM, Dye.FEATHER, 0, 0, 0, 0, 0, (float) r * 1.5f)));
        OWN.put("keeper", r -> List.of(
                new Cue(14, 0, ApexFx.SPARKS, Dye.FIRE, r + 0.7, 0, 0, 0, 1.8f),
                new Cue(14, 0, ApexFx.WAVE, Dye.MAGMA, 0, 0, 0, 0, (float) r, (float) r + 2.5f, 6, 0, 100, 0.8f),
                new Cue(32, 0, ApexFx.SPARKS, Dye.FIRE, r + 0.7, 0, 0, 0, 1.2f),
                new Cue(32, 0, ApexFx.WAVE, Dye.MAGMA, 0, 0, 0, 0, (float) r, (float) r + 1.6f, 6, 0, 90, 0.5f),
                new Cue(50, 0, ApexFx.CLOUD, Dye.SNOW, -r, 0, 1, 0.01, 0.8f, 30),
                new Cue(58, 0, ApexFx.SPARKS, Dye.FIRE, 0, r * 0.6, 1.4, 0, 0.5f),
                new Cue(80, 0, ApexFx.SPLASH, Dye.ASH, r * 0.8, 0, 0, 0, (float) r * 1.1f, (float) r * 2.5f),
                new Cue(80, 0, ApexFx.SPARKS, Dye.FIRE, r * 1.4, 0, 0, 0, 2.4f),
                new Cue(81, 0, ApexFx.CLOUD, Dye.SNOW, r * 0.8, 0, 0, 0, (float) r * 1.1f, 28)));
    }

    /** Those of the apex with this sculpted body, or none. */
    public static List<Cue> of(String body, double half) {
        var own = body == null ? null : OWN.get(body);
        return own == null ? List.of() : own.apply(half);
    }
}
