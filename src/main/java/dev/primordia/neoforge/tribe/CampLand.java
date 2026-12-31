package dev.primordia.neoforge.tribe;

import dev.primordia.core.claim.Claimant;
import dev.primordia.core.tribe.CampDress;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.HutPlan;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeLifeRules;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.work.WorkOrder;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.util.SharedTestWorld;
import dev.primordia.neoforge.work.WorkData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Puts a tribe's camp plan ({@link CampDress}) in the world a little at a time: feet wear the ground, and torches,
 * racks, the gate and the fence go up as the tribe grows. It is only a look. It goes on natural ground in the tribe's
 * own land, over nothing but air and grass; what a player takes away stays away; and all of it goes when the camp does.
 * {@code docs/camp-look.md}.
 */
public final class CampLand {
    private CampLand() {}

    static final int SWEEP = 40, STEPS = 8;
    /** In one sweep, at most this many blocks of ground looked at, and this many worn a step. */
    private static final int LOOKS = 160, WEARS = 12;
    /** How far above or below the Totem's foot the camp follows the land. */
    private static final int DROP = 5;
    /** Past the fire, how far from its Totem a camp ever wears the ground. */
    private static final int REACH = CampDress.MOST + 9;

    private static final class Dressed {
        CampDress.Site site;
        CampDress.Plan plan;
        List<Map.Entry<CampDress.Cell, Integer>> cells;
        int at;
        long read;
    }

    private static final ServerScoped<Map<UUID, Dressed>> CAMPS = ServerScoped.of(() -> new HashMap<>()); // memory-only: each camp's plan, worked out again from its tribe

    static void register() {
        CampLeveller.register();
        WorldClock.every(SWEEP, server -> {
            if (on(server)) for (Tribe t : TribeSavedData.get(server).all()) sweep(server, t);
        });
        WorldClock.every(STEPS, server -> {
            if (on(server)) for (Tribe t : TribeSavedData.get(server).all()) steps(server, t);
        });
    }

    private static boolean on(MinecraftServer server) {
        return !SharedTestWorld.is(server) && PrimordiaConfig.get(PrimordiaConfig.CAMP_LOOK);
    }

    /** For tests: this many sweeps for one tribe, now. */
    public static void forTestsSweep(MinecraftServer server, Tribe t, int times) {
        CAMPS.get().remove(t.id());
        for (int i = 0; i < times; i++) sweep(server, t);
    }

    // ---- the sweep ----------------------------------------------------------------------------------------------------

    @Nullable
    static ServerLevel here(MinecraftServer server, Tribe t) {
        ServerLevel level = server.getPlayerList().getPlayer(t.chief()) == null && !SharedTestWorld.is(server) ? null : Tribes.levelOf(server, t);
        return level != null && level.isLoaded(Tribes.totemPos(t)) ? level : null;
    }

    static void sweep(MinecraftServer server, Tribe t) {
        ServerLevel level = here(server, t);
        if (level == null || !(level.getBlockEntity(Tribes.totemPos(t)) instanceof TotemBlockEntity totem)) return;
        // A town has streets of its own: the camp's things go, one by one, and the ground heals.
        if (TribeUpgradeData.hasTown(server, t.id())) {
            CAMPS.get().remove(t.id());
            if (!totem.camp.placed.isEmpty()) takeAway(level, totem, totem.camp.placed.iterator().nextLong());
            return;
        }
        stores(server, level, t);
        boolean covered = CampGround.covered(level, Tribes.totemPos(t));
        Dressed d = plan(server, level, t, totem);
        boolean raid = RivalRaids.raidOn(t.id()).isPresent();
        TribeLifeRules.Phase phase = TribeLifeRules.phase(level.getDayTime());
        fire(level, t, raid || phase != TribeLifeRules.Phase.DAY);
        if (covered) return; // under a mountain or a roof there is no land to wear
        wear(server, level, t, d);
        things(server, level, t, totem, d, raid || phase == TribeLifeRules.Phase.GATHER);
    }

    // ---- the plan -----------------------------------------------------------------------------------------------------

    private static Dressed plan(MinecraftServer server, ServerLevel level, Tribe t, TotemBlockEntity totem) {
        Dressed d = CAMPS.get().computeIfAbsent(t.id(), k -> new Dressed());
        long now = level.getGameTime();
        if (d.plan != null && now - d.read < 200 && now >= d.read) return d;
        d.read = now;
        CampDress.Site s = site(server, level, t, totem);
        if (s.equals(d.site)) return d;
        d.site = s;
        d.plan = CampDress.plan(s);
        d.cells = List.copyOf(d.plan.wear().entrySet());
        d.at = 0;
        return d;
    }

