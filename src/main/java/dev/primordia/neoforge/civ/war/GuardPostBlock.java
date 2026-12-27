package dev.primordia.neoforge.civ.war;

import com.mojang.serialization.MapCodec;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import javax.annotation.Nullable;

/**
 * A guard post (civilization-win-routes.md 5.1): a stand a town's guard holds. It says where the guard stands, and the
 * guard's own body how it fights. A siege engine can be set on it, for its guard to work; an empty hand takes it back.
 * Shields and bows hung on posts before 26 Dec 2026 do nothing, and go back to the town's people ({@link GuardPosts}).
 */
public class GuardPostBlock extends Block {
    public static final MapCodec<GuardPostBlock> CODEC = simpleCodec(GuardPostBlock::new);
    static final VoxelShape SHAPE = Block.box(5, 0, 5, 11, 16, 11);

    public enum Hung implements StringRepresentable {
        NONE, SHIELD, BOW, CROSSBOW, TRIBE_SHIELD, TRIBE_BOW, BALLISTA, WALL_CATAPULT, FIRE_POTS;

        /** The siege engine set on the post, if one is: its guard works it. */
        public java.util.Optional<dev.primordia.core.civ.war.EngineRules.Kind> engine() {
            return java.util.Optional.ofNullable(switch (this) {
                case BALLISTA -> dev.primordia.core.civ.war.EngineRules.Kind.BALLISTA;
                case WALL_CATAPULT -> dev.primordia.core.civ.war.EngineRules.Kind.WALL_CATAPULT;
                case FIRE_POTS -> dev.primordia.core.civ.war.EngineRules.Kind.FIRE_POTS;
                default -> null;
            });
        }

        @Override
        public String getSerializedName() {
            return name().toLowerCase();
        }

        public ItemStack item() {
            return switch (this) {
                case SHIELD -> new ItemStack(Items.SHIELD);
                case BOW -> new ItemStack(Items.BOW);
                case CROSSBOW -> new ItemStack(Items.CROSSBOW);
                case TRIBE_SHIELD -> new ItemStack(dev.primordia.neoforge.tribe.TribeHuts.tool("tribe_shield"));
                case TRIBE_BOW -> new ItemStack(dev.primordia.neoforge.tribe.TribeHuts.tool("tribe_bow"));
                case BALLISTA -> new ItemStack(TownEngines.BALLISTA.get());
                case WALL_CATAPULT -> new ItemStack(TownEngines.WALL_CATAPULT.get());
                case FIRE_POTS -> new ItemStack(TownEngines.FIRE_POTS.get());
                case NONE -> ItemStack.EMPTY;
            };
        }

        /** A weapon from when posts took them. */
        public boolean weapon() { return this != NONE && engine().isEmpty(); }

        static Hung of(ItemStack s) {
            if (s.is(TownEngines.BALLISTA.get())) return BALLISTA;
            if (s.is(TownEngines.WALL_CATAPULT.get())) return WALL_CATAPULT;
            if (s.is(TownEngines.FIRE_POTS.get())) return FIRE_POTS;
            return NONE;
        }
    }

    public static final EnumProperty<Hung> HUNG = EnumProperty.create("hung", Hung.class);

    @Override
    public void appendHoverText(ItemStack stack, net.minecraft.world.item.Item.TooltipContext ctx,
                                java.util.List<net.minecraft.network.chat.Component> lines, net.minecraft.world.item.TooltipFlag flag) {
        lines.add(net.minecraft.network.chat.Component.translatable("block.primordia.guard_post.tip")
                .withStyle(net.minecraft.ChatFormatting.GRAY));
    }

    public GuardPostBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(HUNG, Hung.NONE));
    }

    @Override
    protected MapCodec<? extends Block> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(HUNG);
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return SHAPE;
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
                                              InteractionHand hand, BlockHitResult hit) {
        Hung want = Hung.of(stack);
        Hung old = state.getValue(HUNG);
        if (want == Hung.NONE || old.engine().isPresent()) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!level.isClientSide) {
            if (!(player instanceof ServerPlayer p) || !GuardPosts.mayChange(p, pos)) return ItemInteractionResult.FAIL;
            level.setBlockAndUpdate(pos, state.setValue(HUNG, want));
            if (!player.getAbilities().instabuild) stack.shrink(1);
            if (old.weapon() && !player.getInventory().add(old.item())) player.drop(old.item(), false);
            GuardPosts.changed(p, pos, want);
        }
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        Hung hung = state.getValue(HUNG);
        if (hung == Hung.NONE) {
            if (player instanceof ServerPlayer p) GuardPosts.describe(p, pos);
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (!level.isClientSide) {
            if (!(player instanceof ServerPlayer p) || !GuardPosts.mayChange(p, pos)) return InteractionResult.FAIL;
            level.setBlockAndUpdate(pos, state.setValue(HUNG, Hung.NONE));
            if (!player.getInventory().add(hung.item())) player.drop(hung.item(), false);
            GuardPosts.changed(p, pos, Hung.NONE);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity by, ItemStack stack) {
        if (!level.isClientSide && by instanceof ServerPlayer p) GuardPosts.placed(p, pos);
    }

    @Override
    protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState now, boolean moved) {
        if (!now.is(this) && level.getServer() != null) {
            GuardPosts.removed(level.getServer(), level, pos);
            Hung hung = state.getValue(HUNG);
            if (hung != Hung.NONE) Block.popResource(level, pos, hung.item());
        }
        super.onRemove(state, level, pos, now, moved);
    }
}
