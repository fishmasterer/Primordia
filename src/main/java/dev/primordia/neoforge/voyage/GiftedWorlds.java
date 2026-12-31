package dev.primordia.neoforge.voyage;

import dev.primordia.api.event.DeedEvent;
import dev.primordia.core.galaxy.WorldGifts;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.worldgen.RuntimePlanets;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.MinecartTNT;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.KelpBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.TallGrassBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.event.entity.living.BabyEntitySpawnEvent;
import net.neoforged.neoforge.event.entity.player.BonemealEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.BlockGrowFeatureEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.level.PistonEvent;
import net.neoforged.neoforge.event.level.block.CropGrowEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * What each kind of world is good for, and its hardship until it is Settled ({@link WorldGifts}, docs/world-gifts.md).
 * Where the game has an event for the job it is used here; the rest are small mixins that ask this class. Nothing is
 * saved: the kind comes from the planet, and the level and colonies from their own records.
 */
public final class GiftedWorlds {
    private GiftedWorlds() {}

    /** How often, in game ticks, a level's colonies and planet level are looked up again, and how often laid blocks are seen to. */
    private static final int CHECK = 100, STEP = 10;
    /** The most laid blocks waited for in a level. */
    private static final int MOST = 4096;
    private static final String TOLD = "PrimordiaWorldGifts";

    /** A level with a gift, and what waits there for frost or sun. */
    private static final class State {
        Optional<WorldGifts> world = Optional.empty();
        boolean hard;
        List<int[]> colonies = List.of();
        /** Game tests give a piece of the test world a kind; its hardship ends where the colony's reach does. */
        boolean held;
        long checked = -1;
        final Map<BlockPos, Long> laid = new LinkedHashMap<>();
    }

    private static final ServerScoped<Map<ResourceKey<Level>, State>> states = ServerScoped.of(HashMap::new); // memory-only: looked up again

    private static State at(ServerLevel level) {
        State s = states.get().computeIfAbsent(level.dimension(), k -> new State());
        long t = level.getGameTime();
        if (s.held || s.checked >= 0 && t >= s.checked && t - s.checked < CHECK) return s;
        s.checked = t;
        s.world = Minerals.of(level).map(WorldGifts::of);
        if (s.world.isEmpty()) return s;
        Optional<String> planet = Planets.entryAt(level).map(Map.Entry::getKey);
        s.hard = Climates.stageAt(level).compareTo(TerraRules.Stage.SETTLED) < 0;
        s.colonies = planet.map(id -> Climates.colonies(level.getServer(), id).stream().map(o -> new int[]{o.x(), o.z()}).toList()).orElse(List.of());
        return s;
    }

    /** The kind of world a planet is, whether it is open or not. */
    static Optional<WorldGifts> of(MinecraftServer server, String planet) {
        return RuntimePlanets.recipe(server, planet).map(WorldGifts::of)
                .orElseGet(() -> Planets.get(planet).flatMap(p -> WorldGifts.ofStory(p.dimension())));
    }

    /** Whether this kind of world's gift works at a place. */
    public static boolean gift(LevelReader reader, BlockPos pos, WorldGifts world) {
        if (!(reader instanceof ServerLevel level)) return false;
        State s = at(level);
        return s.world.orElse(null) == world && near(s, pos);
    }

    private static boolean near(State s, BlockPos pos) {
        for (int[] c : s.colonies) if (WorldGifts.near(c[0], c[1], pos.getX(), pos.getZ())) return true;
        return false;
    }

    /** Whether this kind of world's hardship holds at a place. */
    public static boolean hard(LevelReader reader, BlockPos pos, WorldGifts world) {
        if (!(reader instanceof ServerLevel level)) return false;
        State s = at(level);
        return s.world.orElse(null) == world && s.hard && (!s.held || near(s, pos));
    }

    // ---- what the mixins ask --------------------------------------------------------------------------------------

