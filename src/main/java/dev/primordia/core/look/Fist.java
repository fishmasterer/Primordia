package dev.primordia.core.look;

import dev.primordia.core.anim.Vec3;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * How a hand closes round a handle (docs/holding.md): where in it the handle goes, across the palm, and how each finger bends at each of its
 * joints until it lies against it. Found from the hand's own model, so an arm drawn anew needs no numbers. A hand without fingers is a fist
 * already, with the handle through it. No game classes.
 *
 * @param along how far past the wrist the handle's middle is, in the model's pixels
 * @param palm  how far out of the palm
 * @param bends what to add to each finger bone's own turn, degrees
 */
public record Fist(double along, double palm, Map<String, Vec3> bends) {
    /** How thick a handle is taken to be, from its middle: a tool's is one or two pixels. */
    private static final double HANDLE = 0.8;

    /** How far one joint can bend, and how far the last one does with nothing under it. */
    private static final int MOST = 100, LOOSE = 60;

    /** As its art says, by a bone {@code hold} where the handle's middle is and a clip {@code hold} that closes the fingers; or else as found. */
    static Fist of(PartArt art) {
        Fist found = of(art.geo());
        GeoModel.Bone hand = art.geo().bone("hand").orElse(null), hold = art.geo().bone("hold").orElse(null);
        PartAnim.Clip shut = art.anim().clip("hold");
        return new Fist(hand == null || hold == null ? found.along : hand.pivot().y() - hold.pivot().y(), hold == null ? found.palm : -hold.pivot().z(),
                shut == null ? found.bends : shut.sampleFraction(1));
    }

    public static Fist of(GeoModel geo) {
        GeoModel.Bone hand = geo.bone("hand").orElse(null);
        if (hand == null) return new Fist(2, 0, Map.of());
        double wrist = hand.pivot().y();
        List<GeoModel.Bone> fingers = new ArrayList<>();
        for (GeoModel.Bone b : geo.bones()) if (b.name().matches("grip_\\d_0") && "hand".equals(b.parent())) fingers.add(b);
        List<GeoModel.Bone> row = fingers.stream().filter(b -> !b.name().startsWith("grip_9")).toList(); // 9 is the thumb
        double knuckles = row.stream().mapToDouble(b -> wrist - b.pivot().y()).average().orElse(0);
        boolean coil = row.size() == 1 && geo.bone("grip_0_3").isPresent() && hand.cubes().isEmpty();
        if (coil) return round(geo, fingers, wrist, wrist - geo.bone("grip_0_1").orElseThrow().pivot().y() + 1, 2.2);
        double low = row.stream().mapToDouble(b -> b.pivot().z()).min().orElse(0), high = row.stream().mapToDouble(b -> b.pivot().z()).max().orElse(0);
        if (row.size() < 2) { // a fist, a hoof or the root of a blade: right through the middle of it
            GeoModel.Bone block = row.size() == 1 && row.getFirst().pivot().y() == wrist ? row.getFirst() : hand;
            double size = 0;
            Vec3 at = hand.pivot();
            for (GeoModel.Cube c : block.cubes()) if (c.size().x() * c.size().y() * c.size().z() > size) {
                size = c.size().x() * c.size().y() * c.size().z();
                at = c.centre();
            }
            return new Fist(wrist - at.y(), -at.z(), Map.of());
        }
        if (high - low > 2) return round(geo, fingers, wrist, knuckles + 2, -(high + low) / 2); // between the two halves of a pincer
        double front = 0;
        for (GeoModel.Cube c : hand.cubes()) if (c.origin().y() - 0.5 <= wrist - knuckles + 1) front = Math.max(front, -c.origin().z());
        return round(geo, fingers, wrist, knuckles + 0.4, front + HANDLE - 0.2);
    }

