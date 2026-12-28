package dev.primordia.neoforge.wild.events;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.content.ContentRegistry;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.wild.events.EventCreatureRules;
import dev.primordia.core.wild.events.EventLedger;
import dev.primordia.core.wild.events.WildEvent;
import dev.primordia.core.wild.events.WildEventKind;
import dev.primordia.core.wild.events.WildEvents;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.core.wild.spawn.TimeOfDay;
import dev.primordia.core.wild.spawn.Weather;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.neoforge.content.ContentType;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.wild.spawn.HabitatCodecs;
import dev.primordia.neoforge.wild.spawn.SpawnProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.server.ServerStoppingEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The director of wild events (brief L, {@code docs/wild-events.md}). Once a second it walks the areas of the overworld
 * that hold a player; each event file asks, on its own clock, whether it starts in an area. An event belongs to its area:
 * one at a time there, one of each kind a day, the same for everyone near. Every event warns for ten seconds first, and
 * never starts in claimed land, by a fight or raid, or for an area whose players are all away.
 */
public final class WildEventDirector {
    private WildEventDirector() {}

    /** Entity tag on everything an event brings. A tagged entity with no live event (a restart) never comes back. */
    public static final String TAG = "primordia_wild_event";

    public static final ContentRegistry<WildEvent> REGISTRY = new ContentRegistry<>("wild_events");

    static final Codec<WildEvent> CODEC = RecordCodecBuilder.create(i -> i.group(
            WorldCodecs.byId(WildEventKind::byId, WildEventKind::id, "wild event kind").fieldOf("kind").forGetter(WildEvent::kind),
            Codec.DOUBLE.optionalFieldOf("check_minutes", 1.0).forGetter(WildEvent::checkMinutes),
            Codec.DOUBLE.fieldOf("chance").forGetter(WildEvent::chance),
            Codec.INT.optionalFieldOf("duration_seconds", 60).forGetter(WildEvent::durationSeconds),
            Codec.INT.optionalFieldOf("cooldown_days", 1).forGetter(WildEvent::cooldownDays),
            HabitatCodecs.enumSet(TimeOfDay.class).optionalFieldOf("time", Set.of()).forGetter(WildEvent::times),
            HabitatCodecs.enumSet(Weather.class).optionalFieldOf("weather", Set.of()).forGetter(WildEvent::weather),
            HabitatCodecs.WHERE.optionalFieldOf("where", Niche.Where.ANY).forGetter(WildEvent::where),
            HabitatCodecs.listOrOne(Codec.STRING).optionalFieldOf("stages", List.of(Stage.CREATURE)).forGetter(e -> List.copyOf(e.stages())),
            Codec.unboundedMap(Codec.STRING, Codec.DOUBLE).optionalFieldOf("numbers", Map.of()).forGetter(WildEvent::numbers)
    ).apply(i, (kind, check, chance, duration, cooldown, time, weather, where, stages, numbers) ->
            new WildEvent(kind, check, chance, duration, cooldown, time, weather, where, Set.copyOf(stages), numbers)));

    /** The scene for each kind, made fresh for every try. */
    private static final Map<WildEventKind, Supplier<Scene>> SCENES = Map.of(
            WildEventKind.NIGHT_LURKER, NightLurkerScene::new,
            WildEventKind.TIDEMAW, TidemawScene::new,
            WildEventKind.STARFALL, StarfallScene::new,
            WildEventKind.VISITORS, VisitorsScene::new,
            WildEventKind.RAIN_STORM, RainStormScene::new,
            WildEventKind.CREATURE_ATTACK, CreatureAttackScene::new);

    /** One event running now. */
    public static final class Live {
        public final WildEvent def;
        public final ServerLevel level;
        public final long area;
        public final BlockPos anchor;
        final Scene scene;
        long beginsAt;
        long endsAt;
        boolean begun;
        /** Everyone who took part (hurt its creature, braced its lunge, struck its ship): they share the reward. */
        public final Set<UUID> takers = new HashSet<>();
        public final List<Entity> creatures = new ArrayList<>();
        /** Set by the game tests: only these may be its targets, so it never touches a neighbouring test. Null: anyone. */
        @Nullable Set<UUID> only;

        Live(WildEvent def, ServerLevel level, long area, BlockPos anchor, Scene scene, long beginsAt, long endsAt) {
            this.def = def;
            this.level = level;
            this.area = area;
            this.anchor = anchor;
            this.scene = scene;
            this.beginsAt = beginsAt;
            this.endsAt = endsAt;
        }

        public WildEventKind kind() { return def.kind(); }

        public boolean begun() { return begun; }

        /** Ticks since the lead-in ended. */
        public long age() { return WorldClock.now(level.getServer()) - beginsAt; }

