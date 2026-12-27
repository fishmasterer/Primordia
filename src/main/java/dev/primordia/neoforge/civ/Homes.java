package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.neoforge.tribe.TribeSavedData;
import net.minecraft.server.MinecraftServer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Who lives in which of a town's Houses. A home is saved on the member ({@link TribeMember#home}) by the House's plot, which
 * stays the same when the House is raised or given another look. Members with no home sleep at the camp.
 */
public final class Homes {
    private Homes() {}

    /** A finished House, the citizens it has places for, and the members who live there. */
    public record House(TownBuilding.Placed building, int places, List<TribeMember> living) {
        public String plot() {
            return building.plot().key();
        }

        public int free() {
            return Math.max(0, places - living.size());
        }
    }

    /** The town's finished Houses, in the order they were placed. */
    public static List<House> of(MinecraftServer server, UUID town) {
        List<TribeMember> members = TribeSavedData.get(server).get(town).map(Tribe::members).orElse(List.of());
        return TownSavedData.get(server).buildings(town).stream().filter(b -> b.done() && b.kind() == TownBuilding.HOUSE)
                .map(b -> new House(b, TownEffects.citizens(b.level()), members.stream().filter(m -> m.home().equals(b.plot().key())).toList())).toList();
    }

    /**
     * Moves a member into the House on {@code plot}, or out of its home with "". In a full House the newest of the townsfolk who
     * live there makes place, and goes where the member lived. False with no such member or House, or nobody to make place.
     */
    public static boolean move(MinecraftServer server, UUID town, UUID member, String plot) {
        TribeSavedData data = TribeSavedData.get(server);
        Optional<Tribe> t = data.get(town).filter(x -> x.has(member));
        if (t.isEmpty()) return false;
        String was = t.get().find(member).orElseThrow().home();
        if (was.equals(plot)) return true;
        Tribe now = t.get();
        if (!plot.isEmpty()) {
            Optional<House> h = of(server, town).stream().filter(x -> x.plot().equals(plot)).findFirst();
            if (h.isEmpty()) return false;
            if (h.get().free() == 0) {
                Optional<TribeMember> out = h.get().living().stream().filter(TribeMember::newcomer).max(java.util.Comparator.comparingLong(TribeMember::joined));
                if (out.isEmpty()) return false;
                now = now.withHome(out.get().id(), was);
            }
        }
        data.put(now.withHome(member, plot));
        return true;
    }

    /** Moves everyone of one House into another, whose people, if any, take theirs. False when either is too small for that. */
    public static boolean swap(MinecraftServer server, UUID town, String from, String to) {
        List<House> houses = of(server, town);
        Optional<House> a = houses.stream().filter(h -> h.plot().equals(from)).findFirst(), b = houses.stream().filter(h -> h.plot().equals(to)).findFirst();
        if (a.isEmpty() || b.isEmpty() || a.get().living().size() > b.get().places() || b.get().living().size() > a.get().places()) return false;
        trade(server, town, from, to);
        return true;
    }

    /** Everyone who lives on one plot now lives on the other. */
    static void trade(MinecraftServer server, UUID town, String from, String to) {
        TribeSavedData data = TribeSavedData.get(server);
        Optional<Tribe> t = data.get(town);
        if (t.isEmpty()) return;
        Tribe after = t.get();
        for (TribeMember m : t.get().members()) {
            if (m.home().equals(from)) after = after.withHome(m.id(), to);
            if (m.home().equals(to)) after = after.withHome(m.id(), from);
        }
        if (after != t.get()) data.put(after);
    }
}
