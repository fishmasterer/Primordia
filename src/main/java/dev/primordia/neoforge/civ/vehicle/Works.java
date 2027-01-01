package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.vehicle.Work;
import dev.primordia.core.claim.ClaimAction;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.ItemAbilities;
import net.neoforged.neoforge.common.util.BlockSnapshot;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.EventHooks;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * A vehicle's work parts at work (docs/vehicles.md, "Farm and animals" and "Roads"): the reaper, the seed drill, the saw, the trawl net and the paver, and the
 * key that opens a pen ({@link Pens}). They act only with a driver or a crew at the helm, only on land that is nobody's or its keeper's own
 * ({@link Owners#free}), and each block goes through the game's own checks as if the driver had done it by hand. What they use and what
 * they gather is in the hold, and when that is full they stop.
 */
public final class Works {
    private Works() {}

    /** How often the same thing may be said again, in ticks. */
    private static final int SAY_EVERY = 40;

    /** Whether the server allows this work. */
    static boolean allowed(Work w) {
        return PrimordiaConfig.get(switch (w) {
            case PEN -> PrimordiaConfig.VEHICLE_PENS;
            case REAP, SOW -> PrimordiaConfig.VEHICLE_FARMING;
            case SAW -> PrimordiaConfig.VEHICLE_SAWS;
            case TRAWL -> PrimordiaConfig.VEHICLE_TRAWLING;
            case PAVE -> PrimordiaConfig.VEHICLE_PAVING;
        });
    }

    /** A tick of a vehicle that has any work part. */
    public static void tick(ServerLevel level, VehicleEntity v) {
        ServerPlayer p = v.getControllingPassenger() instanceof ServerPlayer x ? x : null;
        boolean manned = p != null || v.crewMode() != dev.primordia.core.civ.vehicle.CrewOrders.Mode.NONE && v.driver() != null;
        if (!manned || v.knockedOut() || v.refitting()) {
            v.pressed = p != null && p.jumping;
            v.shows(false);
            v.sawn = 0;
            return;
        }
        if (p != null) {
            if (p.jumping && !v.pressed) press(level, v, p);
            v.pressed = p.jumping;
        }
        Set<Work> all = v.works();
        boolean on = v.workOn && !all.contains(Work.PEN);
        v.shows(on || all.contains(Work.TRAWL));
        if (all.contains(Work.TRAWL)) trawl(level, v, p);
        if (!on) return;
        double went = Math.hypot(v.getX() - v.workedX, v.getZ() - v.workedZ);
        if (all.contains(Work.SAW)) saw(level, v, p);
        if (all.contains(Work.PAVE)) {
            pave(level, v, p);
            return;
        }
        // A strip is worked again only once it has moved on, and now and then where it stands.
        if (went < 0.2 && v.tickCount % 10 != 0) return;
        v.workedX = v.getX();
        v.workedZ = v.getZ();
        if (v.workOn && all.contains(Work.REAP)) reap(level, v, p);
        if (v.workOn && all.contains(Work.SOW)) sow(level, v, p);
    }

    /** The driver tapped the jump key. */
    private static void press(ServerLevel level, VehicleEntity v, ServerPlayer p) {
        Work w = v.works().stream().filter(Work::switched).findFirst().orElse(null);
        if (w == null) return;
        if (!allowed(w)) {
            Notify.bar(p, Notify.Tone.DANGER, "civ.work.off");
            return;
        }
        if (w == Work.PEN) {
            Pens.press(level, v, p);
            return;
        }
        v.workOn = !v.workOn;
        level.playSound(null, v.blockPosition(), dev.primordia.neoforge.sound.PrimordiaSounds.VEHICLE_CREAK.get(), SoundSource.NEUTRAL, 0.7f, v.workOn ? 1.2f : 0.8f);
        Notify.bar(p, Notify.Tone.NOTE, v.workOn ? "civ.work.started" : "civ.work.stopped");
    }

    /** What whoever takes the helm hears about its part, or null for one with none. */
    @Nullable
    static String how(VehicleEntity v) {
        if (v.works().contains(Work.PEN)) return v.penned().isEmpty() ? "civ.work.how.pen" : "civ.work.how.pen_full";
        return v.works().stream().noneMatch(w -> w.switched() && allowed(w)) ? null : v.workOn ? "civ.work.how.on" : "civ.work.how.start";
    }

    // ---- whose land, and whose hand -----------------------------------------------------------------------------------

    /** Whoever does the work: the driver, or for a crew its keeper, or the leader of the town that is. */
    @Nullable
    static ServerPlayer hand(ServerLevel level, VehicleEntity v, @Nullable ServerPlayer driver) {
        if (driver != null) return driver;
        UUID keeper = v.keeper(), who = keeper == null ? null : v.owner() != null ? v.owner() : TownSavedData.get(level.getServer()).get(keeper).map(dev.primordia.core.civ.Town::leader).orElse(null);
        return who == null ? null : FakePlayerFactory.get(level, new com.mojang.authlib.GameProfile(who, "[Crew]"));
    }

    /** Whether it may work here at all: nobody's land or its keeper's, that the hand may change, and no ground of a siege. */
    static boolean free(ServerLevel level, VehicleEntity v, ServerPlayer hand, BlockPos at) {
        if (hand.isSpectator() || !hand.mayBuild() || !level.isLoaded(at)) return false;
        GlobalPos here = GlobalPos.of(level.dimension(), at);
        boolean own = v.keeper() != null ? Owners.free(level.getServer(), v.keeper(), here) : Claims.ownerAt(level.getServer(), level.dimension(), at).isEmpty();
        return own && Claims.may(hand, level.dimension(), at, ClaimAction.BREAK) && Claims.may(hand, level.dimension(), at, ClaimAction.PLACE)
                && level.mayInteract(hand, at) && !dev.primordia.neoforge.civ.war.SiegeGround.locked(level, at);
    }

    /** Whether other mods, and the game, let the hand break this. */
    private static boolean breaks(ServerLevel level, ServerPlayer hand, BlockPos at, BlockState b) {
        return !CommonHooks.fireBlockBreak(level, hand.gameMode.getGameModeForPlayer(), hand, at, b).isCanceled();
    }

    /** Puts a block as the hand would, and takes it back if anything says no. */
    private static boolean places(ServerLevel level, ServerPlayer hand, BlockPos at, BlockState b) {
        BlockSnapshot was = BlockSnapshot.create(level.dimension(), level, at);
        level.setBlock(at, b, 3);
        if (!EventHooks.onBlockPlace(hand, was, Direction.UP)) return true;
        was.restore(3);
        return false;
    }

    private static void refused(VehicleEntity v, @Nullable ServerPlayer p) {
        say(v, p, Notify.Tone.DANGER, "civ.work.land");
    }

    /** Tells the driver, but not over and over. */
    private static void say(VehicleEntity v, @Nullable ServerPlayer p, Notify.Tone tone, String key, Object... args) {
        if (p == null || v.tickCount - v.saidAt < SAY_EVERY && v.tickCount >= v.saidAt) return;
        v.saidAt = v.tickCount;
        Notify.bar(p, tone, key, args);
    }

    // ---- the hold ---------------------------------------------------------------------------------------------------

    /** Whether all of this fits in the hold together. */
    static boolean fits(VehicleEntity v, List<ItemStack> in) {
        int free = 0;
        List<ItemStack> has = new ArrayList<>();
        for (int i = 0; i < v.holdSlots(); i++) {
            ItemStack s = v.hold().getItem(i);
            if (s.isEmpty()) free++;
            else if (s.getCount() < s.getMaxStackSize()) has.add(s.copy());
        }
        for (ItemStack add : in) {
            int left = add.getCount();
            for (ItemStack s : has) if (left > 0 && ItemStack.isSameItemSameComponents(s, add)) {
                int n = Math.min(left, s.getMaxStackSize() - s.getCount());
                s.grow(n);
                left -= n;
            }
            while (left > 0) {
                if (free-- <= 0) return false;
                int n = Math.min(left, add.getMaxStackSize());
                has.add(add.copyWithCount(n));
                left -= n;
            }
        }
        return true;
    }

    /** The hold is full: it stops, and says so to the driver, or to its keepers where a crew has it. */
    private static void full(ServerLevel level, VehicleEntity v, @Nullable ServerPlayer p) {
        boolean was = v.workOn;
        v.workOn = false;
        if (p != null) say(v, p, Notify.Tone.DANGER, "civ.work.full");
        else if (was && v.keeper() != null) Owners.tell(level.getServer(), v.keeper(), "civ.work.full_crew", v.design().name());
    }

    // ---- the fields -------------------------------------------------------------------------------------------------

    /** The height a vehicle's field is looked for from: farmland is a little lower than a block. */
    private static int foot(VehicleEntity v) {
        return (int) Math.floor(v.getY() + 0.3);
    }

    private static void reap(ServerLevel level, VehicleEntity v, @Nullable ServerPlayer p) {
        ServerPlayer hand = hand(level, v, p);
        if (hand == null || !allowed(Work.REAP)) return;
        for (Work.Column c : Work.strip(v.getX(), v.getZ(), v.getYRot(), v.length()[1] + 0.6))
            for (int up = 1; up >= -1; up--) {
                BlockPos at = new BlockPos(c.x(), foot(v) + up, c.z());
                BlockState b = level.getBlockState(at);
                if (!(b.getBlock() instanceof CropBlock crop) || !crop.isMaxAge(b)) continue;
                if (!free(level, v, hand, at)) {
                    refused(v, p);
                    return;
                }
                List<ItemStack> got = new ArrayList<>(Block.getDrops(b, level, at, null, hand, new ItemStack(Items.IRON_HOE)));
                ItemStack seed = crop.getCloneItemStack(level, at, b);
                // One seed goes back into the ground, from what was cut or else from the hold.
                boolean kept = got.stream().filter(s -> s.is(seed.getItem())).findFirst().map(s -> {
                    s.shrink(1);
                    return true;
                }).orElse(false);
                got.removeIf(ItemStack::isEmpty);
                if (!fits(v, got)) {
                    full(level, v, p);
                    return;
                }
                if (!breaks(level, hand, at, b)) {
                    refused(v, p);
                    return;
                }
                got.forEach(s -> Boring.put(v, s));
                int slot = kept ? -1 : Boring.find(v, s -> s.is(seed.getItem()));
                level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, at, Block.getId(b));
                level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
                if ((kept || slot >= 0) && places(level, hand, at, crop.getStateForAge(0))) {
                    if (slot >= 0) v.hold().removeItem(slot, 1);
                } else if (kept) Boring.put(v, seed.copyWithCount(1));
            }
    }

    private static boolean seed(ItemStack s) {
        return s.getItem() instanceof BlockItem i && i.getBlock() instanceof CropBlock;
    }

    private static void sow(ServerLevel level, VehicleEntity v, @Nullable ServerPlayer p) {
        ServerPlayer hand = hand(level, v, p);
        if (hand == null || !allowed(Work.SOW)) return;
        for (Work.Column c : Work.strip(v.getX(), v.getZ(), v.getYRot(), v.length()[0] - 0.6))
            for (int up = 1; up >= -1; up--) {
                BlockPos at = new BlockPos(c.x(), foot(v) + up, c.z()), under = at.below();
                BlockState over = level.getBlockState(at), ground = level.getBlockState(under);
                if (!over.isAir() && !(over.canBeReplaced() && over.getFluidState().isEmpty())) continue;
                boolean farm = ground.is(Blocks.FARMLAND);
                if (!farm && !tillable(ground) || level.getRawBrightness(at, 0) < 8) continue;
                int slot = Boring.find(v, Works::seed);
                if (slot < 0) {
                    say(v, p, Notify.Tone.HINT, "civ.work.no_seeds");
                    return;
                }
                if (!free(level, v, hand, at)) {
                    refused(v, p);
                    return;
                }
                if (!over.isAir()) {
                    if (!breaks(level, hand, at, over)) continue;
                    level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
                }
                if (!farm) {
                    BlockState tilled = tilled(level, hand, under, ground);
                    if (tilled == null || !tilled.is(Blocks.FARMLAND) || !places(level, hand, under, tilled)) continue;
                    level.playSound(null, under, SoundEvents.HOE_TILL, SoundSource.BLOCKS, 0.6f, 1f);
                }
                BlockState crop = ((BlockItem) v.hold().getItem(slot).getItem()).getBlock().defaultBlockState();
                if (!crop.canSurvive(level, at) || !places(level, hand, at, crop)) continue;
                v.hold().removeItem(slot, 1);
                level.playSound(null, at, SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 0.6f, 1f);
            }
    }

    /** What a hoe makes of this ground, or null. */
    @Nullable
    private static BlockState tilled(ServerLevel level, ServerPlayer hand, BlockPos at, BlockState ground) {
        return ground.getToolModifiedState(new UseOnContext(level, hand, InteractionHand.MAIN_HAND, new ItemStack(Items.IRON_HOE), new BlockHitResult(at.getCenter().add(0, 0.5, 0), Direction.UP, at, false)),
                ItemAbilities.HOE_TILL, true);
    }

    /** Whether a hoe makes farmland of it once the plants are off it. A path is left alone: people walk there. */
    private static boolean tillable(BlockState ground) {
        return ground.is(Blocks.GRASS_BLOCK) || ground.is(Blocks.DIRT);
    }

    // ---- the saw ----------------------------------------------------------------------------------------------------

    /** A tree: its logs, and the leaves that hang on them and on no other. */
    public record Tree(List<BlockPos> logs, List<BlockPos> leaves) {}

    /** What stands between a stand of logs and being a tree. */
    public enum Stand { TREE, /** Part of something built. */ BUILT, BIG }

    private static void saw(ServerLevel level, VehicleEntity v, @Nullable ServerPlayer p) {
        ServerPlayer hand = hand(level, v, p);
        if (hand == null || !allowed(Work.SAW)) return;
        if (v.sawn == 0 && v.tickCount % 5 != 0) return;
        BlockPos log = ahead(level, v);
        if (log == null) {
            v.sawn = 0;
            return;
        }
        if (v.sawn == 0 || v.sawn % 20 == 0) {
            Tree t = new Tree(new ArrayList<>(), new ArrayList<>());
            Stand is = tree(level, log, t);
            if (is != Stand.TREE) {
                v.sawn = 0;
                say(v, p, Notify.Tone.HINT, is == Stand.BIG ? "civ.work.big_tree" : "civ.work.no_tree");
                return;
            }
            v.sawFor = Work.sawTicks(t.logs().size());
        }
        if (v.sawn % 10 == 0) {
            BlockState b = level.getBlockState(log);
            level.playSound(null, log, b.getSoundType().getHitSound(), SoundSource.BLOCKS, 0.9f, 0.7f);
            level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, b), log.getX() + 0.5, log.getY() + 0.4, log.getZ() + 0.5, 10, 0.4, 0.2, 0.4, 0.05);
        }
        if (++v.sawn < v.sawFor) return;
        v.sawn = 0;
        fell(level, v, p, hand, log, false);
    }

    /** A heavy vehicle at speed snaps a thin tree, where a saw might work: its wood falls where it stood. */
    static void snap(ServerLevel level, VehicleEntity v) {
        if (!allowed(Work.SAW) || v.knockedOut() || Math.hypot(v.getX() - v.xo, v.getZ() - v.zo) * 20 < dev.primordia.core.civ.vehicle.Terrain.SNAPS_AT) return;
        ServerPlayer p = v.getControllingPassenger() instanceof ServerPlayer x ? x : null, hand = p == null && v.driver() == null ? null : hand(level, v, p);
        BlockPos log = hand == null ? null : ahead(level, v);
        if (log == null) return;
        Tree t = new Tree(new ArrayList<>(), new ArrayList<>());
        if (tree(level, log, t) == Stand.TREE && t.logs().size() <= dev.primordia.core.civ.vehicle.Terrain.THIN && t.logs().stream().allMatch(at -> free(level, v, hand, at))) fell(level, v, p, hand, log, true);
    }

    /** The log its blade is against, or null. */
    @Nullable
    private static BlockPos ahead(ServerLevel level, VehicleEntity v) {
        for (double far = 0.4; far <= 1.6; far += 0.6)
            for (Work.Column c : Work.strip(v.getX(), v.getZ(), v.getYRot(), v.length()[1] + far))
                for (int up = 0; up <= 2; up++) {
                    BlockPos at = new BlockPos(c.x(), foot(v) + up, c.z());
                    if (level.getBlockState(at).is(BlockTags.LOGS)) return at;
                }
        return null;
    }

    /** What stands by the logs of a house and by no tree. */
    public static boolean built(BlockState b) {
        return b.is(BlockTags.PLANKS) || b.is(BlockTags.STAIRS) || b.is(BlockTags.SLABS) || b.is(BlockTags.WALLS) || b.is(BlockTags.FENCES) || b.is(BlockTags.DOORS) || b.is(BlockTags.TRAPDOORS)
                || b.is(BlockTags.WOOL) || b.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_BLOCKS) || b.is(net.neoforged.neoforge.common.Tags.Blocks.GLASS_PANES) || b.hasBlockEntity()
                && !b.is(BlockTags.BEEHIVES);
    }

    /** Finds the tree a log is of. A house's logs are no tree: they have boards or the like by them, or no leaves of their own. */
    public static Stand tree(ServerLevel level, BlockPos from, Tree out) {
        Set<BlockPos> logs = new LinkedHashSet<>();
        Map<BlockPos, Integer> leaves = new HashMap<>();
        Deque<BlockPos> next = new ArrayDeque<>(List.of(from));
        logs.add(from);
        boolean rooted = false;
        while (!next.isEmpty()) {
            BlockPos at = next.poll();
            rooted |= level.getBlockState(at.below()).is(BlockTags.DIRT);
            for (Direction d : Direction.values()) {
                BlockState b = level.getBlockState(at.relative(d));
                if (built(b)) return Stand.BUILT;
            }
            for (BlockPos n : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
                if (logs.contains(n) || Math.abs(n.getX() - from.getX()) > Work.TREE_REACH || Math.abs(n.getZ() - from.getZ()) > Work.TREE_REACH || !level.getBlockState(n).is(BlockTags.LOGS)) continue;
                if (logs.size() >= Work.MOST_LOGS) return Stand.BIG;
                BlockPos k = n.immutable();
                logs.add(k);
                next.add(k);
            }
        }
        // Leaves know how far they are from a log, so each of its own is one further out than the last.
        for (BlockPos at : logs) next.add(at);
        while (!next.isEmpty()) {
            BlockPos at = next.poll();
            int far = leaves.getOrDefault(at, 0);
            for (Direction d : Direction.values()) {
                BlockPos n = at.relative(d);
                BlockState b = level.getBlockState(n);
                if (leaves.containsKey(n) || !(b.getBlock() instanceof LeavesBlock) || b.getValue(LeavesBlock.PERSISTENT) || b.getValue(LeavesBlock.DISTANCE) != far + 1 && !(far == 0 && b.getValue(LeavesBlock.DISTANCE) == 7)) continue;
                leaves.put(n, far + 1);
                next.add(n);
            }
        }
        if (!rooted || leaves.size() < Work.LEAST_LEAVES) return Stand.BUILT;
        out.logs().addAll(logs);
        out.leaves().addAll(leaves.keySet());
        return Stand.TREE;
    }

    private static void fell(ServerLevel level, VehicleEntity v, @Nullable ServerPlayer p, ServerPlayer hand, BlockPos log, boolean snaps) {
        Tree t = new Tree(new ArrayList<>(), new ArrayList<>());
        if (tree(level, log, t) != Stand.TREE) return;
        List<ItemStack> got = new ArrayList<>();
        ItemStack axe = new ItemStack(Items.IRON_AXE);
        for (BlockPos at : t.logs()) {
            if (!free(level, v, hand, at)) {
                refused(v, p);
                return;
            }
            for (ItemStack s : Block.getDrops(level.getBlockState(at), level, at, null, hand, axe)) merge(got, s);
        }
        if (!snaps && !fits(v, got)) {
            full(level, v, p);
            return;
        }
        for (BlockPos at : t.logs()) if (!breaks(level, hand, at, level.getBlockState(at))) {
            refused(v, p);
            return;
        }
        int foot = t.logs().stream().mapToInt(BlockPos::getY).min().orElseThrow();
        List<BlockPos> stumps = t.logs().stream().filter(at -> at.getY() == foot && level.getBlockState(at.below()).is(BlockTags.DIRT)).toList();
        BlockState wood = level.getBlockState(log);
        List<ItemStack> small = new ArrayList<>();
        for (BlockPos at : t.leaves()) if (free(level, v, hand, at)) {
            BlockState b = level.getBlockState(at);
            for (ItemStack s : Block.getDrops(b, level, at, null, hand, ItemStack.EMPTY)) merge(small, s);
            if (at.getY() % 2 == 0) level.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, at, Block.getId(b));
            level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        }
        for (BlockPos at : t.logs()) level.setBlock(at, Blocks.AIR.defaultBlockState(), 3);
        level.playSound(null, log, SoundEvents.WOOD_BREAK, SoundSource.BLOCKS, 1.4f, 0.6f);
        level.playSound(null, log.above(4), SoundEvents.AZALEA_LEAVES_BREAK, SoundSource.BLOCKS, 1.6f, 0.7f);
        if (snaps) {
            for (List<ItemStack> all : List.of(got, small)) for (ItemStack s : all) Block.popResource(level, log, s);
            return;
        }
        got.forEach(s -> Boring.put(v, s));
        for (ItemStack s : small) {
            ItemStack left = Boring.put(v, s);
            if (!left.isEmpty()) Block.popResource(level, log, left);
        }
        int slot = sapling(v, wood);
        for (int i = 0; slot >= 0 && i < Math.min(4, stumps.size()); i++) {
            BlockState young = ((BlockItem) v.hold().getItem(slot).getItem()).getBlock().defaultBlockState();
            if (!young.canSurvive(level, stumps.get(i)) || !places(level, hand, stumps.get(i), young)) continue;
            v.hold().removeItem(slot, 1);
            slot = sapling(v, wood);
        }
        say(v, p, Notify.Tone.NOTE, "civ.work.felled", got.stream().mapToInt(ItemStack::getCount).sum());
    }

    private static void merge(List<ItemStack> into, ItemStack s) {
        for (ItemStack x : into) if (ItemStack.isSameItemSameComponents(x, s)) {
            x.grow(s.getCount());
            return;
        }
        into.add(s.copy());
    }

    /** The saplings in the hold to plant after such a log: of its own kind, or else any. */
    private static int sapling(VehicleEntity v, BlockState log) {
        String kind = BuiltInRegistries.BLOCK.getKey(log.getBlock()).getPath().replaceFirst("^stripped_", "").replaceFirst("_(log|wood)$", "");
        int same = Boring.find(v, s -> s.is(ItemTags.SAPLINGS) && s.getItem() instanceof BlockItem && BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().startsWith(kind));
        return same >= 0 ? same : Boring.find(v, s -> s.is(ItemTags.SAPLINGS) && s.getItem() instanceof BlockItem);
    }

    // ---- the road ---------------------------------------------------------------------------------------------------

    /** What a road is laid of: whole blocks that wheels run full speed on. Boards are kept for the gaps. */
    private static boolean paving(ItemStack s) {
        if (!(s.getItem() instanceof BlockItem i)) return false;
        BlockState b = i.getBlock().defaultBlockState();
        return b.is(Vehicles.ROAD) && !b.is(BlockTags.PLANKS) && b.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    private static boolean board(ItemStack s) {
        return s.is(ItemTags.PLANKS) && s.getItem() instanceof BlockItem;
    }

    /**
     * Lays the road before its wheels come to it. It follows the ground up and down a block, and changes only natural ground: a path, a field
     * or anything built stays as it is. Where the ground falls away or there is water it lays planks, if there is ground again within {@link Work#GAP}.
     */
    private static void pave(ServerLevel level, VehicleEntity v, @Nullable ServerPlayer p) {
        ServerPlayer hand = hand(level, v, p);
        if (hand == null || !allowed(Work.PAVE) || !v.onGround() || v.isInWater()) return;
        Set<BlockPos> bare = new LinkedHashSet<>();
        boolean gap = false;
        for (double far : Work.LAYS) {
            double ahead = v.length()[1] + far;
            Work.Column mid = Work.strip(v.getX(), v.getZ(), v.getYRot(), ahead).get(2);
            if (ground(level, new BlockPos(mid.x(), foot(v), mid.z())) != null) {
                for (Work.Column c : Work.strip(v.getX(), v.getZ(), v.getYRot(), ahead)) {
                    BlockPos at = ground(level, new BlockPos(c.x(), foot(v), c.z()));
                    if (at != null && !gap) bare.add(at);
                }
                continue;
            }
            if (!spans(level, v, ahead)) {
                if (hangs(level, v, ahead)) say(v, p, Notify.Tone.HINT, "civ.work.wide_gap");
                break;
            }
            gap = true;
            for (Work.Column c : Work.strip(v.getX(), v.getZ(), v.getYRot(), ahead)) {
                BlockPos at = new BlockPos(c.x(), foot(v) - 1, c.z());
                if (!open(level.getBlockState(at))) continue;
                if (!lay(level, v, p, hand, at, Works::board, "civ.work.no_planks")) return;
            }
        }
        for (BlockPos at : bare) {
            BlockState b = level.getBlockState(at);
            if (b.is(Vehicles.ROAD) || !dev.primordia.neoforge.home.SpiceRoots.gives(b) || b.is(net.neoforged.neoforge.common.Tags.Blocks.ORES) || !dev.primordia.neoforge.home.SpiceRoots.gives(level.getBlockState(at.above()))) continue;
            if (!lay(level, v, p, hand, at, Works::paving, "civ.work.no_road")) return;
        }
    }

    /** Whether something can be laid in a block's place without breaking it: air, water, or a wild plant. */
    private static boolean open(BlockState b) {
        return b.isAir() || b.canBeReplaced() || b.is(Blocks.SNOW) || b.getBlock() instanceof net.minecraft.world.level.block.LiquidBlock;
    }

    /** The ground in a column about as high as the vehicle stands, with nothing on it but plants, or null. */
    @Nullable
    private static BlockPos ground(ServerLevel level, BlockPos foot) {
        for (int up = 0; up >= -2; up--) {
            BlockPos at = foot.above(up);
            BlockState b = level.getBlockState(at);
            if (open(b) || b.getCollisionShape(level, at).isEmpty()) {
                if (b.getFluidState().isEmpty()) continue;
                return null;
            }
            BlockState over = level.getBlockState(at.above());
            return open(over) && over.getFluidState().isEmpty() || over.getCollisionShape(level, at.above()).isEmpty() && over.getFluidState().isEmpty() ? at : null;
        }
        return null;
    }

    /** Whether the ground here is further down than a step, or water. */
    private static boolean hangs(ServerLevel level, VehicleEntity v, double ahead) {
        Work.Column c = Work.strip(v.getX(), v.getZ(), v.getYRot(), ahead).get(2);
        return open(level.getBlockState(new BlockPos(c.x(), foot(v), c.z()))) && open(level.getBlockState(new BlockPos(c.x(), foot(v) - 1, c.z())));
    }

    /** Whether a gap that begins so far ahead ends again within reach, on ground as high as the vehicle stands. */
    private static boolean spans(ServerLevel level, VehicleEntity v, double ahead) {
        if (!hangs(level, v, ahead)) return false;
        double from = ahead; // its front may be out over the edge by now
        while (ahead - from <= Work.GAP && hangs(level, v, from - 0.5)) from -= 0.5;
        for (double d = ahead; d <= from + Work.GAP + 0.01; d += 0.5) {
            Work.Column c = Work.strip(v.getX(), v.getZ(), v.getYRot(), d).get(2);
            BlockPos at = new BlockPos(c.x(), foot(v), c.z());
            if (!level.isLoaded(at)) return false;
            if (open(level.getBlockState(at)) && !open(level.getBlockState(at.below()))) return true;
            if (!open(level.getBlockState(at)) && !level.getBlockState(at).getCollisionShape(level, at).isEmpty()) return open(level.getBlockState(at.above()));
        }
        return false;
    }

    /** Lays one block from the hold, and takes what was dug for it aboard where there is room. False when it has to stop. */
    private static boolean lay(ServerLevel level, VehicleEntity v, @Nullable ServerPlayer p, ServerPlayer hand, BlockPos at, java.util.function.Predicate<ItemStack> of, String none) {
        int slot = Boring.find(v, s -> of.test(s) && !(((BlockItem) s.getItem()).getBlock() instanceof net.minecraft.world.level.block.FallingBlock && net.minecraft.world.level.block.FallingBlock.isFree(level.getBlockState(at.below()))));
        if (slot < 0) {
            say(v, p, Notify.Tone.HINT, none);
            return false;
        }
        if (!free(level, v, hand, at)) {
            refused(v, p);
            return false;
        }
        BlockState was = level.getBlockState(at), over = level.getBlockState(at.above());
        boolean solid = !open(was), plant = solid && !over.isAir();
        if (solid && !breaks(level, hand, at, was) || plant && !breaks(level, hand, at.above(), over)) {
            refused(v, p);
            return false;
        }
        List<ItemStack> dug = solid ? Block.getDrops(was, level, at, null, hand, new ItemStack(Items.IRON_SHOVEL)) : List.of();
        BlockState road = ((BlockItem) v.hold().getItem(slot).getItem()).getBlock().defaultBlockState();
        if (plant) level.destroyBlock(at.above(), true, hand);
        if (!places(level, hand, at, road)) {
            refused(v, p);
            return false;
        }
        v.hold().removeItem(slot, 1);
        dug.forEach(s -> Boring.put(v, s));
        level.playSound(null, at, road.getSoundType(level, at, hand).getPlaceSound(), SoundSource.BLOCKS, 0.7f, 0.9f);
        return true;
    }

    // ---- the net ----------------------------------------------------------------------------------------------------

    private static void trawl(ServerLevel level, VehicleEntity v, @Nullable ServerPlayer p) {
        double went = Math.hypot(v.getX() - v.workedX, v.getZ() - v.workedZ);
        v.workedX = v.getX();
        v.workedZ = v.getZ();
        if (!allowed(Work.TRAWL) || went > Work.MOST_HAUL * 2 || !v.isInWater() || !level.getFluidState(v.blockPosition().below()).is(net.minecraft.tags.FluidTags.WATER)) return;
        v.trawled += Math.min(went, Work.MOST_HAUL);
        if (v.trawled < Work.A_CATCH) return;
        v.trawled = 0;
        ServerPlayer hand = hand(level, v, p);
        if (hand == null || !free(level, v, hand, v.blockPosition())) return;
        for (ItemStack s : haul(level, v.position())) {
            if (!fits(v, List.of(s))) {
                say(v, p, Notify.Tone.DANGER, "civ.work.full");
                return;
            }
            Boring.put(v, s);
            say(v, p, Notify.Tone.NOTE, "civ.work.caught", s.getHoverName());
            level.playSound(null, v.blockPosition(), SoundEvents.FISHING_BOBBER_SPLASH, SoundSource.NEUTRAL, 0.6f, 0.8f);
        }
    }

    /** What a net takes in: fish, and never the treasure or the junk a line can bring up. */
    private static List<ItemStack> haul(ServerLevel level, Vec3 at) {
        LootParams with = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, at).withParameter(LootContextParams.TOOL, new ItemStack(Items.FISHING_ROD)).create(LootContextParamSets.FISHING);
        return level.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.FISHING_FISH).getRandomItems(with);
    }

    // ---- tests ------------------------------------------------------------------------------------------------------

    /** Works one strip where it stands. */
    public static void forTestsStrip(ServerLevel level, VehicleEntity v, ServerPlayer p) {
        v.workOn = true;
        if (v.works().contains(Work.REAP)) reap(level, v, p);
        if (v.works().contains(Work.SOW)) sow(level, v, p);
        if (v.works().contains(Work.PAVE)) pave(level, v, p);
    }

    /** Saws right through what it stands against; whether it stood against a log. */
    public static boolean forTestsSaw(ServerLevel level, VehicleEntity v, ServerPlayer p) {
        BlockPos log = ahead(level, v);
        if (log != null) fell(level, v, p, p, log, false);
        return log != null;
    }

    /** Draws the net all but the last bit of the way to a catch. */
    public static void forTestsHaul(VehicleEntity v) {
        v.trawled = Work.A_CATCH - 0.2;
    }

    public static boolean forTestsOn(VehicleEntity v) {
        return v.workOn;
    }
}
