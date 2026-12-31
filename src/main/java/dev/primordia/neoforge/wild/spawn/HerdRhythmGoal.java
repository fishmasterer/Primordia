package dev.primordia.neoforge.wild.spawn;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.wild.spawn.HerdRhythm;
import dev.primordia.core.wild.spawn.HerdRhythm.Phase;
import dev.primordia.core.wild.spawn.Niche;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A wild herd's day (step 4 of the wild spawning design), in place of the random stroll: forage as a group, walk to
 * water around midday, gather at dusk, sleep at night with one sentry awake. Fights, fleeing, Impress and nest
 * defence always come first (they stop this goal). Water and cover are searched once when a phase starts.
 */
public final class HerdRhythmGoal extends Goal {
    private final CreatureEntity c;
    private Phase phase;
    private BlockPos spot;       // water for DRINK, cover for SLEEP or rain
    private boolean searched;
    private int wait, check, refresh;
    private CreatureEntity lead;
    private boolean sentry;
    private Vec3 town; // the middle of the city or camp it is in, if any

    /** Last water found per herd, so a herd searches once rather than once per member. */
    private static final dev.primordia.neoforge.util.ServerScoped<Map<Object, BlockPos>> WATER = dev.primordia.neoforge.util.ServerScoped.of(() -> new HashMap<>()); // memory-only: last water found per herd

    public HerdRhythmGoal(CreatureEntity c) {
        this.c = c;
        setFlags(EnumSet.of(Flag.MOVE));
    }

    /** Wild creatures that live by a rhythm or the water rather than strolling: not owned, kept, a giant or the apex. */
    public static boolean livesFree(CreatureEntity c) {
        return !c.isTame() && c.groupOwner().isEmpty() && c.keptAt() == null && !c.isGiant() && !c.isApex();
    }

    /** Land wildlife living free right now: not in a fight, downed or being impressed (schools have WaterLifeGoal). */
    public static boolean applies(CreatureEntity c) {
        return c.isAlive() && livesFree(c) && !dev.primordia.neoforge.nest.Raids.raiding(c) && !c.isAquatic()
                && !c.isDowned() && c.getTarget() == null && !c.impress().active() && !c.isPassenger() && !c.isLeashed()
                && !c.isNoAi() && (c.isAmphibious() || !c.isInWaterOrBubble());
    }

    /** The herd's rhythm: its niche's, or a default by dimension for wildlife without one. */
    public static Niche.Rhythm rhythm(CreatureEntity c) {
        WildMark m = c.wildMark();
        if (m != null && !WildSpawner.OLD_WORLD_NICHE.equals(m.niche)) return m.rhythm;
        return c.level().dimensionType().hasFixedTime() ? Niche.Rhythm.RESTLESS : Niche.Rhythm.DIURNAL;
    }

    /** What ties a herd together: its spawn herd, or its nest. Null for a loner. */
    public static Object herdKey(CreatureEntity c) {
        WildMark m = c.wildMark();
        if (m != null && m.herd != 0) return m.herd;
        return c.homeNest();
    }

    static long herdId(CreatureEntity c) {
        Object k = herdKey(c);
        return k instanceof Long l ? l : k instanceof BlockPos p ? p.asLong() : c.getUUID().getMostSignificantBits();
    }

    /** Game tests set a herd's clock here instead of changing the world's time under every other test. */
    public static final dev.primordia.neoforge.util.ServerScoped<Map<Long, Long>> TEST_DAY_TIME = dev.primordia.neoforge.util.ServerScoped.of(() -> new java.util.concurrent.ConcurrentHashMap<>()); // memory-only: game tests only

    public static Phase phaseOf(CreatureEntity c) {
        var level = c.level();
        long id = herdId(c);
        // A dust storm on a planet puts wild herds down where they stand until it passes.
        if (dev.primordia.neoforge.worldgen.PlanetWeathers.kindAt(level, c.blockPosition()) == dev.primordia.core.galaxy.PlanetCharacter.WeatherKind.DUST) return Phase.SLEEP;
        return HerdRhythm.phase(rhythm(c), TEST_DAY_TIME.get().getOrDefault(id, dev.primordia.neoforge.worldgen.PlanetDays.hours(level)), level.getGameTime(), id);
    }

