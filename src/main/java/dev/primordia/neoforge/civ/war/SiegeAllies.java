package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.roam.Roamer;
import dev.primordia.core.civ.roam.Roamer.Goal;
import dev.primordia.core.civ.war.Captives;
import dev.primordia.core.civ.war.HeldRules;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.Roster;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.Civilizations;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.ChatFormatting;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A town that besieges a city rival lords besiege too, and is not at war with them (docs/joining-battles.md, "A siege"): the two camps
 * stand side by side, and when the town sounds its assault the lords' troops storm the walls with it, in their own bodies. Won like
 * that, the city is the lords' side's, and the town has its thanks and a part of the spoils.
 *
 * <p>For the time of the assault a lord's troops are a {@link Party} the {@link Stormers} run like any other. It has the lord's own id,
 * and his city for a town, so nothing that looks at a town's parties finds it. Who falls is taken from the lord's party as it ends.
 */
public final class SiegeAllies {
    private SiegeAllies() {}

    /** @param fit how many of them could fight as they went in */
    private record Lent(UUID city, int fit) {}

    /** Memory-only: a restart calls every assault off (Sieges.restore), and {@link #restore} puts away what a crash left. */
    private static final ServerScoped<Map<UUID, Lent>> LENT = ServerScoped.of(HashMap::new); // memory-only: a restart calls every assault off, and restore() puts away what a crash left
    /** How much of all who stormed a city were the town's own, as the lords joined. */
    private static final ServerScoped<Map<UUID, Double>> SHARE = ServerScoped.of(HashMap::new); // memory-only: gone with the assault it is for

    public static final int THANKS_LEAST = 8, THANKS_MOST = 20;

    /** Whether the lords of a city's side and the town of a siege leave each other be: then both may besiege the same city. */
    static boolean joint(MinecraftServer server, UUID by, Sieges.Siege s) {
        if (!PrimordiaConfig.get(PrimordiaConfig.JOIN_BATTLES) || !TownSides.enabled()) return false;
        Town t = TownSavedData.get(server).get(s.town).orElse(null);
        RivalCity home = RivalCityData.get(server).get(by).orElse(null);
        return t != null && home != null && TownSides.war(server, home, t).filter(w -> RealmWars.goes(server, w)).isEmpty();
    }

    /** The lords who stand before the city a town besieges, and would storm it with that town. */
    static List<Roamer> lords(MinecraftServer server, Sieges.Siege s) {
        LordSieges.Camp camp = LordSieges.on(server, s.city).orElse(null);
        RivalCity c = RivalCityData.get(server).get(s.city).orElse(null);
        if (camp == null || c == null || !joint(server, camp.by(), s)) return List.of();
        long now = WorldClock.now(server);
        UUID side = RealmWars.side(server, camp.by());
        return Roamers.all(server).stream().filter(o -> o.lord() && !o.inside(now) && o.purpose().same(Goal.BESIEGE, c.id()) && o.dim().equals(c.dim()) && LordSieges.before(server, o, c)
                && RealmWars.side(server, o.city()).equals(side)).toList();
    }

    /** Whether a lord's troops are in a town's assault now: nothing else becomes of them meanwhile. */
    public static boolean lent(UUID lord) {
        return LENT.get().containsKey(lord);
    }

    /** Whether lords storm this city with a town now. */
    static boolean fighting(UUID city) {
        return LENT.get().values().stream().anyMatch(l -> l.city().equals(city));
    }

