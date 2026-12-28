package dev.primordia.neoforge.civ.field;

import com.mojang.serialization.MapCodec;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldWork;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;

/**
 * Stakes and barricades (docs/battlefields.md, "Defences"): a row three blocks long, crafted, and laid before a battle ({@link LaidDefences})
 * or anywhere at home, where it is one thing made of three blocks. What they do in a battle is {@link dev.primordia.core.battle.Battle}'s to say. Art: {@code tools/art/make_field_works.py}.
 */
public final class FieldDefences {
    private FieldDefences() {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredBlock<Row> STAKES = BLOCKS.register("field_stakes", () -> new Row(wood().noCollission(), FieldWork.Kind.STAKES));
    public static final DeferredBlock<Row> BARRICADE = BLOCKS.register("field_barricade", () -> new Row(wood(), FieldWork.Kind.BARRICADE));
    public static final DeferredItem<BlockItem> STAKES_ITEM = ITEMS.register("field_stakes", () -> new BlockItem(STAKES.get(), new Item.Properties().stacksTo(16)));
    public static final DeferredItem<BlockItem> BARRICADE_ITEM = ITEMS.register("field_barricade", () -> new BlockItem(BARRICADE.get(), new Item.Properties().stacksTo(16)));

    private static BlockBehaviour.Properties wood() {
        return BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(1.5f, 3).sound(SoundType.WOOD).noOcclusion().pushReaction(PushReaction.DESTROY);
    }

    static void register(IEventBus bus) {
        BLOCKS.register(bus);
        ITEMS.register(bus);
        bus.addListener((BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() != CreativeModeTabs.FUNCTIONAL_BLOCKS) return;
            e.accept(STAKES_ITEM.get());
            e.accept(BARRICADE_ITEM.get());
        });
    }

    /** Which kind somebody holds. */
    public static Optional<FieldWork.Kind> held(ItemStack stack) {
        return stack.getItem() instanceof BlockItem i && i.getBlock() instanceof Row r ? Optional.of(r.kind) : Optional.empty();
    }

    static ItemStack stack(FieldWork.Kind kind, int n) {
        return new ItemStack(kind == FieldWork.Kind.STAKES ? STAKES_ITEM.get() : BARRICADE_ITEM.get(), n);
    }

    /** One of the three blocks of a work. */
    public static BlockState state(FieldWork w, int part) {
        return (w.kind() == FieldWork.Kind.STAKES ? STAKES : BARRICADE).get().defaultBlockState().setValue(Row.FACING, Direction.valueOf(w.faces().name())).setValue(Row.PART, part);
    }

    /** One of three blocks in a row. Part 0 is on the left of whoever looks the way it faces, and part 1, the middle, is the one that drops it. */
    public static final class Row extends HorizontalDirectionalBlock {
        public static final IntegerProperty PART = IntegerProperty.create("part", 0, FieldWork.LONG - 1);
        private static final VoxelShape SEEN = box(0, 0, 0, 16, 16, 16), STOPS = box(0, 0, 0, 16, 24, 16);
        /** What is left of the speed of whoever wades through stakes. */
        private static final Vec3 SLOWS = new Vec3(0.5, 1, 0.5);

        public final FieldWork.Kind kind;

        Row(Properties p, FieldWork.Kind kind) {
            super(p);
            this.kind = kind;
            registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH).setValue(PART, 1));
        }

        @Override
        protected MapCodec<? extends HorizontalDirectionalBlock> codec() {
            return simpleCodec(p -> new Row(p, kind));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING, PART);
        }

        /** Where another part of the same row is. */
        private static BlockPos part(BlockPos at, BlockState s, int part) {
            return at.relative(s.getValue(FACING).getClockWise(), part - s.getValue(PART));
        }

        @Nullable
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext c) {
            BlockState s = defaultBlockState().setValue(FACING, c.getHorizontalDirection());
            for (int i = 0; i < FieldWork.LONG; i++) {
                BlockPos at = part(c.getClickedPos(), s, i);
                if (!c.getLevel().getBlockState(at).canBeReplaced(c) || !c.getLevel().getWorldBorder().isWithinBounds(at) || !canSurvive(s, c.getLevel(), at)) return null;
            }
            return s;
        }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState s, @Nullable LivingEntity by, ItemStack stack) {
            if (level.isClientSide) return;
            for (int i = 0; i < FieldWork.LONG; i += 2) level.setBlock(part(pos, s, i), s.setValue(PART, i), Block.UPDATE_ALL);
        }

        @Override
        protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
            return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP);
        }

        @Override
        protected BlockState updateShape(BlockState s, Direction way, BlockState other, LevelAccessor level, BlockPos pos, BlockPos from) {
            Direction right = s.getValue(FACING).getClockWise();
            int part = s.getValue(PART), next = way == right ? part + 1 : way == right.getOpposite() ? part - 1 : -1;
            boolean whole = next < 0 || next >= FieldWork.LONG || other.is(this) && other.getValue(FACING) == s.getValue(FACING) && other.getValue(PART) == next;
            return whole && (way != Direction.DOWN || canSurvive(s, level, pos)) ? s : Blocks.AIR.defaultBlockState();
        }

        /** In creative the middle goes first and drops nothing. */
        @Override
        public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState s, Player p) {
            BlockPos middle = part(pos, s, 1);
            if (!level.isClientSide && p.isCreative() && s.getValue(PART) != 1 && level.getBlockState(middle).is(this)) level.setBlock(middle, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
            return super.playerWillDestroy(level, pos, s, p);
        }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) {
            return SEEN;
        }

        /** Too high to jump, and shots fly over it: that it takes half of them is {@link dev.primordia.core.battle.Blows#shot}'s to say. */
        @Override
        protected VoxelShape getCollisionShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext c) {
            return kind == FieldWork.Kind.STAKES || c instanceof EntityCollisionContext e && e.getEntity() instanceof Projectile ? Shapes.empty() : STOPS;
        }

        @Override
        protected void entityInside(BlockState s, Level level, BlockPos pos, Entity e) {
            if (kind != FieldWork.Kind.STAKES || !(e instanceof LivingEntity)) return;
            if (e instanceof CreatureEntity && FieldLevel.is(level.dimension())) return; // a troop knows its own side's gaps (FieldBattle)
            e.makeStuckInBlock(s, SLOWS);
        }

        @Override
        protected boolean isPathfindable(BlockState s, PathComputationType type) {
            return false;
        }

        @Override
        public void appendHoverText(ItemStack stack, Item.TooltipContext c, List<Component> lines, TooltipFlag flag) {
            lines.add(Component.translatable(getDescriptionId() + ".tip").withStyle(ChatFormatting.GRAY));
        }
    }
}
