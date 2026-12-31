package dev.primordia.neoforge.civ.war;

import dev.primordia.core.battle.Order;
import dev.primordia.core.battle.Shape;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.neoforge.network.FieldOrderPayload;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * What one party's leader told each sort of their troops in an assault (docs/sieges.md, "Orders"): the orders of a battlefield, given with the
 * same keys. A sort that was told nothing goes by its own call. Memory-only, as the assault is.
 */
final class StormOrders {
    /** What a sort of troop does. */
    enum What {
        /** Stand at a spot in a shape. */ GO(Order.Kind.GO_TO),
        /** Keep by the leader. */ FOLLOW(Order.Kind.FOLLOW),
        /** Go in now, and for whoever is nearest. */ CHARGE(Order.Kind.CHARGE),
        /** Stand where they are. */ HOLD(Order.Kind.HOLD),
        /** Back out of the range of the walls. */ BACK(Order.Kind.FALL_BACK),
        /** Go in by one way. */ WAY(Order.Kind.ADVANCE);

        final Order.Kind shown;

        What(Order.Kind shown) {
            this.shown = shown;
        }
    }

    /**
     * @param x    for {@code GO}, the middle of the shape, as {@code z}; {@code faceX} and {@code faceZ} which way it faces, and {@code width} how wide
     * @param foe  for {@code CHARGE}, whom to go for first, or null
     * @param way  for {@code WAY}, which way in
     */
    record Told(What what, double x, double z, double faceX, double faceZ, double width, @Nullable UUID foe, @Nullable String way) {
        static Told of(What what) {
            return new Told(what, 0, 0, 0, 0, 0, null, null);
        }

        static Told at(FieldCommand.Spot spot, double faceX, double faceZ) {
            return new Told(What.GO, spot.x(), spot.z(), faceX, faceZ, spot.width(), null, null);
        }
    }

    /** One sort's troops as an order finds them: how many, and how wide a body. */
    record Sort(Troop.Group sort, int count, double body) {}

    /** The most orders heard of one leader in a second. */
    private static final int MOST = 20;

    private final Map<Troop.Group, Told> told = new EnumMap<>(Troop.Group.class);
    private final Map<Troop.Group, Shape> shapes = new EnumMap<>(Troop.Group.class);
    private final Set<Troop.Group> quiet = EnumSet.noneOf(Troop.Group.class);
    /** What the leader told the machines: nothing, so that their crews go by their own call, to go now, or back to the camp; and whether whoever rides gets out. */
    enum Machine { OWN_CALL, GO, BACK }

    private Machine machines = Machine.OWN_CALL;
    private boolean unload;
    private long second;
    private int heard;

    @Nullable
    Told of(Troop.Group sort) {
        return told.get(sort);
    }

    Shape shape(Troop.Group sort) {
        return shapes.getOrDefault(sort, Shape.LINE);
    }

    boolean quiet(Troop.Group sort) {
        return quiet.contains(sort);
    }

    Machine machines() {
        return machines;
    }

    boolean unload() {
        return unload;
    }

    /** An order to the machines. Returns whether it was one. */
    boolean machines(FieldCommand.Say say) {
        switch (say) {
            case MACHINES_GO -> {
                machines = Machine.GO;
                unload = false;
            }
            case MACHINES_BACK -> {
                machines = Machine.BACK;
                unload = false;
            }
            case MACHINES_UNLOAD -> unload = true;
            default -> {
                return false;
            }
        }
        return true;
    }

    void machinesOwnCall() {
        machines = Machine.OWN_CALL;
        unload = false;
    }

    /** Whether the leader has not said more in this second than anyone's fingers could. */
    boolean hears(long now) {
        if (now - second >= 20) {
            second = now;
            heard = 0;
        }
        return ++heard <= MOST;
    }

    /** Where several sorts stand side by side about a spot. */
    List<FieldCommand.Spot> lay(List<Sort> to, double x, double z, double faceX, double faceZ, double width) {
        return FieldCommand.lay(to.stream().map(s -> new FieldCommand.Part(s.count(), s.body(), shape(s.sort()), FieldCommand.behind(s.sort()))).toList(), x, z, faceX, faceZ, width);
    }

    /**
     * An order for these sorts.
     *
     * @param way the way in that was pointed at, or null
     * @param foe the defender who was pointed at, or null
     */
    void order(FieldOrderPayload o, List<Sort> to, @Nullable String way, @Nullable UUID foe) {
        switch (o.say()) {
            case GO -> {
                if (way != null) {
                    all(to, new Told(What.WAY, 0, 0, 0, 0, 0, null, way));
                    return;
                }
                double d = Math.hypot(o.faceX(), o.faceZ());
                if (d < 0.5) return;
                double fx = o.faceX() / d, fz = o.faceZ() / d;
                List<FieldCommand.Spot> spots = lay(to, o.x(), o.z(), fx, fz, o.width() <= 0 ? 0 : Mth.clamp(o.width(), FieldCommand.NARROW, FieldCommand.WIDEST));
                for (int i = 0; i < to.size(); i++) told.put(to.get(i).sort(), Told.at(spots.get(i), fx, fz));
            }
            case ATTACK -> all(to, way != null ? new Told(What.WAY, 0, 0, 0, 0, 0, null, way) : new Told(What.CHARGE, 0, 0, 0, 0, 0, foe, null));
            case FACE -> {
                if (way != null) all(to, new Told(What.WAY, 0, 0, 0, 0, 0, null, way));
                else for (Sort s : to) {
                    Told was = told.get(s.sort());
                    if (was == null || was.what() != What.GO) continue;
                    double dx = o.x() - was.x(), dz = o.z() - was.z(), d = Math.hypot(dx, dz);
                    if (d >= 1) told.put(s.sort(), new Told(What.GO, was.x(), was.z(), dx / d, dz / d, was.width(), null, null));
                }
            }
            case CHARGE, ADVANCE, ATTACK_GROUP -> all(to, Told.of(What.CHARGE));
            case FOLLOW -> all(to, Told.of(What.FOLLOW));
            case HOLD -> all(to, Told.of(What.HOLD));
            case FALL_BACK, RESERVE -> all(to, Told.of(What.BACK));
            case SHAPE -> to.forEach(s -> shapes.put(s.sort(), o.shape()));
            case SHOTS -> {
                boolean hold = to.stream().noneMatch(s -> quiet.contains(s.sort()));
                for (Sort s : to) if (hold) quiet.add(s.sort()); else quiet.remove(s.sort());
            }
            case OWN_CALL -> to.forEach(s -> {
                told.remove(s.sort());
                quiet.remove(s.sort());
            });
            default -> {} // there is no going round a city, nor a plan for captains
        }
    }

    private void all(List<Sort> to, Told how) {
        to.forEach(s -> told.put(s.sort(), how));
    }

    /** Where the {@code i}th of a sort of {@code n} stands in the shape it was told to take. */
    Vec3 place(Troop.Group sort, Told t, int i, int n, double body) {
        double[][] places = shape(sort).places(n, body, body, t.width());
        double[] at = FieldCommand.stand(new FieldCommand.Spot(t.x(), t.z(), t.width()), places[Math.min(i, places.length - 1)], t.faceX(), t.faceZ());
        return new Vec3(at[0], 0, at[1]);
    }
}
