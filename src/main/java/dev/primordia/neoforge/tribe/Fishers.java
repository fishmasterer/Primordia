package dev.primordia.neoforge.tribe;

import dev.primordia.core.claim.Claimant;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.job.Ladder;
import dev.primordia.core.job.Reason;
import dev.primordia.core.job.Tasks;
import dev.primordia.core.tribe.FishingRules;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.job.Activities;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import dev.primordia.core.tribe.TribeGear;
import dev.primordia.core.tribe.TribeWork;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The tribe's Fisher (brief T3, rules: {@link FishingRules}): finds open water near the camp, fishes from the bank
 * and carries the catch to the store. Each spot's day's catch is one number on the server, so two tribes on one pond
 * share it, first come; it refills at dawn. Water inside another side's land is not fished.
 */
public final class Fishers {
    private Fishers() {}

    /** Each spot's catch today. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<FishingRules.Spot, FishingRules.Catch>> CATCH = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: it refills each dawn anyway, so a restart only refills it early

    /** Whether {@code p} is the middle of a fishing spot: water {@link FishingRules#POOL} wide, {@link FishingRules#DEPTH} deep, open above. */
    public static boolean spot(ServerLevel level, BlockPos p) {
        if (!water(level, p) || !level.getBlockState(p.above()).isAir()) return false;
        for (int d = 1; d < FishingRules.DEPTH; d++) if (!water(level, p.below(d))) return false;
        int r = FishingRules.POOL / 2;
        for (int dx = -r; dx <= r; dx++)
            for (int dz = -r; dz <= r; dz++) if (!water(level, p.offset(dx, 0, dz))) return false;
        return true;
    }

    private static boolean water(ServerLevel level, BlockPos p) {
        var f = level.getFluidState(p);
        return f.is(FluidTags.WATER) && f.isSource();
    }

    /** Whether the tribe may fish here: unclaimed water or its own land, never another side's (brief T3, Multiplayer). */
    static boolean mayFish(MinecraftServer server, ServerLevel level, Tribe t, BlockPos p) {
        Optional<Claimant> owner = Claims.ownerAt(server, level.dimension(), p);
        return owner.isEmpty() || (Claimant.SETTLEMENT.equals(owner.get().kind()) && owner.get().id().equals(t.id()));
    }

    static FishingRules.Spot spotOf(ServerLevel level, BlockPos p) {
        return FishingRules.Spot.at(level.dimension().location().toString(), p.getX(), p.getZ());
    }

    /** Food left at this spot today. */
    public static int left(ServerLevel level, BlockPos p) {
        return CATCH.get().getOrDefault(spotOf(level, p), FishingRules.Catch.FRESH).left(WorldClock.day(level.getServer()));
    }

    /** Takes up to {@code want} food from the spot; returns what was caught. */
    public static int take(ServerLevel level, BlockPos p, int want) {
        FishingRules.Spot s = spotOf(level, p);
        FishingRules.Took took = CATCH.get().getOrDefault(s, FishingRules.Catch.FRESH).take(WorldClock.day(level.getServer()), want);
        CATCH.get().put(s, took.after());
        return took.food();
    }

    /**
     * The spot a fisher goes to: the nearest spot the chief pinned that still has fish today (brief T3 extra), else the
     * nearest spot with fish left that the tribe may use, near the fisher first, then anywhere in reach of the Totem.
     */
    static Optional<BlockPos> find(CreatureEntity c, Tribe t) {
        ServerLevel level = (ServerLevel) c.level();
        BlockPos totem = Tribes.totemPos(t);
        java.util.function.Predicate<BlockPos> ok = p -> p.closerThan(totem, FishingRules.REACH) && spot(level, p)
                && left(level, p) > 0 && mayFish(level.getServer(), level, t, p);
        Optional<BlockPos> sent = CrewOrders.spot(c).flatMap(at -> BlockPos.findClosestMatch(at, 12, 4, ok)).map(BlockPos::immutable);
        if (sent.isPresent()) return sent; // told on the wheel to work there
        Optional<BlockPos> pinned = pinned(level, t).stream().filter(ok)
                .min(java.util.Comparator.comparingDouble(p -> p.distSqr(c.blockPosition())));
        if (pinned.isPresent()) return pinned;
        Optional<BlockPos> near = BlockPos.findClosestMatch(c.blockPosition(), 12, 4, ok).map(BlockPos::immutable);
        return near.isPresent() ? near : BlockPos.findClosestMatch(totem, FishingRules.REACH, 6, ok).map(BlockPos::immutable);
    }

