package dev.primordia.neoforge.apexmove;

import dev.primordia.core.companion.StealthRules;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.form.Stealth;
import dev.primordia.neoforge.network.ApexFxPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.Vec3;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** What an apex's move does for whoever defeated it ({@link ApexPowers}): Tongue Lash, Furrow, Roll and Shell. None of them changes a block. */
final class FightingMoves {
    private FightingMoves() {}

    static boolean use(ServerPlayer p, ApexMove m) {
        switch (m) {
            case TONGUE_LASH -> {
                LivingEntity e = aimed(p, ApexMove.TONGUE_REACH);
                if (e == null) return ApexPowers.refuse(p, "no_foe", (int) ApexMove.TONGUE_REACH);
                ApexPowers.begin(new Lash(p, e), 30);
                ApexPowers.cry(p, PrimordiaSounds.APEX_MIRE_TONGUE.get(), 1.4f, 1.1f);
            }
            case FURROW -> {
                ApexPowers.begin(new Furrow(p), 18);
                ApexPowers.cry(p, PrimordiaSounds.APEX_RAVAGER_GORE.get(), 1.5f, 1);
            }
            case ROLL -> {
                ApexPowers.begin(new Roll(p), ApexMove.ROLL_LASTS);
                ApexPowers.cry(p, PrimordiaSounds.APEX_SCREE_ROLL.get(), 1.5f, 1.1f);
            }
            case SHELL -> {
                ApexPowers.begin(new Shell(p), ApexMove.SHELL_LASTS);
                ApexPowers.cry(p, PrimordiaSounds.APEX_WRECK_DOOR.get(), 1.5f, 1.1f);
            }
            case SCYTHE, TOSS, GRASS_FIRE -> { if (!HomeMoves.use(p, m)) return false; }
            case STING, BOULDER, DROP -> { if (!FarMoves.use(p, m)) return false; }
            case SNUFF, WAVE, BONE_HANDS -> { if (!DeepMoves.use(p, m)) return false; }
            default -> { return false; }
        }
        Stealth.reveal(p, StealthRules.Reveal.ABILITY);
        return true;
    }

