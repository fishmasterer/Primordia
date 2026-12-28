package dev.primordia.neoforge.work;

import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.util.Notify;

import dev.primordia.neoforge.sound.PrimordiaSounds;
import com.mojang.logging.LogUtils;
import dev.primordia.core.ownership.OwnershipRules;
import dev.primordia.core.work.Blueprint;
import dev.primordia.core.work.JobRules;
import dev.primordia.core.work.MaterialStore;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.ownership.Ownership;
import net.minecraft.ChatFormatting;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.DoublePlantBlock;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.gameevent.GameEvent;
import org.slf4j.Logger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/** Placing blueprints in the world: one step at a time for builders, or all at once for camps and op commands. */
public final class Building {
    private static final Logger LOG = LogUtils.getLogger();
    private Building() {}

    /** What happened when a builder tried a step. */
    public enum StepResult { DONE, NEEDS_MATERIAL, SKIPPED }

    // ---- blueprint → world ---------------------------------------------------------------------------------

    private static final Map<String, Optional<BlockState>> STATES = new ConcurrentHashMap<>();
    private static final Map<Blueprint, List<Blueprint.Placement>[]> ORDERS = java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /** The steps of an order's blueprint, turned (and flipped, see {@link Blueprint#orient}). Empty if the blueprint is gone (datapack removed). */
    @SuppressWarnings("unchecked")
    public static List<Blueprint.Placement> steps(Blueprint bp, int turns) {
        List<Blueprint.Placement>[] byTurn = ORDERS.computeIfAbsent(bp, b -> new List[8]);
        int t = Blueprint.orientation(turns);
        if (byTurn[t] == null) byTurn[t] = bp.buildOrder(t);
        return byTurn[t];
    }

    public static BlockPos posOf(WorkOrder o, Blueprint.Placement p) {
        return new BlockPos(o.x() + p.x(), o.y() + p.y(), o.z() + p.z());
    }

    /** "minecraft:oak_log[axis=y]" as a block state; a bad state string falls back to the block's default. */
    public static Optional<BlockState> stateOf(String block) {
        return STATES.computeIfAbsent(block, b -> {
            try {
                return Optional.of(BlockStateParser.parseForBlock(BuiltInRegistries.BLOCK.asLookup(), b, false).blockState());
            } catch (Exception e) {
                ResourceLocation rl = ResourceLocation.tryParse(Blueprint.blockId(b));
                if (rl == null || !BuiltInRegistries.BLOCK.containsKey(rl)) return Optional.empty();
                LOG.warn("Blueprint block {} has bad states, using the default: {}", b, e.getMessage());
                return Optional.of(BuiltInRegistries.BLOCK.get(rl).defaultBlockState());
            }
        });
    }

    /** Is the world already right at this step? Only the states the blueprint names are compared. */
    public static boolean matches(ServerLevel level, BlockPos pos, String block) {
        BlockState have = level.getBlockState(pos);
        if (Blueprint.blockId(block).equals(Blueprint.AIR)) return have.isAir();
        Optional<BlockState> want = stateOf(block);
        if (want.isEmpty()) return true;
        if (have.getBlock() != want.get().getBlock()) return false;
        Map<String, String> named = Blueprint.states(block);
        for (Property<?> p : want.get().getProperties()) {
            if (named.containsKey(p.getName()) && !have.getValue(p).equals(want.get().getValue(p))) return false;
        }
        return true;
    }

    /** Something a builder must not or cannot replace: bedrock-like blocks, containers and other block entities. */
    public static boolean blocked(ServerLevel level, BlockPos pos, String block) {
        if (!level.isInWorldBounds(pos)) return true;
        BlockState have = level.getBlockState(pos);
        if (have.isAir()) return false;
        if (have.getDestroySpeed(level, pos) < 0) return true;
        return level.getBlockEntity(pos) != null;
    }

