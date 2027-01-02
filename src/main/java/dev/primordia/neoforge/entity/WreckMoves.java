package dev.primordia.neoforge.entity;

import dev.primordia.core.companion.ApexMoves;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.neoforge.network.ApexFxPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Server side: the Wreckback's own moves ({@link ApexMoves}): a claw it shuts like a door, an anchor on a chain, barrels that can
 * be hit back at it, and a shell it leaves and wants back. Nothing it throws or leaves lying is a block. Not saved.
 */
final class WreckMoves {
    /** Ticks it may bump into something before it stops running. */
    private static final int BUMPS = 3;
    /** As near as this to its shell it is in it. */
    private static final double HOME = 0.8;

    /** Numbers the barrels, so that each is seen as itself. */
    private static int made;

    private static final class Barrel {
        final int id = ++made & 0xFFFF;
        Vec3 at, way;
        double gone;
        /** Who hit it back, or null. */
        LivingEntity by;

        Barrel(Vec3 at, Vec3 way) {
            this.at = at;
            this.way = way;
        }
    }

    private final CreatureEntity boss;
    /** Ticks it has been shut, that its anchor has swung, since it left its shell, that it has run and that it has been on its way back; negative for none. */
    private int door = -1, anchor = -1, leap = -1, run = -1, home = -1;
    private int bumps, side = 1;
    private final Set<LivingEntity> met = new HashSet<>();
    private final List<Barrel> barrels = new ArrayList<>();
    private Vec3 from = Vec3.ZERO, to = Vec3.ZERO;
    /** Its shell, while it is out of it, and which way that lies. */
    private @Nullable Vec3 shell;
    private float shellYaw;

    WreckMoves(CreatureEntity boss) { this.boss = boss; }

    boolean strikes(Kind k) {
        switch (k) {
            case DOOR_SHUT -> {
                door = 0;
                boss.playSound(PrimordiaSounds.APEX_WRECK_SHELL.get(), 2, 1);
            }
            case ANCHOR -> {
                anchor = 0;
                met.clear();
                double body = boss.getBbWidth() / 2, half = ApexMoves.ANCHOR_ANGLE / 2;
                ApexShow.once(boss, ApexFx.ANCHOR, ApexShow.ground(boss), boss.position(), boss.combat().lockedYaw(), body + ApexMoves.ANCHOR_REACH - 0.4, -half, half, ApexMoves.ANCHOR_TICKS, body);
                boss.playSound(PrimordiaSounds.APEX_WRECK_ANCHOR.get(), 2.5f, 1);
            }
            case BROADSIDE -> {
                for (int i = 0; i < ApexMoves.BARRELS; i++) {
                    Vec3 way = way(boss.combat().lockedYaw() + ApexMoves.BARREL_FAN * (i - (ApexMoves.BARRELS - 1) / 2.0));
                    barrels.add(new Barrel(boss.position().add(way.scale(boss.getBbWidth() / 2 + 0.6)), way.scale(ApexMoves.BARREL_SPEED)));
                }
                ApexShow.once(boss, ApexFx.BURST, ApexShow.ground(boss), boss.position().add(way(boss.combat().lockedYaw()).scale(boss.getBbWidth() / 2)), 1.2);
                boss.playSound(PrimordiaSounds.APEX_WRECK_BARREL.get(), 2, 1);
                boss.combat().strikeDone();
            }
            case ABANDON -> {
                leap = 0;
                from = boss.position();
                shell = from;
                shellYaw = boss.combat().lockedYaw();
                side = boss.getRandom().nextBoolean() ? 1 : -1;
                // To one side, or the other if its ring is in the way.
                for (int turn = 0; turn < 2; turn++, side = -side) {
                    to = StalkerMoves.ground(boss.level(), from.add(way(shellYaw + 70 * side).scale(ApexMoves.ABANDON_LEAPS)).add(0, 0.5, 0));
                    if (boss.bossUnstick().ring().inside(to, boss.getBbWidth()).distanceTo(to) < 0.5) break;
                }
                to = boss.bossUnstick().ring().inside(to, boss.getBbWidth());
                boss.setShed(true);
                ApexShow.once(boss, ApexFx.SPLASH, ApexShow.ground(boss), from, boss.getBbWidth() / 2, boss.getBbWidth() / 2 + 1.5);
                boss.playSound(PrimordiaSounds.LEAP.get(), 1.3f, 1.3f);
            }
            case SCUTTLE -> {
                run = bumps = 0;
                met.clear();
                boss.playSound(PrimordiaSounds.CHARGE_PAW.get(), 1.2f, 1.6f);
            }
            case HOMEWARD -> home = 0;
            default -> { return false; }
        }
        return true;
    }

