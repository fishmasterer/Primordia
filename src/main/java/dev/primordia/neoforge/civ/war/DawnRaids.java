package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.DawnRaidRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.Dealings;
import dev.primordia.neoforge.civ.rival.Demands;
import dev.primordia.neoforge.civ.rival.RivalActs;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Optional;
import java.util.Random;
import java.util.UUID;

/**
 * Raids a town sends out (docs/dawn-raids.md, {@link DawnRaidRules}): ordered on the Atlas, and at the town's next dawn its garrison goes
 * and is back at once. The order is kept in the town's standing with the city, so it can be called off until then.
 */
public final class DawnRaids {
    private DawnRaids() {}

    /** Where a standing keeps the order. */
    private static final String ROUTE = "raid", ORDERED = "ordered";

    /** The city the town's garrison sets out for at dawn. */
    public static Optional<RivalCity> ordered(MinecraftServer server, UUID town) {
        RivalCityData data = RivalCityData.get(server);
        return data.atlas(town).stream().filter(id -> RivalCities.progress(server, id, town, ROUTE, ORDERED) > 0).findFirst().flatMap(data::get);
    }

    /** What a city's guards at home are worth now, in Guards: an army on the road can't help. */
    public static double guards(MinecraftServer server, RivalCity c) {
        return CityTroops.strength(server, c);
    }

    public static DawnRaidRules.Odds odds(MinecraftServer server, RivalCity c, Town t) {
        return DawnRaidRules.odds(Garrisons.strength(server, t.id()), guards(server, c));
    }

    /** Why the town can't raid this city; empty when it can. */
    public static Optional<Component> refusal(MinecraftServer server, RivalCity c, Town t) {
        if (!Dealings.fairGame(server, c) || Sieges.on(server, c.id()).isPresent()) return Optional.of(Notify.text("civ.dawn_raid.not_now", c.name()));
        if (Demands.leftBe(server, c.id(), t.id())) return Optional.of(Notify.text("civ.dealings.paid_you", c.name()));
        return Garrisons.guards(server, t.id()) == 0 ? Optional.of(Notify.text("civ.dawn_raid.no_troops", t.name())) : Optional.empty();
    }

    /** A member orders a raid on a city at dawn. Returns whether it is on. */
    public static boolean order(ServerPlayer p, RivalCity c, Town t) {
        return order(p, c, t, false);
    }

    /** The same; {@code ask} if a raid that starts a war is asked about first ({@link TownSides#attack}). */
    public static boolean order(ServerPlayer p, RivalCity c, Town t, boolean ask) {
        MinecraftServer server = p.server;
        if (ordered(server, t.id()).isPresent() || refusal(server, c, t).isPresent() || !Roles.check(p, t, TownRoles.Act.WAR_BANNER)
                || Dealings.treaty(server, c.id(), t.id()) && !Roles.check(p, t, TownRoles.Act.BESIEGE_FRIEND)) return false;
        if (!TownSides.attack(p, c, t, ask)) return false; // raiding a side at peace with the town is a war
        RivalCities.putProgress(server, c.id(), t.id(), ROUTE, ORDERED, 1);
        Notify.newsAll(server, RivalCities.members(server, t), Notify.Tone.NEWS, "civ.dawn_raid.ordered", t.name(), c.name());
        return true;
    }

    /** They stay at home after all. */
    public static boolean callOff(ServerPlayer p, RivalCity c, Town t) {
        if (RivalCities.progress(p.server, c.id(), t.id(), ROUTE, ORDERED) == 0 || !Roles.check(p, t, TownRoles.Act.WAR_BANNER)) return false;
        RivalCities.putProgress(p.server, c.id(), t.id(), ROUTE, ORDERED, 0);
        Notify.newsAll(p.server, RivalCities.members(p.server, t), Notify.Tone.NOTE, "civ.dawn_raid.off", t.name(), c.name());
        return true;
    }