    /** A gatherer of a tribe with the six jobs, at work: it fishes when nothing is ripe. */
    static boolean gathers(CreatureEntity c) {
        return TribeGoals.doing(c, dev.primordia.core.sim.Roles.GATHERER) && TribeRoles.folds(c.getServer(), TribeGoals.tribe(c).orElseThrow().id());
    }

    /** What each gatherer last found to fish, and until when that stands: the look scans water, so it is not made each time. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<java.util.UUID, Found>> FOUND = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: seconds long

    private record Found(Optional<BlockPos> at, long until) {}

    /** The water a gatherer would fish: a spot within {@link FishingRules#GATHERER_REACH} of it, or one the chief pinned. */
    static Optional<BlockPos> near(CreatureEntity c, Tribe t) {
        long now = c.level().getGameTime();
        Found was = FOUND.get().get(c.getUUID());
        if (was != null && now < was.until() && was.at().map(p -> left((ServerLevel) c.level(), p) > 0).orElse(true)) return was.at();
        Optional<BlockPos> at = spotsInReach((ServerLevel) c.level(), t) == 0 ? Optional.empty()
                : find(c, t).filter(p -> p.closerThan(c.blockPosition(), FishingRules.GATHERER_REACH) || pinned((ServerLevel) c.level(), t).contains(p));
        FOUND.get().put(c.getUUID(), new Found(at, now + (at.isPresent() ? 400 : 1200)));
        return at;
    }

    /** It can't get to that water: it does something else for a while. */
    private static void giveUp(CreatureEntity c) {
        FOUND.get().put(c.getUUID(), new Found(Optional.empty(), c.level().getGameTime() + dev.primordia.core.tribe.TribeWorkRules.AVOID_TICKS));
    }

    /** For tests: the spot this member would fish now. */
    public static Optional<BlockPos> forTestsFind(CreatureEntity c, Tribe t) {
        return find(c, t);
    }

    /** Cleared between game tests. */
    public static void reset() {
        CATCH.get().clear();
        COUNTED.get().clear();
        FOUND.get().clear();
    }

    // ---- pinned spots (brief T3 extra: "the chief can pin up to 3") ---------------------------------------------

    /** The tribe's pinned spots in this world, as blocks. */
    static List<BlockPos> pinned(ServerLevel level, Tribe t) {
        String dim = level.dimension().location().toString();
        List<BlockPos> out = new ArrayList<>();
        for (TribeGear.Spot s : TribeRoles.work(level.getServer(), t).gear().pins())
            if (s.dim().equals(dim)) out.add(new BlockPos(s.x(), s.y(), s.z()));
        return out;
    }

    /** What pinning did, for the line the chief sees. */
    public enum Pin { PINNED, UNPINNED, FULL, NOT_WATER, TOO_FAR, NOT_YOURS }

