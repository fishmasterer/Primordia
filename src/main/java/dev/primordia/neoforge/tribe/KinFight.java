package dev.primordia.neoforge.tribe;

import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.KinBlows;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.core.tribe.Weapon;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * What a tribe member's weapon does besides its damage, and how its guards hold a line (Tribe plan, step 6; the numbers are
 * {@link KinBlows}'). It never does anything to a player: weapons of kin stun, sweep and stop creatures only.
 */
public final class KinFight {
    private KinFight() {}

    /** How often guards draw foes to them, ticks. */
    static final int DRAW_TICKS = 20;

    /** Target → how the tribes' clubs have dazed it. */
    private static final ServerScoped<Map<UUID, KinBlows.Dazed>> DAZED = ServerScoped.of(HashMap::new); // memory-only: seconds long
    /** Member → when its spear last met a charge. */
    private static final ServerScoped<Map<UUID, Long>> BRACED = ServerScoped.of(HashMap::new); // memory-only: seconds long
    /** Tribe → where its chief planted the Defend order. */
    private static final ServerScoped<Map<UUID, Planted>> PLANTED = ServerScoped.of(HashMap::new); // memory-only: after a restart the line stands at the Totem

    /** A spot the chief told the guards to hold, and the way they looked. */
    record Planted(String dim, Vec3 at, float yaw) {}

    /** A sweep or a set spear being dealt now, which sets off nothing more. */
    private static boolean sweeping, bracing;

    static void register() {
        NeoForge.EVENT_BUS.addListener(KinFight::incoming);
        NeoForge.EVENT_BUS.addListener(KinFight::landed);
        WorldClock.every(DRAW_TICKS, server -> TribeSavedData.get(server).all().forEach(t -> draw(server, t)));
    }

    /** Cleared between game tests. */
    public static void reset() {
        DAZED.get().clear();
        BRACED.get().clear();
        PLANTED.get().clear();
    }

    // ---- blows --------------------------------------------------------------------------------------------------

    /** The weapon behind a hit, if it is a tribe member's own blow with one; a thrown spear is no such blow. */
    private static Optional<Weapon> of(DamageSource s) {
        if (!(s.getEntity() instanceof CreatureEntity c) || s.getDirectEntity() != c || c.level().isClientSide()) return Optional.empty();
        return TribeTools.held(c).filter(w -> TribeRoles.tribeOf(c).isPresent());
    }

    private static void incoming(LivingIncomingDamageEvent e) {
        LivingEntity hit = e.getEntity();
        if (hit.level().isClientSide()) return;
        if (hit instanceof CreatureEntity c && holdsLine(c))
            e.setAmount(KinBlows.shielded(e.getAmount(), inFront(c, e.getSource())));
        if (sweeping || hit instanceof Player) return;
        Weapon w = of(e.getSource()).orElse(null);
        if (w == null) return;
        if (w == Weapon.SPEAR && bracing) e.setAmount((float) (e.getAmount() * KinBlows.BRACE_DAMAGE));
        if (w == Weapon.AXE) {
            double pierced = KinBlows.pierced(hit.getArmorValue());
            if (pierced > 0) e.addReductionModifier(DamageContainer.Reduction.ARMOR, (c, less) -> (float) (less * (1 - pierced)));
        }
    }

    private static void landed(LivingDamageEvent.Post e) {
        LivingEntity hit = e.getEntity();
        if (hit.level().isClientSide() || sweeping || e.getNewDamage() <= 0 || hit instanceof Player) return;
        Weapon w = of(e.getSource()).orElse(null);
        if (w == null) return;
        CreatureEntity c = (CreatureEntity) e.getSource().getEntity();
        if (w == Weapon.CLUB) club(c, hit);
        if (w == Weapon.AXE) sweep(c, hit, e.getNewDamage());
    }

    private static void club(CreatureEntity c, LivingEntity hit) {
        long now = c.level().getGameTime();
        DAZED.get().values().removeIf(d -> now - d.hitAt() > KinBlows.STUN_FORGET);
        KinBlows.Dazed d = DAZED.get().getOrDefault(hit.getUUID(), KinBlows.Dazed.NONE).hit(now);
        DAZED.get().put(hit.getUUID(), d);
        if (d.stunnedAt() == now) stop(hit, KinBlows.stunTicks(strong(hit)));
    }

    /** Whether a stun only holds it a moment: a rival's chief, an alpha and anything greater. */
    static boolean strong(LivingEntity e) {
        return e instanceof CreatureEntity c && (RivalCamps.isChief(c) || c.staggers() || c.isGiant() || c.isApex());
    }

