package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.AssaultLanes;
import dev.primordia.core.civ.war.AssaultLanes.Stand;
import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The defenders at the ways into their city during an assault (docs/sieges.md, "How both sides fight"): those of the gates go to the ways the
 * besiegers use, by their worth, one at a time once the balance is off, take back one that is lost, and shut a gate again that was opened
 * from inside. The rules are {@link AssaultLanes}.
 */
final class LaneGuards {
    private LaneGuards() {}

    /** Who counts as being at a way in, how far above or below it, and how far off somebody is still coming at that side. */
    private static final double AT = 6, HEIGHT = 5, SIDE = 30, BESIDE = 16;
    /** Ticks between two moves, and how long a defender needs at a winch with nobody of the besiegers near. */
    static final int LOOKS = 5 * SiegeRules.SECOND, SHUTS = 10 * SiegeRules.SECOND;
    private static final double SHUT_CLEAR = 8;

    /** What a siege's defenders keep in mind of it (memory-only: after a restart they look again). */
    static final class Mind {
        /** Which way in each of them holds. */
        final Map<UUID, String> holds = new HashMap<>();
        /** The one way in that is being taken back. */
        String retakes;
        final int[] shutting = new int[4];
    }

    static void tick(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, Ways ways, List<LivingEntity> attackers) {
        if (ways.all.isEmpty()) return;
        Mind mind = n.mind;
        List<CreatureEntity> foot = CityGuards.atWays(level, n), up = CityGuards.shooters(level, n);
        mind.holds.keySet().retainAll(foot.stream().map(CreatureEntity::getUUID).toList());
        List<Stand> stands = new ArrayList<>();
        int[] at = new int[ways.all.size()];
        for (int i = 0; i < at.length; i++) {
            Ways.Way w = ways.all.get(i);
            int here = 0, behind = 0, held = 0;
            for (LivingEntity a : attackers) {
                boolean in = Ways.inside(g, a.position());
                if (Sieges.flat(a.position(), w.spot()) <= SIDE && !in || in && side(g, a.position()) == w.side()) behind++;
                if (near(a.position(), w.spot()) || near(a.position(), w.hold())) here++;
            }
            for (CreatureEntity c : foot) if (near(c.position(), w.hold())) held++;
            at[i] = here;
            stands.add(AssaultLanes.stand(w.lane().open(), w.lane().worth() > 0 || here > 0, behind, here, held));
        }
        if (stands.stream().allMatch(x -> x == Stand.UNUSED)) return; // they stay where they were posted
        for (int i = 0; i < at.length; i++) {
            // Those on the wall come down wherever they are needed once few are left on foot, and else only right beside a way in that is lost.
            Ways.Way w = ways.all.get(i);
            boolean lost = stands.get(i) == Stand.LOST;
            if (!lost && (at[i] < AssaultLanes.TAKEN || !AssaultLanes.comeDown(foot.size(), up.size()))) continue;
            double from = AssaultLanes.comeDown(foot.size(), up.size()) ? Double.MAX_VALUE : BESIDE;
            CreatureEntity c = up.stream().filter(e -> Sieges.flat(e.position(), w.hold()) <= from).min(Comparator.comparingDouble(e -> Sieges.flat(e.position(), w.hold()))).orElse(null);
            if (c == null) continue;
            up.remove(c);
            CityGuards.comeDown(level, c);
            foot.add(c);
        }
        int[] aim = AssaultLanes.share(foot.size(), ways.lanes(), stands), now = new int[aim.length];
        List<CreatureEntity> free = new ArrayList<>();
        for (CreatureEntity c : foot) {
            int i = index(ways, mind.holds.get(c.getUUID()));
            if (i < 0 || stands.get(i) == Stand.UNUSED) free.add(c); else now[i]++;
        }
        for (CreatureEntity c : free) {
            int best = 0;
            for (int i = 1; i < aim.length; i++) if (aim[i] - now[i] > aim[best] - now[best]) best = i;
            now[best]++;
            mind.holds.put(c.getUUID(), ways.all.get(best).lane().id());
        }
        if (WorldClock.now(level.getServer()) / SiegeRules.SECOND % (LOOKS / SiegeRules.SECOND) == 0) AssaultLanes.move(now, aim).ifPresent(m -> {
            String from = ways.all.get(m[0]).lane().id();
            Ways.Way to = ways.all.get(m[1]);
            foot.stream().filter(c -> from.equals(mind.holds.get(c.getUUID()))).min(Comparator.comparingDouble(c -> Sieges.flat(c.position(), to.hold())))
                    .ifPresent(c -> mind.holds.put(c.getUUID(), to.lane().id()));
        });
        // One way in is taken back at a time.
        int back = index(ways, mind.retakes);
        if (back < 0 || stands.get(back) != Stand.LOST) {
            mind.retakes = null;
            for (int i = 0; i < stands.size() && mind.retakes == null; i++) if (stands.get(i) == Stand.LOST) mind.retakes = ways.all.get(i).lane().id();
        }
        Map<String, Integer> places = new HashMap<>();
        for (CreatureEntity c : foot) {
            Ways.Way w = ways.of(mind.holds.get(c.getUUID()));
            if (w == null) continue;
            int place = places.merge(w.lane().id(), 1, Integer::sum) - 1;
            CityGuards.hold(c, w.side(), post(level, w, place), w.lane().id().equals(mind.retakes));
        }
        shut(level, s, g, n, mind, foot, attackers);
    }

