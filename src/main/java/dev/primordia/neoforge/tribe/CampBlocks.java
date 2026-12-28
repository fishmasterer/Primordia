package dev.primordia.neoforge.tribe;

import dev.primordia.core.tribe.CampDress;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.Primordia;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.ItemAbility;
import net.neoforged.neoforge.event.BlockEntityTypeAddBlocksEvent;
import net.neoforged.neoforge.registries.DeferredBlock;
import net.neoforged.neoforge.registries.DeferredItem;
import net.neoforged.neoforge.registries.DeferredRegister;
import org.jetbrains.annotations.Nullable;

import java.util.EnumMap;
import java.util.Map;
import java.util.function.Supplier;

/**
 * The blocks a tribe's camp puts out by itself ({@link CampLand}): worn ground, the stone firepit, the carved heads of the
 * Totem pole, and the things that stand about. None is an item, none drops anything of worth and, the pole and the fire
 * apart, all can be walked through, so they change how a camp looks and not how it plays. Art: {@code tools/art/make_camp.py}.
 */
public final class CampBlocks {
    private CampBlocks() {}

    static final DeferredRegister.Blocks BLOCKS = DeferredRegister.createBlocks(Primordia.MODID);
    static final DeferredRegister.Items ITEMS = DeferredRegister.createItems(Primordia.MODID);

    private static BlockBehaviour.Properties thing(SoundType sound) {
        return BlockBehaviour.Properties.of().mapColor(MapColor.WOOD).strength(0.4f).sound(sound).noOcclusion().noCollission().noLootTable().pushReaction(PushReaction.DESTROY);
    }

    public static final DeferredBlock<Trodden> TRODDEN = BLOCKS.register("trodden_ground", () -> new Trodden(BlockBehaviour.Properties.of()
            .mapColor(s -> s.getValue(Trodden.SOIL).colour).strength(0.5f).sound(SoundType.GRAVEL).randomTicks()));
    public static final DeferredBlock<Firepit> FIREPIT = BLOCKS.register("firepit", () -> new Firepit(BlockBehaviour.Properties.ofFullCopy(Blocks.CAMPFIRE).lootFrom(() -> Blocks.CAMPFIRE)
            .lightLevel(s -> !s.getValue(CampfireBlock.LIT) ? 0 : s.getValue(Firepit.HIGH) ? 15 : 12)));
    public static final DeferredBlock<TotemHead> TOTEM_HEAD = BLOCKS.register("totem_head", () -> new TotemHead(BlockBehaviour.Properties.of()
            .mapColor(MapColor.WOOD).strength(4.0f, 1200.0f).sound(SoundType.WOOD).noOcclusion().noLootTable().lightLevel(s -> 3).pushReaction(PushReaction.BLOCK)));
    public static final DeferredBlock<Torch> TORCH = BLOCKS.register("camp_torch", () -> new Torch(thing(SoundType.WOOD)
            .lightLevel(s -> s.getValue(Torch.BRIGHT) ? 15 : 13)));

    /** What stands for each kind of thing. */
    static final Map<CampDress.Kind, DeferredBlock<? extends Thing>> THINGS = new EnumMap<>(CampDress.Kind.class);

