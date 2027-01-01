package dev.primordia.neoforge.arena;

import dev.primordia.core.anim.DeathMotion;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.GrantBeats;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Presets;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.GrantPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.ArrayList;
import java.util.List;

/**
 * The scene in which an apex's move becomes the players' who have just dealt with it ({@link GrantBeats}, docs/apex-moves.md). It
 * begins once a friend has been made or a body has fallen: everyone who earned it is stood before the apex, all in the arena are shown
 * it, and nothing hurts anybody there until it is over.
 */
public final class Grants {
    private Grants() {}

    /** Ticks after the apex trusts them, so that its hearts are seen. */
    private static final int HEARTS = 30;

    /** Where it was won: an arena, or the open Nether. */
    private interface Where {
        ServerLevel level();

        /** Whether nothing hurts this one there. */
        boolean safe(Entity e);

        /** Who is shown it. */
        List<ServerPlayer> players();

        CreatureEntity apex();

        /** Whether it is still won and all of it is still there. */
        boolean won();

        /** Who gets in the way of a fighting move. */
        List<Genome> kin();

        GrantBeats.Stage stage(ApexMove move, ServerPlayer near, int players);

        /** The height of the ground there as it is now, or {@code none}. */
        double top(int x, int z, double none);
    }

    private static final class Run {
        final Arena arena;
        final Where where;
        final ApexMove move;
        final Genome apex;
        final List<ServerPlayer> earned;
        final long starts, safe;
        GrantBeats.Stage stage;

        Run(Arena arena, Where where, ApexMove move, Genome apex, List<ServerPlayer> earned, long starts) {
            this.arena = arena;
            this.where = where;
            this.move = move;
            this.apex = apex;
            this.earned = earned;
            this.starts = starts;
            this.safe = starts + Math.round(GrantBeats.LENGTH * 20) + 10;
        }
    }

    private static final ServerScoped<List<Run>> RUNS = ServerScoped.of(ArrayList::new); // memory-only: seconds long

