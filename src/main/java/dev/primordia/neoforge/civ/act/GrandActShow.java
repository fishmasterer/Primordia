package dev.primordia.neoforge.civ.act;

import dev.primordia.core.civ.act.GrandAct;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * What a grand act looks and sounds like where it falls: a moment when it strikes, and a sign over the place for as long
 * as it is at work. Looks only; what an act does is in {@link GrandActs}. Costs nothing where nobody is near to see it.
 */
final class GrandActShow {
    private GrandActShow() {}

    /** From how far off it is seen, in blocks. */
    private static final int SEEN = 160;
    /** How high over the ground the cloud of a Dark Sky hangs. */
    private static final int CLOUD = 24;
    /** The stones of a Stonefall, and the ticks between two. */
    private static final int STONES = 14, STONE_GAP = 5;

    /** The moment an act strikes a city. {@code half} is how far its land reaches from its middle. */
    static void strike(ServerLevel level, BlockPos city, int half, GrandAct act) {
        if (!seen(level, city)) return;
        switch (act) {
            case STONEFALL -> {
                sound(level, city, PrimordiaSounds.WAR_HORN.get(), 0.6f);
                for (int i = 0; i < STONES; i++) WorldClock.later(level.getServer(), 1 + (long) i * STONE_GAP, () -> stone(level, city, half));
            }
            case BROKEN_GATES -> {
                sound(level, city, PrimordiaSounds.SIEGE_GATE.get(), 0.6f);
                sound(level, city, PrimordiaSounds.WAR_HORN.get(), 0.8f);
                // One burst at each gate.
                for (int i = 0; i < 4; i++) {
                    int dx = i == 0 ? half : i == 1 ? -half : 0, dz = i == 2 ? half : i == 3 ? -half : 0;
                    puff(level, city, ParticleTypes.EXPLOSION, dx, 3, dz, 6, 2, 1.5, 0);
                    puff(level, city, ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, dx, 4, dz, 12, 2.5, 2, 0.02);
                }
            }
            case DARK_SKY -> sound(level, city, SoundEvents.LIGHTNING_BOLT_THUNDER, 0.5f);
            case DEAD_CALM -> sound(level, city, SoundEvents.BEACON_DEACTIVATE, 0.6f);
            case FAT_PURSE -> sound(level, city, SoundEvents.PLAYER_LEVELUP, 0.6f);
            case GOOD_WORD -> sound(level, city, PrimordiaSounds.TOWN_BELL.get(), 1.2f);
            case GOLDEN_WEEK -> {
                sound(level, city, PrimordiaSounds.CHEER.get(), 1);
                puff(level, city, ParticleTypes.TOTEM_OF_UNDYING, 0, 10, 0, 160, half * 0.35, 4, 0.3);
                puff(level, city, ParticleTypes.HAPPY_VILLAGER, 0, 4, 0, 120, half * 0.45, 3, 0);
            }
            default -> { }
        }
        work(level, city, half, act);
    }

    /** The sign over a city while an act is at work on it, once a second. */
    static void work(ServerLevel level, BlockPos city, int half, GrandAct act) {
        if (!seen(level, city)) return;
        switch (act) {
            case DARK_SKY -> {
                puff(level, city, ParticleTypes.LARGE_SMOKE, 0, CLOUD, 0, 70, half * 0.5, 1.5, 0.005);
                puff(level, city, ParticleTypes.SQUID_INK, 0, CLOUD + 2, 0, 30, half * 0.45, 1, 0.005);
            }
            case DEAD_CALM -> puff(level, city, ParticleTypes.WHITE_ASH, 0, 8, 0, 90, half * 0.5, 5, 0);
            case FAT_PURSE -> puff(level, city, ParticleTypes.WAX_ON, 0, 7, 0, 25, half * 0.4, 3, 0.5);
            case GOOD_WORD -> {
                puff(level, city, ParticleTypes.NOTE, 0, 7, 0, 10, half * 0.35, 2, 1);
                puff(level, city, ParticleTypes.HEART, 0, 6, 0, 5, half * 0.35, 2, 0);
            }
            default -> { }
        }
    }

    /** The shine on a vehicle nothing can harm. */
    static void hardHull(ServerLevel level, Entity vehicle) {
        double r = vehicle.getBbWidth() * 0.5;
        level.sendParticles(ParticleTypes.ELECTRIC_SPARK, vehicle.getX(), vehicle.getY() + vehicle.getBbHeight() * 0.5, vehicle.getZ(), 10, r, vehicle.getBbHeight() * 0.3, r, 0.05);
    }

    /** The clang as a town's hulls harden. */
    static void hulls(ServerLevel level, BlockPos hall) {
        level.playSound(null, hall, SoundEvents.ANVIL_LAND, SoundSource.BLOCKS, 1, 0.7f);
    }

    /** One stone out of the sky: a trail down, then dust and a blast where it lands. No block is touched. */
    private static void stone(ServerLevel level, BlockPos city, int half) {
        RandomSource r = level.random;
        int reach = Math.max(1, half * 3 / 4);
        BlockPos at = city.offset(r.nextInt(2 * reach + 1) - reach, 0, r.nextInt(2 * reach + 1) - reach);
        if (!level.isLoaded(at)) return;
        BlockPos land = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, at);
        ParticleOptions rock = new BlockParticleOption(ParticleTypes.BLOCK, Blocks.COBBLESTONE.defaultBlockState());
        for (int y = 2; y <= 26; y += 3) puff(level, land, ParticleTypes.LARGE_SMOKE, 0, y, 0, 3, 0.3, 0.8, 0);
        puff(level, land, rock, 0, 1, 0, 60, 1.2, 0.8, 0.3);
        puff(level, land, ParticleTypes.EXPLOSION, 0, 1, 0, 3, 1, 0.5, 0);
        puff(level, land, ParticleTypes.CAMPFIRE_COSY_SMOKE, 0, 1, 0, 6, 1, 0.5, 0.02);
        level.playSound(null, land, SoundEvents.GENERIC_EXPLODE.value(), SoundSource.BLOCKS, 4, 0.6f + r.nextFloat() * 0.3f);
    }

    private static boolean seen(ServerLevel level, BlockPos at) {
        return level.players().stream().anyMatch(p -> near(p, at));
    }

    private static boolean near(ServerPlayer p, BlockPos at) {
        return Math.hypot(p.getX() - at.getX(), p.getZ() - at.getZ()) <= SEEN;
    }

    /** Particles sent past the usual 32 blocks, to everyone near enough to see the place. */
    private static void puff(ServerLevel level, BlockPos at, ParticleOptions what, double dx, double dy, double dz, int count, double wide, double tall, double speed) {
        for (ServerPlayer p : level.players())
            if (near(p, at)) level.sendParticles(p, what, true, at.getX() + 0.5 + dx, at.getY() + dy, at.getZ() + 0.5 + dz, count, wide, tall, wide, speed);
    }

    private static void sound(ServerLevel level, BlockPos at, SoundEvent what, float pitch) {
        level.playSound(null, at.above(4), what, SoundSource.BLOCKS, 6, pitch);
    }
}
