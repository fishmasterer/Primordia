package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.BiomeColors;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.FoliageColor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Map;

/**
 * The plants the game gives no biome's colour, in a generated planet's own ({@link dev.primordia.core.galaxy.PlanetPlants}):
 * spruce and birch leaves, which are always one green, and azalea leaves and moss, whose green is in the picture. There
 * those last are drawn with the game's grey leaves and grey grass and coloured like the rest. Everywhere else, and in
 * the hand, all of them are the game's own.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class PlanetLeaves {
    private PlanetLeaves() {}

    private static final Map<Block, ModelResourceLocation> DRAWN = Map.of(
            Blocks.AZALEA_LEAVES, model("planet_leaves"), Blocks.FLOWERING_AZALEA_LEAVES, model("planet_leaves_flowering"),
            Blocks.MOSS_BLOCK, model("planet_moss"), Blocks.MOSS_CARPET, model("planet_moss_carpet"));

    /** The planet this client was last told the plants' colours of, and whether it is in that world. Read by the threads that draw chunks. */
    @Nullable private static volatile ResourceLocation planet;
    private record Seen(@Nullable ClientLevel level, @Nullable ResourceLocation planet, boolean here) {}
    private static volatile Seen seen = new Seen(null, null, false);

    private static ModelResourceLocation model(String name) {
        return ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "block/" + name));
    }

    static void painted(@Nullable ResourceLocation dimension) {
        planet = dimension;
    }

    /** Whether this client is on a planet whose plants have colours of their own. */
    static boolean here() {
        ClientLevel level = Minecraft.getInstance().level;
        ResourceLocation on = planet;
        Seen s = seen;
        if (s.level != level || s.planet != on) seen = s = new Seen(level, on, level != null && level.dimension().location().equals(on));
        return s.here;
    }

    @SubscribeEvent
    public static void models(ModelEvent.RegisterAdditional e) {
        DRAWN.values().forEach(e::register);
    }

    @SubscribeEvent
    public static void baked(ModelEvent.ModifyBakingResult e) {
        DRAWN.forEach((block, model) -> {
            BakedModel ours = e.getModels().get(model);
            if (ours == null) return;
            for (BlockState state : block.getStateDefinition().getPossibleStates())
                e.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state), (at, own) -> new Painted(own, ours));
        });
    }

    @SubscribeEvent
    public static void colours(RegisterColorHandlersEvent.Block e) {
        e.register((state, level, pos, tint) -> level != null && pos != null && here() ? BiomeColors.getAverageFoliageColor(level, pos) : FoliageColor.getEvergreenColor(), Blocks.SPRUCE_LEAVES);
        e.register((state, level, pos, tint) -> level != null && pos != null && here() ? BiomeColors.getAverageFoliageColor(level, pos) : FoliageColor.getBirchColor(), Blocks.BIRCH_LEAVES);
        e.register((state, level, pos, tint) -> level != null && pos != null && tint == 0 && here() ? BiomeColors.getAverageFoliageColor(level, pos) : -1, Blocks.AZALEA_LEAVES, Blocks.FLOWERING_AZALEA_LEAVES);
        // A shade deeper than the grass, so that a patch of it still shows.
        e.register((state, level, pos, tint) -> level != null && pos != null && tint == 0 && here() ? shade(BiomeColors.getAverageGrassColor(level, pos)) : -1, Blocks.MOSS_BLOCK, Blocks.MOSS_CARPET);
    }

    private static int shade(int rgb) {
        return (rgb >> 16 & 255) * 4 / 5 << 16 | (rgb >> 8 & 255) * 4 / 5 << 8 | (rgb & 255) * 4 / 5;
    }

    /** A block's own model, and ours on a planet with colours. */
    private static final class Painted extends BakedModelWrapper<BakedModel> {
        private final BakedModel ours;

        Painted(BakedModel own, BakedModel ours) {
            super(own);
            this.ours = ours;
        }

        private BakedModel now() {
            return here() ? ours : originalModel;
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
            return now().getQuads(state, side, random);
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
            return now().getQuads(state, side, random, data, type);
        }

        @Override
        public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
            return now().getRenderTypes(state, random, data);
        }

        @Override
        public TextureAtlasSprite getParticleIcon() {
            return now().getParticleIcon();
        }

        @Override
        public TextureAtlasSprite getParticleIcon(ModelData data) {
            return now().getParticleIcon(data);
        }
    }
}