    /** Whether water poured at a place dries up. A volcano world's does until it is Settled, even where the game itself would always dry it. */
    public static boolean dries(Level level, BlockPos pos, boolean anyway, Player by) {
        if (!(level instanceof ServerLevel server) || at(server).world.orElse(null) != WorldGifts.VOLCANO) return anyway;
        if (!hard(server, pos, WorldGifts.VOLCANO)) return false;
        server.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5F, 2.6F);
        server.sendParticles(ParticleTypes.LARGE_SMOKE, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 8, 0.3, 0.3, 0.3, 0);
        stopped(by, WorldGifts.VOLCANO);
        return true;
    }

    /** Whether a furnace here is heated by the ground of a volcano world: it stands on magma, or lava touches it. */
    public static boolean heated(Level level, BlockPos pos) {
        if (!gift(level, pos, WorldGifts.VOLCANO)) return false;
        if (level.getBlockState(pos.below()).is(Blocks.MAGMA_BLOCK)) return true;
        for (Direction d : Direction.values()) if (level.getFluidState(pos.relative(d)).is(FluidTags.LAVA)) return true;
        return false;
    }

    /** Whether a block that grows by chance grows fast here. */
    public static boolean fast(ServerLevel level, BlockPos pos, Block block) {
        WorldGifts world = block instanceof KelpBlock || block instanceof SugarCaneBlock ? WorldGifts.ISLANDS
                : block == Blocks.BUDDING_AMETHYST || block == Blocks.POINTED_DRIPSTONE ? WorldGifts.MOON : null;
        return world != null && gift(level, pos, world);
    }

    /** Whether farmland that has water within the game's reach is dry all the same. */
    public static boolean dry(LevelReader level, BlockPos farmland) {
        return hard(level, farmland, WorldGifts.DUNES) && !touched(level, farmland);
    }

    private static boolean touched(LevelReader level, BlockPos farmland) {
        for (Direction d : Direction.Plane.HORIZONTAL) if (level.getFluidState(farmland.relative(d)).is(FluidTags.WATER)) return true;
        return false;
    }

    // ---- words ----------------------------------------------------------------------------------------------------

    /** Tells a player what stopped them and what lifts it: in full the first time, in a few words above the hotbar after that. */
    private static void stopped(Player by, WorldGifts world) {
        if (!(by instanceof ServerPlayer p)) return;
        if (first(p, "hardship." + world.id)) Notify.event(p, "town", "voyage.world.hardship." + world.id);
        else Notify.bar(p, Component.translatable("primordia.ui.planet.trait.hardship." + world.id).withStyle(Notify.Tone.HINT.colour));
    }

    private static boolean first(ServerPlayer p, String what) {
        CompoundTag kept = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG), told = kept.getCompound(TOLD);
        if (told.getBoolean(what)) return false;
        told.putBoolean(what, true);
        kept.put(TOLD, told);
        p.getPersistentData().put(Player.PERSISTED_NBT_TAG, kept);
        return true;
    }

    // ---- for game tests -------------------------------------------------------------------------------------------

    /** Makes the land within reach of a spot this kind of world, with a colony at the spot. */
    public static void forTestsHold(ServerLevel level, WorldGifts world, BlockPos colony, boolean hard) {
        State s = new State();
        s.world = Optional.of(world);
        s.hard = hard;
        s.colonies = List.of(new int[]{colony.getX(), colony.getZ()});
        s.held = true;
        states.get().put(level.dimension(), s);
    }

    public static void forTestsLetGo(ServerLevel level) {
        states.get().remove(level.dimension());
    }

    // ---- events ---------------------------------------------------------------------------------------------------

    private static boolean farmCrop(BlockState s) {
        return s.getBlock() instanceof CropBlock || s.getBlock() instanceof StemBlock;
    }

    /** The hardship that keeps this plant from growing here, if one does. */
    private static Optional<WorldGifts> stunted(Level level, BlockPos pos, BlockState plant) {
        if (plant.getBlock() instanceof SaplingBlock) return hard(level, pos, WorldGifts.MESA) ? Optional.of(WorldGifts.MESA) : Optional.empty();
        if (!farmCrop(plant)) return Optional.empty();
        for (WorldGifts w : List.of(WorldGifts.ICE, WorldGifts.ISLANDS)) if (hard(level, pos, w) && level.canSeeSky(pos)) return Optional.of(w);
        return Optional.empty();
    }

    private static void lay(ServerLevel level, State s, BlockPos pos, int ticks) {
        if (s.laid.size() < MOST) s.laid.put(pos.immutable(), level.getGameTime() + ticks);
    }

    private static boolean source(BlockState s) {
        return s.is(Blocks.WATER) && s.getValue(LiquidBlock.LEVEL) == 0;
    }

    /** What the sun of a dune sea makes of a block. */
    private static Optional<Block> baked(BlockState s) {
        return Optional.ofNullable(s.is(Blocks.SAND) || s.is(Blocks.RED_SAND) ? Blocks.GLASS : s.is(Blocks.CLAY) ? Blocks.TERRACOTTA : null);
    }

    /** Frost and sun on what was laid. What waits for daylight, or for a swimmer to leave, waits on. */
    private static void weather(ServerLevel level, State s) {
        long now = level.getGameTime();
        for (var it = s.laid.entrySet().iterator(); it.hasNext(); ) {
            var e = it.next();
            if (e.getValue() > now) continue;
            BlockPos pos = e.getKey();
            if (!level.isLoaded(pos)) {
                it.remove();
                continue;
            }
            BlockState is = level.getBlockState(pos);
            Block to = s.world.orElse(null) == WorldGifts.ICE && source(is) ? Blocks.ICE : s.world.orElse(null) == WorldGifts.DUNES ? baked(is).orElse(null) : null;
            if (to == null || !level.canSeeSky(pos.above())) {
                it.remove();
                continue;
            }
            if (to == Blocks.ICE ? !level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty() : !level.dimensionType().hasFixedTime() && !level.isDay()) continue;
            it.remove();
            level.setBlockAndUpdate(pos, to.defaultBlockState());
            level.playSound(null, pos, to == Blocks.ICE ? SoundEvents.GLASS_PLACE : SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.4F, 1.6F);
            level.sendParticles(to == Blocks.ICE ? ParticleTypes.SNOWFLAKE : ParticleTypes.SMOKE, pos.getX() + 0.5, pos.getY() + 1.05, pos.getZ() + 0.5, 5, 0.3, 0.05, 0.3, 0);
        }
    }

    /** Bone meal on live coral of an archipelago: more of it round about, where there is water. */
    private static boolean coral(ServerLevel level, BlockPos pos, BlockState from) {
        boolean block = from.is(BlockTags.CORAL_BLOCKS);
        int made = 0;
        List<BlockPos> round = new ArrayList<>(BlockPos.betweenClosedStream(pos.offset(-2, -1, -2), pos.offset(2, 1, 2)).map(BlockPos::immutable).toList());
        net.minecraft.Util.shuffle(round, level.random);
        for (BlockPos to : round) {
            if (made >= WorldGifts.CORALS || !source(level.getBlockState(to))) continue;
            BlockState more = from.getBlock().defaultBlockState();
            if (more.hasProperty(BlockStateProperties.WATERLOGGED)) more = more.setValue(BlockStateProperties.WATERLOGGED, true);
            if (block ? !beside(level, to, from.getBlock()) : !more.canSurvive(level, to)) continue;
            level.setBlockAndUpdate(to, more);
            made++;
        }
        return made > 0;
    }

    private static boolean beside(ServerLevel level, BlockPos pos, Block block) {
        for (Direction d : Direction.values()) if (level.getBlockState(pos.relative(d)).is(block)) return true;
        return false;
    }

    /** Bone meal in a sinkhole: the plants round the one it was used on have it too. Not wild grass, which would only choke them. */
    private static void spread(ServerLevel level, BlockPos pos) {
        int r = WorldGifts.SPREADS;
        for (BlockPos at : BlockPos.betweenClosed(pos.offset(-r, -1, -r), pos.offset(r, 1, r))) {
            BlockState s = level.getBlockState(at);
            if (at.equals(pos) || !(s.getBlock() instanceof BonemealableBlock plant) || s.getBlock() instanceof TallGrassBlock || s.isCollisionShapeFullBlock(level, at)) continue;
            if (!plant.isValidBonemealTarget(level, at, s)) continue;
            BlockPos there = at.immutable();
            if (plant.isBonemealSuccess(level, level.random, there, s)) plant.performBonemeal(level, level.random, there, s);
            level.sendParticles(ParticleTypes.HAPPY_VILLAGER, there.getX() + 0.5, there.getY() + 0.5, there.getZ() + 0.5, 4, 0.3, 0.3, 0.3, 0);
        }
    }

    /** A wider hole for TNT: every block next to those it breaks, and those next to them, if soft enough. */
    private static void widen(Level level, List<BlockPos> broken) {
        Set<BlockPos> all = new LinkedHashSet<>(broken);
        List<BlockPos> edge = new ArrayList<>(broken);
        int most = broken.size() + WorldGifts.WIDER_MOST;
        for (int i = 0; i < WorldGifts.WIDER; i++) {
            List<BlockPos> next = new ArrayList<>();
            for (BlockPos from : edge) for (Direction d : Direction.values()) {
                BlockPos to = from.relative(d);
                if (all.size() >= most || all.contains(to)) continue;
                BlockState s = level.getBlockState(to);
                if (s.isAir() || s.hasBlockEntity() || !s.getFluidState().isEmpty() || s.getDestroySpeed(level, to) < 0 || s.getBlock().getExplosionResistance() > WorldGifts.WIDER_TOUGH) continue;
                all.add(to);
                next.add(to);
                broken.add(to);
            }
            edge = next;
        }
    }

    /** Game-bus listeners. */
    @EventBusSubscriber(modid = Primordia.MODID)
    public static final class Events {
        private Events() {}

        @SubscribeEvent
        public static void tick(LevelTickEvent.Post e) {
            if (!(e.getLevel() instanceof ServerLevel level) || level.getGameTime() % STEP != 0) return;
            State s = states.get().get(level.dimension());
            if (s != null && !s.laid.isEmpty()) weather(level, s);
        }

        /** The first colony on each kind of world: what it is good for, to everyone of the town who is there to hear it. */
        @SubscribeEvent
        public static void founded(DeedEvent e) {
            if (!e.getDeed().equals(DeedEvent.COLONY_FOUNDED)) return;
            ServerPlayer p = e.getServerPlayer();
            states.get().values().forEach(s -> s.checked = -1); // it works from the first moment
            of(p.server, e.getSubject()).filter(w -> first(p, "gift." + w.id)).ifPresent(w -> Notify.event(p, "town", "voyage.world.gift." + w.id));
        }

        // ---- water, sand and ice

        @SubscribeEvent
        public static void changed(BlockEvent.NeighborNotifyEvent e) {
            if (source(e.getState()) && e.getLevel() instanceof ServerLevel level && gift(level, e.getPos(), WorldGifts.ICE)) lay(level, at(level), e.getPos(), WorldGifts.FREEZES);
        }

        @SubscribeEvent
        public static void pushed(PistonEvent.Pre e) {
            if (!(e.getLevel() instanceof ServerLevel level) || !e.getPistonMoveType().isExtend) return;
            boolean ice = gift(level, e.getPos(), WorldGifts.ICE), dunes = gift(level, e.getPos(), WorldGifts.DUNES);
            if (!ice && !dunes) return;
            var moved = e.getStructureHelper();
            if (moved == null || !moved.resolve()) return;
            for (BlockPos pos : List.copyOf(moved.getToPush())) {
                BlockState s = level.getBlockState(pos);
                if (ice && s.is(Blocks.ICE)) level.setBlock(pos, Blocks.PACKED_ICE.defaultBlockState(), Block.UPDATE_CLIENTS);
                else if (dunes && baked(s).isPresent()) lay(level, at(level), pos.relative(e.getDirection()), WorldGifts.BAKES);
            }
        }

        /** Glass that the sun baked would be lost when it is taken up, so there it comes away whole. First, so what keeps a free building's blocks and a ruin's from dropping still does. */
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void glass(BlockDropsEvent e) {
            if (!e.getState().is(Blocks.GLASS) || !e.getDrops().isEmpty() || !(e.getBreaker() instanceof Player p) || p.isCreative() || !gift(e.getLevel(), e.getPos(), WorldGifts.DUNES)) return;
            var at = e.getPos().getCenter();
            e.getDrops().add(new net.minecraft.world.entity.item.ItemEntity(e.getLevel(), at.x, at.y, at.z, new ItemStack(Items.GLASS)));
        }

        // ---- plants

        @SubscribeEvent
        public static void crop(CropGrowEvent.Pre e) {
            if (e.getLevel() instanceof ServerLevel l && stunted(l, e.getPos(), e.getState()).isPresent()) e.setResult(CropGrowEvent.Pre.Result.DO_NOT_GROW);
        }

        @SubscribeEvent
        public static void tree(BlockGrowFeatureEvent e) {
            if (e.getLevel() instanceof ServerLevel l && hard(l, e.getPos(), WorldGifts.MESA) && l.getBlockState(e.getPos()).getBlock() instanceof SaplingBlock) e.setCanceled(true);
        }

        @SubscribeEvent
        public static void boneMeal(BonemealEvent e) {
            if (!(e.getLevel() instanceof ServerLevel level)) return;
            BlockPos pos = e.getPos();
            BlockState s = e.getState();
            Optional<WorldGifts> no = stunted(level, pos, s);
            if (no.isPresent()) { // the bone meal is kept
                e.setCanceled(true);
                stopped(e.getPlayer(), no.get());
            } else if ((s.is(BlockTags.CORALS) || s.is(BlockTags.WALL_CORALS) || s.is(BlockTags.CORAL_BLOCKS)) && gift(level, pos, WorldGifts.ISLANDS)) {
                if (!coral(level, pos, s)) return;
                e.getStack().shrink(1);
                level.levelEvent(net.minecraft.world.level.block.LevelEvent.PARTICLES_AND_SOUND_PLANT_GROWTH, pos, 15);
                e.setSuccessful(true);
            } else if (e.isValidBonemealTarget() && !(s.getBlock() instanceof TallGrassBlock) && !s.isCollisionShapeFullBlock(level, pos) && gift(level, pos, WorldGifts.KARST)) spread(level, pos);
        }

        @SubscribeEvent
        public static void bred(BabyEntitySpawnEvent e) {
            if (!(e.getParentA() instanceof Animal a) || !hard(a.level(), a.blockPosition(), WorldGifts.HIGHLANDS)) return;
            e.setCanceled(true);
            stopped(e.getCausedByPlayer(), WorldGifts.HIGHLANDS);
        }

        // ---- what a player puts down or uses

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public static void placed(BlockEvent.EntityPlaceEvent e) {
            if (!(e.getLevel() instanceof ServerLevel level) || e.isCanceled()) return;
            BlockPos pos = e.getPos();
            BlockState s = e.getPlacedBlock();
            Player by = e.getEntity() instanceof Player p ? p : null;
            if (baked(s).isPresent() && gift(level, pos, WorldGifts.DUNES)) lay(level, at(level), pos, WorldGifts.BAKES);
            else if (s.getBlock() instanceof CampfireBlock && s.getValue(CampfireBlock.LIT) && hard(level, pos, WorldGifts.MOON)) {
                level.setBlock(pos, s.setValue(CampfireBlock.LIT, false), Block.UPDATE_ALL);
                stopped(by, WorldGifts.MOON);
            } else if (s.getBlock() instanceof AbstractFurnaceBlock && hard(level, pos, WorldGifts.KARST)) stopped(by, WorldGifts.KARST);
            else stunted(level, pos, s).ifPresent(w -> stopped(by, w));
        }

        @SubscribeEvent
        public static void used(PlayerInteractEvent.RightClickBlock e) {
            if (e.getLevel().getBlockState(e.getPos()).getBlock() instanceof AbstractFurnaceBlock && hard(e.getLevel(), e.getPos(), WorldGifts.MOON)) stopped(e.getEntity(), WorldGifts.MOON);
        }

        @SubscribeEvent
        public static void tool(BlockEvent.BlockToolModificationEvent e) {
            if (e.isSimulated() || !(e.getLevel() instanceof ServerLevel level)) return;
            if (e.getItemAbility() == ItemAbilities.FIRESTARTER_LIGHT && e.getState().getBlock() instanceof CampfireBlock && hard(level, e.getPos(), WorldGifts.MOON)) {
                e.setCanceled(true);
                stopped(e.getPlayer(), WorldGifts.MOON);
            } else if (e.getItemAbility() == ItemAbilities.HOE_TILL && dry(level, e.getPos())) stopped(e.getPlayer(), WorldGifts.DUNES);
        }

        // ---- TNT

        /** First, so whatever keeps blasts off a claim, a city or a chest has its say about the wider hole too. */
        @SubscribeEvent(priority = EventPriority.HIGHEST)
        public static void blast(ExplosionEvent.Detonate e) {
            var x = e.getExplosion();
            if (e.getAffectedBlocks().isEmpty() || !(x.getDirectSourceEntity() instanceof PrimedTnt || x.getDirectSourceEntity() instanceof MinecartTNT)) return;
            if (gift(e.getLevel(), BlockPos.containing(x.center()), WorldGifts.MESA)) widen(e.getLevel(), e.getAffectedBlocks());
        }
    }
}