    /** Stops a creature where it stands. */
    private static void stop(LivingEntity e, int ticks) {
        if (!e.isAlive()) return;
        if (e instanceof CreatureEntity c) c.stunned(ticks);
        else e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 6));
        if (e instanceof Mob m) m.getNavigation().stop();
        ServerLevel level = (ServerLevel) e.level();
        level.sendParticles(ParticleTypes.CRIT, e.getX(), e.getY() + e.getBbHeight() + 0.2, e.getZ(), 8, 0.3, 0.1, 0.3, 0.1);
        level.playSound(null, e.blockPosition(), SoundEvents.SHIELD_BLOCK, SoundSource.NEUTRAL, 0.6f, 0.7f);
    }

    /** The axe's swing goes on into the nearest other foe in front. */
    private static void sweep(CreatureEntity c, LivingEntity hit, float dealt) {
        Vec3 face = hit.position().subtract(c.position());
        c.level().getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(KinBlows.SWEEP_RANGE, 0.5, KinBlows.SWEEP_RANGE),
                        o -> o != c && o != hit && o.isAlive() && foe(c, o, hit) && KinBlows.inFront(face.x, face.z, o.getX() - c.getX(), o.getZ() - c.getZ()))
                .stream().min(Comparator.comparingDouble(c::distanceToSqr)).ifPresent(o -> {
                    sweeping = true;
                    try {
                        o.hurt(c.damageSources().mobAttack(c), (float) (dealt * KinBlows.SWEEP_SHARE));
                    } finally {
                        sweeping = false;
                    }
                });
    }

    /** Only what fights this side already or stands with what was struck: a sweep never turns on a bystander, a friend or a player. */
    private static boolean foe(CreatureEntity c, LivingEntity o, LivingEntity hit) {
        if (!(o instanceof Mob m) || Ownership.allied(c, o) || c.isAlliedTo(o) || o instanceof CreatureEntity x && x.isDowned()) return false;
        if (fights(m, c) || HutLife.foe(o) && HutLife.foe(hit)) return true;
        Optional<UUID> camp = RivalCamps.rivalOf(hit);
        return camp.isPresent() && camp.equals(RivalCamps.rivalOf(o));
    }

    /** Whether {@code m} is after this member or someone on its side. */
    private static boolean fights(Mob m, CreatureEntity c) {
        LivingEntity t = m.getTarget();
        return t != null && (t == c || Ownership.allied(c, t));
    }

    // ---- the set spear ------------------------------------------------------------------------------------------

    /** How fast {@code from} came nearer to {@code to} in its last step, blocks a tick. */
    static double closing(LivingEntity from, LivingEntity to) {
        Vec3 step = new Vec3(from.getX() - from.xo, 0, from.getZ() - from.zo);
        Vec3 way = new Vec3(to.getX() - from.getX(), 0, to.getZ() - from.getZ());
        return way.lengthSqr() < 1e-6 ? 0 : step.dot(way.normalize());
    }

    /** A member with a spear meets whatever runs at it, the moment it comes in reach. */
    static final class BraceGoal extends Goal {
        private final CreatureEntity c;
        private Mob foe;

        BraceGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.noneOf(Flag.class));
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public boolean canUse() {
            if (c.isBaby() || c.isDowned() || TribeTools.held(c).filter(w -> w == Weapon.SPEAR).isEmpty()) return false;
            long now = c.level().getGameTime(), last = BRACED.get().getOrDefault(c.getUUID(), Long.MIN_VALUE / 2);
            if (now - last < KinBlows.BRACE_EVERY) return false;
            foe = null;
            for (Mob m : c.level().getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(2.5, 1, 2.5),
                    m -> m != c && m.isAlive() && m.getTarget() == c && !Ownership.allied(c, m)))
                if (KinBlows.braces(closing(m, c), now, last) && c.getSensing().hasLineOfSight(m)) foe = m;
            return foe != null;
        }

        @Override
        public boolean canContinueToUse() { return false; }

        @Override
        public void start() { brace(c, foe); }
    }

    /** The spear meets {@code foe}: twice the blow, and it stops. */
    static void brace(CreatureEntity c, Mob foe) {
        BRACED.get().put(c.getUUID(), c.level().getGameTime());
        c.getLookControl().setLookAt(foe, 30, 30);
        c.swing(InteractionHand.MAIN_HAND, true);
        bracing = true;
        try {
            c.doHurtTarget(foe);
        } finally {
            bracing = false;
        }
        stop(foe, KinBlows.BRACE_TICKS);
    }

    // ---- guards holding a line ------------------------------------------------------------------------------------

    /** Whether this member is a guard with a shield under the Defend order. */
    static boolean holdsLine(CreatureEntity c) {
        if (c.groupOwner().isEmpty() || c.isDowned() || c.isBaby()) return false;
        return TribeRoles.tribeOf(c).filter(t -> shields(c.getServer(), t) && TribeRoles.roleOf(t, c.getUUID()).equals(Roles.GUARD)).isPresent();
    }

    private static boolean shields(MinecraftServer server, Tribe t) {
        var w = TribeRoles.work(server, t);
        return w.order() == TribeOrder.DEFEND && w.hasTool(Roles.GUARD);
    }

    private static boolean inFront(CreatureEntity c, DamageSource s) {
        Vec3 from = s.getSourcePosition();
        if (from == null || s.getEntity() == null) return false;
        Vec3 face = Vec3.directionFromRotation(0, c.yBodyRot);
        return KinBlows.inFront(face.x, face.z, from.x - c.getX(), from.z - c.getZ());
    }

    /** The chief gave an order: Defend given near the camp is held where they stand, looking the way they look. */
    static void planted(ServerPlayer p, Tribe t, TribeOrder order) {
        BlockPos totem = Tribes.totemPos(t);
        String dim = p.level().dimension().location().toString();
        if (order == TribeOrder.DEFEND && dim.equals(t.totem().dim()) && p.blockPosition().closerThan(totem, TribeWorkRules.WORK_RANGE))
            PLANTED.get().put(t.id(), new Planted(dim, p.position(), p.getYRot()));
        else PLANTED.get().remove(t.id());
    }

    /** Where a guard stands in the tribe's line, and the way it faces: at the planted spot, else in front of the Totem on the side the foe comes from. */
    public record Post(Vec3 at, Vec3 face) {}

    public static Post line(ServerLevel level, Tribe t, UUID guard) {
        List<UUID> guards = t.members().stream().filter(m -> m.role().equals(Roles.GUARD)).map(TribeMember::id).sorted().toList();
        double off = KinBlows.lineOffset(Math.max(0, guards.indexOf(guard)), Math.max(1, guards.size()));
        Planted p = PLANTED.get().get(t.id());
        Vec3 totem = Vec3.atBottomCenterOf(Tribes.totemPos(t)), face, at;
        if (p != null) {
            face = Vec3.directionFromRotation(0, p.yaw());
            at = p.at();
        } else {
            face = level.getEntitiesOfClass(LivingEntity.class, new net.minecraft.world.phys.AABB(Tribes.totemPos(t)).inflate(32, 12, 32), HutLife::foe).stream()
                    .min(Comparator.comparingDouble(e -> e.distanceToSqr(totem))).map(e -> e.position().subtract(totem).multiply(1, 0, 1))
                    .filter(v -> v.lengthSqr() > 1).map(Vec3::normalize).orElse(new Vec3(0, 0, 1));
            at = totem.add(face.scale(4));
        }
        Vec3 spot = at.add(-face.z * off, 0, face.x * off);
        // On open ground the line follows the slope; under a roof it stays level.
        BlockPos b = BlockPos.containing(spot);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, b.getX(), b.getZ());
        return new Post(Math.abs(y - spot.y) <= 3 ? new Vec3(spot.x, y, spot.z) : spot, face);
    }

    /** Foes near a guard that holds the line turn on it, whoever they were after. */
    static void draw(MinecraftServer server, Tribe t) {
        if (!shields(server, t)) return;
        ServerLevel level = Tribes.levelOf(server, t);
        if (level == null) return;
        for (TribeMember m : t.members()) {
            if (!m.role().equals(Roles.GUARD) || !(level.getEntity(m.id()) instanceof CreatureEntity c) || !c.isAlive() || !holdsLine(c)) continue;
            for (Mob foe : level.getEntitiesOfClass(Mob.class, c.getBoundingBox().inflate(KinBlows.SHIELD_DRAWS), f -> f.isAlive() && f != c && fights(f, c)
                    && f.distanceTo(c) <= KinBlows.SHIELD_DRAWS && !(f.getTarget() instanceof CreatureEntity g && holdsLine(g)))) foe.setTarget(c);
        }
    }

    /** For tests. */
    public static void forTestsDraw(MinecraftServer server, Tribe t) { draw(server, t); }

    public static void forTestsPlant(ServerPlayer p, Tribe t) { planted(p, t, TribeOrder.DEFEND); }

    public static void forTestsBrace(CreatureEntity c, Mob foe) { brace(c, foe); }
}