    /** As an assault forms up, and every second of it: the lords before the city send their troops in with the town's. */
    static void muster(ServerLevel level, Sieges.Siege s, Town t, Stormers stormers) {
        MinecraftServer server = level.getServer();
        long now = WorldClock.now(server);
        for (Roamer r : lords(server, s)) {
            if (lent(r.id())) {
                Roamers.hold(r.id(), now + 100);
                continue;
            }
            if (r.roster().isEmpty() || Armies.get(server, r.id()).isPresent()) continue;
            Party p = new Party(r.id(), r.city(), new Party.Leader(Party.Leader.Kind.COMPANION, r.id()), r.roster(), Party.State.CAMP, r.dim(), r.x(), r.z(), 0, 0, 0, Captives.NONE);
            int own = stormers.came(), fit = Armies.number(server, p);
            if (fit <= 0) continue;
            Armies.start(server, p);
            LENT.get().put(r.id(), new Lent(s.city, fit));
            stormers.lend(server, p);
            SHARE.get().putIfAbsent(s.city, own <= 0 ? 0 : (double) own / stormers.came());
            SHARE.get().computeIfPresent(s.city, (k, was) -> Math.min(was, own <= 0 ? 0 : (double) own / stormers.came()));
            Roamers.hold(r.id(), now + 100);
            LordSieges.stormOff(s.city);
            Sieges.tell(server, t, Notify.text("civ.join.siege.with", Roamers.who(server, r), fit).withStyle(ChatFormatting.GOLD));
        }
    }

    /** One of a lord's troops, to storm a city in the colours of his side. */
    static Optional<CreatureEntity> fighter(ServerLevel level, Party p, Squad squad) {
        MinecraftServer server = level.getServer();
        int colour = Clans.home(server, p.town()).map(c -> Civilizations.colour(server, c)).orElse(0x808080);
        Squad now = Armies.get(server, p.id()).flatMap(x -> x.roster().stack(squad.id())).orElse(squad);
        return Garrisons.look(server, now).flatMap(body -> Armies.fighter(level, p.id(), now, body, colour));
    }

    /** The assault on a city is over, however it went: the lords have their troops again, but for those who fell. */
    static void home(MinecraftServer server, UUID city) {
        List<UUID> ids = LENT.get().entrySet().stream().filter(e -> e.getValue().city().equals(city)).map(Map.Entry::getKey).toList();
        if (ids.isEmpty()) return;
        Roamers.Work w = new Roamers.Work(server);
        for (UUID id : ids) {
            Lent l = LENT.get().remove(id);
            Party p = Armies.get(server, id).orElse(null);
            int fell = l.fit() - (p == null ? 0 : Armies.number(server, p));
            if (p != null) Armies.set(server, p, Roster.NONE, 0);
            Roamers.hold(id, 0);
            Roamer r = w.out.get(id);
            if (r == null || fell <= 0) continue;
            // Theirs fell as they do in any fight of a lord's: some for good, the others hurt, by the world's own days.
            Roster now = Roamers.fall(server, r.roster(), fell, w.day);
            RealmWars.count(server, r.city(), city, r.roster().fit(w.day) - now.fit(w.day), 0, 0);
            if (now.fit(w.day) < dev.primordia.core.civ.roam.RoamRules.BROKEN) w.home(r.with(now));
            else w.out.put(id, r.with(now));
        }
        w.keep();
    }

    /**
     * The walls a town stormed with lords are won. True if the city is the lords' side's for it: the town has a part of the spoils and
     * their thanks, and its siege is over. False, and it is the town's as ever, if no lord of theirs is left before it.
     */
    static boolean won(MinecraftServer server, ServerLevel level, Sieges.Siege s, RivalCity was, Town t) {
        if (!fighting(s.city)) return false;
        LordSieges.Camp camp = LordSieges.on(server, s.city).orElse(null);
        List<Roamer> lords = lords(server, s);
        if (camp == null || lords.isEmpty()) return false;
        RivalCity by = RivalCityData.get(server).get(camp.by()).orElse(null);
        if (by == null) return false;
        CityGuards.settle(level, s.city, Sieges.night(s, was), WorldClock.day(server) + 1);
        home(server, s.city);
        double share = SHARE.get().getOrDefault(s.city, 0.0);
        SHARE.get().remove(s.city);
        RivalCity c = RivalCityData.get(server).get(s.city).orElse(was);
        String loot = HeldCities.loot(server, c, t, HeldRules.Spoils.PILLAGE.share * share, HeldRules.Spoils.PILLAGE.share * share);
        int thanks = (int) Math.round(THANKS_LEAST + (THANKS_MOST - THANKS_LEAST) * share);
        RivalCities.addRelation(server, by.id(), t.id(), thanks, "you stormed " + c.name() + " beside its lord");
        UUID seat = Civilizations.seat(server, by.id());
        if (seat != null && !seat.equals(by.id())) RivalCities.addRelation(server, seat, t.id(), thanks, "you stormed " + c.name() + " beside its lord");
        RealmWars.count(server, c.id(), t.id(), 0, 1, 0); // it counts for the town's own war with that side too
        dev.primordia.neoforge.progress.PlayerStats.town(server, t, dev.primordia.core.journal.LifeStats.Stat.SIEGES_WON);
        Sieges.tell(server, t, Notify.text(loot.isEmpty() ? "civ.join.siege.won" : "civ.join.siege.won_loot", c.name(), Roamers.who(server, lords.getFirst()), thanks, loot).withStyle(ChatFormatting.GOLD));
        Sieges.after(server, s);
        Sieges.endAndClear(server, level, s);
        LordSieges.takenWith(server, c.id(), by.id());
        return true;
    }

