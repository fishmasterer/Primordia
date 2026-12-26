package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.FamilyRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.family.Family;
import dev.primordia.core.civ.family.Street;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.network.TownCrewsPayload;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** What the Citizens page shows of a town's families: each House's, and the two at the gate. */
final class FamilyViews {
    private FamilyViews() {}

    static Optional<TownCrewsPayload.Family> home(MinecraftServer server, UUID town, Homes.House h) {
        Family f = Households.of(server, town).homes().get(h.plot());
        Optional<Town> t = TownSavedData.get(server).get(town);
        return f == null || t.isEmpty() ? Optional.empty() : Optional.of(view(server, t.get(), f, h.building().plot(), Family.helping(Households.inOrder(server, town).entrySet()).contains(h.plot())));
    }

    private static TownCrewsPayload.Family view(MinecraftServer server, Town t, Family f, CityPlan.Plot plot, boolean helps) {
        Street s = Households.street(server, t, plot, f.trade());
        return new TownCrewsPayload.Family(f.trade().job, f.step().id(), f.days(), f.wants().stream().map(w -> new TownCrewsPayload.Want(w.id(), w.met(s))).toList(),
                f.city().map(UUID::toString).orElse(""), helps);
    }

    static Optional<TownCrewsPayload.Gate> gate(MinecraftServer server, Tribe tribe) {
        Optional<Town> t = TownSavedData.get(server).get(tribe.id());
        Optional<Households.Gate> gate = Households.of(server, tribe.id()).gate();
        if (t.isEmpty() || gate.isEmpty()) return Optional.empty();
        Households.Gate g = gate.get();
        Optional<TownBuilding.Placed> house = TownSavedData.get(server).buildings(t.get().id()).stream().filter(b -> b.plot().key().equals(g.plot())).findFirst();
        if (house.isEmpty()) return Optional.empty();
        List<TownCrewsPayload.Waiting> two = g.families().stream()
                .map(f -> new TownCrewsPayload.Waiting(f.name().word(), f.name().nth(), view(server, t.get(), f, house.get().plot(), false))).toList();
        int free = Homes.of(server, tribe.id()).stream().filter(h -> h.plot().equals(g.plot())).mapToInt(Homes.House::free).sum();
        return Optional.of(new TownCrewsPayload.Gate(two, Math.min(FamilyRules.FAMILY, free), Families.left(server, tribe.id(), server.overworld().getGameTime()),
                g.picked(), Families.held(server, t.get()).orElse("")));
    }

    static List<TownCrewsPayload.Kind> kinds(MinecraftServer server, Tribe tribe) {
        Households.Of all = Households.of(server, tribe.id());
        Set<UUID> cities = new LinkedHashSet<>();
        all.homes().values().forEach(f -> f.city().ifPresent(cities::add));
        all.gate().ifPresent(g -> g.families().forEach(f -> f.city().ifPresent(cities::add)));
        List<TownCrewsPayload.Kind> out = new ArrayList<>();
        out.add(new TownCrewsPayload.Kind("", "", Tribes.body(server, tribe.id())));
        for (UUID c : cities)
            out.add(new TownCrewsPayload.Kind(c.toString(), RivalCityData.get(server).get(c).map(x -> x.name()).orElse(""), Families.body(server, c)));
        return out;
    }
}
