package dev.primordia.neoforge.civ.war;

import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.civ.Arrivals;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Those of a town's garrison who stand in it. The garrison is a list of numbers ({@link Garrisons}); while somebody is there to
 * see the town some of it is made into creatures, who man the posts and rest by the Barracks, and more of it while the alarm
 * lasts. As they fall others take their places, until nobody who can fight is left. None of them is ever saved.
 */
final class Muster {
    private Muster() {}

    /** How many stand there in peace at least and at most, by how many posts there are, and while the alarm lasts. */
    static final int FEW = 8, MANY = 16, ALARM = 24;

    /** One who stands there, for a stack that was this troop then. */
    private record Out(Squad as, CreatureEntity creature) {}

    private static final ServerScoped<Map<UUID, Map<UUID, Out>>> STANDING = ServerScoped.of(HashMap::new); // memory-only: made again after a restart
    /** Those who fell in the fight a town is in, and whose stack they were of. */
    private static final ServerScoped<Map<UUID, Map<UUID, UUID>>> FELL = ServerScoped.of(HashMap::new); // memory-only: a town's raid is settled before the world closes

    /** The stack a creature stands there for, or fell for. */
    static Optional<UUID> stack(UUID town, UUID who) {
        Out o = STANDING.get().getOrDefault(town, Map.of()).get(who);
        return Optional.ofNullable(o != null ? o.as().id() : FELL.get().getOrDefault(town, Map.of()).get(who));
    }

    /** Everyone who stands there, and as what. */
    static Map<CreatureEntity, Squad> standing(UUID town) {
        Map<CreatureEntity, Squad> out = new LinkedHashMap<>();
        for (Out o : STANDING.get().getOrDefault(town, Map.of()).values()) if (o.creature().isAlive()) out.put(o.creature(), o.as());
        return out;
    }

    static void fell(UUID town, UUID who, UUID stack) {
        FELL.get().computeIfAbsent(town, k -> new HashMap<>()).putIfAbsent(who, stack);
    }

    static boolean fallen(UUID town, UUID who) {
        return FELL.get().getOrDefault(town, Map.of()).containsKey(who);
    }

    static boolean anyFell(UUID town) {
        return FELL.get().containsKey(town);
    }

    /** Whoever of them died since the last sweep fell too. */
    static void count(UUID town) {
        Map<UUID, Out> here = STANDING.get().getOrDefault(town, new HashMap<>());
        for (var e : List.copyOf(here.entrySet())) {
            CreatureEntity c = e.getValue().creature();
            if (c.isAlive()) continue;
            if (c.isDeadOrDying()) fell(town, e.getKey(), e.getValue().as().id());
            here.remove(e.getKey());
            Armies.unmake(c);
        }
    }

    /** The fight is over: how many of each stack fell. Those who lie there are carried off. */
    static Map<UUID, Integer> settle(MinecraftServer server, UUID town) {
        Map<UUID, UUID> fell = FELL.get().remove(town);
        Map<UUID, Integer> out = new HashMap<>();
        if (fell == null) return out;
        fell.forEach((who, stack) -> {
            out.merge(stack, 1, Integer::sum);
            Out o = STANDING.get().getOrDefault(town, new HashMap<>()).remove(who);
            if (o != null) Armies.unmake(o.creature());
        });
        return out;
    }

