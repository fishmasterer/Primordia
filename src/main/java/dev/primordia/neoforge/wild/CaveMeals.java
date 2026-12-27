package dev.primordia.neoforge.wild;

import dev.primordia.core.companion.Abilities;
import dev.primordia.core.progress.Diet;
import dev.primordia.core.wild.CaveGardens;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.wild.spawn.SpawnProbe;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;

/**
 * What there is to eat in a cave garden, for a player with an empty hand and for the herds that live there: a plant-eater
 * bites off the mat and what grows on it, which leaves bare ground that is green again in two days, and a meat-eater opens
 * a grub nest, which fills again in one (numbers in {@link CaveGardens}).
 */
public final class CaveMeals {
    private CaveMeals() {}

    private static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    private static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    public static final DeferredBlock<GrubNest> GRUB_NEST = BLOCKS.register("grub_nest", () -> new GrubNest(
            BlockBehaviour.Properties.of().mapColor(MapColor.DIRT).strength(0.6f).sound(SoundType.ROOTED_DIRT).noOcclusion()));
    /** What a bite leaves of a garden's floor. It has no item: broken, it is dirt. */
    public static final DeferredBlock<GrazedGround> GRAZED = BLOCKS.register("grazed_ground", () -> new GrazedGround(
            BlockBehaviour.Properties.of().mapColor(MapColor.DIRT).strength(0.5f).sound(SoundType.GRAVEL)));
    public static final DeferredItem<Item> GRUBS = ITEMS.registerSimpleItem("grubs",
            new Item.Properties().food(new FoodProperties.Builder().nutrition(CaveGardens.GRUB_MEAL).saturationModifier(0.4f).build()));

    static { ITEMS.registerSimpleBlockItem(GRUB_NEST); }

