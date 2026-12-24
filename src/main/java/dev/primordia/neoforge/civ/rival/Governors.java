package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.CityWays;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.rival.GovernorRules;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.neoforge.civ.TownSavedData;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * The governor of each won city (research 13.1): it holds the city's loyalty and works to the focus its holder sets
 * at the city's Hall (sneak-use to change it). Kept in the city's standing under "gov".
 */
public final class Governors {
    private Governors() {}

    static final String ROUTE = "gov", FOCUS = "focus", BUILDS = "builds";

    public static boolean governed(CityStanding s, long online) {
        return s.held().map(h -> GovernorRules.governed(h.kind(), online - h.since())).orElse(false);
    }

    public static GovernorRules.Focus focus(CityStanding s) {
        return GovernorRules.Focus.of(s.progress(ROUTE, FOCUS));
    }

    /** Whether the town lets this governor place buildings by itself, from the city's own stores. */
    public static boolean builds(CityStanding s) {
        return s.progress(ROUTE, BUILDS) > 0;
    }

    public static void setFocus(MinecraftServer server, UUID city, UUID town, GovernorRules.Focus f) {
        RivalCities.putProgress(server, city, town, ROUTE, FOCUS, f.saved());
    }

    /** Whether a Defend governor holds the city for its holder today. */
    public static boolean defends(MinecraftServer server, UUID city, Town holder) {
        long online = TownSavedData.get(server).onlineDays(holder.id());
        return RivalCityData.get(server).existing(city, holder.id())
                .map(s -> s.holds() && (GovernorRules.defends(focus(s), governed(s, online))
                        || CityPlanning.guarded(server, city)
                        || CityWays.defends(RivalCityData.get(server).get(city).map(RivalCity::trait).orElse(null)))).orElse(false);
    }

    // ---- a held city's ways ({@link CityWays}) -------------------------------------------------------------------

    /** Online days since the town last changed this city's ways; a large number if it never did. */
    public static long waysRested(CityStanding s, long online) {
        int day = s.progress(CityWays.ROUTE, CityWays.CHANGED);
        return day <= 0 ? CityWays.NEVER : online - (day - 1);
    }

    /** Why this player can't give the city these ways now, if anything. */
    public static java.util.Optional<CityWays.Refusal> waysRefusal(MinecraftServer server, UUID player, Town t, RivalCity c, RivalTrait to) {
        long online = TownSavedData.get(server).onlineDays(t.id());
        java.util.Optional<CityStanding> s = RivalCityData.get(server).existing(c.id(), t.id());
        java.util.Optional<CityStanding.Held> h = s.flatMap(CityStanding::held);
        return CityWays.refusal(h.map(CityStanding.Held::kind), h.map(CityStanding.Held::seat).orElse(false),
                dev.primordia.neoforge.civ.Roles.may(server, t, player, dev.primordia.core.civ.TownRoles.Act.LEAD), c.trait(), to,
                s.map(x -> governed(x, online)).orElse(false), dev.primordia.neoforge.civ.war.Sieges.on(server, c.id()).isPresent(),
                s.map(x -> waysRested(x, online)).orElse(0L), s.map(CityStanding::loyalty).orElse(0),
                TownSavedData.get(server).ledger(t.id()).amount(dev.primordia.core.sim.Resource.WEALTH), c.level());
    }

