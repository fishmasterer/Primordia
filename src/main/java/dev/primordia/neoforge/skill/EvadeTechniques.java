package dev.primordia.neoforge.skill;

import dev.primordia.core.companion.MoveRules;
import dev.primordia.core.skill.Skill;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.neoforge.Motes;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Stuns;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.PlayerHeavy;
import dev.primordia.neoforge.form.SpitGlob;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What the techniques of Evading do in the world (docs/skills.md, "Techniques"). The numbers are in {@link TechniqueRules}; {@link Evade} says when a sidestep,
 * a brace or a parry happened, and who draws foes off a winded or downed player is in {@link Techniques#watch}.
 */
public final class EvadeTechniques {
    private EvadeTechniques() {}

    static void register() {
        // After Evade, which has its say first: what was dodged, parried or stopped is nobody's to take.
        NeoForge.EVENT_BUS.addListener(EvadeTechniques::incoming);
        NeoForge.EVENT_BUS.addListener(EvadeTechniques::landed);
    }

    // ---- links ------------------------------------------------------------------------------------------------------

    /** Whom a player's next bite answers, and until when. */
    private record Answer(LivingEntity who, long until) {}

    private static final ServerScoped<Map<UUID, Answer>> PARRIED = ServerScoped.perPlayer(HashMap::new), BRACED = ServerScoped.perPlayer(HashMap::new); // memory-only: a second or two long
    /** Until when each player's Heavy move follows a sidestep that a blow went through. */
    private static final ServerScoped<Map<UUID, Long>> THROUGH = ServerScoped.perPlayer(HashMap::new); // memory-only: a second or two long

    private static long until(ServerPlayer p) { return p.level().getGameTime() + TechniqueRules.linkTicks(Techniques.own(p)); }

    /** They parried a blow or a shot of this one's. */
    public static void parried(ServerPlayer p, LivingEntity by) { if (Techniques.has(p, Talent.RIPOSTE)) PARRIED.get().put(p.getUUID(), new Answer(by, until(p))); }

    /** Their brace met one, and it was no parry. */
    public static void braced(ServerPlayer p, LivingEntity by) { if (Techniques.has(p, Talent.SHOVE_BACK)) BRACED.get().put(p.getUUID(), new Answer(by, until(p))); }

    /** A blow went through their sidestep. */
    public static void slipped(ServerPlayer p) { if (Techniques.has(p, Talent.STEP_IN)) THROUGH.get().put(p.getUUID(), until(p)); }

    /** Whether the Heavy move they start at {@code now} winds up as a link. Once. */
    public static boolean stepsIn(ServerPlayer p, long now) {
        Long until = THROUGH.get().remove(p.getUUID());
        return until != null && now <= until && Techniques.has(p, Talent.STEP_IN);
    }

    private static boolean answers(Map<UUID, Answer> all, ServerPlayer p, LivingEntity e, Talent t) {
        Answer a = all.get(p.getUUID());
        if (a == null || a.who != e || p.level().getGameTime() > a.until || !Techniques.has(p, t)) return false;
        all.remove(p.getUUID());
        return true;
    }

    /** A player's plain bite landed. */
    private static void landed(LivingDamageEvent.Post e) {
        LivingEntity hit = e.getEntity();
        DamageSource s = e.getSource();
        if (hit.level().isClientSide || e.getNewDamage() <= 0 || !hit.isAlive() || !(s.getEntity() instanceof ServerPlayer p) || Stuns.isMove(s) || BodySkills.way(s).filter(w -> w == Skill.CLAWS).isEmpty()
                || !PlayerHeavy.foe(p, hit)) return;
        if (answers(PARRIED.get(), p, hit, Talent.RIPOSTE)) Techniques.trip(p, hit);
        if (answers(BRACED.get(), p, hit, Talent.SHOVE_BACK)) {
            if (Techniques.yields(Techniques.size(p), hit) == TechniqueRules.Yields.FALLS) Techniques.trip(p, hit);
            ClawTechniques.shoved(p, hit, TechniqueRules.SHOVED);
        }
    }

    // ---- a sidestep -------------------------------------------------------------------------------------------------

    /** Where a sidestep along {@code dir} ends that goes past a foe in its way, or null if there is none near enough, no clear way or no room to stand behind it. */
    @Nullable
    public static Vec3 behind(ServerPlayer p, Vec3 dir) {
        Vec3 way = new Vec3(dir.x, 0, dir.z);
        if (!p.onGround() || way.lengthSqr() < 1e-4 || !Techniques.has(p, Talent.SLIP_BEHIND)) return null;
        Vec3 d = way.normalize();
        double ahead = Double.MAX_VALUE, past = 0;
        LivingEntity foe = null;
        for (LivingEntity e : p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(TechniqueRules.SLIP_WITHIN, 0, TechniqueRules.SLIP_WITHIN), e -> PlayerHeavy.foe(p, e))) {
            double dx = e.getX() - p.getX(), dz = e.getZ() - p.getZ(), along = dx * d.x + dz * d.z, r = (p.getBbWidth() + e.getBbWidth()) / 2;
            if (along <= 0 || Math.abs(dx * d.z - dz * d.x) >= r || along - r > TechniqueRules.SLIP_WITHIN || along >= ahead) continue;
            ahead = along;
            past = along + r + TechniqueRules.SLIP_PAST;
            foe = e;
        }
        if (foe == null) return null;
        AABB at = p.getBoundingBox().deflate(0.01);
        for (double s = 0.5; s < past; s += 0.5) if (!p.level().noBlockCollision(p, at.move(d.scale(s)))) return null;
        AABB there = at.move(d.scale(past));
        LivingEntity passed = foe;
        boolean room = p.level().noCollision(p, there) && !p.level().noBlockCollision(p, there.move(0, -0.6, 0))
                && p.level().getEntitiesOfClass(LivingEntity.class, there, e -> e != p && e != passed && e.isAlive() && !e.isSpectator()).isEmpty();
        return room ? p.position().add(d.scale(past)) : null;
    }

    /** A sidestep of theirs happened: theirs who are in reach of a wide move that is coming at the player hop away from it. */
    public static void stepped(ServerPlayer p) {
        if (!Techniques.taught(p, Talent.SCATTER)) return;
        double far = TechniqueRules.TAUGHT_NEAR;
        for (CreatureEntity foe : p.level().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(far), c -> c.isAlive() && c.isWindingUp() && c.attackingTarget() == p && MoveRules.wide(c.combatKind()))) {
            double reach = MoveRules.shape(foe.combatKind()).reach() + foe.getBbWidth() / 2;
            for (CreatureEntity c : Techniques.ready(p, true)) {
                Vec3 away = new Vec3(c.getX() - foe.getX(), 0, c.getZ() - foe.getZ());
                if (c == foe || c.isOrderedToSit() || away.length() - c.getBbWidth() / 2 > reach) continue;
                away = (away.lengthSqr() < 1e-4 ? Vec3.directionFromRotation(0, foe.getYRot()) : away.normalize()).scale(TechniqueRules.SCATTER_HOP);
                if (c.ledgeAhead(away.x, away.z)) continue;
                c.getNavigation().stop();
                c.setDeltaMovement(away.x, TechniqueRules.SCATTER_UP, away.z);
                c.hurtMarked = true;
            }
        }
    }

    // ---- shots ------------------------------------------------------------------------------------------------------

    /** A parry of theirs met something shot at them: it goes back at whoever shot it. Spat globs, quills, bolts and arrows do; anything else is only stopped. */
    public static void sendBack(ServerPlayer p, @Nullable Entity shot, LivingEntity at) {
        if (!Techniques.has(p, Talent.SEND_IT_BACK)) return;
        if (shot instanceof SpitGlob g) g.sentBack(p, at);
        else if (shot instanceof AbstractArrow a && a.getType().create(a.level()) instanceof AbstractArrow back) {
            // Another of the same: this one turns and drops by itself once it has been stopped.
            CompoundTag tag = a.saveWithoutId(new CompoundTag());
            tag.remove("UUID");
            back.load(tag);
            back.setOwner(p);
            back.setPos(p.getEyePosition());
            Vec3 to = at.position().add(0, at.getBbHeight() * 0.5, 0).subtract(back.position());
            double v = a.getDeltaMovement().length(), ticks = to.length() / Math.max(0.1, v);
            back.shoot(to.x, to.y + back.getGravity() * ticks * ticks / 2, to.z, (float) v, 0);
            a.level().addFreshEntity(back);
            a.discard();
        }
    }

    // ---- what theirs take for them ----------------------------------------------------------------------------------

    /** When each creature last took a blow for its player, and when one last got out of the way of a shot. */
    private static final ServerScoped<Map<UUID, Long>> GUARDED = ServerScoped.of(HashMap::new), TURNED = ServerScoped.of(HashMap::new); // memory-only: seconds long

    /** Whether it may do so again now; if {@code does}, it has. */
    private static boolean rested(Map<UUID, Long> all, CreatureEntity c, boolean does) {
        long now = c.level().getGameTime();
        all.values().removeIf(at -> now - at >= TechniqueRules.GUARD_EVERY_TICKS);
        return does ? all.putIfAbsent(c.getUUID(), now) == null : !all.containsKey(c.getUUID());
    }

    private static void incoming(LivingIncomingDamageEvent e) {
        if (e.getEntity().level().isClientSide || e.getAmount() <= 0) return;
        DamageSource s = e.getSource();
        if (e.getEntity() instanceof ServerPlayer p && guarded(p, s, e.getOriginalAmount())) e.setCanceled(true);
        else if (e.getEntity() instanceof CreatureEntity c && s.getDirectEntity() instanceof Projectile && s.getDirectEntity() != s.getEntity()
                && Techniques.teacher(c, Talent.TURN_ASIDE) != null && rested(TURNED.get(), c, true)) e.setCanceled(true);
    }

    /** A blow from behind is taken by one of theirs who is right by them, as if it had been meant for it. */
    private static boolean guarded(ServerPlayer p, DamageSource s, float amount) {
        if (!(s.getEntity() instanceof LivingEntity by) || by == p || p.invulnerableTime > 10 || Forms.isDowned(p) || s.is(DamageTypeTags.IS_EXPLOSION) || s.is(DamageTypeTags.BYPASSES_INVULNERABILITY)
                || MoveRules.zone(p.getYRot(), by.getX() - p.getX(), by.getZ() - p.getZ()) != MoveRules.Zone.REAR
                || BodySkills.player(by).isPresent() && !PrimordiaConfig.creaturePvp() || !Techniques.taught(p, Talent.WATCH_MY_BACK)) return false;
        CreatureEntity c = Techniques.theirs(p).stream().filter(x -> x != by && p.distanceTo(x) <= TechniqueRules.BACK_WITHIN && rested(GUARDED.get(), x, false) && ClawTechniques.goes(p, x, by))
                .min(Comparator.comparingDouble(p::distanceToSqr)).orElse(null);
        if (c == null) return false;
        rested(GUARDED.get(), c, true);
        c.invulnerableTime = 0;
        c.hurt(s, amount);
        p.serverLevel().sendParticles(Motes.CLAW.type(), c.getX(), c.getY(0.6), c.getZ(), 1, 0, 0, 0, 0);
        return true;
    }
}
