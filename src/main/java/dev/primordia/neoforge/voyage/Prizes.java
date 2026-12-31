package dev.primordia.neoforge.voyage;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.EmpireDeeds;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.VoidRules;
import dev.primordia.core.voyage.fight.AdriftRules;
import dev.primordia.core.voyage.fight.DropRules;
import dev.primordia.core.voyage.fight.PrizeRules;
import dev.primordia.core.voyage.fight.ShipKind;
import dev.primordia.core.voyage.ship.Makers;
import dev.primordia.core.voyage.ship.ModuleVariant;
import dev.primordia.core.voyage.ship.Modules;
import dev.primordia.core.voyage.ship.ShipClass;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.core.voyage.ship.Yards;
import dev.primordia.core.civ.Town;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * What taking a ship by boarding gives (boarding design 6 and 7, {@link PrizeRules}). Its strongbox is split evenly
 * between everyone who was aboard when its captain yielded, its whole cargo is theirs, and it counts as a ship beaten. The ship itself lies there
 * as a hulk ({@link Hulks}) to sell, keep or strip. The money for one sold is split the same way, online or not. Nothing
 * here is saved but the two marks for being told once: what a town sold lately is forgotten when the server stops.
 */
public final class Prizes {
    private Prizes() {}

    /** Marks among a player's finds: the first adrift ship they were told of, and the first they took. */
    private static final String MET = "board:met", FIRST = "board:first";
    /** The purse reasons. */
    public static final String STRONGBOX = "strongbox", SOLD = "prize";

    /**
     * A ship that was taken, for as long as it lies there.
     *
     * @param owner whose it was: an empire's id, or "" for Corsairs
     * @param hull  the share of its hull it had left
     * @param party everyone who was aboard when its captain yielded
     */
    record Prize(String owner, ShipClass size, double hull, List<UUID> party) {}

    /** Who would buy one and for how much; {@code empire} is "" for the scrappers. */
    record Offer(String empire, int price) {}

    /** The days each town sold prizes on, and the day each yard last bought one of it, by town and empire. */
    private static final ServerScoped<Map<String, List<Long>>> sold = ServerScoped.of(HashMap::new); // memory-only: Docking saves nothing; a stop forgets a glut
    private static final ServerScoped<Map<String, Long>> bought = ServerScoped.of(HashMap::new); // memory-only: one a day

    // ---- the first one ---------------------------------------------------------------------------------------

    /** Once a second for a player: beside their first ship that can be boarded they are told how, by what their own ship can do, and what for. */
    static void meets(ServerPlayer p) {
        Voyage.Data d = Voyage.Data.get(p.server);
        if (!(p.level() instanceof ServerLevel level) || Interiors.is(level) || d.drives(p.getUUID()).contains(MET)) return;
        boolean near = !level.getEntitiesOfClass(Voids.CorsairEntity.class, p.getBoundingBox().inflate(MEETS),
                c -> Boarding.boardable(c) && !Boarding.boarded(c) && Boarding.openRefusal(p, c, dev.primordia.core.voyage.fight.BoardRules.Way.COLLAR).isEmpty()).isEmpty();
        if (!near) return;
        d.addDrive(p.getUUID(), MET);
        boolean collar = Jumps.piloting(p).filter(Boarding::hasCollar).isPresent();
        Notify.chat(p, Notify.Tone.NEWS, collar ? "voyage.prize.meet_collar" : "voyage.prize.meet_hand");
        Notify.chat(p, Notify.Tone.NOTE, "voyage.prize.meet_why");
    }

    /** How near a ship that can be boarded is when they are told. */
    private static final double MEETS = AdriftRules.TERMS_RANGE;

    // ---- it is taken -----------------------------------------------------------------------------------------

