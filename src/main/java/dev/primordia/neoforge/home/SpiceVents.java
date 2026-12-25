package dev.primordia.neoforge.home;

import dev.primordia.core.civ.Wellsprings;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.neoforge.civ.rival.WellspringWorld;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * The spice wellspring's look (docs/home-finds.md): the Gold wellspring under a new name, with a vent mound that throws
 * a plume at dawn, when its store gains its 12. The plume stands at one of three heights by how full the store is,
 * so its fullness reads from afar. Its rules don't change, and Stone and Green wellsprings don't change at all.
 */
public final class SpiceVents {
    private SpiceVents() {}

    /** How far away a player sees the plume. */
    static final int SEEN = 160;

    /** Each site's dawn plume: the tick it stops. */
    private static final ServerScoped<Map<UUID, Long>> plumes = ServerScoped.of(HashMap::new); // memory-only: ten seconds at dawn

    static void register() {
        WorldClock.every(40, SpiceVents::check);
        WorldClock.every(5, SpiceVents::puff);
    }

    /** Every two seconds: a spice wellspring whose land is loaded has its mound (old ones get it the first time they load). */
    static void check(MinecraftServer server) {
        if (!dev.primordia.neoforge.civ.rival.RivalCities.enabled()) return;
        for (Wellsprings.Site s : WellspringWorld.Data.get(server).all()) {
            if (s.kind() != Wellsprings.Kind.GOLD) continue;
            ServerLevel level = levelOf(server, s.dim());
            if (level == null || !loaded(level, s.x(), s.z())) continue;
            if (!level.getBlockState(top(level, s.x(), s.z())).is(Blocks.SHROOMLIGHT)) draw(level, s.x(), s.z());
        }
    }

    static ServerLevel levelOf(MinecraftServer server, String dim) {
        for (ServerLevel l : server.getAllLevels()) if (l.dimension().location().toString().equals(dim)) return l;
        return null;
    }

    static boolean loaded(ServerLevel level, int x, int z) {
        int r = HomeFinds.VENT_REACH;
        for (int dx = -r; dx <= r; dx += 2 * r)
            for (int dz = -r; dz <= r; dz += 2 * r)
                if (!level.hasChunkAt(new BlockPos(x + dx, 0, z + dz))) return false;
        return true;
    }

    /** The vent's mouth: the top of the mound at its middle. */
    static BlockPos top(ServerLevel level, int x, int z) {
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        BlockPos at = new BlockPos(x, y - 1, z);
        return level.getBlockState(at).is(Blocks.SHROOMLIGHT) ? at : at.above(HomeFinds.VENT_TOP - 1);
    }

    /** Raises the mound: terracotta rings over coarse ground, a glowing mouth at the top. Only open air and plants give way. */
    public static void draw(ServerLevel level, int x, int z) {
        int r = HomeFinds.VENT_REACH;
        int base = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) {
                int h = HomeFinds.vent(dx, dz);
                if (h == 0) continue;
                int gy = Math.min(base, level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x + dx, z + dz));
                double d = Math.sqrt(dx * dx + dz * dz);
                for (int i = 0; i < h + (base - gy); i++) {
                    BlockPos p = new BlockPos(x + dx, gy + i, z + dz);
                    if (!open(level.getBlockState(p))) continue;
                    boolean mouth = dx == 0 && dz == 0 && i == h + (base - gy) - 1;
                    BlockState s = mouth ? Blocks.SHROOMLIGHT.defaultBlockState()
                            : d < 1.5 ? Blocks.ORANGE_TERRACOTTA.defaultBlockState()
                            : d < 3.5 ? Blocks.YELLOW_TERRACOTTA.defaultBlockState()
                            : Blocks.COARSE_DIRT.defaultBlockState();
                    level.setBlock(p, s, 2);
                }
            }
    }

    static boolean open(BlockState s) {
        return s.isAir() || s.canBeReplaced() || s.is(BlockTags.FLOWERS) || s.is(BlockTags.SAPLINGS) || s.is(BlockTags.SNOW);
    }

    /** Dawn: every spice wellspring throws its plume. Called when the stores refill. */
    public static void dawn(MinecraftServer server) {
        long until = server.overworld().getGameTime() + HomeFinds.PLUME_TICKS;
        for (Wellsprings.Site s : WellspringWorld.Data.get(server).all()) {
            if (s.kind() != Wellsprings.Kind.GOLD) continue;
            plumes.get().put(s.id(), until);
            ServerLevel level = levelOf(server, s.dim());
            if (level != null && level.hasChunkAt(new BlockPos(s.x(), 0, s.z())))
                level.playSound(null, top(level, s.x(), s.z()), SoundEvents.FIRECHARGE_USE, SoundSource.AMBIENT, 2.0f, 0.5f);
        }
    }

    /** A quarter second: the dawn plumes rise, and an idle wisp shows the store between them. */
    static void puff(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        plumes.get().values().removeIf(until -> until < now);
        for (Wellsprings.Site s : WellspringWorld.Data.get(server).all()) {
            if (s.kind() != Wellsprings.Kind.GOLD) continue;
            ServerLevel level = levelOf(server, s.dim());
            if (level == null || !level.hasChunkAt(new BlockPos(s.x(), 0, s.z()))) continue;
            boolean dawn = plumes.get().containsKey(s.id());
            if (!dawn && now % 40 != 0) continue;
            int height = HomeFinds.PLUME[HomeFinds.plume(s.asStore())];
            BlockPos mouth = top(level, s.x(), s.z());
            for (ServerPlayer p : level.players()) {
                if (p.distanceToSqr(s.x(), mouth.getY(), s.z()) > (double) SEEN * SEEN) continue;
                if (dawn) {
                    for (int y = 0; y < height; y += 2)
                        level.sendParticles(p, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, s.x() + 0.5, mouth.getY() + 1 + y, s.z() + 0.5, 2, 0.3, 0.6, 0.3, 0.01);
                    level.sendParticles(p, ParticleTypes.FLAME, true, s.x() + 0.5, mouth.getY() + 1.2, s.z() + 0.5, 6, 0.2, 0.3, 0.2, 0.05);
                } else {
                    level.sendParticles(p, ParticleTypes.CAMPFIRE_COSY_SMOKE, true, s.x() + 0.5, mouth.getY() + 1.2, s.z() + 0.5, 1 + HomeFinds.plume(s.asStore()), 0.15, 0.2, 0.15, 0.01);
                }
            }
        }
    }

    public static boolean forTestsPluming(UUID site) {
        return plumes.get().containsKey(site);
    }
}