    /** Keeps as many standing as there should be, each guard sweep. */
    static void keep(ServerLevel level, Town t, boolean alarm) {
        MinecraftServer server = level.getServer();
        Map<UUID, Out> here = STANDING.get().computeIfAbsent(t.id(), k -> new LinkedHashMap<>());
        BlockPos hall = TownRaids.hall(t);
        if (!level.isPositionEntityTicking(hall)) return;
        Roster r = Garrisons.of(server, t.id()).roster();
        long day = Garrisons.day(server, t.id());
        Map<UUID, Integer> want = share(r, day, FELL.get().getOrDefault(t.id(), Map.of()), alarm ? ALARM : Math.clamp(GuardPosts.Data.get(server).of(t.id()).size(), FEW, MANY));
        int colour = Garrisons.colour(server, t);
        for (Out o : here.values()) Armies.hungry(o.creature(), Garrisons.of(server, t.id()).hungry());
        for (var e : List.copyOf(here.entrySet())) {
            Squad as = e.getValue().as();
            if (fallen(t.id(), e.getKey())) continue; // lies there until the fight is over
            boolean serves = r.stack(as.id()).filter(s -> Roster.alike(s, as)).isPresent();
            if (serves && want.merge(as.id(), -1, Integer::sum) >= 0) {
                as.troop().ifPresent(x -> e.getValue().creature().setSquadMarks(SquadMarks.of(colour, false, x)));
                continue;
            }
            here.remove(e.getKey());
            Armies.unmake(e.getValue().creature());
        }
        int hungry = Garrisons.of(server, t.id()).hungry(), nth = here.size();
        for (Squad s : r.stacks()) for (int i = want.getOrDefault(s.id(), 0); i > 0; i--) {
            Genome body = Garrisons.look(server, s).orElse(null);
            CreatureEntity c = body == null ? null : Armies.fighter(level, t.id(), s, body, colour).orElse(null);
            if (c == null) break;
            Armies.hungry(c, hungry);
            Armies.set(level, c, rest(server, t, nth++).below());
            if (level.addFreshEntity(c)) here.put(c.getUUID(), new Out(s, c));
        }
    }

    /** How many of each stack stand there when so many do: one of each in turn, the best troops first, and nobody who is hurt or fell. */
    private static Map<UUID, Integer> share(Roster r, long day, Map<UUID, UUID> fell, int most) {
        Map<UUID, Integer> out = new HashMap<>(), left = new LinkedHashMap<>();
        r.stacks().stream().sorted(Comparator.comparing(Squad::rank).reversed())
                .forEach(s -> left.put(s.id(), s.fit(day) - (int) fell.values().stream().filter(s.id()::equals).count()));
        for (boolean more = true; more && most > 0; ) {
            more = false;
            for (var e : left.entrySet()) if (e.getValue() > 0 && most > 0) {
                e.setValue(e.getValue() - 1);
                out.merge(e.getKey(), 1, Integer::sum);
                most--;
                more = true;
            }
        }
        return out;
    }

    /** What the garrison stands before on the Party screen: its first Barracks, or the Hall while there is none. */
    static dev.primordia.neoforge.network.PartyPayload.Yard yard(MinecraftServer server, Town t) {
        return TownSavedData.get(server).buildings(t.id()).stream().filter(b -> b.kind() == TownBuilding.BARRACKS && b.done()).findFirst().map(b -> {
            BlockPos door = Arrivals.door(server, t, b);
            int half = dev.primordia.core.civ.CityPlan.PLOT / 2;
            return new dev.primordia.neoforge.network.PartyPayload.Yard(new BlockPos(t.hall().x() + b.plot().minX() + half, door.getY(), t.hall().z() + b.plot().minZ() + half), door);
        }).orElseGet(() -> new dev.primordia.neoforge.network.PartyPayload.Yard(TownRaids.hall(t), TownRaids.hall(t).offset(0, 0, 4)));
    }

    /** Where the {@code nth} who holds no post stands: in rows before the doors of the Barracks, or of the Hall while there is none. */
    static BlockPos rest(MinecraftServer server, Town t, int nth) {
        List<TownBuilding.Placed> barracks = new ArrayList<>(TownSavedData.get(server).buildings(t.id()).stream().filter(b -> b.kind() == TownBuilding.BARRACKS && b.done()).toList());
        BlockPos at = barracks.isEmpty() ? TownRaids.hall(t).offset(0, 0, 4) : Arrivals.door(server, t, barracks.get(nth % barracks.size()));
        int row = nth / Math.max(1, barracks.size());
        return at.offset(row % 4 * 2 - 3, 0, row / 4 * 2);
    }

    static void forget(MinecraftServer server, UUID town) {
        FELL.get().remove(town);
        Map<UUID, Out> here = STANDING.get().remove(town);
        if (here != null) here.values().forEach(o -> Armies.unmake(o.creature()));
    }
}
