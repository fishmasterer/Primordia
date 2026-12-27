package dev.primordia.neoforge.client.ground;

import dev.primordia.core.air.HomeAir;
import dev.primordia.neoforge.Motes;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

/** What floats and hums round the camera: a few places near it are looked at each tick, and what is there says what may appear. */
final class SmallLife {
    private SmallLife() {}

    /** Places looked at in a tick, and how far off they are, sideways and up. */
    private static final int LOOKS = 5, WIDE = 14, TALL = 6;

    static void tick(ClientLevel level, Vec3 eye) {
        RandomSource r = level.random;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        boolean home = Air.home(level), rain = level.isRaining();
        long time = level.getDayTime();
        double dark = Math.max(HomeAir.dusk(time), HomeAir.night(time) ? 1 : 0);
        for (int i = 0; i < LOOKS; i++) {
            double x = eye.x + (r.nextDouble() * 2 - 1) * WIDE, y = eye.y + (r.nextDouble() * 2 - 1) * TALL, z = eye.z + (r.nextDouble() * 2 - 1) * WIDE;
            at.set(net.minecraft.util.Mth.floor(x), net.minecraft.util.Mth.floor(y), net.minecraft.util.Mth.floor(z));
            BlockState s = level.getBlockState(at);
            if (s.getFluidState().is(FluidTags.WATER)) {
                if (r.nextInt(4) == 0) MoteParticle.ambient(Motes.PLANKTON, x, y, z, 0, 0, 0, -1);
                else if (r.nextInt(14) == 0) MoteParticle.ambient(Motes.BUBBLE, x, y, z, 0, 0.02, 0, -1);
                continue;
            }
            if (!home) continue;
            if (level.getBrightness(LightLayer.SKY, at) == 0) {
                // Deep down only: a house with a roof has no light from the sky either.
                if (!s.isAir() || r.nextInt(8) > 0 || level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ()) - at.getY() < 12) continue;
                boolean lush = level.getBiome(at).is(net.minecraft.world.level.biome.Biomes.LUSH_CAVES);
                MoteParticle.ambient(lush ? Motes.SPORE : Motes.GLOWDUST, x, y, z, 0, 0, 0, -1);
                continue;
            }
            HomeAir.Land land = Air.land(level.getBiome(at));
            if (land == HomeAir.Land.DESERT || land == HomeAir.Land.BADLANDS || land == HomeAir.Land.SNOW || eye.y > 140) {
                if (s.isAir() && r.nextInt(9) == 0) MoteParticle.ambient(Motes.STREAK, x, y, z, 0.22, 0, 0.05, land == HomeAir.Land.SNOW || eye.y > 140 ? -1 : 0xE8CFA0);
                continue;
            }
            if (rain) continue;
            // A client keeps no height without the leaves: under trees the ground is looked for from there down.
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, at.getX(), at.getZ());
            for (int k = 0; k < 14 && !level.getBlockState(at.setY(top - 1)).is(BlockTags.DIRT); k++) top--;
            if (Math.abs(top - eye.y) > 12) continue;
            BlockState low = level.getBlockState(at.setY(top)), ground = level.getBlockState(at.setY(top - 1));
            double over = top + 0.5 + r.nextDouble() * 1.6;
            if (dark < 0.3) {
                if (low.is(BlockTags.FLOWERS) && r.nextInt(2) == 0) MoteParticle.ambient(Motes.INSECT, x, top + 0.7 + r.nextDouble() * 0.4, z, 0, 0, 0, -1);
                else if (ground.is(Blocks.GRASS_BLOCK) && r.nextInt(22) == 0)
                    MoteParticle.ambient(r.nextBoolean() || land == HomeAir.Land.JUNGLE || land == HomeAir.Land.SWAMP ? Motes.INSECT : Motes.SEED, x, over, z, 0.02, 0.01, 0, -1);
            } else if (land != HomeAir.Land.OCEAN && land != HomeAir.Land.MOUNTAIN && ground.is(BlockTags.DIRT) && r.nextInt(5) == 0) MoteParticle.ambient(Motes.FIREFLY, x, over, z, 0, 0, 0, -1);
        }
    }
}