    private static CampDress.Site site(MinecraftServer server, ServerLevel level, Tribe t, TotemBlockEntity totem) {
        BlockPos o = Tribes.totemPos(t);
        // The gate is set toward the nearest rival once there is one, and stays: a camp doesn't turn round.
        if (totem.camp.front < 0) nearest(server, t).ifPresent(r -> {
            totem.camp.front = CampDress.way(r.camp().x() - o.getX(), r.camp().z() - o.getZ());
            totem.setChanged();
        });
        int front = totem.camp.front < 0 ? 2 : totem.camp.front;
        List<CampDress.Hut> huts = new ArrayList<>();
        var board = WorkData.get(server).board();
        for (HutPlan h : TribeRoles.work(server, t).huts()) board.get(h.order()).filter(w -> !HutRooms.isRoom(w) && w.dimension().equals(t.totem().dim()))
                .flatMap(w -> hut(w, h.kind(), o)).ifPresent(huts::add);
        BlockPos fire = TribeLife.hearth(level, t).subtract(o);
        int[] w = CampDress.WAYS[front];
        boolean none = fire.getX() == 0 && fire.getZ() == 0; // no fire yet: where the first one will go
        return new CampDress.Site(none ? w[0] * FIRE_OUT : fire.getX(), none ? w[1] * FIRE_OUT : fire.getZ(), front, List.copyOf(huts), t.population(), t.id().getLeastSignificantBits());
    }

    /** How far before the Totem a camp's own firepit goes. */
    static final int FIRE_OUT = 4;

    /** The camp's front as a direction, or empty while it has none. */
    static Optional<Direction> front(ServerLevel level, Tribe t) {
        return level.getBlockEntity(Tribes.totemPos(t)) instanceof TotemBlockEntity b && b.camp.front >= 0 ? Optional.of(Direction.from2DDataValue(b.camp.front + 2 & 3)) : Optional.empty();
    }

    private static Optional<RivalTribe> nearest(MinecraftServer server, Tribe t) {
        return Rivals.of(server, t.id()).stream().filter(r -> r.camp().dim().equals(t.totem().dim()))
                .min(Comparator.comparingDouble(r -> Math.hypot(r.camp().x() - t.totem().x(), r.camp().z() - t.totem().z())));
    }

    static Optional<CampDress.Hut> hut(WorkOrder o, HutKind kind, BlockPos totem) {
        List<BlockPos> blocks = TribeHuts.hutBlocks(o);
        if (blocks.isEmpty()) return Optional.empty();
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (BlockPos p : blocks) {
            x0 = Math.min(x0, p.getX() - totem.getX());
            x1 = Math.max(x1, p.getX() - totem.getX());
            z0 = Math.min(z0, p.getZ() - totem.getZ());
            z1 = Math.max(z1, p.getZ() - totem.getZ());
        }
        int[] w = CampDress.WAYS[o.turns() & 3]; // a blueprint's front is its north side, turned with it
        int doorX = w[0] == 0 ? (x0 + x1) / 2 : w[0] > 0 ? x1 + 1 : x0 - 1, doorZ = w[1] == 0 ? (z0 + z1) / 2 : w[1] > 0 ? z1 + 1 : z0 - 1;
        return Optional.of(new CampDress.Hut(x0, z0, x1, z1, doorX, doorZ, kind == HutKind.LARDER));
    }

    // ---- ground -------------------------------------------------------------------------------------------------------

    private static void wear(MinecraftServer server, ServerLevel level, Tribe t, Dressed d) {
        BlockPos o = Tribes.totemPos(t);
        int left = WEARS;
        for (int i = 0; i < Math.min(LOOKS, d.cells.size()) && left > 0; i++) {
            var c = d.cells.get(d.at++ % d.cells.size());
            BlockPos p = ground(level, o, o.getX() + c.getKey().x(), o.getZ() + c.getKey().z());
            if (p != null && !CampLeveller.digsAt(t.id(), c.getKey().x(), c.getKey().z()) && wearOf(level.getBlockState(p)) < c.getValue() && tread(server, level, t, p)) left--;
        }
    }