    static void register() {
        WorldClock.every(1, Grants::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (LivingIncomingDamageEvent e) -> {
            if (e.getEntity().level().isClientSide || RUNS.get().isEmpty() || e.getSource().is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
            for (Run r : RUNS.get()) if (e.getEntity().level() == r.where.level() && r.where.safe(e.getEntity())) {
                e.setCanceled(true);
                return;
            }
        });
    }

    /** Those of them who had not dealt with this land's apex before have, just now. */
    static void after(Arena a, boolean befriended, List<ServerPlayer> earned) {
        ApexMove move = ApexMove.of(a.challenge.land().name(), befriended);
        Genome apex = a.apex == null ? null : a.apex.genome().orElse(null);
        if (move == null || apex == null || earned.isEmpty() || !GrantBeats.known(move.body)) return;
        RUNS.get().add(new Run(a, new InArena(a), move, apex, List.copyOf(earned), starts(a.level().getServer(), move)));
    }

    /** The Nether's apex has no arena: it is dealt with where it lives, and each who did is told on their own. */
    public static void afterNether(ServerPlayer p, CreatureEntity apex, ApexMove move) {
        for (Run r : RUNS.get()) if (r.arena == null && r.where.apex() == apex && r.stage == null) {
            r.earned.add(p);
            return;
        }
        Genome body = apex.genome().orElse(null);
        if (body == null) return;
        List<ServerPlayer> earned = new ArrayList<>(List.of(p));
        RUNS.get().add(new Run(null, new InNether(apex, earned), move, body, earned, starts(p.getServer(), move)));
    }

    private static long starts(MinecraftServer server, ApexMove move) { return WorldClock.now(server) + settles(move); }

    private static int settles(ApexMove move) { return move.helpful ? HEARTS : DeathMotion.ticks(move.body, true) + 2; }

    /** Ticks from the win until the apex has fallen or its hearts are seen, which is when a scene begins if there is one. */
    static int settles(Arena a) {
        ApexMove move = a.challenge == null ? null : ApexMove.of(a.challenge.land().name(), a.befriending);
        return move == null ? HEARTS : settles(move);
    }

    /** Without a scene it is only said. */
    private static void say(Run r, List<ServerPlayer> to) {
        for (ServerPlayer p : to) p.displayClientMessage(net.minecraft.network.chat.Component.translatable("primordia.ui.grant.learnt", dev.primordia.neoforge.apexmove.ApexPowers.name(r.move)), true);
    }

    private static void tick(MinecraftServer server) {
        List<Run> runs = RUNS.get();
        if (runs.isEmpty()) return;
        long now = WorldClock.now(server);
        runs.removeIf(r -> now >= r.safe || !r.where.won() || r.stage == null && now > r.starts + 1);
        for (Run r : runs) {
            if (now == r.starts) begin(r);
            CreatureEntity apex = r.where.apex();
            if (r.stage != null && r.move.helpful && apex != null && !apex.isRemoved()) { // it stays where it was seen to bow
                apex.getNavigation().stop();
                apex.moveTo(r.stage.x(), r.stage.y(), r.stage.z(), (float) r.stage.yaw(), 0);
            }
        }
    }

    private static void begin(Run r) {
        List<ServerPlayer> there = r.where.players(), cast = r.earned.stream().filter(p -> there.contains(p) && p.isAlive() && !p.isSpectator() && !Forms.isDowned(p)).limit(GrantBeats.MOST).toList();
        if (cast.isEmpty()) return;
        r.stage = r.where.stage(r.move, r.earned.get(0), cast.size());
        if (r.stage == null) {
            say(r, cast);
            return;
        }
        if (r.arena != null) { // it is won, so nobody hides in tall wheat or a bush any more, and none of it stands before the view
            double[] mid = r.stage.at(1, 0, 4.5);
            int far = (int) Math.ceil(11 * r.stage.grown());
            BlockPos at = BlockPos.containing(mid[0], r.stage.y(), mid[2]);
            for (BlockPos p : BlockPos.betweenClosed(at.offset(-far, -2, -far), at.offset(far, 4, far))) {
                var state = r.where.level().getBlockState(p);
                if (p.distToCenterSqr(mid[0], p.getY() + 0.5, mid[2]) < far * far && state.getBlock() instanceof net.minecraft.world.level.block.BushBlock && state.getFluidState().isEmpty())
                    r.arena.change(p.immutable(), net.minecraft.world.level.block.Blocks.AIR.defaultBlockState());
            }
            clear(r, cast.size());
        }
        double[][] marks = GrantBeats.marks(cast.size());
        for (int i = 0; i < cast.size(); i++) {
            ServerPlayer p = cast.get(i);
            double[] to = r.stage.at(marks[i][0], 0, marks[i][1]);
            p.stopRiding();
            p.setDeltaMovement(0, 0, 0);
            float yaw = (float) r.stage.facing(marks[i], new double[]{0, 0});
            p.teleportTo(r.where.level(), to[0], r.where.top((int) Math.floor(to[0]), (int) Math.floor(to[2]), r.stage.y()), to[2], yaw, 0);
            p.setYBodyRot(yaw);
        }
        List<Genome> kin = r.where.kin().stream().limit(2).toList();
        for (ServerPlayer p : there) {
            GrantPayload msg = new GrantPayload(r.stage.x(), r.stage.y(), r.stage.z(), (float) r.stage.yaw(), r.move.ordinal(), r.apex, cast.stream().map(ServerPlayer::getId).toList(), r.move.helpful ? List.of() : kin);
            Net.send(p, msg);
        }
    }

    // ---- where it stands ------------------------------------------------------------------------------------------------

    private record InArena(Arena a) implements Where {
        @Override
        public ServerLevel level() { return a.level(); }

        @Override
        public boolean safe(Entity e) { return a.holds(e.blockPosition()); }

        @Override
        public List<ServerPlayer> players() { return a.players(); }

        @Override
        public CreatureEntity apex() { return a.apex(); }

        @Override
        public boolean won() { return a.phase == Arena.Phase.OVER; }

        @Override
        public List<Genome> kin() { return a.challenge.kin(); }

        @Override
        public GrantBeats.Stage stage(ApexMove move, ServerPlayer near, int players) {
            var from = a.apex() != null ? a.apex().position() : a.inPlan(near.position()).horizontalDistance() < 50 ? near.position() : a.at(0.0, 0.0, 0.0);
            double grown = GrantBeats.grown(move.body, a.apex == null ? 2 : a.apex.getScale());
            GrantBeats.Stage s = GrantBeats.find(ground(this, sea(a)), GrantBeats.sight(move.body, move.helpful, players), from.x, from.z, a.middle(), 0, 40, grown, new double[1]);
            return s != null ? s : new GrantBeats.Stage(from.x, from.y, from.z, 0, grown);
        }

        /** Holes and rubble and all. */
        @Override
        public double top(int x, int z, double none) {
            int y = a.plan.ground(x - a.middle(), z);
            if (y == 0) return none;
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, ArenaRules.FLOOR + y, z);
            for (int i = 0; i < 4 && !free(level(), at); i++) at.move(0, 1, 0);
            for (int i = 0; i < 6 && free(level(), at.below()); i++) at.move(0, -1, 0);
            boolean wet = !level().getFluidState(at).isEmpty() && a.challenge.land() != dev.primordia.neoforge.progress.ApexDesigns.Lair.REEF;
            return !free(level(), at) || free(level(), at.below()) || wet ? none : at.getY();
        }
    }

