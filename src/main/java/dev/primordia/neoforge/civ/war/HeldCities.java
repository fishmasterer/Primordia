package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.CivTuning;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.civ.rival.RivalTrait;
import dev.primordia.core.civ.war.HeldRules;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.RosterRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.Roles;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.TownStores;
import dev.primordia.neoforge.civ.rival.Governors;
import dev.primordia.neoforge.civ.rival.Markets;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.CityTakenPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiFunction;

/**
 * The garrisons of the cities a town holds (docs/city-sheet.md, "A city you hold"). They are the city's own squads; the town pays them,
 * and whoever leads a party there moves troops to and from them on the Party screen. The rules are {@link HeldRules}.
 */
public final class HeldCities {
    private HeldCities() {}

    /** Kept with the town's standing there: the wage limit, one higher so that 0 is none; and the day it was taken and the day it is still to be decided what becomes of it, likewise. */
    private static final String ROUTE = "held", SPIRIT = "spirit", WAGES = "wages", TAKEN = "taken", SPOILS = "spoils", LED = "led", TOLD = "told";
    /** How far outside a city its troops can still be spoken to. */
    private static final int NEAR = 16;

    /** The city a player stands in with their party, if their town holds it and nobody besieges it. */
    static Optional<RivalCity> here(ServerPlayer p, Town t) {
        RivalCityData data = RivalCityData.get(p.server);
        String dim = p.level().dimension().location().toString();
        for (UUID id : data.citiesOf(t.id())) {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || !c.placed() || !c.dim().equals(dim) || RivalCities.holder(p.server, id).filter(t.id()::equals).isEmpty() || Sieges.on(p.server, id).isPresent()) continue;
            if (c.beyond(p.getX(), p.getZ()) > NEAR) continue;
            if (Armies.of(p).filter(a -> !a.town().equals(t.id()) || !Armies.within(a, dim, c.x(), c.z(), c.reach() + 2 * NEAR)).isEmpty()) return Optional.of(c);
        }
        return Optional.empty();
    }

    // ---- the garrison ------------------------------------------------------------------------------------------------

    /** A city's squads at home as one roster, with their wounds told in the town's days. */
    static Roster roster(MinecraftServer server, RivalCity c, UUID town) {
        long today = WorldClock.day(server), day = Garrisons.day(server, town);
        return dev.primordia.core.civ.rival.Garrisons.home(c).each(s -> moved(RivalArmies.trooped(server, c, s), today, day));
    }

    /** The city's garrison at home is this from now on. */
    static void put(MinecraftServer server, UUID city, UUID town, Roster roster) {
        long today = WorldClock.day(server), day = Garrisons.day(server, town);
        RivalCityData data = RivalCityData.get(server);
        data.get(city).ifPresent(c -> data.put(c.withGarrison(dev.primordia.core.civ.rival.Garrisons.of(c, roster.each(s -> moved(s, day, today)), today))));
    }

    /** A squad whose wounds were told by one calendar, told by another. */
    private static Squad moved(Squad s, long from, long to) {
        return s.withHurt(s.stillHurt(from).stream().map(d -> d - from + to).toList());
    }

    /** How many a city has room for, or more if they are there already. */
    static int most(RivalCity c) {
        return Math.max(c.guardsAtMost(), dev.primordia.core.civ.rival.Garrisons.home(c).size());
    }

    /** What these are worth as wages, which their city's limit is set in, whether or not a town pays any. */
    static int wages(Iterable<Squad> who) {
        int n = 0;
        for (Squad s : who) n += CivTuning.money(SquadRules.wage(s));
        return n;
    }

    /** What a town pays these at the next dawn. */
    static int due(Iterable<Squad> who) {
        int n = 0;
        for (Squad s : who) n += CivTuning.money(SquadRules.due(s));
        return n;
    }

    /** What the garrisons of the cities a town holds are paid at the next dawn. One that hasn't had its day's notice yet is paid a day later. */
    static int payroll(MinecraftServer server, Town t) {
        RivalCityData data = RivalCityData.get(server);
        int n = 0;
        for (UUID id : data.citiesOf(t.id())) {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || RivalCities.holder(server, id).filter(t.id()::equals).isEmpty() || RivalCities.progress(server, id, t.id(), ROUTE, TOLD) == 0) continue;
            n += due(c.roster().garrison());
        }
        return n;
    }

    // ---- the wage limit ----------------------------------------------------------------------------------------------

    static int limit(MinecraftServer server, RivalCity c, UUID town) {
        return HeldRules.limit(c.level(), RivalCities.progress(server, c.id(), town, ROUTE, WAGES) - 1);
    }

    static void limit(MinecraftServer server, RivalCity c, UUID town, int limit) {
        RivalCities.putProgress(server, c.id(), town, ROUTE, WAGES, limit + 1);
    }

    /** How many recruits a city may take on now: as many as it has room for, or in a held one as its governor may still pay. */
    static int hires(MinecraftServer server, RivalCity c, int room) {
        UUID holder = RivalCities.holder(server, c.id()).orElse(null);
        if (holder == null) return room;
        CityStanding s = RivalCityData.get(server).existing(c.id(), holder).orElse(null);
        if (s == null || !Governors.governed(s, TownSavedData.get(server).onlineDays(holder))) return 0;
        return HeldRules.hires(room, wages(c.roster().garrison()), limit(server, c, holder));
    }

    /** A town's online day: its fund pays the garrisons of its cities, stack by stack, and those who go without too long leave. */
    static void dawn(MinecraftServer server, Town t, BiFunction<Squad, int[], Squad> pay) {
        RivalCityData data = RivalCityData.get(server);
        for (UUID id : data.citiesOf(t.id())) {
            RivalCity c = data.get(id).orElse(null);
            if (c == null || RivalCities.holder(server, id).filter(t.id()::equals).isEmpty() || c.roster().garrison().isEmpty()) continue;
            int due = due(c.roster().garrison());
            if (due > 0 && RivalCities.progress(server, id, t.id(), ROUTE, TOLD) == 0) { // held since before garrisons were paid, or it joined of its own will: a day's notice
                RivalCities.putProgress(server, id, t.id(), ROUTE, TOLD, 1);
                Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.garrison.held_costs", c.name(), t.name(), Money.text(due));
                continue;
            }
            int[] went = {0, 0}; // without pay, and gone for it
            Roster was = new Roster(c.roster().garrison()), paid = was.each(s -> pay.apply(s, went));
            double spirit = RosterRules.dawn(RivalCities.progress(server, id, t.id(), ROUTE, SPIRIT) / -10.0, RosterRules.unpaid(was), RosterRules.unpaid(paid));
            RivalCities.putProgress(server, id, t.id(), ROUTE, SPIRIT, (int) Math.max(0, Math.round(spirit * -10)));
            List<Squad> now = Garrisons.stays(paid, spirit, new java.util.Random(server.overworld().getRandom().nextLong())).stacks();
            went[1] = paid.size() - now.stream().mapToInt(Squad::size).sum();
            if (!now.equals(c.roster().garrison())) data.put(c.withGarrison(now));
            if (went[1] > 0) Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.garrison.left", c.name(), went[1]);
            else if (went[0] > 0) Notify.eventAll(server, RivalCities.members(server, t), "town", "civ.garrison.unpaid", t.name(), went[0]);
        }
    }

    /** Whether a city can't rebel now: it is a castle, which has no people of its own to rise, its garrison is large enough, it is under siege, or somebody of the town that holds it is there. */
    public static boolean kept(MinecraftServer server, RivalCity c, Town t) {
        return c.castle() || c.guards(WorldClock.day(server)) >= HeldRules.needs(c.citizens()) || Sieges.on(server, c.id()).isPresent()
                || server.getPlayerList().getPlayers().stream().anyMatch(p -> RivalCities.members(server, t).contains(p.getUUID()) && here(p, t).filter(x -> x.id().equals(c.id())).isPresent());
    }

    // ---- a city that was just taken ----------------------------------------------------------------------------------

    /** A town has taken a city: until the next dawn its beaten troops can be made captives, and the town says what becomes of the city. */
    static void taken(MinecraftServer server, RivalCity c, Town t, @javax.annotation.Nullable UUID led) {
        int today = (int) WorldClock.day(server);
        RivalCities.putProgress(server, c.id(), t.id(), ROUTE, TAKEN, today + 1);
        RivalCities.putProgress(server, c.id(), t.id(), ROUTE, SPOILS, today + 1);
        RivalCities.putProgress(server, c.id(), t.id(), ROUTE, LED, led == null ? 0 : led.hashCode());
        RivalCities.putProgress(server, c.id(), t.id(), ROUTE, TOLD, 1);
        limit(server, c, t.id(), Math.max(HeldRules.limit(c.level(), -1), HeldRules.covering(wages(c.roster().garrison()))));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (here(p, t).filter(x -> x.id().equals(c.id())).isPresent()) ask(p, t);
    }

    /** Whether it is this player's to say what becomes of a city: they led the siege, or nobody knows who did, and nothing is said yet. */
    private static boolean says(ServerPlayer p, UUID city, Town t) {
        int led = RivalCities.progress(p.server, city, t.id(), ROUTE, LED);
        return RivalCities.progress(p.server, city, t.id(), ROUTE, SPOILS) == WorldClock.day(p.server) + 1 && (led == 0 || led == p.getUUID().hashCode());
    }

    static boolean beaten(MinecraftServer server, UUID city, UUID town) {
        return RivalCities.progress(server, city, town, ROUTE, TAKEN) == WorldClock.day(server) + 1;
    }

    /** What somebody who governs a town or a city it holds stands before: its Hall. Nothing for a player in another world, who can't see it. */
    public static Optional<dev.primordia.neoforge.network.PartyPayload.Yard> before(ServerPlayer p, Town t, UUID place) {
        MinecraftServer server = p.server;
        String here = p.level().dimension().location().toString();
        net.minecraft.core.BlockPos own = TownRaids.hall(t);
        if (place.equals(t.id())) return t.hall().dim().equals(here) ? Optional.of(new dev.primordia.neoforge.network.PartyPayload.Yard(own, own.offset(0, 0, 4))) : Optional.empty();
        return RivalCityData.get(server).get(place).filter(c -> c.dim().equals(here)).flatMap(HeldCities::hall);
    }

    private static Optional<dev.primordia.neoforge.network.PartyPayload.Yard> hall(RivalCity c) {
        if (c.castle()) return Optional.empty();
        net.minecraft.core.BlockPos in = new net.minecraft.core.BlockPos(c.x() + RivalCityLayout.CHIEF_HALL[0], c.y() + 1, c.z() + RivalCityLayout.CHIEF_HALL[1]);
        return Optional.of(new dev.primordia.neoforge.network.PartyPayload.Yard(in, in.south(3)));
    }

    /** Asks a player what becomes of the city they stand in, if that is still open and theirs to say. Returns whether it did. */
    static boolean ask(ServerPlayer p, Town t) {
        RivalCity c = here(p, t).orElse(null);
        if (c == null || !says(p, c.id(), t) || !Roles.may(p.server, t, p.getUUID(), TownRoles.Act.WAR_BANNER)) return false;
        Net.send(p, new CityTakenPayload(c.id(), c.name(), c.level(), Markets.purse(p.server, c), java.util.Arrays.stream(Resource.values()).map(r -> hidden(c) ? 0 : (int) Math.min(Integer.MAX_VALUE, c.amount(r))).toList(),
                dev.primordia.neoforge.civ.rival.Civilizations.chief(p.server, c), dev.primordia.neoforge.species.SpeciesRegistry.get(p.server).find(c.species()).map(x -> x.body()), Armies.seen(p), Garrisons.colour(p.server, t), hall(c), minds(p.server, t)));
        return true;
    }

    /** What a player decided; whatever it is, their party and the city's garrison come next. */
    public static void decide(ServerPlayer p, UUID city, HeldRules.Spoils how) {
        MinecraftServer server = p.server;
        Town t = RivalCities.townOf(server, p.getUUID()).orElse(null);
        RivalCity c = t == null ? null : here(p, t).filter(x -> x.id().equals(city)).orElse(null);
        if (c == null || !says(p, city, t) || !Roles.check(p, t, TownRoles.Act.WAR_BANNER)) return;
        RivalCities.putProgress(server, city, t.id(), ROUTE, SPOILS, 0);
        spoil(server, c, t, how);
        PartyOrders.open(p);
    }

    /** A Hermit city's stores are hidden: nobody finds them. */
    private static boolean hidden(RivalCity c) {
        return c.trait() == RivalTrait.HERMIT;
    }

    /** Takes a share of a city's stockpile and of its market keeper's purse to a town. Returns what that was, in words. */
    static String loot(MinecraftServer server, RivalCity c, Town t, double stock, double purse) {
        List<String> out = new java.util.ArrayList<>();
        for (Resource r : Resource.values()) {
            long take = hidden(c) ? 0 : RivalCities.takeStock(server, c.id(), r, (long) Math.floor(c.amount(r) * stock));
            if (take <= 0) continue;
            TownStores.add(server, t.id(), r, take, MoneyRules.LOOT);
            out.add(Sieges.amount(r, take));
        }
        int money = (int) Math.floor(Markets.purse(server, c) * purse);
        if (money > 0) {
            Markets.pay(server, c, -money);
            Money.earnFund(server, t.id(), money, MoneyRules.LOOT);
            out.add(Money.text(money).getString());
        }
        return String.join(", ", out);
    }

    /** What people say a town did. */
    private static dev.primordia.core.civ.rival.TownName.Deed deed(HeldRules.Spoils how) {
        return switch (how) {
            case MERCY -> dev.primordia.core.civ.rival.TownName.Deed.SPARED_CITY;
            case PILLAGE -> dev.primordia.core.civ.rival.TownName.Deed.PILLAGED;
            case DEVASTATE -> dev.primordia.core.civ.rival.TownName.Deed.DEVASTATED;
        };
    }

    /** Which heroes of a town can't bear each of the choices, so that nobody is surprised after it. */
    public static List<CityTakenPayload.Minds> minds(MinecraftServer server, Town t) {
        return java.util.Arrays.stream(HeldRules.Spoils.values()).map(how -> new CityTakenPayload.Minds(dev.primordia.neoforge.civ.hero.HeroHearts.minds(server, t.id(), deed(how), false),
                dev.primordia.neoforge.civ.hero.HeroHearts.minds(server, t.id(), deed(how), true))).toList();
    }

    private static void spoil(MinecraftServer server, RivalCity c, Town t, HeldRules.Spoils how) {
        String loot = loot(server, c, t, how.share, how.purse ? 1 : 0);
        dev.primordia.neoforge.civ.rival.TownNames.did(server, t.id(), deed(how));
        RivalCityData data = RivalCityData.get(server);
        if (how.loyalty != 0) data.existing(c.id(), t.id()).ifPresent(s -> RivalCities.setLoyalty(server, c.id(), t.id(), s.loyalty() + how.loyalty, how == HeldRules.Spoils.PILLAGE ? "you pillaged it" : "you devastated it"));
        if (how.relation != 0) RivalCities.addRelation(server, c.id(), t.id(), how.relation, how == HeldRules.Spoils.PILLAGE ? "you pillaged us" : "you devastated us");
        if (how.levels > 0) data.get(c.id()).ifPresent(x -> data.put(x.grown(Math.max(1, x.level() - how.levels), x.citizens(), x.buildings(), x.stock())));
        Sieges.tell(server, t, Notify.text("civ.taken." + how.key(), t.name(), c.name(), loot.isEmpty() ? "0" : loot).withStyle(ChatFormatting.GOLD));
    }

    // ---- for tests ---------------------------------------------------------------------------------------------------

    /** As if this player had led the siege that took the city, and as if the town held it since before garrisons were paid. */
    public static void forTestsLed(MinecraftServer server, UUID city, UUID town, UUID by) {
        RivalCities.putProgress(server, city, town, ROUTE, LED, by.hashCode());
        RivalCities.putProgress(server, city, town, ROUTE, TOLD, 0);
    }

    public static int forTestsLimit(MinecraftServer server, UUID city, UUID town) {
        return limit(server, RivalCityData.get(server).get(city).orElseThrow(), town);
    }

    public static void forTestsLimit(MinecraftServer server, UUID city, UUID town, int limit) {
        limit(server, RivalCityData.get(server).get(city).orElseThrow(), town, limit);
    }

    /** As if the player had picked this on the screen. Returns whether it was still theirs to pick. */
    public static boolean forTestsDecide(ServerPlayer p, UUID city, UUID town, HeldRules.Spoils how) {
        boolean open = RivalCities.progress(p.server, city, town, ROUTE, SPOILS) == WorldClock.day(p.server) + 1;
        decide(p, city, how);
        return open && RivalCities.progress(p.server, city, town, ROUTE, SPOILS) == 0;
    }
}
