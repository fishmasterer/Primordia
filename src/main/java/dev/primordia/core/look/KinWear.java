package dev.primordia.core.look;

import dev.primordia.core.anim.Vec3;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.genome.PartPlacement;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * What a tribe's people wear that is carved and sewn: baskets, shields, packs and marks of skill, over the paint and cloth of
 * {@link Dress}. Each is a sculpted part like those of a troop's line, seated and sized to the body the same way
 * ({@link TroopParts}); their art is in {@code assets/primordia/parts/kin_<name>}, drawn by {@code tools/art/redesign/kin_wear.py}.
 */
public final class KinWear {
    private KinWear() {}

    /** A body and what it is drawn with. */
    public record Look(Genome genome, TroopBody body) {}

    /** One piece: where along the spine and round the body it sits, and what sizes it. */
    private record Piece(String name, double seg, double angle, boolean pair, TroopBody.Fit fit) {
        Piece(String name, double seg, double angle, TroopBody.Fit fit) { this(name, seg, angle, false, fit); }
    }

    private static final Map<Dress.Job, List<Piece>> WORN = Map.of(
            Dress.Job.GATHERER, List.of(new Piece("basket", 0.34, 0, TroopBody.Fit.CHEST)),
            Dress.Job.HUNTER, List.of(new Piece("quiver", 0.46, 0, TroopBody.Fit.CHEST)),
            Dress.Job.BUILDER, List.of(new Piece("tools", 0.36, 0, TroopBody.Fit.CHEST)),
            Dress.Job.GUARD, List.of(new Piece("shield", 0.52, 90, true, TroopBody.Fit.CHEST)),
            Dress.Job.TRADER, List.of(new Piece("bedroll", 0.3, 0, TroopBody.Fit.CHEST), new Piece("pack", 0.44, 90, true, TroopBody.Fit.CHEST)),
            Dress.Job.HEALER, List.of(new Piece("herbs", 0.4, 90, true, TroopBody.Fit.CHEST)),
            Dress.Job.CHIEF, List.of(new Piece("mantle", 0.72, 0, TroopBody.Fit.CHEST)));
    /** The marks of skill: a feather, then a string of teeth too, then three feathers. */
    private static final Piece FEATHER = new Piece("feather_1", 0.9, 24, TroopBody.Fit.HEAD), FEATHERS = new Piece("feather_3", 0.9, 0, TroopBody.Fit.HEAD),
            TEETH = new Piece("teeth", 0.76, 180, TroopBody.Fit.CHEST);

    private static List<Piece> worn(Dress d) {
        if (d.noble()) { // DRAFT: skill picks the style
            boolean r = d.job() == Dress.Job.RULER;
            String w = r ? "ruler_" : "lord_";
            List<Piece> on = new ArrayList<>();
            Piece collar = new Piece(w + "collar", 0.8, 0, TroopBody.Fit.CHEST);
            if (d.skill() == 1) { on.add(collar); on.add(new Piece(w + "cape", 0.66, 0, TroopBody.Fit.CHEST)); }
            if (d.skill() == 3) { on.add(new Piece(w + "mane", 0.8, 0, TroopBody.Fit.CHEST)); on.add(new Piece(w + "horns", 0.9, 0, TroopBody.Fit.HEAD)); }
            else if (r) on.add(new Piece("ruler_crown", 0.9, 0, TroopBody.Fit.HEAD));
            return on;
        }
        List<Piece> out = new ArrayList<>(WORN.getOrDefault(d.job(), List.of()));
        if (d.skill() > 0) out.add(d.skill() < 3 ? FEATHER : FEATHERS);
        if (d.skill() > 1) out.add(TEETH);
        return out;
    }

    /** The tool someone of a job holds in pictures of them; in the world it is what they were given. "" for none. */
    public static String tool(Dress.Job job) {
        return switch (job) {
            case HUNTER -> "tribe_spear";
            case BUILDER -> "tribe_mallet";
            case GUARD -> "tribe_club";
            case HEALER -> "tribe_healer_staff";
            case CHIEF -> "tribe_chief_staff";
            default -> "";
        };
    }

