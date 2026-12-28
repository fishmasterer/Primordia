package dev.primordia.neoforge.civ.road;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityGround;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.road.RouteLine;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.TradeDeals;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Rival cities building their own roads (roads design, step 5). A Merchant city's route to its partner city becomes a
 * real road from gate to gate, joining any road it comes within 32 blocks of; and a city that has signed a
 * Partnership with your town paves your road from its own end, so the two road heads meet. Their crews pave
 * {@link #PACE} columns a day at no cost to you, in their own street surface, and build their own bridges.
 */
public final class RivalRoads {
    private RivalRoads() {}

    /** Columns a city's crew paves a day. */
    public static final int PACE = 48;

    /** Off with rival cities' own building too: then no city changes a block. */
    static boolean enabled() {
        return Roads.enabled() && dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.RIVAL_CITY_BUILDS);
    }

    /** The day's work, as jobs: the Merchants' and partners' roads, then those of each civilization ({@link RealmRoads}). */
    public static void dawn(MinecraftServer server, List<Runnable> jobs) {
        jobs.add(() -> newDay(server));
        RealmRoads.dawn(server, jobs);
    }

    /** Whether it is the road of a Merchant city to its partner, which its traders pave themselves. */
    static boolean byTraders(MinecraftServer server, Roads.Road r) {
        return RivalActs.Data.get(server).partner(r.builder).filter(r.target::equals).isPresent();
    }

    /** The day's work: new rival roads are drawn and every rival road is paved on. */
    public static void newDay(MinecraftServer server) {
        if (!enabled()) return;
        RivalCityData cities = RivalCityData.get(server);
        Roads.Data d = Roads.Data.get(server);
        RivalActs.Data acts = RivalActs.Data.get(server);
        for (RivalCity c : cities.all()) {
            Optional<RivalCity> partner = acts.partner(c.id()).flatMap(cities::get);
            if (partner.isEmpty() || !c.placed() || !partner.get().placed() || !c.dim().equals(partner.get().dim())) continue;
            if (d.get(c.id(), partner.get().id()).isPresent() || d.get(partner.get().id(), c.id()).isPresent()) continue;
            draw(server, c, partner.get());
        }
        for (Town t : TownSavedData.get(server).all())
            for (Roads.Road r : d.of(t.id())) {
                if (r.finished || !r.line.usable() || d.get(r.target, t.id()).isPresent() || !TradeDeals.partnership(server, r.target, t.id())) continue;
                Optional<RivalCity> c = cities.get(r.target);
                if (c.isEmpty()) continue;
                d.put(c.get().id(), t.id(), r.line.reversed());
                Roads.tell(server, t, Notify.text("civ.roads.partner_paves", c.get().name()));
            }
        for (Roads.Road r : d.all()) {
            if (TownSavedData.get(server).get(r.builder).isPresent() || r.finished) continue;
            // A partner's half goes on only while the Partnership's route does.
            if (TownSavedData.get(server).get(r.target).isPresent() ? !(TradeDeals.partnership(server, r.builder, r.target)
                    && dev.primordia.neoforge.civ.rival.TradeRoutes.isOpen(server, r.builder, r.target)) : !byTraders(server, r) || !RealmRoads.goesOn(server, r)) continue;
            r.progress = Math.min(r.length(), r.progress + PACE);
        }
        d.setDirty();
    }

    /** Draws a Merchant's road: gate to gate, a straight line that joins the roads already there. */
    static Roads.Road draw(MinecraftServer server, RivalCity from, RivalCity to) {
        RouteLine.Point a = end(from, to.x(), to.z()), b = end(to, from.x(), from.z());
        List<RouteLine> existing = new ArrayList<>();
        for (Roads.Road r : Roads.Data.get(server).all()) existing.add(r.line);
        RouteLine line = new RouteLine(RouteLine.merge(RouteLine.straight(a, b), existing));
        return Roads.Data.get(server).put(from.id(), to.id(), line);
    }

    /** Where a road from a city to a place starts: outside its gate on that side. */
    static RouteLine.Point end(RivalCity c, int toX, int toZ) {
        if (!c.ground().planned() && !c.castle()) return RouteLine.gate(c.x(), c.z(), c.reach() + 2, toX, toZ);
        CityGround.Gate g = c.ground().gateTowards(toX - c.x(), toZ - c.z(), c.size());
        return new RouteLine.Point(c.x() + g.dx() + 3 * g.outX(), c.z() + g.dz() + 3 * g.outZ());
    }

    public static Roads.Road forTestsDraw(MinecraftServer server, RivalCity from, RivalCity to) {
        return draw(server, from, to);
    }
}
