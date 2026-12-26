package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.family.Family;
import dev.primordia.core.civ.family.Favour;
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

/** What the Citizens page shows of a town's families: each House's. */
final class FamilyViews {
    private FamilyViews() {}

    static Optional<TownCrewsPayload.Family> home(MinecraftServer server, UUID town, Homes.House h) {
        Family f = Households.of(server, town).homes().get(h.plot());
        Optional<Town> t = TownSavedData.get(server).get(town);
        return f == null || t.isEmpty() ? Optional.empty() : Optional.of(view(server, t.get(), f, h.building().plot(), Family.helping(Households.inOrder(server, town).entrySet()).contains(h.plot())));
    }

    /** Its days towards the next step; a day it is spared counts as done. */
    private static int days(MinecraftServer server, Town t, Family f, CityPlan.Plot plot) {
        return f.step().next() == f.step() ? f.days() : Math.min(f.daysToNext(), f.days() + WardLife.sooner(server, t, plot) * (f.unwilling() ? Family.SLOWER : 1));
    }

    private static TownCrewsPayload.Family view(MinecraftServer server, Town t, Family f, CityPlan.Plot plot, boolean helps) {
        Street s = Households.street(server, t, plot, f.trade());
        return new TownCrewsPayload.Family(f.trade().job, new TownCrewsPayload.Stand(f.step().id(), days(server, t, f, plot), helps, f.owed(), f.unwilling()), f.wants().stream().map(w -> new TownCrewsPayload.Want(w.id(), w.met(s))).toList(),
                f.city().map(UUID::toString).orElse(""), f.ask().map(a -> new TownCrewsPayload.Ask(a.kind().id(), Favour.DAYS - a.days(), a.crew())));
    }

    static List<TownCrewsPayload.Kind> kinds(MinecraftServer server, Tribe tribe) {
        Households.Of all = Households.of(server, tribe.id());
        Set<UUID> cities = new LinkedHashSet<>();
        all.homes().values().forEach(f -> f.city().ifPresent(cities::add));
        List<TownCrewsPayload.Kind> out = new ArrayList<>();
        out.add(new TownCrewsPayload.Kind("", "", Tribes.body(server, tribe.id())));
        for (UUID c : cities)
            out.add(new TownCrewsPayload.Kind(c.toString(), RivalCityData.get(server).get(c).map(x -> x.name()).orElse(""), Families.body(server, c)));
        return out;
    }
}
