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
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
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
        final BlockPos at;
        final List<Vec3> spots;
        final List<CreatureEntity> cast;
        private final List<String> tools = new ArrayList<>();
        private final Map<UUID, Integer> standing = new HashMap<>();
        @Nullable private Entity prop;
        private int walked, tick = -1;
        private Scene.Step last;

        Playing(Site site, String id, Scene scene, BlockPos at, List<Vec3> spots, List<CreatureEntity> cast) {
            this.site = site;
            this.id = id;
            this.scene = scene;
            this.at = at;
            this.spots = spots;
            this.cast = List.copyOf(cast);
        }

        /** Whether everyone is in place and it has begun. */
        public boolean begun() {
            return tick >= 0;
        }
    }

    private static final ServerScoped<Map<UUID, List<Playing>>> playing = ServerScoped.of(HashMap::new); // memory-only: scenes going on now, a few seconds each
    private static final ServerScoped<Map<UUID, Playing>> held = ServerScoped.of(HashMap::new); // memory-only: who is in one
    private static final ServerScoped<Map<UUID, Long>> next = ServerScoped.of(HashMap::new); // memory-only: when each place shows another
    private static final ServerScoped<Map<UUID, String>> shownLast = ServerScoped.of(HashMap::new); // memory-only: so that the same one isn't shown twice running
    private static final ServerScoped<Map<String, Integer>> cheered = ServerScoped.of(HashMap::new); // memory-only: today's cheer from joining in, by town and player; a restart starts the day's count again

    public static void register() {
        ContentPipeline.register(ContentType.of("scenes", CODEC, REGISTRY));
        WorldClock.every(STEP_TICKS, TownScenes::step);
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

    public static List<Playing> playing(UUID place) {
        return List.copyOf(playing.get().getOrDefault(place, List.of()));
    }

    // ---- choosing -----------------------------------------------------------------------------------------------

    private static void look(MinecraftServer server) {
        if (!enabled()) return;
        long now = server.overworld().getGameTime();
        for (Site s : sites(server)) {
            SceneStands.look(server, s.level, s.id);
            if (dev.primordia.neoforge.util.SharedTestWorld.is(server)) continue; // game tests count idle citizens: there a scene begins only when a test asks
            Long due = next.get().get(s.id);
            if (due == null) next.get().put(s.id, now + s.level.getRandom().nextInt(Scenes.GAP_LEAST)); // not all at once as somebody arrives
            else if (now >= due) {
                next.get().put(s.id, now + Scenes.GAP_LEAST + s.level.getRandom().nextInt(Scenes.GAP_MOST - Scenes.GAP_LEAST + 1));
                choose(s);
            }
        }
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
            return new Scenes.Moment(PreachRules.mood(c, today), time, Scenes.speciality(c.trait()), owner, nearest, after, has, true, free);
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
        Scene scene = REGISTRY.all().get(id.get());
        for (int i = 0; i < TRIES; i++) {
            BlockPos at = somewhere(s, scene.where());
            if (now.stream().anyMatch(p -> Scenes.crowded(p.at.getX(), p.at.getZ(), at.getX(), at.getZ())) || nearest(s.level, at, Scenes.NEAR) == null) continue;
            if (begin(s, id.get(), scene, at, free)) return true;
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
        var rng = s.level.getRandom();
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
        double angle = rng.nextDouble() * Math.PI * 2, far = least + rng.nextDouble() * (most - least);
        return middle.offset((int) Math.round(Math.cos(angle) * far), 0, (int) Math.round(Math.sin(angle) * far));
    }

    /** Where each actor stands, if there is room for all of them on this place's own land, clear of doors and vehicles. */
    private static Optional<List<Vec3>> room(Site s, Scene scene, BlockPos at) {
        List<Vec3> out = new ArrayList<>();
        Claimant land = s.land();
        for (Scene.Place p : scene.places()) {
            double x = at.getX() + 0.5 + p.x(), z = at.getZ() + 0.5 + p.z();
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
    private static boolean begin(Site s, String id, Scene scene, BlockPos at, List<CreatureEntity> free) {
        Optional<List<Vec3>> spots = room(s, scene, at);
        if (spots.isEmpty()) return false;
        List<CreatureEntity> left = new ArrayList<>(free), cast = new ArrayList<>();
        left.sort(java.util.Comparator.comparingDouble(c -> c.distanceToSqr(at.getX(), at.getY(), at.getZ())));
        for (Scene.Place p : scene.places()) {
            Optional<CreatureEntity> who = left.stream().filter(c -> c.isBaby() == p.young()).findFirst().or(() -> left.stream().findFirst());
            if (who.isEmpty()) return false;
            left.remove(who.get());
            cast.add(who.get());
        }
        Playing p = new Playing(s, id, scene, at, spots.get(), cast);
        playing.get().computeIfAbsent(s.id, k -> new ArrayList<>()).add(p);
        for (CreatureEntity c : cast) held.get().put(c.getUUID(), p);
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
            for (int i = 0; i < p.cast.size(); i++) there &= walk(p.cast.get(i), p.spots.get(i));
            if (!there) return (p.walked += STEP_TICKS) < Scenes.GIVE_UP; // somebody can't get there: everyone goes back
            p.tick = 0;
            for (int i = 0; i < p.cast.size(); i++) {
                CreatureEntity c = p.cast.get(i);
                p.tools.add(c.tribeTool());
                if (!p.scene.places().get(i).holds().isEmpty()) c.setTribeTool(p.scene.places().get(i).holds());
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

    private static boolean walk(CreatureEntity c, Vec3 to) {
        if (RivalCityWorld.cityOf(c).isPresent()) c.restrictTo(BlockPos.containing(to), 1); // townsfolk stroll about in between
        double off = Math.hypot(c.getX() - to.x, c.getZ() - to.z);
        if (off <= THERE) {
            c.getNavigation().stop();
            if (off > 0.4) c.getMoveControl().setWantedPosition(to.x, to.y, to.z, 0.6); // a path ends a step short: the last of it on foot
            return true;
        }
        if (c.getNavigation().isDone()) c.getNavigation().moveTo(to.x, to.y, to.z, 1.0);
        return false;
    }

    @Nullable
    private static Entity prop(Playing p) {
        var block = p.scene.prop().isEmpty() ? null : BuiltInRegistries.BLOCK.getOptional(ResourceLocation.tryParse(p.scene.prop())).orElse(Blocks.AIR);
        if (block == null || block == Blocks.AIR || !open(p.site.level, BlockPos.containing(p.at.getX(), p.spots.get(0).y, p.at.getZ()))) return null;
        Display.BlockDisplay d = new Display.BlockDisplay(EntityType.BLOCK_DISPLAY, p.site.level) {
            private int left = Scene.LONGEST + 100;

            @Override
            public void tick() {
                super.tick();
                if (--left <= 0) discard();
            }

            @Override
            public boolean shouldBeSaved() { return false; }
        };
        CompoundTag tag = new CompoundTag();
        tag.put("block_state", NbtUtils.writeBlockState(block.defaultBlockState()));
        d.load(tag);
        d.setPos(p.at.getX(), p.spots.get(0).y, p.at.getZ());
        p.site.level.addFreshEntity(d);
        return d;
    }

    private static void act(Playing p) {
        Scene.Step now = p.scene.at(p.tick);
        boolean fresh = now != p.last;
        p.last = now;
        ServerPlayer near = p.scene.when().greets() ? nearest(p.site.level, p.at, Scenes.NEAR) : null;
        for (int i = 0; i < p.cast.size(); i++) {
            CreatureEntity c = p.cast.get(i);
            walk(c, p.spots.get(i));
            boolean mine = now.actor() < 0 || now.actor() == i;
            String move = mine ? now.move() : "watch";
            face(p, c, i, move, near, now.actor());
            boolean beat = (p.tick / STEP_TICKS + i * 3) % 8 == 0;
            Activity a = Activity.NONE;
            switch (move) {
                case "dance" -> a = Activity.CELEBRATE;
                case "work" -> a = Activity.WORK;
                case "sit" -> a = Activity.REST;
                case "cheer" -> { if (fresh || p.tick % 60 == 0) c.celebrate(); if (beat) Voices.say(c, Voice.Utterance.HAPPY); }
                case "eat" -> { if (fresh || p.tick % 40 == 0) c.playEat(); }
                case "bow" -> { if (fresh) c.playEat(); }
                case "talk" -> { if (beat) Voices.say(c, Voice.Utterance.IDLE); }
                case "argue" -> { a = beat ? Activity.WORK : Activity.NONE; if (beat) Voices.say(c, Voice.Utterance.ANNOYED); }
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
        if (doer >= 0 && doer != i) to = p.cast.get(doer).getEyePosition();
        if (near != null) {
            Vec3 at = near.getEyePosition();
            to = p.scene.when().attitude().equals("hostile") ? c.getEyePosition().scale(2).subtract(at) : at;
        } else if (move.equals("look_out")) to = c.getEyePosition().add((c.getX() - p.at.getX() - 0.5) * 4, 3, (c.getZ() - p.at.getZ() - 0.5) * 4);
        c.getLookControl().setLookAt(to.x, to.y, to.z, 30, 30);
        if (c.getNavigation().isDone()) {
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
        if (p.prop != null) p.prop.discard();
        for (int i = 0; i < p.cast.size(); i++) {
            CreatureEntity c = p.cast.get(i);
            held.get().remove(c.getUUID());
            if (c.isRemoved()) continue;
            c.setActivity(Activity.NONE);
            c.getNavigation().stop();
            if (p.site.city.isPresent()) c.clearRestriction();
            String had = i < p.tools.size() ? p.tools.get(i) : null, shown = p.scene.places().get(i).holds();
            if (had != null && !shown.isEmpty() && c.tribeTool().equals(shown)) c.setTribeTool(had);
        }
    }

    // ---- a stand, and tests ---------------------------------------------------------------------------------------

    /** Plays one scene of this settlement's at a spot, whatever the hour or the mood, if there are free citizens and room. */
    public static boolean play(MinecraftServer server, UUID settlement, String id, BlockPos at) {
        Scene scene = REGISTRY.all().get(id);
        Optional<Site> s = TribeSavedData.get(server).get(settlement).flatMap(t -> site(server, t));
        if (!enabled() || scene == null || s.isEmpty() || danger(s.get())) return false;
        List<Playing> now = playing.get().getOrDefault(settlement, List.of());
        if (now.size() >= Scenes.AT_ONCE || now.stream().anyMatch(p -> Scenes.crowded(p.at.getX(), p.at.getZ(), at.getX(), at.getZ()))) return false;
        return begin(s.get(), id, scene, at, free(s.get()));
    }

    /** What this settlement would show now. */
    public static Optional<Scenes.Moment> forTestsMoment(MinecraftServer server, UUID settlement) {
        return TribeSavedData.get(server).get(settlement).flatMap(t -> site(server, t)).map(s -> moment(s, free(s).size()));
    }
}