    @Override
    public boolean canUse() {
        return applies(c);
    }

    @Override
    public boolean canContinueToUse() {
        return applies(c);
    }

    @Override
    public void start() {
        phase = null;
        wait = 0;
        refresh = 0;
    }

    @Override
    public void stop() {
        if (c.activity() == Activity.REST) c.setActivity(Activity.NONE);
        c.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return false;
    }

    @Override
    public void tick() {
        ServerLevel level = (ServerLevel) c.level();
        Phase now = phaseOf(c);
        boolean awake = c.awakeUntil() > level.getGameTime() || level.isThundering()
                || dev.primordia.neoforge.worldgen.PlanetWeathers.kindAt(level, c.blockPosition()) == dev.primordia.core.galaxy.PlanetCharacter.WeatherKind.THUNDER
                || (c.getLastHurtByMob() != null && c.tickCount - c.getLastHurtByMobTimestamp() < 200);
        if (now == Phase.SLEEP && awake) now = Phase.GATHER; // woken: stand close together, alert
        if (now != phase) {
            phase = now;
            spot = null;
            searched = false;
            wait = 0;
            if (c.activity() == Activity.REST && now != Phase.SLEEP) c.setActivity(Activity.NONE);
        }
        if (--refresh <= 0) { // the herd's leader and sentry, looked up now and then rather than every tick
            refresh = 20;
            lead = findLeader();
            sentry = findSentry();
            town = settled(c.position());
        }
        if (--check <= 0) {
            check = 5;
            watch(level);
        }
        if (town != null) {
            leaveTown();
            return;
        }
        switch (phase) {
            case FORAGE -> forage(level);
            case DRINK -> drink(level);
            case GATHER -> gather();
            case SLEEP -> sleep(level);
        }
    }

    /** The middle of the city or camp a place is in, or null. What lives under one or in its water isn't in its streets. */
    private Vec3 settled(Vec3 at) {
        WildMark m = c.wildMark();
        return m != null && !dev.primordia.neoforge.wild.Settled.inTheStreets(m.context) ? null
                : dev.primordia.neoforge.wild.Settled.middle((ServerLevel) c.level(), at.x, at.z, 0);
    }

    /** Wildlife passes through a city and doesn't stay: at any hour it walks on, away from the middle. */
    private void leaveTown() {
        if (c.activity() == Activity.REST) c.setActivity(Activity.NONE);
        if (!c.getNavigation().isDone() || --wait > 0) return;
        wait = 10;
        Vec3 to = DefaultRandomPos.getPosAway(c, 16, 7, town);
        if (to != null) c.getNavigation().moveTo(to.x, to.y, to.z, 0.9);
    }

    private boolean eatsPlants() {
        return c.diet().eatsPlants();
    }