    /** Dawn of a town's online day: its garrison goes where it was ordered to and is back at once. One that is fighting at home waits for the next. */
    public static void dawn(MinecraftServer server, Town t) {
        Optional<RivalCity> on = ordered(server, t.id());
        if (on.isEmpty() || GuardPosts.alarmed(server, t.id())) return;
        RivalCity c = on.get();
        List<UUID> members = RivalCities.members(server, t);
        RivalCities.putProgress(server, c.id(), t.id(), ROUTE, ORDERED, 0);
        Optional<Component> no = refusal(server, c, t);
        if (no.isPresent()) {
            Notify.newsAll(server, members, Notify.Tone.NOTE, "civ.dawn_raid.stayed", t.name(), no.get());
            return;
        }
        double ours = Garrisons.strength(server, t.id()), theirs = guards(server, c);
        DawnRaidRules.Odds odds = DawnRaidRules.odds(ours, theirs);
        List<RivalCity> friends = friends(server, c, t);
        List<Squad> fell = fell(server, c, DawnRaidRules.falls(ours, theirs, c.guards(WorldClock.day(server))));
        Garrisons.raid(server, t, theirs);
        RivalCities.attacked(server, c.id(), t.id());
        RivalCities.addRelation(server, c.id(), t.id(), -DawnRaidRules.CITY, "you raided it");
        dev.primordia.neoforge.civ.rival.TownNames.did(server, t.id(), dev.primordia.core.civ.rival.TownName.Deed.RAIDED_CITY);
        for (RivalCity f : friends) RivalCities.addRelation(server, f.id(), t.id(), -DawnRaidRules.FRIENDS, "you raided " + c.name());
        if (odds == DawnRaidRules.Odds.BEATEN) {
            Notify.eventAll(server, members, "town", "civ.dawn_raid.beaten", t.name(), c.name());
            return;
        }
        RivalCities.beaten(server, c.id());
        int captives = Captured.jailed(server, t, c.id(), fell);
        String loot = HeldCities.loot(server, c, t, DawnRaidRules.STOCK * odds.loot, DawnRaidRules.PURSE * odds.loot);
        Notify.eventAll(server, members, "town", "civ.dawn_raid.won", t.name(), c.name(), loot.isEmpty() ? "0" : loot, captives);
    }

    /** So many of a city's guards at home, whoever it happens to be, fall, dead or knocked out by the chance of their tier. Returns those who live, by squad. */
    private static List<Squad> fell(MinecraftServer server, RivalCity c, int n) {
        long today = WorldClock.day(server);
        List<Squad> up = new ArrayList<>(CityTroops.defenders(server, c, Integer.MAX_VALUE));
        Random luck = new Random(server.overworld().getRandom().nextLong());
        Collections.shuffle(up, luck);
        List<Squad> alive = new ArrayList<>();
        for (Squad s : up.subList(0, Math.min(n, up.size()))) {
            boolean dead = luck.nextDouble() < dev.primordia.core.civ.war.WoundTuning.now().diesAtHome(s.rank().tier(), false);
            CityTroops.fell(server, c.id(), s.id(), dead, today + 1);
            if (!dead) alive.add(s);
        }
        List<Squad> out = new ArrayList<>();
        for (Squad s : c.roster().garrison()) {
            int of = (int) alive.stream().filter(x -> x.id().equals(s.id())).count();
            if (of > 0) out.add(new Squad(s.id(), s.rank(), s.troop(), of, List.of(), s.species(), s.home(), 0, 0));
        }
        return out;
    }

    /** The cities on the town's Atlas that trade with this one, one for each nation. Those of its own nation think what it does ({@link dev.primordia.neoforge.civ.rival.Opinions}). */
    public static List<RivalCity> friends(MinecraftServer server, RivalCity c, Town t) {
        RivalCityData data = RivalCityData.get(server);
        List<UUID> partners = data.atlas(t.id()).stream().filter(id -> !id.equals(c.id()) && !data.existing(id, t.id()).map(CityStanding::holds).orElse(false)
                && RivalActs.Data.get(server).trades(c.id(), id)).toList();
        return dev.primordia.neoforge.civ.rival.Opinions.apiece(server, partners, c.id()).stream().map(data::get).flatMap(Optional::stream).toList();
    }
}