        /** Everyone who sees it: online players in the area, or close to its edge (a test's own players, in a test). */
        public List<ServerPlayer> audience() {
            if (only == null) return WildEventDirector.audience(level, area);
            List<ServerPlayer> out = new ArrayList<>();
            for (UUID id : only) if (level.getPlayerByUUID(id) instanceof ServerPlayer p) out.add(p);
            return out;
        }

        /** Marks {@code e} as this event's, so a restart never leaves it behind. */
        public <E extends Entity> E own(E e) {
            e.addTag(TAG);
            creatures.add(e);
            WildEventData.get(level.getServer()).update(l -> l.runningIn(area)
                    .map(r -> l.updated(r.withCreatures(creatures.stream().map(Entity::getUUID).toList()))).orElse(l));
            return e;
        }

        /** Whether its creatures may go for {@code e}. */
        public boolean allows(Entity e) {
            return only == null || only.contains(e.getUUID());
        }

        /**
         * Whether its creatures may go for {@code p}: someone it may touch at all ({@link #prey}) whose stage the event
         * lists, or who struck it first. A Tribe-stage player watching a Night Lurker is left alone unless they join in.
         */
        public boolean mayHunt(ServerPlayer p) {
            return allows(p) && prey(p) && EventCreatureRules.mayHunt(def.counts(Stages.current(p)), takers.contains(p.getUUID()));
        }

        /** Ends it early, from inside its scene. */
        public void finish() {
            endsAt = Math.min(endsAt, WorldClock.now(level.getServer()));
        }
    }

    private static final ServerScoped<Map<Long, Live>> LIVE = ServerScoped.of(LinkedHashMap::new); // memory-only: the saved ledger knows what runs, and a restart ends it
    /** Where each player last moved, and when: a player who stands still for two minutes is away. */
    private static final ServerScoped<Map<UUID, Object[]>> MOVED = ServerScoped.of(HashMap::new); // memory-only: a fresh start counts nobody as away
    private static final ServerScoped<boolean[]> STARTED = ServerScoped.of(() -> new boolean[1]); // memory-only: the restart clean-up has run

