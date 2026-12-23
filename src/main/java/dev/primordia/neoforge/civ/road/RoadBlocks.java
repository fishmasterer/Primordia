package dev.primordia.neoforge.civ.road;

import com.mojang.serialization.MapCodec;
import dev.primordia.neoforge.Primordia;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import java.util.List;

/**
 * The few things roads add (roads design, steps 1 to 3): a survey stake with a ribbon in the town's colour along a
 * route that isn't paved yet, a marker where the crew stopped at a crossing or a rise, and the Survey Flag that moves
 * a stretch of the line. The road itself is all ordinary blocks.
 */
public final class RoadBlocks {
    private RoadBlocks() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredBlock<StakeBlock> SURVEY_STAKE = BLOCKS.register("survey_stake",
            () -> new StakeBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(0.5f).sound(SoundType.WOOD)
                    .noOcclusion().noCollission()));
    public static final DeferredBlock<MarkerBlock> ROAD_MARKER = BLOCKS.register("road_marker",
            () -> new MarkerBlock(BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1f).sound(SoundType.WOOD)
                    .noOcclusion()));
    public static final DeferredItem<Item> SURVEY_FLAG = ITEMS.register("survey_flag",
            () -> new FlagItem(new Item.Properties().stacksTo(1)));
    public static final DeferredItem<Item> SHAPER_STAKE = ITEMS.register("shaper_stake",
            () -> new ShaperStakeItem(new Item.Properties().stacksTo(1)));

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == CreativeModeTabs.TOOLS_AND_UTILITIES) {
                e.accept(SURVEY_FLAG.get());
                e.accept(SHAPER_STAKE.get());
            }
        });
        Roads.register();
    }

    /** What a road marker marks. */
    public enum Marker implements StringRepresentable {
        BRIDGE_SITE("bridge_site"), CUTTING("cutting"), TUNNEL("tunnel");

        final String id;

        Marker(String id) {
            this.id = id;
        }

        @Override
        public String getSerializedName() {
            return id;
        }
    }

    public static final EnumProperty<DyeColor> COLOR = EnumProperty.create("color", DyeColor.class);
    public static final EnumProperty<Marker> KIND = EnumProperty.create("kind", Marker.class);

    static final VoxelShape STAKE_SHAPE = Block.box(6.5, 0, 6.5, 9.5, 14, 9.5);
    static final VoxelShape MARKER_SHAPE = Block.box(5, 0, 5, 11, 16, 11);

    /** A survey stake. Breaking one does nothing to the road: the line is kept in the world's records. */
    public static class StakeBlock extends Block {
        public static final MapCodec<StakeBlock> CODEC = simpleCodec(StakeBlock::new);

        public StakeBlock(Properties props) {
            super(props);
            registerDefaultState(stateDefinition.any().setValue(COLOR, DyeColor.WHITE));
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(COLOR);
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return STAKE_SHAPE;
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("block.primordia.survey_stake.tip").withStyle(ChatFormatting.GRAY));
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p) Roads.describeAt(p, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /** A bridge site, cutting or tunnel marker: use it to hear the choices, sneak-use to pay for the project. */
    public static class MarkerBlock extends Block {
        public static final MapCodec<MarkerBlock> CODEC = simpleCodec(MarkerBlock::new);

        public MarkerBlock(Properties props) {
            super(props);
            registerDefaultState(stateDefinition.any().setValue(KIND, Marker.BRIDGE_SITE));
        }

        @Override
        protected MapCodec<? extends Block> codec() {
            return CODEC;
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(KIND);
        }

        @Override
        protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return MARKER_SHAPE;
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("block.primordia.road_marker.tip").withStyle(ChatFormatting.GRAY));
        }

        @Override
        protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            if (player instanceof ServerPlayer p) Roads.markerUsed(p, pos, p.isShiftKeyDown());
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /** The Survey Flag: use it by a stake to start moving the line, walk the new way, use it by another stake to finish. */
    public static class FlagItem extends Item {
        public FlagItem(Properties props) {
            super(props);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("item.primordia.survey_flag.tip").withStyle(ChatFormatting.GRAY));
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (player instanceof ServerPlayer p) Roads.flagUsed(p);
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }
    }

    /**
     * The Shaper's Stake: used on two blocks it marks a site's corners, sneak-used it goes on to the next kind of work,
     * and used in the air it gives the order to the town's Shaper's Hall.
     */
    public static class ShaperStakeItem extends Item {
        public ShaperStakeItem(Properties props) {
            super(props);
        }

        @Override
        public void appendHoverText(ItemStack stack, TooltipContext ctx, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable("item.primordia.shaper_stake.tip").withStyle(ChatFormatting.GRAY));
        }

        @Override
        public InteractionResult useOn(net.minecraft.world.item.context.UseOnContext ctx) {
            if (ctx.getPlayer() instanceof ServerPlayer p) {
                if (p.isShiftKeyDown()) Shaping.nextChoice(p);
                else Shaping.corner(p, ctx.getClickedPos());
            }
            return InteractionResult.sidedSuccess(ctx.getLevel().isClientSide);
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            if (player instanceof ServerPlayer p) {
                if (p.isShiftKeyDown()) Shaping.nextChoice(p);
                else Shaping.order(p);
            }
            return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
        }
    }
}