    /**
     * The town's leader gives a held city new ways: the wealth is spent, the city loses some loyalty at once, and
     * everyone in the town hears of it. The city's streets keep the look they were built in.
     */
    public static boolean changeWays(ServerPlayer p, UUID cityId, RivalTrait to) {
        MinecraftServer server = p.server;
        java.util.Optional<Town> town = RivalCities.townOf(server, p.getUUID());
        java.util.Optional<RivalCity> city = RivalCityData.get(server).get(cityId);
        if (town.isEmpty() || city.isEmpty()) return false;
        Town t = town.get();
        RivalCity c = city.get();
        long online = TownSavedData.get(server).onlineDays(t.id());
        java.util.Optional<CityWays.Refusal> no = waysRefusal(server, p.getUUID(), t, c, to);
        if (no.isPresent()) {
            long rested = RivalCityData.get(server).existing(cityId, t.id()).map(s -> waysRested(s, online)).orElse(0L);
            dev.primordia.neoforge.util.Notify.bar(p, Component.literal(CityWays.words(no.get(), c.name(), rested, c.level())).withStyle(ChatFormatting.RED));
            return false;
        }
        TownSavedData towns = TownSavedData.get(server);
        boolean free = CityWays.first(RivalCityData.get(server).existing(cityId, t.id()).map(s -> waysRested(s, online)).orElse(0L));
        if (!free) towns.putLedger(t.id(), towns.ledger(t.id()).spend(java.util.Map.of(dev.primordia.core.sim.Resource.WEALTH, (long) CityWays.cost(c.level()))));
        RivalTrait was = c.trait();
        RivalCityData.get(server).put(c.withTrait(to));
        CityStanding s = RivalCityData.get(server).existing(cityId, t.id()).orElseThrow();
        if (!free) RivalCities.setLoyalty(server, cityId, t.id(), Math.max(0, s.loyalty() - CityWays.LOYALTY_DIP), "its ways were changed");
        RivalCities.putProgress(server, cityId, t.id(), CityWays.ROUTE, CityWays.CHANGED, (int) online + 1);
        dev.primordia.neoforge.util.Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.governors.ways_changed",
                c.name(), was.displayName, to.displayName, CityWays.gives(to));
        return true;
    }

    /** One line on a held city's governor. */
    public static String line(CityStanding s, long online) {
        if (!s.holds()) return "";
        if (!governed(s, online)) {
            long left = s.held().get().since() + dev.primordia.core.civ.rival.RivalCityRules.UNREST_DAYS - online;
            return "No governor while it is in unrest (" + left + " more day" + (left == 1 ? "" : "s") + "): post 2 guards to hold it";
        }
        GovernorRules.Focus f = focus(s);
        return "Governor: " + f.displayName + " (" + f.does + "), +" + GovernorRules.keep(true) + " loyalty a day";
    }

    /** At a held city's Hall: the governor's line, and a sneak-use changes the focus. */
    static void hallUsed(ServerPlayer p, RivalCity c, Town t, CityStanding s, long online) {
        if (p.isShiftKeyDown() && governed(s, online)) {
            GovernorRules.Focus f = focus(s).next();
            setFocus(p.server, c.id(), t.id(), f);
            s = RivalCityData.get(p.server).existing(c.id(), t.id()).orElse(s);
        }
        dev.primordia.neoforge.util.Notify.news(p, Component.literal(line(s, online) + (governed(s, online) ? ". Sneak-use the Hall to change its focus." : "."))
                .withStyle(ChatFormatting.AQUA));
    }

    /** Moves a held city's governor to its next focus, if the town holds it and the governor is in place. */
    public static boolean cycleFocus(MinecraftServer server, UUID city, Town t) {
        long online = TownSavedData.get(server).onlineDays(t.id());
        java.util.Optional<CityStanding> s = RivalCityData.get(server).existing(city, t.id());
        if (s.isEmpty() || !s.get().holds() || !governed(s.get(), online)) return false;
        setFocus(server, city, t.id(), focus(s.get()).next());
        return true;
    }

    /** The Town Hall ledger: every city the town holds (research 13.1). */
    public static java.util.List<dev.primordia.neoforge.network.OpenTownHallPayload.Held> ledger(MinecraftServer server, Town t) {
        long online = TownSavedData.get(server).onlineDays(t.id());
        RivalCityData data = RivalCityData.get(server);
        var out = new java.util.ArrayList<dev.primordia.neoforge.network.OpenTownHallPayload.Held>();
        for (UUID id : data.citiesOf(t.id())) {
            var s = data.existing(id, t.id());
            var c = data.get(id);
            if (s.isEmpty() || c.isEmpty() || !s.get().holds()) continue;
            var h = s.get().held().get();
            String focus = governed(s.get(), online) ? focus(s.get()).displayName : "";
            out.add(new dev.primordia.neoforge.network.OpenTownHallPayload.Held(id.toString(), c.get().name(), h.kind().displayName,
                    c.get().level(), c.get().size().displayName, s.get().loyalty(), focus, note(server, c.get(), t, s.get(), online),
                    c.get().amount(dev.primordia.core.sim.Resource.MATERIALS), c.get().amount(dev.primordia.core.sim.Resource.WEALTH)));
        }
        return out;
    }

    /** What needs the town's attention in a held city, worst first; empty if nothing. */
    static String note(MinecraftServer server, RivalCity c, Town t, CityStanding s, long online) {
        if (dev.primordia.neoforge.civ.war.Sieges.on(server, c.id()).isPresent()) return "Under siege";
        var h = s.held().get();
        if (h.kind() == dev.primordia.core.civ.rival.HeldKind.OCCUPIED && !governed(s, online)) {
            long left = h.since() + dev.primordia.core.civ.rival.RivalCityRules.UNREST_DAYS - online;
            return "Unrest " + left + "d: post 2 guards";
        }
        if (h.kind() == dev.primordia.core.civ.rival.HeldKind.OCCUPIED && s.loyalty() < dev.primordia.core.civ.rival.RivalCityRules.REBEL_BELOW + 10)
            return "Near rebellion";
        return CityRequests.note(server, c, t).orElse("");
    }

    public static void forTestsHallUsed(ServerPlayer p, RivalCity c, Town t, long online) {
        RivalCityData.get(p.server).existing(c.id(), t.id()).ifPresent(s -> hallUsed(p, c, t, s, online));
    }
}
