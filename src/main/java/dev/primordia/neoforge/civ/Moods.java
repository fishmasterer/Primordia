package dev.primordia.neoforge.civ;

import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.civ.CitySize;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.TownEffects;
import dev.primordia.core.civ.TownRoles;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.mood.MoodValue;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.sheet.StandingWork;
import dev.primordia.core.job.AutoCounts;
import dev.primordia.core.job.DayRoutine;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.money.MoneyRules;
import dev.primordia.core.sim.Resource;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeRules;
import dev.primordia.core.moment.SquareShow;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.money.Money;
import dev.primordia.neoforge.network.OpenTownHallPayload;
import dev.primordia.neoforge.network.SquarePayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Random;
import java.util.Set;
import java.util.UUID;

/**
 * The world side of a town's mood (rules in {@link TownMood} and {@link MoodState}): what the town has, the dawn of its
 * online days, who stands in the square, and what members do about it. Nothing here runs for a town with nobody on.
 */
public final class Moods {
    private Moods() {}

    /** The item protesters hold up. */
    public static final String SIGN = "protest_sign";
    private static final int TICK = 100;
    /** How far round the Hall civic objects are counted, and how far down and up. */
    private static final int CIVIC_RADIUS = 24, CIVIC_DOWN = 3, CIVIC_UP = 8;
    private static final List<TagKey<Block>> CIVIC = List.of(civic("lamps"), civic("banners"), civic("greenery"), civic("monuments"));