    /** The foe they look at. */
    static LivingEntity aimed(ServerPlayer p, double far) {
        Vec3 eye = p.getEyePosition(), end = eye.add(p.getLookAngle().scale(far));
        end = p.level().clip(new ClipContext(eye, end, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getLocation();
        var hit = ProjectileUtil.getEntityHitResult(p.level(), p, eye, end, p.getBoundingBox().expandTowards(end.subtract(eye)).inflate(1.5),
                e -> e instanceof LivingEntity l && ApexPowers.foe(p, l, false), 0.6f);
        return hit != null && hit.getEntity() instanceof LivingEntity l ? l : null;
    }

    /** From their mouth. */
    static Vec3 mouth(ServerPlayer p) { return p.getEyePosition().add(p.getLookAngle().scale(p.getBbWidth() / 2 + 0.2)).add(0, -0.15, 0); }

    private static final class Lash extends ApexPowers.Run {
        private final LivingEntity e;
        private int pulls;

        Lash(ServerPlayer p, LivingEntity e) {
            super(p, ApexMove.TONGUE_LASH);
            this.e = e;
        }

        @Override
        boolean tick(ServerLevel level) {
            if (!e.isAlive() || e.level() != level) return false;
            if (age % 2 == 1) ApexFxPayload.showHeld(level, ApexFx.TONGUE, Dye.MUD, p.getId(), e.getId(), mouth(p), e.getX() - p.getX(), e.getY(0.5) - p.getEyeY(), e.getZ() - p.getZ(), 1);
            if (age < 3) return true;
            if (age == 3) {
                if (!ApexPowers.land(p, e, ApexPowers.blow(p, e, ApexMove.LASH_DAMAGE, ApexMove.LASH_TIMES))) return false; // somebody's land keeps it
                if (!e.isAlive() || ApexPowers.rooted(e) || !ApexPowers.control(e)) return false;
                boolean great = ApexPowers.great(e);
                Vec3 look = p.getLookAngle().multiply(1, 0, 1), way = look.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, p.getYRot()) : look.normalize();
                Vec3 to = p.position().add(way.scale(ApexMove.LASH_FRONT + (p.getBbWidth() + e.getBbWidth()) / 2)).subtract(e.position());
                if (great) to = to.scale(0.5);
                pulls = Math.max(1, (int) Math.ceil(to.length() / ApexMove.LASH_STEP));
                ApexPowers.carry(e, to, pulls);
                ApexPowers.down(e, pulls + (great ? ApexMove.LASH_SPENT_GREAT : ApexMove.LASH_SPENT));
                return true;
            }
            return age < 3 + pulls;
        }

        @Override
        void end() { if (pulls > 0) ApexPowers.cry(p, PrimordiaSounds.CRUNCH.get(), 1, 0.8f); }
    }

    /** Hits those in a wide blow: true if this one may be thrown or knocked down by it. */
    static boolean strikes(ServerPlayer p, LivingEntity e, float least, double times) {
        boolean great = ApexPowers.great(e);
        float damage = ApexPowers.blow(p, e, least, times);
        if (!ApexPowers.land(p, e, great ? damage * ApexMove.GREAT_TAKES : damage) || !e.isAlive()) return false;
        if (great) ApexPowers.shake(e);
        return !great && ApexPowers.control(e);
    }

    /** How high up a wall or down a step the ground may break along, blocks. */
    private static final int STEP = 1;

    private static final class Furrow extends ApexPowers.Run {
        private final Vec3 from;
        private final float yaw;
        private final int far;
        private final double[] floor;
        private final Set<UUID> hit = new HashSet<>();

        Furrow(ServerPlayer p) {
            super(p, ApexMove.FURROW);
            from = p.position();
            yaw = p.getYRot();
            Vec3 way = Vec3.directionFromRotation(0, yaw);
            floor = new double[(int) ApexMove.FURROW_FAR + 1];
            double y = from.y;
            int n = 0;
            for (; n <= ApexMove.FURROW_FAR; n++) { // along the ground, up and down single steps, as far as a wall or a drop
                Double at = ground(p.serverLevel(), from.x + way.x * n, y, from.z + way.z * n);
                if (at == null) break;
                floor[n] = y = at;
            }
            far = Math.max(1, n - 1);
            ApexPowers.show(p.serverLevel(), ApexFx.FURROW, from, yaw, p.getBbWidth() / 2, far, 1);
        }

        private static Double ground(ServerLevel level, double x, double y, double z) {
            for (int up = STEP; up >= -STEP - 1; up--) {
                BlockPos b = BlockPos.containing(x, y + 0.01 + up, z);
                if (!level.getBlockState(b).getCollisionShape(level, b).isEmpty()) {
                    if (up == STEP) return null;
                    return b.getY() + level.getBlockState(b).getCollisionShape(level, b).max(net.minecraft.core.Direction.Axis.Y);
                }
            }
            return null;
        }

        @Override
        boolean tick(ServerLevel level) {
            int i = Math.min(age, far);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().move(from.subtract(p.position())).inflate(ApexMove.FURROW_FAR + 4, 6, ApexMove.FURROW_FAR + 4), e -> !hit.contains(e.getUUID()) && ApexPowers.foe(p, e, true))) {
                double dx = e.getX() - from.x, dz = e.getZ() - from.z;
                if (Math.abs(e.getY() - floor[i]) > 2.2 || !ApexMove.ripped(yaw, dx, dz, e.getBbWidth() / 2, i - 1, i)) continue;
                hit.add(e.getUUID());
                if (!strikes(p, e, ApexMove.FURROW_DAMAGE, ApexMove.FURROW_TIMES)) continue;
                double a = Math.toRadians(yaw), side = ApexMove.aside(yaw, dx, dz) * ApexMove.FURROW_THROW;
                ApexPowers.down(e, 16);
                ApexPowers.carry(e, new Vec3(Math.cos(a) * side, 0.8, Math.sin(a) * side), 8);
            }
            return age < far;
        }
    }

    static final class Roll extends ApexPowers.Run {
        private double yaw;
        private final double speed;
        private Vec3 was;
        private int stuck;
        private final Set<UUID> hit = new HashSet<>();

        Roll(ServerPlayer p) {
            super(p, ApexMove.ROLL);
            yaw = p.getYRot();
            was = p.position();
            // Minecraft walks 2.16 blocks a tick for each point of speed; sprinting is a third more and is in the attribute while one does.
            double walk = p.getAttributeValue(Attributes.MOVEMENT_SPEED) / (p.isSprinting() ? 1.3 : 1) * 2.16;
            speed = Math.clamp(walk * 1.3 * ApexMove.ROLL_FASTER, 0.3, 0.9);
        }

        @Override
        boolean tick(ServerLevel level) {
            yaw = ApexMove.steer(yaw, p.getYRot(), ApexMove.ROLL_TURN);
            ApexPowers.drive(p, yaw, speed);
            if (age % 2 == 1) ApexFxPayload.show(level, ApexFx.BALL, Dye.DUST, p.getId(), p.position(), yaw, Math.clamp(p.getBbHeight(), 0.8, 2.4), speed);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(0.7, 0.3, 0.7), e -> !hit.contains(e.getUUID()) && ApexPowers.foe(p, e, true))) {
                hit.add(e.getUUID());
                boolean falls = strikes(p, e, ApexMove.ROLL_DAMAGE, ApexMove.ROLL_TIMES);
                ApexPowers.cry(p, PrimordiaSounds.CHARGE_HIT.get(), 1, 1);
                if (falls) ApexPowers.down(e, ApexMove.ROLL_DOWN);
            }
            double went = p.position().subtract(was).horizontalDistance();
            was = p.position();
            stuck = age > 6 && went < speed * 0.2 ? stuck + 1 : 0;
            return stuck < 5 && age < ApexMove.ROLL_LASTS;
        }

        @Override
        void end() {
            ApexPowers.brake(p);
            ApexPowers.pose(p, move, 0);
            ApexPowers.show(p.serverLevel(), ApexFx.BURST, p.position(), 1.2);
        }
    }

    static final class Shell extends ApexPowers.Run {
        private static final ResourceLocation SHUT = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "apex_shell");
        private static final List<Holder<Attribute>> STILL = List.of(Attributes.MOVEMENT_SPEED, Attributes.JUMP_STRENGTH);
        /** While it strikes itself. */
        boolean bursts;

        Shell(ServerPlayer p) {
            super(p, ApexMove.SHELL);
            for (var a : STILL) if (p.getAttribute(a) != null) p.getAttribute(a).addOrUpdateTransientModifier(new AttributeModifier(SHUT, -1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
            p.setDeltaMovement(0, Math.min(0, p.getDeltaMovement().y), 0);
            p.hurtMarked = true;
        }

        @Override
        boolean tick(ServerLevel level) {
            if (age % 2 == 1) ApexFxPayload.show(level, ApexFx.SHELL, Dye.DUST, p.getId(), p.position(), p.yBodyRot, Math.max(1.4, Math.max(p.getBbWidth(), p.getBbHeight() * 0.8) * 1.5));
            if (age < ApexMove.SHELL_LASTS) return true;
            bursts = true;
            double half = p.getBbWidth() / 2, far = ApexMove.SHELL_REACH;
            ApexPowers.show(level, ApexFx.BURST, p.position(), 1.8);
            ApexPowers.show(level, ApexFx.WAVE, p.position(), half, half + far, 6, 0, 0, 1);
            ApexPowers.cry(p, PrimordiaSounds.APEX_WRECK_SHELL.get(), 1.6f, 1);
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(far, 2, far), e -> ApexPowers.foe(p, e, true))) {
                Vec3 away = e.position().subtract(p.position()).multiply(1, 0, 1);
                if (away.length() - half - e.getBbWidth() / 2 > far || !p.hasLineOfSight(e) || !strikes(p, e, ApexMove.SHELL_DAMAGE, ApexMove.SHELL_TIMES)) continue;
                away = away.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, p.getYRot()) : away.normalize();
                ApexPowers.down(e, 14);
                ApexPowers.carry(e, away.scale(ApexMove.SHELL_THROW).add(0, 0.6, 0), 8);
            }
            return false;
        }

        @Override
        void end() { for (var a : STILL) if (p.getAttribute(a) != null) p.getAttribute(a).removeModifier(SHUT); }
    }
}
