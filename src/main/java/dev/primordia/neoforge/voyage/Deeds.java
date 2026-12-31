package dev.primordia.neoforge.voyage;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.faction.Side;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.journal.DeedPage;
import dev.primordia.core.lineage.Path;
import dev.primordia.core.progress.StageBadges;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.voyage.Badges;
import dev.primordia.core.voyage.Badges.Badge;
import dev.primordia.core.voyage.Empire;
import dev.primordia.core.voyage.Outpost;
import dev.primordia.core.voyage.Philosophy;
import dev.primordia.core.voyage.Ranks;
import dev.primordia.core.voyage.SurveyRules;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.faction.Relations;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.network.RecapPayload;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.progress.StageDeeds;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.stage.Lineage;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.saveddata.SavedData;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;

/**
 * Each player's philosophy, badges and rank (Galaxy phase 8). Rules: {@link Philosophy}, {@link Badges},
 * {@link Ranks}; the ship powers are in {@link ShipPowers}.
 *
 * <p>Badges count {@link DeedEvent}s. Deeds the world already keeps (a planet's firsts, outposts, alliances) are read
 * from there every few seconds instead, so older saves get their badges too. Those deeds count each subject once, so
 * an event for the same thing adds nothing.
 */
public final class Deeds {
    private Deeds() {}

    /** How often the kept deeds are read, in ticks. */
    static final int EVERY = 100;
    /** Ticks between entering Voyage and its recap card: the length of the stage title. */
    static final int RECAP_DELAY = 100;

