package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.CompanionRules;
import dev.primordia.core.companion.Order;
import dev.primordia.core.companion.SenseRules;
import dev.primordia.core.companion.SenseRules.Danger;
import dev.primordia.core.companion.SenseRules.Sense;
import dev.primordia.core.companion.Stalk;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * One player's pack noticing danger before they do ({@link SenseRules}): the companion whose senses catch it stops and
 * stares at it ({@link AlertGoal}). One at a time, once for each danger, and never while they fight or stalk. Not saved.
 */
public final class PackSenses {
    private static final int EVERY_TICKS = 20;
    /** As far as the sharpest senses reach. */
    private static final double REACH = 32;
    /** Companions this near their owner count. */
    private static final double PACK = 12;
    /** So long after a blow given or taken the fight is still on (ticks). */
    private static final int FIGHT = 100;

    private static final ServerScoped<Map<UUID, PackSenses>> PACKS = ServerScoped.perPlayer(HashMap::new); // memory-only: what was shown lately

    /** Dangers shown, and when each was last about. */
    private final Map<UUID, Long> shown = new HashMap<>();
    private long quietUntil;
    @Nullable private Cue cue;

    /** {@code by} shows its owner {@code danger} until {@code until}. */
    record Cue(CreatureEntity by, LivingEntity danger, Sense sense, long until) {}

    public static void register() {
        WorldClock.everyPlayer(EVERY_TICKS, PackSenses::tick);
    }

    /** What {@code c} is to show its owner now, or null. */
    @Nullable
    static Cue cue(CreatureEntity c) {
        UUID owner = c.getOwnerUUID();
        PackSenses s = owner == null || c.level().isClientSide ? null : PACKS.get().get(owner);
        return s != null && s.cue != null && s.cue.by == c && c.level().getGameTime() < s.cue.until && s.cue.danger.isAlive() && s.cue.danger.level() == c.level() ? s.cue : null;
    }

    /** Also called by tests, whose mock players don't tick. */
    public static void tick(ServerPlayer p) {
        if (!p.isAlive() || p.isSpectator() || p.isSleeping()) return;
        List<CreatureEntity> pack = p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(PACK), c -> c.isOwnedBy(p) && c.ownCompanion());
        if (!pack.isEmpty()) PACKS.get().computeIfAbsent(p.getUUID(), k -> new PackSenses()).look(p, pack);
    }

    private void look(ServerPlayer p, List<CreatureEntity> pack) {
        long now = p.level().getGameTime();
        List<LivingEntity> about = p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(REACH), e -> danger(p, e));
        for (LivingEntity e : about) shown.computeIfPresent(e.getUUID(), (k, was) -> now);
        shown.values().removeIf(was -> now - was > SenseRules.FORGETS);
        if (now < quietUntil || about.isEmpty() || fighting(p, pack)) return;
        List<CreatureEntity> able = pack.stream().filter(c -> able(c, p)).sorted(Comparator.comparingDouble(c -> c.distanceToSqr(p))).toList();
        if (able.isEmpty()) return;
        about.sort(Comparator.comparingDouble(e -> e.distanceToSqr(p)));
        for (LivingEntity e : about) {
            if (shown.containsKey(e.getUUID()) || inView(p, e)) continue;
            for (CreatureEntity c : able) {
                Optional<Sense> by = notices(c, e);
                if (by.isEmpty()) continue;
                cue = new Cue(c, e, by.get(), now + SenseRules.STARES);
                quietUntil = now + SenseRules.QUIET;
                for (LivingEntity o : about) if (o.distanceToSqr(e) <= SenseRules.SAME_LOT * SenseRules.SAME_LOT) shown.put(o.getUUID(), now);
                return;
            }
        }
    }

    /** What would go for the owner: a monster that isn't one of the peaceful sort, or a wild hunter that has no love for them. */
    private static boolean danger(ServerPlayer p, LivingEntity e) {
        if (!(e instanceof Mob m) || !e.isAlive() || e.isInvisible() || e.isAlliedTo(p)) return false;
        if (m.getTarget() == p) return true;
        if (e instanceof CreatureEntity c) return !c.isTame() && !c.isDowned() && c.attacksOnSight(p);
        return e instanceof Enemy && !(e instanceof NeutralMob);
    }

    private static boolean fighting(ServerPlayer p, List<CreatureEntity> pack) {
        if (p.getLastHurtByMob() != null && p.tickCount - p.getLastHurtByMobTimestamp() < FIGHT || p.getLastHurtMob() != null && p.tickCount - p.getLastHurtMobTimestamp() < FIGHT) return true;
        return pack.stream().anyMatch(c -> c.getTarget() != null || PackStalk.phase(c) != Stalk.Phase.NONE);
    }

    /** Whether it could stop and stare now: it follows, has nothing else to do and stands out of its owner's way. */
    static boolean able(CreatureEntity c, ServerPlayer p) {
        return c.travelsWithOwner() && c.order() == Order.FOLLOW && c.getTarget() == null && c.holdAt() == null && !c.isDowned() && !c.isOrderedToSit() && !c.isPassenger() && !c.isVehicle()
                && !c.isLeashed() && !c.isInWater() && c.onGround() && !c.elements().waits() && !c.isBaby()
                && !CompanionRules.inTheWay(p.getYRot(), c.getX() - p.getX(), c.getZ() - p.getZ());
    }

    private static Optional<Sense> notices(CreatureEntity c, LivingEntity e) {
        Set<Sense> has = c.genome().map(g -> SenseRules.of(g, PartDataLoader.INSTANCE)).orElse(Set.of());
        if (has.isEmpty()) return Optional.empty();
        Vec3 to = e.position().subtract(c.position());
        return SenseRules.notices(has, c.getAttributeBaseValue(Attributes.FOLLOW_RANGE), c.getAttributeValue(Attributes.FOLLOW_RANGE),
                new Danger(to.length(), to.y, aside(Vec3.directionFromRotation(0, c.yBodyRot), to), c.getSensing().hasLineOfSight(e), light(e)));
    }

    private static boolean inView(ServerPlayer p, LivingEntity e) {
        Vec3 to = e.getBoundingBox().getCenter().subtract(p.getEyePosition());
        return SenseRules.ownerSees(to.length(), aside(p.getViewVector(1), to), p.hasLineOfSight(e), light(e));
    }

    private static int light(LivingEntity e) { return e.level().getMaxLocalRawBrightness(e.blockPosition()); }

    private static double aside(Vec3 facing, Vec3 to) {
        return Math.toDegrees(Math.acos(Math.max(-1, Math.min(1, facing.normalize().dot(to.normalize())))));
    }
}
