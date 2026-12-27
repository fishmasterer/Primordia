package dev.primordia.neoforge.start;

import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.core.start.StartGround;
import dev.primordia.core.start.StartGround.Bone;
import dev.primordia.core.start.StartValley;
import dev.primordia.core.start.StartValley.Found;
import dev.primordia.core.start.StartValley.Spot;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.WorldCodecs;
import dev.primordia.neoforge.save.WorldStore;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.SharedTestWorld;
import dev.primordia.neoforge.wild.FirstNeighbours;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.data.worldgen.features.MiscOverworldFeatures;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.stats.Stats;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.NoiseBasedChunkGenerator;
import net.minecraft.world.level.levelgen.NoiseGeneratorSettings;
import net.minecraft.world.level.levelgen.structure.BuiltinStructureSets;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import org.slf4j.Logger;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

/**
 * The valley a new world begins in (docs/start-valley.md): found once, before any land is made, and kept with the
 * world. Players first appear on its ledge, a little before dawn, facing the water and the great bones. A world made
 * before this, a flat one and one with land of its own keep the game's own start, and nothing here touches them.
 */
public final class StartWorld {
    private StartWorld() {}

    private static final Logger LOG = LogUtils.getLogger();

    /**
     * What the world remembers.
     *
     * @param valley where it began, if it has a start valley
     * @param herd   whether the first herd was put at the water
     */
    public record Start(Optional<Found> valley, boolean herd) {
        public static final Start NONE = new Start(Optional.empty(), false);
    }

    /** World data {@code primordia_start}. */
    public static final class Data extends WorldStore<Start> {
        public static final String NAME = "primordia_start";
        private static final Codec<Spot> SPOT = WorldCodecs.XYZ.xmap(a -> new Spot(a[0], a[1], a[2]), s -> new int[]{s.x(), s.y(), s.z()});
        private static final Codec<Found> FOUND = RecordCodecBuilder.create(i -> i.group(
                SPOT.fieldOf("Start").forGetter(Found::start),
                Codec.FLOAT.fieldOf("Yaw").forGetter(Found::yaw),
                SPOT.fieldOf("Water").forGetter(Found::water),
                SPOT.fieldOf("Nest").forGetter(Found::nest),
                SPOT.fieldOf("Beach").forGetter(Found::beach),
                SPOT.fieldOf("Bones").forGetter(Found::site),
                WorldCodecs.field(WorldCodecs.list(SPOT), "Path", List.<Spot>of()).forGetter(Found::path),
                Codec.DOUBLE.optionalFieldOf("Score", 0.0).forGetter(Found::score)
        ).apply(i, Found::new));
        static final Codec<Start> CODEC = RecordCodecBuilder.create(i -> i.group(
                WorldCodecs.optional(FOUND, "Valley").forGetter(Start::valley),
                WorldCodecs.flag("Herd").forGetter(Start::herd)
        ).apply(i, Start::new));
        public static final Kind<Start, Data> KIND = WorldStore.kind(NAME, SaveFormats.START, CODEC, () -> Start.NONE, Data::new);
        public static final Factory<Data> FACTORY = KIND.factory();

        private Data(Start s) {
            super(KIND, s);
        }

        public static Data get(MinecraftServer server) {
            return KIND.get(server);
        }
    }

    /** The valley as the threads that make land read it: set before the first chunk is made and never changed. */
    private record Drawn(ResourceKey<Level> level, Found valley, Map<Long, List<Bone>> bones) {}

    private static final ServerScoped<AtomicReference<Drawn>> drawn = ServerScoped.of(AtomicReference::new); // memory-only: read from the save when the world loads

    static void register() {
        NeoForge.EVENT_BUS.addListener((LevelEvent.Load e) -> {
            if (e.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD)
                Data.get(level.getServer()).get().valley().ifPresent(f -> show(level, f));
        });
        NeoForge.EVENT_BUS.addListener((LevelEvent.CreateSpawnPosition e) -> {
            if (e.getLevel() instanceof ServerLevel level && begin(level)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer p) arrive(p);
        });
        NeoForge.EVENT_BUS.addListener((MobSpawnEvent.PositionCheck e) -> {
            if (e.getSpawnType() == MobSpawnType.NATURAL && e.getEntity() instanceof Enemy && safe(e.getLevel().getLevel(), (int) Math.floor(e.getX()), (int) Math.floor(e.getZ())))
                e.setResult(MobSpawnEvent.PositionCheck.Result.FAIL);
        });
        WorldClock.every(40, StartWorld::herd);
    }