    void tick(ServerLevel level) {
        Wading.hers(boss, level, "wreck", ApexMoves.WRECK_SWIMS);
        CombatState combat = boss.combat();
        Kind now = combat.phase() == Phase.STRIKE ? combat.kind() : null;
        if (door >= 0) {
            if (now == Kind.DOOR_SHUT) holds();
            else door = -1;
        }
        if (anchor >= 0) {
            if (now == Kind.ANCHOR) swings();
            else anchor = -1;
        }
        if (leap >= 0) {
            if (now == Kind.ABANDON) leaves();
            else leap = -1;
        }
        if (run >= 0) {
            if (now == Kind.SCUTTLE) runs();
            else run = -1;
        }
        if (home >= 0) {
            if (now == Kind.HOMEWARD) goesHome(level);
            else home = -1;
        }
        barrels.removeIf(b -> over(level, b));
        if (shell != null) {
            if (!combat.busy()) dons(); // whatever it was doing out there is over
            else if (boss.tickCount % 2 == 0) ApexShow.lasts(boss, 4, ApexFx.SHELL, Dye.DUST, shell, shellYaw, boss.getBbWidth());
        }
        if (combat.phase() != Phase.TELL || boss.tickCount % 3 != 0) return;
        double body = boss.getBbWidth() / 2;
        Dye ground = ApexShow.ground(boss);
        switch (combat.kind()) {
            case ANCHOR -> ApexShow.lasts(boss, 0, ApexFx.REACH, ground, boss.position(), body + ApexMoves.ANCHOR_REACH, combat.lockedYaw(), ApexMoves.ANCHOR_ANGLE, body + ApexMoves.ANCHOR_INSIDE);
            case BROADSIDE -> {
                for (int i = 0; i < ApexMoves.BARRELS; i++)
                    ApexShow.lasts(boss, i, ApexFx.CRACK, ground, boss.position(), combat.lockedYaw() + ApexMoves.BARREL_FAN * (i - (ApexMoves.BARRELS - 1) / 2.0), body + 0.4, body + 4, 0.8);
            }
            case ABANDON -> { if (boss.tickCount % 6 == 0) ApexShow.once(boss, ApexFx.BURST, ground, boss.position(), 1.3); }
            case SCUTTLE -> ApexShow.lasts(boss, 0, ApexFx.CRACK, ground, boss.position(), combat.lockedYaw(), body + 0.3, body + ApexMoves.SCUTTLE_SPEED * ApexMoves.SCUTTLE_TICKS, 0.9);
            default -> {}
        }
    }

    private static Vec3 way(double yaw) {
        double a = Math.toRadians(yaw);
        return new Vec3(-Math.sin(a), 0, Math.cos(a));
    }

    private void moves(Vec3 step) {
        boss.setDeltaMovement(step.x, boss.getDeltaMovement().y, step.z);
        boss.hasImpulse = true;
        boss.hurtMarked = true;
    }

    // ---- the door -------------------------------------------------------------------------------------------

    /** Whether its claw is shut between it and this spot. */
    boolean shut(Vec3 at) { return door >= 0 && MoveRules.zone(boss.combat().lockedYaw(), at.x - boss.getX(), at.z - boss.getZ()) == MoveRules.Zone.FRONT; }

    private void holds() {
        LivingEntity t = boss.combat().aim();
        door++;
        boolean locked = ApexMoves.DOOR_TICKS - door <= MoveRules.AIM_LOCK_HEAVY;
        if (t != null && !locked) boss.combat().aimAgain(t, ApexMoves.DOOR_TURNS);
        if (ApexMoves.DOOR_TICKS - door == MoveRules.AIM_LOCK_HEAVY) boss.combat().glint();
        if (door < ApexMoves.DOOR_TICKS) return;
        door = -1;
        boss.partMoves().area(Kind.DOOR_SHUT);
        double body = boss.getBbWidth() / 2;
        ApexShow.slash(boss, ApexFx.SLASH, Dye.STEEL, MoveRules.shape(Kind.DOOR_SHUT).reach(), -60, 60, 0, 0.35, 1.6);
        ApexShow.once(boss, ApexFx.WAVE, ApexShow.ground(boss), boss.position(), body, body + 3, 5, boss.combat().lockedYaw(), 120, 0.8);
        boss.playSound(PrimordiaSounds.APEX_WRECK_DOOR.get(), 2.5f, 1);
        boss.combat().strikeDone();
    }

