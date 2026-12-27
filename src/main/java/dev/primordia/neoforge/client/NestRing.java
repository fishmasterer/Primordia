package dev.primordia.neoforge.client;

import dev.primordia.core.nest.NestLevels;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.NestBlock;
import dev.primordia.neoforge.entity.NestBlockEntity;
import dev.primordia.neoforge.progress.BoneWhistleItem;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.Heightmap;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import org.joml.Vector3f;

/**
 * The edge of a Nest's ground: gold motes along it while you hold the Bone Whistle or have a Nest screen open. The
 * client knows the ground's size from the block's level, so nothing is sent for it.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class NestRing {
    private NestRing() {}

    private static final int EVERY = 4, ROUND = 10, NEAR = 6;
    /** Half the length in blocks of the stretch nearest the player, where the motes are thickest. */
    private static final double NEAR_HALF = 14;
    private static final DustParticleOptions MOTE = new DustParticleOptions(new Vector3f(0.98f, 0.80f, 0.36f), 1.1f);

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null || mc.isPaused() || mc.level.getGameTime() % EVERY != 0) return;
        boolean whistle = mc.player.isHolding(s -> s.getItem() instanceof BoneWhistleItem);
        boolean screen = mc.screen instanceof NestScreen || mc.screen instanceof NestWorkScreen || mc.screen instanceof NestStoresScreen
                || mc.screen instanceof NestsScreen || mc.screen instanceof CreaturesScreen;
        if (!whistle && !screen) return;
        int reach = SectionPos.blockToSectionCoord(NestLevels.radius(NestLevels.MAX)) + 1;
        int px = mc.player.chunkPosition().x, pz = mc.player.chunkPosition().z;
        for (int cx = px - reach; cx <= px + reach; cx++)
            for (int cz = pz - reach; cz <= pz + reach; cz++) {
                if (!mc.level.hasChunk(cx, cz)) continue;
                for (var be : mc.level.getChunk(cx, cz).getBlockEntities().values())
                    if (be instanceof NestBlockEntity && be.getBlockState().hasProperty(NestBlock.LEVEL) && !be.getBlockState().getValue(NestBlock.CAMP))
                        ring(mc.level, be.getBlockPos(), be.getBlockState().getValue(NestBlock.LOOK), NestLevels.radius(be.getBlockState().getValue(NestBlock.LEVEL)), mc.player.getX(), mc.player.getZ());
            }
    }

    /** How far up and down from a Den the floor at its edge is looked for. */
    private static final int DEN_FLOORS = 12;

    /** The height of the ground at the edge: the land's, the seabed's, or for a Den the cave floor nearest to its own height. NaN for none. */
    private static double ground(Level level, BlockPos nest, NestBlock.Look look, BlockPos at) {
        if (look != NestBlock.Look.DEN)
            return level.getHeight(look == NestBlock.Look.REEF ? Heightmap.Types.OCEAN_FLOOR : Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, at.getX(), at.getZ());
        for (int i = 0; i <= 2 * DEN_FLOORS; i++) {
            BlockPos p = at.atY(nest.getY() + ((i & 1) == 0 ? i / 2 : -(i + 1) / 2));
            if (level.getBlockState(p).getCollisionShape(level, p).isEmpty() && !level.getBlockState(p.below()).getCollisionShape(level, p.below()).isEmpty()) return p.getY();
        }
        return Double.NaN;
    }

    private static void ring(Level level, BlockPos nest, NestBlock.Look look, int radius, double x, double z) {
        RandomSource rng = level.getRandom();
        double towards = Math.atan2(z - nest.getZ() - 0.5, x - nest.getX() - 0.5);
        for (int i = 0; i < ROUND + NEAR; i++) {
            double angle = i < ROUND ? rng.nextDouble() * Math.PI * 2 : towards + (rng.nextDouble() * 2 - 1) * NEAR_HALF / radius;
            double mx = nest.getX() + 0.5 + Math.cos(angle) * radius, mz = nest.getZ() + 0.5 + Math.sin(angle) * radius;
            BlockPos ground = BlockPos.containing(mx, 0, mz);
            if (!level.hasChunkAt(ground)) continue;
            double y = ground(level, nest, look, ground) + 0.15 + rng.nextDouble() * 1.1;
            if (Double.isNaN(y)) continue; // solid rock there
            level.addParticle(MOTE, true, mx, y, mz, 0, 0.02, 0);
        }
    }
}
