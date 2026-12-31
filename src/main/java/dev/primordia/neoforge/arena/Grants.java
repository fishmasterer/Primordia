package dev.primordia.neoforge.arena;

import dev.primordia.core.anim.DeathMotion;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.GrantBeats;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.GrantPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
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

    private static final class Run {
        final Arena arena;
        final ApexMove move;
        final Genome apex;
        final List<ServerPlayer> earned;
        final long starts, safe;
        GrantBeats.Stage stage;

        Run(Arena arena, ApexMove move, Genome apex, List<ServerPlayer> earned, long starts) {
            this.arena = arena;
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
            for (Run r : RUNS.get()) if (e.getEntity().level() == r.arena.level() && r.arena.holds(e.getEntity().blockPosition())) {
                e.setCanceled(true);
                return;
            }
        });
    }

    /** Those of them who had not dealt with this land's apex before have, just now. */
    static void after(Arena a, boolean befriended, List<ServerPlayer> earned) {
        ApexMove move = ApexMove.of(a.challenge.land().name(), befriended);
        Genome apex = a.apex == null ? null : a.apex.genome().orElse(null);
        if (move == null || earned.isEmpty()) return;
        if (!GrantBeats.known(move.body)) { // no scene yet, so it is only said
            for (ServerPlayer p : earned) p.displayClientMessage(net.minecraft.network.chat.Component.translatable("primordia.ui.grant.learnt", dev.primordia.neoforge.apexmove.ApexPowers.name(move)), true);
            return;
        }
        if (apex == null) return;
        RUNS.get().add(new Run(a, move, apex, List.copyOf(earned), WorldClock.now(a.level().getServer()) + (befriended ? HEARTS : DeathMotion.ticks(move.body, true) + 2)));
    }

    private static void tick(MinecraftServer server) {
        List<Run> runs = RUNS.get();
        if (runs.isEmpty()) return;
        long now = WorldClock.now(server);
        runs.removeIf(r -> now >= r.safe || r.arena.phase != Arena.Phase.OVER || r.stage == null && now > r.starts + 1);
        for (Run r : runs) {
            if (now == r.starts) begin(r);
            CreatureEntity apex = r.arena.apex();
            if (r.stage != null && r.move.helpful && apex != null) { // it stays where it was seen to bow
                apex.getNavigation().stop();
                apex.moveTo(r.stage.x(), r.stage.y(), r.stage.z(), (float) r.stage.yaw(), 0);
            }
        }
    }

    private static void begin(Run r) {
        List<ServerPlayer> there = r.arena.players(), cast = r.earned.stream().filter(p -> there.contains(p) && p.isAlive() && !p.isSpectator() && !Forms.isDowned(p)).limit(GrantBeats.MOST).toList();
        if (cast.isEmpty()) return;
        r.stage = stage(r);
        double[][] marks = GrantBeats.marks(cast.size());
        for (int i = 0; i < cast.size(); i++) {
            ServerPlayer p = cast.get(i);
            double[] to = r.stage.at(marks[i][0], 0, marks[i][1]);
            p.stopRiding();
            p.setDeltaMovement(0, 0, 0);
            float yaw = (float) r.stage.facing(marks[i], new double[]{0, 0});
            p.teleportTo(r.arena.level(), to[0], top(r.arena, (int) Math.floor(to[0]), (int) Math.floor(to[2]), r.stage.y()), to[2], yaw, 0);
            p.setYBodyRot(yaw);
        }
        List<Genome> kin = r.arena.challenge.kin().stream().limit(2).toList();
        for (ServerPlayer p : there) {
            GrantPayload msg = new GrantPayload(r.stage.x(), r.stage.y(), r.stage.z(), (float) r.stage.yaw(), r.move.ordinal(), r.apex, cast.stream().map(ServerPlayer::getId).toList(), r.move.helpful ? List.of() : kin);
            Net.send(p, msg);
        }
    }

    // ---- where it stands ------------------------------------------------------------------------------------------------

    private static GrantBeats.Stage stage(Run r) {
        Arena a = r.arena;
        ServerPlayer near = r.earned.get(0);
        var from = a.apex() != null ? a.apex().position() : a.inPlan(near.position()).horizontalDistance() < 50 ? near.position() : a.at(0.0, 0.0, 0.0);
        double grown = GrantBeats.grown(r.move.body, a.apex == null ? 2 : a.apex.getScale());
        GrantBeats.Stage s = GrantBeats.find(new GrantBeats.Ground() {
            @Override
            public double top(int x, int z) { return Grants.top(a, x, z, Double.NaN); }

            @Override
            public boolean open(double x, double y, double z) {
                BlockPos at = BlockPos.containing(x, y, z);
                var state = a.level().getBlockState(at);
                return state.isAir(); // a bush right before the view hides the whole scene
            }
        }, from.x, from.z, a.middle(), 0, 40, grown, new double[1]);
        return s != null ? s : new GrantBeats.Stage(from.x, from.y, from.z, 0, grown);
    }

    /** The height of the ground there as it is now, holes and rubble and all, or {@code none}. */
    private static double top(Arena a, int x, int z, double none) {
        int y = a.plan.ground(x - a.middle(), z);
        if (y == 0) return none;
        BlockPos.MutableBlockPos at = new BlockPos.MutableBlockPos(x, ArenaRules.FLOOR + y, z);
        for (int i = 0; i < 4 && !free(a, at); i++) at.move(0, 1, 0);
        for (int i = 0; i < 6 && free(a, at.below()); i++) at.move(0, -1, 0);
        return !free(a, at) || free(a, at.below()) || !a.level().getFluidState(at).isEmpty() ? none : at.getY();
    }

    private static boolean free(Arena a, BlockPos at) { return a.level().getBlockState(at).getCollisionShape(a.level(), at).isEmpty(); }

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

    /** For tests: where the scene of this arena is, or null while there is none. */
    public static GrantBeats.Stage forTestsStage(Arena a) {
        for (Run r : RUNS.get()) if (r.arena == a) return r.stage;
        return null;
    }
}
