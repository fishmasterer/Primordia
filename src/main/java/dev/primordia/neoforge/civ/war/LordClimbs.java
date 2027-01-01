package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SiegeTuning;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Those who climb the wall in an assault by a rival lord, for whoever watches ({@link LordCamps}): the ones whose body does go up at a place or two
 * and fight whoever holds the wall there, and now and then they are thrown down. As with the rest of what is seen of such a siege it changes nothing.
 */
final class LordClimbs {
    /** At how many places they climb at most, and how many at each. */
    private static final int MOST = 2, EACH = 3;
    private static final double WALL = 4;
    /** How often some are thrown down in a round that goes against the besiegers. */
    private static final double THROWN = 0.4;

    /** One on the way up, and how far it has got. */
    private static final class Up {
        final Climbs.Climb at;
        final double speed;
        double up;

        Up(Climbs.Climb at, double speed) {
            this.at = at;
            this.speed = speed;
        }
    }

    private final ServerLevel level;
    private final Sieges.Geo g;
    private final SiegeRules.Gate side;
    private final boolean stone;
    private final List<Climbs.Climb> places = new ArrayList<>();
    private final Map<CreatureEntity, Up> on = new HashMap<>();
    /** Those who are on their way to a place, and those who are up on the wall at one. */
    private final Map<CreatureEntity, Climbs.Climb> going = new HashMap<>(), up = new HashMap<>();
    final Map<Climbs.Climb, CreatureEntity> guards = new HashMap<>();
    /** There is no place for one more, so nobody looks again. */
    private boolean none;

    LordClimbs(ServerLevel level, Sieges.Geo g, SiegeRules.Gate side, boolean stone) {
        this.level = level;
        this.g = g;
        this.side = side;
        this.stone = stone;
        none = !g.walled();
    }

    /** Whether one is busy at the wall, so that nothing else is asked of them. */
    boolean busy(CreatureEntity c) {
        return going.containsKey(c) || on.containsKey(c) || up.containsKey(c);
    }

    /** One look at an assault that goes on: those who climb set out. {@code guard} makes somebody who holds the wall. */
    void look(List<CreatureEntity> attackers, Function<Vec3, CreatureEntity> guard) {
        up.keySet().removeIf(c -> !attackers.contains(c));
        going.keySet().removeIf(c -> !attackers.contains(c));
        List<CreatureEntity> climbers = attackers.stream().filter(c -> Limbs.of(c).climb() > 0).toList();
        if (!none && places.size() < Math.min(MOST, (climbers.size() + EACH - 1) / EACH))
            Climbs.next(level, g, stone, side, climbers.getFirst().position(), places).ifPresentOrElse(places::add, () -> none = true);
        for (Climbs.Climb l : places) {
            CreatureEntity holds = guards.get(l);
            if (holds == null || holds.isRemoved()) guards.put(l, holds = guard.apply(l.top()));
            Vec3 foot = Vec3.atBottomCenterOf(l.foot);
            // Those nearest to it, as many as fit on the wall there.
            long busy = on.values().stream().filter(x -> x.at == l).count() + java.util.stream.Stream.concat(up.values().stream(), going.values().stream()).filter(x -> x == l).count();
            climbers.stream().filter(c -> !busy(c) && !Ways.inside(g, c.position())).sorted(Comparator.comparingDouble(c -> c.position().distanceToSqr(foot))).limit(Math.max(0, EACH - busy)).toList()
                    .forEach(c -> going.put(c, l));
            for (CreatureEntity c : List.copyOf(going.keySet())) if (going.get(c) == l) {
                c.setTarget(null);
                c.clearRestriction();
                if (!l.at(c, Climbs.UP_FROM)) c.getNavigation().moveTo(foot.x, foot.y, foot.z, 1.2);
                else if (on.values().stream().noneMatch(x -> x.at == l && x.up < Climbs.APART)) {
                    going.remove(c);
                    on.put(c, new Up(l, Climbs.speed(Limbs.of(c))));
                }
            }
            for (Map.Entry<CreatureEntity, Climbs.Climb> e : up.entrySet()) if (e.getValue() == l && holds != null) {
                e.getKey().setTarget(holds);
                holds.setTarget(e.getKey());
            }
        }
    }

    /** A round went against the besiegers: a guard may throw some down with it. */
    void lost() {
        List<Climbs.Climb> at = places.stream().filter(l -> l.push == 0 && on.values().stream().anyMatch(x -> x.at == l)).toList();
        if (!at.isEmpty() && level.getRandom().nextDouble() < THROWN) at.get(level.getRandom().nextInt(at.size())).push = 1;
    }

    /** One tick of what is seen of them. */
    void tick() {
        for (Climbs.Climb l : places) if (l.push > 0 && ++l.push >= SiegeTuning.now().pushSeconds() * SiegeRules.SECOND / 3) {
            l.push = 0;
            on.entrySet().removeIf(e -> {
                if (e.getValue().at != l) return false;
                if (!e.getKey().isRemoved() && !Armies.lies(e.getKey())) Climbs.drop(e.getKey(), l);
                return true;
            });
        }
        on.entrySet().removeIf(e -> {
            CreatureEntity c = e.getKey();
            Up b = e.getValue();
            if (c.isRemoved() || Armies.lies(c)) return true;
            Climbs.hold(c, b.at, b.up);
            if ((b.up += b.speed) < b.at.rise()) return false;
            Vec3 top = b.at.top();
            c.teleportTo(top.x, top.y, top.z);
            c.restrictTo(BlockPos.containing(top), 2);
            up.put(c, b.at);
            return true;
        });
        // Nobody is pushed from the wall by those who fight on it.
        up.forEach((c, l) -> {
            Vec3 top = l.top();
            if (!Armies.lies(c) && (c.getY() < top.y - 0.8 || c.position().distanceTo(top) > WALL)) c.teleportTo(top.x, top.y, top.z);
        });
        guards.forEach((l, c) -> {
            if (c != null && !c.isRemoved() && c.position().distanceTo(l.top()) > WALL) c.teleportTo(l.top().x, l.top().y, l.top().z);
        });
    }

    /** The assault is over: those on the wall go down on the side they belong to. */
    void over(boolean taken) {
        up.forEach((c, l) -> {
            if (c.isRemoved() || Armies.lies(c)) return;
            Vec3 to = taken ? Vec3.atBottomCenterOf(CityGuards.ground(level, l.inside())) : Vec3.atBottomCenterOf(l.foot);
            c.teleportTo(to.x, to.y, to.z);
        });
        up.clear();
        on.clear();
        going.clear();
        places.clear();
        for (CreatureEntity c : guards.values()) if (c != null) Armies.unmake(c);
        guards.clear();
        none = !g.walled();
    }

    /** Those who hold the wall. */
    List<CreatureEntity> wall() {
        return guards.values().stream().filter(c -> c != null && !c.isRemoved()).toList();
    }

    /** At how many places they climb, and how many people are on the wall there or over it (tests). */
    int[] seen() {
        return new int[]{places.size(), on.size() + up.size()};
    }
}
