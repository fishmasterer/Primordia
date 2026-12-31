package dev.primordia.core.fx;

import java.util.HashSet;
import java.util.Set;

/** The apexes' drawn effects: every age of every effect can be drawn, out of blocks the game has. Run by CoreTests. */
public final class FxTests {
    private FxTests() {}

    private static final class Look extends FxPen {
        final Set<String> used = new HashSet<>();
        final float[][] box = new float[6][];
        boolean sound = true, outward = true;
        int most, now;

        @Override
        protected void side(String block, float[] p, float u0, float v0, float u1, float v1, int argb, boolean bright) {
            used.add(block);
            for (float f : p) sound &= Float.isFinite(f) && Math.abs(f) < 40;
            for (float f : new float[]{u0, v0, u1, v1}) sound &= f >= 0 && f <= 1;
            sound &= argb >>> 24 == 255;
            box[now++ % 6] = p;
            most = Math.max(most, now);
            if (now % 6 == 0) for (int s = 0; s < 6; s += 2) outward &= out(box[s], box[s + 1]) && out(box[s + 1], box[s]);
        }

        /** Whether this side faces away from the one opposite, or it would not be drawn. */
        private static boolean out(float[] p, float[] other) {
            float[] a = new float[3], b = new float[3], to = new float[3];
            for (int i = 0; i < 3; i++) {
                a[i] = p[3 + i] - p[i];
                b[i] = p[6 + i] - p[3 + i];
                for (int k = 0; k < 4; k++) to[i] += p[3 * k + i] - other[3 * k + i];
            }
            return (a[1] * b[2] - a[2] * b[1]) * to[0] + (a[2] * b[0] - a[0] * b[2]) * to[1] + (a[0] * b[1] - a[1] * b[0]) * to[2] > 0;
        }
    }

    /** Numbers each is told, as its moves tell it. */
    private static float[] v(ApexFx e) {
        float[] v = switch (e) {
            case REACH -> new float[]{5, 30, 120, 1};
            case TARGET, MOUND, VORTEX, FROTH, CROAK_EDGE, BURST, LEAF_BURST, EMBER, HAND, SPARKS, FLASH, SPORES, LURE -> new float[]{3, 24};
            case FLAMES -> new float[]{5, 30, 120, 0.6f};
            case SWIRL, SPOT -> new float[]{1.3f, 3};
            case PATCH -> new float[]{0.9f, 60};
            case FIRE_RING -> new float[]{11, 0.9f, 2.4f};
            case FIRE_LINE -> new float[]{30, 1, 9, 0.55f};
            case BEAM -> new float[]{30, 1, 11, 1.4f, 1};
            case CAP_FLIES -> new float[]{4, -2, 5, 14};
            case CAP -> new float[]{0.5f, 1};
            case LANE, GUST -> new float[]{30, 1, 10, 1.2f};
            case DRAWS -> new float[]{30, 6, 110};
            case PLUME -> new float[]{6, 0, 8, 10, 13};
            case SNOWBANK -> new float[]{30, 2.2f, 2.2f, 1.7f};
            case BREATH -> new float[]{30, 1, 8, 60, 2, 1};
            case HERD -> new float[]{30, 0, 18, 0.8f, 1};
            case SPLASH, LEAF_STORM, LEAF_CUTS, CROAK -> new float[]{1.5f, 6};
            case WAVE -> new float[]{1, 9, 18, 30, 90, 1.2f};
            case CLOUD -> new float[]{3, 60};
            case LEAF_RING, MOTES -> new float[]{3, 2};
            case CRACK -> new float[]{30, 1, 9, 1.2f};
            case FURROW -> new float[]{30, 1, 9, 0.7f};
            case SLASH, CLAWS -> new float[]{30, 3, -80, 80, 20, 1.2f, 0.9f};
            case DASH, STREAM, TONGUE -> new float[]{4, 1, 5, 1};
            case ROW_CRACKS, ROOT_ROW -> new float[]{30, 8, 2, 3};
            case SNARE -> new float[]{40, 0.6f};
            case BLIZZARD, POP -> new float[]{1};
            case TONGUE_LINE -> new float[]{30, 1.6f, 8.1f, 24};
            case MIRE_SHADOW -> new float[]{2.7f, 30, 24};
            case SUN -> new float[]{2};
            case SUNBURST -> new float[]{9};
            case SHELL -> new float[]{30, 2.2f};
            case ANCHOR -> new float[]{30, 6, -95, 95, 11, 1.1f};
            case BARREL -> new float[]{30, 0.36f};
            case STAVES -> new float[]{30};
            case MOORED -> new float[]{30, 1};
            case BALL -> new float[]{30, 2.3f, 0.95f};
            case SLATE -> new float[]{6, -0.9f, 7, 11, 40};
            case ROCKS -> new float[]{1, 14, 18};
            case EYES, WATCHED, BUBBLE -> new float[0];
        };
        return java.util.Arrays.copyOf(v, ApexFx.MOST);
    }

