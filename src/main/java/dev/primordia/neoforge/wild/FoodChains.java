package dev.primordia.neoforge.wild;

import dev.primordia.core.progress.Diet;
import dev.primordia.core.wild.FoodChain;
import dev.primordia.core.wild.SeaLife;
import dev.primordia.core.wild.spawn.HerdRhythm;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.social.Social;
import dev.primordia.neoforge.wild.spawn.HerdRhythmGoal;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Objects;

/**
 * The wild food chain in the world (rules in {@link FoodChain}): hungry wild meat-eaters stalk other species'
 * herds, and a herd that notices calls the alarm, runs together and leaves its alpha facing the hunter. Only
 * wildlife the spawner made takes part, on both sides; pets, tribes, cities, raiders, giants and the apex don't.
 * With the {@code wildVanillaLife} setting, wild vanilla meat animals are prey too ({@link #vanillaPrey}), and
 * {@link VanillaHunters} sends vanilla wolves and foxes after small wild plant-eaters.
 */
public final class FoodChains {
    private FoodChains() {}

    /** One wild creature's part in the chain. Memory-only: a reloaded hunter is simply hungry again. */
    public static final class State {
        /** A kill it has smelt, and until when it makes for it (scavengers). */
        @Nullable Vec3 carrion;
        long carrionUntil;
        /** The way its herd runs from a player, all of it the same. */
        @Nullable Vec3 heading;
        /** Its herd has just turned, until when. */
        long turnedUntil;
        boolean swerves;
        long satedUntil, retryAt, chaseUntil, lastCall = -1000;
        /** Game time it last broke away from a losing fight. */
        long routedAt = -100000;
        /** Game time at which this member takes over a herd that lost its alpha (0 = it isn't the heir). */
        long leadsFrom;
        /** A wild creature of another species, or a wild vanilla animal ({@link #vanillaPrey}). */
        @Nullable LivingEntity prey;
        @Nullable LivingEntity threat;
        @Nullable Vec3 fleeTo;
        long panicUntil;
        /** Its place in the ball of a frightened school, of how many, and when that formed; {@code fleeTo} is the middle. */
        int ballPlace, ballSize;
        /** What one of the caves has on its mind. */
        public final DeepLives.State deep = new DeepLives.State();
        long ballSince;

        /** Whether it circles in a ball with its school. */
        public boolean balled() { return threat != null && ballSize > 0; }

        /** The animal it is chasing, if any. */
        @Nullable public LivingEntity prey() { return prey; }

        /** The hunter it is running from, if any. */
        @Nullable public LivingEntity threat() { return threat; }

        /** What it chased got away to where it can't live: it tries again later. */
        public void giveUp(CreatureEntity self) {
            if (prey == null) return;
            prey = null;
            retryAt = self.level().getGameTime() + FoodChain.RETRY_TICKS;
        }

        /** True if it is next in line to lead its herd. */
        public boolean heir() { return leadsFrom > 0; }

        /** Brings the heir's day forward to now (game tests). */
        public void crownNow() { if (leadsFrom > 0) leadsFrom = 1; }
    }

    /** Wildlife the spawner made that lives free, on land or in the sea: the only creatures that hunt or are hunted. */
    public static boolean inChain(CreatureEntity c) {
        return c.isAlive() && c.wildMark() != null && HerdRhythmGoal.livesFree(c) && !c.isDowned()
                && c.genome().isPresent();
    }

    /** A grown wild meat-eater whose last meal was long enough ago. Game tests make one hungry with {@link #starve}. */
    public static boolean hungry(CreatureEntity c) {
        if (!inChain(c) || c.isBaby() || c.diet() != Diet.CARNIVORE || scavenger(c) || DeepLives.way(c) == dev.primordia.core.wild.DeepLife.Way.DIG) return false;
        long now = c.level().getGameTime();
        State s = c.foodChain();
        long first = s.satedUntil != 0 ? s.satedUntil
                : FoodChain.firstHungryAt(c.wildMark().spawnedAt, c.getUUID().getLeastSignificantBits());
        return now >= first && now >= s.retryAt;
    }

