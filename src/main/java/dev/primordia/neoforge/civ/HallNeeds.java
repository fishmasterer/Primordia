package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.folk.Newcomers;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.OpenTownHallPayload;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;

/**
 * The Town page's "Needs you" list (Town Hall design, step 3): one line for each thing to fix, each naming the page that
 * fixes it, so the Hall answers "what do I do next". A new town's first days start with four welcome lines that point at
 * its pages; the screen drops each once its page has been opened.
 */
public final class HallNeeds {
    private HallNeeds() {}

    /** At most this many lines, the most pressing first. */
    public static final int MAX = 6;
    /** Days after founding that the welcome lines show. */
    static final int WELCOME_DAYS = 3;
    /** The page of the line that asks whether the citizens may level a town that stood before they could. */
    public static final String RESHAPE = "reshape";
    /** Jobs whose empty seat is worth a line: without them the town stalls, goes undefended or has nobody to entertain it. */
    static final List<String> MISSED = List.of(Roles.BUILDER, Roles.GUARD, JobCatalogue.CRIER);

    public static List<String> of(ServerPlayer p, Town town, List<OpenTownHallPayload.Check> bell, List<OpenTownHallPayload.Check> growth,
                           int offers, OpenTownHallPayload.Mood mood) {
        List<String> out = new ArrayList<>();
        if (WorldClock.day(p.server) - town.foundedDay() < WELCOME_DAYS)
            for (String[] w : new String[][]{{HallDoors.CITIZENS, "people"}, {HallDoors.JOBS, "jobs"}, {HallDoors.NEST, "creatures"}, {HallDoors.PLANNER, "plan"}})
                out.add(line(w[0], "town.needs.welcome." + w[1], ""));
        TownDressLayer.blocked(town.id()).ifPresent(b -> out.add(line(HallDoors.OVERVIEW, "town.needs.hall_" + b.why().id,
                (b.what().isEmpty() ? "" : b.what() + " ") + b.at().getX() + " " + b.at().getY() + " " + b.at().getZ())));
        TownGroundLayer.progress(p.server, town).ifPresent(done -> out.add(line(HallDoors.OVERVIEW, "town.needs.ground", done + "%")));
        if (TownGroundLayer.offered(p.server, town)) out.add(line(RESHAPE, "town.needs.reshape", ""));
        TownDressLayer.rising(town.id()).ifPresent(up -> out.add(line(HallDoors.OVERVIEW, "town.needs.hall_rising", up + "%")));
        if (!bell.isEmpty() && bell.stream().allMatch(OpenTownHallPayload.Check::met)) out.add(line(HallDoors.OVERVIEW, "town.needs.bell", ""));
        if (mood.unrest().equals("protest") || mood.unrest().equals("riot")) out.add(line(HallDoors.MOOD, "town.needs." + mood.unrest(), ""));
        int unpaid = Garrisons.unpaid(p.server, town.id()), ready = Garrisons.ready(p.server, town.id());
        if (unpaid > 0) out.add(line(HallDoors.ARMY, "town.needs.unpaid", String.valueOf(unpaid)));
        if (ready > 0) out.add(line(HallDoors.ARMY, "town.needs.upgrade", String.valueOf(ready)));
        int room = Garrisons.room(p.server, town.id());
        if (room > 0) out.add(line(HallDoors.ARMY, "town.needs.room", String.valueOf(room)));
        TribeSavedData.get(p.server).get(town.id()).ifPresent(t -> {
            var tabs = Tribes.tabs(p, t);
            String pulling = tabs.needs().pulling();
            if (!pulling.isEmpty()) out.add(line(HallDoors.JOBS, "jobs.pulling." + pulling, String.valueOf(tabs.needs().hands())));
            for (var r : tabs.roles())
                if (r.unlocked() && r.count() == 0 && r.target() > 0 && MISSED.contains(r.role())) out.add(line(HallDoors.JOBS, "jobs.missing." + r.role(), ""));
        });
        Arrivals.stop(p.server, town).filter(s -> s != Newcomers.Stop.OFF).ifPresent(s -> out.add(line(s == Newcomers.Stop.MOOD ? HallDoors.MOOD : s == Newcomers.Stop.HOUSES || s == Newcomers.Stop.FULL ? HallDoors.PLANNER : HallDoors.CITIZENS, "town.needs.nobody." + s.id(), "")));
        if (offers > 0) out.add(line(HallDoors.OFFERS, "town.needs.offers", String.valueOf(offers)));
        growth.stream().filter(c -> !c.met()).findFirst().ifPresent(c -> out.add(line(HallDoors.PLANNER, "town.needs.grow", c.label())));
        return out.size() > MAX + 4 ? List.copyOf(out.subList(0, MAX + 4)) : out;
    }

    private static String line(String page, String key, String arg) {
        return page + "|" + key + "|" + arg;
    }
}