    /**
     * The chief pins the fishing spot at {@code clicked} (any block of the pond), or unpins it if it is pinned. Only open
     * water a fisher could use: a spot within {@link FishingRules#REACH} of the Totem and never in another side's land.
     */
    public static Pin pin(MinecraftServer server, ServerLevel level, Tribe t, BlockPos clicked) {
        BlockPos totem = Tribes.totemPos(t);
        Optional<BlockPos> at = BlockPos.findClosestMatch(clicked, 2, 1, p -> spot(level, p)).map(BlockPos::immutable);
        if (at.isEmpty()) return Pin.NOT_WATER;
        BlockPos p = at.get();
        if (!level.dimension().location().toString().equals(t.totem().dim()) || !p.closerThan(totem, FishingRules.REACH)) return Pin.TOO_FAR;
        if (!mayFish(server, level, t, p)) return Pin.NOT_YOURS;
        TribeWorkData data = TribeWorkData.get(server);
        TribeWork w = data.of(t);
        TribeGear.Spot s = new TribeGear.Spot(level.dimension().location().toString(), p.getX(), p.getY(), p.getZ());
        boolean had = w.gear().pins().stream().anyMatch(o -> FishingRules.sameSpot(o, s));
        TribeGear g = w.gear().togglePin(s);
        if (g == w.gear()) return Pin.FULL;
        data.put(w.withGear(g));
        COUNTED.get().remove(t.id());
        return had ? Pin.UNPINNED : Pin.PINNED;
    }

    /** Sneak and use a fishing rod on water: the chief pins or unpins that fishing spot for the tribe's fishers. */
    static void onRod(PlayerInteractEvent.RightClickItem e) {
        if (!(e.getEntity() instanceof ServerPlayer p) || !p.isShiftKeyDown() || !(e.getLevel() instanceof ServerLevel level)
                || !e.getItemStack().is(Items.FISHING_ROD)) return;
        Optional<Tribe> t = TribeRoles.commandedBy(p).filter(x -> TribeRoles.mayCommand(p, x));
        if (t.isEmpty()) return;
        Vec3 eye = p.getEyePosition();
        Vec3 to = eye.add(p.getLookAngle().scale(20));
        BlockHitResult hit = level.clip(new ClipContext(eye, to, ClipContext.Block.OUTLINE, ClipContext.Fluid.SOURCE_ONLY, p));
        if (hit.getType() != HitResult.Type.BLOCK || !level.getFluidState(hit.getBlockPos()).is(FluidTags.WATER)) return;
        e.setCanceled(true);
        e.setCancellationResult(InteractionResult.SUCCESS);
        Pin r = pin(p.server, level, t.get(), hit.getBlockPos());
        int n = TribeRoles.work(p.server, t.get()).gear().pins().size();
        Notify.bar(p, r == Pin.PINNED || r == Pin.UNPINNED ? Notify.Tone.NEWS : Notify.Tone.NOTE,
                "tribe.fishers.pin." + r.name().toLowerCase(java.util.Locale.ROOT), n, FishingRules.PINS, FishingRules.REACH);
        if (r == Pin.PINNED) level.sendParticles(ParticleTypes.FISHING, hit.getLocation().x, hit.getLocation().y + 0.2, hit.getLocation().z, 12, 0.6, 0.1, 0.6, 0.02);
    }

    /** The Huts tab's line on pinned spots: "Fishing spots pinned: 2 of 3, at (12, -40), (30, 8)". Empty with no Larder and no pins. */
    public static String line(MinecraftServer server, Tribe t) {
        List<TribeGear.Spot> pins = TribeRoles.work(server, t).gear().pins();
        if (pins.isEmpty()) return TribeRoles.work(server, t).built(dev.primordia.core.tribe.HutKind.LARDER) > 0
                ? "No fishing spots pinned: sneak and use a fishing rod on a pond to pin up to " + FishingRules.PINS : "";
        StringBuilder at = new StringBuilder();
        for (TribeGear.Spot s : pins) at.append(at.isEmpty() ? "" : ", ").append('(').append(s.x()).append(", ").append(s.z()).append(')');
        return "Fishing spots pinned: " + pins.size() + " of " + FishingRules.PINS + ", at " + at;
    }

    // ---- spots in reach, for Auto (brief T3 extra: Auto sets the Fisher) ------------------------------------------

