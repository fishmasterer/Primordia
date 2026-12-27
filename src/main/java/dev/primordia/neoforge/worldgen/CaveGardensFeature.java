package dev.primordia.neoforge.worldgen;

import com.mojang.serialization.Codec;
import dev.primordia.core.wild.CaveGardens;
import dev.primordia.core.wild.CaveGardens.Kind;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.home.SpiceRoots;
import dev.primordia.neoforge.wild.CaveMeals;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.WorldGenLevel;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.feature.Feature;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.NoneFeatureConfiguration;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.attachment.AttachmentType;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.registries.DeferredRegister;
import net.neoforged.neoforge.registries.NeoForgeRegistries;

import java.util.function.Supplier;

/**
 * The feature {@code primordia:cave_gardens}: the gardens in the caves of the home world ({@link CaveGardens}), laid as a
 * planet's are. They are laid in land that is new. With {@code caveGardensInOldLand} on, a chunk that was there before gets
 * its own when it next loads, once.
 */
public class CaveGardensFeature extends Feature<NoneFeatureConfiguration> {
    private static final DeferredRegister<AttachmentType<?>> ATTACHMENTS = DeferredRegister.create(NeoForgeRegistries.ATTACHMENT_TYPES, Primordia.MODID);
    public static final Codec<Boolean> CODEC = dev.primordia.neoforge.save.Versioned.codec(Codec.BOOL.fieldOf("laid").codec(), dev.primordia.neoforge.save.SaveFormats.CAVE_GARDENS);
    /** On a chunk that has had its gardens, or was made with them. */
    private static final Supplier<AttachmentType<Boolean>> LAID = ATTACHMENTS.register("cave_gardens", () -> AttachmentType.builder(() -> false).serialize(CaveGardensFeature.CODEC).build());

    public CaveGardensFeature(Codec<NoneFeatureConfiguration> codec) {
        super(codec);
    }

    public static void register(IEventBus modBus) {
        ATTACHMENTS.register(modBus);
        NeoForge.EVENT_BUS.addListener((ChunkEvent.Load e) -> {
            if (!(e.getLevel() instanceof ServerLevel level) || level.dimension() != Level.OVERWORLD || !(e.getChunk() instanceof LevelChunk c) || c.hasData(LAID)) return;
            if (e.isNewChunk()) c.setData(LAID, true);
            // Not while it loads: laying one asks the world for blocks.
            else if (PrimordiaConfig.get(PrimordiaConfig.CAVE_GARDENS_IN_OLD_LAND)) level.getServer().tell(new net.minecraft.server.TickTask(level.getServer().getTickCount(), () -> late(level, c.getPos())));
        });
    }

    /** Lays the gardens of a chunk made before there were any. */
    private static void late(ServerLevel level, ChunkPos at) {
        LevelChunk c = level.getChunkSource().getChunkNow(at.x, at.z);
        if (c == null || c.hasData(LAID)) return;
        c.setData(LAID, true);
        c.setUnsaved(true);
        if (dev.primordia.neoforge.claim.Claims.ownerAt(level.getServer(), level.dimension(), at.getMiddleBlockPosition(0)).isPresent()) return;
        lay(level, RandomSource.create(level.getSeed() ^ at.toLong() * 0x9E3779B97F4A7C15L), at.getWorldPosition());
    }

    @Override
    public boolean place(FeaturePlaceContext<NoneFeatureConfiguration> context) {
        return lay(context.level(), context.random(), context.origin());
    }