    static {
        THINGS.put(CampDress.Kind.TORCH, TORCH);
        THINGS.put(CampDress.Kind.SEAT, BLOCKS.register("log_seat", () -> new Looks(thing(SoundType.WOOD), 8, 2)));
        THINGS.put(CampDress.Kind.HIDE_RACK, plain("hide_rack", SoundType.WOOL, 16));
        THINGS.put(CampDress.Kind.FOOD_RACK, plain("food_rack", SoundType.WOOD, 16));
        THINGS.put(CampDress.Kind.BASKET, BLOCKS.register("food_basket", () -> new Basket(thing(SoundType.GRASS), 9)));
        THINGS.put(CampDress.Kind.WOOD_PILE, BLOCKS.register("wood_pile", () -> new WoodPile(thing(SoundType.WOOD))));
        THINGS.put(CampDress.Kind.BONE_PILE, plain("bone_pile", SoundType.BONE_BLOCK, 9));
        THINGS.put(CampDress.Kind.FENCE, BLOCKS.register("stake_fence", () -> new Looks(thing(SoundType.WOOD), 16, 6)));
        THINGS.put(CampDress.Kind.GATE, BLOCKS.register("camp_gate", () -> new Gate(thing(SoundType.WOOD), 16)));
        THINGS.put(CampDress.Kind.DRUM, plain("camp_drum", SoundType.WOOD, 13));
        THINGS.put(CampDress.Kind.SPEARS, plain("spear_stand", SoundType.WOOD, 16));
        THINGS.put(CampDress.Kind.DUMMY, plain("training_dummy", SoundType.GRASS, 16));
        THINGS.put(CampDress.Kind.STUMP, plain("camp_stump", SoundType.WOOD, 7));
    }

    private static DeferredBlock<Thing> plain(String id, SoundType sound, int tall) { return BLOCKS.register(id, () -> new Thing(thing(sound), tall)); }

    /** What raiders carry at night. It is drawn, and lights the ground, but is never dropped or held by a player. */
    public static final DeferredItem<Item> RAID_TORCH = ITEMS.registerSimpleItem("raid_torch", new Item.Properties().stacksTo(1));

    public static void register(IEventBus modBus) {
        HutBlocks.init();
        BLOCKS.register(modBus);
        ITEMS.register(modBus);
        modBus.addListener((BlockEntityTypeAddBlocksEvent e) -> e.modify(BlockEntityType.CAMPFIRE, FIREPIT.get(), HutBlocks.BRAZIER.get()));
        CampLand.register();
    }

    /** Every thing, for its colours. */
    public static Block[] things() { return THINGS.values().stream().map(Supplier::get).toArray(Block[]::new); }

    /** Whether this is one of the things a camp puts out (not its ground, fire or pole). */
    public static boolean isThing(BlockState s) { return s.getBlock() instanceof Thing; }

    /** The state that shows this thing of a plan; {@code fill} is how full the food store is and {@code wood} how high the logs are piled, 0 to 3. */
    static BlockState state(CampDress.Thing t, Land land, int fill, int wood, boolean bright, boolean rain) {
        BlockState s = land.of(THINGS.get(t.kind()).get().defaultBlockState());
        if (s.hasProperty(Thing.FACING)) s = s.setValue(Thing.FACING, Direction.from2DDataValue(t.way() + 2 & 3));
        if (s.getBlock() instanceof Looks l) s = s.setValue(l.look, t.look() % l.count);
        if (s.getBlock() instanceof Basket) s = s.setValue(Basket.FILL, fill);
        if (s.getBlock() instanceof WoodPile) s = s.setValue(Basket.FILL, wood);
        if (s.getBlock() instanceof Gate) s = s.setValue(Gate.LEFT, t.look() == 0);
        if (s.getBlock() instanceof Torch) s = s.setValue(Torch.BRIGHT, bright).setValue(Torch.HOODED, rain);
        return s;
    }

    // ---- ground -------------------------------------------------------------------------------------------------------

    /** What the ground was before feet wore it. */
    public enum Soil implements StringRepresentable {
        GRASS("grass", Blocks.GRASS_BLOCK, MapColor.DIRT), PODZOL("podzol", Blocks.PODZOL, MapColor.PODZOL),
        SAND("sand", Blocks.SAND, MapColor.SAND), RED_SAND("red_sand", Blocks.RED_SAND, MapColor.COLOR_ORANGE), MUD("mud", Blocks.MUD, MapColor.TERRACOTTA_CYAN);

        private final String id;
        public final Block was;
        final MapColor colour;

        Soil(String id, Block was, MapColor colour) {
            this.id = id;
            this.was = was;
            this.colour = colour;
        }

        @Override
        public String getSerializedName() { return id; }