    /** Each tribe's count of spots with fish in reach, and the game time it was counted. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<java.util.UUID, long[]>> COUNTED = dev.primordia.neoforge.util.ServerScoped.of(HashMap::new); // memory-only: a count of water, made again after a restart
    /** How long a count stands: water rarely moves, and a scan of the camp's reach is not free. */
    static final int COUNT_TICKS = 6000;
    /** Spots counted at most: Auto never wants more fishers than this. */
    static final int COUNT_CAP = 4;

    /**
     * Fishing spots with fish left today within reach of the Totem that the tribe may use (pinned or found, one per
     * {@link FishingRules#CELL} square), up to {@link #COUNT_CAP}. Counted at most every {@link #COUNT_TICKS}.
     */
    public static int spotsInReach(ServerLevel level, Tribe t) {
        long now = level.getGameTime();
        long[] c = COUNTED.get().get(t.id());
        if (c != null && now - c[1] < COUNT_TICKS) return (int) c[0];
        int n = count(level, t);
        COUNTED.get().put(t.id(), new long[]{n, now});
        return n;
    }

    private static int count(ServerLevel level, Tribe t) {
        BlockPos totem = Tribes.totemPos(t);
        java.util.Set<FishingRules.Spot> seen = new java.util.HashSet<>();
        for (BlockPos p : pinned(level, t))
            if (p.closerThan(totem, FishingRules.REACH) && spot(level, p) && left(level, p) > 0 && mayFish(level.getServer(), level, t, p)) seen.add(spotOf(level, p));
        int r = FishingRules.REACH;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        for (int dx = -r; dx <= r && seen.size() < COUNT_CAP; dx++)
            for (int dz = -r; dz <= r && seen.size() < COUNT_CAP; dz++) {
                if (dx * dx + dz * dz > r * r) continue;
                int x = totem.getX() + dx, z = totem.getZ() + dz;
                FishingRules.Spot cell = FishingRules.Spot.at(level.dimension().location().toString(), x, z);
                if (seen.contains(cell) || !level.hasChunkAt(m.set(x, totem.getY(), z))) continue;
                for (int dy = 4; dy >= -8; dy--) {
                    m.set(x, totem.getY() + dy, z);
                    if (!water(level, m)) continue;
                    BlockPos p = m.immutable();
                    if (spot(level, p) && left(level, p) > 0 && mayFish(level.getServer(), level, t, p)) seen.add(cell);
                    break; // the top water of this column decides it
                }
            }
        return Math.min(COUNT_CAP, seen.size());
    }

    static final class FishGoal extends Goal {
        private final CreatureEntity c;
        private BlockPos target;
        private int work, searchCooldown, wait, shown;
        /** canUse checks about every 10 ticks, so this many checks is about a minute. */
        private static final int NO_WATER_CHECKS = 120;
        private final dev.primordia.core.tribe.TribeWorkRules.Progress walk = new dev.primordia.core.tribe.TribeWorkRules.Progress();

        FishGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        /** Set while a gatherer fishes, not a town's fisher. */
        private boolean gatherer;

        private boolean fishes() {
            if (c.getTarget() != null) return false;
            gatherer = gathers(c);
            return gatherer || TribeGoals.doing(c, JobCatalogue.FISHER);
        }

        private Optional<BlockPos> look(Tribe t) {
            if (!gatherer) return find(c, t);
            // Ripe crops come first: the harvest goal takes them.
            ServerLevel level = (ServerLevel) c.level();
            return FoodSpots.of(level, t).ripe(level, c.blockPosition(), p -> true) != null ? Optional.empty() : near(c, t);
        }

        private String job() {
            return gatherer ? dev.primordia.core.sim.Roles.GATHERER : JobCatalogue.FISHER;
        }

        @Override
        public boolean canUse() {
            if (--wait > 0) return false;
            wait = 5;
            if (!fishes()) return false;
            if (TribeGoals.carried(c) > 0) return true;
            if (--searchCooldown > 0) return false;
            searchCooldown = 10;
            target = TribeGoals.tribe(c).flatMap(this::look).orElse(null);
            walk.reset();
            if (target == null && !gatherer) {
                TribeGoals.report(c, Tasks.FISH, Reason.NOTHING_RIPE);
                searchCooldown = NO_WATER_CHECKS; // no water in reach: look again in about a minute, not every few seconds
            }
            return target != null;
        }