    /** Where the {@code i}th defender of a way in stands: side by side across it, three to a row, further in with each. */
    private static BlockPos post(ServerLevel level, Ways.Way w, int i) {
        int along = new int[]{0, 1, -1}[i % 3], in = i / 3;
        Vec3 at = w.hold().add(w.side().dx == 0 ? along : -w.side().dx * in, 0, w.side().dz == 0 ? along : -w.side().dz * in);
        // Under a gatehouse the floor is what counts, not the roof.
        return w.kind() == Ways.Kind.LADDER ? CityGuards.ground(level, at) : BlockPos.containing(at);
    }

    /** A gate that was opened at its winch and not beaten down is shut again by a defender who stands there long enough undisturbed. */
    private static void shut(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, Mind mind, List<CreatureEntity> foot, List<LivingEntity> attackers) {
        for (SiegeRules.Gate gate : SiegeRules.Gate.values()) {
            int i = gate.ordinal();
            Vec3 winch = g.winch(gate, g.ring());
            boolean may = s.open[i] && s.gates[i] < 1 && foot.stream().anyMatch(c -> Sieges.flat(c.position(), winch) <= SiegeRules.AT_WINCH && Math.abs(c.getY() - winch.y) <= 3)
                    && attackers.stream().noneMatch(a -> Sieges.flat(a.position(), g.face(gate, 0)) <= SHUT_CLEAR);
            mind.shutting[i] = may ? mind.shutting[i] + SiegeRules.SECOND : 0;
            if (mind.shutting[i] < SHUTS) continue;
            mind.shutting[i] = 0;
            Sieges.shutAgain(level, s, g, n, gate);
        }
    }

    /** Which way in a defender holds, or an empty name (tests). */
    static String holds(Sieges.Night n, UUID guard) {
        return n.mind.holds.getOrDefault(guard, "");
    }

    private static int index(Ways ways, String id) {
        for (int i = 0; i < ways.all.size(); i++) if (ways.all.get(i).lane().id().equals(id)) return i;
        return -1;
    }

    private static boolean near(Vec3 a, Vec3 spot) {
        return Sieges.flat(a, spot) <= AT && Math.abs(a.y - spot.y) <= HEIGHT;
    }

    private static SiegeRules.Gate side(Sieges.Geo g, Vec3 at) {
        return SiegeRules.gateToward((int) Math.round(at.x - g.x() - 0.5), (int) Math.round(at.z - g.z() - 0.5));
    }
}
