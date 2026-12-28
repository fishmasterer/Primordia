package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * The ladders of an assault by a rival lord, for whoever watches ({@link LordCamps}): a few carry each to the wall and raise it as a player's troops do
 * ({@link LadderCrews}), others climb it and fight whoever holds the wall there, and it goes over with them now and then. As with the rest of what is
 * seen of such a siege it changes nothing, and there are no rungs in the world.
 */
final class LordLadders implements LadderCrews.Stock {
    /** The most ladders at the wall, how many it takes to carry one, how many attackers there have to be for each, and how many climb it. */
    private static final int MOST = 2, HANDS = 3, EACH = 5, CLIMB = 3;
    private static final double CLIMBS = 0.15, UP_FROM = 2.5, APART = 2.5, WALL = 4;
    /** How often one is pushed off in a round that goes against the besiegers, and how fast. */
    private static final double PUSHED = 0.4;
    private static final int PUSH = 3;

    private static final class Climb {
        final SiegeLadders.Ladder ladder;
        double up;

        Climb(SiegeLadders.Ladder ladder) {
            this.ladder = ladder;
        }
    }

    private final ServerLevel level;
    private final Sieges.Geo g;
    private final SiegeRules.Gate side;
    private final boolean stone;
    /** Where the camp has them. */
    private final Vec3 rack;
    private final LadderCrews crews = new LadderCrews(this);
    private final List<SiegeLadders.Ladder> ladders = new ArrayList<>();
    private final Map<CreatureEntity, Climb> on = new HashMap<>();
    /** Those who are on their way to a ladder, and those who are up on the wall at one. */
    private final Map<CreatureEntity, SiegeLadders.Ladder> going = new HashMap<>(), up = new HashMap<>();
    final Map<SiegeLadders.Ladder, CreatureEntity> guards = new HashMap<>();
    /** No place was found for one, so nobody looks again. */
    private boolean none;

    LordLadders(ServerLevel level, Sieges.Geo g, SiegeRules.Gate side, boolean stone, Vec3 rack) {
        this.level = level;
        this.g = g;
        this.side = side;
        this.stone = stone;
        this.rack = rack;
        none = !g.walled();
    }

    // ---- where they come from -----------------------------------------------------------------------------------------

    @Override
    public Vec3 nearest(ServerLevel level, Vec3 to) {
        return ladders.stream().filter(l -> l.phase == SiegeLadders.Phase.LIES).map(l -> Vec3.atBottomCenterOf(l.foot)).findFirst().orElse(rack);
    }

    @Override
    public boolean take(ServerLevel level, Vec3 at) {
        ladders.stream().filter(l -> l.phase == SiegeLadders.Phase.LIES && Sieges.flat(at, Vec3.atBottomCenterOf(l.foot)) < 1).findFirst().ifPresent(this::remove);
        return true;
    }

    @Override
    public void drop(ServerLevel level, Vec3 at) {}

    @Override
    public boolean raise(ServerLevel level, SiegeLadders.Ladder to) {
        ladders.add(to);
        SiegeLadders.rise(level, to);
        return true;
    }

    private void remove(SiegeLadders.Ladder l) {
        ladders.remove(l);
        if (l.seen != null) l.seen.discard();
        CreatureEntity guard = guards.remove(l);
        if (guard != null) Armies.unmake(guard);
    }

    // ---- the assault ------------------------------------------------------------------------------------------------

    /** Whether one is busy with a ladder, so that nothing else is asked of them. */
    boolean busy(CreatureEntity c) {
        return crews.has(c) || going.containsKey(c) || on.containsKey(c) || up.containsKey(c);
    }

