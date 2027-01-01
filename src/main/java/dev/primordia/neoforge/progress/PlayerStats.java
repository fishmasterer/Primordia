package dev.primordia.neoforge.progress;

import dev.primordia.api.event.CityEvent;
import dev.primordia.api.event.DeedEvent;
import dev.primordia.api.event.MoneyEvent;
import dev.primordia.api.event.VehicleEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.journal.Chronicle;
import dev.primordia.core.journal.JournalExtras;
import dev.primordia.core.journal.JournalPages;
import dev.primordia.core.journal.LifeStats;
import dev.primordia.core.journal.LifeStats.Stat;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.progress.StageBadges;
import dev.primordia.core.skill.Sheet;
import dev.primordia.core.voyage.Badges;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.hero.Heroes;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Garrisons;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Journals;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.skill.Skills;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.voyage.Deeds;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.StatType;
import net.minecraft.stats.Stats;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The world side of the Journal's Records page (docs/records.md, rules {@link LifeStats}): reads what the game keeps of a player, and
 * counts the few things it didn't keep, in their journal's running counts.
 */
public final class PlayerStats {
    private PlayerStats() {}

    /** The running count that holds the day the counting began, and one more; or -1 for a player who was new then. */
    static final String SINCE = "stat.since";
    /** Money that only changed purses: the town's own fund, and tests. */
    private static final Set<String> MOVED = Set.of(MoneyRules.FUND, MoneyRules.PAID_OUT, MoneyRules.DEBUG);

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) begin(p); });
        NeoForge.EVENT_BUS.addListener((MoneyEvent e) -> e.getPlayer().map(e.getServer().getPlayerList()::getPlayer).ifPresent(p -> {
            if (!MOVED.contains(e.getReason())) Journals.count(p, (e.getAmount() > 0 ? Stat.MONEY_EARNED : Stat.MONEY_SPENT).tally(), Math.abs(e.getAmount()));
        }));
        NeoForge.EVENT_BUS.addListener((CityEvent.Left e) -> town(e.getServer(), e.getTown(), Stat.CITIES_LOST));
        NeoForge.EVENT_BUS.addListener((VehicleEvent.Wrecked e) -> {
            if (e.getVehicle().getServer() != null) town(e.getVehicle().getServer(), e.getTown(), Stat.VEHICLES_LOST);
        });
    }

    /** Notes once when the counting began, so that the page can say it to whoever played before. */
    static void begin(ServerPlayer p) {
        if (Journals.get(p).extras().tally(SINCE) != 0) return;
        boolean fresh = p.getStats().getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) == 0;
        Journals.count(p, SINCE, fresh ? -1 : (int) Math.min(Integer.MAX_VALUE, WorldClock.day(p.server) + 1));
    }

    /** One more of something for this player. */
    public static void one(ServerPlayer p, Stat s) {
        Journals.count(p, s.tally(), 1);
    }

    /** One more for every member of a town who is on. */
    public static void town(MinecraftServer server, UUID town, Stat s) {
        if (town != null) TownSavedData.get(server).get(town).ifPresent(t -> town(server, t, s));
    }

    public static void town(MinecraftServer server, Town t, Stat s) {
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null) one(p, s);
        }
    }

    /** One more for each of these. */
    public static void all(Iterable<ServerPlayer> players, Stat s) {
        for (ServerPlayer p : players) one(p, s);
    }

    /** The count that goes on where a badge's stops at its last tier. */
    private static String past(String badge) { return "stat.deed." + badge; }

    /** A deed whose amounts add up; {@code before} is what its badge had counted. */
    public static void deed(ServerPlayer p, String badge, int before, int amount) {
        int had = Journals.get(p).extras().tally(past(badge));
        Journals.count(p, past(badge), Math.max(0, before - had) + amount);
    }

    // ---- the page ----------------------------------------------------------------------------------------------

    public static LifeStats page(ServerPlayer p, JournalPages.Snapshot snap) {
        JournalExtras x = snap.extras();
        LifeStats.Builder b = new LifeStats.Builder().counted(x);
        life(p, b);
        Map<String, Integer> now = StageDeeds.counts(p);
        early(p, b, now, Stat.POOL_FED, StageBadges.POOL_FED);
        early(p, b, now, Stat.POOL_HUNTS, StageBadges.POOL_HUNTS);
        early(p, b, now, Stat.OLD_ONES, StageBadges.OLD_ONE);
        early(p, b, now, Stat.LANDS, StageBadges.LANDS_SEEN);
        early(p, b, now, Stat.APEXES, StageBadges.CROWN_LANDS);
        early(p, b, now, Stat.ALPHAS, StageBadges.ALPHAS);
        early(p, b, now, Stat.GIANTS, StageBadges.GIANTS);
        early(p, b, now, Stat.FOSSILS, StageBadges.FOSSILS_DUG);
        early(p, b, now, Stat.NEST_RAIDS, StageBadges.NEST_RAIDS);
        early(p, b, now, Stat.TRIBES_FRIENDS, StageBadges.RIVALS_FRIENDS);
        early(p, b, now, Stat.TRIBES_BEATEN, StageBadges.RIVALS_BEATEN);
        early(p, b, now, Stat.VEHICLES_BUILT, StageBadges.VEHICLES_BUILT);
        b.put(Stat.MIGRATIONS, x.tally(JournalExtras.MIGRATIONS));
        companions(p, b, snap);
        people(p, b, snap);
        space(p, b);
        return b.build(Math.max(-1, x.tally(SINCE) - 1L));
    }

    /** Every companion once: those about, those in storage and those getting well (the Journal's list has only the first). */
    private static void companions(ServerPlayer p, LifeStats.Builder b, JournalPages.Snapshot snap) {
        var seen = new java.util.HashSet<String>();
        int best = -1;
        String name = "";
        for (var c : snap.companions()) {
            if (seen.add(c.id()) && c.bond() > best) {
                best = c.bond();
                name = c.name();
            }
        }
        var storage = dev.primordia.neoforge.nest.CreatureStorage.get(p.server);
        var away = new java.util.ArrayList<>(storage.of(p.getUUID()));
        storage.recovering(p.getUUID()).forEach(r -> away.add(r.creature));
        for (var tag : away) {
            if (!tag.hasUUID("UUID") || !seen.add(tag.getUUID("UUID").toString())) continue;
            var saved = dev.primordia.neoforge.entity.CreatureRecord.summary(tag);
            var bond = new dev.primordia.core.companion.Bond();
            bond.load(saved.bondTimes(), saved.want(), saved.favourite());
            if (bond.value() > best) {
                best = bond.value();
                name = tag.getString(dev.primordia.neoforge.entity.CreatureEntity.TAG_GIVEN_NAME);
            }
        }
        b.put(Stat.COMPANIONS, seen.size());
        if (best >= 0) b.put(Stat.BEST_BOND, best, false, name);
    }

    /** What Minecraft keeps of everybody. */
    private static void life(ServerPlayer p, LifeStats.Builder b) {
        b.put(Stat.PLAYED, vanilla(p, Stats.PLAY_TIME));
        b.put(Stat.ON_FOOT, vanilla(p, Stats.WALK_ONE_CM, Stats.SPRINT_ONE_CM, Stats.CROUCH_ONE_CM, Stats.CLIMB_ONE_CM));
        b.put(Stat.IN_WATER, vanilla(p, Stats.SWIM_ONE_CM, Stats.WALK_UNDER_WATER_ONE_CM, Stats.WALK_ON_WATER_ONE_CM));
        b.put(Stat.IN_AIR, vanilla(p, Stats.FLY_ONE_CM, Stats.AVIATE_ONE_CM));
        b.put(Stat.KILLS, vanilla(p, Stats.MOB_KILLS));
        b.put(Stat.HEARTS_LOST, vanilla(p, Stats.DAMAGE_TAKEN) / 20); // kept in tenths of a half heart
        b.put(Stat.BLOCKS_DUG, all(p, Stats.BLOCK_MINED));
        b.put(Stat.THINGS_MADE, all(p, Stats.ITEM_CRAFTED));
        Sheet sheet = Skills.of(p.server, p.getUUID());
        sheet.best(1).forEach(s -> b.put(Stat.BEST_SKILL, sheet.level(s), false, s.id()));
    }

    private static long vanilla(ServerPlayer p, ResourceLocation... ids) {
        long n = 0;
        for (ResourceLocation id : ids) n += p.getStats().getValue(Stats.CUSTOM.get(id));
        return n;
    }

    /** Everything of one sort added up. */
    private static <T> long all(ServerPlayer p, StatType<T> type) {
        long n = 0;
        for (T what : type.getRegistry()) if (type.contains(what)) n += p.getStats().getValue(type, what);
        return n;
    }

    /** What a badge of the earlier stages counts: as it is now, or the most it ever was if that is more. */
    private static void early(ServerPlayer p, LifeStats.Builder b, Map<String, Integer> now, Stat s, String badge) {
        int n = now.getOrDefault(badge, 0), most = Deeds.earlyCount(p, badge);
        b.put(s, Math.max(n, most), n < most && most >= StageBadges.get(badge).orElseThrow().top(), "");
    }

    /** The tribe or town as it stands, and what the Chronicle says of cities. */
    private static void people(ServerPlayer p, LifeStats.Builder b, JournalPages.Snapshot snap) {
        MinecraftServer server = p.server;
        Town town = RivalCities.townOf(server, p.getUUID()).orElse(null);
        Tribes.teamTribe(p).ifPresent(t -> {
            b.put(town == null ? Stat.KIN : Stat.CITIZENS, t.population());
            b.put(Stat.KIN_MOST, Math.max(t.population(), t.peak()));
            b.put(Stat.HUTS, t.finishedHuts());
        });
        b.put(Stat.CITIES_TRADE, won(snap, HeldKind.PARTNER));
        b.put(Stat.CITIES_INFLUENCE, won(snap, HeldKind.KINDRED));
        b.put(Stat.CITIES_FORCE, won(snap, HeldKind.OCCUPIED));
        b.put(Stat.HEROES, Heroes.owned(server, p.getUUID()).size());
        b.put(Stat.MONEY, Money.balance(p));
        if (town == null) return;
        b.put(Stat.TOWN_LEVEL, town.level());
        b.put(Stat.BUILDINGS, TownSavedData.get(server).buildings(town.id()).size());
        b.put(Stat.CITIES_NOW, Deeds.cities(p).size());
        b.put(Stat.TROOPS, Garrisons.ownTroops(server, town.id()) + Armies.out(server, town.id()));
    }

    private static long won(JournalPages.Snapshot snap, HeldKind how) {
        return snap.chronicle().stream().filter(e -> e.kind() == Chronicle.Kind.CITY && e.detail().equals(how.how)).count();
    }

    private static void space(ServerPlayer p, LifeStats.Builder b) {
        if (Deeds.rank(p) > 1 || Deeds.count(p, DeedEvent.STAR_CHARTED) > 0) b.put(Stat.RANK, Deeds.rank(p));
        deed(p, b, Stat.STARS, DeedEvent.STAR_CHARTED);
        deed(p, b, Stat.FIRST_CHARTS, DeedEvent.FIRST_CHART);
        deed(p, b, Stat.PLANETS, DeedEvent.PLANET_LANDED);
        long landed = Voyage.Data.get(p.server).landed(p.getUUID());
        if (landed >= Deeds.count(p, DeedEvent.PLANET_LANDED)) b.put(Stat.PLANETS, landed);
        deed(p, b, Stat.SPACE_SPECIES, DeedEvent.SPECIES_SURVEYED);
        deed(p, b, Stat.BLACK_HOLES, DeedEvent.BLACK_HOLE);
        deed(p, b, Stat.COLONIES, DeedEvent.COLONY_FOUNDED);
        deed(p, b, Stat.LIVING_WORLDS, DeedEvent.WORLD_LIVING);
        deed(p, b, Stat.EMPIRES, DeedEvent.EMPIRE_MET);
        deed(p, b, Stat.ALLIANCES, DeedEvent.ALLIANCE);
        deed(p, b, Stat.PEOPLES, DeedEvent.PEOPLE_WON);
        deed(p, b, Stat.SPACE_CITIES, DeedEvent.CITIES_WON);
        deed(p, b, Stat.JOBS, DeedEvent.JOB_DONE);
        deed(p, b, Stat.SPICE, DeedEvent.SPICE_SOLD);
        deed(p, b, Stat.WAR_PARTIES, DeedEvent.WAR_PARTY_BEATEN);
        deed(p, b, Stat.CORSAIRS, DeedEvent.CORSAIR_BEATEN);
        deed(p, b, Stat.GLOAM, DeedEvent.GLOAM_BEATEN);
        deed(p, b, Stat.HULKS, DeedEvent.HULK_CLAIMED);
        deed(p, b, Stat.ADVENTURES, DeedEvent.ADVENTURE_DONE);
        for (Stat s : Stat.values()) if (s.id().startsWith("adventure_")) b.put(s, dev.primordia.neoforge.voyage.Adventures.learned(p, s.id().substring("adventure_".length())));
        deed(p, b, Stat.RELIC_SETS, DeedEvent.RELIC_SET);
    }

    /** What a badge of Voyage counted. It stops at its last tier; past that there is our own count, for those that add up. */
    private static void deed(ServerPlayer p, LifeStats.Builder b, Stat s, String badge) {
        int kept = Deeds.count(p, badge), past = Journals.get(p).extras().tally(past(badge));
        b.put(s, Math.max(kept, past), past <= kept && kept >= Badges.get(badge).orElseThrow().top(), "");
    }

    public static void forTestsBegin(ServerPlayer p) { begin(p); }
}
