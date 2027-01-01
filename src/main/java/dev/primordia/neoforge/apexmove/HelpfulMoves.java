package dev.primordia.neoforge.apexmove;

import dev.primordia.core.claim.ClaimAction;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.civ.war.SiegeGround;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.entity.CompanionRecall;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.ApexFxPayload;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.TribeGoals;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.CommonHooks;
import net.neoforged.neoforge.common.Tags;

import javax.annotation.Nullable;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/** What an apex's move does for whoever befriended it ({@link ApexPowers}): Long Tongue, Ram, Slates and Anchor. */
public final class HelpfulMoves {
    private HelpfulMoves() {}

    static boolean use(ServerPlayer p, ApexMove m) {
        return switch (m) {
            case LONG_TONGUE -> tongue(p);
            case RAM -> ram(p);
            case SLATES -> {
                ApexPowers.begin(new Slates(p), 30);
                ApexPowers.cry(p, PrimordiaSounds.APEX_SCREE_SLATES.get(), 1.2f, 1);
                Notify.bar(p, Notify.Tone.NEWS, "apex_move.slates", ApexMove.SLATES_LASTS / 20);
                yield true;
            }
            case ANCHOR -> drop(p);
            case MOW, FELL, PRIDE_CALL -> HomeMoves.use(p, m);
            case CLAMP, SNOW_RAMP, VINE -> FarMoves.use(p, m);
            case CLICK, BUBBLE, GRASP -> DeepMoves.use(p, m);
            default -> false;
        };
    }

    /** Whether they could break this block by hand, as far as whose land it is goes. */
    public static boolean may(ServerPlayer p, BlockPos b) {
        return p.mayBuild() && p.level().mayInteract(p, b) && Claims.may(p, p.level().dimension(), b, ClaimAction.BREAK) && !SiegeGround.locked(p.level(), b);
    }

    // ---- Long Tongue ------------------------------------------------------------------------------------------------------