        @Nullable
        static Soil of(BlockState s) {
            for (Soil o : values()) if (s.is(o.was)) return o;
            return s.is(Blocks.DIRT) ? GRASS : null;
        }
    }

    /**
     * Ground worn by feet, 1 (scuffed) to 3 (bare). Where nobody walks any more it heals a step at a time and is in the
     * end the block it was, so a camp that moves on leaves nothing behind. It digs, hoes and flattens like dirt.
     */
    public static final class Trodden extends Block {
        public static final IntegerProperty WEAR = IntegerProperty.create("wear", 1, 3);
        public static final EnumProperty<Soil> SOIL = EnumProperty.create("soil", Soil.class);
        /** One random tick in this many heals a step: about a quarter of an hour each. */
        static final int HEALS = 12;

        Trodden(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(WEAR, 1).setValue(SOIL, Soil.GRASS));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(WEAR, SOIL); }

        @Override
        protected void randomTick(BlockState s, ServerLevel level, BlockPos pos, RandomSource random) {
            if (random.nextInt(HEALS) == 0 && !CampLand.keepsWorn(level, pos)) heal(s, level, pos);
        }

        /** One step back to what it was. */
        static void heal(BlockState s, ServerLevel level, BlockPos pos) {
            int w = s.getValue(WEAR);
            level.setBlock(pos, w > 1 ? s.setValue(WEAR, w - 1) : s.getValue(SOIL).was.defaultBlockState(), Block.UPDATE_CLIENTS);
        }

        @Override
        public ItemStack getCloneItemStack(BlockState s, HitResult hit, LevelReader level, BlockPos pos, net.minecraft.world.entity.player.Player player) {
            return new ItemStack(s.getValue(SOIL).was);
        }