    /** Lords have taken a city by themselves that a town besieged beside them: the town's siege is over. */
    static void takenByLords(MinecraftServer server, RivalCity c, RivalCity by) {
        Sieges.Siege s = Sieges.on(server, c.id()).orElse(null);
        if (s == null) return;
        home(server, c.id());
        SHARE.get().remove(c.id());
        TownSavedData.get(server).get(s.town).ifPresent(t -> Sieges.tell(server, t, Notify.text("civ.join.siege.theirs", c.name(), by.name()).withStyle(ChatFormatting.YELLOW)));
        ServerLevel level = server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, net.minecraft.resources.ResourceLocation.parse(s.dim)));
        Sieges.after(server, s);
        if (level != null) Sieges.endAndClear(server, level, s);
        else Sieges.end(server, s);
    }

    // ---- the other side: a town that fights the besiegers -------------------------------------------------------------

    /** Those of one squad of a city's garrison who are at home and can fight. */
    public record Defender(Squad squad, int fit) {}

    /**
     * The city a lord has come to besiege or raid and is near, the one that thanks whoever beats him ({@link Roamers#threatens}). He may have
     * turned to face the player, or to run from them: what he came for counts.
     */
    public static Optional<RivalCity> besieges(MinecraftServer server, Roamer r) {
        if (!r.lord()) return Optional.empty();
        return Roamers.threatens(server, r).stream().filter(s -> s.kind() == dev.primordia.core.civ.rival.Thanks.Kind.CITY).findFirst().flatMap(s -> RivalCityData.get(server).get(s.city()));
    }

    /** A city's troops at home who can fight, squad by squad: they come out when a town fights the lords before their walls. */
    public static List<Defender> garrison(MinecraftServer server, RivalCity c) {
        long today = WorldClock.day(server);
        return c.roster().garrison().stream().filter(s -> !c.roster().out(s.id()) && s.fit(today) > 0).map(s -> new Defender(RivalArmies.trooped(server, c, s), s.fit(today))).toList();
    }

    /** One of them fell out there: dead, or hurt for as long as after a siege. */
    public static void garrisonFell(MinecraftServer server, UUID city, UUID squad, boolean killed) {
        CityTroops.fell(server, city, squad, killed, WorldClock.day(server) + RivalArmies.HEALED);
    }

    /** The world has opened: no assault goes on, so whatever a crash left of lords' troops among the parties is put away. They are all with their lords still. */
    public static void restore(MinecraftServer server) {
        LENT.get().clear();
        SHARE.get().clear();
        for (Party p : Armies.all(server))
            if (p.leader().kind() == Party.Leader.Kind.COMPANION && p.leader().id().equals(p.id()) && TownSavedData.get(server).get(p.town()).isEmpty()) Armies.set(server, p, Roster.NONE, 0);
    }

    public static boolean forTestsLent(UUID lord) {
        return lent(lord);
    }
}