    private void forage(ServerLevel level) {
        // Rain sends a foraging herd under the nearest trees.
        if (dev.primordia.neoforge.worldgen.PlanetWeathers.shelterFromRain(level, c.blockPosition())) {
            if (!searched) {
                searched = true;
                spot = cover(level, 12);
            }
            if (spot != null) {
                moveTo(spot, 0.9);
                return;
            }
        }
        CreatureEntity lead = leader();
        if (ecology(level) == dev.primordia.core.galaxy.PlanetCharacter.Ecology.SWARM && lead != null && lead != c) { // a swarm turns as one
            if (c.distanceToSqr(lead) > 5 * 5 && --wait <= 0) {
                c.getNavigation().moveTo(lead, 1.1);
                wait = 6 + c.getRandom().nextInt(6);
            }
            return;
        }
        if (dev.primordia.neoforge.wild.DeepLives.forage(c, lead)) return;
        if (--wait > 0 || !c.getNavigation().isDone()) return;
        if (lead != null && lead != c && c.distanceToSqr(lead) > 12 * 12) {
            c.getNavigation().moveTo(lead, 0.9);
            wait = 40;
            return;
        }
        if (eatsPlants() && c.onGround() && c.getRandom().nextFloat() < 0.35f) {
            c.playEat(); // stop and graze
            dev.primordia.neoforge.wild.VanillaHunters.graze(c);
            wait = 60 + c.getRandom().nextInt(60);
            return;
        }
        int range = c.diet().eatsMeat() ? 16 : 8;
        Vec3 to = DefaultRandomPos.getPos(c, range, 4);
        // Cave dwellers keep to the dark: they never wander out under the sky.
        if (to != null && c.dwelling() == dev.primordia.core.dwell.Dwelling.UNDERGROUND
                && level.getBrightness(net.minecraft.world.level.LightLayer.SKY, BlockPos.containing(to)) > 0) {
            wait = 20;
            return;
        }
        if (to != null && settled(to) != null) return; // no grazing in the streets
        if (to != null) c.getNavigation().moveTo(to.x, to.y, to.z, c.diet().eatsMeat() ? 0.85 : 0.6);
        wait = 60 + c.getRandom().nextInt(140);
    }

    private void drink(ServerLevel level) {
        if (!searched) {
            searched = true;
            Object key = herdKey(c);
            BlockPos known = key == null ? null : WATER.get().get(key);
            spot = known != null && known.distSqr(c.blockPosition()) < (double) HerdRhythm.DRINK_RANGE * HerdRhythm.DRINK_RANGE
 ? known : water(level);
            if (key != null && spot != null) {
                if (WATER.get().size() > 512) WATER.get().clear();
                WATER.get().put(key, spot);
            }
        }
        if (spot == null) { // no water near: an easy afternoon instead
            forage(level);
            return;
        }
        if (c.distanceToSqr(Vec3.atBottomCenterOf(spot)) > 2 * 2) {
            moveTo(spot, 0.8);
            return;
        }
        c.getNavigation().stop();
        if (--wait <= 0) {
            c.playEat(); // head down to the water
            wait = 80 + c.getRandom().nextInt(80);
        }
    }

    private void gather() {
        BlockPos home = c.homeNest();
        if (home != null) {
            if (c.distanceToSqr(Vec3.atCenterOf(home)) > 6 * 6) moveTo(home, 0.9);
            return;
        }
        CreatureEntity lead = leader();
        if (lead != null && lead != c && c.distanceToSqr(lead) > 4 * 4) {
            if (c.getNavigation().isDone()) c.getNavigation().moveTo(lead, 0.8);
        } else if (c.getNavigation().isDone() && c.activity() != Activity.NONE) {
            c.setActivity(Activity.NONE);
        } else if (c.getNavigation().isDone() && c.getRandom().nextInt(200) == 0) {
            groom();
        }
    }

    /** Gathered at dusk, a member now and then turns to the one beside it and grooms it. */
    private void groom() {
        for (CreatureEntity m : herd(3)) {
            if (m == c) continue;
            c.getLookControl().setLookAt(m, 30, 30);
            c.playEat(); // head down to its neighbour
            dev.primordia.neoforge.voice.Voices.say(m, dev.primordia.core.voice.Voice.Utterance.HAPPY);
            return;
        }
    }

    private static dev.primordia.core.galaxy.PlanetCharacter.Ecology ecology(ServerLevel level) {
        return level instanceof dev.primordia.neoforge.worldgen.PlanetLevel planet ? dev.primordia.core.wild.PlanetNatives.ecology(planet.recipe())
                : dev.primordia.core.galaxy.PlanetCharacter.Ecology.PLAIN;
    }