    public static void register(IEventBus modBus) {
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent e) -> {
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.NATURAL_BLOCKS) e.accept(GRUB_NEST.get());
            if (e.getTabKey() == net.minecraft.world.item.CreativeModeTabs.FOOD_AND_DRINKS) e.accept(GRUBS.get());
        });
        NeoForge.EVENT_BUS.addListener(CaveMeals::click);
    }

    private static void click(PlayerInteractEvent.RightClickBlock e) {
        if (e.getHand() != InteractionHand.MAIN_HAND || !e.getItemStack().isEmpty() || !(e.getEntity() instanceof ServerPlayer p)) return;
        if (!eat(p, e.getPos())) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        p.swing(InteractionHand.MAIN_HAND, true);
    }

    /** {@code p} takes a bite of the garden at {@code pos}. False if there is nothing for it there, or it isn't hungry. */
    public static boolean eat(ServerPlayer p, BlockPos pos) {
        if (!Forms.isEvolved(p) || p.isSpectator() || !(p.level() instanceof ServerLevel level) || !level.mayInteract(p, pos)) return false;
        BlockState s = level.getBlockState(pos);
        Diet diet = Forms.diet(p);
        if (s.is(GRUB_NEST.get())) {
            if (!GrubNest.full(s) || !diet.eatsMeat() || !Forms.has(p, Abilities.BITE) && !Forms.has(p, Abilities.DIG)) {
                Notify.bar(p, Notify.Tone.NOTE, GrubNest.full(s) ? "wild.cave_meals.shut" : "wild.cave_meals.empty");
                return false;
            }
            if (!p.getFoodData().needsFood()) return false;
            GrubNest.open(level, pos);
            SeaMeals.swallow(level, p, pos, CaveGardens.GRUB_MEAL, new ItemStack(GRUBS.get()), SoundEvents.ROOTED_DIRT_BREAK);
            return true;
        }
        BlockPos floor = grows(s) ? pos.below() : pos;
        if (!diet.eatsPlants() || !garden(level, floor) || !p.getFoodData().needsFood()) return false;
        if (!dev.primordia.neoforge.claim.Claims.may(p, level.dimension(), floor, dev.primordia.core.claim.ClaimAction.BREAK)) return false; // someone else's garden
        ItemStack looks = new ItemStack(grows(s) ? s.getBlock() : level.getBlockState(floor).getBlock());
        strip(level, floor);
        SeaMeals.swallow(level, p, floor.above(), CaveGardens.GARDEN_MEAL, looks, SoundEvents.GENERIC_EAT);
        return true;
    }

    // ---- gardens ---------------------------------------------------------------------------------------------------

    /** What stands on a garden's floor and is eaten with it. */
    private static boolean grows(BlockState s) { return s.is(Blocks.BROWN_MUSHROOM) || s.is(Blocks.RED_MUSHROOM) || s.is(Blocks.MOSS_CARPET); }

    /** Whether {@code floor} is ground of a garden with something on it to eat, deep in a cave and open above. */
    public static boolean garden(ServerLevel level, BlockPos floor) {
        if (Was.of(level.getBlockState(floor)) == null) return false;
        BlockState over = level.getBlockState(floor.above());
        return (over.isAir() || grows(over) || over.is(Blocks.GLOW_LICHEN)) && SpawnProbe.inCave(level, floor.above());
    }

    /** Leaves the ground of a garden bare, and what stood on it gone, until it has grown back. */
    public static void strip(ServerLevel level, BlockPos floor) {
        Was was = Was.of(level.getBlockState(floor));
        if (was == null) return;
        if (grows(level.getBlockState(floor.above()))) level.destroyBlock(floor.above(), false);
        else level.levelEvent(2001, floor, Block.getId(level.getBlockState(floor)));
        level.setBlockAndUpdate(floor, GRAZED.get().defaultBlockState().setValue(GrazedGround.WAS, was));
    }

    /** A wild herd's mouthful at its feet. As with grass on the surface: only with {@code mobGriefing} on, and never on claimed land. */
    public static boolean graze(ServerLevel level, BlockPos feet) {
        BlockPos floor = grows(level.getBlockState(feet)) || level.getBlockState(feet).isAir() ? feet.below() : feet;
        if (!level.getGameRules().getBoolean(GameRules.RULE_MOBGRIEFING) || !garden(level, floor)) return false;
        if (dev.primordia.neoforge.claim.Claims.ownerAt(level.getServer(), level.dimension(), floor).isPresent()) return false;
        strip(level, floor);
        return true;
    }

    // ---- blocks ----------------------------------------------------------------------------------------------------

    /** What a garden's floor was before it was eaten. */
    public enum Was implements StringRepresentable {
        MOSS(Blocks.MOSS_BLOCK), MYCELIUM(Blocks.MYCELIUM), ROOTS(Blocks.ROOTED_DIRT);

        private final Block block;

        Was(Block block) { this.block = block; }

        @javax.annotation.Nullable
        static Was of(BlockState s) {
            for (Was w : values()) if (s.is(w.block)) return w;
            return null;
        }

        @Override
        public String getSerializedName() { return name().toLowerCase(java.util.Locale.ROOT); }
    }

    /** Ground grazed bare. It is what it was again after two days, with something growing on some of it. */
    public static final class GrazedGround extends Block {
        public static final EnumProperty<Was> WAS = EnumProperty.create("was", Was.class);

        GrazedGround(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(WAS, Was.MOSS));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(WAS); }

        @Override
        protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState was, boolean moved) {
            // Not all of it on the same tick.
            if (!was.is(this)) level.scheduleTick(pos, this, CaveGardens.GROWS_BACK - level.getRandom().nextInt(CaveGardens.GROWS_BACK / 8));
        }

        @Override
        protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource r) {
            level.setBlockAndUpdate(pos, s.getValue(WAS).block.defaultBlockState());
            if (!level.getBlockState(pos.above()).isAir() || r.nextDouble() >= dev.primordia.core.galaxy.CaveLife.GROWN) return;
            BlockState plant = (s.getValue(WAS) == Was.ROOTS ? Blocks.MOSS_CARPET : Blocks.BROWN_MUSHROOM).defaultBlockState();
            if (plant.canSurvive(level, pos.above())) level.setBlockAndUpdate(pos.above(), plant);
        }
    }

    /** A mound with grubs in it, full or opened. */
    public static final class GrubNest extends Block {
        public static final BooleanProperty FULL = BooleanProperty.create("full");
        private static final VoxelShape SHAPE = Block.box(2, 0, 2, 14, 6, 14);

        GrubNest(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(FULL, true));
        }

        public static boolean full(BlockState s) { return s.getValue(FULL); }

        /** Takes what is in it. It fills again after a day. */
        public static void open(ServerLevel level, BlockPos p) {
            level.setBlockAndUpdate(p, level.getBlockState(p).setValue(FULL, false));
            level.scheduleTick(p, GRUB_NEST.get(), CaveGardens.GRUBS_FILL);
        }

        @Override
        protected void tick(BlockState s, ServerLevel level, BlockPos pos, RandomSource r) {
            if (full(s)) return;
            if (level.getBrightness(net.minecraft.world.level.LightLayer.SKY, pos) == 0) level.setBlockAndUpdate(pos, s.setValue(FULL, true));
            else level.scheduleTick(pos, this, CaveGardens.GRUBS_FILL); // grubs keep to the dark
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FULL); }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }

        /** One set down is empty, so that carrying a nest about feeds nobody. */
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext ctx) { return defaultBlockState().setValue(FULL, false); }

        @Override
        protected void onPlace(BlockState s, Level level, BlockPos pos, BlockState was, boolean moved) {
            if (!full(s) && !was.is(this)) level.scheduleTick(pos, this, CaveGardens.GRUBS_FILL);
        }

        @Override
        protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) { return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP); }

        @Override
        protected BlockState updateShape(BlockState s, Direction d, BlockState by, LevelAccessor level, BlockPos pos, BlockPos other) {
            return d == Direction.DOWN && !s.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : super.updateShape(s, d, by, level, pos, other);
        }
    }
}