    private static int wearOf(BlockState s) { return s.getBlock() instanceof CampBlocks.Trodden ? s.getValue(CampBlocks.Trodden.WEAR) : 0; }

    /** Wears a block of ground one step more, if it is ground that wears and the tribe's own. */
    private static boolean tread(MinecraftServer server, ServerLevel level, Tribe t, BlockPos p) {
        BlockState s = level.getBlockState(p), next;
        int w = wearOf(s);
        if (w > 0) next = s.setValue(CampBlocks.Trodden.WEAR, Math.min(3, w + 1));
        else {
            CampBlocks.Soil soil = CampBlocks.Soil.of(s);
            if (soil == null || !own(server, level, t, p)) return false;
            next = CampBlocks.TRODDEN.get().defaultBlockState().setValue(CampBlocks.Trodden.SOIL, soil);
        }
        if (next == s) return false;
        level.setBlock(p, next, Block.UPDATE_CLIENTS);
        if (next.getValue(CampBlocks.Trodden.WEAR) >= 2 && grass(level.getBlockState(p.above()))) level.setBlock(p.above(), Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        return true;
    }

    private static boolean own(MinecraftServer server, ServerLevel level, Tribe t, BlockPos p) {
        return Claims.ownerAt(server, level.dimension(), p).filter(new Claimant(Claimant.SETTLEMENT, t.id())::equals).isPresent();
    }

    /** Grass, a cover of snow and the like, which feet and tents flatten. Flowers, saplings, crops and water stay. */
    private static boolean grass(BlockState s) {
        return s.is(Blocks.SHORT_GRASS) || s.is(Blocks.TALL_GRASS) || s.is(Blocks.FERN) || s.is(Blocks.LARGE_FERN) || s.is(Blocks.DEAD_BUSH) || s.is(Blocks.SNOW);
    }

    /** The open ground of a column near the Totem's own height, or null: something stands there, or it isn't loaded. */
    @Nullable
    private static BlockPos ground(ServerLevel level, BlockPos totem, int x, int z) {
        if (!level.isLoaded(new BlockPos(x, totem.getY(), z))) return null;
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z) - 1;
        return Math.abs(y - (totem.getY() - 1)) > DROP ? null : new BlockPos(x, y, z);
    }

    /** Whether ground this worn is where the camp's plan wants it, so it doesn't heal. */
    static boolean keepsWorn(ServerLevel level, BlockPos p) {
        MinecraftServer server = level.getServer();
        String dim = level.dimension().location().toString();
        for (Tribe t : TribeSavedData.get(server).all()) {
            int dx = p.getX() - t.totem().x(), dz = p.getZ() - t.totem().z();
            if (Math.abs(dx) > REACH || Math.abs(dz) > REACH || !t.totem().dim().equals(dim) || TribeUpgradeData.hasTown(server, t.id())) continue;
            Dressed d = CAMPS.get().get(t.id());
            if (d == null || d.plan == null) return true; // its chief is away and the camp waits
            if (d.plan.wear().getOrDefault(new CampDress.Cell(dx, dz), 0) >= wearOf(level.getBlockState(p))) return true;
        }
        return Rivals.campAround(server, dim, p).isPresent();
    }

    /** Every member on its way somewhere wears the ground it treads, so paths form where the tribe walks. */
    private static void steps(MinecraftServer server, Tribe t) {
        ServerLevel level = here(server, t);
        if (level == null || TribeUpgradeData.hasTown(server, t.id())) return;
        for (TribeMember m : t.members()) {
            if (!(level.getEntity(m.id()) instanceof CreatureEntity c) || !c.onGround() || c.getNavigation().isDone()) continue;
            BlockPos p = c.getOnPos();
            int beside = 0;
            for (Direction d : Direction.Plane.HORIZONTAL) if (wearOf(level.getBlockState(p.relative(d))) > 0) beside++;
            int was = wearOf(level.getBlockState(p));
            if (CampDress.step(was, beside, level.getRandom().nextDouble()) > was && level.canSeeSky(p.above())) tread(server, level, t, p);
        }
    }

    // ---- fire ---------------------------------------------------------------------------------------------------------

