package dev.primordia.neoforge.social;

import dev.primordia.core.social.Approach;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.wild.FoodChains;
import dev.primordia.neoforge.wild.spawn.HerdRhythmGoal;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.EnumSet;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A curious wild creature comes over to look at a player who keeps calm (rules in {@link Approach}): it walks up
 * to just outside the distance it would shy away at, so sneaking or holding out food it eats brings it closer.
 * Stay calm while it stands by you and it sniffs you, worth a little standing once a day per species. Sprint and
 * it bolts.
 */
public final class CuriousGoal extends Goal {
    /** World day each player was last sniffed by each species. */
    private static final ServerScoped<Map<UUID, Map<String, Long>>> SNIFFED = ServerScoped.of(() -> new ConcurrentHashMap<>()); // memory-only: once a species a day; a restart may allow one more that day

    private final CreatureEntity c;
    @Nullable private ServerPlayer at;
    private int wait, visit, near, repath;
    private long restUntil;
    private boolean greeted, sniffed;
    @Nullable private Vec3 last;

    public CuriousGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    /** The player it has come to look at, for tests. */
    @Nullable public ServerPlayer visiting() { return at; }

    /** Whether {@code c} would come and look at {@code p} now (how {@code p} is moving aside). */
    public static boolean interestedIn(CreatureEntity c, ServerPlayer p) {
        return !p.isSpectator() && p.isAlive() && !p.isSprinting() && !dev.primordia.neoforge.stage.Stages.isSpawnling(p)
                && p.distanceToSqr(c) < Approach.CURIOUS_RANGE * Approach.CURIOUS_RANGE
                && Approach.welcome(c.bandFor(p)) && !c.attacksOnSight(p) && !c.dominatedBy(p);
    }

    @Override
    public boolean canUse() {
        if (--wait > 0) return false; // a look about every three seconds (idle goals are asked every other tick)
        wait = 30;
        if (!Approach.curious(c.getUUID().getLeastSignificantBits()) || c.level().getGameTime() < restUntil) return false;
        if (!HerdRhythmGoal.applies(c) || c.isAsleep() || FoodChains.hungry(c) || !(c.level() instanceof ServerLevel level)) return false;
        ServerPlayer best = null;
        for (ServerPlayer p : level.players()) {
            if (!interestedIn(c, p) || !c.getSensing().hasLineOfSight(p)) continue;
            if (best == null || p.distanceToSqr(c) < best.distanceToSqr(c)) best = p;
        }
        at = best;
        return at != null;
    }

    @Override
    public boolean canContinueToUse() {
        return at != null && visit < Approach.VISIT_TICKS && near < Approach.LOOK_TICKS && HerdRhythmGoal.applies(c)
                && at.isAlive() && at.level() == c.level() && c.distanceToSqr(at) < 16 * 16 && Approach.welcome(c.bandFor(at));
    }

    @Override
    public void start() {
        visit = 0;
        near = 0;
        repath = 0;
        greeted = false;
        sniffed = false;
        last = at == null ? null : at.position();
    }

    @Override
    public void stop() {
        at = null;
        restUntil = c.level().getGameTime() + Approach.COOLDOWN_TICKS;
        c.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ServerPlayer p = at;
        if (p == null) return;
        visit++;
        c.getLookControl().setLookAt(p, 30, 30);
        if (visit % 10 == 0) { // how fast it has moved over the last half second
            double speed = last == null ? 0 : p.position().distanceTo(last) / 10;
            last = p.position();
            if (!Approach.calm(p.isSprinting(), speed) && near > 0) { // a sudden move right beside it
                FoodChains.spook(c, p);
                at = null;
                return;
            }
        }
        double stand = Approach.standOff(c.fleeDistance(p));
        if (gap(c, p) > stand + 0.5) {
            if (--repath <= 0) {
                repath = 10;
                c.getNavigation().moveTo(p, 0.7);
            }
            return;
        }
        c.getNavigation().stop();
        if (!greeted) {
            greeted = true;
            dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.CURIOUS);
        }
        if (++near >= Approach.SNIFF_TICKS && !sniffed) {
            sniffed = true;
            sniff(c, p);
        }
    }

    /** Why this creature isn't coming to look at {@code p} ("" if nothing stops it), for tests and commands. */
    public String blocker(ServerPlayer p) {
        if (!Approach.curious(c.getUUID().getLeastSignificantBits())) return "not the curious kind";
        if (c.level().getGameTime() < restUntil) return "had its look, resting " + (restUntil - c.level().getGameTime());
        if (!HerdRhythmGoal.applies(c)) return "busy";
        if (c.isAsleep()) return "asleep";
        if (FoodChains.hungry(c)) return "hungry";
        if (!interestedIn(c, p)) return "not interested";
        if (!c.getSensing().hasLineOfSight(p)) return "can't see them";
        return "";
    }

    /** The clear space between the two bodies (a big creature's middle is a long way from its nose). */
    public static double gap(CreatureEntity c, ServerPlayer p) {
        return c.distanceTo(p) - (c.getBbWidth() + p.getBbWidth()) / 2;
    }

    /** It has had a good look at you: a little standing with its species, once a day, and it is kept a while. */
    public static boolean sniff(CreatureEntity c, ServerPlayer p) {
        c.remember();
        dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.HAPPY);
        Memories.note(c, p, dev.primordia.core.social.Memory.SNIFFED);
        String species = Social.species(c);
        long day = dev.primordia.neoforge.clock.WorldClock.day(p.server);
        Map<String, Long> mine = SNIFFED.get().computeIfAbsent(p.getUUID(), k -> new ConcurrentHashMap<>());
        if (species.isEmpty() || mine.getOrDefault(species, -1L) == day) return false;
        mine.put(species, day);
        Social.changeReputation(p, c, Approach.SNIFF_STANDING);
        c.level().broadcastEntityEvent(c, (byte) 7); // hearts
        p.displayClientMessage(Notify.text("social.curious.sniffed", c.getName().getString()), true);
        return true;
    }
}