    // ---- the anchor -----------------------------------------------------------------------------------------

    /** It has swung as far as this. Whoever it passes it catches once, unless they are over it or inside its swing. */
    private void swings() {
        double at = ApexMoves.ANCHOR_ANGLE * Math.min(1, (double) ++anchor / ApexMoves.ANCHOR_TICKS) - ApexMoves.ANCHOR_ANGLE / 2, inside = boss.getBbWidth() / 2 + ApexMoves.ANCHOR_INSIDE;
        boss.partMoves().area(Kind.ANCHOR, e -> {
            double dx = e.getX() - boss.getX(), dz = e.getZ() - boss.getZ();
            double off = net.minecraft.util.Mth.wrapDegrees(MoveRules.yawToward(dx, dz) - boss.combat().lockedYaw());
            if (off > at || met.contains(e)) return true;
            met.add(e);
            return Math.hypot(dx, dz) < inside || !e.onGround() && e.getY() - boss.getY() >= MoveRules.STOMP_JUMP_CLEARANCE;
        });
        if (anchor < ApexMoves.ANCHOR_TICKS) return;
        anchor = -1;
        boss.combat().strikeDone();
    }

    // ---- the barrels ----------------------------------------------------------------------------------------

    int barrels() { return barrels.size(); }

    /** @return whether it has broken */
    private boolean over(ServerLevel level, Barrel b) {
        Vec3 middle = b.at.add(0, 0.5, 0);
        if (b.by == null) {
            for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(middle, middle).inflate(ApexMoves.BARREL_HIT + 1), boss.partMoves()::isFoe)) {
                if (!e.swinging || Math.hypot(e.getX() - b.at.x, e.getZ() - b.at.z) > ApexMoves.BARREL_HIT || e.getLookAngle().dot(middle.subtract(e.getEyePosition())) <= 0) continue;
                b.by = e;
                level.playSound(null, b.at.x, b.at.y, b.at.z, PrimordiaSounds.HIT_HEAVY.get(), boss.getSoundSource(), 1.2f, 1.2f);
                ApexShow.once(boss, ApexFx.FLASH, Dye.STEEL, middle, 0.8);
                break;
            }
            if (b.by == null && !ApexHits.spot(boss, Kind.BROADSIDE, b.at, ApexMoves.BARREL_RADIUS).isEmpty()) return breaks(level, b);
        }
        if (b.by != null) {
            Vec3 back = boss.position().subtract(b.at).multiply(1, 0, 1);
            b.way = back.lengthSqr() < 1e-4 ? b.way : back.normalize().scale(ApexMoves.BARREL_BACK);
            if (back.length() <= boss.getBbWidth() / 2 + ApexMoves.BARREL_BACK) {
                if (boss.isAlive()) {
                    boss.combat().stun(ApexMoves.BARREL_STUN_TICKS); // open first, so that it can't bounce off its claw
                    boss.hurt(b.by instanceof net.minecraft.world.entity.player.Player p ? new dev.primordia.neoforge.weapon.WeaponBlows.ByOtherMeans(boss.damageSources().playerAttack(p)) : boss.damageSources().mobAttack(b.by),
                            (float) (boss.getAttributeValue(Attributes.ATTACK_DAMAGE) * MoveRules.shape(Kind.BROADSIDE).damage()));
                }
                return breaks(level, b);
            }
        }
        b.gone += b.way.horizontalDistance();
        Vec3 next = StalkerMoves.ground(level, b.at.add(b.way).add(0, 0.6, 0));
        BlockPos in = BlockPos.containing(next.x, next.y + 0.3, next.z);
        if (next.y - b.at.y > 0.6 || !level.getBlockState(in).getCollisionShape(level, in).isEmpty() || b.gone > (b.by == null ? ApexMoves.BARREL_RANGE : 2 * ApexMoves.BARREL_RANGE)) return breaks(level, b);
        b.at = next;
        if (boss.tickCount % 2 == 0) ApexFxPayload.show(level, ApexFx.BARREL, Dye.ROOT, b.id, b.at, MoveRules.yawToward(b.way.x, b.way.z), b.way.horizontalDistance());
        if (boss.tickCount % 6 == 0) level.playSound(null, b.at.x, b.at.y, b.at.z, SoundEvents.WOOD_HIT, boss.getSoundSource(), 0.8f, 0.6f);
        return false;
    }

    private boolean breaks(ServerLevel level, Barrel b) {
        ApexShow.once(boss, ApexFx.STAVES, Dye.ROOT, b.at, MoveRules.yawToward(b.way.x, b.way.z));
        level.playSound(null, b.at.x, b.at.y, b.at.z, PrimordiaSounds.APEX_WRECK_BREAK.get(), boss.getSoundSource(), 1.5f, 1);
        return true;
    }

    // ---- out of its shell -----------------------------------------------------------------------------------

    boolean bare() { return shell != null; }

    @Nullable Vec3 shell() { return shell; }

    private void leaves() {
        double u = Math.min(1, (double) ++leap / ApexMoves.ABANDON_TICKS);
        boss.resetFallDistance();
        boss.setDeltaMovement(from.lerp(to, u).add(0, 4 * 1.6 * u * (1 - u), 0).subtract(boss.position()));
        boss.hasImpulse = true;
        boss.hurtMarked = true;
        if (leap < ApexMoves.ABANDON_TICKS) return;
        leap = -1;
        ApexShow.once(boss, ApexFx.BURST, ApexShow.ground(boss), boss.position(), 1.2);
        boss.combat().strikeDone();
    }

    private void runs() {
        Vec3 step = way(boss.combat().lockedYaw()).scale(ApexMoves.SCUTTLE_SPEED), next = boss.position().add(step.scale(2));
        if (boss.horizontalCollision) bumps++;
        if (++run > ApexMoves.SCUTTLE_TICKS || bumps > BUMPS || boss.combat().parried() || boss.bossUnstick().ring().outside(next.x, next.z)) {
            run = -1;
            boss.setDeltaMovement(0, Math.min(0, boss.getDeltaMovement().y), 0);
            boss.combat().strikeDone();
            return;
        }
        moves(step);
        var hit = boss.partMoves().area(Kind.SCUTTLE, met::contains);
        if (!hit.isEmpty()) {
            ApexShow.slash(boss, ApexFx.SLASH, Dye.STEEL, 1.2, 50, -50, 20, 0.6, 0.9);
            boss.playSound(PrimordiaSounds.APEX_WRECK_CLAW.get(), 2, 1);
        }
        met.addAll(hit);
        if (run % 3 == 0) ApexShow.once(boss, ApexFx.BURST, ApexShow.ground(boss), boss.position().subtract(step), 0.7);
    }

    /** One step nearer to its shell, unless somebody stands in its way. It gives up after a while, and lies there open. */
    private void goesHome(ServerLevel level) {
        Vec3 left = shell == null ? Vec3.ZERO : shell.subtract(boss.position()).multiply(1, 0, 1);
        if (left.length() < HOME) {
            home = -1;
            dons();
            boss.combat().strikeDone();
            return;
        }
        if (++home > ApexMoves.HOME_TICKS) {
            home = -1;
            boss.combat().stun(ApexMoves.HOME_STUN_TICKS);
            return;
        }
        boss.combat().heads((float) MoveRules.yawToward(left.x, left.z));
        double half = boss.getBbWidth() / 2;
        boolean stopped = level.getEntitiesOfClass(LivingEntity.class, boss.getBoundingBox().inflate(ApexMoves.HOME_STOPS + 1, 1, ApexMoves.HOME_STOPS + 1), boss.partMoves()::isFoe).stream()
                .anyMatch(e -> ApexMoves.inTheWay(e.getX() - boss.getX(), e.getZ() - boss.getZ(), left.x, left.z, half));
        moves(stopped ? Vec3.ZERO : left.normalize().scale(Math.min(ApexMoves.HOME_SPEED, left.length())));
        if (stopped && home % 8 == 0) boss.playSound(PrimordiaSounds.APEX_WRECK_CLAW.get(), 1.5f, 1);
    }

    /** It has its shell on again, wherever it stands. */
    private void dons() {
        if (shell == null) return;
        ApexShow.once(boss, ApexFx.BURST, Dye.DUST, shell, 1.8);
        if (shell.distanceTo(boss.position()) > 2) ApexShow.once(boss, ApexFx.BURST, Dye.DUST, boss.position(), 1.8);
        boss.playSound(PrimordiaSounds.APEX_WRECK_SHELL.get(), 2, 1);
        shell = null;
        boss.setShed(false);
    }
}