    /** The captain has yielded: everything but the ship itself is given out. */
    static Prize taken(ServerLevel level, Voids.CorsairEntity ship, UUID leader, Collection<UUID> aboard) {
        MinecraftServer server = level.getServer();
        List<UUID> party = List.copyOf(aboard);
        boolean gloam = ship.design().name().equals(Yards.GLOAM_RAIDER);
        String owner = !ship.empire().isEmpty() ? ship.empire() : gloam ? Empires.core().map(Map.Entry::getKey).orElse("") : "";
        Prize prize = new Prize(owner, ship.kind().shipClass, ship.getHealth() / Math.max(1, ship.getMaxHealth()), party);

        if (ship.duty == Voids.CorsairEntity.Duty.INTERCEPT && core(owner) && town(server, leader) instanceof UUID t) GloamStops.taken(server, level, ship.position(), t);
        int box = DropRules.strongbox(ship.step(), Voids.random(level));
        share(server, party, box, STRONGBOX, "voyage.prize.strongbox");
        UUID town = town(server, leader);
        for (var e : VoidRules.corsairLoot(Voids.random(level)).entrySet()) ColonyThreats.dropCase(level, ship.position(), Voids.stack(e.getKey(), 1).getItem(), e.getValue(), town);
        if (ship.carry > 0 && ship.carryItem != null) ColonyThreats.dropCase(level, ship.position(), ship.carryItem, ship.carry, ship.caseTown); // stolen goods go to whoever they were stolen from first
        boolean loaded = ship.carry > 0;
        ship.carry = 0;

        List<ServerPlayer> here = party.stream().map(server.getPlayerList()::getPlayer).filter(java.util.Objects::nonNull).toList();
        for (ServerPlayer p : here) {
            if (ship.corsair()) NeoForge.EVENT_BUS.post(new DeedEvent(p, DeedEvent.CORSAIR_BEATEN, ""));
            Shelves.beat(p, ship, ship.corsair() ? "" : ship.empire());
            if (ship.corsair()) Voids.downed(p);
            if (loaded) FightLessons.done(p, FightLessons.Lesson.RAID);
        }
        if (ship.corsair()) {
            // Whoever wants the pirates at a star gone counts one that was taken twice.
            Set<UUID> told = new HashSet<>();
            for (ServerPlayer p : here) if (town(server, p.getUUID()) instanceof UUID t && told.add(t)) star(server, level, ship.position()).ifPresent(s -> {
                for (int i = 0; i < PrizeRules.JOB_COUNTS; i++) Jobs.corsairDown(p, s);
            });
        }
        Voyage.Data d = Voyage.Data.get(server);
        for (ServerPlayer p : here) {
            if (d.drives(p.getUUID()).contains(FIRST)) continue;
            d.addDrive(p.getUUID(), FIRST);
            Notify.chat(p, Notify.Tone.NEWS, "voyage.prize.first");
        }
        if (ship.duty == Voids.CorsairEntity.Duty.TRADE && !ship.corsair()) EmpireFleets.merchantLost(ship);
        heard(server, level, ship, party);
        return prize;
    }

    /** What the empires make of it: the owners mind, whoever holds the star is glad to be rid of a pirate, and a flagship is a war party beaten. */
    private static void heard(MinecraftServer server, ServerLevel level, Voids.CorsairEntity ship, List<UUID> party) {
        Set<UUID> towns = new HashSet<>();
        for (UUID id : party) if (town(server, id) instanceof UUID t) towns.add(t);
        for (UUID t : towns) {
            if (ship.corsair()) {
                holder(server, level, ship.position(), t).filter(e -> !core(e) && known(server, t, e)).ifPresent(e -> Standing.feel(server, t, e, EmpireDeeds.CORSAIR_TAKEN));
                continue;
            }
            String owner = ship.empire();
            for (String other : EmpireRealms.realms(server).keySet())
                if (!other.equals(owner) && known(server, t, other) && Empires.between(server, other, owner) == Stance.ALLIED) Standing.feel(server, t, other, EmpireDeeds.ALLY_SHIP_DOWNED);
            if (!StarWars.atWar(server, t, owner)) Standing.feel(server, t, owner, EmpireDeeds.SHIP_TAKEN);
            else if (ship.kind() == ShipKind.FLAGSHIP) flagship(server, t, owner);
        }
    }

    /** Counts one toward the parties that make an empire ask for peace, as beating its war party on the ground does. */
    private static void flagship(MinecraftServer server, UUID town, String owner) {
        Empire e = Empires.get(owner).orElse(null);
        if (e == null) return;
        Empires.Data d = Empires.Data.get(server);
        int n = d.beaten.merge(Empires.key(town, owner), 1, Integer::sum);
        d.setDirty();
        Standing.feel(server, town, owner, EmpireDeeds.BEAT_THEM);
        Empires.tell(server, town, Notify.Tone.NEWS, core(owner) ? "voyage.prize.flagship_gloam" : "voyage.prize.flagship", e.name(), n, EmpireRules.PARTIES_TO_PEACE);
    }

    // ---- selling ---------------------------------------------------------------------------------------------

    /** The best offer for a prize where it lies: from the yard of whoever holds that star or of an ally of the seller's town, else from scrappers. */
    static Offer offer(ServerPlayer p, ServerLevel level, net.minecraft.world.phys.Vec3 at, Prize prize) {
        MinecraftServer server = p.server;
        UUID town = town(server, p.getUUID());
        String who = town == null ? p.getUUID().toString() : town.toString();
        long today = WorldClock.day(server);
        int lately = PrizeRules.lately(sold.get().getOrDefault(who, List.of()), today);
        Offer best = new Offer("", PrizeRules.scrap(prize.size, prize.hull, lately));
        if (town == null) return best;
        Set<String> yards = new java.util.TreeSet<>();
        holder(server, level, at, town).ifPresent(yards::add);
        for (String e : EmpireRealms.realms(server).keySet()) if (known(server, town, e) && Empires.relation(server, town, e).stance() == Stance.ALLIED) yards.add(e);
        for (String e : yards) {
            boolean named = !prize.owner.isEmpty() && !e.equals(prize.owner);
            if (!PrizeRules.buys(core(e), e.equals(prize.owner), named && Empires.between(server, e, prize.owner) == Stance.ALLIED,
                    StarWars.atWar(server, town, e), bought.get().getOrDefault(who + "|" + e, -1L) == today)) continue;
            int price = PrizeRules.price(prize.size, prize.hull, named && Empires.between(server, e, prize.owner) == Stance.WAR, lately);
            if (price > best.price) best = new Offer(e, price);
        }
        return best;
    }