    private static boolean tongue(ServerPlayer p) {
        ServerLevel level = p.serverLevel();
        Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(ApexMove.TONGUE_REACH));
        BlockHitResult wall = level.clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
        end = wall.getLocation();
        var fish = ProjectileUtil.getEntityHitResult(level, p, eye, end, p.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.5),
                e -> e instanceof AbstractFish f && f.isAlive() && f.isInWater() && !f.hasCustomName() && item(f) != Items.AIR && Claims.may(p, level.dimension(), f.blockPosition(), ClaimAction.HURT_ANIMALS), 0.5f);
        if (fish != null) {
            Vec3 at = fish.getEntity().position();
            ItemStack caught = new ItemStack(item((AbstractFish) fish.getEntity()));
            fish.getEntity().discard();
            return reel(p, List.of(at), List.of(caught));
        }
        BlockHitResult first = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
        Vec3 spot = null;
        for (double far = 0; far <= eye.distanceTo(end) + 0.25 && spot == null; far += 0.5) { // the first things on the way, or those round where it ends
            Vec3 at = eye.add(p.getLookAngle().scale(far));
            if (!lying(p, at, 0.8).isEmpty()) spot = at;
        }
        if (spot == null) spot = end;
        List<ItemEntity> items = lying(p, spot, ApexMove.TONGUE_ROUND);
        if (!items.isEmpty()) return reel(p, items);
        if (first.getType() == HitResult.Type.BLOCK) {
            BlockPos b = first.getBlockPos();
            List<ItemStack> picked = may(p, b) ? pick(p, level, b, level.getBlockState(b)) : null;
            if (picked != null) return reel(p, List.of(Vec3.atCenterOf(b)), picked);
        }
        BlockHitResult water = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(ApexMove.TONGUE_REACH)), ClipContext.Block.COLLIDER, ClipContext.Fluid.SOURCE_ONLY, p));
        if (water.getType() == HitResult.Type.BLOCK && open(level, water.getBlockPos()) && may(p, water.getBlockPos())) return reel(p, List.of(water.getLocation()), fished(level, water.getLocation()));
        return ApexPowers.refuse(p, "nothing_there", (int) ApexMove.TONGUE_REACH);
    }

    /** What a fish is as an item: the one with its own name, if there is one. */
    private static Item item(AbstractFish f) { return BuiltInRegistries.ITEM.get(BuiltInRegistries.ENTITY_TYPE.getKey(f.getType())); }

    /** What lies there for them to take, nearest first: nothing on land that keeps them out, and nothing kept for somebody else. */
    private static List<ItemEntity> lying(ServerPlayer p, Vec3 at, double round) {
        var all = new ArrayList<>(p.level().getEntitiesOfClass(ItemEntity.class, new AABB(at, at).inflate(round + 0.25),
                i -> i.isAlive() && !i.hasPickUpDelay() && (i.getTarget() == null || i.getTarget().equals(p.getUUID())) && i.position().distanceTo(at) <= round + 0.25 && may(p, i.blockPosition())));
        all.sort(Comparator.comparingDouble(i -> i.position().distanceToSqr(at)));
        return all.size() > ApexMove.TONGUE_STACKS ? all.subList(0, ApexMove.TONGUE_STACKS) : all;
    }

    /** A plant that picking gives something of now, and that grows again. */
    static boolean ripe(ServerLevel level, BlockPos b, BlockState s) {
        if (s.getBlock() instanceof CocoaBlock) return s.getValue(CocoaBlock.AGE) >= CocoaBlock.MAX_AGE;
        if (s.getBlock() instanceof NetherWartBlock) return s.getValue(NetherWartBlock.AGE) >= NetherWartBlock.MAX_AGE;
        boolean plant = s.getBlock() instanceof CropBlock || s.getBlock() instanceof SweetBerryBushBlock || CaveVines.hasGlowBerries(s) || s.is(net.minecraft.world.level.block.Blocks.MELON) || s.is(net.minecraft.world.level.block.Blocks.PUMPKIN);
        return plant && TribeGoals.harvestValue(level, b, s) > 0;
    }

    /** What picking this ripe plant by hand gives, picked; it stays and grows again. Null for anything else. */
    @Nullable
    static List<ItemStack> pick(ServerPlayer p, ServerLevel level, BlockPos b, BlockState s) {
        if (!ripe(level, b, s)) return null;
        boolean pod = s.getBlock() instanceof CocoaBlock, wart = s.getBlock() instanceof NetherWartBlock;
        List<ItemStack> out = new ArrayList<>(Block.getDrops(s, level, b, null, p, ItemStack.EMPTY));
        if (s.getBlock() instanceof CropBlock || pod || wart) { // one goes back into the ground
            Item seed = s.getBlock().getCloneItemStack(level, b, s).getItem();
            for (ItemStack i : out) if (i.is(seed)) {
                i.shrink(1);
                break;
            }
        }
        if (pod) level.setBlock(b, s.setValue(CocoaBlock.AGE, 0), Block.UPDATE_ALL);
        else if (wart) level.setBlock(b, s.setValue(NetherWartBlock.AGE, 0), Block.UPDATE_ALL);
        else TribeGoals.harvest(level, b, s, null);
        out.removeIf(ItemStack::isEmpty);
        return out;
    }

    /** Water of some breadth under the sky or a high roof, as a line needs. */
    private static boolean open(ServerLevel level, BlockPos b) {
        for (BlockPos q : BlockPos.betweenClosed(b.offset(-1, 0, -1), b.offset(1, 0, 1))) {
            var f = level.getFluidState(q);
            if (!f.is(FluidTags.WATER) || !f.isSource() || !level.getBlockState(q.above()).isAir()) return false;
        }
        return true;
    }

    /** Fish, and never the treasure or the junk a line can bring up. */
    private static List<ItemStack> fished(ServerLevel level, Vec3 at) {
        LootParams with = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, at).withParameter(LootContextParams.TOOL, new ItemStack(Items.FISHING_ROD)).create(LootContextParamSets.FISHING);
        return level.getServer().reloadableRegistries().getLootTable(BuiltInLootTables.FISHING_FISH).getRandomItems(with);
    }

    private static boolean reel(ServerPlayer p, List<Vec3> at, List<ItemStack> what) {
        List<ItemEntity> out = new ArrayList<>();
        for (ItemStack i : what) {
            ItemEntity e = new ItemEntity(p.level(), at.get(0).x, at.get(0).y, at.get(0).z, i, 0, 0, 0);
            e.setTarget(p.getUUID());
            p.level().addFreshEntity(e);
            out.add(e);
        }
        return reel(p, out);
    }

    private static boolean reel(ServerPlayer p, List<ItemEntity> items) {
        ApexPowers.begin(new Tongue(p, items), 30);
        ApexPowers.cry(p, PrimordiaSounds.APEX_MIRE_TONGUE.get(), 1.2f, 1.2f);
        return true;
    }

    private static final class Tongue extends ApexPowers.Run {
        private static final int OUT = 3;
        private final List<ItemEntity> items;
        private final List<Vec3> from = new ArrayList<>();
        private final Vec3 spot;

        Tongue(ServerPlayer p, List<ItemEntity> items) {
            super(p, ApexMove.LONG_TONGUE);
            this.items = items;
            for (ItemEntity i : items) from.add(i.position());
            spot = from.isEmpty() ? p.getEyePosition().add(p.getLookAngle().scale(3)) : from.get(0);
        }

        @Override
        boolean tick(ServerLevel level) {
            Vec3 mouth = FightingMoves.mouth(p);
            double back = Math.clamp((age - OUT) / (double) ApexMove.TONGUE_BACK, 0, 1);
            Vec3 way = spot.subtract(mouth).scale(1 - 0.95 * back);
            if (age % 2 == 1) ApexFxPayload.showHeld(level, ApexFx.TONGUE, Dye.MUD, p.getId(), -1, mouth, way.x, way.y, way.z, 1);
            for (int i = 0; i < items.size(); i++) {
                ItemEntity e = items.get(i);
                if (!e.isAlive() || age <= OUT) continue;
                Vec3 at = from.get(i).lerp(mouth, back);
                e.setDeltaMovement(Vec3.ZERO);
                e.setPos(at.x, at.y, at.z);
                e.hasImpulse = true;
                if (back < 1) continue;
                e.setNoPickUpDelay();
                e.playerTouch(p); // what there is no room for falls at their feet
            }
            return back < 1;
        }

        @Override
        void end() { for (ItemEntity e : items) if (e.isAlive()) e.setTarget(null); }
    }

    // ---- Ram ----------------------------------------------------------------------------------------------------------------

    /** Why it goes no further. */
    private enum Stop { HARD, ORE, LIQUID, KEEPS, LAND }

    private static final ItemStack PICKAXE = new ItemStack(Items.IRON_PICKAXE);

    private static boolean ram(ServerPlayer p) {
        if (p.getBbWidth() > ApexMove.RAM_MOST || p.getBbHeight() > ApexMove.RAM_MOST) return ApexPowers.refuse(p, "too_big", ApexMove.RAM_MOST);
        Ram r = new Ram(p);
        Stop no = r.stop(p.serverLevel(), r.ahead());
        if (no != null) return ApexPowers.refuse(p, "ram." + no.name().toLowerCase(java.util.Locale.ROOT));
        ApexPowers.begin(r, 18);
        ApexPowers.cry(p, PrimordiaSounds.APEX_RAVAGER_KICK.get(), 1.4f, 1);
        return true;
    }

    private static final class Ram extends ApexPowers.Run {
        private double yaw, gone;
        private Vec3 was;
        private int stuck;

        Ram(ServerPlayer p) {
            super(p, ApexMove.RAM);
            yaw = p.getYRot();
            was = p.position();
        }

        /** Every block their body needs open for the next step or two. */
        private Set<BlockPos> ahead() {
            double r = Math.max(0.49, p.getBbWidth() / 2 + 0.02), h = Math.max(1.95, p.getBbHeight() + 0.02), a = Math.toRadians(yaw);
            Set<BlockPos> out = new LinkedHashSet<>();
            for (double on = 0.5; on <= 1.5; on += 0.5) {
                double x = p.getX() - Math.sin(a) * on, z = p.getZ() + Math.cos(a) * on, y = p.getY() + 0.01;
                for (BlockPos b : BlockPos.betweenClosed(BlockPos.containing(x - r, y, z - r), BlockPos.containing(x + r, y + h, z + r))) out.add(b.immutable());
            }
            return out;
        }

        private static boolean open(ServerLevel level, BlockPos b) { return level.getBlockState(b).getCollisionShape(level, b).isEmpty(); }

        @Nullable
        private Stop stop(ServerLevel level, Set<BlockPos> ahead) {
            for (BlockPos b : ahead) {
                BlockState s = level.getBlockState(b);
                if (!s.getFluidState().isEmpty()) return Stop.LIQUID;
                if (open(level, b)) continue;
                if (s.hasBlockEntity()) return Stop.KEEPS;
                if (s.is(Tags.Blocks.ORES)) return Stop.ORE;
                if (s.getDestroySpeed(level, b) < 0 || s.requiresCorrectToolForDrops() && !PICKAXE.isCorrectToolForDrops(s)) return Stop.HARD;
                for (Direction d : Direction.values()) if (!level.getFluidState(b.relative(d)).isEmpty()) return Stop.LIQUID;
                if (!may(p, b)) return Stop.LAND;
            }
            return null;
        }

        @Override
        boolean tick(ServerLevel level) {
            double went = p.position().subtract(was).horizontalDistance();
            gone += went;
            was = p.position();
            stuck = age > 4 && went < 0.05 ? stuck + 1 : 0;
            if (gone >= ApexMove.RAM_FAR || stuck >= 5 || age > ApexMove.RAM_FAR / ApexMove.RAM_SPEED + 20) return false;
            yaw = ApexMove.steer(yaw, p.getYRot(), ApexMove.RAM_TURN);
            Set<BlockPos> ahead = ahead();
            Stop no = stop(level, ahead);
            if (no == null) for (BlockPos b : ahead) if (!open(level, b) && CommonHooks.fireBlockBreak(level, p.gameMode.getGameModeForPlayer(), p, b, level.getBlockState(b)).isCanceled()) no = Stop.LAND;
            if (no != null) {
                ApexPowers.refuse(p, "ram." + no.name().toLowerCase(java.util.Locale.ROOT));
                return false;
            }
            BlockState broke = null;
            for (BlockPos b : ahead) {
                if (open(level, b)) continue;
                broke = level.getBlockState(b);
                if (!p.hasInfiniteMaterials()) Block.dropResources(broke, level, b, null, p, PICKAXE);
                level.destroyBlock(b, false, p);
            }
            if (broke != null && age % 3 == 0) ApexPowers.show(level, ApexFx.BURST, p.position(), 1);
            ApexPowers.drive(p, yaw, ApexMove.RAM_SPEED);
            return true;
        }

        @Override
        void end() { ApexPowers.brake(p); }
    }

    // ---- Slates --------------------------------------------------------------------------------------------------------------

    static final class Slates extends ApexPowers.Run {
        private final ArrayDeque<BlockPos> vein = new ArrayDeque<>();
        private String ore = "";
        private boolean broke;

        Slates(ServerPlayer p) { super(p, ApexMove.SLATES); }

        private static String name(BlockState s) { return ApexMove.ore(BuiltInRegistries.BLOCK.getKey(s.getBlock()).toString()); }

        /** They broke a block themselves: the first ore, with the tool for it, brings its vein. */
        void broke(BlockPos at, BlockState s) {
            if (broke || !s.is(Tags.Blocks.ORES)) return;
            if (!p.hasInfiniteMaterials() && s.requiresCorrectToolForDrops() && !p.getMainHandItem().isCorrectToolForDrops(s)) {
                ApexPowers.refuse(p, "wrong_tool");
                return;
            }
            broke = true;
            ore = name(s);
            Set<BlockPos> seen = new HashSet<>(Set.of(at));
            ArrayDeque<BlockPos> next = new ArrayDeque<>(List.of(at));
            while (!next.isEmpty() && vein.size() < ApexMove.VEIN_MOST - 1) {
                BlockPos from = next.poll();
                for (BlockPos q : BlockPos.betweenClosed(from.offset(-1, -1, -1), from.offset(1, 1, 1))) {
                    if (vein.size() >= ApexMove.VEIN_MOST - 1) break;
                    BlockPos b = q.immutable();
                    if (!seen.add(b) || !b.closerThan(at, ApexMove.VEIN_FAR) || !name(p.level().getBlockState(b)).equals(ore)) continue;
                    next.add(b);
                    if (may(p, b)) vein.add(b);
                }
            }
            ApexPowers.pose(p, move, 30);
            ApexPowers.cry(p, PrimordiaSounds.APEX_SCREE_SLAM.get(), 1.2f, 1.2f);
        }

        @Override
        boolean tick(ServerLevel level) {
            if (!broke) return age < ApexMove.SLATES_LASTS;
            for (int i = 0; i < ApexMove.VEIN_EACH_TICK && !vein.isEmpty(); i++) {
                BlockPos b = vein.poll();
                BlockState s = level.getBlockState(b);
                if (!name(s).equals(ore)) continue;
                if (p.gameMode.destroyBlock(b)) level.levelEvent(2001, b, Block.getId(s));
            }
            return !vein.isEmpty();
        }
    }

    // ---- Anchor --------------------------------------------------------------------------------------------------------------

    private record Moored(ServerLevel level, Vec3 at, float yaw, int id, long until) {}

    private static final ServerScoped<Map<UUID, Moored>> ANCHORS = ServerScoped.perPlayer(HashMap::new); // memory-only by design: an anchor lies for ten minutes at most
    private static int made;

    static boolean anchored(ServerPlayer p) { return ANCHORS.get().containsKey(p.getUUID()); }

    private static boolean drop(ServerPlayer p) {
        if (!p.onGround()) return ApexPowers.refuse(p, "on_ground");
        ServerLevel level = p.serverLevel();
        Moored a = new Moored(level, p.position(), p.getYRot(), ++made, ApexPowers.now(p) + ApexMove.ANCHOR_LASTS);
        ANCHORS.get().put(p.getUUID(), a);
        shown(a, 1);
        ApexPowers.pose(p, ApexMove.ANCHOR, 30);
        ApexPowers.cry(p, PrimordiaSounds.APEX_WRECK_ANCHOR.get(), 1.3f, 1.1f);
        ApexPowers.show(level, ApexFx.BURST, p.position(), 1);
        Notify.bar(p, Notify.Tone.NEWS, "apex_move.anchor", ApexMove.ANCHOR_LASTS / 1200, (int) ApexMove.ANCHOR_FAR);
        ApexPowers.send(p);
        return true;
    }

    private static void shown(Moored a, int there) { ApexFxPayload.show(a.level, ApexFx.MOORED, Dye.STEEL, a.id, a.at, a.yaw, there); }

    static void anchorTick(ServerPlayer p) {
        Moored a = ANCHORS.get().get(p.getUUID());
        if (a == null) return;
        long left = a.until - ApexPowers.now(p);
        if (left <= 0) {
            dropped(p);
            ApexPowers.refuse(p, "anchor_gone");
        } else if (left % ApexFx.MOORED_EVERY == 0) shown(a, 1);
    }

    /** It is gone from where it lay, and the move rests. */
    static void dropped(ServerPlayer p) {
        Moored a = ANCHORS.get().remove(p.getUUID());
        if (a != null) shown(a, 0);
        ApexPowers.rest(p, ApexMove.ANCHOR);
    }

    static boolean haul(ServerPlayer p) {
        Moored a = ANCHORS.get().get(p.getUUID());
        if (a.level != p.level()) return ApexPowers.refuse(p, "other_world");
        if (p.position().distanceTo(a.at) > ApexMove.ANCHOR_FAR) return ApexPowers.refuse(p, "too_far", (int) p.position().distanceTo(a.at), (int) ApexMove.ANCHOR_FAR);
        if (!ApexPowers.calm(p)) return ApexPowers.refuse(p, "fighting", ApexMove.CALM / 20);
        a.level.getChunk(BlockPos.containing(a.at)); // it may have gone to sleep behind them
        Vec3 to = null;
        for (int up = 0; up <= 3 && to == null; up++) if (a.level.noCollision(p, p.getDimensions(p.getPose()).makeBoundingBox(a.at.add(0, up + 0.01, 0)))) to = a.at.add(0, up, 0);
        if (to == null) return ApexPowers.refuse(p, "buried");
        List<CreatureEntity> with = a.level.getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(ApexMove.ANCHOR_BRINGS),
                c -> c.isAlive() && !c.isPassenger() && c.distanceTo(p) <= ApexMove.ANCHOR_BRINGS && (c.isOwnedBy(p) && c.travelsWithOwner() || Ownership.allied(c, p) && TribeGoals.follows(c)));
        ApexPowers.show(a.level, ApexFx.BURST, p.position(), 1.2);
        p.teleportTo(a.level, to.x, to.y, to.z, p.getYRot(), p.getXRot());
        p.setDeltaMovement(Vec3.ZERO);
        p.hurtMarked = true;
        p.fallDistance = 0;
        for (CreatureEntity c : with) CompanionRecall.bring(c, a.level, BlockPos.containing(to));
        ApexPowers.show(a.level, ApexFx.BURST, to, 1.4);
        ApexPowers.pose(p, ApexMove.ANCHOR, 20);
        ApexPowers.cry(p, PrimordiaSounds.APEX_WRECK_ANCHOR.get(), 1.3f, 0.9f);
        dropped(p);
        return true;
    }
}