    /** One look at an assault that goes on: another crew sets out, and some climb. {@code guard} makes somebody who holds the wall. */
    void look(List<CreatureEntity> attackers, Function<Vec3, CreatureEntity> guard) {
        up.keySet().removeIf(c -> !attackers.contains(c));
        going.entrySet().removeIf(e -> !attackers.contains(e.getKey()) || e.getValue().phase != SiegeLadders.Phase.STANDS);
        List<CreatureEntity> free = attackers.stream().filter(c -> !busy(c) && c.getTarget() == null && !Ways.inside(g, c.position())).toList();
        List<SiegeLadders.Ladder> there = new ArrayList<>(crews.places());
        ladders.stream().filter(l -> l.phase != SiegeLadders.Phase.LIES && !there.contains(l)).forEach(there::add);
        if (!none && there.size() < Math.min(MOST, attackers.size() / EACH) && free.size() >= HANDS) {
            SiegeLadders.Ladder to = SiegeLadders.next(level, g, stone, side, free.getFirst().position(), there).orElse(null);
            if (to == null) none = there.isEmpty();
            else crews.send(level, to, free.subList(0, HANDS));
        }
        for (SiegeLadders.Ladder l : ladders) {
            if (l.phase != SiegeLadders.Phase.STANDS) continue;
            CreatureEntity holds = guards.get(l);
            if (holds == null || holds.isRemoved()) guards.put(l, holds = guard.apply(l.top()));
            Vec3 foot = Vec3.atBottomCenterOf(l.foot);
            // Those nearest to it, as many as fit on the wall there.
            long busy = on.values().stream().filter(x -> x.ladder == l).count() + java.util.stream.Stream.concat(up.values().stream(), going.values().stream()).filter(x -> x == l).count();
            attackers.stream().filter(c -> !busy(c) && !Ways.inside(g, c.position())).sorted(Comparator.comparingDouble(c -> c.position().distanceToSqr(foot))).limit(Math.max(0, CLIMB - busy)).toList()
                    .forEach(c -> going.put(c, l));
            for (CreatureEntity c : List.copyOf(going.keySet())) if (going.get(c) == l) {
                c.setTarget(null);
                c.clearRestriction();
                if (Sieges.flat(c.position(), foot) > UP_FROM) c.getNavigation().moveTo(foot.x, foot.y, foot.z, 1.2);
                else if (on.values().stream().noneMatch(x -> x.ladder == l && x.up < APART)) {
                    going.remove(c);
                    on.put(c, new Climb(l));
                }
            }
            for (Map.Entry<CreatureEntity, SiegeLadders.Ladder> e : up.entrySet()) if (e.getValue() == l && holds != null) {
                e.getKey().setTarget(holds);
                holds.setTarget(e.getKey());
            }
        }
    }

    /** A round went against the besiegers: a ladder may go over with it. */
    void lost() {
        List<SiegeLadders.Ladder> at = ladders.stream().filter(l -> l.phase == SiegeLadders.Phase.STANDS && l.push == 0 && l.ticks > 100).toList();
        if (!at.isEmpty() && level.getRandom().nextDouble() < PUSHED) at.get(level.getRandom().nextInt(at.size())).push = 1;
    }

    /** One tick of what is seen of them. */
    void tick() {
        crews.tick(level);
        for (SiegeLadders.Ladder l : List.copyOf(ladders)) {
            if (l.push > 0 && l.phase == SiegeLadders.Phase.STANDS && (l.push += PUSH) >= dev.primordia.core.civ.war.SiegeTuning.now().pushSeconds() * Sieges.SECOND) SiegeLadders.topple(l);
            if (SiegeLadders.animate(level, l)) {
                l.phase = SiegeLadders.Phase.STANDS;
                l.ticks = 0;
            }
        }
        on.entrySet().removeIf(e -> {
            CreatureEntity c = e.getKey();
            Climb b = e.getValue();
            SiegeLadders.Ladder l = b.ladder;
            if (c.isRemoved() || Armies.lies(c) || l.phase == SiegeLadders.Phase.LIES || !ladders.contains(l)) return true;
            SiegeLadders.hold(c, l, b.up);
            if (l.phase == SiegeLadders.Phase.FALLS || (b.up += CLIMBS) < l.rise()) return false;
            Vec3 top = l.top();
            c.teleportTo(top.x, top.y, top.z);
            c.restrictTo(net.minecraft.core.BlockPos.containing(top), 2);
            up.put(c, l);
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

    /** The assault is over: those on the wall go down on the side they belong to, and the ladders are taken away. */
    void over(boolean taken) {
        crews.clear(level);
        up.forEach((c, l) -> {
            if (c.isRemoved() || Armies.lies(c)) return;
            Vec3 to = taken ? Vec3.atBottomCenterOf(CityGuards.ground(level, l.inside())) : Vec3.atBottomCenterOf(l.foot);
            c.teleportTo(to.x, to.y, to.z);
        });
        up.clear();
        on.clear();
        going.clear();
        List.copyOf(ladders).forEach(this::remove);
        none = !g.walled();
    }

    /** Those who hold the wall. */
    List<CreatureEntity> wall() {
        return guards.values().stream().filter(c -> c != null && !c.isRemoved()).toList();
    }

    /** How many ladders are to be seen, and how many people on them or over them (tests). */
    int[] seen() {
        return new int[]{(int) ladders.stream().filter(l -> l.seen != null && !l.seen.isRemoved()).count(), on.size() + up.size()};
    }
}
