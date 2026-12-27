package dev.primordia.core.fx;

import java.util.Random;

/** Fire, out of the ground and out of the air, in the colour of a hearth or of a soul. Ages are in ticks. */
final class FireFx {
    private FireFx() {}

    static final int HAND_TICKS = 26, RING_TICKS = 30, LINE_STAYS = 26, SPARK_TICKS = 18;

    /** One tongue of it, its foot on the ground; {@code own} from 0 to 1 sets it apart from the rest. */
    private static void flame(FxPen pen, double x, double y, double z, double high, double own, double age, double strong) {
        if (high < 0.05) return;
        double h = high * (0.85 + 0.15 * Math.sin(age * 0.5 + own * 20));
        pen.standing(FxSheet.FLAME, Math.floorMod((int) Math.floor(age * 0.55 + own * 8), 8), x, y, z, h * 0.64, h, 1, FxPen.alpha(strong));
    }

    private static void glow(FxPen pen, double x, double y, double z, double r, double strong) {
        pen.lying(FxSheet.GLOW, 0, x, y + EarthFx.LOW, z, 2 * r, 2 * r, 0, FxPen.alpha(strong));
    }

    /** The colour of the ground such a fire throws up. */
    private static Dye bits(FxPen pen) { return pen.dye == Dye.SOUL ? Dye.ASH : Dye.MAGMA; }

    /** They burn along a ring, or {@code angle} degrees of one, {@code high} blocks. */
    static void flames(FxPen pen, double x, double y, double z, double r, double yaw, double angle, double high, double age) {
        boolean all = angle <= 0 || angle >= 360;
        double wide = all ? 2 * Math.PI : Math.toRadians(angle), from = EarthFx.turn(yaw) - wide / 2, in = EarthFx.ease(age / 5);
        int n = (int) Math.max(5, r * wide * 2.4);
        for (int i = 0; i < n; i++) {
            double own = i * 0.618 % 1, a = from + wide * (i + (all ? 0 : 0.5)) / n;
            flame(pen, x + Math.sin(a) * r, y, z + Math.cos(a) * r, high * (0.6 + 0.6 * own) * in, own, age, 1);
            if (i % 3 == 0) glow(pen, x + Math.sin(a) * r, y, z + Math.cos(a) * r, 0.5 + high * 0.4, 0.5 * in);
        }
    }

    /** They run round a body, up and round again, with ash and rags between them. */
    static void swirl(FxPen pen, double x, double y, double z, double r, double high, double age) {
        double in = Math.min(1, age / 6);
        for (int k = 0; k < 3; k++) for (int i = 0; i < 9; i++) {
            double u = i / 9.0, a = k * 2 * Math.PI / 3 + age * 0.22 - u * 1.9, h = high * (0.12 + 0.7 * ((k * 0.33 + age * 0.012 + u * 0.18) % 1)), far = r * (1 + 0.08 * Math.sin(age * 0.3 + k));
            double s = (0.95 - 0.75 * u) * in;
            pen.facing(FxSheet.FLAME, Math.floorMod((int) (age * 0.55 + i), 8), x + Math.sin(a) * far, y + h, z + Math.cos(a) * far, s * 0.62, s, -0.9, FxPen.alpha(1 - 0.6 * u));
        }
        Dye was = pen.dye;
        pen.dye = Dye.ASH;
        for (int i = 0; i < 16; i++) {
            double own = i * 0.618 % 1, u = (age * 0.03 + own) % 1, a = i * 2.39996 + age * 0.17;
            pen.facing(FxSheet.MIST, 1 + u * 6, x + Math.sin(a) * r * 0.95, y + high * (0.1 + 0.8 * u), z + Math.cos(a) * r * 0.95, 1.5, 1.2, a, FxPen.alpha(0.8 * in));
        }
        pen.dye = was;
    }

    /** A hand comes up out of the ground and shuts on whoever stands there. */
    static void hand(FxPen pen, double x, double y, double z, double r, double age, int seed) {
        double up = Math.min(EarthFx.ease(age / 3), (HAND_TICKS - age) / 8), h = r * 2.9, fade = Math.min(1, (HAND_TICKS - age) / 6);
        glow(pen, x, y, z, r * 1.7, fade);
        for (int i = 0; i < 9; i++) flame(pen, x + Math.sin(i * 0.698) * r, y, z + Math.cos(i * 0.698) * r, 1.1 * up, i * 0.618 % 1, age, fade);
        pen.standing(FxSheet.HAND, age < 4 ? 0 : age < 6.5 ? 1 : 2, x, y - 0.05, z, h * 40 / 56, h, up, FxPen.alpha(fade));
        bitsFly(pen, x, y, z, r * 0.8, age, seed);
    }

