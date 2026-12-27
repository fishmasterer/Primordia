package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.family.FamilyForce;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.LoyaltySource;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.neoforge.civ.FamilyMarket;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.civ.war.GuardPosts;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Taking families by force ({@link FamilyForce}, docs/town-families.md): a raid ordered on the Atlas, for which the town's squads
 * set out at its next dawn, and families resettled from a city a siege has just won. The order is kept in the town's standing
 * with the city, so it can be called off until then.
 */
public final class FamilyRaids {
    private FamilyRaids() {}

    /** Where a standing keeps the order, and how many families were resettled since the city was won. */
    private static final String ROUTE = "raid", ORDERED = "ordered", FORCE = "force", RESETTLED = "resettled", UNREST = "unrestUntil";

    // ---- a raid -----------------------------------------------------------------------------------------------------

    /** The city the town's squads set out for at dawn. */
    public static Optional<RivalCity> ordered(MinecraftServer server, UUID town) {
        RivalCityData data = RivalCityData.get(server);
        return data.atlas(town).stream().filter(id -> RivalCities.progress(server, id, town, ROUTE, ORDERED) > 0).findFirst().flatMap(data::get);
    }

    /** What a city's guards are worth now, in Guards. */
    public static double guards(MinecraftServer server, RivalCity c) {
        return SquadRules.strength(c.roster().garrison(), WorldClock.day(server));
    }

    static FamilyForce.Odds odds(MinecraftServer server, RivalCity c, Town t) {
        return FamilyForce.odds(Garrisons.party(server, t).strength(), guards(server, c));
    }

    /** Why the town's squads can't raid this city; empty when they can. */
    public static Optional<Component> refusal(MinecraftServer server, RivalCity c, Town t) {
        if (!FamilyMarket.open(server, c)) return Optional.of(Notify.text("civ.families.none", c.name()));
        if (!Dealings.fairGame(server, c) || Sieges.on(server, c.id()).isPresent()) return Optional.of(Notify.text("civ.family_raid.not_now", c.name()));
        if (FamilyForce.spare(c.citizens()) == 0) return Optional.of(Notify.text("civ.family_raid.too_few", c.name()));
        if (FamilyMarket.room(server, t) == 0) return Optional.of(Notify.text("civ.families.full", t.name()));
        return Garrisons.party(server, t).fit() == 0 ? Optional.of(Notify.text("civ.family_raid.no_squads", t.name())) : Optional.empty();
    }

    /** A member orders the squads to raid a city at dawn. Returns whether they will. */
    public static boolean order(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        if (ordered(server, t.id()).isPresent() || refusal(server, c, t).isPresent() || !Roles.check(p, t, TownRoles.Act.WAR_BANNER)
                || Dealings.treaty(server, c.id(), t.id()) && !Roles.check(p, t, TownRoles.Act.BESIEGE_FRIEND)) return false;
        RivalCities.putProgress(server, c.id(), t.id(), ROUTE, ORDERED, 1);
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.family_raid.ordered", t.name(), c.name());
        return true;
    }

    /** They stay at home after all. */
    public static boolean callOff(ServerPlayer p, RivalCity c, Town t) {
        if (RivalCities.progress(p.server, c.id(), t.id(), ROUTE, ORDERED) == 0 || !Roles.check(p, t, TownRoles.Act.WAR_BANNER)) return false;
        RivalCities.putProgress(p.server, c.id(), t.id(), ROUTE, ORDERED, 0);
        Notify.newsAll(p.server, RivalCities.members(p.server, t), Notify.Tone.NOTE, "civ.family_raid.off", t.name(), c.name());
        return true;
    }