        @Nullable
        @Override
        public BlockState getToolModifiedState(BlockState s, net.minecraft.world.item.context.UseOnContext ctx, ItemAbility act, boolean simulate) {
            boolean earth = s.getValue(SOIL) == Soil.GRASS || s.getValue(SOIL) == Soil.PODZOL;
            if (!earth || !ctx.getLevel().getBlockState(ctx.getClickedPos().above()).isAir()) return null;
            return act == ItemAbilities.HOE_TILL ? Blocks.FARMLAND.defaultBlockState() : act == ItemAbilities.SHOVEL_FLATTEN ? Blocks.DIRT_PATH.defaultBlockState() : null;
        }
    }

    // ---- the fire -----------------------------------------------------------------------------------------------------

    /** The camp's fire in its ring of stones: a campfire in every way, that burns low by day and high from dusk on. */
    public static final class Firepit extends CampfireBlock {
        public static final BooleanProperty HIGH = BooleanProperty.create("high");

        Firepit(Properties p) {
            super(false, 1, p); // its own sparks, below
            registerDefaultState(defaultBlockState().setValue(LIT, false).setValue(HIGH, false).setValue(Land.LAND, Land.PLAINS));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            super.createBlockStateDefinition(b);
            b.add(HIGH, Land.LAND);
        }

        @Override
        public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) { return new ItemStack(Items.CAMPFIRE); }

        @Override
        public void animateTick(BlockState s, Level level, BlockPos pos, RandomSource r) {
            super.animateTick(s, level, pos, r);
            if (!s.getValue(LIT)) return;
            double x = pos.getX() + 0.5, y = pos.getY(), z = pos.getZ() + 0.5;
            boolean high = s.getValue(HIGH), wet = level.isRainingAt(pos.above());
            for (int i = r.nextInt(high ? 4 : 2); i > 0; i--)
                level.addParticle(Motes.EMBER.type(), x + r.nextGaussian() * 0.3, y + 0.4 + r.nextDouble() * (high ? 1.2 : 0.4), z + r.nextGaussian() * 0.3,
                        r.nextGaussian() * 0.012, 0.03 + r.nextDouble() * (high ? 0.06 : 0.03), r.nextGaussian() * 0.012);
            if (wet) level.addParticle(ParticleTypes.CLOUD, x + r.nextGaussian() * 0.4, y + 0.6, z + r.nextGaussian() * 0.4, 0, 0.05, 0); // rain hisses into steam
            // Fireflies where the firelight ends, on dry warm nights.
            if (high && !wet && level.getBiome(pos).value().getBaseTemperature() > 0.3f) {
                double a = r.nextDouble() * Math.PI * 2, d = 8 + r.nextDouble() * 9;
                BlockPos at = BlockPos.containing(x + Math.cos(a) * d, y + 0.5 + r.nextDouble() * 2, z + Math.sin(a) * d);
                if (level.getDayTime() % 24_000 > 12_800 && level.getDayTime() % 24_000 < 23_000 && level.isEmptyBlock(at)) level.addParticle(Motes.FIREFLY.type(), at.getX() + r.nextDouble(), at.getY() + r.nextDouble(), at.getZ() + r.nextDouble(), 0, 0, 0);
            }
        }
    }

    // ---- the pole -----------------------------------------------------------------------------------------------------

    /**
     * One rival's carved head on the Totem pole, over the Totem or another head. {@code number} says whose, and so its
     * colour: the first rival won is 0. {@code carving} says which of the five heads: one for each kind of rival, by its
     * place in the five. Its eyes turn to embers while raiders are about.
     */
    public static final class TotemHead extends Block {
        public static final IntegerProperty NUMBER = IntegerProperty.create("number", 0, TotemBlock.MAX_TROPHIES - 1), CARVING = IntegerProperty.create("carving", 0, 4);
        public static final BooleanProperty TOP = BooleanProperty.create("top"), ALERT = TotemBlock.ALERT;
        private static final VoxelShape SHAPE = Shapes.block();

        TotemHead(Properties p) {
            super(p);
            registerDefaultState(stateDefinition.any().setValue(NUMBER, 0).setValue(CARVING, 0).setValue(TOP, true).setValue(ALERT, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(NUMBER, CARVING, TOP, ALERT); }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPE; }

        @Override
        protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) {
            BlockState under = level.getBlockState(pos.below());
            return under.getBlock() instanceof TotemHead || under.getBlock() instanceof TotemBlock;
        }

        @Override
        protected BlockState updateShape(BlockState s, Direction dir, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos at) {
            return dir == Direction.DOWN && !canSurvive(s, level, pos) ? Blocks.AIR.defaultBlockState() : super.updateShape(s, dir, neighbour, level, pos, at);
        }

        @Override
        public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) { return new ItemStack(Primordia.TOTEM.get()); }
    }

    // ---- things -------------------------------------------------------------------------------------------------------

    /** A thing of the camp: walked through, gone at a blow or with the ground under it, and nothing is left of it. */
    public static class Thing extends Block {
        public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
        private final VoxelShape shape;

        Thing(Properties p, int tall) {
            super(p);
            shape = Block.box(1, 0, 1, 15, tall, 15);
            registerDefaultState(stateDefinition.any());
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, Land.LAND); }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return shape; }

        @Override
        protected boolean canSurvive(BlockState s, LevelReader level, BlockPos pos) { return level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP); }

        @Override
        protected BlockState updateShape(BlockState s, Direction dir, BlockState neighbour, LevelAccessor level, BlockPos pos, BlockPos at) {
            return dir == Direction.DOWN && !canSurvive(s, level, pos) ? Blocks.AIR.defaultBlockState() : super.updateShape(s, dir, neighbour, level, pos, at);
        }
    }

    /** One that comes in several shapes. */
    public static final class Looks extends Thing {
        /** The state's properties are asked for before a block's own fields are set, so the count passes this way. */
        private static final ThreadLocal<Integer> MAKING = new ThreadLocal<>();
        private static final Map<Integer, IntegerProperty> LOOK = Map.of(2, IntegerProperty.create("look", 0, 1), 6, IntegerProperty.create("look", 0, 5));
        final IntegerProperty look;
        final int count;

        Looks(Properties p, int tall, int count) {
            super(making(p, count), tall);
            this.count = count;
            look = LOOK.get(count);
        }

        private static Properties making(Properties p, int count) {
            MAKING.set(count);
            return p;
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, Land.LAND, LOOK.get(MAKING.get())); }
    }

    /** Baskets that fill and empty with the tribe's food. */
    public static final class Basket extends Thing implements net.minecraft.world.level.block.SimpleWaterloggedBlock {
        public static final IntegerProperty FILL = IntegerProperty.create("fill", 0, 3);

        Basket(Properties p, int tall) {
            super(p, tall);
            registerDefaultState(defaultBlockState().setValue(WATERLOGGED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, Land.LAND, FILL, WATERLOGGED); }

        @Override
        protected net.minecraft.world.level.material.FluidState getFluidState(BlockState s) { return fluid(s, super.getFluidState(s)); }

        @Override
        protected BlockState updateShape(BlockState s, Direction d, BlockState by, net.minecraft.world.level.LevelAccessor level, BlockPos pos, BlockPos other) {
            flow(s, level, pos);
            return super.updateShape(s, d, by, level, pos, other);
        }
    }

    /** Split logs in a stack, as high as the tribe has logs in store. */
    public static final class WoodPile extends Thing {
        private static final VoxelShape[] SHAPES = {Block.box(0, 0, 0, 16, 6, 16), Block.box(0, 0, 0, 16, 10, 16), Block.box(0, 0, 0, 16, 12, 16), Block.box(0, 0, 0, 16, 15, 16)};

        WoodPile(Properties p) { super(p, 16); }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, Land.LAND, Basket.FILL); }

        @Override
        protected VoxelShape getShape(BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) { return SHAPES[s.getValue(Basket.FILL)]; }
    }

    static final BooleanProperty WATERLOGGED = net.minecraft.world.level.block.state.properties.BlockStateProperties.WATERLOGGED;

    /** The water a block that can hold some has in it. */
    static net.minecraft.world.level.material.FluidState fluid(BlockState s, net.minecraft.world.level.material.FluidState dry) {
        return s.getValue(WATERLOGGED) ? net.minecraft.world.level.material.Fluids.WATER.getSource(false) : dry;
    }

    /** Lets that water run on when something beside it changes. */
    static void flow(BlockState s, net.minecraft.world.level.LevelAccessor level, BlockPos pos) {
        if (s.getValue(WATERLOGGED)) level.scheduleTick(pos, net.minecraft.world.level.material.Fluids.WATER, net.minecraft.world.level.material.Fluids.WATER.getTickDelay(level));
    }

    /** Half of the gate; {@code left} as one comes in. */
    public static final class Gate extends Thing {
        public static final BooleanProperty LEFT = BooleanProperty.create("left");

        Gate(Properties p, int tall) { super(p, tall); }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(FACING, Land.LAND, LEFT); }
    }

    /** A torch on a post: bright while there is something to see by it, and under a hide when it rains. */
    public static final class Torch extends Thing {
        public static final BooleanProperty BRIGHT = BooleanProperty.create("bright"), HOODED = BooleanProperty.create("hooded");

        Torch(Properties p) {
            super(p, 16);
            registerDefaultState(stateDefinition.any().setValue(BRIGHT, false).setValue(HOODED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) { b.add(Land.LAND, BRIGHT, HOODED); }

        @Override
        public void animateTick(BlockState s, Level level, BlockPos pos, RandomSource r) {
            double x = pos.getX() + 0.5, y = pos.getY() + 1.5, z = pos.getZ() + 0.5;
            if (r.nextInt(s.getValue(BRIGHT) ? 1 : 3) == 0)
                level.addParticle(Motes.EMBER.type(), x + r.nextGaussian() * 0.1, y, z + r.nextGaussian() * 0.1, r.nextGaussian() * 0.006, 0.02 + r.nextDouble() * 0.03, r.nextGaussian() * 0.006);
            if (r.nextInt(4) == 0) level.addParticle(ParticleTypes.SMOKE, x, y + 0.3, z, 0, 0.01, 0);
        }
    }
}
