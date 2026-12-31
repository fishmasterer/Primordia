package dev.primordia.neoforge.civ.vehicle;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.vehicle.VehiclePad;
import dev.primordia.core.civ.vehicle.VehiclePay;
import dev.primordia.core.sim.Resource;
import dev.primordia.neoforge.civ.TownClearing;
import dev.primordia.neoforge.civ.TownSavedData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.tribe.TribeHuts;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ChestBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.ChestType;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The pad before a Vehicle Workshop, in the world (docs/vehicles.md, "The pad"): what lies in its way, which vehicle stands
 * on it, the builders who clear it in a town, and what the chests beside it and the town's stockpile pay. Its shape is
 * {@link VehiclePad}. What only looks ({@link #survey}) works in a player's own game too.
 */
public final class Pads {
    private Pads() {}

    /** How deep a hole, and how far up a rise, the builders make level. */
    private static final int FILL = 3, RISE = 12;

    public static VehiclePad of(BlockPos workshop, Direction facing) {
        return new VehiclePad(workshop.getX(), workshop.getY(), workshop.getZ(), facing.getStepX(), facing.getStepZ());
    }

    /** The pad of a Workshop that stands here. */
    public static VehiclePad of(Level level, BlockPos workshop) {
        return of(workshop, facing(level, workshop));
    }

    static Direction facing(Level level, BlockPos workshop) {
        return level.getBlockState(workshop).getOptionalValue(VehicleWorkshopBlock.FACING).orElse(Direction.NORTH);
    }

    // ---- what is in the way -----------------------------------------------------------------------------------

    /**
     * How a pad lies: how high its floor is, what stands in its space, the columns with no ground near enough under them, and
     * whether it is over water.
     */
    public record Survey(double floor, List<BlockPos> inTheWay, List<BlockPos> holes, boolean water) {
        public boolean clear() {
            return inTheWay.isEmpty() && holes.isEmpty();
        }
    }

    private static double top(Level level, BlockPos at, BlockState s) {
        var shape = s.getCollisionShape(level, at);
        return shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
    }

    /** Looks over a pad: its ground may be a block higher or lower than the Workshop's foot, and one block uneven. */
    public static Survey survey(Level level, VehiclePad pad) {
        List<BlockPos> way = new ArrayList<>(), holes = new ArrayList<>();
        Map<BlockPos, Double> high = new LinkedHashMap<>();
        int wet = 0;
        for (VehiclePad.Column c : pad.columns()) {
            for (int up = VehiclePad.HIGH - 1; up > 0; up--) {
                BlockPos at = new BlockPos(c.x(), pad.y() + up, c.z());
                BlockState s = level.getBlockState(at);
                if (top(level, at, s) > 0 || !s.getFluidState().isEmpty()) way.add(at);
            }
            boolean found = false;
            for (int up = 0; up >= -2 && !found; up--) {
                BlockPos at = new BlockPos(c.x(), pad.y() + up, c.z());
                BlockState s = level.getBlockState(at);
                double top = top(level, at, s);
                boolean water = s.getFluidState().is(FluidTags.WATER);
                if (top == 0 && !water) {
                    if (s.getFluidState().isEmpty()) continue;
                    way.add(at); // lava
                    found = true;
                } else if (up == 0 && top > 0.5 && !Block.isShapeFullBlock(s.getCollisionShape(level, at))) {
                    way.add(at); // a fence, a chest or the like, and no ground
                    found = true;
                } else {
                    if (water) wet++;
                    high.put(at, at.getY() + (water ? 1 : top));
                    found = true;
                }
            }
            if (!found) holes.add(new BlockPos(c.x(), pad.y() - 1, c.z()));
        }
        double low = high.values().stream().mapToDouble(d -> d).min().orElse(pad.y()), floor = high.values().stream().mapToDouble(d -> d).max().orElse(pad.y());
        if (floor - low > 1.01) high.forEach((at, h) -> {
            if (h > pad.y() + 0.01) way.add(at);
            else if (h < pad.y() - 0.51) holes.add(at.above());
        });
        return new Survey(floor, way, holes, wet > VehiclePad.WIDE * VehiclePad.LONG / 2);
    }

    /** The town's vehicle, or whosever it is, that stands on a pad: the nearest to its middle. */
    @Nullable
    public static VehicleEntity on(Level level, VehiclePad pad) {
        return level.getEntitiesOfClass(VehicleEntity.class, box(pad), v -> v.isAlive() && !v.trial() && pad.holds(v.getX(), v.getY(), v.getZ()))
                .stream().min(Comparator.comparingDouble(v -> pad.from(v.getX(), v.getZ()))).orElse(null);
    }

    /** The whole space of a pad. */
    public static AABB box(VehiclePad pad) {
        VehiclePad.Column a = pad.at(1, -VehiclePad.WIDE / 2), b = pad.at(VehiclePad.LONG, VehiclePad.WIDE / 2);
        return new AABB(Math.min(a.x(), b.x()), pad.y() - 1, Math.min(a.z(), b.z()), Math.max(a.x(), b.x()) + 1, pad.y() + VehiclePad.HIGH, Math.max(a.z(), b.z()) + 1);
    }

    /** What keeps a vehicle from being set down on a pad: blocks, holes or another vehicle. */
    static Optional<MutableComponent> blocked(ServerLevel level, BlockPos workshop, @Nullable VehicleEntity but) {
        VehiclePad pad = of(level, workshop);
        VehicleEntity v = on(level, pad);
        if (v != null && v != but) return Optional.of(Notify.text("civ.vehicles.pad.vehicle", v.design().name()));
        if (level.getBlockEntity(workshop) instanceof VehicleWorkshopBlockEntity be && be.clearing()) return Optional.of(Notify.text("civ.vehicles.pad.clearing"));
        return Pads.says(level, survey(level, pad));
    }

    /** What a survey found in the way, in words. */
    static Optional<MutableComponent> says(Level level, Survey s) {
        if (!s.inTheWay().isEmpty()) {
            BlockPos at = s.inTheWay().get(0);
            var name = level.getBlockState(at).getBlock().getName();
            return Optional.of(s.inTheWay().size() == 1 ? Notify.text("civ.vehicles.pad.in_the_way", name) : Notify.text("civ.vehicles.pad.in_the_way_more", name, s.inTheWay().size() - 1));
        }
        return s.holes().isEmpty() ? Optional.empty() : Optional.of(Notify.text("civ.vehicles.pad.holes", s.holes().size()));
    }

    /** Where a vehicle stands on a pad: its middle, or over rails that run along it for one with wheels for them. */
    static Vec3 spot(Level level, VehiclePad pad, double floor, boolean rails) {
        VehiclePad.Column m = pad.middle();
        if (rails) for (int aside : new int[]{0, 1, -1, 2, -2}) {
            VehiclePad.Column c = pad.at(VehiclePad.LONG / 2 + 1, aside);
            for (int up = 1; up >= -1; up--)
                if (level.getBlockState(new BlockPos(c.x(), pad.y() + up, c.z())).is(BlockTags.RAILS)) return new Vec3(c.x() + 0.5, pad.y() + up + 0.01, c.z() + 0.5);
        }
        return new Vec3(m.x() + 0.5, floor, m.z() + 0.5);
    }

    /** Puts a vehicle on a Workshop's pad. False if there is no room for it there now. */
    static boolean park(ServerLevel to, BlockPos workshop, VehicleEntity v) {
        if (!(to.getBlockState(workshop).getBlock() instanceof VehicleWorkshopBlock) || blocked(to, workshop, v).isPresent()
                || to.getBlockEntity(workshop) instanceof VehicleWorkshopBlockEntity be && be.building().isPresent()) return false;
        VehiclePad pad = of(to, workshop);
        float yaw = facing(to, workshop).toYRot();
        v.setYRot(yaw);
        v.setYBodyRot(yaw);
        v.setYHeadRot(yaw);
        move(to, v, spot(to, pad, survey(to, pad).floor(), v.railCar()));
        return true;
    }

    /** A place to either side of a pad, for a vehicle that finds it taken. */
    static VehiclePad.Column beside(VehiclePad pad, VehicleEntity v) {
        int hash = v.getUUID().hashCode();
        return pad.at(2 + Math.floorMod(hash >> 1, 3) * 3, (hash & 1) == 0 ? 8 : -8);
    }

    static void move(ServerLevel to, VehicleEntity v, Vec3 at) {
        v.setDeltaMovement(Vec3.ZERO);
        if (to == v.level()) v.teleportTo(at.x, at.y, at.z);
        else v.changeDimension(new net.minecraft.world.level.portal.DimensionTransition(to, at, Vec3.ZERO, v.getYRot(), 0, net.minecraft.world.level.portal.DimensionTransition.DO_NOTHING));
    }

    // ---- the town's builders ----------------------------------------------------------------------------------

    /** Whether the town's builders can make a pad level here: all of it is the town's land, and only the land itself is in the way. */
    static boolean clearable(ServerLevel level, VehiclePad pad, Town t) {
        for (VehiclePad.Column c : pad.columns()) {
            BlockPos foot = new BlockPos(c.x(), pad.y(), c.z());
            if (!ours(level, foot, t)) return false;
            if (naturalAt(level, foot.above(RISE))) return false; // the side of a hill
            for (int up = 0; up < RISE; up++) if (level.getBlockEntity(foot.above(up)) != null || solid(level, foot.above(up)) && !(naturalAt(level, foot.above(up)) && wild(level, t, foot.above(up)))) return false;
            int down = 1;
            while (down <= FILL && !solid(level, foot.below(down)) && !level.getFluidState(foot.below(down)).is(FluidTags.WATER)) down++;
            if (down > FILL) return false;
        }
        return true;
    }

    private static boolean ours(ServerLevel level, BlockPos at, Town t) {
        return Claims.ownerAt(level.getServer(), level.dimension(), at).filter(new dev.primordia.core.claim.Claimant(dev.primordia.core.claim.Claimant.SETTLEMENT, t.id())::equals).isPresent();
    }

    private static boolean solid(Level level, BlockPos at) {
        return top(level, at, level.getBlockState(at)) > 0;
    }

    private static boolean naturalAt(Level level, BlockPos at) {
        BlockState s = level.getBlockState(at);
        return !s.isAir() && !level.getFluidState(at).is(FluidTags.LAVA) && land(s);
    }

    /** What the builders take off a pad: the land itself, and what the citizens grow and set out on it, as for any building of the town. */
    public static boolean land(BlockState s) {
        return RivalCityWorld.natural(s) || TribeHuts.clearable(s);
    }

    /** Whether this is water one block deep that stays, as in the channels of the citizens' fields. */
    private static boolean channel(Level level, BlockPos at) {
        return level.getBlockState(at).is(Blocks.WATER) && level.getFluidState(at).isSource() && solid(level, at.below());
    }

    /** Whether it is the water of a field, which would run onto a pad dug out beside it. */
    private static boolean irrigates(Level level, BlockPos at) {
        if (!channel(level, at)) return false;
        for (BlockPos b : BlockPos.betweenClosed(at.offset(-1, 0, -1), at.offset(1, 0, 1))) if (level.getBlockState(b).is(Blocks.FARMLAND)) return true;
        return false;
    }

    /** Whether a block, if it is a log, is part of a tree and not of somebody's wall. */
    private static boolean wild(ServerLevel level, Town t, BlockPos at) {
        return !level.getBlockState(at).is(BlockTags.LOGS) || TownClearing.isTree(level, t, at);
    }

    /**
     * The builders do the next column of a pad: they fell its tree, dig off what stands over its floor, fill what is missing
     * under it and lay a path. A field's channels are filled first, those that end at the pad's edge too. Whatever a player put there since is left. Returns whether there is more to do.
     */
    static boolean clearNext(ServerLevel level, VehiclePad pad, Town t) {
        for (int out = 0; out <= VehiclePad.LONG + 1; out++) for (int aside = -VehiclePad.WIDE / 2 - 1; aside <= VehiclePad.WIDE / 2 + 1; aside++) {
            VehiclePad.Column c = pad.at(out, aside);
            boolean on = out > 0 && out <= VehiclePad.LONG && Math.abs(aside) <= VehiclePad.WIDE / 2;
            for (int up = on ? -1 : 0; up < RISE; up++) {
                BlockPos at = new BlockPos(c.x(), pad.y() + up, c.z());
                if (!level.isLoaded(at) || !(on ? channel(level, at) : irrigates(level, at)) || !ours(level, at, t)) continue;
                level.setBlock(at, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
                return true;
            }
        }
        for (VehiclePad.Column c : pad.columns()) {
            BlockPos foot = new BlockPos(c.x(), pad.y(), c.z());
            if (!level.isLoaded(foot) || !ours(level, foot, t)) continue;
            boolean did = false;
            for (int up = RISE - 1; up >= 0; up--) {
                BlockPos at = foot.above(up);
                BlockState s = level.getBlockState(at);
                if (!naturalAt(level, at) || !s.getFluidState().isEmpty()) continue;
                if (s.is(BlockTags.LOGS)) {
                    did |= TownClearing.fellAt(level, t, at);
                    continue;
                }
                level.levelEvent(net.minecraft.world.level.block.LevelEvent.PARTICLES_DESTROY_BLOCK, at, Block.getId(s));
                level.setBlock(at, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                did = true;
            }
            for (int down = FILL; down > 0; down--) {
                BlockPos at = foot.below(down);
                if (solid(level, at) || !level.getFluidState(at).isEmpty() || !solid(level, at.below())) continue;
                level.setBlock(at, Blocks.DIRT.defaultBlockState(), Block.UPDATE_ALL);
                did = true;
            }
            BlockState under = level.getBlockState(foot.below());
            if ((under.is(BlockTags.DIRT) || under.is(Blocks.FARMLAND)) && !solid(level, foot)) {
                level.setBlock(foot.below(), Blocks.DIRT_PATH.defaultBlockState(), Block.UPDATE_ALL);
                did = true;
            }
            if (did) return true;
        }
        return false;
    }

    /** Has the builders do all of a pad at once, if they may (tests). */
    public static boolean forTestsClear(ServerLevel level, BlockPos workshop, Town t) {
        VehiclePad pad = of(level, workshop);
        if (!clearable(level, pad, t)) return false;
        for (int i = 0; i < 200; i++) if (!clearNext(level, pad, t)) return true;
        return false;
    }

    // ---- paying -----------------------------------------------------------------------------------------------

    /** The chests that touch a pad, on the Workshop's own land, the nearest to it first. */
    private static List<IItemHandler> chests(ServerLevel level, BlockPos workshop) {
        VehiclePad pad = of(level, workshop);
        var land = Claims.ownerAt(level.getServer(), level.dimension(), workshop); // a neighbour's chests are never touched
        AABB box = box(pad).inflate(1);
        List<BlockEntity> near = new ArrayList<>();
        for (int cx = (int) box.minX >> 4; cx <= (int) Math.floor(box.maxX) >> 4; cx++) for (int cz = (int) Math.floor(box.minZ) >> 4; cz <= (int) Math.floor(box.maxZ) >> 4; cz++) {
            if (!(level.getChunkSource().getChunkNow(cx, cz) instanceof LevelChunk c)) continue;
            for (BlockEntity be : c.getBlockEntities().values()) {
                BlockPos at = be.getBlockPos();
                if (pad.touches(at.getX(), at.getY(), at.getZ()) && Claims.ownerAt(level.getServer(), level.dimension(), at).equals(land)) near.add(be);
            }
        }
        near.sort(Comparator.<BlockEntity>comparingDouble(b -> b.getBlockPos().distSqr(workshop)).thenComparingLong(b -> b.getBlockPos().asLong()));
        List<IItemHandler> out = new ArrayList<>();
        java.util.Set<BlockPos> halves = new java.util.HashSet<>(); // of double chests, which either half opens whole
        for (BlockEntity be : near) {
            BlockState s = be.getBlockState();
            if (halves.contains(be.getBlockPos())) continue;
            if (s.getBlock() instanceof ChestBlock && s.getValue(ChestBlock.TYPE) != ChestType.SINGLE) halves.add(be.getBlockPos().relative(ChestBlock.getConnectedDirection(s)));
            IItemHandler h = level.getCapability(Capabilities.ItemHandler.BLOCK, be.getBlockPos(), be.getBlockState(), be, null);
            if (h != null && h.getSlots() >= CHEST) out.add(h);
        }
        return out;
    }

    /** The fewest slots of what counts as storage: a barrel's, not a furnace's. */
    private static final int CHEST = 27;

    /** Only plain items are taken: never one with a name, a spell or a wear on it. */
    private static boolean plain(ItemStack s, String key) {
        return s.isComponentsPatchEmpty() && Vehicles.matches(s, key);
    }

    private static int count(List<IItemHandler> chests, String key) {
        int n = 0;
        for (IItemHandler h : chests) for (int i = 0; i < h.getSlots(); i++) if (plain(h.getStackInSlot(i), key)) n += h.getStackInSlot(i).getCount();
        return n;
    }

    /** Puts things in the chests by a pad; what there is no room for comes back. */
    static List<ItemStack> store(ServerLevel level, BlockPos workshop, List<ItemStack> all) {
        AABB box = box(of(level, workshop)).inflate(1);
        for (int cx = (int) Math.floor(box.minX) >> 4; cx <= (int) Math.floor(box.maxX) >> 4; cx++) for (int cz = (int) Math.floor(box.minZ) >> 4; cz <= (int) Math.floor(box.maxZ) >> 4; cz++) level.getChunk(cx, cz);
        List<IItemHandler> chests = chests(level, workshop);
        List<ItemStack> over = new ArrayList<>();
        for (ItemStack s : all) {
            ItemStack left = s;
            for (IItemHandler h : chests) left = net.neoforged.neoforge.items.ItemHandlerHelper.insertItemStacked(h, left, false);
            if (!left.isEmpty()) over.add(left);
        }
        return over;
    }

    /** The chests by a pad, for a player who could open them by hand. */
    private static List<IItemHandler> open(ServerPlayer p, BlockPos workshop) {
        return Claims.may(p, p.level().dimension(), workshop, dev.primordia.core.claim.ClaimAction.OPEN_CONTAINERS) ? chests(p.serverLevel(), workshop) : List.of();
    }

    /** What the chests by a pad hold of everything a vehicle may cost, for the screen. */
    static Map<String, Integer> inChests(ServerPlayer p, BlockPos workshop) {
        Map<String, Integer> out = new HashMap<>();
        List<IItemHandler> chests = open(p, workshop);
        if (!chests.isEmpty()) for (String key : dev.primordia.core.civ.vehicle.VehicleRules.materials()) {
            int n = count(chests, key);
            if (n > 0) out.put(key, n);
        }
        return out;
    }

    /** The materials in the town's stockpile that this player may spend. */
    static long stock(ServerPlayer p, UUID town) {
        return TownSavedData.get(p.server).get(town).filter(t -> dev.primordia.neoforge.civ.Roles.may(p.server, t, p.getUUID(), dev.primordia.core.civ.TownRoles.Act.BUILD))
                .map(t -> TownSavedData.get(p.server).ledger(town).amount(Resource.MATERIALS)).orElse(0L);
    }

    /** Takes what something costs, from the player, the chests by the pad and the town's stockpile, or nothing. Returns what there isn't enough of. */
    static Optional<String> pay(ServerPlayer p, BlockPos workshop, UUID town, Map<String, Integer> cost) {
        if (p.getAbilities().instabuild) return Optional.empty();
        List<IItemHandler> chests = open(p, workshop);
        Map<String, Integer> pockets = new HashMap<>(), near = new HashMap<>();
        for (String key : cost.keySet()) {
            pockets.put(key, Vehicles.count(p, key));
            near.put(key, count(chests, key));
        }
        VehiclePay.Plan plan = VehiclePay.plan(cost, pockets, near, stock(p, town));
        if (!plan.paid()) return Optional.of("Not enough " + Vehicles.itemWords(plan.lacks()) + ": " + plan.have() + " of " + cost.get(plan.lacks()) + ".");
        plan.pockets().forEach((key, n) -> Vehicles.take(p, key, n));
        plan.chests().forEach((key, n) -> {
            int left = n;
            for (IItemHandler h : chests) for (int i = 0; i < h.getSlots() && left > 0; i++) if (plain(h.getStackInSlot(i), key)) left -= h.extractItem(i, left, false).getCount();
        });
        if (plan.stock() > 0) {
            TownSavedData data = TownSavedData.get(p.server);
            data.putLedger(town, data.ledger(town).spend(Map.of(Resource.MATERIALS, (long) plan.stock())));
        }
        return Optional.empty();
    }
}
