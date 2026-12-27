package dev.primordia.neoforge.tribe;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.anim.WorkMoves;
import dev.primordia.core.job.Ladder;
import dev.primordia.core.job.Tasks;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.job.Activities;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.block.BarrelBlock;
import net.minecraft.world.level.block.Blocks;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The trader's walk (job system step 6): a trade run to a rival whose camp is near and loaded is walked, so you can
 * watch it and escort it. The trader carries the load from the Larder to the camp, hands it over there, and walks back.
 * A run to a far or unloaded camp, or one that takes too long, is worked out in the background as before.
 */
public final class TraderWalk {
    private TraderWalk() {}

    /** A camp further than this from the trader is too far to walk to. */
    static final int WALK_RANGE = 160;
    /** A walk that takes longer than this (five minutes) is finished in the background. */
    static final int MAX_TICKS = 6_000;
    /** Close enough to the camp's Totem to hand over. */
    static final double HAND_OVER = 5;

    /** {@code hand}: the load is one the chief handed the trader (the rival's ask), which always counts. */
    /** {@code deal}: the number of the rival's deal a handed load was for, so it counts only if that deal is still open. */
    record Trip(UUID tribe, UUID rival, BlockPos camp, long started, boolean back, boolean hand, int deal) {
        Trip home() { return new Trip(tribe, rival, camp, started, true, hand, deal); }
    }

    /** trader → its trip. */
    private static final ServerScoped<Map<UUID, Trip>> TRIPS = ServerScoped.of(() -> new HashMap<>()); // memory-only: a walk in progress; on a restart its load is handed over in the background (see stopping)