    /** Bends every finger, joint after joint, until it is against a handle that goes across the hand there. */
    private static Fist round(GeoModel geo, List<GeoModel.Bone> fingers, double wrist, double along, double palm) {
        Map<String, Vec3> bends = new HashMap<>();
        for (GeoModel.Bone root : fingers) {
            double a = wrist - root.pivot().y(), p = -root.pivot().z(), was = 0;
            double toPalm = palm >= p ? 1 : -1;
            for (GeoModel.Bone b = root; b != null; ) {
                GeoModel.Bone next = null;
                for (GeoModel.Bone n : geo.bones()) if (b.name().equals(n.parent()) && n.name().startsWith("grip")) next = n;
                double end = 0, thick = 0;
                for (GeoModel.Cube c : b.cubes()) {
                    end = Math.max(end, b.pivot().y() - c.origin().y());
                    thick = Math.max(thick, c.size().z() / 2);
                }
                double length = next != null ? b.pivot().y() - next.pivot().y() : end;
                double drawn = toward(b.rotation().x()) * toPalm, best = Double.NaN;
                for (int turn = -35; turn <= MOST; turn++) {
                    double to = Math.toRadians(was + turn);
                    boolean clear = apart(along - a, (palm - p) * toPalm, Math.cos(to), Math.sin(to), length) >= HANDLE + thick;
                    if (clear) best = turn;
                    else if (!Double.isNaN(best)) break;
                }
                if (Double.isNaN(best)) best = 0; // it starts in the way: straight on
                else if (best == MOST) best = LOOSE; // nothing to lie against
                bends.put(b.name(), new Vec3(toward((best - drawn) * toPalm), 0, 0));
                was += best;
                a += length * Math.cos(Math.toRadians(was));
                p += length * Math.sin(Math.toRadians(was)) * toPalm;
                b = next;
            }
        }
        return new Fist(along, palm, bends);
    }

    /** Where the tips of a pincer meet when it is shut on something: how far past the wrist, and how far out of the palm. */
    static double[] tips(PartArt art) {
        GeoModel geo = art.geo();
        PartAnim.Clip grip = art.anim().clip("grip");
        Map<String, Vec3> shut = grip == null ? Map.of() : grip.sampleFraction(HELD);
        double wrist = geo.bone("hand").orElseThrow().pivot().y(), far = 1e9, off = 0;
        for (String root : new String[]{"grip_0_0", "grip_1_0"}) {
            GeoModel.Bone b = geo.bone(root).orElseThrow();
            double a = wrist - b.pivot().y(), p = -b.pivot().z(), turned = 0;
            while (b != null) {
                GeoModel.Bone next = null;
                for (GeoModel.Bone n : geo.bones()) if (b.name().equals(n.parent()) && n.name().startsWith("grip")) next = n;
                double length = 0;
                if (next != null) length = b.pivot().y() - next.pivot().y();
                else for (GeoModel.Cube c : b.cubes()) length = Math.max(length, b.pivot().y() - c.origin().y());
                turned += Math.toRadians(toward(b.rotation().x() + shut.getOrDefault(b.name(), Vec3.ZERO).x()));
                a += length * Math.cos(turned);
                p += length * Math.sin(turned);
                b = next;
            }
            far = Math.min(far, a);
            off += p / 2;
        }
        return new double[]{far - 0.5, off};
    }

    /** How far shut a hand is round what it has. */
    private static final double HELD = 0.8;

    /** A model's turn about its x axis that takes a finger toward the palm is a positive one; and the other way round. */
    private static double toward(double degrees) { return degrees * SIGN; }

    private static final double SIGN = CreatureLook.turn(new Vec3(0, -1, 0), new Vec3(90, 0, 0)).z() < 0 ? 1 : -1;

    /** How far a point is from a finger's bone of this length and way. */
    private static double apart(double x, double y, double dx, double dy, double length) {
        double t = Math.max(0, Math.min(length, x * dx + y * dy));
        return Math.hypot(x - t * dx, y - t * dy);
    }
}