    /** The garden of one chunk, if it has one. */
    public static boolean lay(WorldGenLevel level, RandomSource r, BlockPos origin) {
        int x0 = origin.getX() & ~15, z0 = origin.getZ() & ~15;
        var look = new Home(level, r, origin, Kind.MAT);
        boolean here = r.nextInt(CaveGardens.CHUNKS) == 0;
        for (int i = 0; i < CaveGardens.TRIES; i++) {
            int x = r.nextInt(16), z = r.nextInt(16), top = look.top(x, z) - Home.UNDER;
            if (top <= look.low) continue;
            int y = look.floorUnder(x, z, look.low + r.nextInt(top - look.low + 1), 24);
            if (y == Home.NONE) continue;
            BlockPos at = new BlockPos(x0 + x, y + 1, z0 + z);
            var biome = level.getBiome(at);
            if (biome.is(Biomes.DEEP_DARK)) continue;
            boolean lush = biome.is(Biomes.LUSH_CAVES);
            if (!lush && !here) continue;
            var kind = CaveGardens.of(lush, level.getFluidState(at).is(FluidTags.WATER), level.getBiome(at.atY(look.top(x, z) + 1)).is(BiomeTags.IS_FOREST), look.top(x, z) - y);
            return new Home(level, r, origin, kind).garden(x, y, z);
        }
        return false;
    }

    /** One garden on the home world: a few patches close together, on the cave's own rock and round what people built. */
    private static final class Home extends CaveLifeFeature.Patches {
        /** Fewer blocks than this under the top of the land is no cave. */
        static final int UNDER = 10;
        private final Kind kind;

        Home(WorldGenLevel level, RandomSource r, BlockPos origin, Kind kind) {
            super(level, r, origin, kind.garden, kind.garden.floor(), false);
            this.kind = kind;
        }

        boolean garden(int x, int y, int z) {
            for (int dx = -5; dx <= 5; dx++) for (int dz = -5; dz <= 5; dz++) for (int dy = 0; dy <= 4; dy++) {
                if (x + dx < 0 || x + dx > 15 || z + dz < 0 || z + dz > 15) continue;
                BlockState s = at(x + dx, y + dy, z + dz);
                if (!SpiceRoots.gives(s) && !wild(s)) return false; // somebody lives here, or a mine runs through
            }
            patch(x, y, z, 4);
            for (int i = 1; i < CaveGardens.PATCHES; i++) {
                int px = Math.clamp(x + r.nextInt(11) - 5, 0, 15), pz = Math.clamp(z + r.nextInt(11) - 5, 0, 15), py = floorUnder(px, pz, y + 3, 7);
                if (py != NONE) patch(px, py, pz, 2 + r.nextInt(2));
            }
            return true;
        }

        /** What grows in caves by itself. */
        private static boolean wild(BlockState s) {
            return s.is(dev.primordia.neoforge.dwell.Burrowing.CAVE_GROWN);
        }

        /** A chunk that is done keeps no heights of its making. */
        @Override
        int top(int x, int z) {
            return level instanceof ServerLevel ? level.getHeight(Heightmap.Types.OCEAN_FLOOR, x0 + x, z0 + z) - 1 : super.top(x, z);
        }

        @Override
        boolean rock(int x, int y, int z) {
            if (y > top(x, z) - UNDER || y < low) return false;
            BlockState s = at(x, y, z);
            return s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.DIRT) || s.is(Blocks.GRAVEL) || s.is(Blocks.CLAY)
                    || s.is(Blocks.DRIPSTONE_BLOCK) || s.is(Blocks.CALCITE);
        }

        @Override
        void grow(int x, int y, int z) {
            if (kind.grubs > 0 && r.nextDouble() < kind.grubs / dev.primordia.core.galaxy.CaveLife.GROWN && at(x, y, z).isAir()) set(x, y, z, CaveMeals.GRUB_NEST.get().defaultBlockState());
            else if (kind != Kind.GROVE || r.nextInt(5) != 0 || !at(x, y, z).isAir()) super.grow(x, y, z);
            else set(x, y, z, Blocks.GLOW_LICHEN.defaultBlockState().setValue(net.minecraft.world.level.block.MultifaceBlock.getFaceProperty(net.minecraft.core.Direction.DOWN), true));
        }
    }
}