    public static void register() {
        WorldClock.every(100, TraderWalk::sweep);
        net.neoforged.neoforge.common.NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.server.ServerStoppingEvent e) -> stopping(e.getServer()));
    }

    /** Whether this trader is out on a walk (outbound or home). */
    static boolean away(UUID trader) {
        return TRIPS.get().containsKey(trader);
    }

    /** Whether a load is on its way to this rival now. */
    static boolean bound(UUID rival) {
        for (Trip t : TRIPS.get().values()) if (!t.back() && t.rival().equals(rival)) return true;
        return false;
    }

    /** Sends the trader walking to the rival's camp, if the trader and the camp are both loaded and near. */
    static boolean send(MinecraftServer server, Tribe t, UUID trader, RivalTribe r) {
        return send(server, t, trader, r, false);
    }

    /** As {@link #send(MinecraftServer, Tribe, UUID, RivalTribe)}; {@code hand} marks a load the chief handed over. */
    static boolean send(MinecraftServer server, Tribe t, UUID trader, RivalTribe r, boolean hand) {
        if (!r.placed()) return false;
        ServerLevel level = Tribes.levelOf(server, t);
        if (level == null || !level.dimension().location().toString().equals(r.camp().dim())) return false;
        if (!(level.getEntity(trader) instanceof CreatureEntity c) || !c.isAlive() || c.isDowned()) return false;
        if (!LowTribes.comes(level, t, r)) return false; // no way between the land and the sea on foot
        BlockPos camp = new BlockPos(r.camp().x(), r.camp().y(), r.camp().z());
        if (!level.isLoaded(camp) || !c.blockPosition().closerThan(camp, WALK_RANGE)) return false;
        TRIPS.get().put(trader, new Trip(t.id(), r.id(), camp, level.getGameTime(), false, hand, r.trade().deal()));
        return true;
    }

    /** Hands a trip's load over where it stands: at the camp, or in the background. */
    static void handOver(MinecraftServer server, Trip trip) {
        TribeSavedData.get(server).get(trip.tribe()).ifPresent(t -> {
            if (trip.hand()) Rivals.deliveredByHand(server, t, trip.rival(), trip.deal());
            else Rivals.delivered(server, t, trip.rival());
        });
    }

    /** Trips whose trader is gone, or that ran too long, finish in the background. */
    static void sweep(MinecraftServer server) {
        Iterator<Map.Entry<UUID, Trip>> it = TRIPS.get().entrySet().iterator();
        while (it.hasNext()) {
            var e = it.next();
            Trip trip = e.getValue();
            Optional<Tribe> t = TribeSavedData.get(server).get(trip.tribe());
            ServerLevel level = t.map(x -> Tribes.levelOf(server, x)).orElse(null);
            boolean gone = level == null || !(level.getEntity(e.getKey()) instanceof CreatureEntity c) || !c.isAlive()
                    || t.map(x -> !TribeRoles.roleOf(x, e.getKey()).equals(Roles.TRADER)).orElse(true);
            boolean late = level != null && level.getGameTime() - trip.started() > MAX_TICKS;
            if (gone || late) {
                it.remove();
                if (!trip.back()) handOver(server, trip);
            }
        }
    }

    static void stopping(MinecraftServer server) {
        for (Trip trip : TRIPS.get().values()) if (!trip.back()) handOver(server, trip);
        TRIPS.get().clear();
    }

    static final class WalkGoal extends Goal {
        private final CreatureEntity c;
        private boolean giving;
        private int gave;

        WalkGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        @Override
        public boolean canUse() {
            return c.getTarget() == null && away(c.getUUID()) && TribeGoals.doing(c, Roles.TRADER);
        }

        @Override
        public boolean canContinueToUse() {
            return giving && c.lifting() && c.getTarget() == null || canUse();
        }

        /** The load, on the ground before it for a moment. */
        private void setDown() {
            var ahead = net.minecraft.world.phys.Vec3.directionFromRotation(0, c.yBodyRot).scale(c.getBbWidth() / 2 + 0.6);
            dev.primordia.neoforge.civ.TownScenes.setDown((ServerLevel) c.level(), Blocks.BARREL.defaultBlockState().setValue(BarrelBlock.FACING, Direction.UP), c.position().add(ahead), 80, 0.4);
        }

        @Override
        public void stop() {
            if (giving && gave <= WorkMoves.GIVEN && c.isAlive() && !c.isRemoved()) setDown(); // called away: it leaves the load there
            giving = false;
            c.getNavigation().stop();
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            Trip trip = TRIPS.get().get(c.getUUID());
            Optional<Tribe> t = TribeGoals.tribe(c);
            if (trip == null || t.isEmpty()) return;
            if (c.tickCount % Ladder.THINK_TICKS == 0) Activities.working(c, Roles.TRADER, Ladder.Rung.JOB, Tasks.TRADE);
            if (!trip.back()) {
                if (TribeGoals.dist(c, trip.camp()) > HAND_OVER) {
                    TribeGoals.walkTo(c, trip.camp(), 1.0);
                    return;
                }
                TRIPS.get().put(c.getUUID(), trip.home());
                c.busy(Activity.GIVE, WorkMoves.GIVE_TICKS);
                giving = true;
                gave = 0;
                if (c.getServer() != null) handOver(c.getServer(), trip);
                return;
            }
            if (giving) { // it sets the goods down before it goes
                if (c.lifting()) {
                    c.workAt(net.minecraft.world.phys.Vec3.atCenterOf(trip.camp()), Activity.GIVE);
                    if (++gave == WorkMoves.GIVEN + 1) setDown();
                    return;
                }
                giving = false;
                c.celebrate();
            }
            BlockPos home = Tribes.totemPos(t.get());
            if (TribeGoals.dist(c, home) > HAND_OVER) TribeGoals.walkTo(c, home, 1.0);
            else TRIPS.get().remove(c.getUUID());
        }
    }

    /** For game tests: this trader is on its way with a load to a camp here. */
    public static void forTestsSend(Tribe t, CreatureEntity trader, UUID rival, BlockPos camp) {
        TRIPS.get().put(trader.getUUID(), new Trip(t.id(), rival, camp, trader.level().getGameTime(), false, false, 0));
    }

    /** For game tests. */
    static void forget(UUID trader) {
        TRIPS.get().remove(trader);
    }
}