    public static void run(java.util.function.BiConsumer<String, Boolean> check) {
        Set<String> used = new HashSet<>();
        double[] wall = new double[48];
        java.util.Arrays.fill(wall, 5);
        for (ApexFx e : ApexFx.values()) {
            Look look = new Look();
            float[] v = v(e);
            double lasts = e.lasts ? 80 : e.ticks(v);
            for (double t = 0; t < lasts; t += 0.25) {
                look.now = 0;
                e.draw(look, Dye.values()[(int) (t * 4) % Dye.values().length], 0, 0, 0, v, t, 5, e.stopped() && t % 1 == 0 ? wall : null);
            }
            used.addAll(look.used);
            check.accept(e + " can be drawn at any age", look.sound && look.most > 0 && lasts > 0);
            check.accept(e + " is seen from outside", look.outward);
            check.accept(e + " is no great load: " + look.most, look.most < 4500);
        }
        for (Dye d : Dye.values()) for (int i = 0; i < 8; i++) {
            used.add(d.block(i));
            used.add(d.tone(i));
        }
        // The stage's end: every flag and pennant is a cloth the game has.
        var spot = new dev.primordia.core.moment.CityBeats.Spot(3, 0, 4, 0, 1, 0);
        for (var how : dev.primordia.core.civ.Ending.values()) {
            Look look = new Look();
            for (double t = 0; t < dev.primordia.core.moment.EndingBeats.LENGTH; t += 0.5) EndingFx.draw(look, 0, 0, 0, how, "red", 17, java.util.List.of(new EndingFx.Flag(9, 0, 9, 2)), java.util.List.of(spot), java.util.List.of("blue"), java.util.List.of(3), t);
            used.addAll(look.used);
            check.accept("the flags of " + how + " are drawn", look.sound && look.used.contains(how == dev.primordia.core.civ.Ending.UNION ? "block/blue_wool" : "block/red_wool"));
        }
        check.accept("all of them are the game's own blocks: " + used, used.stream().allMatch(b -> b.startsWith("block/")));
        String[] bodies = {"mire", "ravager", "stalker", "colossus", "dune", "hart", "mantis", "ribwalker", "warden", "undertow", "cinder", "rime", "gloam", "highwing", "keeper", "sun", "wreck", "scree", "elder", "bellow"};
        for (String b : bodies) check.accept("a death of its own is seen: " + b, !DeathFx.of(b, 1.1).isEmpty() && dev.primordia.core.anim.DeathMotion.ticks(b, true) > 60);
        for (String b : bodies) for (var c : DeathFx.of(b, 1.1)) {
            int all = dev.primordia.core.anim.DeathMotion.ticks(b, true);
            check.accept("what is seen of a death begins during it and is told all its numbers", c.from() > 0 && c.from() < all && c.v().length <= ApexFx.MOST && (!c.what().lasts || c.until() > c.from() && c.until() <= all));
        }
        for (String body : new String[]{null, "mire", "ravager", "stalker", "colossus", "dune", "hart", "mantis", "ribwalker", "warden", "undertow", "cinder", "rime", "gloam", "highwing", "keeper", "sun", "wreck", "scree", "elder", "bellow"}) for (boolean apex : new boolean[]{false, true}) {
            int all = dev.primordia.core.anim.DeathMotion.ticks(body, apex);
            var end = dev.primordia.core.anim.DeathMotion.pose(body, apex, all).of();
            var lies = dev.primordia.core.anim.DeathMotion.lying(body, apex).of();
            check.accept("a body lies as its fall ended: " + body, java.util.Arrays.equals(end, lies) && dev.primordia.core.anim.DeathMotion.lands(body, apex) < all && dev.primordia.core.anim.DeathMotion.shut(body, apex, all));
        }
    }
}