        @Override
        public boolean canContinueToUse() {
            return fishes() && (target != null || TribeGoals.carried(c) > 0);
        }

        @Override
        public void stop() {
            target = null;
            shown = 0;
            c.getNavigation().stop();
            c.setActivity(dev.primordia.core.anim.Activity.NONE);
            if (gatherer && c.tribeTool().equals(dev.primordia.core.tribe.HutKind.toolOf(JobCatalogue.FISHER)))
                TribeGoals.tribe(c).ifPresent(t -> show(t, TribeRoles.roleOf(t, c.getUUID())));
        }

        /** The spear in its hand while it fishes, its basket after. Under the alarm it has a weapon, and keeps it. */
        private void show(Tribe t, String role) {
            if (TribeTools.held(c).isPresent()) return;
            c.setTribeTool(TribeRoles.toolFor(role, t.find(c.getUUID()).filter(dev.primordia.core.tribe.TribeMember::kin).isPresent(), TribeRoles.work(c.getServer(), t)));
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            Optional<Tribe> ot = TribeGoals.tribe(c);
            if (ot.isEmpty()) return;
            Tribe t = ot.get();
            ServerLevel level = (ServerLevel) c.level();
            if (shown > 0 && target != null) { // the fish is held up a moment, which counts toward the next one
                shown--;
                work++;
                c.workAt(Vec3.atCenterOf(target), dev.primordia.core.anim.Activity.CATCH);
                return;
            }
            if (target == null || TribeGoals.carried(c) >= dev.primordia.core.tribe.TribeWorkRules.CARRY_FOOD) {
                if (TribeGoals.goHome(c, t, true)) {
                    target = look(t).orElse(null);
                    walk.reset();
                }
                return;
            }
            if (left(level, target) <= 0) { // fished out for today: try other water
                target = look(t).orElse(null);
                walk.reset();
                return;
            }
            double far = TribeGoals.dist(c, target);
            if (far > dev.primordia.core.tribe.TribeWorkRules.reach(3.5, c.getBbWidth())) {
                if (walk.stuck(far)) {
                    if (gatherer) giveUp(c);
                    target = null; // can't reach the bank: home with what it has, then look again
                    return;
                }
                TribeGoals.walkTo(c, target, 1.0);
                work = 0;
                c.setActivity(dev.primordia.core.anim.Activity.NONE);
                return;
            }
            c.getNavigation().stop();
            c.workAt(Vec3.atCenterOf(target), dev.primordia.core.anim.Activity.FISH);
            if (gatherer) show(t, JobCatalogue.FISHER);
            Activities.working(c, job(), Ladder.Rung.JOB, Tasks.FISH);
            double skill = TribeRoles.skill(c, JobCatalogue.FISHER);
            if (gatherer) skill = Math.max(skill, TribeRoles.skill(c, job())); // whichever it is better at
            if (++work < dev.primordia.core.job.DayRoutine.faster(dev.primordia.core.tribe.TribeWorkRules.ticksFor(FishingRules.CATCH_TICKS, skill))) return;
            work = 0;
            int got = take(level, target, FishingRules.perCatch(skill));
            if (got <= 0) return;
            TribeGoals.carry(c, got);
            shown = dev.primordia.core.anim.WorkMoves.CATCH_TICKS;
            level.playSound(null, target, PrimordiaSounds.TRIBE_FISH.get(), SoundSource.NEUTRAL, 0.6f, 1.0f);
            level.sendParticles(ParticleTypes.SPLASH, target.getX() + 0.5, target.getY() + 1, target.getZ() + 0.5, 6, 0.3, 0.1, 0.3, 0.1);
        }
    }
}