    /** The hearth's campfire gets its ring of stones where there is room for one, and burns high from dusk to dawn. */
    private static void fire(ServerLevel level, Tribe t, boolean high) {
        BlockPos p = TribeLife.hearth(level, t);
        BlockState s = level.getBlockState(p);
        if (s.is(Blocks.CAMPFIRE) && level.getBlockEntity(p) instanceof CampfireBlockEntity b && b.getItems().stream().allMatch(net.minecraft.world.item.ItemStack::isEmpty) && roomForStones(level, p)) {
            s = pit(s);
            level.setBlock(p, s, Block.UPDATE_ALL);
        }
        BlockState own = Land.of(level, Tribes.totemPos(t), s);
        if (own != s) level.setBlock(p, s = own, Block.UPDATE_CLIENTS);
        burn(level, p, high);
    }

    /** From dusk to dawn. */
    static boolean dark(ServerLevel level) { return TribeLifeRules.phase(level.getDayTime()) != TribeLifeRules.Phase.DAY; }

    /** Sets a firepit's fire high or low. */
    static void burn(ServerLevel level, BlockPos p, boolean high) {
        BlockState s = level.getBlockState(p);
        if (s.getBlock() instanceof CampBlocks.Firepit && s.getValue(CampBlocks.Firepit.HIGH) != high)
            level.setBlock(p, s.setValue(CampBlocks.Firepit.HIGH, high).setValue(CampfireBlock.SIGNAL_FIRE, high || level.getBlockState(p.below()).is(Blocks.HAY_BLOCK)), Block.UPDATE_ALL);
    }

    /** The firepit that this campfire becomes. */
    private static BlockState pit(BlockState campfire) {
        return CampBlocks.FIREPIT.get().defaultBlockState().setValue(CampfireBlock.LIT, campfire.getValue(CampfireBlock.LIT))
                .setValue(CampfireBlock.SIGNAL_FIRE, campfire.getValue(CampfireBlock.SIGNAL_FIRE)).setValue(CampfireBlock.WATERLOGGED, campfire.getValue(CampfireBlock.WATERLOGGED))
                .setValue(CampfireBlock.FACING, campfire.getValue(CampfireBlock.FACING));
    }

    private static boolean roomForStones(ServerLevel level, BlockPos p) {
        for (BlockPos q : BlockPos.betweenClosed(p.offset(-1, 0, -1), p.offset(1, 0, 1)))
            if (!q.equals(p) && (!(level.getBlockState(q).isAir() || grass(level.getBlockState(q))) || !level.getBlockState(q.below()).isFaceSturdy(level, q.below(), Direction.UP))) return false;
        return true;
    }

    /** How full the tribe's baskets are, 0 to 3. */
    private static int fill(MinecraftServer server, Tribe t) {
        int cap = Tribes.foodCap(server, t);
        return t.food() <= 0 || cap <= 0 ? 0 : Math.min(3, 1 + t.food() * 3 / cap);
    }

    /**
     * Huts show what the tribe has: the Larder's baskets fill and empty with its food, and the Armoury's wall holds the
     * weapons it has made. They are of the camp's own land, all of them alike. None of this is named in a blueprint, so builders don't put it back.
     */
    private static void stores(MinecraftServer server, ServerLevel level, Tribe t) {
        var board = WorkData.get(server).board();
        var work = TribeRoles.work(server, t);
        Land land = Land.at(level, Tribes.totemPos(t));
        for (HutPlan h : work.huts()) {
            for (BlockPos p : board.get(h.order()).filter(o -> !HutRooms.isRoom(o)).map(TribeHuts::hutBlocks).orElse(List.of())) {
                if (!level.isLoaded(p)) continue;
                BlockState s = level.getBlockState(p), next = land.of(HutBlocks.showing(s, fill(server, t), work.weapons()));
                if (next != s) level.setBlock(p, next, Block.UPDATE_CLIENTS);
            }
        }
    }

    // ---- things -------------------------------------------------------------------------------------------------------

