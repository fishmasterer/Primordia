package dev.primordia.neoforge.civ;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.anim.Activity;
import dev.primordia.core.civ.Scene;
import dev.primordia.core.civ.Scenes;
import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.TownBuilding;
import dev.primordia.core.civ.mood.MoodState;
import dev.primordia.core.civ.rival.CityStanding;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.vehicle.PreachRules;
import dev.primordia.core.claim.Claimant;
import dev.primordia.core.content.ContentRegistry;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.rival.CityRequests;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.content.ContentPipeline;
import dev.primordia.neoforge.content.ContentType;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.TribeDay;
import dev.primordia.neoforge.tribe.TribeRoles;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.tribe.Tribes;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Scenes in towns, camps and rival cities ({@link Scene}, {@link Scenes}): now and then a few citizens with nothing to do
 * walk to their places, act one out and go back. They are chosen here, so everyone near sees the same one, and only while a
 * player is near. An alarm, a fight or an order ends one at once. A Scene Stand plays one chosen scene at a chosen time.
 */
public final class TownScenes {
    private TownScenes() {}

    public static final ContentRegistry<Scene> REGISTRY = new ContentRegistry<Scene>("scenes").validator((id, s, all, problem) -> s.check(problem));

    private static final Codec<Scene.Place> PLACE = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.fieldOf("x").forGetter(Scene.Place::x),
            Codec.DOUBLE.fieldOf("z").forGetter(Scene.Place::z),
            Codec.STRING.optionalFieldOf("holds", "").forGetter(Scene.Place::holds),
            Codec.BOOL.optionalFieldOf("young", false).forGetter(Scene.Place::young)
    ).apply(i, Scene.Place::new));
    private static final Codec<Scene.Step> STEP = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.optionalFieldOf("actor", -1).forGetter(Scene.Step::actor),
            Codec.STRING.fieldOf("do").forGetter(Scene.Step::move),
            Codec.INT.fieldOf("for").forGetter(Scene.Step::ticks)
    ).apply(i, Scene.Step::new));
    private static final Codec<Scene.When> WHEN = RecordCodecBuilder.create(i -> i.group(
            Codec.DOUBLE.optionalFieldOf("mood_least", 0.0).forGetter(Scene.When::least),
            Codec.DOUBLE.optionalFieldOf("mood_most", 100.0).forGetter(Scene.When::most),
            Codec.STRING.optionalFieldOf("time", "any").forGetter(Scene.When::time),
            Codec.STRING.optionalFieldOf("speciality", "any").forGetter(Scene.When::speciality),
            Codec.STRING.optionalFieldOf("attitude", "any").forGetter(Scene.When::attitude),
            Codec.BOOL.optionalFieldOf("greets", false).forGetter(Scene.When::greets),
            Codec.STRING.optionalFieldOf("after", "none").forGetter(Scene.When::after),
            Codec.STRING.listOf().optionalFieldOf("needs", List.of()).forGetter(Scene.When::needs),
            Codec.STRING.optionalFieldOf("stage", "both").forGetter(Scene.When::stage)
    ).apply(i, Scene.When::new));
    static final Codec<Scene> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.STRING.optionalFieldOf("where", "square").forGetter(Scene::where),
            PLACE.listOf().fieldOf("places").forGetter(Scene::places),
            STEP.listOf().fieldOf("steps").forGetter(Scene::steps),
            Codec.STRING.optionalFieldOf("prop", "").forGetter(Scene::prop),
            Codec.BOOL.optionalFieldOf("circle", true).forGetter(Scene::circle),
            Codec.BOOL.optionalFieldOf("joy", false).forGetter(Scene::joy),
            WHEN.optionalFieldOf("when", Scene.When.ALWAYS).forGetter(Scene::when),
            Codec.INT.optionalFieldOf("weight", 1).forGetter(Scene::weight)
    ).apply(i, Scene::new));

    private static final int STEP_TICKS = 5, LOOK = 20, TRIES = 12;
    /** An actor this near its place is in it. */
    private static final double THERE = 1.7;
    /** A path can end this far short of the place, a block off each way; from there an actor is walked on by {@link #settle}. */
    private static final double PATH_SHORT = 2.5;
    /** How near its place an actor is walked. */
    private static final double SETTLED = 0.4;
    /** Ticks the actors have to settle round a prop before the scene begins with them only clear of it. */
    private static final int SETTLE = 100;
    /** Towns and cities whose middle is this near a player are looked at. */
    private static final int REACH = 96;

    /** A place whose people play scenes: a town, a camp, or a rival city. */
    private record Site(UUID id, ServerLevel level, BlockPos centre, Optional<Town> town, Optional<Tribe> tribe, Optional<RivalCity> city) {
        Claimant land() {
            return city.map(c -> RivalCityWorld.claimant(c.id())).orElseGet(() -> new Claimant(Claimant.SETTLEMENT, id));
        }
    }

    /** One scene being played, or walked to. */
    public static final class Playing {
        final Site site;
        public final String id;
        public final Scene scene;
        public final BlockPos at;
        final List<Vec3> spots;
        final List<CreatureEntity> cast;
        private final List<String> tools = new ArrayList<>();
        private final Map<UUID, Integer> standing = new HashMap<>();
        /** What they face instead of the middle: a ruin, or a fire. */
        @Nullable private final Vec3 focus;
        @Nullable private final Fire fire;
        @Nullable private Entity prop;
        private BlockState propLook;
        private int walked, tick = -1;
        private Scene.Step last;

        Playing(Site site, String id, Scene scene, BlockPos at, List<Vec3> spots, List<CreatureEntity> cast, @Nullable Vec3 focus, @Nullable Fire fire) {
            this.site = site;
            this.id = id;
            this.scene = scene;
            this.at = at;
            this.spots = spots;
            this.cast = List.copyOf(cast);
            this.focus = focus;
            this.fire = fire;
        }

        /** What this actor has in hand: in a town or city nobody holds a weapon, as their parts are theirs. */
        String holds(int i) {
            String tool = scene.places().get(i).holds();
            return (site.town.isPresent() || site.city.isPresent()) && (tool.equals("tribe_spear") || tool.equals("tribe_shield")) ? "" : tool;
        }

        /** Whether everyone is in place and it has begun. */
        public boolean begun() {
            return tick >= 0;
        }
    }

    /** Embers where a building's fire was put out, for show: they neither burn nor spread, and two citizens come to wet them down. */
    private static final class Fire {
        final List<Entity> embers;
        final BlockPos at;
        final long until;
        long next;

        Fire(BlockPos at, List<Entity> embers, long until) {
            this.at = at;
            this.embers = new ArrayList<>(embers);
            this.until = until;
        }

        boolean out() {
            embers.removeIf(Entity::isRemoved);
            return embers.isEmpty();
        }
    }

    /** A city that has just been taken: its people give themselves up, a few groups of them, while this lasts. */
    private static final class Capture {
        final long until;
        /** Groups called that got there, or are still on their way. */
        int shown;

        Capture(long until) {
            this.until = until;
        }
    }

    private static final ServerScoped<Map<UUID, List<Fire>>> fires = ServerScoped.of(HashMap::new); // memory-only: embers nobody has seen to yet, two minutes at most
    private static final ServerScoped<Map<UUID, Capture>> captures = ServerScoped.of(HashMap::new); // memory-only: cities taken in the last two minutes
    private static final ServerScoped<Map<UUID, List<Playing>>> playing = ServerScoped.of(HashMap::new); // memory-only: scenes going on now, a few seconds each
    private static final ServerScoped<Map<UUID, Playing>> held = ServerScoped.of(HashMap::new); // memory-only: who is in one
    private static final ServerScoped<Map<UUID, Long>> next = ServerScoped.of(HashMap::new); // memory-only: when each place shows another
    private static final ServerScoped<Map<UUID, String>> shownLast = ServerScoped.of(HashMap::new); // memory-only: so that the same one isn't shown twice running
    private static final ServerScoped<Map<String, Integer>> cheered = ServerScoped.of(HashMap::new); // memory-only: today's cheer from joining in, by town and player; a restart starts the day's count again

    public static void register() {
        ContentPipeline.register(ContentType.of("scenes", CODEC, REGISTRY));
        WorldClock.every(STEP_TICKS, TownScenes::step);
        WorldClock.every(1, TownScenes::settle);
        WorldClock.every(LOOK, TownScenes::look);
        NeoForge.EVENT_BUS.addListener((PlayerInteractEvent.EntityInteract e) -> {
            if (e.getHand() == InteractionHand.MAIN_HAND && e.getEntity() instanceof ServerPlayer p) {
                Playing s = held.get().get(e.getTarget().getUUID());
                if (s != null && s.id.startsWith("primordia:")) Notify.bar(p, Notify.Tone.NOTE, "civ.scene." + s.id.substring(10), s.site.city.map(RivalCity::name).or(() -> s.site.town.map(Town::name)).or(() -> s.site.tribe.map(Tribe::name)).orElse(""));
            }
        });
    }

    public static boolean enabled() {
        return PrimordiaConfig.get(PrimordiaConfig.TOWN_SCENES);
    }

    /** Whether this creature is in a scene now: its day waits for it. */
    public static boolean holds(UUID creature) {
        return held.get().containsKey(creature);
    }

    /** The shipped scene this creature is acting in, for the look card and the Kin page, or empty. */
    public static String sceneOf(UUID creature) {
        Playing p = held.get().get(creature);
        return p != null && p.id.startsWith("primordia:") ? p.id.substring(10) : "";
    }

    public static List<Playing> playing(UUID place) {
        return List.copyOf(playing.get().getOrDefault(place, List.of()));
    }

    // ---- choosing -----------------------------------------------------------------------------------------------

    private static void look(MinecraftServer server) {
        if (!enabled()) return;
        long now = server.overworld().getGameTime();
        fires.get().values().removeIf(l -> {
            l.removeIf(f -> f.out() || now >= f.until);
            return l.isEmpty();
        });
        captures.get().values().removeIf(c -> now >= c.until);
        for (Site s : sites(server)) {
            SceneStands.look(server, s.level, s.id);
            if (!danger(s)) urgent(s, now);
            if (dev.primordia.neoforge.util.SharedTestWorld.is(server)) continue; // game tests count idle citizens: there a scene begins only when a test asks
            Long due = next.get().get(s.id);
            if (due == null) next.get().put(s.id, now + s.level.getRandom().nextInt(Scenes.GAP_LEAST)); // not all at once as somebody arrives
            else if (now >= due) {
                next.get().put(s.id, now + Scenes.GAP_LEAST + s.level.getRandom().nextInt(Scenes.GAP_MOST - Scenes.GAP_LEAST + 1));
                choose(s);
            }
        }
    }

    // ---- what can't wait: a fire, a city's capture ---------------------------------------------------------------

    /**
     * A settlement's building was on fire and is put out (the rule: {@code TribeHuts.douse}). While a player is near, embers are left
     * where some of it burned, and two citizens come running to wet them down, as Spore's do with a pump and a hose.
     */
    public static void burned(ServerLevel level, UUID settlement, List<BlockPos> was) {
        if (!enabled() || was.isEmpty() || nearest(level, was.get(0), Scenes.NEAR) == null) return;
        long now = level.getServer().overworld().getGameTime();
        List<Fire> here = fires.get().computeIfAbsent(settlement, k -> new ArrayList<>());
        if (here.stream().anyMatch(f -> f.at.closerThan(was.get(0), Scenes.AREA))) return;
        List<Entity> embers = new ArrayList<>();
        int n = Math.min(Scenes.EMBERS, was.size());
        for (int i = 0; i < n; i++) {
            BlockPos at = was.get(i * was.size() / n);
            embers.add(display(level, Blocks.FIRE.defaultBlockState(), Vec3.atLowerCornerOf(at), Scenes.CALL, true));
        }
        here.add(new Fire(was.get(0), embers, now + Scenes.CALL));
    }

    /** Force has taken a city: once the fighting is over its people come to the square and give themselves up, as Spore's do. */
    public static void captured(MinecraftServer server, UUID city) {
        if (enabled()) captures.get().put(city, new Capture(server.overworld().getGameTime() + Scenes.CALL));
    }

    /** Whether a city's people are called to its square to give themselves up. */
    public static boolean surrendering(UUID city) {
        Capture c = captures.get().get(city);
        return c != null && c.shown < Scenes.AT_ONCE;
    }

    private static void urgent(Site s, long now) {
        for (Fire f : fires.get().getOrDefault(s.id, List.of())) {
            if (now < f.next || f.out() || playing(s.id).stream().anyMatch(p -> p.fire == f)) continue;
            f.next = now + Scenes.GIVE_UP;
            call(s, "fire", f, helpers(s, f.at));
        }
        Capture c = captures.get().get(s.id);
        // Counted once its people are in place: one that somebody couldn't get to is tried again.
        if (c != null && c.shown < Scenes.AT_ONCE && playing(s.id).size() < Scenes.AT_ONCE) call(s, "captured", null, free(s));
    }

    /** Plays one of the scenes for this at once, if there are people and room for it. */
    private static boolean call(Site s, String why, @Nullable Fire fire, List<CreatureEntity> who) {
        List<Map.Entry<String, Scene>> all = REGISTRY.all().entrySet().stream().filter(e -> e.getValue().when().after().equals(why) && e.getValue().places().size() <= who.size())
                .sorted(Map.Entry.comparingByKey()).toList();
        if (all.isEmpty()) return false;
        var pick = all.get(s.level.getRandom().nextInt(all.size()));
        for (int i = 0; i < TRIES * 2; i++) {
            BlockPos at = fire == null ? somewhere(s, pick.getValue().where()) : round(s, fire.at, 3, 7);
            if (playing(s.id).stream().anyMatch(p -> p.at.closerThan(at, Scene.REACH))) continue;
            if (begin(s, pick.getKey(), pick.getValue(), at, who, fire == null ? null : Vec3.atCenterOf(fire.at), fire)) return true;
        }
        return false;
    }

    /** Grown citizens near a fire who can leave what they do for it. */
    private static List<CreatureEntity> helpers(Site s, BlockPos fire) {
        List<CreatureEntity> out = new ArrayList<>();
        s.tribe.ifPresent(t -> {
            for (TribeMember m : t.members())
                if (s.level.getEntity(m.id()) instanceof CreatureEntity c && c.isAlive() && !c.isDowned() && !c.isPassenger() && !holds(c.getUUID())
                        && Math.hypot(c.getX() - fire.getX(), c.getZ() - fire.getZ()) <= Scenes.HELP && TribeDay.mayHelp(c, t)) out.add(c);
        });
        return out;
    }

    /** One stream of water from a citizen to the nearest ember, which goes out after a while. */
    private static void spray(Playing p, CreatureEntity c) {
        if (p.fire == null || p.fire.out()) return;
        Vec3 from = c.getEyePosition(), to = p.fire.embers.get(0).position().add(0.5, 0.4, 0.5);
        for (int i = 1; i <= 8; i++) {
            double k = i / 8.0;
            Vec3 at = from.lerp(to, k).add(0, Math.sin(Math.PI * k) * 1.2, 0);
            p.site.level.sendParticles(ParticleTypes.SPLASH, at.x, at.y, at.z, 2, 0.08, 0.08, 0.08, 0);
        }
        if (p.tick % Scenes.SPRAY == 0) quench(p, p.fire.embers.get(0));
    }

    private static void quench(Playing p, Entity ember) {
        Vec3 at = ember.position().add(0.5, 0.4, 0.5);
        ember.discard();
        p.site.level.sendParticles(ParticleTypes.LARGE_SMOKE, at.x, at.y, at.z, 6, 0.25, 0.2, 0.25, 0.01);
        p.site.level.playSound(null, BlockPos.containing(at), SoundEvents.FIRE_EXTINGUISH, SoundSource.NEUTRAL, 0.5f, 1f);
    }

    /** What lies in ruins here, and how far from its middle there is ground to stand on. */
    private static Map<BlockPos, Integer> ruins(Site s) {
        Map<BlockPos, Integer> out = new java.util.LinkedHashMap<>();
        s.city.ifPresent(c -> dev.primordia.neoforge.civ.rival.CityLooks.rubble(s.level.getServer(), c).forEach((at, half) -> out.put(at.above(), half)));
        s.town.ifPresent(t -> {
            for (TownBuilding.Placed b : TownSavedData.get(s.level.getServer()).buildings(t.id()))
                if (b.repairing()) out.put(TownBuildings.origin(s.centre, b, s.centre.getY()), (b.ward() ? dev.primordia.core.civ.CityGrid.WARD : dev.primordia.core.civ.CityPlan.PLOT) / 2);
        });
        return out;
    }

    /** Every place with a player near, once. */
    private static List<Site> sites(MinecraftServer server) {
        List<Site> out = new ArrayList<>();
        if (server.getPlayerList().getPlayers().isEmpty()) return out;
        for (Tribe t : TribeSavedData.get(server).all()) site(server, t).filter(TownScenes::seen).ifPresent(out::add);
        for (RivalCity c : RivalCityData.get(server).all()) if (c.placed()) site(server, c).filter(TownScenes::seen).ifPresent(out::add);
        return out;
    }

    private static Optional<ServerLevel> level(MinecraftServer server, String dim) {
        return Optional.ofNullable(server.getLevel(net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, ResourceLocation.parse(dim))));
    }

    private static Optional<Site> site(MinecraftServer server, Tribe t) {
        Optional<Town> town = TownSavedData.get(server).get(t.id());
        BlockPos at = town.map(x -> new BlockPos(x.hall().x(), x.hall().y(), x.hall().z())).orElseGet(() -> Tribes.totemPos(t));
        return level(server, town.map(x -> x.hall().dim()).orElse(t.totem().dim())).map(l -> new Site(t.id(), l, at, town, Optional.of(t), Optional.empty()));
    }

    private static Optional<Site> site(MinecraftServer server, RivalCity c) {
        return level(server, c.dim()).map(l -> new Site(c.id(), l, new BlockPos(c.x(), c.y() + 1, c.z()), Optional.empty(), Optional.empty(), Optional.of(c)));
    }

    private static boolean seen(Site s) {
        return nearest(s.level, s.centre, REACH) != null;
    }

    @Nullable
    private static ServerPlayer nearest(ServerLevel level, BlockPos at, double reach) {
        ServerPlayer best = null;
        double least = reach * reach;
        for (ServerPlayer p : level.players()) {
            double d = p.isAlive() && !p.isSpectator() ? p.distanceToSqr(at.getX(), p.getY(), at.getZ()) : Double.MAX_VALUE;
            if (d <= least) {
                least = d;
                best = p;
            }
        }
        return best;
    }

    /** Citizens with nothing to do, who may be asked. */
    private static List<CreatureEntity> free(Site s) {
        List<CreatureEntity> out = new ArrayList<>();
        s.tribe.ifPresent(t -> {
            for (TribeMember m : t.members())
                if (s.level.getEntity(m.id()) instanceof CreatureEntity c && !holds(c.getUUID()) && TribeDay.atLeisure(c, t)) out.add(c);
        });
        s.city.ifPresent(c -> {
            for (CreatureEntity e : RivalCityWorld.citizens(s.level.getServer(), c.id())) if (!holds(e.getUUID())) out.add(e);
        });
        out.removeIf(c -> !c.isAlive() || c.isDowned() || c.isPassenger() || c.level() != s.level);
        return out;
    }

    /** How things stand here, for what may be shown. */
    private static Scenes.Moment moment(Site s, int free) {
        MinecraftServer server = s.level.getServer();
        ServerPlayer by = nearest(s.level, s.centre, REACH);
        Optional<Town> theirs = by == null ? Optional.empty() : RivalCities.townOf(server, by.getUUID());
        Set<String> after = new HashSet<>(), has = new HashSet<>();
        String time = Scenes.time(s.level.getDayTime());
        if (!ruins(s).isEmpty()) after.add("ruins");
        if (s.city.isPresent()) {
            RivalCity c = s.city.get();
            long today = WorldClock.day(server);
            for (TownBuilding b : c.buildings()) has.add(b.id);
            if (c.lastDefeatDay() >= 0 && today - c.lastDefeatDay() <= 1) after.add("siege");
            Optional<Town> holder = RivalCities.holder(server, c.id()).flatMap(id -> TownSavedData.get(server).get(id));
            holder.ifPresent(t -> {
                RivalCityData.get(server).existing(c.id(), t.id()).flatMap(CityStanding::held)
                        .filter(h -> TownSavedData.get(server).onlineDays(t.id()) - h.since() <= 1)
                        .ifPresent(h -> after.add(h.kind() == HeldKind.OCCUPIED ? "taken" : "won"));
                if (CityRequests.today(server, c, t).isPresent()) after.add("request");
            });
            String nearest = theirs.map(t -> Scenes.attitude(RivalCities.relation(server, c, t))).orElse("neutral");
            String owner = holder.map(t -> Scenes.attitude(RivalCities.relation(server, c, t))).orElse(nearest);
            return new Scenes.Moment(PreachRules.mood(c, today, dev.primordia.neoforge.civ.rival.Safety.of(server, c)), time, Scenes.speciality(c.trait()), owner, nearest, after, has, true, free);
        }
        Tribe t = s.tribe.orElseThrow();
        for (HutPlan h : TribeRoles.work(server, t).huts()) if (h.done()) has.add(h.kind().id());
        if (t.members().stream().anyMatch(m -> s.level.getEntity(m.id()) instanceof CreatureEntity c && c.isBaby())) after.add("birth");
        double mood = t.starving() ? 25 : 60;
        if (s.town.isPresent()) {
            Town town = s.town.get();
            for (TownBuilding.Placed b : TownSavedData.get(server).buildings(town.id())) if (b.done()) has.add(b.kind().id);
            if (Moods.enabled()) {
                MoodState m = Moods.of(server, town.id());
                long online = TownSavedData.get(server).onlineDays(town.id());
                mood = m.mood();
                if (lately(m.timed().festivalDay(), online) || lately(m.timed().partyDay(), online)) after.add("festival");
                if (lately(m.timed().raidDay(), online)) after.add("raid");
                if (m.unrest().kind() != MoodState.Kind.CALM) after.add("protest");
            }
        }
        String owner = mood >= 50 ? "friendly" : mood < 20 ? "hostile" : "neutral";
        boolean own = by != null && RivalCities.townOf(server, by.getUUID()).map(Town::id).filter(s.id::equals).isPresent() || by != null && t.chief().equals(by.getUUID());
        return new Scenes.Moment(mood, time, s.town.map(x -> Scenes.speciality(x.style())).orElse("any"), owner, own ? owner : "neutral", after, has, s.town.isPresent(), free);
    }

    private static boolean lately(long day, long online) {
        return day >= 0 && online - day <= 1;
    }

    private static boolean choose(Site s) {
        List<Playing> now = playing.get().getOrDefault(s.id, List.of());
        if (now.size() >= Scenes.AT_ONCE || danger(s)) return false;
        List<CreatureEntity> free = free(s);
        if (free.size() < Scene.FEWEST) return false;
        Set<String> not = new HashSet<>();
        now.forEach(p -> not.add(p.id));
        Optional.ofNullable(shownLast.get().get(s.id)).ifPresent(not::add);
        Optional<String> id = Scenes.pick(REGISTRY.all(), moment(s, free.size()), not, s.level.getRandom().nextDouble());
        if (id.isEmpty()) return false;
        return put(s, id.get(), REGISTRY.all().get(id.get()), free);
    }

    /** Tries a few spots for a scene, and begins it at the first that will do. */
    private static boolean put(Site s, String id, Scene scene, List<CreatureEntity> free) {
        List<Playing> now = playing.get().getOrDefault(s.id, List.of());
        List<Map.Entry<BlockPos, Integer>> ruins = scene.where().equals("rubble") ? List.copyOf(ruins(s).entrySet()) : List.of();
        for (int i = 0; i < TRIES; i++) {
            var ruin = ruins.isEmpty() ? null : ruins.get(s.level.getRandom().nextInt(ruins.size()));
            BlockPos at = ruin == null ? somewhere(s, scene.where()) : round(s, ruin.getKey(), ruin.getValue() + 2, ruin.getValue() + 4);
            if (now.stream().anyMatch(p -> Scenes.crowded(p.at.getX(), p.at.getZ(), at.getX(), at.getZ())) || nearest(s.level, at, Scenes.NEAR) == null) continue;
            if (begin(s, id, scene, at, free, ruin == null ? null : Vec3.atCenterOf(ruin.getKey()), null)) return true;
        }
        return false;
    }

    /** Whether people here have something better to do than play. */
    private static boolean danger(Site s) {
        MinecraftServer server = s.level.getServer();
        return s.city.isPresent() ? dev.primordia.neoforge.civ.war.Sieges.on(server, s.id).isPresent()
                : dev.primordia.neoforge.tribe.RivalRaids.raidOn(s.id).filter(dev.primordia.neoforge.tribe.RivalRaids.Raid::spawned).isPresent();
    }

    private static BlockPos somewhere(Site s, String where) {
        BlockPos middle = s.centre;
        int least = 5, most = 9;
        switch (where) {
            case "firepit" -> {
                BlockPos fire = s.tribe.map(t -> dev.primordia.neoforge.tribe.TribeLife.fire(s.level, t)).orElse(s.centre);
                return fire;
            }
            case "street" -> { least = 10; most = 24; }
            case "gate" -> { least = 24; most = 34; }
            default -> {
                if (!where.startsWith("building:")) break;
                Optional<BlockPos> b = s.town.flatMap(t -> TownSavedData.get(s.level.getServer()).buildings(t.id()).stream().filter(x -> x.done() && x.kind().id.equals(where.substring(9)))
                        .findFirst().map(x -> TownBuildings.origin(s.centre, x, s.centre.getY())));
                if (b.isPresent()) { middle = b.get(); least = 6; most = 11; }
                else { least = 10; most = 24; }
            }
        }
        return round(s, middle, least, most);
    }

    private static BlockPos round(Site s, BlockPos middle, int least, int most) {
        var rng = s.level.getRandom();
        double angle = rng.nextDouble() * Math.PI * 2, far = least + rng.nextDouble() * (most - least);
        return middle.offset((int) Math.round(Math.cos(angle) * far), 0, (int) Math.round(Math.sin(angle) * far));
    }

    /** Where each actor stands, if there is room for all of them on this place's own land, clear of doors and vehicles. */
    private static Optional<List<Vec3>> room(Site s, Scene scene, BlockPos at, List<CreatureEntity> cast) {
        List<Vec3> out = new ArrayList<>();
        Claimant land = s.land();
        for (Scene.Place p : scene.places()) {
            // Round a prop, a big body stands further out, so that it isn't in it.
            double far = scene.prop().isEmpty() ? 1 : Scenes.beside(Math.hypot(p.x(), p.z()), cast.get(out.size()).getBbWidth());
            double x = at.getX() + 0.5 + p.x() * far, z = at.getZ() + 0.5 + p.z() * far;
            BlockPos col = BlockPos.containing(x, s.centre.getY(), z);
            if (!s.level.isLoaded(col)) return Optional.empty();
            BlockPos feet = null;
            for (int dy = 3; dy >= -3 && feet == null; dy--) {
                BlockPos b = col.above(dy);
                if (open(s.level, b) && open(s.level, b.above()) && s.level.getBlockState(b.below()).isFaceSturdy(s.level, b.below(), Direction.UP)) feet = b;
            }
            if (feet == null || !Claims.ownerAt(s.level.getServer(), s.level.dimension(), feet).filter(land::equals).isPresent()) return Optional.empty();
            for (BlockPos b : BlockPos.betweenClosed(feet.offset(-1, 0, -1), feet.offset(1, 1, 1))) {
                var block = s.level.getBlockState(b).getBlock();
                if (block instanceof DoorBlock || block instanceof FenceGateBlock) return Optional.empty();
            }
            Vec3 spot = new Vec3(x, feet.getY(), z);
            if (!out.isEmpty() && Math.abs(out.get(0).y - spot.y) > 1) return Optional.empty();
            if (!s.level.getEntitiesOfClass(VehicleEntity.class, new AABB(feet).inflate(1)).isEmpty()) return Optional.empty();
            out.add(spot);
        }
        return Optional.of(out);
    }

    private static boolean open(ServerLevel level, BlockPos b) {
        var state = level.getBlockState(b);
        return state.getCollisionShape(level, b).isEmpty() && state.getFluidState().isEmpty();
    }

    /** Sends the nearest free citizens to their places, a young one where one is asked for. */
    private static boolean begin(Site s, String id, Scene scene, BlockPos at, List<CreatureEntity> free, @Nullable Vec3 focus, @Nullable Fire fire) {
        List<CreatureEntity> left = new ArrayList<>(free), cast = new ArrayList<>();
        left.sort(java.util.Comparator.comparingDouble(c -> c.distanceToSqr(at.getX(), at.getY(), at.getZ())));
        for (Scene.Place p : scene.places()) {
            Optional<CreatureEntity> who = left.stream().filter(c -> c.isBaby() == p.young()).findFirst().or(() -> left.stream().findFirst());
            if (who.isEmpty()) return false;
            left.remove(who.get());
            cast.add(who.get());
        }
        Optional<List<Vec3>> spots = room(s, scene, at, cast);
        if (spots.isEmpty()) return false;
        Playing p = new Playing(s, id, scene, at, spots.get(), cast, focus, fire);
        playing.get().computeIfAbsent(s.id, k -> new ArrayList<>()).add(p);
        for (CreatureEntity c : cast) {
            held.get().put(c.getUUID(), p);
            c.getNavigation().stop(); // else it finishes the stroll it is on first, away from here, and the scene is given up waiting for it
        }
        shownLast.get().put(s.id, id);
        return true;
    }

    // ---- playing ------------------------------------------------------------------------------------------------

    private static void step(MinecraftServer server) {
        if (playing.get().isEmpty()) return;
        for (List<Playing> l : List.copyOf(playing.get().values()))
            for (Playing p : List.copyOf(l)) if (!enabled() || !step(p)) end(p);
    }

    /** Whether it goes on. */
    private static boolean step(Playing p) {
        if (danger(p.site) || nearest(p.site.level, p.at, Scenes.NEAR + 16) == null) return false;
        for (CreatureEntity c : p.cast) if (!may(p, c)) return false;
        if (p.tick < 0) {
            boolean there = true;
            for (int i = 0; i < p.cast.size(); i++) there &= walk(p.cast.get(i), p.spots.get(i), p.fire == null ? 1.0 : 1.4) && clear(p, i);
            if (!there) return (p.walked += STEP_TICKS) < Scenes.GIVE_UP; // somebody can't get there: everyone goes back
            p.tick = 0;
            Capture taken = p.scene.when().after().equals("captured") ? captures.get().get(p.site.id) : null;
            if (taken != null) taken.shown++;
            for (int i = 0; i < p.cast.size(); i++) {
                CreatureEntity c = p.cast.get(i);
                p.tools.add(c.tribeTool());
                if (!p.holds(i).isEmpty()) c.setTribeTool(p.holds(i));
            }
            p.prop = prop(p);
        }
        if (p.tick >= p.scene.lasts()) return false;
        act(p);
        join(p);
        p.tick += STEP_TICKS;
        return true;
    }

    private static boolean may(Playing p, CreatureEntity c) {
        if (!c.isAlive() || c.isRemoved() || c.isDowned() || c.getTarget() != null || c.hurtTime > 0) return false;
        return p.site.tribe.isEmpty() || TribeSavedData.get(p.site.level.getServer()).get(p.site.id).filter(t -> TribeDay.inScene(c, t)).isPresent();
    }

    /** Every tick: whoever is near its place but not on it, or was shoved off it, takes the last step. A wanted position only lasts a tick. */
    private static void settle(MinecraftServer server) {
        if (playing.get().isEmpty()) return;
        for (List<Playing> l : playing.get().values())
            for (Playing p : l)
                for (int i = 0; i < p.cast.size(); i++) {
                    CreatureEntity c = p.cast.get(i);
                    Vec3 to = p.spots.get(i);
                    if (c.isRemoved() || off(c, to) <= SETTLED) continue;
                    Vec3 step = p.scene.prop().isEmpty() || off(c, to) > 2 * PATH_SHORT ? to : round(c, to, p.at.getX() + 0.5, p.at.getZ() + 0.5);
                    if (step != to) c.getNavigation().stop(); // it would lead through the prop, which is only shown
                    else if (!c.getNavigation().isDone() || off(c, to) > PATH_SHORT) continue;
                    c.getMoveControl().setWantedPosition(step.x, step.y, step.z, 0.6);
                }
    }

    /** Where to step next to get there round the scene's prop, whose middle this is: straight on, unless it is in the way. */
    private static Vec3 round(CreatureEntity c, Vec3 to, double x, double z) {
        double ax = c.getX() - x, az = c.getZ() - z, bx = to.x - x, bz = to.z - z, dx = bx - ax, dz = bz - az;
        double along = Math.max(0, Math.min(1, -(ax * dx + az * dz) / Math.max(1e-6, dx * dx + dz * dz)));
        double clear = (Scenes.PROP + c.getBbWidth()) / 2;
        if (Math.hypot(ax + dx * along, az + dz * along) >= clear) return to;
        double turn = Math.signum(ax * bz - az * bx) >= 0 ? Math.PI / 4 : -Math.PI / 4, at = Math.atan2(az, ax) + turn, far = clear + Scenes.ELBOW_ROOM;
        return new Vec3(x + Math.cos(at) * far, to.y, z + Math.sin(at) * far);
    }

    private static double off(CreatureEntity c, Vec3 to) {
        return Math.hypot(c.getX() - to.x, c.getZ() - to.z);
    }

    private static boolean walk(CreatureEntity c, Vec3 to, double speed) {
        if (RivalCityWorld.cityOf(c).isPresent()) c.restrictTo(BlockPos.containing(to), 1); // townsfolk stroll about in between
        if (off(c, to) <= THERE) {
            c.getNavigation().stop();
            return true; // the last step is settle()'s
        }
        if (c.getNavigation().isDone()) c.getNavigation().moveTo(to.x, to.y, to.z, speed);
        return false;
    }

    /** Whether this actor stands beside the scene's prop, not in it: in its place, or after a while of trying anywhere clear of the prop. */
    private static boolean clear(Playing p, int i) {
        if (p.scene.prop().isEmpty()) return true;
        CreatureEntity c = p.cast.get(i);
        return Math.hypot(c.getX() - p.at.getX() - 0.5, c.getZ() - p.at.getZ() - 0.5) >= Scenes.PROP / 2 + c.getBbWidth() / 2
                && (p.walked >= SETTLE || off(c, p.spots.get(i)) <= SETTLED + 0.1);
    }

    /** What the scene is about, set down in the middle. It is only shown, so a full block is made small enough to be a thing they brought along. */
    @Nullable
    private static Entity prop(Playing p) {
        var block = p.scene.prop().isEmpty() ? null : BuiltInRegistries.BLOCK.getOptional(ResourceLocation.tryParse(p.scene.prop())).orElse(Blocks.AIR);
        BlockPos at = BlockPos.containing(p.at.getX(), p.spots.get(0).y, p.at.getZ());
        if (block == null || block == Blocks.AIR || !open(p.site.level, at)) return null;
        var state = block.defaultBlockState();
        if (state.hasProperty(BlockStateProperties.FACING)) state = state.setValue(BlockStateProperties.FACING, Direction.UP); // a barrel stands on its end
        double size = state.isCollisionShapeFullBlock(p.site.level, at) ? Scenes.PROP : 1;
        Entity shown = display(p.site.level, state, new Vec3(p.at.getX() + (1 - size) / 2, p.spots.get(0).y, p.at.getZ() + (1 - size) / 2), Scene.LONGEST + 100, false, size);
        p.propLook = state;
        put(p, state, true);
        return shown;
    }

    /** The sound and dust of the prop being set down, or taken away. */
    private static void put(Playing p, BlockState state, boolean down) {
        Vec3 at = new Vec3(p.at.getX() + 0.5, p.spots.get(0).y, p.at.getZ() + 0.5);
        var sound = state.getSoundType();
        p.site.level.playSound(null, at.x, at.y, at.z, down ? sound.getPlaceSound() : sound.getHitSound(), SoundSource.NEUTRAL, 0.5f, 0.9f);
        p.site.level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state), at.x, at.y + 0.1, at.z, 10, 0.3, 0.05, 0.3, 0);
    }

    /** A block that is only shown, for so many ticks. {@code yields}: it goes at once when a real block is put there. */
    private static Entity display(ServerLevel level, BlockState state, Vec3 at, int ticks, boolean yields) {
        return display(level, state, at, ticks, yields, 1);
    }

    /** A small block set down for a moment, only to be seen: its middle is at {@code at}, on the ground. */
    public static void setDown(ServerLevel level, BlockState state, Vec3 at, int ticks, double size) {
        display(level, state, at.subtract(size / 2, 0, size / 2), ticks, false, size);
    }

    private static Entity display(ServerLevel level, BlockState state, Vec3 at, int ticks, boolean yields, double size) {
        Display.BlockDisplay d = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, level) {
            private int left = ticks;

            @Override
            public void tick() {
                super.tick();
                if (--left <= 0 || yields && !level().getBlockState(blockPosition()).isAir()) discard();
            }

            @Override
            public boolean shouldBeSaved() { return false; }
        };
        CompoundTag tag = new CompoundTag();
        tag.put("block_state", NbtUtils.writeBlockState(state));
        float k = (float) size;
        if (size != 1) com.mojang.math.Transformation.EXTENDED_CODEC.encodeStart(NbtOps.INSTANCE, new com.mojang.math.Transformation(null, null, new org.joml.Vector3f(k, k, k), null))
                .result().ifPresent(t -> tag.put("transformation", t));
        d.load(tag);
        d.setPos(at);
        level.addFreshEntity(d);
        return d;
    }

    private static void act(Playing p) {
        Scene.Step now = p.scene.at(p.tick);
        boolean fresh = now != p.last;
        p.last = now;
        ServerPlayer near = p.scene.when().greets() ? nearest(p.site.level, p.at, Scenes.NEAR) : null;
        for (int i = 0; i < p.cast.size(); i++) {
            CreatureEntity c = p.cast.get(i);
            walk(c, p.spots.get(i), 1.0);
            boolean mine = now.actor() < 0 || now.actor() == i;
            String move = mine ? now.move() : "watch";
            face(p, c, i, move, near, now.actor());
            boolean beat = (p.tick / STEP_TICKS + i * 3) % 8 == 0;
            Activity a = Activity.NONE;
            switch (move) {
                case "dance" -> a = Activity.CELEBRATE;
                case "work" -> a = Scene.work(p.holds(i));
                case "drum" -> a = Activity.DRUM;
                case "sit" -> a = Activity.REST;
                case "cheer" -> { if (fresh || p.tick % 60 == 0) c.celebrate(); if (beat) Voices.say(c, Voice.Utterance.HAPPY); }
                case "eat" -> { if (fresh || p.tick % 40 == 0) c.playEat(); }
                case "bow" -> { if (fresh) c.playEat(); }
                case "talk" -> { if (beat) Voices.say(c, Voice.Utterance.IDLE); }
                case "argue" -> { a = Activity.WAVE; if (beat) Voices.say(c, Voice.Utterance.ANNOYED); }
                case "put_out" -> { // whoever holds the bucket sprays, the others pump
                    if (p.scene.places().get(i).holds().equals("water_bucket")) {
                        spray(p, c);
                        break;
                    }
                    a = Activity.LIFT;
                    if (beat) p.site.level.playSound(null, c.blockPosition(), SoundEvents.BUCKET_FILL, SoundSource.NEUTRAL, 0.5f, 1f);
                }
                case "sing" -> { if (beat) sing(p, c, i); }
                default -> {}
            }
            c.setActivity(a);
        }
    }

    private static final float[] TUNE = {0, 2, 4, 7, 9, 12};

    private static void sing(Playing p, CreatureEntity c, int i) {
        Voices.say(c, Voice.Utterance.HAPPY);
        p.site.level.playSound(null, c.blockPosition(), SoundEvents.NOTE_BLOCK_FLUTE.value(), SoundSource.NEUTRAL, 0.5f, (float) Math.pow(2, (TUNE[(p.tick / 20 + i) % TUNE.length] - 6) / 12));
        p.site.level.sendParticles(ParticleTypes.NOTE, c.getX(), c.getY() + c.getBbHeight() + 0.3, c.getZ(), 1, 0.2, 0.1, 0.2, 1);
    }

    /** To the middle in a circle, all one way in a row, at whoever has the step, or at the player it is meant for (away from one it dislikes). */
    private static void face(Playing p, CreatureEntity c, int i, String move, @Nullable ServerPlayer near, int doer) {
        Vec3 to = p.scene.circle() ? new Vec3(p.at.getX() + 0.5, c.getEyeY(), p.at.getZ() + 0.5) : new Vec3(c.getX(), c.getEyeY(), c.getZ() + 4);
        if (p.focus != null) to = new Vec3(p.focus.x, p.fire == null ? c.getEyeY() : p.focus.y, p.focus.z);
        if (doer >= 0 && doer != i) to = p.cast.get(doer).getEyePosition();
        if (near != null) {
            Vec3 at = near.getEyePosition();
            to = p.scene.when().attitude().equals("hostile") ? c.getEyePosition().scale(2).subtract(at) : at;
        } else if (move.equals("look_out")) to = c.getEyePosition().add((c.getX() - p.at.getX() - 0.5) * 4, 3, (c.getZ() - p.at.getZ() - 0.5) * 4);
        c.getLookControl().setLookAt(to.x, to.y, to.z, 30, 30);
        if (c.getNavigation().isDone() && off(c, p.spots.get(i)) <= SETTLED) { // still stepping into place, it faces where it goes
            float yaw = (float) Math.toDegrees(Math.atan2(to.z - c.getZ(), to.x - c.getX())) - 90;
            c.setYRot(yaw);
            c.setYBodyRot(yaw);
        }
    }

    /** A player who stands in a circle for three seconds has joined it; a joyful one in their own town cheers it, once a day each. */
    private static void join(Playing p) {
        if (!p.scene.circle()) return;
        double reach = 1.5;
        for (Scene.Place q : p.scene.places()) reach = Math.max(reach, Math.hypot(q.x(), q.z()) + 0.8);
        for (ServerPlayer pl : p.site.level.players()) {
            boolean in = !pl.isSpectator() && Math.hypot(pl.getX() - p.at.getX() - 0.5, pl.getZ() - p.at.getZ() - 0.5) <= reach && Math.abs(pl.getY() - p.spots.get(0).y) < 2;
            int n = in ? p.standing.merge(pl.getUUID(), STEP_TICKS, Integer::sum) : 0;
            if (!in) p.standing.remove(pl.getUUID());
            if (n == Scenes.JOIN) joined(p, pl);
        }
    }

    private static void joined(Playing p, ServerPlayer pl) {
        for (CreatureEntity c : p.cast) c.getLookControl().setLookAt(pl, 30, 30);
        p.site.level.sendParticles(p.scene.joy() ? ParticleTypes.HEART : ParticleTypes.NOTE, pl.getX(), pl.getY() + 1.6, pl.getZ(), 3, 0.4, 0.3, 0.4, 0);
        Voices.say(p.cast.get(0), p.scene.joy() ? Voice.Utterance.HAPPY : Voice.Utterance.CURIOUS);
        Optional<Town> own = RivalCities.townOf(pl.server, pl.getUUID()).filter(t -> t.id().equals(p.site.id));
        if (!p.scene.joy() || own.isEmpty()) return;
        String day = WorldClock.day(pl.server) + " " + p.site.id, mine = day + " " + pl.getUUID();
        Map<String, Integer> today = cheered.get();
        today.keySet().removeIf(k -> !k.startsWith(WorldClock.day(pl.server) + " "));
        if (today.containsKey(mine) || today.getOrDefault(day, 0) >= Scenes.CHEER_A_DAY) return;
        today.put(mine, 1);
        today.merge(day, 1, Integer::sum);
        Cheer.drop(p.site.level, pl.blockPosition(), pl, 1);
    }

    private static void end(Playing p) {
        List<Playing> l = playing.get().get(p.site.id);
        if (l != null) {
            l.remove(p);
            if (l.isEmpty()) playing.get().remove(p.site.id);
        }
        if (p.prop != null) {
            p.prop.discard();
            put(p, p.propLook, false);
        }
        Capture capture = p.begun() || !p.scene.when().after().equals("captured") ? null : captures.get().get(p.site.id);
        if (capture != null) capture.shown--; // they never got to their places: others are called instead
        if (p.fire != null && p.tick >= p.scene.lasts()) for (Entity e : List.copyOf(p.fire.embers)) if (!e.isRemoved()) quench(p, e); // called away, they leave it for others
        for (int i = 0; i < p.cast.size(); i++) {
            CreatureEntity c = p.cast.get(i);
            held.get().remove(c.getUUID());
            if (c.isRemoved()) continue;
            c.setActivity(Activity.NONE);
            c.getNavigation().stop();
            if (p.site.city.isPresent()) c.clearRestriction();
            String had = i < p.tools.size() ? p.tools.get(i) : null, shown = p.holds(i);
            if (had != null && !shown.isEmpty() && c.tribeTool().equals(shown)) c.setTribeTool(had);
        }
    }

    // ---- a stand, and tests ---------------------------------------------------------------------------------------

    /** Plays one scene of this settlement's at a spot, whatever the hour or the mood, if there are free citizens and room. */
    public static boolean play(MinecraftServer server, UUID settlement, String id, BlockPos at) {
        Scene scene = REGISTRY.all().get(id);
        Optional<Site> s = TribeSavedData.get(server).get(settlement).flatMap(t -> site(server, t));
        if (!enabled() || scene == null || !scene.staged() || s.isEmpty() || danger(s.get())) return false;
        List<Playing> now = playing.get().getOrDefault(settlement, List.of());
        if (now.size() >= Scenes.AT_ONCE || now.stream().anyMatch(p -> Scenes.crowded(p.at.getX(), p.at.getZ(), at.getX(), at.getZ()))) return false;
        return begin(s.get(), id, scene, at, free(s.get()), null, null);
    }

    /** How many embers still glow at a settlement (tests). */
    public static int forTestsEmbers(UUID settlement) {
        return fires.get().getOrDefault(settlement, List.of()).stream().mapToInt(f -> f.out() ? 0 : f.embers.size()).sum();
    }

    /** Begins this scene at a city as if it had been chosen (tests). */
    public static boolean forTestsPut(MinecraftServer server, RivalCity c, String id) {
        return site(server, c).filter(s -> put(s, id, REGISTRY.all().get(id), free(s))).isPresent();
    }

    /** What this city would show now (tests). */
    public static Optional<Scenes.Moment> forTestsMoment(MinecraftServer server, RivalCity c) {
        return site(server, c).map(s -> moment(s, free(s).size()));
    }

    /** What this settlement would show now. */
    public static Optional<Scenes.Moment> forTestsMoment(MinecraftServer server, UUID settlement) {
        return TribeSavedData.get(server).get(settlement).flatMap(t -> site(server, t)).map(s -> moment(s, free(s).size()));
    }
}
