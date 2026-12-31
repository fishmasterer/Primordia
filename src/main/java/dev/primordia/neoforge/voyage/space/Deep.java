package dev.primordia.neoforge.voyage.space;

import com.mojang.logging.LogUtils;
import dev.primordia.api.event.SystemEvent;
import dev.primordia.core.galaxy.DeepRules;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.galaxy.PlanetId;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.Planet;
import dev.primordia.core.voyage.PlanetRules;
import dev.primordia.core.voyage.VoyageRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Galaxies;
import dev.primordia.neoforge.voyage.Hangars;
import dev.primordia.neoforge.voyage.Jumps;
import dev.primordia.neoforge.voyage.Landings;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundInitializeBorderPacket;
import net.minecraft.network.protocol.game.ClientboundMoveVehiclePacket;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.progress.ChunkProgressListener;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.BiomeManager;
import net.minecraft.world.level.biome.FixedBiomeSource;
import net.minecraft.world.level.chunk.ChunkGenerator;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.dimension.DimensionType;
import net.minecraft.world.level.dimension.LevelStem;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.storage.DerivedLevelData;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.server.ServerStartingEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.slf4j.Logger;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * The Deep: the one dimension ships fly in between planets (docs/the-deep.md). Every star has its own part of it, and
 * what is there is worked out from the galaxy ({@link SystemLayout}), never saved. A planet is a ball that only the
 * client draws and the server measures distances to. Climb out of a planet's sky and you are beside its ball; fly into
 * a ball's air and you are over its land.
 *
 * <p>For other features: {@link #systemOf(ServerPlayer)} and {@link #systemOf(Level, Vec3)} say which star someone is
 * at, {@link #bodies} what is there, and {@link SystemEvent} that a player came or went.
 */
public final class Deep {
    private Deep() {}

    private static final Logger LOG = LogUtils.getLogger();
    public static final String ID = Primordia.MODID + ":deep";
    private static final ResourceLocation NAME = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "deep");
    public static final ResourceKey<Level> KEY = ResourceKey.create(Registries.DIMENSION, NAME);
    private static final DeferredRegister<com.mojang.serialization.MapCodec<? extends ChunkGenerator>> GENERATORS =
            DeferredRegister.create(Registries.CHUNK_GENERATOR, Primordia.MODID);

    /** A refused dive is tried again this often while the ship stays in the planet's air, in ticks. */
    private static final int AGAIN = 40;
    /** How long a pad waits for a ship's surroundings to load, in ticks. */
    private static final int FETCH = 600;
    /** Someone with no ship they can reach is taken back to one, or home, after this many seconds. */
    private static final int ALONE = 60;
    /** How near a ship counts as in reach of someone outside, in blocks. */
    private static final double REACH = 128, STATION_REACH = 320;
    /** The most other ships one player is told of. */
    static final int BLIPS = 32;

    /** Client side: the system the local player is in, once the server has sent it. */
    public static Supplier<SystemLayout> seen = () -> null;

    private static final ServerScoped<Map<Integer, SystemLayout>> layouts = ServerScoped.of(HashMap::new); // memory-only: worked out from the galaxy and the planets' files
    /** The planets' files the layouts were worked out from: a reload swaps the map, and they are worked out again. */
    private static final ServerScoped<List<Map<String, Planet>>> from = ServerScoped.of(ArrayList::new); // memory-only: one entry, compared by identity
    private static final ServerScoped<Map<UUID, Integer>> where = ServerScoped.perPlayer(HashMap::new); // memory-only: the star each player in the Deep was last told of
    private static final ServerScoped<Map<UUID, Integer>> again = ServerScoped.perPlayer(HashMap::new); // memory-only: the tick a refused dive may be tried again
    private static final ServerScoped<Map<UUID, Integer>> alone = ServerScoped.perPlayer(HashMap::new); // memory-only: seconds each player has been out of reach of a ship
    private static final ServerScoped<Set<UUID>> died = ServerScoped.of(HashSet::new); // memory-only: who died in the Deep, until they respawn
    /** Ships a pad is waiting for, by owner, while the place they were left in loads. */
    private static final ServerScoped<Map<UUID, Fetch>> fetches = ServerScoped.of(HashMap::new); // memory-only: seconds long; use the pad again
    private static final ServerScoped<Map<UUID, String>> courses = ServerScoped.perPlayer(HashMap::new); // memory-only: the body each pilot picked on the map

    public static void register(IEventBus modBus) {
        GENERATORS.register("deep", () -> DeepChunks.CODEC);
        GENERATORS.register("battlefield", () -> dev.primordia.neoforge.civ.field.FieldChunks.CODEC);
        GENERATORS.register(modBus);
        modBus.addListener(DeepPayloads::register);
        NeoForge.EVENT_BUS.addListener((ServerStartingEvent e) -> open(e.getServer()));
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post e) -> tick(e.getServer()));
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            // Loose things float where they are.
            if (is(e.getLevel()) && !dev.primordia.neoforge.voyage.headquarters.Stations.air(e.getLevel(), e.getEntity().position()) && (e.getEntity() instanceof ItemEntity || e.getEntity() instanceof ExperienceOrb)) e.getEntity().setNoGravity(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingDeathEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && is(p.level())) died.get().add(p.getUUID());
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p && !e.isEndConquered() && died.get().remove(p.getUUID())) comeBack(p);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) moved(p, -1);
        });
        WorldClock.everyPlayer(20, Deep::second);
        Warps.register();
    }

    // ---- the dimension ----------------------------------------------------------------------------------------

    /** Opens the Deep as the server starts, before anyone can log in to it. It isn't in a data pack, so old worlds have it too. */
    private static void open(MinecraftServer server) {
        if (server.getLevel(KEY) != null) return;
        var reg = server.registryAccess();
        Holder<DimensionType> type = reg.lookupOrThrow(Registries.DIMENSION_TYPE).getOrThrow(ResourceKey.create(Registries.DIMENSION_TYPE, NAME));
        var biome = reg.lookupOrThrow(Registries.BIOME).getOrThrow(ResourceKey.create(Registries.BIOME, NAME));
        // Its own copy of the galaxy: chunks are made off the server thread.
        Galaxy galaxy = Galaxies.galaxy(server);
        DeepChunks chunks = new DeepChunks(new FixedBiomeSource(biome), galaxy);
        dev.primordia.neoforge.voyage.WorldBreaker.gone(server).forEach(chunks::gone);
        openLevel(server, KEY, new LevelStem(type, chunks));
        LOG.info("Opened the Deep: {} stars", galaxy.size());
    }

    /** Opens a world that is in no data pack. It has a border of its own, so a small one in the overworld doesn't matter. */
    public static void openLevel(MinecraftServer server, ResourceKey<Level> key, LevelStem stem) {
        ServerLevel level = new ServerLevel(server, server.executor, server.storageSource,
                new DerivedLevelData(server.getWorldData(), server.getWorldData().overworldData()), key, stem, QUIET, false,
                BiomeManager.obfuscateSeed(server.overworld().getSeed()), List.of(), false, server.overworld().getRandomSequences());
        server.forgeGetWorldMap().put(key, level);
        server.markWorldsDirty();
        NeoForge.EVENT_BUS.post(new LevelEvent.Load(level));
        level.setSpawnSettings(false, false);
        // The game brought back every other level's /forceload chunks before this one was open.
        level.getForcedChunks().forEach((long c) -> level.getChunkSource().updateChunkForced(new ChunkPos(c), true));
    }

    /** Nobody watches it load. */
    private static final ChunkProgressListener QUIET = new ChunkProgressListener() {
        @Override
        public void updateSpawnPos(ChunkPos pos) {}

        @Override
        public void onStatusChange(ChunkPos pos, @Nullable ChunkStatus status) {}

        @Override
        public void start() {}

        @Override
        public void stop() {}
    };

    /** Whether ships fly in space on this server ({@code spaceFlight}). Off, the map opens above the clouds and ships jump. */
    public static boolean on() {
        return PrimordiaConfig.get(PrimordiaConfig.SPACE_FLIGHT);
    }

    public static boolean is(@Nullable Level level) {
        return level != null && level.dimension() == KEY;
    }

    public static ServerLevel level(MinecraftServer server) {
        return java.util.Objects.requireNonNull(server.getLevel(KEY), "The Deep isn't open");
    }

    // ---- who is where -----------------------------------------------------------------------------------------

    /** The star whose space a place is in; empty outside the Deep. */
    public static Optional<Star> systemOf(Level level, Vec3 at) {
        if (!is(level) || level.getServer() == null) return Optional.empty();
        return Galaxies.galaxy(level.getServer()).star(SystemLayout.starAt(at.x, at.z));
    }

    public static Optional<Star> systemOf(ServerPlayer p) {
        return systemOf(p.level(), p.position());
    }

    /** Everything round a star: its sun first, then its planets, with where each is in the Deep. */
    public static List<SystemLayout.Body> bodies(MinecraftServer server, Star star) {
        return layout(server, star).bodies();
    }

    public static SystemLayout layout(MinecraftServer server, Star star) {
        Map<String, Planet> files = Planets.all();
        List<Map<String, Planet>> was = from.get();
        if (was.isEmpty() || was.get(0) != files) {
            was.clear();
            was.add(files);
            layouts.get().clear();
        }
        return layouts.get().computeIfAbsent(star.address(), a -> layout(star, files, dev.primordia.neoforge.voyage.WorldBreaker.gone(server, a)));
    }

    /** A star's planets are not what they were: it is laid out afresh, and everyone there is told. */
    public static void changed(MinecraftServer server, Star star) {
        layouts.get().remove(star.address());
        if (level(server).getChunkSource().getGenerator() instanceof DeepChunks c) c.gone(star.address(), dev.primordia.neoforge.voyage.WorldBreaker.gone(server, star.address()));
        for (ServerPlayer p : server.getPlayerList().getPlayers()) if (Integer.valueOf(star.address()).equals(where.get().get(p.getUUID()))) tell(p, star);
    }

    private static SystemLayout layout(Star star, Map<String, Planet> files, java.util.Set<Integer> gone) {
        List<SystemLayout.Place> story = new ArrayList<>();
        if (star.role() != Star.Role.NONE) new TreeMap<>(files).forEach((id, f) -> {
            if (f.starRole() == star.role()) story.add(new SystemLayout.Place(id, f.name(), f.orbit(), f.angle(), f.gravity()));
        });
        return SystemLayout.of(star, story, gone);
    }

    /** A star of a made-up galaxy as {@link #write} sends it, for development screenshots (DevShots) with no world open. */
    public static CompoundTag devSystem(java.util.function.Predicate<Star> which) {
        Galaxy g = Galaxy.generate(42, Galaxy.DEFAULT_SIZE);
        Star star = g.stars().stream().filter(which).findFirst().orElseThrow();
        return write(layout(star, Planets.all(), java.util.Set.of()), star, g, null);
    }

    /** A planet's ball: its star and which body it is. */
    record Ball(Star star, SystemLayout layout, SystemLayout.Body body) {}

    /** The ball a level is the land of, if ships fly up from it: a planet, the overworld, or where the player's own pad is. */
    static Optional<Ball> ballOf(MinecraftServer server, Level level, String homeDim) {
        Galaxy g = Galaxies.galaxy(server);
        String dim = level.dimension().location().toString(), body;
        Optional<Star> star;
        Optional<PlanetId> made = PlanetId.ofDimension(dim);
        Optional<Map.Entry<String, Planet>> file = Planets.entryAt(level);
        if (made.isPresent()) {
            star = number(made.get().star()).flatMap(g::star);
            body = dim;
        } else if (file.isPresent()) {
            star = Optional.of(g.role(file.get().getValue().starRole()));
            body = file.get().getKey();
        } else if (level.dimension() == Level.OVERWORLD || dim.equals(homeDim)) {
            star = Optional.of(g.home());
            body = SystemLayout.HOME;
        } else return Optional.empty();
        if (star.isEmpty()) return Optional.empty();
        SystemLayout l = layout(server, star.get());
        // A test planet can have an address no star owns: its ball is home's, so there is a way back from it.
        return l.body(body).map(b -> new Ball(star.get(), l, b));
    }

    static Optional<Integer> number(String s) {
        try {
            return Optional.of(Integer.parseInt(s));
        } catch (NumberFormatException e) {
            return Optional.empty();
        }
    }

    // ---- what it is like out here -----------------------------------------------------------------------------

    /** The Deep as a planet's rules see it: no air, and the sun's heat too for whoever is close to it. */
    public static Planet around(ServerPlayer p) {
        return new Planet("The Deep", 1, 0, ID, true, 1, scorched(p) ? List.of("no_air", "heat") : List.of("no_air"), List.of(), 0, "");
    }

    /** Whether someone is so near the sun that a ship is no shelter. */
    public static boolean scorched(ServerPlayer p) {
        return scorched(p.serverLevel(), p.position());
    }

    private static boolean scorched(ServerLevel level, Vec3 at) {
        return systemOf(level, at).map(s -> DeepRules.hot(layout(level.getServer(), s), at.x, at.y, at.z)).orElse(false);
    }

    /** Whether ships climb out of this level's sky into the Deep. Either side. */
    public static boolean leaves(Level level) {
        return on() && (level.dimension() == Level.OVERWORLD || Planets.at(level).isPresent()
                || PlanetId.ofDimension(level.dimension().location().toString()).isPresent());
    }

    /** The highest a ship climbs in a level: out of the sky where there is somewhere to climb to. Either side. */
    public static double ceiling(Level level) {
        return leaves(level) ? DeepRules.LEAVE + 10 : VoyageRules.ceiling(level.getMaxBuildHeight());
    }

    /** A move in the Deep, kept out of the balls and inside the system. Either side; a client that hasn't been told of the system yet moves freely. */
    public static double[] steer(Level level, Vec3 at, double[] v, double gap) {
        SystemLayout l = level.isClientSide ? seen.get() : systemOf(level, at).map(s -> layout(level.getServer(), s)).orElse(null);
        return l == null ? v : DeepRules.steer(l, at.x, at.y, at.z, v, gap);
    }

    // ---- up and down ------------------------------------------------------------------------------------------

    private static void tick(MinecraftServer server) {
        int now = server.getTickCount();
        Warps.tick(server);
        dev.primordia.neoforge.voyage.Autopilot.tick(server);
        for (ServerPlayer p : List.copyOf(server.getPlayerList().getPlayers())) {
            if (p.isRemoved()) continue;
            if (on() && !p.isDeadOrDying()) Jumps.piloting(p).filter(s -> !Warps.warping(p)).ifPresent(ship -> {
                if (is(ship.level())) {
                    if (!strayed(p, ship)) dive(p, ship, now);
                } else if (ship.getY() >= DeepRules.LEAVE) rise(p, ship);
                else if (now % 100 == 0 && leaves(ship.level())) // the globes it will see from up there take a while to look over
                    ballOf(server, ship.level(), Jumps.homeDim(p)).ifPresent(b -> Globes.survey(server, b.star(), p));
            });
            moved(p, systemOf(p).map(Star::address).orElse(-1));
        }
        fetches(server);
        if (now % 10 == 0) blips(server);
    }

    /**
     * Only a warp or a black hole takes a ship to another star. The pilot's own game moves the ship and keeps it inside
     * its system; one that has been changed not to is put back where it was. Otherwise writes down where the ship is.
     */
    private static boolean strayed(ServerPlayer p, ShipEntity ship) {
        DeepShips ships = DeepShips.get(p.server);
        Optional<BlockPos> was = ships.at(ship.owner(), ship.getUUID()); // a warp makes a new body, so it has no place yet
        if (was.isPresent() && !systemOf(ship.level(), Vec3.atCenterOf(was.get())).equals(systemOf(ship.level(), ship.position()))) {
            ship.setDeltaMovement(Vec3.ZERO);
            ship.teleportTo(was.get().getX() + 0.5, was.get().getY(), was.get().getZ() + 0.5);
            p.connection.send(new ClientboundMoveVehiclePacket(ship));
            return true;
        }
        ships.put(ship.owner(), ship.getUUID(), ship.blockPosition());
        return false;
    }

    // ---- ships left out here ----------------------------------------------------------------------------------

    /** A pad waiting for a ship: the pad, the body, where it was left, and the tick to give up. */
    private record Fetch(ResourceKey<Level> dim, BlockPos pad, UUID body, BlockPos at, int until) {}

    /** Where a player's ship was left in the Deep, if that is where its body is. */
    private static Optional<BlockPos> leftAt(ServerPlayer p) {
        return Voyage.Data.get(p.server).ship(p.getUUID()).filter(r -> r.body() != null).flatMap(r -> DeepShips.get(p.server).at(p.getUUID(), r.body()));
    }

    /**
     * Calls a ship back to a pad from where it was left in the Deep, with its cargo. Nobody may be near it, so the place
     * is loaded first and the ship comes a moment later. Whether there is one to wait for.
     */
    public static boolean fetch(ServerPlayer p, ServerLevel level, BlockPos pad) {
        Optional<BlockPos> at = leftAt(p);
        if (at.isEmpty()) return false;
        Jumps.hold(level(p.server), at.get());
        fetches.get().put(p.getUUID(), new Fetch(level.dimension(), pad.immutable(),
                Voyage.Data.get(p.server).ship(p.getUUID()).orElseThrow().body(), at.get(), p.server.getTickCount() + FETCH));
        Notify.bar(p, Notify.Tone.NOTE, "voyage.pad.fetching");
        return true;
    }

    private static void fetches(MinecraftServer server) {
        if (fetches.get().isEmpty()) return;
        ServerLevel deep = level(server);
        fetches.get().entrySet().removeIf(e -> {
            Fetch f = e.getValue();
            ServerPlayer p = server.getPlayerList().getPlayer(e.getKey());
            ServerLevel to = server.getLevel(f.dim());
            if (to == null) return true;
            if (deep.getEntity(f.body()) instanceof ShipEntity s && s.isAlive()) {
                if (p != null && Hangars.inUse(p, s)) return true; // a friend got to it first
                Voyage.recall(s, to, f.pad());
                if (p != null) Voyage.recalled(p);
                return true;
            }
            if (server.getTickCount() < f.until()) return false;
            DeepShips.get(server).forget(e.getKey()); // the next use of the pad makes a new one
            if (p != null) Notify.bar(p, Notify.Tone.NOTE, "voyage.pad.not_found");
            return true;
        });
    }

    /** A ship climbing out of a planet's sky comes out beside its ball, facing away from it. */
    public static Optional<ShipEntity> rise(ServerPlayer p, ShipEntity ship) {
        Optional<Ball> ball = ballOf(p.server, ship.level(), Jumps.homeDim(p));
        if (ball.isEmpty()) return Optional.empty();
        BlockPos middle = middle(p, ship.level(), ball.get().body());
        double[] at = ball.get().layout().above(ball.get().body(),
                SystemLayout.up(ship.getX() - middle.getX(), ship.getZ() - middle.getZ(), half(ball.get().body(), Planets.at(ship.level()))));
        Optional<ShipEntity> up = Jumps.carry(p, ship, level(p.server), new Vec3(at[0], at[1], at[2]), (float) at[3], 0, 0);
        if (up.isPresent()) Galaxies.leaveOrbit(p);
        return up;
    }

    /** The body a level is the land of, by its id. */
    public static Optional<String> overBody(ServerPlayer p, Level level) {
        return ballOf(p.server, level, Jumps.homeDim(p)).map(b -> b.body().id());
    }

    /** Writes down where a ship is that no pilot's game flies, so that a pad can find it. */
    public static void wasAt(ShipEntity ship) {
        if (ship.owner() != null) DeepShips.get(ship.getServer()).put(ship.owner(), ship.getUUID(), ship.blockPosition());
    }

    /** How far each way from its middle a body's land is spread round its ball. */
    static double half(SystemLayout.Body b, Optional<Planet> planet) {
        return b.kind() == SystemLayout.Kind.HOME ? SystemLayout.HOME_HALF : half(planet);
    }

    /** The same for any planet but home. */
    public static double half(Optional<Planet> planet) {
        return planet.filter(f -> f.edge() > 0).map(f -> SystemLayout.half(f.edge())).orElse(150.0); // the End has no edge, and little land
    }

    /** The middle of a ball's land: your pad at home, the middle of the map on a planet. */
    private static BlockPos middle(ServerPlayer p, Level level, SystemLayout.Body b) {
        if (b.kind() != SystemLayout.Kind.HOME) return BlockPos.ZERO;
        return homeMiddle(p, level.dimension().location().toString());
    }

    private static BlockPos homeMiddle(ServerPlayer p, String dim) {
        return Jumps.homePad(p).filter(s -> s.dim().equals(dim)).map(s -> s.pos()).orElseGet(() -> p.server.overworld().getSharedSpawnPos());
    }

    /** The middle of the home ball's land for a player who flies up from the overworld. */
    static BlockPos homeMiddle(ServerPlayer p) {
        return homeMiddle(p, Level.OVERWORLD.location().toString());
    }

    /** This near a gas giant's clouds a pilot is told there is no ground under them. */
    private static final double CLOUDS = 24;

    /** What a ship flying into something's air does: a planet lands it, a black hole throws it to its pair. */
    private static void dive(ServerPlayer p, ShipEntity ship, int now) {
        Optional<Star> star = systemOf(ship.level(), ship.position());
        if (star.isEmpty()) return;
        SystemLayout l = layout(p.server, star.get());
        Optional<SystemLayout.Body> in = l.holding(ship.getX(), ship.getY(), ship.getZ()).filter(b -> b.kind() != SystemLayout.Kind.SUN && b.kind() != SystemLayout.Kind.GIANT);
        if (in.isEmpty()) {
            if (l.bodies().stream().anyMatch(b -> b.kind() == SystemLayout.Kind.GIANT && b.distance(ship.getX(), ship.getY(), ship.getZ()) < b.radius() + CLOUDS)) {
                if (again.get().getOrDefault(p.getUUID(), 0) > now) return;
                Notify.bar(p, Notify.Tone.NOTE, "voyage.deep.giant");
                again.get().put(p.getUUID(), now + AGAIN);
                return;
            }
            again.get().remove(p.getUUID());
            return;
        }
        if (again.get().getOrDefault(p.getUUID(), 0) > now) return;
        boolean gone = in.get().kind() == SystemLayout.Kind.BLACK_HOLE ? Warps.fall(p, ship, star.get()) : land(p, ship, star.get(), in.get());
        if (gone) again.get().remove(p.getUUID());
        else again.get().put(p.getUUID(), now + AGAIN);
    }

    private static boolean land(ServerPlayer p, ShipEntity ship, Star star, SystemLayout.Body b) {
        ServerLevel to;
        Planet planet = null;
        switch (b.kind()) {
            case HOME -> {
                to = Jumps.level(p.server, Jumps.homeDim(p));
                if (to == null || Planets.at(to).isPresent()) to = p.server.overworld(); // a pad on another planet isn't the home world
            }
            case STORY -> {
                planet = Planets.get(b.id()).orElse(null);
                Optional<PlanetRules.JumpRefusal> no = Jumps.diveRefusal(p, b.id(), planet);
                if (no.isPresent()) {
                    Notify.bar(p, Notify.Tone.NOTE, "voyage.jump." + no.get().name().toLowerCase(java.util.Locale.ROOT));
                    return false;
                }
                to = Jumps.level(p.server, planet.dimension());
            }
            default -> {
                Grounds.Opened o = Grounds.Hook.current.open(p, star.address(), b.index());
                to = o.level();
                if (to == null) {
                    Notify.bar(p, Notify.Tone.NOTE, o.refusal().isEmpty() ? "voyage.deep.no_landing" : o.refusal());
                    return false;
                }
                planet = Planets.at(to).orElse(null);
            }
        }
        if (to == null) {
            Notify.bar(p, Notify.Tone.NOTE, "voyage.jump.closed");
            return false;
        }
        BlockPos middle = middle(p, to, b);
        double[] g = SystemLayout.ground(b, ship.getX(), ship.getY(), ship.getZ(), half(b, Optional.ofNullable(planet)));
        int x = middle.getX() + (int) Math.round(g[0]), z = middle.getZ() + (int) Math.round(g[1]);
        BlockPos ground = null;
        boolean atOutpost = false;
        if (planet != null) {
            BlockPos under = ground(to, x, z);
            boolean dry = dry(to, under);
            if (!dry) { // the beacon is set at the nearest landing zone; the ship still comes down where it was aimed
                List<Integer> zone = zone(planet, x, z);
                under = ground(to, zone.get(0), zone.get(1));
                if (under.getY() <= to.getMinBuildHeight() + 1) under = new BlockPos(under.getX(), 64, under.getZ());
            }
            Optional<BlockPos> outpost = Jumps.outpost(p, to);
            atOutpost = outpost.isPresent();
            ground = outpost.orElse(under);
        }
        List<Entity> riders = new ArrayList<>(ship.getPassengers());
        Vec3 at = new Vec3(x + 0.5, DeepRules.ARRIVE, z + 0.5);
        if (Jumps.carry(p, ship, to, at, ship.getYRot(), 30, 0).isEmpty()) return false;
        if (b.id().equals(courses.get().get(p.getUUID()))) course(p, "");
        if (planet != null) Jumps.landed(p, riders, to, b.id(), planet, ground, atOutpost);
        Jumps.arrived(p, to, at, planet);
        if (planet != null) Jumps.skyRolls(p, to, b.id(), planet, ground);
        return true;
    }

    private static BlockPos ground(ServerLevel level, int x, int z) {
        level.getChunk(x >> 4, z >> 4); // generate it now
        return level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(x, 0, z));
    }

    /** Whether a beacon can stand here: on something, and not on the sea. */
    private static boolean dry(ServerLevel level, BlockPos at) {
        return at.getY() > level.getMinBuildHeight() + 1 && level.getFluidState(at.below()).isEmpty();
    }

    private static List<Integer> zone(Planet planet, int x, int z) {
        return planet.zones().stream().min(java.util.Comparator.comparingDouble(q -> Math.hypot(q.get(0) - x, q.get(1) - z))).orElse(List.of(0, 0));
    }

    // ---- nobody is lost ---------------------------------------------------------------------------------------

    /** Once a second for everyone: whoever is out here with no ship in reach, or has drifted out of it, is brought back. */
    private static void second(ServerPlayer p) {
        if (!is(p.level()) || p.isDeadOrDying()) {
            alone.get().remove(p.getUUID());
            return;
        }
        Optional<ShipEntity> piloted = Jumps.piloting(p);
        if (!on()) { // switched off with ships still up here
            if (piloted.isEmpty() || !homeward(p, piloted.get())) {
                p.stopRiding();
                Planets.sendHome(p);
            }
            return;
        }
        if (p.isSpectator()) return;
        if (DeepRules.out(p.getY()) || systemOf(p).isEmpty()) {
            if (piloted.isPresent()) homeward(p, piloted.get());
            else {
                p.stopRiding();
                comeBack(p);
                Notify.bar(p, Notify.Tone.NOTE, "voyage.deep.fetched");
            }
            return;
        }
        boolean near = p.getVehicle() instanceof ShipEntity || Jumps.seating(p) || p.getAbilities().flying
                || !p.level().getEntitiesOfClass(ShipEntity.class, p.getBoundingBox().inflate(REACH), s -> Jumps.mayBoard(p, s)).isEmpty();
        // From one end of a station to the ships at the other.
        near = near || dev.primordia.neoforge.voyage.headquarters.Stations.air(p.level(), p.position())
                && !p.level().getEntitiesOfClass(ShipEntity.class, p.getBoundingBox().inflate(STATION_REACH), s -> Jumps.mayBoard(p, s)).isEmpty();
        if (near) alone.get().remove(p.getUUID());
        else if (alone.get().merge(p.getUUID(), 1, Integer::sum) >= ALONE) {
            alone.get().remove(p.getUUID());
            comeBack(p);
            Notify.bar(p, Notify.Tone.NOTE, "voyage.deep.fetched");
        }
    }

    /** Takes a pilot, their ship and everyone aboard over their home pad, from anywhere, for nothing. */
    public static boolean homeward(ServerPlayer p, ShipEntity ship) {
        ServerLevel to = Jumps.level(p.server, Jumps.homeDim(p));
        if (to == null) return false;
        BlockPos pad = Jumps.homePad(p).map(s -> s.pos()).orElse(to.getSharedSpawnPos());
        Vec3 at = new Vec3(pad.getX() + 0.5, Math.min(pad.getY() + PlanetRules.ARRIVE_ABOVE, to.getMaxBuildHeight() - 16), pad.getZ() + 0.5);
        if (Jumps.carry(p, ship, to, at, ship.getYRot(), Float.NaN, 0).isEmpty()) return false;
        Jumps.arrived(p, to, at, null);
        return true;
    }

    /**
     * Brings someone back who fell out of the Deep, died in it or was left behind: into their own ship if it is still
     * out here, else a ship of their team's, else home.
     */
    public static void comeBack(ServerPlayer p) {
        ServerLevel deep = level(p.server);
        Optional<ShipEntity> own = Jumps.body(p);
        if (own.isPresent() ? is(own.get().level()) : leftAt(p).isPresent()) {
            BlockPos at = own.map(Entity::blockPosition).orElseGet(() -> leftAt(p).orElseThrow());
            Optional<UUID> body = own.map(Entity::getUUID).or(() -> Voyage.Data.get(p.server).ship(p.getUUID())
                    .flatMap(r -> Optional.ofNullable(r.body())));
            // Not back into the fire that killed them.
            if (body.isPresent() && !scorched(deep, Vec3.atCenterOf(at)) && own.map(s -> s.getPassengers().size() < s.stats().seats()).orElse(true)) {
                into(p, deep, at, body.get());
                return;
            }
        }
        for (ServerPlayer mate : p.server.getPlayerList().getPlayers()) {
            Optional<ShipEntity> s = mate == p ? Optional.empty() : Jumps.piloting(mate);
            if (s.isPresent() && is(s.get().level()) && Jumps.mayBoard(p, s.get()) && !scorched(deep, s.get().position())) {
                into(p, deep, s.get().blockPosition(), s.get().getUUID());
                return;
            }
        }
        Planets.sendHome(p);
    }

    /** Puts someone beside a ship and into it. If it turns out not to be there they are sent home ({@link Jumps#seatSoon}). */
    private static void into(ServerPlayer p, ServerLevel deep, BlockPos at, UUID ship) {
        Jumps.hold(deep, at);
        p.teleportTo(deep, at.getX() + 0.5, at.getY() + 1.5, at.getZ() + 0.5, p.getYRot(), 0);
        p.setDeltaMovement(Vec3.ZERO);
        Jumps.seatSoon(p, ship, deep, -1);
    }

    // ---- what the client is told ------------------------------------------------------------------------------

    /** Tells a player, and everyone listening, that they came to a star or left one. {@code star} is -1 outside the Deep. */
    private static void moved(ServerPlayer p, int star) {
        Integer was = star < 0 ? where.get().remove(p.getUUID()) : where.get().put(p.getUUID(), star);
        if (was == null ? star < 0 : was == star) return;
        if (was != null) NeoForge.EVENT_BUS.post(new SystemEvent.Left(p, was));
        if (star < 0) {
            Net.send(p, new DeepPayloads.System(new CompoundTag()));
            dev.primordia.neoforge.voyage.Rides.lost(p);
            return;
        }
        // The game sends every player the overworld's border, wherever they are.
        p.connection.send(new ClientboundInitializeBorderPacket(p.serverLevel().getWorldBorder()));
        Star s = Galaxies.galaxy(p.server).star(star).orElseThrow();
        MinecraftServer server = p.server;
        var ground = Globes.prepare(server, star);
        var lands = Globes.survey(server, s, p);
        boolean ready = ground.isDone(), seen = lands.isDone();
        tell(p, s);
        // Through a black hole or on joining, nothing rolled them on the way: their names, skies and ground follow. So does
        // the ground of home and the story's planets, which takes longer to look over.
        Runnable more = () -> {
            ServerPlayer now = server.getPlayerList().getPlayer(p.getUUID());
            if (now != null && Integer.valueOf(star).equals(where.get().get(now.getUUID())))
                tell(now, s);
        };
        if (!ready) ground.thenRunAsync(more, server);
        if (!seen) lands.thenRunAsync(more, server);
        Net.send(p, new DeepPayloads.Course(courses.get().getOrDefault(p.getUUID(), "")));
        NeoForge.EVENT_BUS.post(new SystemEvent.Arrived(p, star));
    }

    private static void tell(ServerPlayer p, Star star) {
        Net.send(p, new DeepPayloads.System(write(layout(p.server, star), star, Galaxies.galaxy(p.server), p.server, p)));
    }

    /** Shows someone in a ship's rooms what is round the star it is at, for its windows; null for nothing. They aren't there themselves. */
    public static void show(ServerPlayer p, @Nullable Star star) {
        if (star == null) Net.send(p, new DeepPayloads.System(new CompoundTag()));
        else {
            var ground = Globes.prepare(p.server, star.address());
            var lands = Globes.survey(p.server, star, p);
            boolean ready = ground.isDone(), seen = lands.isDone();
            tell(p, star);
            Runnable more = () -> dev.primordia.neoforge.voyage.Rides.lost(p); // and is shown it again, with the planets' ground
            if (!ready) ground.thenRunAsync(more, p.server);
            if (!seen) lands.thenRunAsync(more, p.server);
        }
    }

    /** The body a pilot is flying to: marked on their screen until they get there. "" for none. */
    static void course(ServerPlayer p, String body) {
        if (body.isEmpty()) courses.get().remove(p.getUUID());
        else courses.get().put(p.getUUID(), body);
        Net.send(p, new DeepPayloads.Course(body));
    }

    /** The name of the body a ship is flown to, by the course of who flies it. */
    public static Optional<String> bound(dev.primordia.neoforge.voyage.ShipEntity ship, ServerPlayer pilot) {
        return systemOf(ship.level(), ship.position()).flatMap(star -> courseOf(pilot).flatMap(id -> layout(pilot.server, star).body(id)).map(b -> name(star, b)));
    }

    private static String name(Star star, SystemLayout.Body b) {
        return b.kind() == SystemLayout.Kind.GENERATED ? dev.primordia.core.galaxy.StarPlanets.name(star, b.index()) : b.name();
    }

    public static Optional<String> courseOf(ServerPlayer p) {
        return Optional.ofNullable(courses.get().get(p.getUUID()));
    }

    /** A system for its visitors: its bodies, its belt, and the galaxy's other stars as points of light with no names. */
    public static CompoundTag write(SystemLayout l, Star star, Galaxy g, @Nullable MinecraftServer server) {
        return write(l, star, g, server, null);
    }

    /** @param to whose eyes it is for: their own cities are lit in their own colour */
    private static CompoundTag write(SystemLayout l, Star star, Galaxy g, @Nullable MinecraftServer server, @Nullable ServerPlayer to) {
        CompoundTag t = new CompoundTag();
        t.putInt("Star", l.star());
        t.putString("Name", star.name());
        t.putString("Kind", star.kind().id);
        dev.primordia.core.galaxy.StarPairs.of(star).ifPresent(p -> t.putString("Pair", p.id()));
        ListTag list = new ListTag();
        // With no world open (DevShots) its planets are rolled here.
        List<dev.primordia.core.galaxy.PlanetRecipe> own = server == null ? dev.primordia.core.galaxy.StarPlanets.roll(star) : List.of();
        CompoundTag waters = server == null ? new CompoundTag() : dev.primordia.neoforge.voyage.Climates.waters(server);
        for (SystemLayout.Body b : l.bodies()) {
            CompoundTag e = new CompoundTag();
            e.putString("Kind", b.kind().name());
            e.putString("Id", b.id());
            e.putInt("Index", b.index());
            e.putString("Name", name(star, b));
            e.putDouble("X", b.x());
            e.putDouble("Y", b.y());
            e.putDouble("Z", b.z());
            e.putDouble("Radius", b.radius());
            e.putLong("Seed", b.seed());
            if (waters.contains(b.id())) e.putIntArray("Water", waters.getIntArray(b.id()));
            // Named and coloured as on the map; until its star's planets are rolled, by its seed.
            if (b.kind() == SystemLayout.Kind.GENERATED)
                (server != null ? Landings.rolled(server, b.id()) : own.stream().filter(r -> r.id().dimension().equals(b.id())).findFirst()).ifPresent(r -> {
                    e.putInt("Air", r.skyColor());
                    e.putString("Name", r.name());
                    // Its own ground, seas and cloud on its ball (docs/the-deep.md, "How it looks").
                    e.putIntArray("Look", dev.primordia.core.galaxy.deep.BallLooks.of(r, Globes::fromAfar).pack());
                    (server != null ? Globes.map(b.id()) : dev.primordia.core.galaxy.deep.BallLooks.map(r, Globes::fromAfar)).ifPresent(m -> e.putByteArray("Ground", m.pack()));
                    // Its moons and ring round its ball, as from its ground (docs/planet-sky.md).
                    r.dealt().ifPresent(c -> e.putIntArray("Heavens", dev.primordia.core.galaxy.PlanetHeavens.pack(c.sky())));
                });
            if (server != null && (b.kind() == SystemLayout.Kind.HOME || b.kind() == SystemLayout.Kind.STORY)) Globes.surveyed(server, b, to).ifPresent(m -> e.putByteArray("Ground", m.pack()));
            if (server != null && b.kind() != SystemLayout.Kind.SUN && b.kind() != SystemLayout.Kind.BLACK_HOLE && b.kind() != SystemLayout.Kind.GIANT) {
                List<dev.primordia.core.galaxy.deep.CityLight> cities = Globes.cities(server, b, half(b, b.kind() == SystemLayout.Kind.GENERATED
                        ? Landings.rolled(server, b.id()).map(dev.primordia.core.galaxy.PlanetRecipe::planet) : Planets.get(b.id())), to);
                if (!cities.isEmpty()) e.putIntArray("Cities", dev.primordia.core.galaxy.deep.CityLight.pack(cities));
            }
            list.add(e);
        }
        t.put("Bodies", list);
        l.belt().ifPresent(b -> {
            t.putDouble("Belt", b.radius());
            t.putDouble("BeltHalf", b.half());
            t.putDouble("BeltTall", b.tall());
        });
        if (server != null) dev.primordia.neoforge.voyage.headquarters.Stations.seen(server, star.address()).ifPresent(s -> t.put("Station", s));
        // Two numbers a star: which way (a 65536th of a turn round, and up and down), and how bright and what kind.
        List<Integer> sky = new ArrayList<>();
        for (Star s : lights(g, star)) {
            if (s.address() == l.star()) continue;
            double far = s.distance(star), up = Math.atan2(((SystemLayout.seed(s) >>> 40 & 1023) / 1023.0 - 0.5) * 50, far);
            int round = (int) Math.round(Math.atan2(s.y() - star.y(), s.x() - star.x()) / (2 * Math.PI) * 65536) & 0xFFFF;
            sky.add(round << 16 | (int) Math.round(up / Math.PI * 65535) & 0xFFFF);
            sky.add((int) Math.round(255 * Math.max(0.25, Math.min(1, 24 / far))) << 8 | s.kind().ordinal());
        }
        t.putIntArray("Sky", sky);
        return t;
    }

    /** The most stars drawn in one system's sky. */
    static final int LIGHTS = 1000;

    /** The stars to be seen from one: all of them, or the nearest in a galaxy with more than a sky needs. */
    static List<Star> lights(Galaxy g, Star from) {
        if (g.size() <= LIGHTS) return g.stars();
        List<Star> out = List.of();
        for (double far = 128; out.size() <= LIGHTS; far *= 1.5) out = g.near(from, far); // ends: there are more than that
        return out.stream().sorted(java.util.Comparator.comparingDouble(from::distance)).limit(LIGHTS).toList();
    }

    /** The system a {@link #write} tag describes. */
    public static SystemLayout read(CompoundTag t) {
        List<SystemLayout.Body> out = new ArrayList<>();
        for (Tag x : t.getList("Bodies", Tag.TAG_COMPOUND)) {
            CompoundTag e = (CompoundTag) x;
            out.add(new SystemLayout.Body(SystemLayout.Kind.valueOf(e.getString("Kind")), e.getString("Id"), e.getInt("Index"), e.getString("Name"),
                    e.getDouble("X"), e.getDouble("Y"), e.getDouble("Z"), e.getDouble("Radius"), e.getLong("Seed")));
        }
        return new SystemLayout(t.getInt("Star"), out, t.contains("Belt")
                ? Optional.of(new SystemLayout.Belt(t.getDouble("Belt"), t.getDouble("BeltHalf"), t.getDouble("BeltTall"))) : Optional.empty());
    }

    /** The other ships being flown in a player's system, whoever's they are: x, y, z, and 1 for a friend's. */
    static int[] others(ServerPlayer p) {
        Optional<Star> here = systemOf(p);
        if (here.isEmpty()) return new int[0];
        List<Integer> out = new ArrayList<>();
        for (ServerPlayer o : p.server.getPlayerList().getPlayers()) {
            if (o == p || out.size() >= 4 * BLIPS) continue;
            Optional<ShipEntity> s = Jumps.piloting(o);
            if (s.isEmpty() || s.get() == p.getVehicle() || !systemOf(o).equals(here)) continue;
            out.addAll(List.of(s.get().getBlockX(), s.get().getBlockY(), s.get().getBlockZ(), Jumps.friends(p, s.get()) ? 1 : 0));
        }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }

    private static void blips(MinecraftServer server) {
        List<ServerPlayer> here = server.getPlayerList().getPlayers().stream().filter(q -> is(q.level())).toList();
        for (ServerPlayer p : here) {
            int[] o = java.util.stream.IntStream.concat(java.util.Arrays.stream(others(p)),
                    dev.primordia.neoforge.voyage.Errands.marks(p).stream().mapToInt(Integer::intValue)).limit(4L * BLIPS).toArray();
            if (o.length > 0) Net.send(p, new DeepPayloads.Ships(o)); // the client lets old ones fade by itself
        }
    }

    // ---- for tests --------------------------------------------------------------------------------------------

    public static int[] forTestsOthers(ServerPlayer p) {
        return others(p);
    }

    /** A second passing for someone out here, {@code n} times over. */
    public static void forTestsSeconds(ServerPlayer p, int n) {
        for (int i = 0; i < n; i++) second(p);
    }
}
