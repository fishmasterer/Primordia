package dev.primordia.neoforge.client;

import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.Doorways;
import dev.primordia.neoforge.voyage.Interiors;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * The door in the wall of a ship's rooms as it is drawn. Shut, it is its blocks. Open, nothing of it is left but the lintel in its
 * highest blocks: the door is three blocks high and the doorway only {@link dev.primordia.core.voyage.ShipDoor#HIGH}, and what is
 * seen through it ends there. The lintel's foot in {@code ship_door_lintel.json} is that height, in the third block.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
public final class DoorLintel {
    private DoorLintel() {}

    private static final ModelResourceLocation LINTEL = ModelResourceLocation.standalone(ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "block/ship_door_lintel"));

    /** Of a block of an open door: whether it is one of the highest. A shut door's says nothing. */
    private static final ModelProperty<Boolean> TOP = new ModelProperty<>();

    @SubscribeEvent
    public static void models(ModelEvent.RegisterAdditional e) {
        e.register(LINTEL);
    }

    @SubscribeEvent
    public static void baked(ModelEvent.ModifyBakingResult e) {
        BakedModel lintel = e.getModels().get(LINTEL);
        if (lintel == null) return;
        for (var door : List.of(Interiors.DOOR.get(), Interiors.HATCH.get())) for (BlockState s : door.getStateDefinition().getPossibleStates())
            e.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(s), (k, m) -> new Door(m, lintel));
    }

    private static final class Door extends BakedModelWrapper<BakedModel> {
        private final BakedModel lintel;

        Door(BakedModel shut, BakedModel lintel) {
            super(shut);
            this.lintel = lintel;
        }

        @Override
        public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState s, ModelData data) {
            ModelData own = super.getModelData(level, pos, s, data);
            return Doorways.drawnOpen(s) ? own.derive().with(TOP, !level.getBlockState(pos.above()).is(s.getBlock())).build() : own;
        }

        @Override
        public List<BakedQuad> getQuads(@Nullable BlockState s, @Nullable Direction side, RandomSource random, ModelData data, @Nullable RenderType type) {
            Boolean top = data.get(TOP);
            if (top == null) return super.getQuads(s, side, random, data, type);
            return top ? lintel.getQuads(s, side, random, ModelData.EMPTY, type) : List.of();
        }
    }
}
