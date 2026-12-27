package dev.primordia.neoforge.home;

import dev.primordia.core.home.HomeFindShapes.Look;
import dev.primordia.core.home.HomeFinds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

import java.util.Locale;

/**
 * {@code primordia:home_find}: a working block of a find on the home world (a rib or skull to dig, the cold nest, the
 * ship's hatch, console and plates, a heap bone, a camp's cache). Never broken in survival, and taking from one
 * changes no block: what a player has taken is shown to them alone as spent, the way small finds are.
 */
public class HomeFindBlock extends Block {
    /** Its look, as the block state names it. */
    public enum Kind implements StringRepresentable {
        RIB, SKULL, NEST, HATCH, CONSOLE, PLATE, BONE, CACHE, SHELL, CRUST, CRYSTAL, PAINTING;

        public final Look look = Look.valueOf(name());

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Kind of(Look look) {
            return valueOf(look.name());
        }

        /** Dug by striking it, as a block is mined, rather than used. */
        public boolean dug() {
            return this == RIB || this == SKULL;
        }
    }

    public static final EnumProperty<Kind> KIND = EnumProperty.create("kind", Kind.class);
    /** Whether there is something in it still, for whoever is looking. In the world it is always open. */
    public static final BooleanProperty OPEN = BooleanProperty.create("open");

    private static final VoxelShape PLATE_SHAPE = box(1, 0, 1, 15, 3, 15), NEST_SHAPE = box(0, 0, 0, 16, 6, 16), BONE_SHAPE = box(2, 0, 2, 14, 10, 14);

    public HomeFindBlock(Properties props) {
        super(props);
        registerDefaultState(stateDefinition.any().setValue(KIND, Kind.RIB).setValue(OPEN, true));
    }

    public static BlockState of(Look look) {
        return HomeFindsSetup.HOME_FIND.get().defaultBlockState().setValue(KIND, Kind.of(look));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
        b.add(KIND, OPEN);
    }

    @Override
    protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return switch (s.getValue(KIND)) {
            case PLATE -> PLATE_SHAPE;
            case NEST -> NEST_SHAPE;
            case BONE -> BONE_SHAPE;
            default -> super.getShape(s, level, pos, ctx);
        };
    }

    /** Ribs and the skull are dug like a block is mined, in about three seconds by hand; nothing else gives way. */
    @Override
    protected float getDestroyProgress(BlockState s, Player player, BlockGetter level, BlockPos pos) {
        if (player.isCreative()) return super.getDestroyProgress(s, player, level, pos);
        return s.getValue(KIND).dug() ? 1f / (HomeFinds.DIG_SECONDS * 20) : 0; // the same in the water, where a block is five times as slow
    }

    @Override
    protected InteractionResult useWithoutItem(BlockState s, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (player instanceof ServerPlayer p && !p.isSpectator()) HomeFindWork.use(p, pos, s.getValue(KIND));
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    protected ItemInteractionResult useItemOn(ItemStack stack, BlockState s, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player instanceof ServerPlayer p && !p.isSpectator()) HomeFindWork.use(p, pos, s.getValue(KIND));
        return ItemInteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override
    public void animateTick(BlockState s, Level level, BlockPos pos, RandomSource r) {
        if (!s.getValue(OPEN) || r.nextInt(6) != 0) return;
        double x = pos.getX() + 0.2 + r.nextDouble() * 0.6, y = pos.getY() + 1.05, z = pos.getZ() + 0.2 + r.nextDouble() * 0.6;
        switch (s.getValue(KIND)) {
            case RIB, SKULL -> level.addParticle(ParticleTypes.WHITE_ASH, x, y, z, 0, 0.01, 0);
            case HATCH, CONSOLE -> level.addParticle(ParticleTypes.ELECTRIC_SPARK, x, y - 0.2, z, 0, 0.02, 0);
            case CRUST -> level.addParticle(ParticleTypes.BUBBLE_COLUMN_UP, x, y, z, 0, 0.08, 0);
            case SHELL -> level.addParticle(ParticleTypes.BUBBLE, x, y, z, 0, 0.03, 0);
            case CRYSTAL -> level.addParticle(ParticleTypes.END_ROD, x, y, z, 0, 0.01, 0);
            case CACHE -> level.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0.01, 0);
            default -> {}
        }
    }
}