    /**
     * Right already, or impossible: either way builders move on. Impossible includes every reason {@link #step} skips
     * a block (outside the owner's claim rights, or a player's block a tribe may not clear): a step the builders skip
     * but that never counts as settled sends them round the order forever, as the Den that kept building past 75/75.
     */
    public static boolean settled(ServerLevel level, WorkOrder o, Blueprint.Placement p) {
        BlockPos pos = posOf(o, p);
        if (!level.isInWorldBounds(pos)) return true; // above the build limit: nothing can ever go there
        if (!level.isLoaded(pos)) return false;
        return inPlace(level, pos, p.block()) || !claimAllows(level, o, pos, p.isAir()) || !tribeMayClear(level, o, pos, p.block());
    }

    /** Right already, or a block no builder can replace. */
    private static boolean inPlace(ServerLevel level, BlockPos pos, String block) {
        return matches(level, pos, block) || blocked(level, pos, block);
    }

    /** The item a block costs; air for blocks with no item (paid for free). */
    public static Item costOf(BlockState state) {
        Item item = state.getBlock().asItem();
        if (item != Items.AIR) return item;
        // A part of a sculpted hut has no item: it is made on the spot, from planks.
        String id = BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString(), paid = dev.primordia.core.tribe.HutRules.paidWith(id);
        return paid.equals(id) ? Items.AIR : BuiltInRegistries.ITEM.get(net.minecraft.resources.ResourceLocation.parse(paid));
    }