    private static void bitsFly(FxPen pen, double x, double y, double z, double size, double age, int seed) {
        Dye was = pen.dye;
        pen.dye = bits(pen);
        if (age < EarthFx.BURST_TICKS) EarthFx.burst(pen, x, y, z, size, age, seed);
        pen.dye = was;
    }

    /** A burning rock on its way down to here, which it reaches after so many ticks: where it will strike, and then the rock itself. */
    static void ember(FxPen pen, double x, double y, double z, double r, double ticks, double age, int seed) {
        double u = Math.min(1, age / ticks), left = ticks - age, lean = seed * 2.4;
        Dye was = pen.dye;
        pen.dye = Dye.MAGMA;
        EarthFx.target(pen, x, y, z, r, u, age);
        pen.dye = was;
        glow(pen, x, y, z, r * (0.4 + 0.8 * u), 0.25 + 0.55 * u * u);
        for (int i = 9; i >= 0; i--) { // its tail, and then itself
            double back = left + i * 0.55, h = back * 1.05, off = back * 0.16, px = x + Math.sin(lean) * off, pz = z + Math.cos(lean) * off, s = (1.15 - 0.085 * i) * (r / 1.3);
            if (h > 15) continue;
            if (i > 0) pen.facing(FxSheet.FLAME, Math.floorMod((int) (age * 0.6 + i * 3), 8), px, y + h + 0.5, pz, s * 0.95, s * 1.3, 0.12 * Math.sin(i + age), FxPen.alpha(1 - 0.09 * i));
            else pen.facing(FxSheet.EMBER, (age * 0.35) % 4, px, y + h + 0.35, pz, s, s, 0, FxPen.alpha(1));
        }
    }

    /** A round of ground that burns for so long. */
    static void patch(FxPen pen, double x, double y, double z, double r, double ticks, double age, int seed) {
        Random n = new Random(seed * 11L + 2);
        double on = Math.min(EarthFx.ease(age / 5), Math.min(1, (ticks - age) / 20));
        if (on <= 0) return;
        glow(pen, x, y, z, r * 1.5, 0.8 * on);
        Dye was = pen.dye;
        pen.dye = bits(pen);
        pen.lying(FxSheet.SPLAT, seed & 3, x, y + EarthFx.LOW + 2 * EarthFx.LAYER, z, r * 2.3, r * 2.3, seed, FxPen.alpha(on));
        pen.dye = was;
        for (int i = 0; i < 4 + 3 * r; i++) {
            double a = i * 2.39996 + seed, far = r * Math.sqrt(n.nextDouble()) * 0.9, own = n.nextDouble();
            flame(pen, x + Math.sin(a) * far, y, z + Math.cos(a) * far, (0.5 + 0.7 * own) * on, own, age, 1);
        }
        double u = (age * 0.05 + seed * 0.3) % 1;
        pen.facing(FxSheet.GLOW, 1, x + 0.4 * Math.sin(seed + u * 4), y + 0.4 + 1.6 * u, z + 0.4 * Math.cos(seed + u * 5), 0.22, 0.22, 0, FxPen.alpha(on * (1 - u)));
    }

    /** A whole ring of ground goes up in fire, {@code wide} blocks either side of {@code r}. */
    static void ring(FxPen pen, double x, double y, double z, double r, double wide, double high, double age, int seed) {
        double up = Math.min(EarthFx.ease(age / 3), Math.min(1, (RING_TICKS - age) / 14)), fade = Math.min(1, (RING_TICKS - age) / 8);
        Random n = new Random(seed * 31L + 5);
        int many = (int) (r * 2 * Math.PI * 1.9);
        for (int i = 0; i < many; i++) {
            double own = n.nextDouble(), a = i * 2 * Math.PI / many + 0.2 * own, far = r + wide * (2 * n.nextDouble() - 1) * 0.8, late = Math.min(1, Math.max(0, (age - own * 1.5) / 2));
            flame(pen, x + Math.sin(a) * far, y, z + Math.cos(a) * far, high * (0.55 + 0.65 * own) * up * late, own, age, fade);
            if (i % 4 == 0) glow(pen, x + Math.sin(a) * r, y, z + Math.cos(a) * r, wide * 1.5, 0.6 * fade);
        }
        Dye was = pen.dye;
        pen.dye = bits(pen);
        double g = y + EarthFx.LOW + 2 * EarthFx.LAYER;
        pen.band(FxSheet.RIPPLE, 0, x, z, r - wide * 1.1, g, r + wide * 0.8, g, EarthFx.times(r), 0, FxPen.alpha(fade));
        if (age < 9) for (int s = -1; s <= 1; s += 2) {
            double u = age / 9, low = r + s * wide * 0.4;
            pen.band(FxSheet.CROWN, u * 9, x, z, low, y, low + s * (0.3 + 0.9 * u), y + high * 1.15, Math.max(1, (int) Math.round(r * 0.95)), s, FxPen.alpha(1));
        }
        for (int i = 0; i < r * 9; i++) { // drops of it, up and back
            double a = n.nextDouble() * 6.283, v = 0.2 + 0.2 * n.nextDouble(), out = 0.06 * (2 * n.nextDouble() - 1), h = v * age - 0.028 * age * age, s = 0.16 + 0.16 * n.nextDouble();
            if (h > 0) pen.facing(FxSheet.BLOB, (i + age * 0.4) % 4, x + Math.sin(a) * (r + out * age), y + h, z + Math.cos(a) * (r + out * age), s, s * 1.3, 0, FxPen.alpha(1));
        }
        pen.dye = Dye.ASH;
        for (int i = 0; i < r * 3; i++) {
            double a = i * 2 * Math.PI / (r * 3) + 0.4, u = (age - 5 - 4 * n.nextDouble()) / 20;
            if (u > 0 && u < 1) pen.facing(FxSheet.MIST, u * 8, x + Math.sin(a) * r, y + high * 0.8 + 1.2 * u, z + Math.cos(a) * r, 1.7, 1.7, a, FxPen.alpha(0.75));
        }
        pen.dye = was;
    }