    static void register(IEventBus modBus) {
        modBus.addListener(Deeds::payloads);
        NeoForge.EVENT_BUS.addListener((DeedEvent e) -> count(e.getServerPlayer(), e.getDeed(), e.getSubject(), e.getAmount()));
        NeoForge.EVENT_BUS.addListener(Deeds::corsairDown);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) {
                send(p);
                changed(p);
                Lineage.missed(p, Data.get(p.server).peek(p.getUUID()).map(r -> r.paths).orElse(List.of()));
                oldMarks(p);
            }
        });
        WorldClock.everyPlayer(EVERY, Deeds::catchUp);
        ShipPowers.register();
    }

    private static void payloads(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent e) {
        var r = e.registrar("1");
        r.playToClient(DeedPayloads.Page.TYPE, DeedPayloads.Page.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> dev.primordia.neoforge.client.ShipClient.deedPage(msg.page())));
        r.playToServer(DeedPayloads.UsePower.TYPE, DeedPayloads.UsePower.STREAM_CODEC,
                (msg, ctx) -> ctx.enqueueWork(() -> { if (ctx.player() instanceof ServerPlayer p) ShipPowers.use(p); }));
    }

    // ---- philosophy --------------------------------------------------------------------------------------------

    /** What one of a player's badges has counted so far. */
    public static int count(ServerPlayer p, String badge) {
        return count(p.server, p.getUUID(), badge);
    }

    /** The same for a badge of the stages before Voyage: the most it ever was. */
    public static int earlyCount(ServerPlayer p, String badge) {
        return StageBadges.get(badge).flatMap(b -> Data.get(p.server).peek(p.getUUID()).map(r -> r.count(b))).orElse(0);
    }

    /** The same for someone who may not be on. */
    static int count(MinecraftServer server, UUID player, String badge) {
        return Badges.get(badge).flatMap(b -> Data.get(server).peek(player).map(r -> r.count(b))).orElse(0);
    }

    /** The most any one of a player's team (them and their town's members) has counted on a badge: for guidance a crew shares. */
    public static int teamCount(ServerPlayer p, String badge) {
        Optional<Badge> b = Badges.get(badge);
        if (b.isEmpty()) return 0;
        Set<UUID> team = new LinkedHashSet<>();
        team.add(p.getUUID());
        Voyage.town(p).ifPresent(t -> team.addAll(dev.primordia.neoforge.civ.rival.RivalCities.members(p.server, t)));
        int best = 0;
        for (UUID member : team) best = Math.max(best, Data.get(p.server).peek(member).map(r -> r.count(b.get())).orElse(0));
        return best;
    }

    /** Whether a player holds one of the powers their earlier stages left them (Spore parity D1). */
    public static boolean holds(MinecraftServer server, UUID player, dev.primordia.core.voyage.StagePower power) {
        return Data.get(server).peek(player).map(r -> dev.primordia.core.voyage.StagePower.holds(r.paths, power)).orElse(false);
    }

    public static boolean holds(ServerPlayer p, dev.primordia.core.voyage.StagePower power) {
        return holds(p.server, p.getUUID(), power);
    }

    /** Whether any of a town's members holds it: a colony has the powers of the town it belongs to. */
    public static boolean townHolds(MinecraftServer server, UUID town, dev.primordia.core.voyage.StagePower power) {
        var t = dev.primordia.neoforge.civ.TownSavedData.get(server).get(town);
        return t.isPresent() && dev.primordia.neoforge.civ.rival.RivalCities.members(server, t.get()).stream().anyMatch(m -> holds(server, m, power));
    }

    public static Optional<Philosophy> philosophy(ServerPlayer p) {
        return philosophy(p.server, p.getUUID());
    }

    /** A player's philosophy, whether or not they are on. */
    static Optional<Philosophy> philosophy(MinecraftServer server, UUID player) {
        return Data.get(server).peek(player).flatMap(r -> Philosophy.byId(r.philosophy));
    }

    /** Settles a player's philosophy from their four earlier stages, the first time they are in Voyage. */
    static void settle(ServerPlayer p) {
        if (philosophy(p).isEmpty()) settle(p, paths(p));
    }

    /** The paths a player took through the four stages before Voyage, in the order of {@link Philosophy#STAGES}: as they were settled, or as they are so far. */
    public static List<Path> paths(ServerPlayer p) {
        List<Path> settled = Data.get(p.server).peek(p.getUUID()).map(r -> r.paths).orElse(List.of());
        if (settled.size() == Philosophy.STAGES.size()) return settled;
        return Philosophy.paths(Lineage.rows(p), cities(p));
    }

    /** How each city the player's town holds came to it. */
    public static List<HeldKind> cities(ServerPlayer p) {
        List<HeldKind> cities = new ArrayList<>();
        RivalCityData held = RivalCityData.get(p.server);
        Voyage.town(p).map(Town::id).ifPresent(t -> held.citiesOf(t).forEach(c ->
                held.existing(c, t).flatMap(s -> s.held()).ifPresent(h -> cities.add(h.kind()))));
        return cities;
    }

    static void settle(ServerPlayer p, List<Path> paths) {
        Data d = Data.get(p.server);
        Philosophy f = Philosophy.of(paths);
        d.of(p.getUUID()).philosophy = f.id();
        d.of(p.getUUID()).paths = List.copyOf(paths);
        d.setDirty();
        send(p);
        Notify.event(p, "voyage", "voyage.philosophy.settled", name(f));
        WorldClock.later(p.server, RECAP_DELAY, () -> {
            if (!p.hasDisconnected()) Net.send(p, new RecapPayload(RecapPayload.PHILOSOPHY + f.id(), ""));
        });
    }

    /** Told once, at the first login after an update that reads the same four lives as another philosophy. */
    private static void changed(ServerPlayer p) {
        Data d = Data.get(p.server);
        Row r = d.peek(p.getUUID()).orElse(null);
        if (r == null || r.was.isEmpty()) return;
        Optional<Philosophy> was = Philosophy.byId(r.was), is = Philosophy.byId(r.philosophy);
        r.was = "";
        d.setDirty();
        if (was.isPresent() && is.isPresent()) Notify.chat(p, Notify.Tone.NEWS, "voyage.philosophy.changed", name(was.get()), name(is.get()));
    }

    /**
     * A pilot of a team that had opened the Kiln with marks, or lit it, before it asked for a drive: they have the Rift
     * drive's licence, told once.
     */
    static void oldMarks(ServerPlayer p) {
        Voyage.Data v = Voyage.Data.get(p.server);
        String rift = dev.primordia.core.voyage.DriveLicences.RIFT.drive().unlock;
        if (v.drives(p.getUUID()).contains(rift)) return;
        Set<String> team = new LinkedHashSet<>(v.drives(p.getUUID()));
        Voyage.town(p).ifPresent(t -> dev.primordia.neoforge.civ.rival.RivalCities.members(p.server, t).forEach(m -> team.addAll(v.drives(m))));
        if (!dev.primordia.core.voyage.DriveLicences.hadOpened(team, "primordia:kiln", PlanetLife.waymarkPlanets())) return;
        v.addDrive(p.getUUID(), rift);
        Notify.chat(p, Notify.Tone.NEWS, "voyage.drive.old_marks");
    }

    /** The drives a pilot's alliances had given them when it took fewer: theirs to keep. */
    static Set<String> keptDrives(MinecraftServer server, UUID who) {
        return Data.get(server).peek(who).map(r -> r.drives).orElse(Set.of());
    }

    /** Tells a pilot whose badges just put a drive on sale, or gave it to them. */
    private static void drives(ServerPlayer p, java.util.function.ToIntFunction<String> was, java.util.function.ToIntFunction<String> now) {
        Set<String> had = new LinkedHashSet<>(Voyage.Data.get(p.server).drives(p.getUUID()));
        had.addAll(keptDrives(p.server, p.getUUID()));
        for (var l : dev.primordia.core.voyage.DriveLicences.ALL) {
            if (had.contains(l.drive().unlock) || l.given(was)) continue;
            if (l.given(now)) Notify.chat(p, Notify.Tone.NEWS, "voyage.drive.given", l.drive().title);
            else if (l.onSale(now) && !l.onSale(was)) Notify.chat(p, Notify.Tone.NEWS, "voyage.drive.on_sale", l.drive().title, dev.primordia.neoforge.money.Money.text(l.price()));
        }
    }

    /** An alliance is the town's: what it gave this pilot it gives the members who aren't on, who may miss it while it stands. */
    private static void shareDrives(ServerPlayer p, Town town) {
        int tier = tier(p.server, p.getUUID(), DeedEvent.ALLIANCE);
        Voyage.Data v = Voyage.Data.get(p.server);
        for (UUID m : dev.primordia.neoforge.civ.rival.RivalCities.members(p.server, town))
            if (!m.equals(p.getUUID()) && p.server.getPlayerList().getPlayer(m) == null)
                for (var l : dev.primordia.core.voyage.DriveLicences.ALL) if (tier >= l.allies()) v.addDrive(m, l.drive().unlock);
    }

    /** An ally taught them its ways (Spore's change of archetype): they are this now, and keep the stage powers they have. */
    static void teach(ServerPlayer p, Philosophy f) {
        Data d = Data.get(p.server);
        Row r = d.of(p.getUUID());
        if (r.philosophy.equals(f.id())) return;
        r.philosophy = f.id();
        d.setDirty();
        send(p);
        Notify.event(p, "voyage", "voyage.philosophy.taught", name(f));
        Net.send(p, new RecapPayload(RecapPayload.PHILOSOPHY + f.id(), ""));
    }

    static Component name(Philosophy f) {
        return Component.translatable("primordia.ui.philosophy." + f.id());
    }

    // ---- counting ----------------------------------------------------------------------------------------------

    /** Counts a deed toward its badge and pays any tier it reaches. */
    static void count(ServerPlayer p, String deed, String subject, int amount) {
        if (add(p, deed, subject, amount)) settled(p);
    }

    private static boolean add(ServerPlayer p, String deed, String subject, int amount) {
        Badge b = Badges.get(deed).filter(x -> !x.id().equals(Badges.ALL_ROUND)).orElse(null);
        if (b == null || amount <= 0) return false;
        Data d = Data.get(p.server);
        Row r = d.of(p.getUUID());
        if (!b.distinct()) dev.primordia.neoforge.progress.PlayerStats.deed(p, deed, r.count(b), amount); // the Records page goes on past the last tier
        if (r.count(b) >= b.top()) return false;
        if (b.distinct()) {
            if (!r.subjects.computeIfAbsent(deed, k -> new LinkedHashSet<>()).add(subject)) return false;
        } else r.sums.put(deed, (int) Math.min(b.top(), (long) r.count(b) + amount));
        d.setDirty();
        return true;
    }

    /** A badge of an earlier stage stands at the most it ever counted: a city that is lost again was still won. */
    private static boolean raise(ServerPlayer p, String badge, int count) {
        Badge b = StageBadges.get(badge).orElseThrow();
        int n = Math.min(b.top(), count);
        if (n <= Data.get(p.server).peek(p.getUUID()).map(r -> r.count(b)).orElse(0)) return false;
        Data d = Data.get(p.server);
        d.of(p.getUUID()).sums.put(badge, n);
        d.setDirty();
        return true;
    }

    /** After a count changed: the client hears, and new tiers are paid. */
    private static void settled(ServerPlayer p) {
        pay(p);
        send(p);
    }

    /** Pays each tier reached and not yet paid. One who can't earn DNA now (unhatched, or a Spawnling) is paid later. */
    private static void pay(ServerPlayer p) {
        if (!Forms.isEvolved(p) || Stages.isSpawnling(p)) return;
        Data d = Data.get(p.server);
        Row r = d.of(p.getUUID());
        int before = Ranks.rank(r.points());
        Map<String, Integer> was = Map.copyOf(r.paid);
        for (Badge b : Badges.ALL) { // the all-round badge is last, so it sees the others' new tiers
            int tier = b.tier(r.count(b));
            for (int t = r.paid.getOrDefault(b.id(), 0) + 1; t <= tier; t++) {
                r.paid.put(b.id(), t); // first, so nothing that hears of the DNA can pay it again
                d.setDirty();
                Notify.Toast.of("badge").title("voyage.toast.badge").icon(Voyage.SURVEY_LENS.get())
                        .detail(Notify.text("voyage.badge.earned", Component.translatable("primordia.ui.badge." + b.id()), t)).send(p);
                Progression.giveDna(p, Badges.dna(t), "badge");
            }
        }
        payEarly(p, d, r);
        if (!was.equals(r.paid)) drives(p, b -> was.getOrDefault(b, 0), b -> r.paid.getOrDefault(b, 0));
        int rank = Ranks.rank(r.points());
        if (rank > before) Notify.Toast.of("rank").title("voyage.toast.rank").icon(Voyage.SURVEY_LENS.get())
                .detail(Notify.text("voyage.rank.reached", rank, Component.translatable("primordia.ui.rank." + rank))).send(p);
    }

    /** The same for the badges before Voyage. A world from before them may owe many at once: those are told in one line. */
    private static void payEarly(ServerPlayer p, Data d, Row r) {
        if (!Forms.isEvolved(p) || Stages.isSpawnling(p)) return; // neither can take this DNA: a tier stays owed until they are a creature on land
        int dna = 0, tiers = 0;
        Component last = null;
        for (StageBadges.Of o : StageBadges.ALL) {
            Badge b = o.badge();
            int tier = b.tier(r.count(b)), had = r.paid.getOrDefault(b.id(), 0);
            if (tier <= had) continue;
            r.paid.put(b.id(), tier); // first, so nothing that hears of the DNA can pay it again
            for (int t = had + 1; t <= tier; t++) dna += StageBadges.dna(t);
            tiers += tier - had;
            last = Notify.text("voyage.badge.earned", Component.translatable("primordia.ui.badge." + b.id()), tier);
        }
        if (tiers == 0) return;
        d.setDirty();
        Notify.Toast.of("badge").title(tiers == 1 ? "voyage.toast.badge" : "voyage.toast.badges").icon(net.minecraft.world.item.Items.BOOK)
                .detail(tiers == 1 ? last : Notify.text("voyage.badge.many", tiers)).send(p);
        Progression.giveDna(p, dna, "badge");
    }

    /** A player's rank, 1 to 10. */
    public static int rank(ServerPlayer p) {
        return rank(p.server, p.getUUID());
    }

    /** The tier someone holds a badge at, 0 to 3. */
    static int tier(MinecraftServer server, UUID who, String badge) {
        return Badges.get(badge).flatMap(b -> Data.get(server).peek(who).map(r -> b.tier(r.count(b)))).orElse(0);
    }

    static int rank(MinecraftServer server, UUID who) {
        return Ranks.rank(Data.get(server).peek(who).map(Row::points).orElse(0));
    }

    /**
     * The highest rank among a town's members who are {@code there}, or 1 with nobody there: what Spore reads a
     * player's level for (how hard raids are, how tough ships are, what is dropped, what a peace costs).
     */
    static int topRank(MinecraftServer server, UUID town, java.util.function.Predicate<ServerPlayer> there) {
        int best = 1;
        for (ServerPlayer p : server.getPlayerList().getPlayers())
            if (there.test(p) && Voyage.town(p).filter(t -> t.id().equals(town)).isPresent()) best = Math.max(best, rank(p));
        return best;
    }

    /** The rank a fight a player is in is set at: the highest of their town's members in the same world, themselves among them. */
    static int rankAround(ServerPlayer p) {
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        return town == null ? rank(p) : Math.max(rank(p), topRank(p.server, town, q -> q.level() == p.level() && !q.isSpectator()));
    }

    /** How many allied ships may follow this player: 1 to 5, by their master badges. */
    public static int fleet(ServerPlayer p) {
        return Ranks.fleet(Data.get(p.server).peek(p.getUUID()).map(Row::masters).orElse(0));
    }

    /** Every few seconds: the philosophy of a pilot from before it existed, and the deeds the world keeps. */
    static void catchUp(ServerPlayer p) {
        if (Stage.VOYAGE.equals(Stages.current(p))) settle(p);
        boolean any = false;
        for (var e : StageDeeds.counts(p).entrySet()) any |= raise(p, e.getKey(), e.getValue());
        Voyage.Data v = Voyage.Data.get(p.server);
        for (String planet : v.planetsOf(p.getUUID())) {
            for (String first : v.firsts(p.getUUID(), planet)) {
                if (first.startsWith(SurveyRules.SPECIES))
                    any |= add(p, DeedEvent.SPECIES_SURVEYED, planet + "|" + first.substring(SurveyRules.SPECIES.length()), 1);
                else switch (first) {
                    case SurveyRules.LANDED -> any |= add(p, DeedEvent.PLANET_LANDED, planet, 1);
                    case SurveyRules.ALL_SPECIES -> any |= add(p, DeedEvent.PLANET_SURVEYED, planet, 1);
                    case SurveyRules.APEX -> any |= add(p, DeedEvent.APEX_DEALT, planet, 1);
                    case SurveyRules.WAYMARK -> any |= add(p, DeedEvent.WAYMARK_TAKEN, planet, 1);
                    default -> { }
                }
            }
        }
        for (int star : Galaxies.Data.get(p.server).paidBefore(p.getUUID())) any |= add(p, DeedEvent.STAR_CHARTED, String.valueOf(star), 1);
        UUID town = Voyage.town(p).map(Town::id).orElse(null);
        if (town != null) {
            for (Outpost o : v.outposts(town).values()) {
                any |= add(p, DeedEvent.COLONY_FOUNDED, o.planet(), 1);
                var stage = Climates.stage(p.server, o.planet());
                for (int level = 1; level <= stage.ordinal(); level++) any |= add(p, DeedEvent.WORLD_RAISED, o.planet() + "|" + level, 1);
                if (stage == dev.primordia.core.voyage.TerraRules.Stage.LIVING) any |= add(p, DeedEvent.WORLD_LIVING, o.planet(), 1);
            }
            int kept = Sanctuaries.of(p.server, town).map(dev.primordia.core.voyage.Sanctuary::counted).orElse(0);
            for (int n = 1; n <= kept; n++) any |= add(p, DeedEvent.SANCTUARY_SPECIES, String.valueOf(n), 1);
            boolean allied = false;
            // There are thousands of empires, and a town has dealt with a few: only when it has an ally is it asked which of them that is.
            Set<Side> allies = new java.util.HashSet<>();
            Relations.ledger(p.server).relationsOf(Side.town(town)).forEach((s, r) -> { if (r.stance() == Stance.ALLIED && s.is(Empire.SIDE)) allies.add(s); });
            if (!allies.isEmpty()) for (String empire : EmpireRealms.everyone(p.server).keySet())
                if (allies.contains(Empire.side(empire))) allied |= add(p, DeedEvent.ALLIANCE, empire, 1);
            if (allied) Voyage.town(p).ifPresent(t -> shareDrives(p, t));
            any |= allied;
            Standing.settleFit(p.server, town);
        }
        if (any) settled(p);
        else if (Data.get(p.server).peek(p.getUUID()).isPresent()) pay(p);
    }

    /** A Corsair brought down counts for whoever did it and everyone aboard with them. */
    private static void corsairDown(LivingDeathEvent e) {
        if (!(e.getEntity() instanceof Voids.CorsairEntity c) || !c.corsair() || !(e.getSource().getEntity() instanceof ServerPlayer by)) return;
        Set<ServerPlayer> crew = new LinkedHashSet<>(List.of(by));
        if (by.getVehicle() instanceof ShipEntity s) for (Entity r : s.getPassengers()) if (r instanceof ServerPlayer sp) crew.add(sp);
        for (ServerPlayer sp : crew) NeoForge.EVENT_BUS.post(new DeedEvent(sp, DeedEvent.CORSAIR_BEATEN, ""));
    }

    // ---- the Deeds tab -----------------------------------------------------------------------------------------

    public static DeedPage page(ServerPlayer p) {
        Row r = Data.get(p.server).peek(p.getUUID()).orElse(null);
        if (r == null) return DeedPage.NONE;
        return new DeedPage(r.philosophy, r.paths, Philosophy.ready(r.powerDay, WorldClock.day(p.server)), r.points(),
                Badges.ALL.stream().map(r::count).toList(), StageBadges.ALL.stream().map(o -> r.count(o.badge())).toList());
    }

    public static void send(ServerPlayer p) {
        Net.send(p, new DeedPayloads.Page(page(p)));
    }

    // ---- for tests ---------------------------------------------------------------------------------------------

    public static void forTestsTeach(ServerPlayer p, Philosophy f) {
        teach(p, f);
    }

    /** What a player is after the deeds are saved and read back, or as a world from before Spore's table with this philosophy. Changes nothing. */
    public static Philosophy forTestsReload(ServerPlayer p, @javax.annotation.Nullable String before) {
        CompoundTag saved = Data.get(p.server).save(new CompoundTag(), p.server.registryAccess());
        if (before != null) {
            saved.putInt(Versioned.TAG, 1);
            saved.getCompound("Players").getCompound(p.getStringUUID()).putString("Philosophy", before);
        }
        return Philosophy.byId(Data.load(saved, p.server.registryAccess()).of(p.getUUID()).philosophy).orElseThrow();
    }

    /** What a save from before the new table says this player was, once they have logged in with it, and what is left to tell them. */
    public static List<String> forTestsTold(ServerPlayer p, String before) {
        CompoundTag saved = Data.get(p.server).save(new CompoundTag(), p.server.registryAccess());
        saved.putInt(Versioned.TAG, 1);
        saved.getCompound("Players").getCompound(p.getStringUUID()).putString("Philosophy", before);
        Row live = Data.get(p.server).of(p.getUUID());
        live.was = Data.load(saved, p.server.registryAccess()).of(p.getUUID()).was;
        String told = live.was;
        changed(p);
        return List.of(told, live.was);
    }

    public static void forTestsSettle(ServerPlayer p, List<Path> paths) {
        settle(p, paths);
    }

    public static void forTestsOldMarks(ServerPlayer p) {
        oldMarks(p);
    }

    public static void forTestsCatchUp(ServerPlayer p) {
        catchUp(p);
    }

    /** Lets a player keep these drives, as an update did. */
    public static void forTestsKept(ServerPlayer p, List<String> drives) {
        Data.get(p.server).of(p.getUUID()).drives.addAll(drives);
    }

    /** Gives a player a badge at a tier. */
    public static void forTestsBadge(ServerPlayer p, String badge, int tier) {
        Row r = Data.get(p.server).of(p.getUUID());
        Badge b = Badges.get(badge).orElseThrow();
        for (int i = 0; tier > 0 && r.count(b) < b.tiers().get(tier - 1); i++)
            if (b.distinct()) r.subjects.computeIfAbsent(badge, k -> new java.util.TreeSet<>()).add("test" + i);
            else r.sums.merge(badge, 1, Integer::sum);
        r.paid.put(badge, tier);
    }

    /** Pays badges until the player has this rank. */
    public static void forTestsRank(ServerPlayer p, int rank) {
        Row r = Data.get(p.server).of(p.getUUID());
        for (Badge b : Badges.ALL) for (int t = 1; t <= 3 && rank(p) < rank; t++) r.paid.put(b.id(), t);
    }

    /** Whether an old philosophy already moved this town|empire meter (saves from before standing that fades). */
    static boolean leaned(MinecraftServer server, String key) {
        return Data.get(server).leaned.contains(key);
    }

    public static void forTestsForget(MinecraftServer server, UUID player, UUID town) {
        Data d = Data.get(server);
        d.players.remove(player);
        d.leaned.removeIf(k -> k.startsWith(town + "|"));
        d.setDirty();
    }

    /** The saved data written out and read back, as a server restart would. */
    public static CompoundTag forTestsReload(MinecraftServer server) {
        var reg = server.registryAccess();
        return Data.load(Data.get(server).save(new CompoundTag(), reg), reg).save(new CompoundTag(), reg);
    }

    public static CompoundTag forTestsSave(MinecraftServer server) {
        return Data.get(server).save(new CompoundTag(), server.registryAccess());
    }

    // ---- saved state -------------------------------------------------------------------------------------------

    /** One player's philosophy and deeds. */
    static final class Row {
        String philosophy = "";
        /** What an update changed their philosophy from, until they have been told, or empty. */
        String was = "";
        List<Path> paths = List.of();
        /** The drives an update let them keep ({@link dev.primordia.core.voyage.DriveLicences#oldGifts}). */
        final Set<String> drives = new LinkedHashSet<>();
        /** The day the ship power was last used, or -1. */
        long powerDay = -1;
        /** What each count-once badge has counted, up to its top tier. */
        final Map<String, Set<String>> subjects = new TreeMap<>();
        final Map<String, Integer> sums = new TreeMap<>();
        /** The highest tier of each badge that has paid. */
        final Map<String, Integer> paid = new TreeMap<>();

        int count(Badge b) {
            if (b.id().equals(Badges.ALL_ROUND)) {
                int n = 0;
                for (Badge o : Badges.ALL) if (o != b && o.tier(count(o)) > 0) n++;
                return n;
            }
            return b.distinct() ? subjects.getOrDefault(b.id(), Set.of()).size() : sums.getOrDefault(b.id(), 0);
        }

        /** How many badges are at their top tier. */
        int masters() {
            return (int) Badges.ALL.stream().filter(b -> b.tier(count(b)) == Badges.TIERS).count();
        }

        /** Points come from the tiers paid, so rank, DNA and toasts always move together. */
        int points() {
            int n = 0;
            for (Badge b : Badges.ALL) n += Badges.points(paid.getOrDefault(b.id(), 0));
            return n;
        }
    }

    /** World data {@code primordia_deeds}. */
    public static final class Data extends SavedData {
        public static final String NAME = "primordia_deeds";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);

        final Map<UUID, Row> players = new LinkedHashMap<>();
        /** Town|empire pairs a philosophy has already moved the meter of. */
        final Set<String> leaned = new LinkedHashSet<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        Row of(UUID player) {
            return players.computeIfAbsent(player, k -> new Row());
        }

        Optional<Row> peek(UUID player) {
            return Optional.ofNullable(players.get(player));
        }

        private static CompoundTag ints(Map<String, Integer> m) {
            CompoundTag t = new CompoundTag();
            m.forEach(t::putInt);
            return t;
        }

        private static ListTag strings(Iterable<String> l) {
            ListTag t = new ListTag();
            for (String s : l) t.add(StringTag.valueOf(s));
            return t;
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            CompoundTag all = new CompoundTag();
            players.forEach((id, r) -> {
                CompoundTag t = new CompoundTag();
                t.putString("Philosophy", r.philosophy);
                if (!r.was.isEmpty()) t.putString("Was", r.was);
                t.put("Paths", strings(r.paths.stream().map(Path::name).toList()));
                if (!r.drives.isEmpty()) t.put("Drives", strings(r.drives));
                t.putLong("PowerDay", r.powerDay);
                CompoundTag subjects = new CompoundTag();
                r.subjects.forEach((k, v) -> subjects.put(k, strings(v)));
                t.put("Subjects", subjects);
                t.put("Sums", ints(r.sums));
                t.put("Paid", ints(r.paid));
                all.put(id.toString(), t);
            });
            tag.put("Players", all);
            tag.put("Leaned", strings(leaned));
            return Versioned.stamp(tag, SaveFormats.DEEDS);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = Versioned.upgrade(saved, SaveFormats.DEEDS);
            Data d = new Data();
            CompoundTag all = tag.getCompound("Players");
            for (String id : all.getAllKeys()) {
                CompoundTag t = all.getCompound(id);
                Row r = d.of(UUID.fromString(id));
                r.philosophy = t.getString("Philosophy");
                r.was = t.getString("Was");
                r.paths = t.getList("Paths", Tag.TAG_STRING).stream().map(x -> Path.valueOf(x.getAsString())).toList();
                for (Tag x : t.getList("Drives", Tag.TAG_STRING)) r.drives.add(x.getAsString());
                r.powerDay = t.getLong("PowerDay");
                CompoundTag subjects = t.getCompound("Subjects"), sums = t.getCompound("Sums"), paid = t.getCompound("Paid");
                for (String k : subjects.getAllKeys()) {
                    Set<String> s = new LinkedHashSet<>();
                    for (Tag x : subjects.getList(k, Tag.TAG_STRING)) s.add(x.getAsString());
                    r.subjects.put(k, s);
                }
                for (String k : sums.getAllKeys()) r.sums.put(k, sums.getInt(k));
                for (String k : paid.getAllKeys()) r.paid.put(k, paid.getInt(k));
            }
            for (Tag x : tag.getList("Leaned", Tag.TAG_STRING)) d.leaned.add(x.getAsString());
            return d;
        }
    }
}