    /** Dawn of a town's online day: its squads go where they were ordered to and are back at once. One that is fighting at home waits for the next. */
    public static void dawn(MinecraftServer server, Town t) {
        Optional<RivalCity> on = ordered(server, t.id());
        if (on.isEmpty() || GuardPosts.alarmed(server, t.id())) return;
        RivalCity c = on.get();
        List<UUID> members = RivalCities.members(server, t);
        RivalCities.putProgress(server, c.id(), t.id(), ROUTE, ORDERED, 0);
        Optional<Component> no = refusal(server, c, t);
        if (no.isPresent()) {
            Notify.newsAll(server, members, Notify.Tone.NOTE, "civ.family_raid.stayed", t.name(), no.get());
            return;
        }
        long today = WorldClock.day(server);
        FamilyForce.Odds odds = odds(server, c, t);
        List<RivalCity> friends = friends(server, c, t);
        Garrisons.raid(server, t, guards(server, c));
        RivalCities.attacked(server, c.id(), t.id());
        RivalCities.addRelation(server, c.id(), t.id(), -FamilyForce.CITY, "you raided it for families");
        for (RivalCity f : friends) RivalCities.addRelation(server, f.id(), t.id(), -FamilyForce.FRIENDS, "you raided " + c.name());
        int n = Math.min(Math.min(odds.families, FamilyForce.spare(c.citizens())), FamilyMarket.room(server, t));
        if (n == 0) {
            Notify.eventAll(server, members, "town", "civ.family_raid.beaten", t.name(), c.name());
            return;
        }
        int up = c.guards(today);
        RivalCities.defeated(server, c.id(), c.guardsAtMost() - up + (up + 1) / 2, today + FamilyForce.GUARDS_DOWN);
        take(server, c, t, n);
        Notify.eventAll(server, members, "town", n == 1 ? "civ.family_raid.won" : "civ.family_raid.won_two", t.name(), c.name());
    }

    /** The cities on the town's Atlas that stand by this one: under one ruler with it, or trading with it. */
    static List<RivalCity> friends(MinecraftServer server, RivalCity c, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<RivalCity> out = new ArrayList<>();
        for (UUID id : data.atlas(t.id())) {
            if (id.equals(c.id()) || data.existing(id, t.id()).map(CityStanding::holds).orElse(false)) continue;
            if (Civilizations.together(server, c.id(), id) || RivalActs.Data.get(server).trades(c.id(), id)) data.get(id).ifPresent(out::add);
        }
        return out;
    }

    /** So many of its families are led away, and it has as many citizens fewer. */
    private static void take(MinecraftServer server, RivalCity c, Town t, int n) {
        RivalCityData data = RivalCityData.get(server);
        data.get(c.id()).ifPresent(now -> data.put(now.grown(now.level(), now.citizens() - n * FamilyForce.CITIZENS, now.buildings(), now.stock())));
        for (int i = 0; i < n; i++) FamilyMarket.taken(server, c, t);
    }

    /** One that was taken by force has run home. */
    public static void ranHome(MinecraftServer server, UUID city) {
        RivalCityData data = RivalCityData.get(server);
        data.get(city).ifPresent(c -> data.put(c.grown(c.level(), c.citizens() + FamilyForce.CITIZENS, c.buildings(), c.stock())));
    }

    // ---- resettling -------------------------------------------------------------------------------------------------

    /** How many more families the town may lead away from a city it has just won by siege: while it is in unrest. */
    public static int resettles(MinecraftServer server, RivalCity c, Town t) {
        Optional<CityStanding> s = RivalCityData.get(server).existing(c.id(), t.id());
        if (s.flatMap(CityStanding::held).filter(h -> h.kind() == HeldKind.OCCUPIED).isEmpty() || !FamilyMarket.open(server, c)
                || TownSavedData.get(server).onlineDays(t.id()) >= s.get().progress(FORCE, UNREST)) return 0;
        return FamilyForce.resettles(c.citizens(), s.get().progress(FORCE, RESETTLED));
    }

    /** Leads one family of a city the town has just won to an empty House. */
    public static boolean resettle(ServerPlayer p, RivalCity c, Town t) {
        MinecraftServer server = p.server;
        if (resettles(server, c, t) == 0 || FamilyMarket.room(server, t) == 0 || !Dealings.may(p, t)) return false;
        RivalCities.putProgress(server, c.id(), t.id(), FORCE, RESETTLED, RivalCities.progress(server, c.id(), t.id(), FORCE, RESETTLED) + 1);
        take(server, c, t, 1);
        RivalCities.addLoyalty(server, c.id(), t.id(), -FamilyForce.LOYALTY, LoyaltySource.REBELLION, false);
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.family_raid.resettled", c.name(), t.name(), FamilyForce.LOYALTY);
        return true;
    }

    /** The city was won again: what was taken from it before no longer counts. */
    public static void won(MinecraftServer server, UUID city, UUID town) {
        RivalCities.putProgress(server, city, town, FORCE, RESETTLED, 0);
    }
}
