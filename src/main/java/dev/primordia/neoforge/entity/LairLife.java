package dev.primordia.neoforge.entity;

import dev.primordia.core.anim.BodyTalk;
import dev.primordia.core.arena.LairAura;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.voice.Voice.Utterance;
import dev.primordia.neoforge.claim.Claims;
import dev.primordia.neoforge.network.CombatFeedbackPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.progress.Dens;
import dev.primordia.neoforge.progress.LairSites;
import dev.primordia.neoforge.util.Ticks;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * How an apex lives at its lair ({@link CreatureEntity#presence}): it rests in the middle, prowls inside its ring and never leaves it,
 * looks at whoever comes near and roars at them once, and what is wild keeps away from it. It still harms and pushes nobody.
 */
final class LairLife {
    /** It comes no nearer its ring than this, blocks. */
    static final double OFF_RING = 3;
    /** Its walks end no further than this from the middle. */
    private static final double PROWLS = 8;
    /** How fast it prowls, of its own speed. */
    private static final double SLOW = 0.55;
    /** Looks, a second apart, it gets to walk home before it is put there. From further off than the second it is put there at once. */
    private static final int WALKS_HOME = 20;
    private static final double LOST = 40;
    /** Out of its reach over or under it, it is somewhere it can't walk back from. */
    private static final double FELL = 6;
    /** How long it stands tall as it roars, ticks. */
    private static final int ROARS = 45;
    /** The most wild creatures it scares off at a time. */
    private static final int SCARES = 16;

    private final CreatureEntity c;
    /** When it last roared at each. Not saved: it greets everybody anew after a restart. */
    private final Map<UUID, Long> roared = new HashMap<>();
    @Nullable private ServerPlayer watched;
    private int out;

    LairLife(CreatureEntity c) { this.c = c; }

    /** Whether it has a ring to live in. */
    private boolean home() { return c.presence() && !c.away() && c.bossUnstick().ring().ring() > 0 && !c.isNoAi(); }

    void tick() {
        if (!c.isApex() || !home()) {
            watched = null;
            return;
        }
        if (Ticks.every(c, 40)) {
            Dens.tend(c);
            shun();
        }
        if (Ticks.every(c, 10)) look();
        if (Ticks.every(c, 20)) stay();
        if (watched != null) c.getLookControl().setLookAt(watched, 12, 40);
    }

    // ---- keeping to it -------------------------------------------------------------------------------------------

    private void stay() {
        BlockPos lair = c.bossUnstick().lair();
        Vec3 m = Vec3.atBottomCenterOf(lair);
        // A swimmer finds its own way about; this keeps it over its reef.
        if (!c.hasRestriction()) c.restrictTo(lair, (int) PROWLS + 1);
        double dx = c.getX() - m.x, dz = c.getZ() - m.z, far = Math.sqrt(dx * dx + dz * dz);
        boolean fell = Math.abs(c.getY() - m.y) > FELL && c.onGround();
        if (far <= c.bossUnstick().ring().ring() - OFF_RING + 1.5 && !fell) {
            out = 0;
            return;
        }
        if (far < LOST && !fell && out++ < WALKS_HOME) {
            c.getNavigation().moveTo(m.x, m.y, m.z, 1);
            return;
        }
        out = 0;
        ServerLevel level = (ServerLevel) c.level();
        puff(level);
        LairSites.settle(level, c, lair, lair);
        puff(level);
    }

    private void puff(ServerLevel level) {
        level.sendParticles(ParticleTypes.CLOUD, c.getX(), c.getY(0.4), c.getZ(), 30, c.getBbWidth() / 2, c.getBbHeight() / 3, c.getBbWidth() / 2, 0.02);
    }

    // ---- who comes near ------------------------------------------------------------------------------------------

    private void look() {
        ServerLevel level = (ServerLevel) c.level();
        if (watched != null && (!sees(watched) || watched.level() != level || watched.distanceToSqr(c) > LairAura.FORGETS * LairAura.FORGETS)) watched = null;
        ServerPlayer near = null;
        double least = LairAura.NOTICES * LairAura.NOTICES;
        for (ServerPlayer p : level.players()) {
            double d = p.distanceToSqr(c);
            if (d > least || !sees(p) || !c.getSensing().hasLineOfSight(p)) continue;
            least = d;
            near = p;
        }
        if (near == null) return;
        watched = near;
        long now = level.getGameTime();
        Long last = roared.get(near.getUUID());
        if (c.guards(near) || last != null && now - last < LairAura.ROARS_EVERY) return;
        roared.values().removeIf(t -> now - t >= LairAura.ROARS_EVERY);
        // One roar is for everybody who is there.
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(c) <= LairAura.FORGETS * LairAura.FORGETS) roared.put(p.getUUID(), now);
        roar(level);
    }

    private static boolean sees(ServerPlayer p) { return p.isAlive() && !p.isSpectator() && !p.isInvisible(); }

    /** All of a fight's roar but what it does to anybody. */
    private void roar(ServerLevel level) {
        c.getNavigation().stop();
        c.talk(BodyTalk.PROUD, ROARS);
        Voices.say(c, Utterance.ROAR);
        for (int i = 0; i < 32; i++) {
            double a = i * Math.PI / 16;
            level.sendParticles(ParticleTypes.POOF, c.getX() + Math.cos(a) * 1.5, c.getY() + 0.2, c.getZ() + Math.sin(a) * 1.5, 0, Math.cos(a), 0.02, Math.sin(a), 0.5);
        }
        for (ServerPlayer p : level.players()) {
            double shake = CombatRules.roarShake(c.getScale(), p.distanceTo(c), LairAura.FORGETS);
            if (shake > 0) Net.send(p, CombatFeedbackPayload.shake(shake));
        }
    }

    /** What is wild, and has nobody to fight, moves off. */
    private void shun() {
        ServerLevel level = (ServerLevel) c.level();
        int n = 0;
        for (PathfinderMob m : level.getEntitiesOfClass(PathfinderMob.class, c.getBoundingBox().inflate(LairAura.SHUNNED, 12, LairAura.SHUNNED), this::wild)) {
            if (m.distanceToSqr(c) > LairAura.SHUNNED * LairAura.SHUNNED || Claims.ownerAt(level.getServer(), level.dimension(), m.blockPosition()).isPresent()) continue;
            Vec3 to = DefaultRandomPos.getPosAway(m, 16, 7, c.position());
            if (to == null) continue;
            m.getNavigation().moveTo(to.x, to.y, to.z, 1.25);
            if (++n >= SCARES) return;
        }
    }

    private boolean wild(PathfinderMob m) {
        if (m == c || !m.isAlive() || m.getTarget() != null || m.isLeashed() || m.isPassenger() || m.isVehicle() || m.hasCustomName() || m.isInWater()) return false;
        if (m instanceof CreatureEntity o) return !o.isTame() && !o.isApex() && !o.isGiant() && !o.isAlpha() && o.groupOwner().isEmpty() && !o.isDoorWidth() && !o.champion().on();
        return m instanceof Animal a && !(a instanceof net.minecraft.world.entity.TamableAnimal t && t.isTame()) || m instanceof Monster;
    }

    /** Its day: it rests in the middle for a while, then takes a slow turn or two about the floor. It stands still while it looks at somebody. */
    static final class HomeGoal extends Goal {
        private final CreatureEntity c;
        private int wait, walks;

        HomeGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean canUse() { return c.isApex() && c.lairLife().home() && !(c.livesInWater() && c.isInWater()); }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public void tick() {
            LairLife life = c.lairLife();
            if (life.out > 0) return; // on its way back
            if (life.watched != null) {
                c.getNavigation().stop();
                wait = Math.max(wait, 60);
                return;
            }
            if (!c.getNavigation().isDone() || --wait > 0) return;
            Vec3 m = Vec3.atBottomCenterOf(c.bossUnstick().lair());
            var r = c.getRandom();
            if (walks-- > 0) {
                double a = Math.atan2(c.getZ() - m.z, c.getX() - m.x) + 0.7 + r.nextDouble() * 1.2, far = PROWLS * (0.6 + 0.4 * r.nextDouble());
                c.getNavigation().moveTo(m.x + Math.cos(a) * far, m.y, m.z + Math.sin(a) * far, SLOW);
                wait = 20 + r.nextInt(40);
            } else {
                c.getNavigation().moveTo(m.x, m.y, m.z, SLOW);
                walks = 2 + r.nextInt(4);
                wait = 400 + r.nextInt(500);
            }
        }
    }

    /** Who it looks at now, for tests. */
    @Nullable ServerPlayer watched() { return watched; }
}