    private static TagKey<Block> civic(String kind) {
        return TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "civic/" + kind));
    }

    /** Who is out in the square now, and until when a street party runs. */
    private record Square(DayRoutine.Doing doing, Set<UUID> who, long until) {}

    private static final ServerScoped<Map<UUID, Square>> SQUARES = ServerScoped.of(() -> new HashMap<>()); // memory-only: protesters are picked again within 5 seconds from the saved mood; a party in progress ends early, its effect is saved

    /** What is shown in each square now, so that its end can be told. */
    private static final ServerScoped<Map<UUID, SquareShow.Kind>> SHOWN = ServerScoped.of(() -> new HashMap<>()); // memory-only: worked out again from who is in the square

    public static void register() {
        WorldClock.every(TICK, Moods::tick);
        NeoForge.EVENT_BUS.addListener(Moods::interact);
    }

    public static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.TOWN_MOODS);
    }

    // ---- reading ------------------------------------------------------------------------------------------------

    public static MoodState of(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).mood(town);
    }

    private static long online(MinecraftServer server, UUID town) {
        return TownSavedData.get(server).onlineDays(town);
    }

    private static boolean pastDusk(MinecraftServer server) {
        return DayRoutine.time(WorldClock.dayTime(server)) >= DayRoutine.DUSK_FROM;
    }

    /** What the town's daily money is multiplied by now: its Town Chests' cap, its links and its cities' tribute. */
    public static double pay(MinecraftServer server, UUID town) {
        return enabled() ? of(server, town).pay(online(server, town), pastDusk(server)) : 1;
    }

    public static double pay(MinecraftServer server, Town t) {
        return pay(server, t.id());
    }

    /** The same without a street party, for the money held cities pay. */
    public static double payWithoutParty(MinecraftServer server, Town t) {
        return enabled() ? of(server, t.id()).payWithoutParty(online(server, t.id()), pastDusk(server)) : 1;
    }

    /** The Renown the town's mood adds. */
    public static int renown(MinecraftServer server, Town t) {
        return enabled() ? of(server, t.id()).renown(online(server, t.id()), pastDusk(server)) : 0;
    }

    /** How long a piece of work takes this creature: happy citizens are quicker, unhappy ones slower. */
    public static int pace(CreatureEntity c, int ticks) {
        if (c.getServer() == null || !enabled()) return ticks;
        Optional<UUID> town = TribeRoles.tribeOf(c).map(Tribe::id).filter(id -> TownSavedData.get(c.getServer()).get(id).isPresent());
        return town.isEmpty() ? ticks : Math.max(1, (int) Math.round(ticks / of(c.getServer(), town.get()).band().work()));
    }

    /** Everything the town has to make its citizens happy or not. The decorations round the Hall ({@code civic}) are as last seen. */
    static TownMood.Needs needs(MinecraftServer server, Town t, TownMood.Civic civic) {
        Optional<Tribe> tribe = TribeSavedData.get(server).get(t.id());
        List<TownBuilding.Placed> placed = TownSavedData.get(server).buildings(t.id());
        int citizens = tribe.map(Tribe::population).orElse(0), dens = 0, stands = 0, criers = 0;
        double leisure = TownEffects.leisure(placed) + Townsfolk.leisure(server, t.id());
        if (tribe.isPresent()) {
            for (HutPlan h : TribeRoles.work(server, tribe.get()).huts()) {
                if (!h.done()) continue;
                if (h.kind() == HutKind.DEN) dens++;
                if (h.kind() == HutKind.DRUM_CIRCLE) leisure++;
                else if (h.kind().instrument().isPresent()) stands++;
            }
            if (stands > 0 && TribeRoles.work(server, tribe.get()).built(HutKind.DRUM_CIRCLE) == 0) leisure++; // an old stand does the Drum Circle's work
            for (TribeMember m : tribe.get().members()) if (m.role().equals(JobCatalogue.CRIER)) criers++;
        }
        return new TownMood.Needs(TownMood.faces(TownEffects.links(placed, Towns.size(server, t).rings, TownWards.of(server, t.id()))),
                foodDays(server, t),
                citizens, dens * TribeRules.POPULATION_PER_DEN + TownEffects.extraCitizens(placed) + dev.primordia.neoforge.vanilla.CallsTies.villageHomes(server, t),
                leisure + Math.min(1, criers), civic.plus(TownMood.civicCount(TownEffects.civic(placed))), Anthems.on() && Anthems.has(server, t.id()),
                dev.primordia.neoforge.civ.hero.Heroes.loyalty(server, t, t.id()), TownSheets.gives(server, t, StandingWork.FEAST));
    }

    /** Days the town's food store lasts. */
    public static double foodDays(MinecraftServer server, Town t) {
        return TribeSavedData.get(server).get(t.id())
                .map(tr -> AutoCounts.foodDays(tr.food(), tr.population())).orElse(0.0);
    }

    private static TownMood.Needs needs(MinecraftServer server, Town t) {
        return needs(server, t, of(server, t.id()).civic());
    }

    public static List<TownMood.Row> rows(MinecraftServer server, Town t) {
        return TownMood.rows(needs(server, t), of(server, t.id()), online(server, t.id()));
    }

    private static Optional<ServerLevel> level(MinecraftServer server, Town t) {
        return Optional.ofNullable(server.getLevel(ResourceKey.create(Registries.DIMENSION, ResourceLocation.parse(t.hall().dim()))));
    }

    static BlockPos hall(Town t) {
        return new BlockPos(t.hall().x(), t.hall().y(), t.hall().z());
    }

    /** The town's Hall, if it stands in this level. */
    public static Optional<BlockPos> hall(ServerLevel level, UUID town) {
        return TownSavedData.get(level.getServer()).get(town)
                .filter(t -> t.hall().dim().equals(level.dimension().location().toString())).map(Moods::hall);
    }

    /** Lamps, banners, flowers and monuments round the Hall, by kind; what was seen before while its chunks aren't loaded. Public for tests. */
    public static TownMood.Civic scan(MinecraftServer server, Town t, TownMood.Civic before) {
        BlockPos hall = hall(t);
        Optional<ServerLevel> level = level(server, t);
        BlockPos from = hall.offset(-CIVIC_RADIUS, -CIVIC_DOWN, -CIVIC_RADIUS), to = hall.offset(CIVIC_RADIUS, CIVIC_UP, CIVIC_RADIUS);
        if (level.isEmpty() || !level.get().hasChunksAt(from, to)) return before;
        Set<CityPlan.Plot> objects = new HashSet<>(); // a Garden is one civic object, however many flowers it has
        for (TownBuilding.Placed b : TownSavedData.get(server).buildings(t.id())) if (b.kind().civic()) objects.addAll(b.plots());
        int[] n = new int[CIVIC.size()];
        for (BlockPos at : BlockPos.betweenClosed(from, to)) {
            var state = level.get().getBlockState(at);
            if (state.isAir()) continue;
            for (int i = 0; i < n.length; i++)
                if (state.is(CIVIC.get(i)) && TownBuildings.plotAt(hall, at, CityPlan.MAX_RINGS).filter(objects::contains).isEmpty() && !TownDressLayer.dressing(level.get(), t, hall, at, state)) n[i]++; // the citizens' own lamps and trees come free
        }
        return TownMood.civicCount(n);
    }

    // ---- the dawn -----------------------------------------------------------------------------------------------

    /** The dawn of a town's new online day: yesterday's links pay out, then the mood moves and unrest takes its course. */
    public static void dawn(MinecraftServer server, Town t) {
        TownSavedData data = TownSavedData.get(server);
        long online = data.onlineDays(t.id());
        MoodState s = data.mood(t.id());
        double hero = 1 + dev.primordia.neoforge.civ.hero.Heroes.income(server, t, t.id());
        int trade = dev.primordia.core.civ.TownIncome.trade(data.buildings(t.id()), Towns.size(server, t).rings);
        int tradePay = (int) Math.round(hero * dev.primordia.core.civ.TownIncome.paid(trade, enabled() ? s.pay(online - 1, false) : 1));
        // What a town a ruler holds earns by itself goes to that ruler (HeldTowns).
        if (!dev.primordia.neoforge.civ.war.HeldTowns.income(server, t.id(), tradePay)) Money.earnFund(server, t.id(), tradePay, MoneyRules.TRADE);
        int citizens = TribeSavedData.get(server).get(t.id()).map(Tribe::population).orElse(0);
        int works = dev.primordia.core.civ.TownIncome.works(data.buildings(t.id()), Towns.size(server, t).rings, citizens, TownWards.of(server, t.id()));
        int worksPay = (int) Math.round(hero * dev.primordia.core.civ.TownIncome.paid(works, enabled() ? s.pay(online - 1, false) : 1));
        if (!dev.primordia.neoforge.civ.war.HeldTowns.income(server, t.id(), worksPay)) {
            Money.earnFund(server, t.id(), worksPay, MoneyRules.WORKS);
            if (worksPay > 0) TownWalk.paid(server, t, tradePay + worksPay);
        }
        if (!enabled()) return;
        double pays = s.pay(online - 1, false);
        if (pays != 1) level(server, t).ifPresent(level -> SquarePayload.show(level, hall(t), pays > 1 ? SquareShow.Kind.COINS : SquareShow.Kind.CHEST));
        SQUARES.get().remove(t.id());
        show(server, t);
        MoodState.Dawn d = s.dawn(needs(server, t, scan(server, t, s.civic())), online, Arrivals.comfortable(server, t.id()));
        if (dev.primordia.neoforge.civ.act.GrandActs.quiet(server, t.id())) { // a Quiet Day that is still on: nobody is unhappier than it says, and nobody protests
            data.putMood(t.id(), d.state().quieted(dev.primordia.core.civ.act.GrandActTuning.now().get("quiet_day_mood")));
            return;
        }
        data.putMood(t.id(), d.state());
        TownMood.Band was = s.band(), now = d.state().band();
        Component wants = want(d.state().unrest().cause());
        switch (d.news()) {
            case PROTEST -> tell(server, t, "protest", t.name(), wants);
            case PROTEST_OVER -> tell(server, t, "protest_over", t.name());
            case RIOT -> tell(server, t, "riot", t.name());
            case RIOT_OVER -> {
                answered(server, t);
                tell(server, t, "riot_over", t.name());
            }
            case PROMISE_KEPT -> tell(server, t, "promise_kept", t.name());
            case PROMISE_BROKEN -> tell(server, t, "promise_broken", t.name());
            case NONE -> {
                if (was != now) Notify.newsAll(server, RivalCities.members(server, t), now.ordinal() < was.ordinal() ? Notify.Tone.NEWS : Notify.Tone.NOTE,
                        "civ.mood.now", t.name(), bandName(now));
            }
        }
    }

    private static void tell(MinecraftServer server, Town t, String key, Object... args) {
        Notify.eventAll(server, RivalCities.members(server, t).stream().filter(m -> server.getPlayerList().getPlayer(m) != null).toList(),
                "town", "civ.mood." + key, args);
    }

    /** The mood after the next dawn if nothing changes till then. */
    public static double tomorrow(MinecraftServer server, Town t) {
        return of(server, t.id()).dawn(needs(server, t), online(server, t.id()) + 1, Arrivals.comfortable(server, t.id())).state().mood();
    }

    /** What the dawn's money is multiplied by: today's mood pays for today. */
    static double payAtDawn(MinecraftServer server, UUID town) {
        return enabled() ? of(server, town).pay(online(server, town), false) : 1;
    }

    static Component bandName(TownMood.Band b) {
        return Component.translatable("primordia.ui.town.mood.band." + b.id());
    }

    static Component want(TownMood.Source s) {
        return Component.translatable("primordia.ui.town.mood.want." + s.id());
    }

    // ---- the square ---------------------------------------------------------------------------------------------

    /** What the town's square asks of this citizen now, if anything. */
    public static Optional<DayRoutine.Doing> square(UUID town, UUID citizen) {
        Square s = SQUARES.get().get(town);
        return s != null && s.who().contains(citizen) ? Optional.of(s.doing()) : Optional.empty();
    }

    public static TownMood.Source cause(MinecraftServer server, UUID town) {
        return of(server, town).unrest().cause();
    }

    static void tick(MinecraftServer server) {
        for (Town t : TownSavedData.get(server).all()) tick(server, t);
    }

    /** What a town's square shows now (docs/town-mood.md, "In the square"). */
    public static SquareShow.Kind showing(MinecraftServer server, UUID town) {
        Square s = SQUARES.get().get(town);
        if (s == null || s.who().isEmpty()) return SquareShow.Kind.NONE;
        return s.doing() == DayRoutine.Doing.PARTY ? SquareShow.Kind.PARTY : of(server, town).unrest().kind() == MoodState.Kind.RIOT ? SquareShow.Kind.RIOT : SquareShow.Kind.PROTEST;
    }

    /** The people were answered: lamps come back in the square. */
    private static void answered(MinecraftServer server, Town t) {
        level(server, t).ifPresent(level -> level.playSound(null, hall(t), PrimordiaSounds.CITY_LAMPS_BACK.get(), SoundSource.NEUTRAL, 1.5f, 1));
    }

    /** Tells those near the square what it shows, and once that it is over. */
    private static void show(MinecraftServer server, Town t) {
        SquareShow.Kind now = showing(server, t.id()), was = now == SquareShow.Kind.NONE ? SHOWN.get().remove(t.id()) : SHOWN.get().put(t.id(), now);
        if (now == SquareShow.Kind.NONE && was == null) return;
        level(server, t).ifPresent(level -> {
            SquarePayload.show(level, hall(t), now);
            if (now == SquareShow.Kind.RIOT && was != now) level.playSound(null, hall(t), PrimordiaSounds.CITY_LAMPS_OUT.get(), SoundSource.NEUTRAL, 1.5f, 1);
            if (now == SquareShow.Kind.RIOT) level.playSound(null, hall(t), PrimordiaSounds.SIEGE_DRUM.get(), SoundSource.NEUTRAL, 0.6f, 0.8f);
            if (now == SquareShow.Kind.PARTY) level.playSound(null, hall(t), PrimordiaSounds.FESTIVAL_BASS.get(), SoundSource.BLOCKS, 0.6f, 1);
        });
    }

    /** Picks who stands in the square, sees whether what they want was put right, and shows how citizens feel. Public for tests. */
    public static void tick(MinecraftServer server, Town t) {
        gather(server, t);
        show(server, t);
    }

    private static void gather(MinecraftServer server, Town t) {
        Map<UUID, Square> squares = SQUARES.get();
        Square old = squares.get(t.id());
        long now = server.overworld().getGameTime();
        boolean party = old != null && old.doing() == DayRoutine.Doing.PARTY && now < old.until();
        if (!party) squares.remove(t.id());
        Optional<ServerLevel> level = level(server, t);
        Optional<Tribe> tribe = TribeSavedData.get(server).get(t.id());
        List<ServerPlayer> on = new ArrayList<>();
        for (UUID m : RivalCities.members(server, t)) {
            ServerPlayer p = server.getPlayerList().getPlayer(m);
            if (p != null) on.add(p);
        }
        if (!enabled() || on.isEmpty() || level.isEmpty() || tribe.isEmpty()) return;
        TownSavedData data = TownSavedData.get(server);
        MoodState s = data.mood(t.id());
        List<TownMood.Row> rows = rows(server, t);
        MoodState seen = s.seen(rows);
        if (seen != s) {
            data.putMood(t.id(), seen);
            s = seen;
            tell(server, t, "protest_over", t.name());
        }
        Optional<MoodState> cheered = dev.primordia.neoforge.civ.rival.CityAsks.cheered(server, t, s, rows);
        if (cheered.isPresent()) {
            s = cheered.get();
            data.putMood(t.id(), s);
        }
        long online = data.onlineDays(t.id());
        if (!party && protesting(s, online, DayRoutine.time(WorldClock.dayTime(server)))) {
            Set<UUID> who = pick(level.get(), tribe.get(), online);
            squares.put(t.id(), new Square(DayRoutine.Doing.PROTEST, who, now));
            // It counts once it stood in the square with one of the town's players about to see it.
            boolean stands = who.stream().map(level.get()::getEntity).anyMatch(e -> e != null && e.distanceToSqr(hall(t).getCenter()) < 16 * 16);
            double range = MoodValue.PROTEST_RANGE.get();
            if (stands && on.stream().anyMatch(p -> p.level() == level.get() && p.distanceToSqr(hall(t).getCenter()) < range * range))
                data.putMood(t.id(), s.stood());
        }
        feelings(level.get(), tribe.get(), s, rows);
    }

    /** A protest stands from noon to dusk, a riot from dawn to dusk. */
    static boolean protesting(MoodState s, long online, int time) {
        if (time >= DayRoutine.DUSK_FROM) return false;
        return s.unrest().kind() == MoodState.Kind.PROTEST ? time >= DayRoutine.DAY / 4 : s.rioting(online, false);
    }

    /** The day's protesters: grown citizens who aren't guards, the same ones all day. */
    private static Set<UUID> pick(ServerLevel level, Tribe t, long online) {
        List<UUID> may = new ArrayList<>();
        for (TribeMember m : t.members())
            if (!m.role().equals(Roles.GUARD) && level.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive() && !c.isBaby()) may.add(m.id());
        may.sort(Comparator.comparingLong(id -> roll(t.id(), id, online)));
        return Set.copyOf(may.subList(0, MoodState.protesters(t.population(), may.size())));
    }

    /** A number for one citizen on one day of one town, the same whenever it is asked. */
    private static long roll(UUID town, UUID citizen, long online) {
        return new Random(town.getLeastSignificantBits() ^ citizen.getMostSignificantBits() * 31 ^ online * 0x9E3779B97F4A7C15L).nextLong();
    }

    /** In a weary town one citizen in three shows what is wrong; in a joyful one they hop for joy now and then. */
    private static void feelings(ServerLevel level, Tribe t, MoodState s, List<TownMood.Row> rows) {
        Optional<TownMood.Row> worst = s.band().atLeast(TownMood.Band.RESTLESS) ? Optional.empty() : MoodState.worst(rows);
        int i = 0;
        for (TribeMember m : t.members()) {
            i++;
            if (!(level.getEntity(m.id()) instanceof CreatureEntity c)) continue;
            if (square(t.id(), m.id()).isPresent()) continue; // the square's own goal sets it
            if (worst.isPresent() && i % 3 == 0) c.setStatus(dev.primordia.core.companion.StatusBoard.Reason.MOOD, worst.get().source().id());
            else if (c.hasStatus(dev.primordia.core.companion.StatusBoard.Reason.MOOD)) c.clearStatus(dev.primordia.core.companion.StatusBoard.Reason.MOOD);
            if (s.band() == TownMood.Band.JOYFUL && !WorldClock.isNight(level.getServer()) && level.getRandom().nextInt(40) == 0) c.celebrate();
        }
    }

    /** Using a protester says what they want; sneaking, a member who may lead the town's works promises it. */
    private static void interact(PlayerInteractEvent.EntityInteract e) {
        if (e.getHand() != InteractionHand.MAIN_HAND || !(e.getEntity() instanceof ServerPlayer p) || !(e.getTarget() instanceof CreatureEntity c)) return;
        Optional<UUID> town = TribeRoles.tribeOf(c).map(Tribe::id).filter(id -> square(id, c.getUUID()).filter(d -> d == DayRoutine.Doing.PROTEST).isPresent());
        Optional<Town> t = town.flatMap(id -> TownSavedData.get(p.server).get(id));
        if (t.isEmpty()) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        boolean ours = RivalCities.members(p.server, t.get()).contains(p.getUUID());
        if (ours && p.isShiftKeyDown()) promise(p, t.get());
        else Notify.bar(p, Notify.Tone.NOTE, ours && of(p.server, t.get().id()).unrest().kind() == MoodState.Kind.PROTEST ? "civ.mood.wants" : "civ.mood.wants_other",
                want(cause(p.server, t.get().id())));
    }

    // ---- what members do ----------------------------------------------------------------------------------------

    private static boolean refuse(ServerPlayer p, String key, Object... args) {
        Notify.bar(p, Notify.Tone.DANGER, "civ.mood." + key, args);
        return false;
    }

    /** Promises what the protest is for: they go home, and wait two online days for it. Returns whether it was made. */
    public static boolean promise(ServerPlayer p, Town t) {
        if (!enabled() || !dev.primordia.neoforge.civ.Roles.check(p, t, TownRoles.Act.BUILD)) return false;
        TownSavedData data = TownSavedData.get(p.server);
        Optional<MoodState> next = data.mood(t.id()).promised(data.onlineDays(t.id()));
        if (next.isEmpty()) return refuse(p, "no_protest");
        data.putMood(t.id(), next.get());
        SQUARES.get().remove(t.id());
        show(p.server, t);
        answered(p.server, t);
        tell(p.server, t, "promised", p.getGameProfile().getName(), want(next.get().promise().orElseThrow().source()), MoodValue.PROMISE_DAYS.whole());
        return true;
    }

    /** Throws a street party in the square: food from the store, money from the fund or the player. Returns whether it began. */
    public static boolean party(ServerPlayer p, Town t) {
        MinecraftServer server = p.server;
        if (!enabled() || !dev.primordia.neoforge.civ.Roles.check(p, t, TownRoles.Act.BUILD)) return false;
        TownSavedData data = TownSavedData.get(server);
        long online = data.onlineDays(t.id());
        MoodState s = data.mood(t.id());
        Optional<Tribe> tribe = TribeSavedData.get(server).get(t.id());
        Optional<ServerLevel> level = level(server, t);
        if (tribe.isEmpty() || level.isEmpty()) return false;
        if (s.rioting(online, pastDusk(server))) return refuse(p, "party_riot");
        if (s.partyWait(online) > 0) return refuse(p, "party_wait", s.partyWait(online));
        if (WorldClock.isNight(server)) return refuse(p, "party_night");
        int food = MoodValue.PARTY_FOOD.whole(), price = MoodValue.PARTY_CREDITS.whole();
        if (tribe.get().food() < food) return refuse(p, "party_food", food);
        if (price > 0 && !Money.payForTown(p, t.id(), price, MoneyRules.PARTY)) return refuse(p, "party_money", Money.text(price));
        Tribes.takeFood(server, t.id(), food);
        data.putMood(t.id(), s.party(online));
        // Citizens within earshot of the square come, most of them, as many as there is room for.
        Set<UUID> guests = new HashSet<>();
        double range = MoodValue.PARTY_RADIUS.get();
        for (TribeMember m : tribe.get().members())
            if (guests.size() < MoodValue.PARTY_CAPACITY.whole() && level.get().getEntity(m.id()) instanceof CreatureEntity c && c.isAlive()
                    && c.distanceToSqr(hall(t).getCenter()) <= range * range && new Random(roll(t.id(), m.id(), online)).nextDouble() < MoodValue.PARTY_CHANCE.get())
                guests.add(m.id());
        SQUARES.get().put(t.id(), new Square(DayRoutine.Doing.PARTY, Set.copyOf(guests), server.overworld().getGameTime() + MoodValue.PARTY_TICKS.whole()));
        level.get().playSound(null, hall(t), PrimordiaSounds.TOWN_BELL.get(), SoundSource.BLOCKS, 1.5f, 1.3f);
        show(server, t);
        Anthems.play(server, t.id());
        tell(server, t, "party", p.getGameProfile().getName(), t.name());
        return true;
    }

    // ---- what happens to the town -------------------------------------------------------------------------------

    /** A festival was held: it lifts the mood by its stars, and sends protesters home. */
    public static void festival(MinecraftServer server, Town t, int stars) {
        if (!enabled()) return;
        TownSavedData data = TownSavedData.get(server);
        data.putMood(t.id(), data.mood(t.id()).festival(data.onlineDays(t.id()), stars));
    }

    /** A Quiet Day ({@code act.GrandActs}): nobody in the town is unhappier than {@code least}, and everyone goes home. */
    public static void quiet(MinecraftServer server, Town t, double least) {
        if (!enabled()) return;
        TownSavedData data = TownSavedData.get(server);
        data.putMood(t.id(), data.mood(t.id()).quieted(least));
    }

    /** A raid on the town was beaten or lost: newcomers and scenes go by it. */
    public static void raid(MinecraftServer server, Town t, boolean beaten) {
        if (!enabled()) return;
        TownSavedData data = TownSavedData.get(server);
        data.putMood(t.id(), data.mood(t.id()).raid(data.onlineDays(t.id()), beaten));
    }

    // ---- the Hall's page ----------------------------------------------------------------------------------------

    public static OpenTownHallPayload.Mood view(ServerPlayer p, Town t) {
        if (!enabled()) return OpenTownHallPayload.Mood.NONE;
        MinecraftServer server = p.server;
        long online = online(server, t.id());
        MoodState s = of(server, t.id());
        TownMood.Needs needs = needs(server, t);
        List<TownMood.Row> rows = TownMood.rows(needs, s, online);
        TownMood.Faces faces = TownMood.Faces.of(needs.links(), rows);
        boolean riot = s.rioting(online, pastDusk(server)), may = dev.primordia.neoforge.civ.Roles.may(server, t, p.getUUID(), TownRoles.Act.BUILD);
        List<OpenTownHallPayload.MoodRow> lines = new ArrayList<>();
        for (TownMood.Row r : rows) lines.add(new OpenTownHallPayload.MoodRow(r.source().id(), r.value(), r.have(), r.need()));
        String unrest = riot ? "riot" : s.unrest().kind() == MoodState.Kind.PROTEST ? "protest" : s.promise().isPresent() ? "promise" : "";
        String cause = s.promise().map(MoodState.Promise::source).orElse(s.unrest().cause()).id();
        return new OpenTownHallPayload.Mood(s.band().id(), (int) Math.round(s.mood()), (int) Math.round(TownMood.target(rows)), faces.happy(), faces.unhappy(),
                (int) Math.round(s.pay(online, pastDusk(server)) * 100), lines, unrest, cause, s.partying(online), s.partyWait(online), may,
                MoodValue.PARTY_FOOD.whole(), MoodValue.PARTY_CREDITS.whole());
    }
}
