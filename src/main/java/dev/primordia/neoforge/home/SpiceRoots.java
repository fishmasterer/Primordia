package dev.primordia.neoforge.home;

import dev.primordia.core.civ.SpiceRoot;
import dev.primordia.core.civ.Wellsprings;
import dev.primordia.core.home.HomeFinds;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.sounds.SoundSource;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.RivalCities;
import dev.primordia.neoforge.civ.rival.WellspringWorld;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.clock.WorldClock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;

import java.util.List;
import java.util.Optional;

/**
 * The caves under spice wellsprings and the ramps cities dig to them ({@link SpiceRoot} has the shapes). Both are made in land that
 * is loaded anyway, the first time it is, so worlds from before get theirs. Only natural ground gives way, never on somebody
 * else's land: where anything built is in the way there is no ramp, and a cave goes deeper or isn't there.
 */
public final class SpiceRoots {
    private SpiceRoots() {}

    /** What a cave or a ramp may be dug through, besides air, fluids and plants. */
    public static final TagKey<Block> DIGS = TagKey.create(Registries.BLOCK, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "spice_root_digs"));
    /** The most steps of a ramp opened at a time. */
    private static final int AT_ONCE = 24;
    /** A ramp's {@code spin} when no way round was free. */
    private static final int NO_WAY = 4;

    /** How far off the cave is heard, in blocks. */
    private static final int HEARD = 24;

    static void register() {
        WorldClock.every(40, SpiceRoots::check);
    }

    static void check(MinecraftServer server) {
        if (!RivalCities.enabled()) return;
        for (Wellsprings.Site s : WellspringWorld.Data.get(server).all()) {
            if (s.root().state() == SpiceRoot.State.NONE) continue;
            ServerLevel level = SpiceVents.levelOf(server, s.dim());
            if (level == null || !loaded(level, s)) continue;
            step(level, s);
            WellspringWorld.Data.get(server).get(s.id()).ifPresent(now -> {
                wagon(level, now);
                breathe(level, now);
            });
        }
    }

    /** Now and then the cave is heard by whoever is in it or close by in a tunnel. */
    private static void breathe(ServerLevel level, Wellsprings.Site s) {
        if (!s.root().open() || level.random.nextInt(5) != 0) return;
        BlockPos mid = new BlockPos(s.x(), s.root().y() + 1, s.z());
        for (ServerPlayer p : level.players())
            if (p.blockPosition().closerThan(mid, HEARD)) {
                level.playSound(null, mid, PrimordiaSounds.SPICE_CAVE.get(), SoundSource.AMBIENT, 0.7f, 1f);
                return;
            }
    }

    private static boolean loaded(ServerLevel level, Wellsprings.Site s) {
        int r = SpiceRoot.RAMP_REACH + 1;
        for (int dx = -r; dx <= r; dx += r)
            for (int dz = -r; dz <= r; dz += r)
                if (!level.hasChunkAt(new BlockPos(s.x() + dx, 0, s.z() + dz))) return false;
        return true;
    }

    /** Makes what is still missing of one wellspring's cave and ramp. */
    static void step(ServerLevel level, Wellsprings.Site s) {
        SpiceRoot r = s.root();
        if (!r.open()) {
            if (free(level, s)) hollowOut(level, s);
            return;
        }
        if (!r.reached()) {
            AABB in = new AABB(s.x() - SpiceRoot.REACH, r.y(), s.z() - SpiceRoot.REACH, s.x() + SpiceRoot.REACH + 1, r.y() + SpiceRoot.TALL, s.z() + SpiceRoot.REACH + 1);
            for (ServerPlayer p : level.players())
                if (!p.isSpectator() && p.isAlive() && in.contains(p.position())) {
                    WellspringWorld.caveReached(p, s);
                    return;
                }
        }
        if (r.dug() <= 0 || r.spin() == NO_WAY || r.steps() > 0 && r.cut() >= r.due() || !free(level, s)) return;
        if (r.steps() == 0) r = plan(level, s);
        int to = Math.min(r.due(), r.cut() + AT_ONCE), cut = r.cut();
        List<SpiceRoot.Step> all = SpiceRoot.ramp(r.spin(), r.steps());
        while (cut < to && open(level, s, r.y(), all.get(r.steps() - 1 - cut), r.steps() - 1 - cut)) cut++;
        if (cut != r.cut()) {
            SpiceRoot.Column c = all.get(r.steps() - cut).columns().get(0);
            level.playSound(null, new BlockPos(s.x() + c.dx(), r.y() + all.get(r.steps() - cut).floor(), s.z() + c.dz()), PrimordiaSounds.BORE_FALL.get(), SoundSource.BLOCKS, 1f, 0.9f);
            r = r.cutTo(cut);
        }
        if (!r.equals(s.root())) WellspringWorld.Data.get(level.getServer()).put(s.withRoot(r));
    }

    /** Whether nobody but whoever holds the wellspring has claimed any of the land over it. */
    private static boolean free(ServerLevel level, Wellsprings.Site s) {
        int r = SpiceRoot.RAMP_REACH + 1;
        for (int dx = -r; dx <= r; dx += r)
            for (int dz = -r; dz <= r; dz += r) {
                var owner = Claims.ownerAt(level.getServer(), level.dimension(), new BlockPos(s.x() + dx, 0, s.z() + dz));
                if (owner.isPresent() && !owner.get().id().equals(s.who()) && !ours(level.getServer(), s, owner.get())) return false;
            }
        return true;
    }

    /** Whether a claim is a member's own, of the town that holds the wellspring. */
    private static boolean ours(MinecraftServer server, Wellsprings.Site s, dev.primordia.core.claim.Claimant owner) {
        return s.state() == Wellsprings.State.TOWN && owner.kind().equals(dev.primordia.core.claim.Claimant.PLAYER)
                && dev.primordia.neoforge.civ.TownSavedData.get(server).get(s.who()).filter(t -> RivalCities.members(server, t).contains(owner.id())).isPresent();
    }

    // ---- the cave -----------------------------------------------------------------------------------------------

    private static void hollowOut(ServerLevel level, Wellsprings.Site s) {
        BlockPos top = SpiceVents.top(level, s.x(), s.z());
        int ground = level.getBlockState(top).is(Blocks.SHROOMLIGHT) ? top.getY() + 1 - HomeFinds.VENT_TOP
                : level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, s.x(), s.z());
        WellspringWorld.Data d = WellspringWorld.Data.get(level.getServer());
        for (int deep : SpiceRoot.DEPTHS) {
            int y = ground - deep;
            if (y < Math.max(SpiceRoot.LOWEST, level.getMinBuildHeight() + 6)) break;
            AABB all = new AABB(s.x() - SpiceRoot.SHELL, y - 1, s.z() - SpiceRoot.SHELL, s.x() + SpiceRoot.SHELL + 1, y + SpiceRoot.TALL + 1, s.z() + SpiceRoot.SHELL + 1);
            if (!level.getEntities((net.minecraft.world.entity.Entity) null, all, e -> !e.isSpectator() && e instanceof net.minecraft.world.entity.player.Player).isEmpty()) return; // once they have moved on
            if (!fits(level, s, y)) continue;
            carve(level, s, y);
            Wellsprings.Site made = s.withRoot(s.root().opened(y));
            d.put(made.fromCave() ? made.withStore(0) : made); // what gathered above while it had none is the cave's
            return;
        }
        // No room: its spice stays above.
        d.put(s.withRoot(SpiceRoot.NONE).withStore(s.store() > 0 ? s.store() : dev.primordia.core.civ.WellspringTuning.now().store()));
    }

    private static boolean fits(ServerLevel level, Wellsprings.Site s, int y) {
        for (BlockPos p : BlockPos.betweenClosed(s.x() - SpiceRoot.SHELL, y - 1, s.z() - SpiceRoot.SHELL, s.x() + SpiceRoot.SHELL, y + SpiceRoot.TALL, s.z() + SpiceRoot.SHELL))
            if (!gives(level.getBlockState(p))) return false;
        return true;
    }

    private static void carve(ServerLevel level, Wellsprings.Site s, int y) {
        // The shell goes in first, so that no water or lava runs into the hollow.
        for (int pass = 0; pass < 2; pass++)
            for (int dx = -SpiceRoot.SHELL; dx <= SpiceRoot.SHELL; dx++)
                for (int dz = -SpiceRoot.SHELL; dz <= SpiceRoot.SHELL; dz++)
                    for (int dy = -1; dy <= SpiceRoot.TALL; dy++) {
                        boolean in = in(dx, dy, dz);
                        BlockPos p = new BlockPos(s.x() + dx, y + dy, s.z() + dz);
                        if (pass == 1 && in) level.setBlock(p, Blocks.CAVE_AIR.defaultBlockState(), 2);
                        else if (pass == 0 && !in && (in(dx + 1, dy, dz) || in(dx - 1, dy, dz) || in(dx, dy + 1, dz) || in(dx, dy - 1, dz) || in(dx, dy, dz + 1) || in(dx, dy, dz - 1)))
                            level.setBlock(p, shell(dx, dy, dz), 2);
                    }
    }

    private static boolean in(int dx, int dy, int dz) {
        return dy >= 0 && dy < SpiceRoot.hollow(dx, dz);
    }

    /** Banded terracotta with glowing veins, as the mound above has. */
    private static BlockState shell(int dx, int dy, int dz) {
        if (dx == 0 && dz == 0 || dy >= 0 && Math.floorMod(dx * 7 + dy * 5 + dz * 11, 13) == 0) return Blocks.SHROOMLIGHT.defaultBlockState();
        return (Math.floorMod(dy, 3) == 1 ? Blocks.YELLOW_TERRACOTTA : Blocks.ORANGE_TERRACOTTA).defaultBlockState();
    }

    // ---- the ramp -----------------------------------------------------------------------------------------------

    /** Picks a way round that nothing stands in, and how many steps it takes to come up into the open. */
    private static SpiceRoot plan(ServerLevel level, Wellsprings.Site s) {
        for (int spin = 0; spin < 4; spin++) {
            int n = steps(level, s, SpiceRoot.ramp(spin, SpiceRoot.MOST_STEPS));
            if (n > 0) return s.root().ramped(spin, n);
        }
        return s.root().ramped(NO_WAY, 0);
    }

    private static int steps(ServerLevel level, Wellsprings.Site s, List<SpiceRoot.Step> ramp) {
        int y = s.root().y();
        for (int i = 0; i < ramp.size(); i++) {
            SpiceRoot.Step step = ramp.get(i);
            if (!clear(level, s, y, step)) return 0;
            boolean out = true;
            for (SpiceRoot.Column c : step.columns()) {
                int x = s.x() + c.dx(), z = s.z() + c.dz(), ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                out &= y + step.air() >= ground;
                if (y + step.air() >= ground && !level.getFluidState(new BlockPos(x, ground - 1, z)).isEmpty()) return 0; // it would come up under water
            }
            if (out) return i + 1;
        }
        return 0;
    }

    private static boolean clear(ServerLevel level, Wellsprings.Site s, int y, SpiceRoot.Step step) {
        for (SpiceRoot.Column c : step.columns())
            for (int dy = step.floor() - (step.slab() ? 1 : 0); dy <= step.top(); dy++)
            {
                BlockState b = level.getBlockState(new BlockPos(s.x() + c.dx(), y + dy, s.z() + c.dz()));
                boolean wall = step.half() == 0 && Math.max(Math.abs(c.dx()), Math.abs(c.dz())) <= SpiceRoot.SHELL;
                if (!gives(b) && !(wall && (b.is(Blocks.SHROOMLIGHT) || b.is(Blocks.ORANGE_TERRACOTTA) || b.is(Blocks.YELLOW_TERRACOTTA)))) return false; // out through the cave's own wall
            }
        return true;
    }

    /** Opens one step. False if something was built there since the way was picked: the digging stops at it. */
    private static boolean open(ServerLevel level, Wellsprings.Site s, int y, SpiceRoot.Step step, int nth) {
        if (!clear(level, s, y, step)) return false;
        BlockState planks = Blocks.SPRUCE_PLANKS.defaultBlockState();
        for (SpiceRoot.Column c : step.columns()) {
            BlockPos at = new BlockPos(s.x() + c.dx(), y, s.z() + c.dz());
            BlockPos under = at.above(step.floor() - (step.slab() ? 1 : 0));
            BlockState on = level.getBlockState(under);
            if (!on.isFaceSturdy(level, under, Direction.UP) || on.getBlock() instanceof FallingBlock) level.setBlock(under, planks, 2);
            if (step.slab()) level.setBlock(at.above(step.floor()), Blocks.SPRUCE_SLAB.defaultBlockState(), 2);
            for (int dy = step.air(); dy <= step.top(); dy++) {
                BlockPos p = at.above(dy);
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    BlockPos by = p.relative(side);
                    hold(level, by, false);
                    // Where it runs through a cave, a wall keeps vehicles on it and whatever flows there later out.
                    int off = Math.max(Math.abs(by.getX() - s.x()), Math.abs(by.getZ() - s.z()));
                    if (!step.columns().contains(new SpiceRoot.Column(by.getX() - s.x(), by.getZ() - s.z())) && (off == SpiceRoot.RING - 2 || off == SpiceRoot.RAMP_REACH + 1) && level.getBlockState(by).isAir()
                            && by.getY() < level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, by.getX(), by.getZ()) - 1) level.setBlock(by, Blocks.TUFF.defaultBlockState(), 2);
                }
            }
            BlockPos roof = at.above(step.top() + 1);
            hold(level, roof, true);
            if (nth % 4 == 0 && level.getBlockState(roof).is(DIGS)) level.setBlock(roof, nth % 8 == 0 ? Blocks.SHROOMLIGHT.defaultBlockState() : planks, 2);
            for (int dy = step.top(); dy >= step.air(); dy--) level.setBlock(at.above(dy), Blocks.AIR.defaultBlockState(), 2);
        }
        return true;
    }

    /** Walls off a fluid beside the way, or sand and gravel over it. */
    private static void hold(ServerLevel level, BlockPos p, boolean over) {
        BlockState b = level.getBlockState(p);
        if (b.getBlock() instanceof LiquidBlock || over && b.getBlock() instanceof FallingBlock && b.is(DIGS)) level.setBlock(p, Blocks.TUFF.defaultBlockState(), 2);
    }

    /** Whether a block gives way: natural ground, air, water and lava, and wild plants. Nothing that somebody built. */
    public static boolean gives(BlockState b) {
        if (b.getBlock() instanceof net.minecraft.world.level.block.BrushableBlock) return false; // somebody may want to brush it
        return b.isAir() || b.is(DIGS) || b.getBlock() instanceof LiquidBlock || b.canBeReplaced() || b.is(BlockTags.FLOWERS) || b.is(BlockTags.SAPLINGS)
                || b.is(BlockTags.LEAVES) && b.hasProperty(LeavesBlock.PERSISTENT) && !b.getValue(LeavesBlock.PERSISTENT);
    }

    // ---- the city's boring wagon ----------------------------------------------------------------------------------

    /** While a city digs, its boring wagon stands a little way up from the end of its ramp. It is there to look at. */
    private static void wagon(ServerLevel level, Wellsprings.Site s) {
        SpiceRoot r = s.root();
        int back = 3;
        boolean digs = s.state() == Wellsprings.State.CITY && r.open() && !r.reached() && r.spin() != NO_WAY && r.cut() > back + 2 && r.cut() < r.steps();
        AABB all = new AABB(s.x() - 16, level.getMinBuildHeight(), s.z() - 16, s.x() + 17, level.getMaxBuildHeight(), s.z() + 17);
        List<VehicleEntity> there = level.getEntitiesOfClass(VehicleEntity.class, all, VehicleEntity::diggers);
        if (!digs) {
            there.forEach(VehicleEntity::discard);
            return;
        }
        List<SpiceRoot.Step> ramp = SpiceRoot.ramp(r.spin(), r.steps());
        double[] at = middle(ramp.get(r.steps() - r.cut() + back)), to = middle(ramp.get(r.steps() - r.cut() + back - 1));
        double x = s.x() + 0.5 + at[0], z = s.z() + 0.5 + at[1], y = r.y() + ramp.get(r.steps() - r.cut() + back).half() / 2.0;
        for (int i = 1; i < there.size(); i++) there.get(i).discard();
        VehicleEntity v = there.isEmpty() ? null : there.get(0);
        if (v != null && Math.hypot(v.getX() - x, v.getZ() - z) < 2.5 && Math.abs(v.getY() - y) < 2) return;
        if (v != null) v.discard();
        float yaw = dev.primordia.core.civ.vehicle.CrewOrders.yawTowards(to[0] - at[0], to[1] - at[1]);
        v = dev.primordia.neoforge.civ.vehicle.Vehicles.spawn(level, BlockPos.containing(x, y, z), dev.primordia.core.civ.vehicle.VehicleDesign.framed(
                dev.primordia.core.civ.vehicle.VehicleStarter.BORING_WAGON.layout(dev.primordia.core.civ.vehicle.VehicleLooks.DEFAULT)), null, yaw);
        v.addTag(VehicleEntity.DIGGERS);
        v.moveTo(x, y, z, yaw, 0);
    }

    /** Whether a city still digs where this wagon stands. */
    public static boolean owns(ServerLevel level, VehicleEntity v) {
        String dim = level.dimension().location().toString();
        return RivalCities.enabled() && WellspringWorld.Data.get(level.getServer()).all().stream().anyMatch(s -> s.state() == Wellsprings.State.CITY && !s.root().reached() && s.dim().equals(dim)
                && s.distanceTo(v.getBlockX(), v.getBlockZ()) <= 16);
    }

    private static double[] middle(SpiceRoot.Step step) {
        return new double[]{step.columns().stream().mapToInt(SpiceRoot.Column::dx).average().orElse(0), step.columns().stream().mapToInt(SpiceRoot.Column::dz).average().orElse(0)};
    }

    /** Puts the city's wagon where it belongs now, and returns how many there are. */
    public static int forTestsWagon(ServerLevel level, java.util.UUID site) {
        WellspringWorld.Data.get(level.getServer()).get(site).ifPresent(s -> wagon(level, s));
        Wellsprings.Site s = WellspringWorld.Data.get(level.getServer()).get(site).orElseThrow();
        return level.getEntitiesOfClass(VehicleEntity.class, new AABB(new BlockPos(s.x(), 0, s.z())).inflate(20, 400, 20), VehicleEntity::diggers).size();
    }

    // ---- tests --------------------------------------------------------------------------------------------------

    /** Does what the next look at this wellspring would. */
    public static Optional<SpiceRoot> forTestsStep(ServerLevel level, java.util.UUID site) {
        var d = WellspringWorld.Data.get(level.getServer());
        d.get(site).ifPresent(s -> step(level, s));
        return d.get(site).map(Wellsprings.Site::root);
    }
}
