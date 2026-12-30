package dev.primordia.neoforge.tribe;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.tribe.HutKind;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeLifeRules;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Hunters and guards take their weapon at the Armoury: when they get one, and again each morning, they walk there and
 * take it down. A chore of peace and only shown: at a foe, a raid, the alarm or any order but Work the weapon is in
 * their hands at once, and so it is when the walk takes too long, so no fight ever finds them without it.
 */
public final class ArmFetch {
    private ArmFetch() {}

    /** The most a walk to the Armoury may take, and how far from it one still goes. */
    static final int MOST_TICKS = 30 * 20, FAR = 48;
    private static final int LOOK = 10;

    private record Errand(CreatureEntity who, String tool, BlockPos at, long until) {}

    private static final ServerScoped<Map<UUID, Errand>> ERRANDS = ServerScoped.of(HashMap::new); // memory-only: a walk of seconds, and the weapon is handed out again after a load
    private static final ServerScoped<Map<UUID, Long>> LAST = ServerScoped.of(HashMap::new); // memory-only: the day each last went

    /** The tool to save for a body: what it is on its way to fetch, so one saved on the walk comes back armed. */
    public static String kept(CreatureEntity c) {
        Errand e = ERRANDS.get().get(c.getUUID());
        return e != null && e.who == c ? e.tool : c.tribeTool();
    }

    static void register() { WorldClock.every(LOOK, ArmFetch::tick); }

    /** Whether a member goes to fetch {@code tool} now, or is on its way to. If not, it holds it at once. */
    static boolean sent(ServerLevel level, Tribe t, CreatureEntity c, String tool) {
        Errand e = ERRANDS.get().get(c.getUUID());
        if (e != null && e.who == c && e.tool.equals(tool) && !over(level, e)) return true;
        ERRANDS.get().remove(c.getUUID());
        long day = WorldClock.day(level.getServer());
        Long last = LAST.get().get(c.getUUID());
        boolean morning = last != null && last != day && TribeLife.phase(c) == TribeLifeRules.Phase.DAY;
        if (c.tribeTool().equals(tool) && !morning) {
            LAST.get().putIfAbsent(c.getUUID(), day);
            return false;
        }
        Optional<BlockPos> at = armoury(level, t, c);
        if (at.isEmpty() || !calm(c)) return false;
        LAST.get().put(c.getUUID(), day);
        ERRANDS.get().put(c.getUUID(), new Errand(c, tool, at.get(), level.getGameTime() + MOST_TICKS));
        c.setTribeTool("");
        return true;
    }

    /** The nearest Armoury (an old weapon rack is one too) this member could walk to. */
    private static Optional<BlockPos> armoury(ServerLevel level, Tribe t, CreatureEntity c) {
        return HutLife.armouries(level, t).stream().map(HutLife.Place::floor).filter(p -> p.closerToCenterThan(c.position(), FAR))
                .min(Comparator.comparingDouble(p -> p.distToCenterSqr(c.position())));
    }

    /** Free for camp life ({@link TribeLife#free}: on the Work order, no foe), and no raid or alarm. */
    private static boolean calm(CreatureEntity c) {
        return (c.getLastHurtByMob() == null || c.getLastHurtByMobTimestamp() < c.tickCount - 100)
                && TribeLife.free(c).filter(t -> RivalRaids.raidOn(t.id()).isEmpty() && !TribeRoles.work(c.getServer(), t).gear().toArms()).isPresent();
    }

    private static boolean over(ServerLevel level, Errand e) {
        return level.getGameTime() > e.until || e.who.isRemoved() || !e.who.isAlive() || !calm(e.who);
    }

    /** Whoever can't go on with the walk has its weapon where it stands. */
    static void tick(MinecraftServer server) {
        ERRANDS.get().values().removeIf(e -> {
            if (!(e.who.level() instanceof ServerLevel level) || !over(level, e)) return false;
            if (!e.who.isRemoved()) e.who.setTribeTool(e.tool);
            return true;
        });
    }

    /** The walk, and taking the weapon down. */
    static final class FetchGoal extends TribeLife.Slow {
        private static final int TAKE_TICKS = 16;
        private int taking;

        FetchGoal(CreatureEntity c) { super(c); }

        private Errand mine() {
            Errand e = ERRANDS.get().get(c.getUUID());
            return e == null || e.who != c ? null : e;
        }

        @Override
        public boolean canUse() { return !slow() && mine() != null; }

        @Override
        public boolean canContinueToUse() { return mine() != null; }

        @Override
        public void start() { taking = 0; }

        @Override
        public void tick() {
            Errand e = mine();
            if (e == null) return;
            TribeLife.free(c).ifPresent(t -> dev.primordia.neoforge.job.Activities.working(c, TribeRoles.roleOf(t, c.getUUID()), dev.primordia.core.job.Ladder.Rung.ROUTINE, "arm"));
            Vec3 at = Vec3.atBottomCenterOf(e.at);
            if (taking == 0 && TribeLife.off(c, at, 1.8 + c.getBbWidth() / 2)) {
                TribeLife.moveTo(c, at, 1.0);
                return;
            }
            c.getNavigation().stop();
            c.getLookControl().setLookAt(at.x, at.y + 1, at.z);
            c.setActivity(Activity.HARVEST);
            if (++taking < TAKE_TICKS) return;
            c.setTribeTool(e.tool);
            c.level().playSound(null, c.blockPosition(), SoundEvents.ARMOR_EQUIP_LEATHER.value(), SoundSource.NEUTRAL, 0.7f, 1.0f);
            ERRANDS.get().remove(c.getUUID());
        }
    }
}