    /** The world's start valley, if it has one. Safe on the threads that make land. */
    public static Optional<Found> valley(ServerLevel level) {
        Drawn d = drawn.get().get();
        return d == null || d.level != level.dimension() ? Optional.empty() : Optional.of(d.valley);
    }

    static List<Bone> bones(ServerLevel level, ChunkPos chunk) {
        Drawn d = drawn.get().get();
        return d == null || d.level != level.dimension() ? List.of() : d.bones.getOrDefault(chunk.toLong(), List.of());
    }

    private static void show(ServerLevel level, Found f) {
        int[] skull = StartGround.skull(f);
        int ground = level.getChunkSource().getGenerator().getBaseHeight(skull[0], skull[1], Heightmap.Types.OCEAN_FLOOR_WG, level, level.getChunkSource().randomState());
        drawn.get().set(new Drawn(level.dimension(), f, StartGround.bones(f, ground).stream().collect(Collectors.groupingBy(b -> ChunkPos.asLong(b.x() >> 4, b.z() >> 4)))));
    }

    // ---- a new world ------------------------------------------------------------------------------------------------

    /** Finds a new world's valley and makes it the place it begins. False if it has none, and the game looks for spawn itself. */
    private static boolean begin(ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD || SharedTestWorld.is(level.getServer()) || !PrimordiaConfig.get(PrimordiaConfig.START_VALLEY)) return false;
        Optional<Found> found = find(level);
        if (found.isEmpty()) return false;
        Found f = found.get();
        Data.get(level.getServer()).update(s -> new Start(found, false));
        level.setDefaultSpawnPos(pos(f.start()), f.yaw());
        level.setDayTime(StartGround.BEGINS);
        if (level.getServer().getWorldData().worldGenOptions().generateBonusChest())
            level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getHolder(MiscOverworldFeatures.BONUS_CHEST)
                    .ifPresent(c -> c.value().place(level, level.getChunkSource().getGenerator(), level.random, pos(f.start())));
        return true;
    }

    /** Looks for a valley in a level nothing was made in yet, and from then on its land is made with it. */
    public static Optional<Found> find(ServerLevel level) {
        if (!(level.getChunkSource().getGenerator() instanceof NoiseBasedChunkGenerator gen)
                || !(gen.stable(NoiseGeneratorSettings.OVERWORLD) || gen.stable(NoiseGeneratorSettings.LARGE_BIOMES))) return Optional.empty();
        long from = System.nanoTime();
        try {
            Optional<Found> found = StartValley.find(land(level, gen));
            LOG.info("Start valley: {} in {} ms", found.map(f -> f.start() + " facing " + Math.round(f.yaw())).orElse("none found"), (System.nanoTime() - from) / 1_000_000);
            found.ifPresent(f -> show(level, f));
            return found;
        } catch (RuntimeException x) { // land made by another mod that can't be read this way: better the game's own start than no world
            LOG.error("No start valley: the land could not be read", x);
            return Optional.empty();
        }
    }

    private static StartLand land(ServerLevel level, NoiseBasedChunkGenerator gen) {
        var villages = level.registryAccess().registryOrThrow(Registries.STRUCTURE_SET).getHolder(BuiltinStructureSets.VILLAGES);
        var state = level.getChunkSource().getGeneratorState();
        state.ensureStructuresGenerated(); // before several threads ask it
        return new StartLand(gen, level.getChunkSource().randomState(), level,
                (x, z) -> villages.isPresent() && state.hasStructureChunkInRange(villages.get(), x >> 4, z >> 4, 5));
    }

    private static BlockPos pos(Spot s) {
        return new BlockPos(s.x(), s.y(), s.z());
    }

    // ---- arriving ---------------------------------------------------------------------------------------------------

    /** Someone's first moment in this world: on the ledge itself, looking out. The game would drop them up to ten blocks off, facing south. */
    private static void arrive(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        var stats = p.getStats();
        if (stats.getValue(Stats.CUSTOM.get(Stats.LEAVE_GAME)) > 0 || stats.getValue(Stats.CUSTOM.get(Stats.PLAY_TIME)) > 0) return;
        valley(level).ifPresent(f -> stand(p, level, f));
    }

    /** Stands a player on the ledge, looking over the water: beside whoever is there already. */
    public static void stand(ServerPlayer p, ServerLevel level, Found f) {
        double yaw = Math.toRadians(f.yaw());
        for (int side : new int[]{0, 2, -2, 3, -3}) {
            int x = f.start().x() + (int) Math.round(Math.cos(yaw) * side), z = f.start().z() + (int) Math.round(Math.sin(yaw) * side);
            level.getChunk(x >> 4, z >> 4);
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            if (Math.abs(y - f.start().y()) > 3) { // the slope beside the ledge, or something built over it
                if (side != 0) continue;
                y = f.start().y();
            }
            Vec3 at = new Vec3(x + 0.5, y, z + 0.5);
            boolean taken = level.players().stream().anyMatch(o -> o != p && o.distanceToSqr(at) < 1);
            if (taken) continue;
            p.teleportTo(level, at.x, at.y, at.z, f.yaw(), 4);
            return;
        }
        p.teleportTo(level, f.start().x() + 0.5, f.start().y(), f.start().z() + 0.5, f.yaw(), 4); // no room beside: together
    }

    // ---- the first herd -----------------------------------------------------------------------------------------------

    static final int HERD = 6;

    /** Puts a herd of plant-eaters at the water once, when somebody first comes near enough to see it. */
    private static void herd(MinecraftServer server) {
        ServerLevel level = server.overworld();
        var valley = valley(level);
        if (valley.isEmpty() || Data.get(server).get().herd()) return;
        BlockPos at = pos(valley.get().beach());
        if (level.players().stream().noneMatch(p -> p.blockPosition().closerThan(at, 192)) || !level.isPositionEntityTicking(at)) return;
        if (FirstNeighbours.herdAt(level, pos(valley.get().start()), at, HERD, 8).isEmpty()) LOG.info("Start valley: no plant-eaters for the herd at {}", at);
        Data.get(server).update(s -> new Start(s.valley(), true));
    }

    // ---- asked by the rest of the game ------------------------------------------------------------------------------

    /** Whether nothing that hunts may appear here yet: near the start, until the first dusk is over. */
    public static boolean safe(ServerLevel level, int x, int z) {
        return level.getDayTime() < StartGround.DUSK_OVER && valley(level).map(f -> StartGround.safe(f, level.getDayTime(), x, z)).orElse(false);
    }

    /** Whether no tree is made with the land here, so the first view stays open. */
    public static boolean treeless(ServerLevel level, BlockPos at) {
        return valley(level).map(f -> StartGround.treeless(f, at.getX(), at.getY(), at.getZ())).orElse(false);
    }

    /** Whether a find that reaches this far would crowd the valley, or forbid a Nest on its ledge or shore. */
    public static boolean keepsOff(ServerLevel level, int x, int z, int reach) {
        return valley(level).map(f -> near(f.start(), x, z, reach + HomeFinds.NO_FOUNDING + 8) || near(f.nest(), x, z, reach + HomeFinds.NO_FOUNDING + 8)
                || near(f.site(), x, z, reach + 40)).orElse(false);
    }

    private static boolean near(Spot s, int x, int z, int reach) {
        return Math.abs(x - s.x()) <= reach && Math.abs(z - s.z()) <= reach;
    }

    /** For tests: the world's valley is this one, or none. */
    public static void forTests(ServerLevel level, Optional<Found> valley) {
        if (valley.isPresent()) show(level, valley.get());
        else drawn.get().set(null);
        Data.get(level.getServer()).update(s -> new Start(valley, true));
    }
}