    public static void register(IEventBus modBus) {
        ContentPipeline.register(ContentType.of("wild_events", CODEC, REGISTRY));
        StarfallScene.register(modBus);
        HerdWeatherGoal.register();
        WorldClock.every(1, WildEventDirector::tickLive);
        WorldClock.every(20, WildEventDirector::second);
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (!e.getLevel().isClientSide() && e.getEntity().getTags().contains(TAG) && find(e.getEntity()) == null) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(WildEventDirector::incoming);
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity().level().isClientSide()) return;
            Live live = find(e.getEntity());
            if (live != null) live.scene.died(live, e.getEntity(), e.getSource());
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppingEvent e) -> stopAll(e.getServer()));
        // A tribe's prowlers roll at nightfall, on this switch and file (behaviour as before).
        NeoForge.EVENT_BUS.addListener((dev.primordia.api.event.WorldClockEvent.NightFell e) -> {
            if (enabled(WildEventKind.NIGHT_PROWLERS))
                dev.primordia.neoforge.tribe.NightProwlers.nightfall(e.getServer(), (int) Math.round(event(WildEventKind.NIGHT_PROWLERS).chance() * 100));
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post e) -> {
            if (e.getEntity() instanceof ServerPlayer p) SummonHelp.hurt(p, e.getSource());
        });
    }

    /** The creatures the Visitors lifted, newest last: brief F's zoo catalogue shows them as "taken by Visitors". */
    public static List<EventLedger.Taken> takenByVisitors(MinecraftServer server) {
        return WildEventData.get(server).get().taken();
    }

    // ---- settings -------------------------------------------------------------------------------------------------

    public static boolean enabled(WildEventKind kind) {
        // The master switch is for the new set pieces: a server that turned them off did not ask to lose tribe raids
        // and prowlers, which only moved here; their own switches (and raids) still govern them.
        if (kind.driver() != WildEventKind.Driver.TRIBE && !PrimordiaConfig.get(PrimordiaConfig.WILD_EVENTS)) return false;
        return PrimordiaConfig.get(switch (kind) {
            case NIGHT_LURKER -> PrimordiaConfig.WILD_EVENT_NIGHT_LURKER;
            case TIDEMAW -> PrimordiaConfig.WILD_EVENT_TIDEMAW;
            case STARFALL -> PrimordiaConfig.WILD_EVENT_STARFALL;
            case VISITORS -> PrimordiaConfig.WILD_EVENT_VISITORS;
            case RAIN_STORM -> PrimordiaConfig.WILD_EVENT_RAIN_STORM;
            case CREATURE_ATTACK -> PrimordiaConfig.WILD_EVENT_CREATURE_ATTACK;
            case SUMMON_HELP -> PrimordiaConfig.WILD_EVENT_SUMMON_HELP;
            case TRIBE_RAID -> PrimordiaConfig.WILD_EVENT_TRIBE_RAID;
            case NIGHT_PROWLERS -> PrimordiaConfig.WILD_EVENT_NIGHT_PROWLERS;
            case FOOD_THIEF -> PrimordiaConfig.WILD_EVENT_FOOD_THIEF;
        });
    }

    /** Kinds that fight: off on Peaceful or with mob spawning off, as raids are. */
    static boolean hostile(WildEventKind kind) {
        return kind == WildEventKind.NIGHT_LURKER || kind == WildEventKind.TIDEMAW || kind == WildEventKind.CREATURE_ATTACK;
    }

    static boolean relaxed() {
        return PrimordiaConfig.get(PrimordiaConfig.RELAXED_FIGHTS);
    }

    /** The loaded file for a kind, or a built-in default when no data pack names it. */
    public static WildEvent event(WildEventKind kind) {
        for (WildEvent e : REGISTRY.all().values()) if (e.kind() == kind) return e;
        return DEFAULTS.get(kind);
    }

    private static final Niche.Where SKY = new Niche.Where(true, null, null, null, null, List.of(), List.of(), null, 0, false);
    static final Map<WildEventKind, WildEvent> DEFAULTS = Map.ofEntries(
            Map.entry(WildEventKind.NIGHT_LURKER, new WildEvent(WildEventKind.NIGHT_LURKER, 1, 0.15, 240, 1, Set.of(TimeOfDay.NIGHT), Set.of(), SKY,
                    Set.of(Stage.CREATURE), Map.of())),
            Map.entry(WildEventKind.TIDEMAW, new WildEvent(WildEventKind.TIDEMAW, 1, 0.1, 75, 1, Set.of(), Set.of(), Niche.Where.ANY,
                    Set.of(Stage.CREATURE), Map.of("dusk_factor", 2.0, "deep_factor", EventCreatureRules.DEEP_FACTOR, "site_distance", 16.0))),
            Map.entry(WildEventKind.STARFALL, new WildEvent(WildEventKind.STARFALL, 1, 0.06, 90, 1, Set.of(TimeOfDay.NIGHT), Set.of(Weather.CLEAR), SKY,
                    Set.of(Stage.CREATURE, Stage.TRIBE, Stage.CIVILIZATION, Stage.VOYAGE), Map.of())),
            Map.entry(WildEventKind.VISITORS, new WildEvent(WildEventKind.VISITORS, 1, 0.04, 30, 3, Set.of(), Set.of(), SKY,
                    Set.of(Stage.CREATURE, Stage.TRIBE), Map.of())),
            Map.entry(WildEventKind.RAIN_STORM, new WildEvent(WildEventKind.RAIN_STORM, 1, 0.04, 150, 1, Set.of(), Set.of(), Niche.Where.ANY,
                    Set.of(Stage.CREATURE), Map.of())),
            Map.entry(WildEventKind.CREATURE_ATTACK, new WildEvent(WildEventKind.CREATURE_ATTACK, 1, 0.06, 120, 1, Set.of(), Set.of(), SKY,
                    Set.of(Stage.CREATURE), Map.of("site_distance", 48.0))),
            Map.entry(WildEventKind.SUMMON_HELP, new WildEvent(WildEventKind.SUMMON_HELP, 1, 1.0, 60, 1, Set.of(), Set.of(), Niche.Where.ANY,
                    Set.of(Stage.CREATURE), Map.of("range", EventCreatureRules.SUMMON_RANGE, "helpers", (double) EventCreatureRules.SUMMON_HELPERS))),
            Map.entry(WildEventKind.TRIBE_RAID, new WildEvent(WildEventKind.TRIBE_RAID, 1, dev.primordia.core.tribe.RivalRaidRules.NIGHTLY_CHANCE, 180, 2,
                    Set.of(TimeOfDay.NIGHT), Set.of(), Niche.Where.ANY, Set.of(Stage.TRIBE), Map.of())),
            Map.entry(WildEventKind.NIGHT_PROWLERS, new WildEvent(WildEventKind.NIGHT_PROWLERS, 1, dev.primordia.core.tribe.NightRules.CHANCE / 100.0, 600, 1,
                    Set.of(TimeOfDay.NIGHT), Set.of(), Niche.Where.ANY, Set.of(Stage.TRIBE), Map.of())),
            Map.entry(WildEventKind.FOOD_THIEF, new WildEvent(WildEventKind.FOOD_THIEF, 1, dev.primordia.core.tribe.ThiefRules.CHANCE, 300, 1,
                    Set.of(TimeOfDay.DAY), Set.of(), Niche.Where.ANY, Set.of(Stage.TRIBE), Map.of())));

    // ---- what is running ------------------------------------------------------------------------------------------

    /** The event an entity belongs to, or null. */
    @Nullable
    public static Live find(Entity e) {
        if (!e.getTags().contains(TAG) || e.level().getServer() == null) return null;
        UUID id = e.getUUID();
        for (Live l : LIVE.get().values()) for (Entity c : l.creatures) if (c.getUUID().equals(id)) return l;
        return null;
    }

    /** The Starfall Shard block. */
    public static net.minecraft.world.level.block.Block shardBlock() {
        return StarfallScene.SHARD.get();
    }

    public static boolean isEventCreature(Entity e) {
        return e.getTags().contains(TAG);
    }

    /** The event running in the area round {@code pos}, if any. */
    public static Optional<Live> at(Level level, BlockPos pos) {
        Live l = LIVE.get().get(WildEvents.area(pos.getX(), pos.getZ()));
        return l != null && l.level == level ? Optional.of(l) : Optional.empty();
    }

    /** Whether falling stars send herds near {@code pos} for cover right now. */
    public static boolean coverNear(Level level, BlockPos pos) {
        return at(level, pos).map(l -> l.scene.sendsForCover()).orElse(false);
    }

    public static List<Live> running() {
        return List.copyOf(LIVE.get().values());
    }

    static List<ServerPlayer> audience(ServerLevel level, long area) {
        int x0 = WildEvents.areaX(area) * WildEvents.AREA_BLOCKS - 32, z0 = WildEvents.areaZ(area) * WildEvents.AREA_BLOCKS - 32;
        int x1 = x0 + WildEvents.AREA_BLOCKS + 64, z1 = z0 + WildEvents.AREA_BLOCKS + 64;
        List<ServerPlayer> out = new ArrayList<>();
        for (ServerPlayer p : level.players())
            if (!p.isSpectator() && p.getX() >= x0 && p.getX() < x1 && p.getZ() >= z0 && p.getZ() < z1) out.add(p);
        return out;
    }

    // ---- the clock ------------------------------------------------------------------------------------------------

    static void second(MinecraftServer server) {
        if (!STARTED.get()[0]) {
            STARTED.get()[0] = true;
            // Anything that was on when the server last stopped has ended; its creatures are refused as they load.
            WildEventData.get(server).update(EventLedger::restarted);
        }
        StarfallScene.expireShards(server);
        long now = WorldClock.now(server);
        for (ServerPlayer p : server.getPlayerList().getPlayers()) {
            Object[] m = MOVED.get().get(p.getUUID());
            if (m == null || ((Vec3) m[0]).distanceToSqr(p.position()) > 0.25 || (float) m[2] != p.getYRot())
                MOVED.get().put(p.getUUID(), new Object[]{p.position(), now, p.getYRot()});
        }
        // A tribe's rival raid rolls on this clock and switch, as it did on its own (it was never kept from the test world).
        if (enabled(WildEventKind.TRIBE_RAID)) dev.primordia.neoforge.tribe.RivalRaids.nightlyRoll(server, event(WildEventKind.TRIBE_RAID).chance());
        if (enabled(WildEventKind.FOOD_THIEF) && !dev.primordia.neoforge.util.SharedTestWorld.is(server))
            dev.primordia.neoforge.tribe.FoodThieves.dayRoll(server, event(WildEventKind.FOOD_THIEF).chance());
        if (!PrimordiaConfig.get(PrimordiaConfig.WILD_EVENTS) || dev.primordia.neoforge.util.SharedTestWorld.is(server)) return;
        ServerLevel level = server.overworld();
        Map<Long, List<ServerPlayer>> byArea = new LinkedHashMap<>();
        for (ServerPlayer p : level.players())
            if (!p.isSpectator()) byArea.computeIfAbsent(WildEvents.area(p.getBlockX(), p.getBlockZ()), k -> new ArrayList<>()).add(p);
        // Every kind asks, from its file or, with none (a data pack that ships only some files), from its default.
        List<WildEvent> events = new ArrayList<>();
        for (WildEventKind k : WildEventKind.values()) if (k.driver() == WildEventKind.Driver.AREA) events.add(event(k));
        for (var a : byArea.entrySet()) {
            if (LIVE.get().containsKey(a.getKey())) continue;
            for (WildEvent e : events) {
                // Each file asks on its own clock: once in every checkTicks, in the second that crosses it.
                if (now % e.checkTicks() >= 20) continue;
                if (tryStart(level, a.getKey(), a.getValue(), e, now / e.checkTicks(), false) != null) break;
            }
        }
    }

    /** Whether {@code p} counts as about: not standing still for two minutes, asleep, in a pausing screen or a boss fight. */
    static boolean awake(ServerPlayer p) {
        if (!p.isAlive() || p.isSleeping() || p.isSpectator()) return false;
        if (dev.primordia.neoforge.form.EditorSafety.isSafe(p)) return false;
        if (dev.primordia.neoforge.entity.BossRecovery.fights(p)) return false;
        Object[] m = MOVED.get().get(p.getUUID());
        return m == null || WorldClock.now(p.server) - (long) m[1] < WildEvents.IDLE_TICKS;
    }

    /** Whether {@code p} brings {@code e} to their area: their stage counts, and a Spawnling never does. */
    static boolean eligible(ServerPlayer p, WildEvent e) {
        return dev.primordia.neoforge.form.Forms.isEvolved(p) && !Stages.isSpawnling(p) && e.counts(Stages.current(p));
    }

    /**
     * Tries to start {@code e} in {@code area} for these players. With {@code force} (tests, the test menu) the roll,
     * the time, weather and cooldowns are skipped; the place must still suit the scene. Returns the live event or null.
     */
    @Nullable
    static Live tryStart(ServerLevel level, long area, List<ServerPlayer> players, WildEvent e, long checkIndex, boolean force) {
        return tryStart(level, area, players, e, checkIndex, force, null);
    }

    /** As above; {@code only}, for a game test, keeps the event to those players, in an area of its own. */
    @Nullable
    static Live tryStart(ServerLevel level, long area, List<ServerPlayer> players, WildEvent e, long checkIndex, boolean force, @Nullable Set<UUID> only) {
        MinecraftServer server = level.getServer();
        if (LIVE.get().containsKey(area)) return null;
        if (!force) {
            if (!enabled(e.kind()) || hostile(e.kind()) && !PrimordiaConfig.hostileAllowed(server)) return null;
            if (WildEventData.get(server).get().refusal(area, e, WorldClock.day(server)) != null) return null;
        }
        List<ServerPlayer> eligible = new ArrayList<>();
        for (ServerPlayer p : players) if (eligible(p, e)) eligible.add(p);
        eligible.sort(Comparator.comparing(Entity::getUUID));
        List<ServerPlayer> awake = eligible.stream().filter(WildEventDirector::awake).toList();
        if (awake.isEmpty()) return null;
        ServerPlayer anchor = null;
        String whereBlocked = "nowhere fits";
        for (ServerPlayer p : awake) {
            String why = force ? null : WildEvents.whereBlocked(e.where(), SpawnProbe.point(level, Niche.Context.LAND, p.blockPosition(), 0, false));
            if (why == null) {
                anchor = p;
                whereBlocked = null;
                break;
            }
            whereBlocked = why;
        }
        ServerPlayer at = anchor != null ? anchor : awake.get(0);
        Scene scene = SCENES.get(e.kind()).get();
        if (!force) {
            long dayTime = level.getDayTime();
            TimeOfDay time = level.dimensionType().hasFixedTime() ? null : TimeOfDay.of(dayTime);
            Weather weather = level.isThundering() ? Weather.THUNDER : level.isRaining() ? Weather.RAIN : Weather.CLEAR;
            boolean claimed = Claims.ownerAt(server, level.dimension(), at.blockPosition()).isPresent();
            boolean fight = fightNear(level, at.blockPosition());
            // The cheap tests first; the scene's own look at the land only once they pass.
            var quick = new WildEvents.Situation(time, weather, whereBlocked, true, fight, claimed, siteDistance(level, at.blockPosition()), null);
            if (WildEvents.blocked(e, quick) != null) return null;
            double chance = Math.min(1, WildEvents.chanceNow(e, time) * scene.chanceFactor(level, at, e));
            if (!WildEvents.rolls(level.getSeed(), area, e.kind(), checkIndex, chance)) return null;
        }
        List<ServerPlayer> audience = only != null ? players : audience(level, area);
        if (scene.prepare(level, at, audience) != null) return null;
        return launch(level, area, at, e, scene, audience, only);
    }

    /** Puts a prepared scene on: the lead-in starts now, with its line for everyone in the area. */
    static Live launch(ServerLevel level, long area, ServerPlayer at, WildEvent e, Scene scene, List<ServerPlayer> audience, @Nullable Set<UUID> only) {
        MinecraftServer server = level.getServer();
        long now = WorldClock.now(server);
        long begins = now + WildEvents.leadIn(relaxed());
        Live live = new Live(e, level, area, at.blockPosition(), scene, begins, begins + e.durationTicks());
        live.only = only;
        LIVE.get().put(area, live);
        WildEventData.get(server).update(l -> l.started(new EventLedger.Running(area, e.kind(), level.dimension().location().toString(),
                at.getBlockX(), at.getBlockY(), at.getBlockZ(), now, live.endsAt, List.of()), WorldClock.day(server)));
        for (ServerPlayer p : audience) Notify.news(p, hostile(e.kind()) ? Notify.Tone.DANGER : Notify.Tone.NEWS, "wild_events." + e.kind().id() + "." + scene.warning());
        return live;
    }

    /**
     * Starts {@code kind} round {@code anchor} now, past the roll, the clock and the cooldowns, if the place suits it.
     * For game tests and the test menu.
     */
    @Nullable
    public static Live start(ServerPlayer anchor, WildEventKind kind) {
        ServerLevel level = anchor.serverLevel();
        long area = WildEvents.area(anchor.getBlockX(), anchor.getBlockZ());
        return tryStart(level, area, List.of(anchor), event(kind), 0, true);
    }

    /** Hooks for the game tests: short cuts past the clock and the land checks, and a way to act out a crash. */
    public static final class ForTests {
        private ForTests() {}

        /** Starts {@code kind} round {@code anchor} with its lead-in all but over. Its creatures go for {@code anchor} only. */
        @Nullable
        public static Live start(ServerPlayer anchor, WildEventKind kind) {
            Live l = tryStart(anchor.serverLevel(), area(), List.of(anchor), event(kind), 0, true, new HashSet<>(Set.of(anchor.getUUID())));
            if (l != null) l.beginsAt = WorldClock.now(anchor.server) + 1;
            return l;
        }

        private static int made;

        /** An area of its own for each test's event: tests run side by side, many in one real area. */
        private static long area() {
            made++;
            return WildEvents.pack(-2_000_000_000 + made, -2_000_000_000);
        }

        /** The Visitors, come for {@code target}. */
        public static Live visitors(ServerPlayer anchor, CreatureEntity target) {
            VisitorsScene scene = new VisitorsScene();
            scene.preset(target);
            Live l = launch(anchor.serverLevel(), area(), anchor, event(WildEventKind.VISITORS), scene, List.of(anchor),
                    new HashSet<>(Set.of(anchor.getUUID(), target.getUUID())));
            l.beginsAt = WorldClock.now(anchor.server) + 1;
            return l;
        }

        /** The Night Lurker comes out this far from its player instead of 18 blocks (0 puts it back). */
        public static void lurkerDistance(int blocks) {
            NightLurkerScene.distance = blocks <= 0 ? EventCreatureRules.CIRCLE_MIN + 2 : blocks;
        }

        /** A Tidemaw lying at {@code rest}, a water surface block, past the search for deep water. */
        public static Live tidemaw(ServerPlayer anchor, BlockPos rest) {
            TidemawScene scene = new TidemawScene();
            scene.preset(anchor.serverLevel(), rest);
            Live l = launch(anchor.serverLevel(), area(), anchor, event(WildEventKind.TIDEMAW), scene, List.of(anchor), new HashSet<>(Set.of(anchor.getUUID())));
            l.beginsAt = WorldClock.now(anchor.server) + 1;
            return l;
        }

        /** A Tidemaw out at sea after {@code swimmer}, rising from {@code top}, the water surface over them. */
        public static Live tidemawDeep(ServerPlayer swimmer, BlockPos top) {
            TidemawScene scene = new TidemawScene();
            scene.presetDeep(swimmer.serverLevel(), swimmer, top);
            Live l = launch(swimmer.serverLevel(), area(), swimmer, event(WildEventKind.TIDEMAW), scene, List.of(swimmer), new HashSet<>(Set.of(swimmer.getUUID())));
            l.beginsAt = WorldClock.now(swimmer.server) + 1;
            return l;
        }

        /** A hungry pack for {@code prey} alone, coming from {@code one} and {@code two}. */
        public static Live creatureAttack(ServerPlayer prey, BlockPos one, BlockPos two) {
            CreatureAttackScene scene = new CreatureAttackScene();
            scene.preset(one, two);
            if (scene.prepare(prey.serverLevel(), prey, List.of(prey)) != null) return null;
            Live l = launch(prey.serverLevel(), area(), prey, event(WildEventKind.CREATURE_ATTACK), scene, List.of(prey), new HashSet<>(Set.of(prey.getUUID())));
            l.beginsAt = WorldClock.now(prey.server) + 1;
            return l;
        }

        public static List<CreatureEntity> attackPack(Live l) {
            return l.scene instanceof CreatureAttackScene a ? a.pack() : List.of();
        }

        public static boolean attackBeaten(Live l) {
            return l.scene instanceof CreatureAttackScene a && a.beaten();
        }

        /** Who the Visitors would come for round {@code anchor}, the players {@code around} counting for pack kin. */
        @Nullable
        public static CreatureEntity visitorsWouldTake(ServerPlayer anchor, List<ServerPlayer> around) {
            VisitorsScene scene = new VisitorsScene();
            return scene.prepare(anchor.serverLevel(), anchor, around) == null ? scene.target() : null;
        }

        /** Summoned help for {@code p}, as when they drop under a third of their health in a fight. */
        public static void hurtInFight(ServerPlayer p, net.minecraft.world.damagesource.DamageSource source) {
            SummonHelp.hurt(p, source);
        }

        /** Whether a live Tidemaw is in water. */
        public static boolean tidemawInWater(Live l) {
            return l.scene instanceof TidemawScene t && t.inWater();
        }

        @Nullable
        public static Entity creature(Live l) {
            return l.creatures.isEmpty() ? null : l.creatures.get(0);
        }

        /** The creature the Visitors came for, while they still have hold of it. */
        @Nullable
        /** A Starfall for {@code anchor} alone, with one star landing at once at {@code at}. */
        public static Live starfallLand(ServerPlayer anchor, BlockPos at) {
            Live l = start(anchor, WildEventKind.STARFALL);
            if (l != null && l.scene instanceof StarfallScene s)
                s.land(l, new dev.primordia.core.wild.events.StarfallRules.Streak(0, true, at.getX(), at.getZ()), at.getY());
            return l;
        }

        public static CreatureEntity visitorsTarget(Live l) {
            return l.scene instanceof VisitorsScene v ? v.target() : null;
        }

        @Nullable
        public static Entity visitorsShip(Live l) {
            return l.scene instanceof VisitorsScene v ? v.ship() : null;
        }

        public static boolean visitorsLifted(Live l) {
            return l.scene instanceof VisitorsScene v && v.lifted();
        }

        public static boolean mayLift(CreatureEntity c) {
            return VisitorsScene.mayLift(c);
        }

        public static boolean heldOff(ServerLevel level, BlockPos pos) {
            return NightLurkerScene.heldOff(level, pos);
        }

        /**
         * As if the server died under this one event: it is forgotten without being ended, and its ledger entry goes the
         * way {@link EventLedger#restarted()} takes every entry on the next start. Only this event, so tests running
         * beside it keep theirs.
         */
        public static void crash(Live l) {
            LIVE.get().remove(l.area, l);
            WildEventData.get(l.level.getServer()).update(led -> led.ended(l.area));
        }

        public static boolean running(Live l) {
            return LIVE.get().get(l.area) == l;
        }

        public static void end(Live l) {
            WildEventDirector.end(l);
        }
    }

    static void tickLive(MinecraftServer server) {
        if (LIVE.get().isEmpty()) return;
        long now = WorldClock.now(server);
        for (Live l : List.copyOf(LIVE.get().values())) {
            try {
                if (now < l.beginsAt) {
                    l.scene.leadIn(l, (int) (l.beginsAt - now));
                    continue;
                }
                if (!l.begun) {
                    l.begun = true;
                    for (ServerPlayer p : l.audience()) dev.primordia.neoforge.progress.Prompts.meet(p, "wild_events");
                    if (!l.scene.begin(l)) {
                        end(l);
                        continue;
                    }
                }
                if (now >= l.endsAt || !l.scene.tick(l)) end(l);
            } catch (RuntimeException ex) {
                com.mojang.logging.LogUtils.getLogger().error("Primordia wild event {} failed; ending it", l.kind().id(), ex);
                end(l);
            }
        }
    }

    static void end(Live l) {
        if (LIVE.get().remove(l.area) != l) return;
        try {
            l.scene.end(l);
        } finally {
            for (Entity c : l.creatures) if (!c.isRemoved()) c.discard();
            WildEventData.get(l.level.getServer()).update(x -> x.ended(l.area));
        }
    }

    static void stopAll(MinecraftServer server) {
        for (Live l : List.copyOf(LIVE.get().values())) end(l);
    }

    /** Cleared between game tests. */
    public static void reset(MinecraftServer server) {
        stopAll(server);
        MOVED.get().clear();
    }

    // ---- the place ------------------------------------------------------------------------------------------------

    /** A boss fight or a Nest raid within the clearance. */
    static boolean fightNear(ServerLevel level, BlockPos pos) {
        if (dev.primordia.neoforge.nest.Raids.near(level.dimension(), pos, WildEvents.FIGHT_CLEARANCE)) return true;
        return !level.getEntitiesOfClass(CreatureEntity.class, new AABB(pos).inflate(WildEvents.FIGHT_CLEARANCE),
                c -> c.isAlive() && c.recovery().fighting()).isEmpty();
    }

    /** Blocks to the nearest Nest, Totem or Town Hall in this level, or {@link Integer#MAX_VALUE}. */
    static int siteDistance(ServerLevel level, BlockPos pos) {
        MinecraftServer server = level.getServer();
        String dim = level.dimension().location().toString();
        double best = Double.MAX_VALUE;
        for (GlobalPos g : dev.primordia.neoforge.nest.NestLedger.all(server))
            if (g.dimension().equals(level.dimension())) best = Math.min(best, g.pos().distSqr(pos));
        for (var t : dev.primordia.neoforge.tribe.TribeSavedData.get(server).all())
            if (t.totem() != null && t.totem().dim().equals(dim)) best = Math.min(best, pos.distSqr(new BlockPos(t.totem().x(), t.totem().y(), t.totem().z())));
        for (var t : dev.primordia.neoforge.civ.TownSavedData.get(server).all())
            if (t.hall() != null && t.hall().dim().equals(dim)) best = Math.min(best, pos.distSqr(new BlockPos(t.hall().x(), t.hall().y(), t.hall().z())));
        int find = dev.primordia.neoforge.home.HomeFindsWorld.distance(level, pos, 64); // a find on the home world is a site too
        return best == Double.MAX_VALUE ? find : Math.min(find, (int) Math.floor(Math.sqrt(best)));
    }

    // ---- hits and rewards -----------------------------------------------------------------------------------------

    /** The player behind a hit: the one who struck, shot, or whose pack creature bit. */
    @Nullable
    public static ServerPlayer playerBehind(@Nullable Entity attacker) {
        if (attacker instanceof Projectile pr) attacker = pr.getOwner();
        if (attacker instanceof ServerPlayer p) return p;
        if (attacker instanceof TamableAnimal t && t.getOwner() instanceof ServerPlayer p) return p;
        return null;
    }

    private static void incoming(LivingIncomingDamageEvent e) {
        LivingEntity target = e.getEntity();
        if (target.level().isClientSide() || !isEventCreature(target)) return;
        Live live = find(target);
        if (live == null) return;
        ServerPlayer p = playerBehind(e.getSource().getEntity());
        if (p != null) {
            live.takers.add(p.getUUID());
            if (target instanceof CreatureEntity c) c.struckByPlayer(p, e.getAmount());
        }
        live.scene.hurt(live, target, e);
    }

    /** Players online among {@code ids}. */
    static List<ServerPlayer> online(MinecraftServer server, Set<UUID> ids) {
        List<ServerPlayer> out = new ArrayList<>();
        for (UUID id : ids) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) out.add(p);
        }
        return out;
    }

    /** What {@code e} counts as when an event's blow lands on it. */
    static EventCreatureRules.Bystander bystander(Entity e) {
        if (e instanceof Player) return EventCreatureRules.Bystander.PLAYER;
        if (isEventCreature(e)) return EventCreatureRules.Bystander.EVENT;
        if (e instanceof net.minecraft.world.entity.npc.Npc) return EventCreatureRules.Bystander.MEMBER;
        if (e instanceof CreatureEntity c && (c.groupOwner().isPresent() || c.getPersistentData().contains("PrimordiaWarParty")))
            return EventCreatureRules.Bystander.MEMBER;
        if (e instanceof net.minecraft.world.entity.OwnableEntity o && o.getOwnerUUID() != null) return EventCreatureRules.Bystander.OWNED;
        return EventCreatureRules.Bystander.WILD;
    }

    /**
     * Whether a blow that hits all in its reach may hurt {@code e}: never a villager or a tribe's or town's member, an
     * owned creature only while its owner is within 32 blocks, a player only as {@link #prey} allows.
     */
    static boolean mayHurt(LivingEntity e) {
        var b = bystander(e);
        if (b == EventCreatureRules.Bystander.PLAYER) return prey((Player) e);
        boolean ownerNear = e instanceof net.minecraft.world.entity.OwnableEntity o && o.getOwner() instanceof Player owner
                && owner.level() == e.level() && owner.distanceToSqr(e) <= EventCreatureRules.OWNER_NEAR * EventCreatureRules.OWNER_NEAR;
        return EventCreatureRules.mayHurt(b, ownerNear);
    }

    /** Whether {@code p} is someone an event's creature may go for: alive, in survival, and not a Spawnling. */
    static boolean prey(Player p) {
        return p.isAlive() && !p.isSpectator() && !p.getAbilities().invulnerable && !p.isSleeping() && !Stages.isSpawnling(p);
    }
}