    /** Sells one: its price is split between its party. */
    static void sell(ServerPlayer p, ServerLevel level, net.minecraft.world.phys.Vec3 at, Prize prize, String name) {
        Offer o = offer(p, level, at, prize);
        UUID town = town(p.server, p.getUUID());
        String who = town == null ? p.getUUID().toString() : town.toString();
        long today = WorldClock.day(p.server);
        days(who, today).add(today);
        if (!o.empire.isEmpty()) bought.get().put(who + "|" + o.empire, today);
        for (UUID id : prize.party) if (p.server.getPlayerList().getPlayer(id) instanceof ServerPlayer q)
            Notify.chat(q, Notify.Tone.NEWS, o.empire.isEmpty() ? "voyage.prize.scrapped" : "voyage.prize.sold", name, Money.text(o.price), buyer(o));
        share(p.server, prize.party, o.price, SOLD, "voyage.prize.share");
    }

    static String buyer(Offer o) {
        return Empires.get(o.empire).map(Empire::name).orElse("");
    }

    /** With nobody of the party online it goes to scrappers at once. */
    static void scrapped(MinecraftServer server, Prize prize, UUID leader) {
        UUID town = town(server, leader);
        List<Long> days = days(town == null ? leader.toString() : town.toString(), WorldClock.day(server));
        int price = PrizeRules.scrap(prize.size, prize.hull, days.size());
        days.add(WorldClock.day(server));
        share(server, prize.party, price, SOLD, "voyage.prize.share");
    }

    /** The days a seller sold prizes on lately, to add to. */
    private static List<Long> days(String who, long today) {
        List<Long> days = sold.get().computeIfAbsent(who, k -> new ArrayList<>());
        days.removeIf(d -> today - d >= PrizeRules.GLUT_DAYS);
        return days;
    }

    /** Strips one: whoever strips it, and everyone of its party who is online, learns one module of it that they can't build yet. Whether anyone did. */
    static boolean taught(ServerPlayer by, Prize prize, ShipLayout design) {
        Set<UUID> ids = new java.util.LinkedHashSet<>(prize.party);
        ids.add(by.getUUID());
        boolean any = false;
        for (UUID id : ids) {
            ServerPlayer q = by.server.getPlayerList().getPlayer(id);
            ModuleVariant v = q == null ? null : teaches(design, Voyage.found(q)).flatMap(Modules::get).orElse(null);
            if (v == null) continue;
            Voyage.Data.get(by.server).addDrive(id, v.unlock());
            Notify.chat(q, Notify.Tone.NEWS, "voyage.hulk.stripped", v.name());
            any = true;
        }
        return any;
    }

    /** Which module stripping it teaches: of a Gloam ship one of the Gloam's own first, since no yard sells those. */
    static Optional<String> teaches(ShipLayout design, Set<String> found) {
        return design.modules().stream().filter(m -> m.variant().filter(v -> v.maker().endsWith(Makers.GLOAM) && !found.contains(v.unlock())).isPresent()).map(ShipLayout.Placed::id).findFirst()
                .or(() -> Yards.teaches(design, found));
    }

    // ---- small things ----------------------------------------------------------------------------------------

    private static void share(MinecraftServer server, List<UUID> party, int sum, String reason, String key) {
        int[] parts = AdriftRules.split(sum, party.size());
        for (int i = 0; i < parts.length; i++) {
            if (parts[i] <= 0) continue;
            Money.earn(server, party.get(i), parts[i], reason);
            if (server.getPlayerList().getPlayer(party.get(i)) instanceof ServerPlayer p) Notify.chat(p, Notify.Tone.NEWS, key, Money.text(parts[i]));
        }
    }

    @javax.annotation.Nullable
    private static UUID town(MinecraftServer server, UUID player) {
        return dev.primordia.neoforge.civ.rival.RivalCities.townOf(server, player).map(Town::id).orElse(null);
    }

    private static boolean core(String empire) {
        return Empires.get(empire).map(Empire::core).orElse(false);
    }

    private static boolean known(MinecraftServer server, UUID town, String empire) {
        return Relations.ledger(server).known(dev.primordia.core.faction.Side.town(town), Empire.side(empire));
    }

    private static Optional<Star> star(MinecraftServer server, ServerLevel level, net.minecraft.world.phys.Vec3 at) {
        return Deep.is(level) ? Deep.systemOf(level, at) : Landings.star(server, Voyage.dim(level));
    }

    /** The empire that holds the star a place is at. */
    private static Optional<String> holder(MinecraftServer server, ServerLevel level, net.minecraft.world.phys.Vec3 at, UUID town) {
        return star(server, level, at).flatMap(s -> EmpireRealms.empireAt(server, s.address(), town));
    }
}