    /** Whether this one lives off what others kill. */
    public static boolean scavenger(CreatureEntity c) {
        return c.wildMark() != null && dev.primordia.core.wild.PlanetNatives.Native.scavenges(c.wildMark().niche);
    }

    /** Every scavenger near a kill comes for what is left of it. */
    public static void smell(CreatureEntity kill) {
        for (CreatureEntity m : kill.level().getEntitiesOfClass(CreatureEntity.class, kill.getBoundingBox().inflate(FoodChain.CARRION_RANGE, 16, FoodChain.CARRION_RANGE),
                m -> inChain(m) && scavenger(m) && m.getTarget() == null)) {
            m.foodChain().carrion = kill.position();
            m.foodChain().carrionUntil = kill.level().getGameTime() + FoodChain.CARRION_TICKS;
            m.setAwakeUntil(m.foodChain().carrionUntil);
        }
    }

    /** A scavenger on its way to a kill, and eating there. */
    private static void feast(CreatureEntity c, State s, long now) {
        if (now >= s.carrionUntil) {
            s.carrion = null;
        } else if (c.getTarget() != null || s.threat != null) {
            return; // a fight or a fright first
        } else if (c.position().distanceToSqr(s.carrion) > 3 * 3) {
            c.getNavigation().moveTo(s.carrion.x, s.carrion.y, s.carrion.z, 1.1);
        } else {
            c.getNavigation().stop();
            c.playEat();
            dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.EAT);
            s.carrion = null;
        }
    }

    /** Nothing eats a drifter. */
    static boolean stings(CreatureEntity c) { return way(c) == SeaLife.Way.DRIFT; }

    /** How it lives, if it is of the sea; {@code SCHOOL} for anything else. */
    public static SeaLife.Way way(CreatureEntity c) { return c.isAquatic() ? c.wildMark().way() : SeaLife.Way.SCHOOL; }

    /**
     * What a blow from {@code by} does to a frightened sea creature, as a share: a bite at one in a ball often finds nothing,
     * and a sheller closes at the first touch.
     */
    public static double lands(CreatureEntity c, net.minecraft.world.entity.Entity by) {
        if (!c.isAquatic() || !(by instanceof LivingEntity l)) return 1;
        if (way(c) == SeaLife.Way.CREEP) {
            boolean closed = c.foodChain().threat != null;
            spook(c, l);
            return closed ? SeaLife.CLOSED : 1;
        }
        return c.foodChain().balled() && by instanceof CreatureEntity h && inChain(h) && c.getRandom().nextDouble() < SeaLife.MISSES ? 0 : 1;
    }

    /** A drifter stings a player that touches it. */
    private static void sting(CreatureEntity c) {
        for (var p : c.level().getEntitiesOfClass(net.minecraft.world.entity.player.Player.class, c.getBoundingBox().inflate(0.15), p -> p.isAlive() && !p.isCreative() && !p.isSpectator()))
            if (dev.primordia.neoforge.util.Ticks.every(c, SeaLife.STING_TICKS)) p.hurt(c.damageSources().sting(c), SeaLife.STING);
    }

    /** Makes a hunter hungry now (game tests and the debug command). */
    public static void starve(CreatureEntity c) {
        c.foodChain().satedUntil = 1;
        c.foodChain().retryAt = 0;
    }

    public static boolean sameHerd(CreatureEntity a, CreatureEntity b) {
        Object k = HerdRhythmGoal.herdKey(a);
        return a == b || (k != null && k.equals(HerdRhythmGoal.herdKey(b)));
    }

    /** The herd around {@code c}, itself included. */
    static List<CreatureEntity> herd(CreatureEntity c, double range) {
        return c.level().getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(range),
                m -> m.isAlive() && !m.isTame() && sameHerd(c, m));
    }

    /** The hungry packmates close enough to join a hunt, the hunter included. */
    static List<CreatureEntity> pack(CreatureEntity hunter) {
        return herd(hunter, FoodChain.ALARM_RANGE).stream().filter(m -> m == hunter || (hungry(m) && m.getTarget() == null)).toList();
    }

    /**
     * The animal a hungry hunter would go for now, or null: another species' wildlife it can take on and reach, or a
     * wild vanilla animal ({@link #vanillaPrey}).
     */
    @Nullable
    public static LivingEntity pickPrey(CreatureEntity hunter) {
        String species = Social.species(hunter);
        int pack = pack(hunter).size();
        AABB box = hunter.getBoundingBox().inflate(FoodChain.SCAN_RANGE, 8, FoodChain.SCAN_RANGE);
        List<CreatureEntity> around = hunter.level().getEntitiesOfClass(CreatureEntity.class, box,
                m -> m != hunter && inChain(m) && !stings(m) && hunter.elements().hunts(m) && !sameHerd(hunter, m) && !species.equals(Social.species(m))
                        && FoodChain.takesOn(hunter.getMaxHealth(), pack, m.getMaxHealth()));
        LivingEntity best = null;
        double bestScore = Double.NEGATIVE_INFINITY;
        for (CreatureEntity m : around) {
            double score = FoodChain.preyScore(m.isBaby(), m.getHealth() / m.getMaxHealth(), fromHerd(m, around), hunter.distanceTo(m));
            if (score > bestScore) {
                best = m;
                bestScore = score;
            }
        }
        if (!vanillaLife()) return best;
        for (Animal a : hunter.level().getEntitiesOfClass(Animal.class, box,
                a -> vanillaPrey(a) && hunter.elements().hunts(a) && FoodChain.takesOn(hunter.getMaxHealth(), pack, a.getMaxHealth()))) {
            double score = FoodChain.preyScore(false, a.getHealth() / a.getMaxHealth(), 0, hunter.distanceTo(a));
            if (score > bestScore) {
                best = a;
                bestScore = score;
            }
        }
        return best;
    }

    /** The {@code wildVanillaLife} server setting: Primordia's wild life and vanilla's share one food chain. */
    public static boolean vanillaLife() {
        return dev.primordia.neoforge.PrimordiaConfig.get(dev.primordia.neoforge.PrimordiaConfig.WILD_VANILLA_LIFE);
    }

    /**
     * A vanilla animal a wild meat-eater may hunt: grown, a meat animal (cow, pig, sheep, chicken, rabbit), above the
     * breeding floor the tribes' hunters keep, and nobody's: never tamed, named or leashed, and never on claimed
     * land, so farms, Pens and Nest ground inside a claim are safe.
     */
    public static boolean vanillaPrey(Animal a) {
        if (a instanceof CreatureEntity || a.hasCustomName() || a.isLeashed()) return false;
        if (!dev.primordia.neoforge.tribe.TribeGoals.prey(null, a)) return false;
        return !(a.level() instanceof net.minecraft.server.level.ServerLevel sl)
                || dev.primordia.neoforge.claim.Claims.ownerAt(sl.getServer(), sl.dimension(), a.blockPosition()).isEmpty();
    }

    /** Whether a stalk on {@code prey} may go on: wildlife still in the chain, or a vanilla animal still free. */
    public static boolean stillPrey(LivingEntity prey) {
        return prey instanceof CreatureEntity c ? inChain(c) : prey instanceof Animal a && a.isAlive() && vanillaPrey(a);
    }

    /** How far {@code m} stands from the middle of its herd, among the creatures in {@code seen}. */
    private static double fromHerd(CreatureEntity m, List<CreatureEntity> seen) {
        double x = 0, z = 0;
        int n = 0;
        for (CreatureEntity o : seen)
            if (sameHerd(m, o)) {
                x += o.getX();
                z += o.getZ();
                n++;
            }
        if (n < 2) return 0;
        double dx = m.getX() - x / n, dz = m.getZ() - z / n;
        return Math.sqrt(dx * dx + dz * dz);
    }

    /** Whether a hunter would take {@code e}, wherever it is. */
    public static boolean takes(CreatureEntity hunter, LivingEntity e) {
        if (!hunter.elements().hunts(e) || !FoodChain.takesOn(hunter.getMaxHealth(), 1, e.getMaxHealth())) return false;
        return e instanceof CreatureEntity m ? inChain(m) && !sameHerd(hunter, m) && !Social.species(hunter).equals(Social.species(m)) : vanillaLife() && e instanceof Animal a && vanillaPrey(a);
    }

    /** It has come down on its prey, without a stalk. */
    public static void pounce(CreatureEntity hunter, LivingEntity prey) { charge(hunter, prey); }

    /** The stalk is over: the hunter and its hungry packmates charge. The herd sees a charge coming. */
    static void charge(CreatureEntity hunter, LivingEntity prey) {
        long until = hunter.level().getGameTime() + FoodChain.CHASE_TICKS;
        for (CreatureEntity m : pack(hunter)) {
            m.foodChain().prey = prey;
            m.foodChain().chaseUntil = until;
            m.setTarget(prey);
        }
        if (prey instanceof CreatureEntity c) alarm(c, hunter); // a vanilla animal bolts once it is hit, as vanilla's do
    }

    /** How this herd member is keeping watch right now. */
    static FoodChain.Watch watch(CreatureEntity m) {
        if (m.isAsleep()) return FoodChain.Watch.ASLEEP;
        boolean sentry = HerdRhythmGoal.of(m).map(HerdRhythmGoal::keepsWatch).orElse(false);
        return sentry ? FoodChain.Watch.SENTRY : FoodChain.Watch.AWAKE;
    }

    /**
     * One look round by the herd of {@code prey} for a hunter creeping up: the first member to notice calls the alarm.
     *
     * @return true if the hunter was seen
     */
    static boolean look(LivingEntity target, CreatureEntity hunter) {
        if (!(target instanceof CreatureEntity prey)) // a vanilla animal: one wary look of its own, as an awake herd member
            return hunter.getRandom().nextDouble() < FoodChain.noticeChance(target.distanceTo(hunter), FoodChain.noticeRange(FoodChain.Watch.AWAKE, true));
        for (CreatureEntity m : herd(prey, FoodChain.ALARM_RANGE)) {
            double range = FoodChain.noticeRange(watch(m), true);
            if (m.getRandom().nextDouble() < FoodChain.noticeChance(m.distanceTo(hunter), range)) {
                alarm(m, hunter);
                return true;
            }
        }
        return false;
    }

    /**
     * {@code caller} has seen (or felt) {@code hunter}: it calls, the herd in earshot wakes and runs together away
     * from the hunter, and the alpha turns to face it.
     */
    public static void alarm(CreatureEntity caller, LivingEntity hunter) {
        if (caller.level().isClientSide || !inChain(caller) || !hunter.isAlive()) return;
        long now = caller.level().getGameTime();
        State mine = caller.foodChain();
        if (mine.threat == hunter && now - mine.lastCall < 40) return; // already calling about this one
        mine.lastCall = now;
        dev.primordia.neoforge.voice.Voices.say(caller, dev.primordia.core.voice.Voice.Utterance.CALL);
        List<CreatureEntity> herd = herd(caller, FoodChain.ALARM_RANGE);
        double x = 0, z = 0;
        for (CreatureEntity m : herd) {
            x += m.getX();
            z += m.getZ();
        }
        double[] to = FoodChain.fleePoint(x / herd.size(), z / herd.size(), hunter.getX(), hunter.getZ(), inTheWay(caller, hunter));
        // A hunter after a young one also has the grown member nearest that young one to deal with.
        CreatureEntity after = hunter instanceof CreatureEntity h && h.foodChain().prey instanceof CreatureEntity p ? p : null;
        CreatureEntity guardian = after != null && after.isBaby() && sameHerd(caller, after) ? HerdLives.guardian(after, FoodChain.ALARM_RANGE) : null;
        for (CreatureEntity m : herd) {
            m.setAwakeUntil(now + HerdRhythm.CALM_TICKS);
            State s = m.foodChain();
            if (m == guardian || FoodChain.response(m.isAlpha(), m.isBaby()) == FoodChain.Response.STAND) {
                if (m.getTarget() == null) m.setTarget(hunter);
                continue;
            }
            boolean was = s.balled();
            s.threat = hunter;
            s.panicUntil = now + FoodChain.PANIC_TICKS;
            s.heading = new Vec3(to[0] - x / herd.size(), 0, to[1] - z / herd.size()).normalize();
            s.ballSize = 0;
            if (m.isAquatic() && way(m) != SeaLife.Way.CREEP && !(way(m) == SeaLife.Way.HIDE && HerdFleeGoal.cover(m) != null) && herd.size() > 2) {
                s.ballPlace = herd.indexOf(m);
                s.ballSize = herd.size();
                if (!was) s.ballSince = now;
                s.fleeTo = new Vec3(x / herd.size(), herd.stream().mapToDouble(CreatureEntity::getY).average().orElse(m.getY()), z / herd.size());
                s.lastCall = now;
                continue;
            }
            // Each keeps its place in the herd as it runs, so they neither pile onto one block nor scatter.
            s.fleeTo = new Vec3(to[0] + (m.getX() - x / herd.size()), m.getY(), to[1] + (m.getZ() - z / herd.size()));
            s.lastCall = now;
        }
    }

    /**
     * A player has struck {@code hit}, or killed it: if it is one of a wild herd of plant-eaters, the herd runs together.
     * One on its own, and any that eats meat, stands and fights as before.
     */
    public static void struck(CreatureEntity hit, net.minecraft.server.level.ServerPlayer by) {
        if (hit.isTame() || hit.wildMark() == null || !hit.isWildHerbivore() || HerdRhythmGoal.herdKey(hit) == null) return;
        CreatureEntity caller = null;
        int herd = 0;
        for (CreatureEntity m : herd(hit, FoodChain.ALARM_RANGE)) {
            if (!inChain(m)) continue;
            herd++;
            if (caller == null || m == hit) caller = m;
        }
        if (caller != null && herd >= (hit.isAlive() ? 2 : 1)) alarm(caller, by);
    }

    /** Where the companions of the player it runs from (or of the companion's owner) stand, for a herd to turn from. */
    static List<double[]> inTheWay(CreatureEntity c, LivingEntity from) {
        LivingEntity owner = from instanceof CreatureEntity m && m.isTame() ? m.getOwner() : from;
        if (!(owner instanceof net.minecraft.world.entity.player.Player)) return List.of();
        return c.level().getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(FoodChain.TURN_AHEAD),
                m -> m != from && m.isTame() && m.getOwner() == owner && !m.isDowned()).stream().map(m -> new double[] {m.getX(), m.getZ()}).toList();
    }

    private static final int TURNS_AGAIN = 16;

    /** {@code c} runs from a player, and that player or one of their companions is in its way: its whole herd turns with it. */
    static void turn(CreatureEntity c, LivingEntity from) {
        State mine = c.foodChain();
        long now = c.level().getGameTime();
        if (mine.heading == null || now < mine.turnedUntil) return;
        List<double[]> by = new java.util.ArrayList<>(inTheWay(c, from));
        by.add(new double[] {from.getX(), from.getZ()});
        double x = c.getX(), z = c.getZ();
        double[] to = FoodChain.fleePoint(x, z, x - mine.heading.x, z - mine.heading.z, by);
        Vec3 heads = new Vec3(to[0] - x, 0, to[1] - z).normalize();
        if (heads.dot(mine.heading) > 0.99) return;
        for (CreatureEntity m : herd(c, FoodChain.ALARM_RANGE)) {
            State s = m.foodChain();
            if (s.threat != from || s.heading == null || s.balled()) continue;
            s.heading = heads;
            s.turnedUntil = now + TURNS_AGAIN;
            s.fleeTo = m.position().add(heads.scale(FoodChain.FLEE_DISTANCE));
            s.swerves = true;
        }
    }

    /** Something startled this one creature (a sudden move beside it): it bolts from {@code from} on its own. */
    public static void spook(CreatureEntity c, LivingEntity from) {
        State s = c.foodChain();
        s.threat = from;
        s.fleeTo = null;
        s.heading = null;
        s.ballSize = 0;
        s.panicUntil = c.level().getGameTime() + FoodChain.PANIC_TICKS / 2;
    }

    /**
     * {@code c} has just been hurt by {@code by}: free wildlife that is losing drops the fight and runs, once (rules
     * in {@link dev.primordia.core.companion.PackTactics}). Alphas, the young, and anything defending its nest or its
     * young fight on.
     *
     * @return true if it broke away
     */
    public static boolean maybeBreakAway(CreatureEntity c, LivingEntity by) {
        if (!inChain(c) || !by.isAlive()) return false;
        State s = c.foodChain();
        long now = c.level().getGameTime();
        boolean stands = c.isAlpha() || c.isBaby() || c.defendsHomeAgainst(by)
                || herd(c, dev.primordia.core.wild.HerdLife.GUARD_RANGE).stream().anyMatch(CreatureEntity::isBaby); // its young are here
        if (!dev.primordia.core.companion.PackTactics.breaksAway(c.getHealth() / c.getMaxHealth(), stands, now - s.routedAt)) return false;
        s.routedAt = now;
        s.prey = null;
        s.threat = by;
        s.fleeTo = null;
        s.heading = null;
        s.ballSize = 0;
        s.panicUntil = now + dev.primordia.core.companion.PackTactics.ROUT_TICKS;
        c.setTarget(null);
        c.setLastHurtByMob(null);
        dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.CALL);
        if (by instanceof net.minecraft.server.level.ServerPlayer p) dev.primordia.neoforge.social.Memories.ranFrom(c, p);
        return true;
    }

    /** Whether it is running from something now. */
    public static boolean panics(CreatureEntity c) { return c.foodChain().panicUntil > c.level().getGameTime(); }

    /** Ends this creature's fright now (someone it trusts settled it). */
    public static void settle(CreatureEntity c) {
        State s = c.foodChain();
        s.threat = null;
        s.fleeTo = null;
        s.heading = null;
        s.panicUntil = 0;
    }

    /** A meal it didn't hunt for: not hungry again for at least {@code ticks}. */
    public static void feed(CreatureEntity c, int ticks) {
        State s = c.foodChain();
        s.satedUntil = Math.max(s.satedUntil, c.level().getGameTime() + ticks);
    }

    /** Twice a second for each wild creature: ends a chase that caught its prey or got nowhere, and a spent panic. */
    public static void tick(CreatureEntity c) {
        State s = c.foodChain();
        long now = c.level().getGameTime();
        if (stings(c)) sting(c);
        DeepLives.tick(c);
        if (s.threat != null && (now >= s.panicUntil || !s.threat.isAlive())) {
            s.threat = null;
            s.fleeTo = null;
        s.heading = null;
        }
        if (s.leadsFrom > 0 && now >= s.leadsFrom) HerdLives.succeed(c);
        if (s.carrion != null) feast(c, s, now);
        LivingEntity prey = s.prey;
        if (prey == null) return;
        if (prey.isDeadOrDying()) { // caught: it eats, and the pack beside it shares the meal
            for (CreatureEntity m : herd(c, 12)) {
                State ms = m.foodChain();
                ms.satedUntil = now + FoodChain.SATED_TICKS;
                if (ms.prey == prey) ms.prey = null;
            }
            s.prey = null;
            if (prey instanceof CreatureEntity kill) smell(kill);
            c.playEat();
            dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.EAT);
        } else if (!Objects.equals(c.getTarget(), prey)) { // something else took over (a fight, a player)
            s.prey = null;
        } else if (now >= s.chaseUntil || !prey.isAlive() || (prey instanceof TamableAnimal t && t.isTame())) { // outrun: try again later
            s.prey = null;
            s.retryAt = now + FoodChain.RETRY_TICKS;
            c.setTarget(null);
            c.getNavigation().stop();
        }
    }
}
