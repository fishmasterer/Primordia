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

    /** Moves a member into the House on {@code plot}, or out of its home with "". False with no such member or House, or no room there. */
    public static boolean move(MinecraftServer server, UUID town, UUID member, String plot) {
        TribeSavedData data = TribeSavedData.get(server);
        Optional<Tribe> t = data.get(town).filter(x -> x.has(member));
        if (t.isEmpty()) return false;
        if (t.get().find(member).orElseThrow().home().equals(plot)) return true;
        if (!plot.isEmpty() && of(server, town).stream().noneMatch(h -> h.plot().equals(plot) && h.free() > 0)) return false;
        data.put(t.get().withHome(member, plot));
        return true;
    }
}