    /** Nobody is taken further than this from where they won. */
    private static final int NETHER_NEAR = 16;

    private record InNether(CreatureEntity apex, List<ServerPlayer> earned) implements Where {
        @Override
        public ServerLevel level() { return (ServerLevel) apex.level(); }

        @Override
        public boolean safe(Entity e) { return e == apex || e instanceof ServerPlayer p && earned.contains(p) && p.distanceToSqr(apex) < 48 * 48; }

        @Override
        public List<ServerPlayer> players() { return earned.stream().filter(p -> p.level() == apex.level() && p.distanceToSqr(apex) < 48 * 48).toList(); }

        @Override
        public boolean won() { return true; }

        @Override
        public List<Genome> kin() { return List.of(Presets.ALL.get("hexapod").apply(apex.getUUID()), Presets.ALL.get("starter").apply(apex.getUUID())); }

        @Override
        public GrantBeats.Stage stage(ApexMove move, ServerPlayer near, int players) {
            double[] cost = new double[1];
            GrantBeats.Stage s = GrantBeats.find(ground(this, false), GrantBeats.sight(move.body, move.helpful, players), apex.getX(), apex.getZ(), apex.getX(), apex.getZ(), NETHER_NEAR, GrantBeats.grown(move.body, apex.getScale()), cost);
            return cost[0] < 120 ? s : null; // a scene in a wall of rock is no scene
        }