    /** Fire runs along a line at {@code speed} blocks a tick, highest at its front, out of the crack it leaves. */
    static void line(FxPen pen, double x, double y, double z, double yaw, double near, double far, double speed, double age, int seed) {
        double a = EarthFx.turn(yaw), sx = Math.sin(a), sz = Math.cos(a), gone = Math.min(far, near + age * speed), over = Math.max(0, age - (far - near) / speed), fade = Math.min(1, (LINE_STAYS - over) / 12);
        Dye was = pen.dye;
        EarthFx.crack(pen, x, y, z, yaw, near, gone, 1.3, 1, fade);
        Random n = new Random(seed * 37L + 1);
        for (double s = near + 0.1; s < far; s += 0.3) {
            double t = age - (s - near) / speed, own = n.nextDouble(), off = (n.nextDouble() - 0.5) * 0.7;
            if (t < 0) continue;
            double high = t < 4 ? 2.3 * Math.sin(Math.min(1, t / 2.5) * Math.PI / 2) : 2.3 * Math.max(0.3, 1 - (t - 4) / 9);
            flame(pen, x + sx * s + sz * off, y, z + sz * s - sx * off, high * (0.7 + 0.5 * own) * fade, own, age, 1);
            if ((int) (s / 0.3) % 3 == 0) glow(pen, x + sx * s, y, z + sz * s, 0.9, 0.55 * fade);
        }
        pen.dye = bits(pen);
        for (double s = near + 0.3; s < far; s += 0.45) {
            double t = age - (s - near) / speed, side = n.nextInt(2) * 2 - 1, v = 0.18 + 0.16 * n.nextDouble(), out = 0.05 + 0.05 * n.nextDouble(), h = v * t - 0.028 * t * t;
            if (t > 0 && h > 0) pen.facing(FxSheet.BLOB, (t * 0.4 + s) % 4, x + sx * s + sz * side * out * t, y + h, z + sz * s - sx * side * out * t, 0.22, 0.28, 0, FxPen.alpha(1));
        }
        pen.dye = was;
    }

    /** What a hammer strikes off an anvil: a white flash, and hot bits that fly far and bounce. */
    static void sparks(FxPen pen, double x, double y, double z, double size, double age, int seed) {
        Random n = new Random(seed * 43L + 7);
        if (age < 3) pen.facing(FxSheet.GLOW, 1, x, y + 0.3, z, size * (2.4 - 0.5 * age), size * (2.4 - 0.5 * age), 0.4, FxPen.alpha(1 - age / 3));
        if (age < 8) pen.facing(FxSheet.GLOW, 0, x, y + 0.3, z, size * 2.6, size * 2.6, 0, FxPen.alpha(0.8 * (1 - age / 8)));
        for (int i = 0; i < 12 + 18 * size; i++) {
            double a = n.nextDouble() * 6.283, out = (0.08 + 0.22 * n.nextDouble()) * size, up = 0.10 + 0.30 * n.nextDouble(), live = SPARK_TICKS * (0.5 + 0.5 * n.nextDouble());
            if (age > live) continue;
            double flat = age * out * (1 - age / 60), h = Math.abs(up * age - 0.03 * age * age) * (age > up / 0.03 ? 0.4 : 1), s = 0.05 + 0.09 * n.nextDouble(), v = Math.abs(up - 0.06 * age);
            pen.facing(FxSheet.GLOW, 1, x + Math.sin(a) * flat, y + 0.15 + h, z + Math.cos(a) * flat, s * 2, s * (2 + 9 * v), 0, FxPen.alpha(Math.min(1, (live - age) / 4)));
        }
    }
}
