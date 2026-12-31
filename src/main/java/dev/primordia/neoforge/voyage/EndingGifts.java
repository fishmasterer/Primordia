package dev.primordia.neoforge.voyage;

import dev.primordia.core.civ.Ending;
import dev.primordia.core.civ.SpireRules;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.civ.Endings;
import dev.primordia.neoforge.civ.Spire;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.act.GrandActs;
import dev.primordia.neoforge.civ.rival.CityLooks;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** What the way a town ended its Civilization stage gives its Voyage ({@link dev.primordia.core.voyage.EndingGifts}). What was given is kept with the ending ({@link Spire.Gifts}). */
public final class EndingGifts {
    private EndingGifts() {}

    private static final String IRON = "minecraft:iron_block", OBSIDIAN = "minecraft:obsidian";
    /** What the Launch Pad's recipe takes of the two. */
    private static final int PAD_IRON = 2, PAD_OBSIDIAN = 5;

    /** Every town's cities send their goods to its Launch Pad, once it has one. */
    public static void dawn(MinecraftServer server) {
        for (Town t : TownSavedData.get(server).all()) dawn(server, t);
    }

    private static void dawn(MinecraftServer server, Town t) {
        Voyage.Data d = Voyage.Data.get(server);
        Optional<Ending> how = Endings.of(server, t.id());
        if (how.isEmpty() || d.pad(t.id()).isEmpty()) return;
        boolean old = Endings.old(server, t.id());
        Spire.Gifts g = Spire.Data.get(server).gifts(t.id());
        if (!old && how.get() == Ending.LAST_ACT) {
            pad(server, t); // one that stood before there were gifts
            if (g.taken().isEmpty()) g.take(tookThen(server, t));
        }
        int lying = d.depot(t.id()).values().stream().mapToInt(Integer::intValue).sum(), sent = 0;
        for (Spire.Banner b : Spire.banners(server, t)) {
            boolean held = b.hook() == SpireRules.Hook.OWN;
            if (!held && (b.hook() != SpireRules.Hook.ALLIED || how.get() != Ending.UNION)) continue;
            Optional<RivalCity> c = RivalCityData.get(server).get(b.city());
            if (c.isEmpty()) continue;
            boolean taken = g.taken().contains(b.city());
            int n = dev.primordia.core.voyage.EndingGifts.fits(dev.primordia.core.voyage.EndingGifts.items(old, held, taken, taken && !CityLooks.ruins(server, b.city()).isEmpty()), sent, lying + sent, Outposts.DEPOT_CAP);
            if (n <= 0) continue;
            d.addDepot(t.id(), c.get().speciality(), n);
            sent += n;
        }
        if (sent > 0) Notify.chatAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "voyage.ending_gifts.sent", sent);
    }

    /** What the last act of a town took that ended its stage before that was kept. */
    private static java.util.Set<UUID> tookThen(MinecraftServer server, Town t) {
        java.util.Map<UUID, Long> since = new java.util.HashMap<>();
        GrandActs.of(server, t.id()).last().map(u -> u.act().route.wins).ifPresent(won -> {
            for (Spire.Banner b : Spire.banners(server, t))
                RivalCityData.get(server).existing(b.city(), t.id()).flatMap(dev.primordia.core.civ.rival.CityStanding::held).filter(h -> h.kind() == won)
                        .ifPresent(h -> since.put(b.city(), h.since()));
        });
        return dev.primordia.core.voyage.EndingGifts.together(since);
    }

    /** A Launch Pad stands: after a last act half of its iron and obsidian comes back, the first time. */
    static void pad(MinecraftServer server, Town t) {
        Spire.Gifts g = Spire.Data.get(server).gifts(t.id());
        if (g.padPaid() || !ended(server, t.id(), Ending.LAST_ACT)) return;
        Voyage.Data d = Voyage.Data.get(server);
        int iron = dev.primordia.core.voyage.EndingGifts.back(PAD_IRON), obsidian = dev.primordia.core.voyage.EndingGifts.back(PAD_OBSIDIAN);
        d.addDepot(t.id(), IRON, iron);
        d.addDepot(t.id(), OBSIDIAN, obsidian);
        g.payPad();
        Notify.chatAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "voyage.ending_gifts.pad", iron, obsidian);
    }

    /** A town meets an empire: whether it is the first one ever to hear of its union, which thinks far better of it for that. Once. */
    static boolean met(ServerPlayer p, UUID town) {
        Spire.Gifts g = Spire.Data.get(p.server).gifts(town);
        if (g.welcomed() || !united(p.server, town)) return false;
        g.welcome();
        Notify.news(p, Notify.Tone.NEWS, "voyage.ending_gifts.welcome");
        return true;
    }

    /**
     * A pilot came out at another star: after a union an ally's ship is beside them, on their first flights. A route of several hops is one flight.
     * @param home whether this is the star they come from
     * @param last whether their route ends here
     */
    public static void flies(ServerPlayer p, ShipEntity ship, boolean home, boolean last) {
        Optional<Town> t = Voyage.town(p);
        if (t.isEmpty() || !ended(p.server, t.get().id(), Ending.UNION)) return;
        Spire.Gifts g = Spire.Data.get(p.server).gifts(t.get().id());
        int flown = g.flown(p.getUUID());
        if (!dev.primordia.core.voyage.EndingGifts.along(Ending.UNION, flown, home)) return;
        List<RivalCity> allies = Spire.banners(p.server, t.get()).stream().filter(b -> b.hook() == SpireRules.Hook.ALLIED).map(b -> RivalCityData.get(p.server).get(b.city())).flatMap(Optional::stream).toList();
        if (allies.isEmpty()) return;
        RivalCity ally = allies.get(flown % allies.size());
        if (!EmpireShips.along(p, ship, dev.primordia.core.voyage.EndingGifts.STAYS_SECONDS * 20, Notify.text("voyage.ending_gifts.ship", ally.name()), ally.colour()) || !last) return;
        g.fly(p.getUUID());
        int left = dev.primordia.core.voyage.EndingGifts.FLIGHTS - flown - 1;
        Notify.bar(p, Notify.Tone.NOTE, left > 0 ? "voyage.ending_gifts.along" : "voyage.ending_gifts.along_last", ally.name(), left);
    }

    /** As if a Launch Pad had just been set down. */
    public static void forTestsPad(MinecraftServer server, Town t) { pad(server, t); }

    /** Takes a town's pad away, and all that lies at it. */
    public static void forTestsClear(MinecraftServer server, UUID town) {
        Voyage.Data d = Voyage.Data.get(server);
        d.clearPad(town);
        java.util.Map.copyOf(d.depot(town)).forEach((item, n) -> d.addDepot(town, item, -n));
    }

    /** Whether a town's Civilization stage ended in a union. */
    static boolean united(MinecraftServer server, UUID town) { return ended(server, town, Ending.UNION); }

    private static boolean ended(MinecraftServer server, UUID town, Ending how) { return !Endings.old(server, town) && Endings.of(server, town).filter(e -> e == how).isPresent(); }
}