    /** Down into the ground for the day, where everything lives by night. Not one that somebody is dealing with. */
    private boolean burrow(ServerLevel level) {
        if (ecology(level) != dev.primordia.core.galaxy.PlanetCharacter.Ecology.NIGHT || rhythm(c) != Niche.Rhythm.NOCTURNAL
                || c.wildMark() == null || !c.onGround() || WildSpawner.keepReason(c, level) != null) return false;
        var ground = c.getBlockStateOn();
        level.sendParticles(new net.minecraft.core.particles.BlockParticleOption(net.minecraft.core.particles.ParticleTypes.BLOCK, ground),
                c.getX(), c.getY() + 0.1, c.getZ(), 24, c.getBbWidth() / 2, 0.15, c.getBbWidth() / 2, 0.05);
        level.playSound(null, c.blockPosition(), ground.getSoundType().getBreakSound(), net.minecraft.sounds.SoundSource.NEUTRAL, 0.8f, 0.7f);
        c.discard();
        return true;
    }

    private void sleep(ServerLevel level) {
        if (burrow(level)) return;
        // Night animals sleep out of the sky's light: under leaves or in a cave mouth.
        if (!searched) {
            searched = true;
            if (rhythm(c) == Niche.Rhythm.NOCTURNAL && level.canSeeSky(c.blockPosition())) spot = cover(level, 16);
        }
        if (spot != null && c.distanceToSqr(Vec3.atCenterOf(spot)) > 2 * 2) {
            if (c.activity() == Activity.REST) c.setActivity(Activity.NONE);
            moveTo(spot, 0.8);
            return;
        }
        CreatureEntity lead = leader();
        if (lead != null && lead != c && c.distanceToSqr(lead) > 6 * 6 && spot == null) {
            if (c.getNavigation().isDone()) c.getNavigation().moveTo(lead, 0.7);
            return;
        }
        c.getNavigation().stop();
        if (isSentry()) {
            if (c.activity() == Activity.REST) c.setActivity(Activity.NONE);
        } else if (c.activity() != Activity.REST) {
            c.setActivity(Activity.REST);
        }
    }