    private static void things(MinecraftServer server, ServerLevel level, Tribe t, TotemBlockEntity totem, Dressed d, boolean bright) {
        BlockPos o = Tribes.totemPos(t);
        TotemBlockEntity.Camp camp = totem.camp;
        Map<Long, CampDress.Thing> want = new HashMap<>();
        for (CampDress.Thing g : d.plan.things()) want.put(flat(o.getX() + g.x(), o.getZ() + g.z()), g);
        int fill = fill(server, t), wood = d.plan.things().stream().anyMatch(g -> g.kind() == CampDress.Kind.WOOD_PILE) ? CampDress.pile(Firepit.logs(TribeHuts.stores(level, t))) : 0;
        Land land = Land.at(level, Tribes.totemPos(t));
        for (long at : camp.placed.toLongArray()) {
            BlockPos p = BlockPos.of(at);
            if (!level.isLoaded(p)) continue;
            BlockState s = level.getBlockState(p);
            CampDress.Thing g = want.remove(flat(p.getX(), p.getZ()));
            if (!CampBlocks.isThing(s)) { // taken away, or built over: not put back
                camp.placed.remove(at);
                if (g != null) camp.refused.add(at);
                totem.setChanged();
            } else if (g == null || !s.is(CampBlocks.THINGS.get(g.kind()).get())) {
                takeAway(level, totem, at);
            } else {
                BlockState now = CampBlocks.state(g, land, fill, wood, bright, level.isRainingAt(p.above()));
                if (now != s) level.setBlock(p, now, Block.UPDATE_CLIENTS);
            }
        }
        for (long at : camp.refused.toLongArray()) want.remove(flat(BlockPos.getX(at), BlockPos.getZ(at)));
        for (CampDress.Thing g : d.plan.things()) { // in the plan's order: the gate first
            if (want.get(flat(o.getX() + g.x(), o.getZ() + g.z())) != g || CampLeveller.digsAt(t.id(), g.x(), g.z())) continue;
            BlockPos under = ground(level, o, o.getX() + g.x(), o.getZ() + g.z());
            if (under == null || !stands(server, level, t, under)) continue;
            BlockPos p = under.above();
            if (!level.getBlockState(p).isAir()) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
            level.setBlock(p, CampBlocks.state(g, land, fill, wood, bright, level.isRainingAt(p.above())), Block.UPDATE_ALL);
            camp.placed.add(p.asLong());
            totem.setChanged();
            return; // one at a time
        }
    }

    private static long flat(int x, int z) { return (long) x << 32 | z & 0xffffffffL; }

    /** Natural ground of the tribe's own with nothing but grass on it and air over that. */
    private static boolean stands(MinecraftServer server, ServerLevel level, Tribe t, BlockPos under) {
        BlockState g = level.getBlockState(under), on = level.getBlockState(under.above()), over = level.getBlockState(under.above(2));
        return g.is(TribeHuts.HUT_CLEARABLE) && !g.is(BlockTags.LEAVES) && g.isFaceSturdy(level, under, Direction.UP) && (on.isAir() || grass(on)) && (over.isAir() || grass(over)) && own(server, level, t, under);
    }

    static void takeAway(ServerLevel level, TotemBlockEntity totem, long at) {
        BlockPos p = BlockPos.of(at);
        if (!level.isLoaded(p)) return;
        if (CampBlocks.isThing(level.getBlockState(p))) level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
        totem.camp.placed.remove(at);
        totem.setChanged();
    }

    /** The camp is no more: everything it put out goes, and its ground heals by itself. */
    static void clear(ServerLevel level, TotemBlockEntity totem) {
        for (long at : totem.camp.placed.toLongArray()) takeAway(level, totem, at);
        totem.tribe().ifPresent(CAMPS.get()::remove);
        totem.camp.level = CampLeveller.UNASKED;
        totem.camp.levelled.clear();
        totem.setChanged();
    }

    // ---- what others ask ----------------------------------------------------------------------------------------------

    /** Behind the camp's drums, seen from the fire: where its drummers stand at dusk. Empty while no drums stand. */
    static List<net.minecraft.world.phys.Vec3> drums(ServerLevel level, Tribe t, BlockPos hearth) {
        Dressed d = CAMPS.get().get(t.id());
        if (d == null || d.plan == null) return List.of();
        BlockPos o = Tribes.totemPos(t);
        List<net.minecraft.world.phys.Vec3> out = new ArrayList<>();
        for (CampDress.Thing g : d.plan.things()) {
            if (g.kind() != CampDress.Kind.DRUM) continue;
            BlockPos under = ground(level, o, o.getX() + g.x(), o.getZ() + g.z());
            if (under == null || !level.getBlockState(under.above()).is(CampBlocks.THINGS.get(CampDress.Kind.DRUM).get())) continue;
            var at = net.minecraft.world.phys.Vec3.atBottomCenterOf(under.above());
            var away = at.subtract(net.minecraft.world.phys.Vec3.atBottomCenterOf(hearth)).multiply(1, 0, 1).normalize();
            var stand = at.add(away.scale(1.1));
            if (CampGround.standable(level, BlockPos.containing(stand))) out.add(stand);
        }
        return out;
    }
}