    public static String itemId(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).toString();
    }

    /**
     * Does step {@code index} of the order: clears the spot (the old block drops), takes one item from
     * {@code store} unless the order is free, and places the block. Doors, beds and tall plants get their other half.
     */
    public static StepResult step(ServerLevel level, WorkOrder o, int index, Blueprint.Placement p, MaterialStore store,
                                  Entity builder) {
        BlockPos pos = posOf(o, p);
        if (blocked(level, pos, p.block()) || !claimAllows(level, o, pos, p.isAir()) || !tribeMayClear(level, o, pos, p.block())) {
            o.stepSkipped(index);
            return StepResult.SKIPPED;
        }
        if (p.isAir()) {
            clear(level, pos, builder);
            o.stepDone(index);
            return StepResult.DONE;
        }
        Optional<BlockState> want = stateOf(p.block());
        if (want.isEmpty()) {
            o.stepSkipped(index);
            return StepResult.SKIPPED;
        }
        Item cost = costOf(want.get());
        if (!o.free() && cost != Items.AIR) {
            String id = itemId(cost);
            if (store.take(id, 1) < 1) {
                o.waitFor(dev.primordia.core.tribe.HutRules.paidWith(id));
                return StepResult.NEEDS_MATERIAL;
            }
        }
        if (!level.getBlockState(pos).isAir()) clear(level, pos, builder);
        place(level, pos, want.get(), cost, builder);
        o.stepDone(index);
        return StepResult.DONE;
    }

    /**
     * A tribe's builders only clear natural ground (Tribe spec, "Hut Stake placement"): a block a player put in the
     * hut's way after it was staked is left standing, and that step is skipped.
     */
    static boolean tribeMayClear(ServerLevel level, WorkOrder o, BlockPos pos, String block) {
        if (o.owner().kind() != dev.primordia.core.ownership.Owner.Kind.SETTLEMENT || matches(level, pos, block)) return true;
        if (dev.primordia.neoforge.tribe.TribeHuts.tribeOf(level.getServer(), o).isEmpty()) return true;
        Optional<String> from = dev.primordia.neoforge.civ.TownRefits.from(level.getServer(), o);
        if (from.isPresent()) return dev.primordia.neoforge.civ.TownRefits.mayClear(level, o, from.get(), pos, block);
        return dev.primordia.neoforge.tribe.TribeHuts.mayReplace(level, pos);
    }

    /**
     * Builders follow the land claims (0.11.11): a player's order may only change blocks where that player may
     * break and place. Group-owned orders (tribes, towns) are checked as their claim owner by the claims system
     * itself, so only player orders are checked here.
     */
    public static boolean claimAllows(ServerLevel level, WorkOrder o, BlockPos pos, boolean clearing) {
        if (o.owner().isGroup()) return true;
        var where = dev.primordia.neoforge.claim.Claims.chunk(level.dimension(), pos);
        boolean mayBreak = dev.primordia.neoforge.claim.Claims.may(level.getServer(), o.owner().id(), where, dev.primordia.core.claim.ClaimAction.BREAK);
        if (clearing) return mayBreak;
        return mayBreak && dev.primordia.neoforge.claim.Claims.may(level.getServer(), o.owner().id(), where, dev.primordia.core.claim.ClaimAction.PLACE);
    }

    private static void clear(ServerLevel level, BlockPos pos, Entity builder) {
        // Any water or lava, flowing too: destroying a flowing fluid block just puts the same fluid back.
        if (level.getBlockState(pos).getBlock() instanceof net.minecraft.world.level.block.LiquidBlock) {
            level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        } else {
            level.destroyBlock(pos, true, builder);
        }
    }

    /** Whether a block comes in two halves, of which a blueprint names the first. */
    private static boolean twoHalves(Block b) {
        return b instanceof DoorBlock || b instanceof BedBlock || b instanceof DoublePlantBlock;
    }

    /**
     * A block as it stands among its neighbours: fences join, stairs turn corners. Not for the first half of a door, bed
     * or tall plant, which would find its other half missing and turn to air (so houses went without doors and beds).
     */
    private static BlockState settledShape(ServerLevel level, BlockPos pos, BlockState want) {
        return twoHalves(want.getBlock()) ? want : Block.updateFromNeighbourShapes(want, level, pos);
    }

    private static void place(ServerLevel level, BlockPos pos, BlockState want, Item cost, Entity builder) {
        BlockState state = dev.primordia.neoforge.tribe.Land.of(level, pos, settledShape(level, pos, want));
        if (builder instanceof dev.primordia.neoforge.entity.CreatureEntity c) dev.primordia.neoforge.job.JobToday.add(c, 1);
        level.setBlock(pos, state, Block.UPDATE_ALL);
        Block b = state.getBlock();
        if (twoHalves(b)) {
            b.setPlacedBy(level, pos, state, null, new ItemStack(cost));
        }
        var sound = state.getSoundType(level, pos, builder);
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1) / 2, sound.getPitch() * 0.8f);
        level.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(builder, state));
    }

    /** Places a whole blueprint at once, free (wild tribe camps, op commands). Returns blocks changed. */
    /** Tree blocks: what clearing a site removes above its footprint. */
    public static boolean treePart(BlockState s) {
        return s.is(net.minecraft.tags.BlockTags.LOGS) || s.is(net.minecraft.tags.BlockTags.LEAVES) || s.is(Blocks.VINE)
                || s.is(Blocks.BEE_NEST) || s.is(Blocks.COCOA) || s.is(Blocks.MUSHROOM_STEM)
                || s.is(Blocks.BROWN_MUSHROOM_BLOCK) || s.is(Blocks.RED_MUSHROOM_BLOCK);
    }

    /** The lowest and highest corners a blueprint covers at {@code origin}, turned. */
    public static BlockPos[] bounds(Blueprint bp, BlockPos origin, int turns) {
        int x0 = Integer.MAX_VALUE, y0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, y1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (Blueprint.Placement p : steps(bp, turns)) {
            x0 = Math.min(x0, p.x()); y0 = Math.min(y0, p.y()); z0 = Math.min(z0, p.z());
            x1 = Math.max(x1, p.x()); y1 = Math.max(y1, p.y()); z1 = Math.max(z1, p.z());
        }
        if (x0 == Integer.MAX_VALUE) return new BlockPos[]{origin, origin};
        return new BlockPos[]{origin.offset(x0, y0, z0), origin.offset(x1, y1, z1)};
    }

    /**
     * Takes down the trees over a blueprint's footprint (and a block round it), so a hut or camp never stands with
     * trunks cut through it or logs floating over its roof (0.19.0 playtest). Leaves left on trees beside it decay
     * on their own once their logs are gone. Returns the blocks removed.
     */
    public static int clearTrees(ServerLevel level, Blueprint bp, BlockPos origin, int turns) {
        BlockPos[] b = bounds(bp, origin, turns);
        int removed = 0;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos();
        for (int x = b[0].getX() - 1; x <= b[1].getX() + 1; x++)
            for (int z = b[0].getZ() - 1; z <= b[1].getZ() + 1; z++)
                for (int y = b[0].getY(); y <= b[1].getY() + CLEAR_ABOVE; y++) {
                    at.set(x, y, z);
                    if (!level.isLoaded(at) || !treePart(level.getBlockState(at))) continue;
                    level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    removed++;
                }
        return removed;
    }

    /** How far above a blueprint's top tree blocks are cleared: taller than any ordinary tree's crown. */
    public static final int CLEAR_ABOVE = 24;

    /**
     * Takes a building down: every block of the order's blueprint that still stands as planned goes, top first, with
     * no drops (a chest's or barrel's contents spill as usual). Blocks someone swapped for their own stay. Returns how
     * many went.
     */
    public static int takeDown(ServerLevel level, WorkOrder o) {
        Optional<Blueprint> bp = Blueprints.get(o.blueprint());
        if (bp.isEmpty()) return 0;
        List<BlockPos> blocks = new ArrayList<>();
        for (Blueprint.Placement p : steps(bp.get(), o.turns())) {
            if (p.isAir()) continue;
            BlockPos pos = posOf(o, p);
            Optional<BlockState> want = stateOf(p.block());
            if (want.isPresent() && level.isLoaded(pos) && level.getBlockState(pos).getBlock() == want.get().getBlock()) blocks.add(pos);
        }
        blocks.sort(java.util.Comparator.comparingInt((BlockPos p) -> -p.getY())); // torches and doors before what holds them
        for (BlockPos pos : blocks) {
            if (level.getBlockState(pos).isAir()) continue; // the other half of a door or bed went with the first
            level.sendParticles(net.minecraft.core.particles.ParticleTypes.POOF, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, 1, 0.2, 0.2, 0.2, 0.01);
            remove(level, pos);
        }
        return blocks.size();
    }

    /** Takes a block away with no drops, both halves of a door, bed or tall plant: left to itself the second half drops as an item. */
    public static void remove(ServerLevel level, BlockPos pos) {
        otherHalf(level.getBlockState(pos), pos).filter(p -> level.getBlockState(p).is(level.getBlockState(pos).getBlock()))
                .ifPresent(p -> level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS));
        level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL | Block.UPDATE_SUPPRESS_DROPS);
    }

    /** Where the other half of a door, bed or tall plant stands; empty for a whole block. */
    public static Optional<BlockPos> otherHalf(BlockState s, BlockPos pos) {
        if (s.getBlock() instanceof BedBlock) return Optional.of(pos.relative(BedBlock.getConnectedDirection(s)));
        if (!twoHalves(s.getBlock())) return Optional.empty();
        return Optional.of(second(s) ? pos.below() : pos.above());
    }

    /** Whether this is the half a blueprint leaves out: a bed's head, a door's or tall plant's top. */
    private static boolean second(BlockState s) {
        if (s.getBlock() instanceof BedBlock) return s.getValue(BedBlock.PART) == net.minecraft.world.level.block.state.properties.BedPart.HEAD;
        return twoHalves(s.getBlock()) && s.getValue(net.minecraft.world.level.block.state.properties.BlockStateProperties.DOUBLE_BLOCK_HALF)
                == net.minecraft.world.level.block.state.properties.DoubleBlockHalf.UPPER;
    }

    public static int placeAll(ServerLevel level, Blueprint bp, BlockPos origin, int turns) {
        WorkOrder tmp = new WorkOrder(UUID.randomUUID(), dev.primordia.core.ownership.Owner.player(new UUID(0, 0)), "",
                level.dimension().location().toString(), origin.getX(), origin.getY(), origin.getZ(), turns, true);
        List<Blueprint.Placement> steps = steps(bp, turns);
        int changed = 0;
        for (int i = 0; i < steps.size(); i++) {
            Blueprint.Placement p = steps.get(i);
            BlockPos pos = posOf(tmp, p);
            if (!level.isLoaded(pos) || inPlace(level, pos, p.block())) continue;
            if (p.isAir()) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            } else {
                Optional<BlockState> want = stateOf(p.block());
                if (want.isEmpty()) continue;
                BlockState state = dev.primordia.neoforge.tribe.Land.of(level, pos, settledShape(level, pos, want.get()));
                level.setBlock(pos, state, Block.UPDATE_ALL);
                Block b = state.getBlock();
                if (twoHalves(b))
                    b.setPlacedBy(level, pos, state, null, new ItemStack(costOf(state)));
            }
            changed++;
        }
        return changed;
    }

    // ---- free buildings ------------------------------------------------------------------------------------

    /**
     * Is this block part of a building that builders raised for free (tribe huts, town buildings, creative plans), as
     * the blueprint wants it there? Such blocks drop nothing when broken: builders put back a broken block for free,
     * so a drop would be an endless supply (break, pick up, wait, break again).
     */
    public static boolean freeBuildingBlock(ServerLevel level, BlockPos at, BlockState state) {
        BlockPos pos = second(state) ? otherHalf(state, at).orElse(at) : at; // a blueprint names only the first half
        String dim = level.dimension().location().toString();
        for (WorkOrder o : WorkData.get(level.getServer()).board().all()) {
            if (!o.free() || !o.dimension().equals(dim)) continue;
            Optional<Blueprint> bp = Blueprints.get(o.blueprint());
            if (bp.isEmpty()) continue;
            int reach = Math.max(bp.get().sizeX(), Math.max(bp.get().sizeY(), bp.get().sizeZ())) + 1;
            if (Math.abs(pos.getX() - o.x()) > reach || Math.abs(pos.getY() - o.y()) > reach || Math.abs(pos.getZ() - o.z()) > reach) continue;
            Optional<String> from = dev.primordia.neoforge.civ.TownRefits.from(level.getServer(), o);
            if (from.isPresent() && dev.primordia.neoforge.civ.TownRefits.wasThere(o, from.get(), pos, BuiltInRegistries.BLOCK.getKey(state.getBlock()).toString())) return true;
            for (Blueprint.Placement p : steps(bp.get(), o.turns())) {
                if (p.isAir() || !posOf(o, p).equals(pos)) continue;
                Optional<BlockState> want = stateOf(p.block());
                if (want.isPresent() && want.get().getBlock() == state.getBlock()) return true;
            }
        }
        return dev.primordia.neoforge.civ.TownDressLayer.dressing(level, pos, state);
    }

    /** No drops (items or experience) from a free building's own blocks; see {@link #freeBuildingBlock}. */
    static void noFreeDrops(net.neoforged.neoforge.event.level.BlockDropsEvent e) {
        if (freeBuildingBlock(e.getLevel(), e.getPos(), e.getState())) {
            e.getDrops().clear();
            e.setDroppedExperience(0);
        }
    }

    // ---- materials ---------------------------------------------------------------------------------------

    /** Chests and barrels within {@code radius} blocks of {@code center}, nearest first. */
    public static List<Container> containers(ServerLevel level, BlockPos center, int radius) {
        List<BlockEntity> found = new ArrayList<>();
        ChunkPos lo = new ChunkPos(center.offset(-radius, 0, -radius)), hi = new ChunkPos(center.offset(radius, 0, radius));
        for (int cx = lo.x; cx <= hi.x; cx++) {
            for (int cz = lo.z; cz <= hi.z; cz++) {
                if (!level.hasChunk(cx, cz)) continue;
                for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values()) {
                    if (!(be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity)) continue;
                    if (be.getBlockPos().distSqr(center) <= (double) radius * radius) found.add(be);
                }
            }
        }
        found.sort(java.util.Comparator.comparingDouble(be -> be.getBlockPos().distSqr(center)));
        List<Container> out = new ArrayList<>(found.size());
        for (BlockEntity be : found) out.add((Container) be);
        return out;
    }

    /** Items in containers, by item id. */
    public static MaterialStore storeOf(List<Container> containers) {
        return new MaterialStore() {
            @Override
            public int count(String itemId) {
                Item item = item(itemId);
                int n = 0;
                for (Container c : containers) n += c.countItem(item);
                return n;
            }

            @Override
            public int take(String itemId, int want) {
                Item item = item(itemId);
                int got = 0;
                for (Container c : containers) {
                    for (int s = 0; s < c.getContainerSize() && got < want; s++) {
                        ItemStack st = c.getItem(s);
                        if (!st.is(item)) continue;
                        int n = Math.min(want - got, st.getCount());
                        st.shrink(n);
                        got += n;
                        c.setChanged();
                    }
                    if (got >= want) break;
                }
                return got;
            }
        };
    }

    private static Item item(String id) {
        ResourceLocation rl = ResourceLocation.tryParse(id);
        return rl == null ? Items.AIR : BuiltInRegistries.ITEM.get(rl);
    }

    /** A group stockpile within this many blocks of a site pays for blocks the site chests don't have. */
    public static final int GROUP_RANGE = 128;
    /** Stockpile MATERIALS units one block costs. */
    public static final long MATERIALS_PER_BLOCK = 1;

    /**
     * Where an order's builders get materials: first the chests and barrels around the site (the exact item), then
     * the stockpiles of the owner's groups nearby, at {@link #MATERIALS_PER_BLOCK} MATERIALS a block whatever the block.
     * Site chests go first so items a player put out on purpose are used before the shared stores.
     */
    public static MaterialStore storeFor(ServerLevel level, WorkOrder o) {
        if (o.free()) return MaterialStore.FREE;
        MaterialStore chests = storeOf(containers(level, new BlockPos(o.x(), o.y(), o.z()), JobRules.SUPPLY_RADIUS));
        // A plan in the ground of its owner's Nest is paid from the chests near that Nest too.
        BlockPos at = new BlockPos(o.x(), o.y(), o.z());
        if (o.owner().kind() == dev.primordia.core.ownership.Owner.Kind.PLAYER)
            chests = MaterialStore.chain(List.of(chests, storeOf(dev.primordia.neoforge.nest.NestJobs.chestsFor(level, o.owner().id(), at).stream()
                    .filter(c -> !(c instanceof BlockEntity be) || be.getBlockPos().distSqr(at) > (double) JobRules.SUPPLY_RADIUS * JobRules.SUPPLY_RADIUS).toList())));
        // A tribe's hut is paid from its Totem's stores too.
        return MaterialStore.chain(List.of(chests, dev.primordia.neoforge.tribe.TribeHuts.storeFor(level, o), groupStore(level, o)));
    }

    /** The owner's group stockpiles near the site, nearest first, as a store that takes MATERIALS for any block. */
    static MaterialStore groupStore(ServerLevel level, WorkOrder o) {
        var groups = dev.primordia.neoforge.sim.GroupRegistry.get(level.getServer());
        List<UUID> ids = groups.ownedBy(o.owner()).stream()
                .filter(g -> g.dimension().equals(o.dimension()))
                .filter(g -> o.distanceSq(g.x(), o.y(), g.z()) <= (double) GROUP_RANGE * GROUP_RANGE)
                .sorted(java.util.Comparator.comparingDouble(g -> o.distanceSq(g.x(), o.y(), g.z())))
                .map(dev.primordia.core.sim.SimGroup::id).toList();
        return new MaterialStore() {
            @Override
            public int count(String itemId) {
                long n = 0;
                for (UUID id : ids) n += groups.find(id).map(g -> g.stock().amount(dev.primordia.core.sim.Resource.MATERIALS)).orElse(0L);
                return (int) Math.min(Integer.MAX_VALUE, n / MATERIALS_PER_BLOCK);
            }

            @Override
            public int take(String itemId, int n) {
                int got = 0;
                for (UUID id : ids) {
                    while (got < n && groups.withdraw(id, Map.of(dev.primordia.core.sim.Resource.MATERIALS, MATERIALS_PER_BLOCK))) got++;
                    if (got >= n) break;
                }
                return got;
            }
        };
    }

    /** Blocks still to be paid for, by item id: for the "needs" message and the plans tooltip. */
    public static Map<String, Integer> remainingCost(ServerLevel level, WorkOrder o, Blueprint bp) {
        Map<String, Integer> need = new java.util.TreeMap<>();
        for (Blueprint.Placement p : steps(bp, o.turns())) {
            if (p.isAir() || settled(level, o, p)) continue;
            stateOf(p.block()).map(Building::costOf).filter(i -> i != Items.AIR)
                    .ifPresent(i -> need.merge(itemId(i), 1, Integer::sum));
        }
        return need;
    }

    // ---- telling owners ------------------------------------------------------------------------------------

    private static final dev.primordia.neoforge.util.ServerScoped<Map<UUID, Long>> LAST_NAG = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: a message cooldown

    /** Tells every online player who leads the order's owner. */
    public static void tell(MinecraftServer server, WorkOrder o, Component msg) {
        for (UUID id : OwnershipRules.controllers(o.owner(), Ownership.world(server))) {
            ServerPlayer p = server.getPlayerList().getPlayer(id);
            if (p != null) dev.primordia.neoforge.util.Notify.news(p, msg);
        }
    }

    /** "The Small hut needs Oak Planks": at most once a minute per order. */
    public static void nag(ServerLevel level, WorkOrder o, String name) {
        long now = level.getGameTime();
        Long last = LAST_NAG.get().get(o.id());
        if (last != null && now - last < 1200) return;
        LAST_NAG.get().put(o.id(), now);
        Component item = Component.translatable(item(o.waitingFor()).getDescriptionId());
        tell(level.getServer(), o, Notify.text("work.building.at_needs", name, o.x(), o.y(), o.z())
                .append(item).append(" in a chest or barrel nearby").withStyle(ChatFormatting.YELLOW));
    }

    /** Debug: puts up all that is left of an order at once and closes it. Whether it is done. */
    public static boolean finishNow(ServerLevel level, WorkOrder o) {
        Optional<Blueprint> bp = Blueprints.get(o.blueprint());
        if (bp.isEmpty()) return false;
        placeAll(level, bp.get(), new BlockPos(o.x(), o.y(), o.z()), o.turns());
        List<Blueprint.Placement> steps = steps(bp.get(), o.turns());
        o.resume();
        o.next(steps, s -> settled(level, o, s));
        // A step that can't settle (a block the world refuses): count it as tried so the order closes.
        for (int i = 0; i < steps.size() && o.status() != WorkOrder.Status.DONE; i++) {
            for (int k = 0; k < WorkOrder.MAX_TRIES; k++) o.stepSkipped(i);
            o.next(steps, s -> settled(level, o, s));
        }
        if (o.status() != WorkOrder.Status.DONE) return false;
        finished(level, o, bp.get().name());
        return true;
    }

    public static void finished(ServerLevel level, WorkOrder o, String name) {
        LAST_NAG.get().remove(o.id());
        PartySkills.built(level.getServer(), o.owner());
        tell(level.getServer(), o, Notify.text("work.building.at_finished", name, o.x(), o.y(), o.z())
                .withStyle(ChatFormatting.GREEN));
        level.playSound(null, new BlockPos(o.x(), o.y(), o.z()), PrimordiaSounds.BUILDER_WORK.get(),
                SoundSource.NEUTRAL, 1, 1);
    }
}