    /** Sleepers and the sentry notice players; the sentry's call wakes the herd for a while. */
    private void watch(ServerLevel level) {
        if (phase != Phase.SLEEP) return;
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator() || p.isCreative()) continue;
            double d = p.distanceTo(c);
            if (d <= HerdRhythm.SENTRY_NOTICE && disturb(d, p.isCrouching())) return;
        }
    }

    /** Someone is {@code distance} away: if this sleeper or sentry notices, it calls and the herd wakes. */
    public boolean disturb(double distance, boolean crouching) {
        if (!HerdRhythm.notices(isSentry(), crouching, distance)) return false;
        alarm((ServerLevel) c.level());
        return true;
    }

    /** What the goal is doing, for tests and commands. */
    public String describe() {
        return phase + (spot != null ? " to " + spot.toShortString() : "") + (c.getNavigation().isDone() ? ", standing" : ", walking")
                + (town != null ? ", leaving the town at " + BlockPos.containing(town).toShortString() : "") + (sentry ? ", sentry" : "");
    }

    /** The rhythm goal of a creature, for tests and commands. */
    public static java.util.Optional<HerdRhythmGoal> of(CreatureEntity c) {
        return c.goals().getAvailableGoals().stream().map(w -> w.getGoal()).filter(g -> g instanceof HerdRhythmGoal)
                .map(g -> (HerdRhythmGoal) g).findFirst();
    }

    /** Wakes the herd: the call, then everyone within 16 blocks stays up until two calm minutes pass. */
    private void alarm(ServerLevel level) {
        dev.primordia.neoforge.voice.Voices.say(c, dev.primordia.core.voice.Voice.Utterance.CALL);
        long until = level.getGameTime() + HerdRhythm.CALM_TICKS;
        for (CreatureEntity m : herd(16)) m.setAwakeUntil(until);
        c.setAwakeUntil(until);
    }

    /** True for the herd member that keeps watch while the others sleep. */
    public boolean keepsWatch() {
        return sentry;
    }

    boolean isSentry() {
        return sentry;
    }

    CreatureEntity leader() {
        return lead != null && lead.isAlive() ? lead : null;
    }

    /** The herd member that stays up: the one with the lowest id among the herd close by. */
    boolean findSentry() {
        if (herdKey(c) == null) return false;
        UUID mine = c.getUUID();
        for (CreatureEntity m : herd(16)) if (m != c && m.getUUID().compareTo(mine) < 0) return false;
        return true;
    }

    /** The herd's leader close by: its alpha, or else the sentry-order first member. */
    CreatureEntity findLeader() {
        List<CreatureEntity> herd = herd(24);
        CreatureEntity best = null;
        for (CreatureEntity m : herd) {
            if (m.isAlpha()) return m;
            if (best == null || m.getUUID().compareTo(best.getUUID()) < 0) best = m;
        }
        return best;
    }

    List<CreatureEntity> herd(double r) {
        Object key = herdKey(c);
        if (key == null) return List.of(c);
        return c.level().getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(r),
                m -> m.isAlive() && !m.isTame() && key.equals(herdKey(m)));
    }

    private void moveTo(BlockPos p, double speed) {
        if (c.getNavigation().isDone() || --wait <= 0) {
            c.getNavigation().moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, speed);
            wait = 40;
        }
    }

    /** The nearest bank within the drink range: standable ground beside surface water. */
    public BlockPos water(ServerLevel level) {
        BlockPos at = c.blockPosition();
        BlockPos best = null;
        double bestD = Double.MAX_VALUE;
        int r = HerdRhythm.DRINK_RANGE;
        for (int dx = -r; dx <= r; dx++) // every column: a creek can be one block wide (once per herd per day)
            for (int dz = -r; dz <= r; dz++) {
                double d = dx * dx + dz * dz;
                if (d > r * r || d >= bestD) continue;
                int x = at.getX() + dx, z = at.getZ() + dz;
                if (!level.isLoaded(new BlockPos(x, at.getY(), z))) continue;
                BlockPos bank = null;
                for (int y = at.getY() + 1; y >= at.getY() - 3 && bank == null; y--) { // surface water near our own height
                    BlockPos p = new BlockPos(x, y, z);
                    if (level.getFluidState(p).is(FluidTags.WATER) && level.getBlockState(p.above()).isAir()) bank = bank(level, p);
                }
                if (bank == null || settled(Vec3.atBottomCenterOf(bank)) != null) continue;
                best = bank;
                bestD = d;
            }
        return best;
    }

    /** Standable ground beside a water block, where a creature can drink from, or null. */
    static BlockPos bank(ServerLevel level, BlockPos water) {
        for (net.minecraft.core.Direction d : net.minecraft.core.Direction.Plane.HORIZONTAL)
            for (int dy = 1; dy >= 0; dy--) {
                BlockPos stand = water.relative(d).above(dy);
                if (level.getBlockState(stand).getCollisionShape(level, stand).isEmpty() && level.getFluidState(stand).isEmpty()
                        && level.getBlockState(stand.below()).isFaceSturdy(level, stand.below(), net.minecraft.core.Direction.UP))
                    return stand;
            }
        return null;
    }

    /** A spot out of the sky within {@code r} blocks (under leaves or an overhang), or null. */
    BlockPos cover(ServerLevel level, int r) {
        BlockPos at = c.blockPosition();
        for (int i = 0; i < 24; i++) {
            int x = at.getX() + c.getRandom().nextInt(2 * r + 1) - r, z = at.getZ() + c.getRandom().nextInt(2 * r + 1) - r;
            if (!level.isLoaded(new BlockPos(x, at.getY(), z))) continue;
            int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
            BlockPos p = new BlockPos(x, y, z);
            if (Math.abs(y - at.getY()) <= 4 && !level.canSeeSky(p) && level.getFluidState(p).isEmpty() && settled(Vec3.atBottomCenterOf(p)) == null) return p;
        }
        return null;
    }
}