        @Override
        public double top(int x, int z, double none) {
            BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, apex.getBlockY(), z);
            if (!level().hasChunkAt(at)) return none;
            for (int i = 0; i < 4 && !free(level(), at); i++) at.move(0, 1, 0);
            for (int i = 0; i < 6 && free(level(), at.below()); i++) at.move(0, -1, 0);
            var under = level().getBlockState(at.below());
            boolean hot = !level().getFluidState(at).isEmpty() || !level().getFluidState(at.below()).isEmpty() || under.is(net.minecraft.world.level.block.Blocks.MAGMA_BLOCK) || level().getBlockState(at).is(net.minecraft.tags.BlockTags.FIRE);
            return !free(level(), at) || free(level(), at.below()) || hot ? none : at.getY();
        }
    }

    /** Takes away what even the best place has before the view or where a body lies: a cactus, all of it, or dripstone. The fight there is over. */
    private static void clear(Run r, int players) {
        ServerLevel level = r.where.level();
        GrantBeats.Ground open = ground(r.where, sea(r.arena));
        for (double[] q : GrantBeats.sight(r.move.body, r.move.helpful, players)) {
            double[] p = r.stage.at(q[0], q[1], q[2]);
            if (open.open(p[0], p[1], p[2])) continue;
            BlockPos at = BlockPos.containing(p[0], p[1], p[2]);
            var what = level.getBlockState(at).getBlock();
            for (BlockPos up = at; up.getY() < at.getY() + 12 && level.getBlockState(up).is(what); up = up.above()) gone(r, up); // from the top of it down to the ground
            for (BlockPos down = at.below(); down.getY() >= r.stage.y() && level.getBlockState(down).is(what); down = down.below()) gone(r, down);
        }
    }

    private static void gone(Run r, BlockPos at) {
        r.arena.change(at.immutable(), (sea(r.arena) ? net.minecraft.world.level.block.Blocks.WATER : net.minecraft.world.level.block.Blocks.AIR).defaultBlockState());
    }

    private static boolean sea(Arena a) { return a != null && a.challenge.land() == dev.primordia.neoforge.progress.ApexDesigns.Lair.REEF; }

    /** For tests: how much of what has to be seen in this scene is hidden. */
    public static int forTestsHidden(Object apexOrArena, int players) {
        int n = 0;
        for (Run r : RUNS.get()) if (r.stage != null && (r.arena == apexOrArena || r.where.apex() == apexOrArena)) for (double[] q : GrantBeats.sight(r.move.body, r.move.helpful, players)) {
            double[] p = r.stage.at(q[0], q[1], q[2]);
            if (!ground(r.where, sea(r.arena)).open(p[0], p[1], p[2])) n++;
        }
        return n;
    }

    private static GrantBeats.Ground ground(Where w, boolean sea) {
        return new GrantBeats.Ground() {
            @Override
            public double top(int x, int z) { return w.top(x, z, Double.NaN); }

            @Override
            public boolean open(double x, double y, double z) {
                var state = w.level().getBlockState(BlockPos.containing(x, y, z));
                return state.isAir() || low(state) || sea && state.is(net.minecraft.world.level.block.Blocks.WATER); // a bush right before the view hides the whole scene
            }
        };
    }

    /** Snow no higher than a doormat hides nothing. */
    private static boolean low(net.minecraft.world.level.block.state.BlockState s) { return s.is(net.minecraft.world.level.block.Blocks.SNOW) && s.getValue(net.minecraft.world.level.block.SnowLayerBlock.LAYERS) <= 2; }

    private static boolean free(ServerLevel level, BlockPos at) { return level.getBlockState(at).getCollisionShape(level, at).isEmpty(); }

    /** For films and tests: brings them to the arena of this land's apex. */
    public static Arenas.Answer forTestsBegin(List<ServerPlayer> who, dev.primordia.neoforge.progress.ApexDesigns.Lair land, Genome design, List<Genome> kin, boolean befriend) {
        java.util.Map<ServerPlayer, List<java.util.UUID>> coming = new java.util.LinkedHashMap<>();
        for (ServerPlayer p : who) coming.put(p, List.of());
        ServerPlayer p = who.get(0);
        return Arenas.begin(coming, new Challenges.Challenge(land, java.util.UUID.randomUUID(), p.blockPosition(), design, kin, java.util.Set.of(), befriend));
    }

    /** And there it is won, with these having had their share in it: befriended, or killed by the first. */
    public static void forTestsWin(List<ServerPlayer> by) {
        Arena a = Arenas.forTestsArena(by.get(0));
        if (!a.befriending) {
            for (ServerPlayer p : by) a.harm.put(p.getUUID(), 1.0);
            a.apex.setHealth(0);
            a.apex.die(a.level().damageSources().playerAttack(by.get(0)));
            return;
        }
        for (ServerPlayer p : by) dev.primordia.neoforge.progress.Goals.apexDealt(p, a.apex, dev.primordia.neoforge.progress.Goals.CALMED);
        Arenas.over(a, true);
        after(a, true, by);
    }

    /** For films and tests: wakes the Nether's apex in its ribs and brings this player to it. */
    public static CreatureEntity forTestsNether(ServerPlayer p) {
        ServerLevel level = p.getServer().getLevel(net.minecraft.world.level.Level.NETHER);
        var valley = level.findClosestBiome3d(b -> b.is(net.minecraft.world.level.biome.Biomes.SOUL_SAND_VALLEY), new BlockPos(0, 64, 0), 2400, 32, 16);
        BlockPos at = valley == null ? null : dev.primordia.neoforge.nether.NetherApex.floor(level, valley.getFirst().getX(), valley.getFirst().getZ(), 64);
        if (at == null) return null;
        dev.primordia.neoforge.nether.NetherApex.buildRibcage(level, at);
        CreatureEntity apex = dev.primordia.neoforge.Primordia.CREATURE.get().create(level);
        apex.setGenome(dev.primordia.neoforge.progress.ApexDesigns.load(level, dev.primordia.neoforge.progress.ApexDesigns.SOUL_SAND));
        apex.setHeatproof(true);
        apex.setNoAi(true);
        apex.moveTo(at.getX() + 0.5, at.getY(), at.getZ() + 0.5, 0, 0);
        apex.setRank(dev.primordia.core.progress.StageGoals.Rank.APEX);
        p.teleportTo(level, at.getX() + 0.5, at.getY(), at.getZ() + 5.5, 180, 0);
        level.addFreshEntity(apex);
        return apex;
    }

    /** And there it is dealt with. */
    public static void forTestsNetherWin(ServerPlayer p, CreatureEntity apex, boolean befriend) {
        if (!befriend) {
            apex.setHealth(0);
            apex.die(p.damageSources().playerAttack(p));
        }
        dev.primordia.neoforge.nether.NetherApex.dealt(p, apex, befriend ? dev.primordia.neoforge.progress.Goals.CALMED : dev.primordia.neoforge.progress.Goals.DEFEATED);
        if (befriend) dev.primordia.neoforge.progress.Goals.apexCalmed(p, apex);
    }

    /** For tests: where this apex's scene is, or null while there is none. */
    public static GrantBeats.Stage forTestsStage(CreatureEntity apex) {
        for (Run r : RUNS.get()) if (r.where.apex() == apex) return r.stage;
        return null;
    }

    /** For tests: where the scene of this arena is, or null while there is none. */
    public static GrantBeats.Stage forTestsStage(Arena a) {
        for (Run r : RUNS.get()) if (r.arena == a) return r.stage;
        return null;
    }
}