    /** The tools that are sculpted, and held by {@link #grip}; others are drawn as the item they are. */
    public static final java.util.Set<String> SCULPTED = java.util.Set.of("tribe_mallet", "tribe_spear", "tribe_war_spear", "tribe_club", "tribe_axe",
            "tribe_healer_staff", "tribe_fishing_spear", "tribe_chief_staff");

    /** Whether someone dressed for a job already has this tool of it on, so that it isn't drawn a second time. */
    public static boolean wears(Dress.Job job, String tool) {
        return switch (tool) {
            case "tribe_basket" -> job == Dress.Job.GATHERER;
            case "tribe_shield" -> job == Dress.Job.GUARD;
            case "tribe_pack" -> job == Dress.Job.TRADER;
            default -> false;
        };
    }

    /**
     * How a tool is held: its three axes in the rig's space, x the way its edge faces, y up its shaft. It stands across the limb or
     * the jaw that holds it, leaning ahead and a little out, and swings as that does.
     *
     * @param along the way the forearm or the snout points
     */
    public static Vec3[] grip(Vec3 along) {
        Vec3 d = along.normalize(), right = Vec3.UP.cross(d);
        right = right.length() < 1e-3 ? new Vec3(1, 0, 0) : right.normalize();
        Vec3 up = d.cross(right).normalize(), y = up.scale(0.85).add(d.scale(0.4)).add(right.scale(0.3)).normalize();
        Vec3 x = d.sub(y.scale(d.dot(y))).normalize().scale(-1); // a tool's edge is on its -x
        return new Vec3[]{x, y, x.cross(y).normalize()};
    }

    /**
     * How a lord wields a great weapon: across the jaw or the hand with its head out to one side and up, so that it never hides the
     * face. The axes are as those of {@link #grip}.
     */
    public static Vec3[] wield(Vec3 along) {
        Vec3 flat = new Vec3(along.x(), 0, along.z());
        Vec3 d = flat.length() < 1e-3 ? new Vec3(0, 0, 1) : flat.normalize(), right = Vec3.UP.cross(d).normalize();
        Vec3 y = right.scale(0.9).add(Vec3.UP.scale(0.06)).add(d.scale(0.42)).normalize();
        Vec3 x = d.sub(y.scale(d.dot(y))).normalize().scale(-1);
        return new Vec3[]{x, y, x.cross(y).normalize()};
    }

    /** The point of a tool that is in the grip, in its model's sixteenths. */
    public static final Vec3 GRIP = new Vec3(8, 4.5, 8);

    /** How big a tool is made for a body of this thickness. */
    public static double toolSize(double radius) {
        return Math.max(0.5, Math.min(1.05, 0.9 * radius / 0.42));
    }

    /** Every part there is, by id. */
    public static List<String> ids() {
        return Stream.concat(Stream.of(Dress.Job.LORD, Dress.Job.RULER).flatMap(j -> Stream.of(1, 2, 3).flatMap(k -> worn(Dress.of(j, k, false, 0, 0)).stream())), Stream.concat(WORN.values().stream().flatMap(List::stream), Stream.of(FEATHER, FEATHERS, TEETH))).map(p -> TroopParts.KIN + p.name).distinct().sorted().toList();
    }

    /** A creature as it is dressed. */
    public static Look dressed(Genome g, Dress d) {
        if (!d.on()) return new Look(g, TroopBody.NONE);
        List<PartPlacement> on = new ArrayList<>(g.parts());
        Map<String, TroopBody.Fit> worn = new LinkedHashMap<>();
        for (Piece p : worn(d)) {
            String id = TroopParts.KIN + p.name;
            on.add(new PartPlacement(id, p.seg, p.angle, Vec3.ZERO, 1, p.pair));
            worn.put(id, p.fit);
        }
        return new Look(g.withParts(on), new TroopBody(d.size(), 1, 1, 1, 1, 0, 0, worn, d.cloth(), d));
    }
}
