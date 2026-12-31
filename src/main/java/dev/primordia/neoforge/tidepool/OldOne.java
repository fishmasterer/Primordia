package dev.primordia.neoforge.tidepool;

import dev.primordia.core.tidepool.MicroSwimmers.Kind;
import dev.primordia.core.tidepool.OldOneRules;
import dev.primordia.core.tidepool.OldOneRules.Move;
import dev.primordia.neoforge.PrimordiaConfig;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.progress.Progression;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The Old One, server side (brief O; the numbers are {@link OldOneRules}). One giant {@link MicroSwimmer} per pool,
 * sent to Spawnlings at step 3 and up. Until a step 4 Spawnling bites it, it is a shadow passing in the deep that only
 * hurts what swims into its mouth. Bitten, it fights everyone who bites it: a gulp, a tail sweep and a charge, each
 * with a boss's tell, and after each move one of three weak spots on its side glows for three seconds. Only a bite on
 * the open spot counts. Its health grows with each Spawnling who joins, and when it dies everyone who hurt it is paid
 * alike. It never touches a land player, and a land player can't touch it. Beaten, it stays away from that pool for
 * {@link OldOneRules#RETURN_DAYS} days, which is the only thing saved ({@link Data}).
 */
public final class OldOne implements WaterPowers.SuckerHost {
    private final MicroSwimmer m;
    /** The pool it was sent to (dimension and position), or null for one placed by hand. */
    private final String pool;

    private boolean fighting;
    private Move move = Move.GULP;
    private Phase phase = Phase.TELL;
    private int phaseTicks, moves, alone, lived;
    private Vec3 chargeLine = Vec3.ZERO;
    /** Spawnlings in the fight (they set its health), and those whose bite counted (they are paid). */
    private final Set<UUID> fighters = new HashSet<>(), hurtBy = new HashSet<>();
    /** Who this move already hit, and when each Spawnling was last bitten passing its mouth. */
    private final Set<UUID> hitThisMove = new HashSet<>();
    private final Map<UUID, Integer> mouthed = new HashMap<>(), hinted = new HashMap<>();

    enum Phase { TELL, ACT, OPEN }

    /** Ticks a shadow passes before it swims off, and with no fighter close how long a fight waits before it ends. */
    static final int SHADOW_TICKS = 2400, GIVE_UP_TICKS = 200;
    /** How far a fighter may be and still count as in the fight, and how often (1 in this many sweeps) it is sent. */
    static final double FIGHT_RANGE = 32;
    static final int SEND_ONE_IN = 300;

    OldOne(MicroSwimmer m, String pool) {
        this.m = m;
        this.pool = pool;
    }

    public boolean fighting() {
        return fighting;
    }

    /** The weak spot open now, or -1. */
    public int openSpot() {
        return fighting && phase == Phase.OPEN ? OldOneRules.spot(moves) : -1;
    }

    /** For tests: a Spawnling joins the fight as if it had bitten. */
    public void joinForTest(ServerPlayer p) {
        fighting = true;
        join(p);
    }

    /** For tests: who the current move has struck. */
    public Set<UUID> struckForTest() {
        return Set.copyOf(hitThisMove);
    }

    /** For tests: runs one move's strike now. */
    public void actForTest(Move mv) {
        move = mv;
        phase = Phase.ACT;
        phaseTicks = 1;
        act(fighters());
    }

    /** For tests: opens weak spot {@code i} at once, as if a move had just ended. */
    public void openForTest(int i) {
        fighting = true;
        moves = i;
        phase = Phase.OPEN;
        phaseTicks = 0;
    }

    /** Spawnlings whose bites counted. */
    public Set<UUID> hurtBy() {
        return Set.copyOf(hurtBy);
    }

    // ---- where things are on its body -------------------------------------------------------------------------

    private Vec3 forward() {
        double yaw = Math.toRadians(m.getYRot());
        return new Vec3(-Math.sin(yaw), 0, Math.cos(yaw));
    }

    private Vec3 centre() {
        return m.position().add(0, m.getBbHeight() / 2, 0);
    }

    private Vec3 mouth() {
        return centre().add(forward().scale(Kind.OLD_ONE.height / 2));
    }

    /** Where weak spot {@code i} sits: along its flank, tail (0) to mouth (1). */
    public Vec3 spotAt(int i) {
        return centre().add(forward().scale((OldOneRules.SPOT_AT[i] - 0.5) * Kind.OLD_ONE.height));
    }

    private static Vec3 middle(ServerPlayer p) {
        return p.position().add(0, p.getBbHeight() / 2, 0);
    }

    // ---- being bitten -----------------------------------------------------------------------------------------

    /** A hit on it: only a step 4 Spawnling's bite on the open spot counts; a step 4 bite anywhere starts the fight. */
    boolean hurt(DamageSource source, float amount) {
        if (!(source.getEntity() instanceof ServerPlayer p) || !TidePool.isSpawnling(p)) return false;
        // Riding its flank on a sucker is eating, not fighting.
        if (WaterPowers.riding(p) && p.getVehicle() == m) return false;
        int step = TidePool.data(p).step();
        if (!OldOneRules.canPickFight(step)) {
            hint(p, "tidepool.old_one.too_small");
            return false;
        }
        if (!fighting) begin(p);
        join(p);
        int open = openSpot();
        double toSpot = open < 0 ? Double.MAX_VALUE : middle(p).distanceTo(spotAt(open));
        if (!OldOneRules.takes(true, step, open >= 0, toSpot)) {
            hint(p, "tidepool.old_one.bite_the_spot");
            return false;
        }
        boolean hurt = m.hurtAsSwimmer(source, amount);
        if (hurt) hurtBy.add(p.getUUID());
        return hurt;
    }

    private void hint(ServerPlayer p, String key) {
        int last = hinted.getOrDefault(p.getUUID(), -1000);
        if (m.tickCount - last < 100) return;
        hinted.put(p.getUUID(), m.tickCount);
        Notify.bar(p, Notify.Tone.HINT, key);
    }

    private void begin(ServerPlayer p) {
        fighting = true;
        move = Move.GULP;
        phase = Phase.TELL;
        phaseTicks = 0;
        moves = 0;
        alone = 0;
        m.getNavigation().stop();
        for (ServerPlayer o : nearSpawnlings(FIGHT_RANGE)) Notify.bar(o, Notify.Tone.DANGER, "tidepool.old_one.woken");
        m.level().playSound(null, m.blockPosition(), SoundEvents.ELDER_GUARDIAN_CURSE, SoundSource.HOSTILE, 0.6f, 0.6f);
    }

    /** A new fighter: more health, the same share of it left. */
    private void join(ServerPlayer p) {
        if (!fighters.add(p.getUUID())) return;
        var hp = m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
        if (hp == null) return;
        float share = m.getHealth() / m.getMaxHealth();
        hp.setBaseValue(OldOneRules.health(fighters.size()));
        m.setHealth(share * m.getMaxHealth());
    }

    // ---- its turn ---------------------------------------------------------------------------------------------

    void tick() {
        if (!fighting) {
            shadow();
            return;
        }
        List<ServerPlayer> foes = fighters();
        if (foes.isEmpty()) {
            if (++alone > GIVE_UP_TICKS) giveUp();
            return;
        }
        alone = 0;
        mouthBite(foes);
        ServerPlayer nearest = foes.stream().min(java.util.Comparator.comparingDouble(m::distanceToSqr)).orElseThrow();
        phaseTicks++;
        switch (phase) {
            case TELL -> {
                m.getNavigation().stop();
                m.setDeltaMovement(m.getDeltaMovement().scale(0.5));
                m.getLookControl().setLookAt(nearest);
                face(nearest.position().subtract(m.position()));
                if (phaseTicks == 1) tellStarts();
                if (phaseTicks % 4 == 0) {
                    Vec3 at = move == Move.SWEEP ? centre().subtract(forward().scale(Kind.OLD_ONE.height / 2)) : mouth();
                    ((ServerLevel) m.level()).sendParticles(ParticleTypes.BUBBLE_COLUMN_UP, at.x, at.y, at.z, 6, 0.3, 0.3, 0.3, 0.02);
                }
                if (phaseTicks >= move.tell()) {
                    chargeLine = nearest.position().subtract(m.position()).normalize();
                    next(Phase.ACT);
                }
            }
            case ACT -> {
                act(foes);
                if (phaseTicks >= move.acts) next(Phase.OPEN);
            }
            case OPEN -> {
                m.setDeltaMovement(m.getDeltaMovement().scale(0.6));
                if (phaseTicks % 5 == 1) {
                    Vec3 s = spotAt(OldOneRules.spot(moves));
                    ((ServerLevel) m.level()).sendParticles(ParticleTypes.GLOW, s.x, s.y, s.z, 4, 0.15, 0.15, 0.15, 0);
                }
                if (phaseTicks >= OldOneRules.OPEN_TICKS) {
                    moves++;
                    move = move.next();
                    next(Phase.TELL);
                }
            }
        }
    }

    private void next(Phase p) {
        phase = p;
        phaseTicks = 0;
        hitThisMove.clear();
    }

    private void face(Vec3 to) {
        if (to.horizontalDistanceSqr() < 1e-4) return;
        float yaw = (float) Math.toDegrees(Math.atan2(-to.x, to.z));
        m.setYRot(yaw);
        m.yBodyRot = yaw;
        m.yHeadRot = yaw;
    }

    private void tellStarts() {
        var sound = switch (move) {
            case GULP -> SoundEvents.ELDER_GUARDIAN_AMBIENT;
            case SWEEP -> SoundEvents.ELDER_GUARDIAN_FLOP;
            case CHARGE -> SoundEvents.RAVAGER_ROAR;
        };
        m.level().playSound(null, m.blockPosition(), sound, SoundSource.HOSTILE, 1.0f, 0.7f);
    }

    /** A move touches only its fighters: a Spawnling who never chose the fight is hurt only by swimming into its mouth. */
    private void act(List<ServerPlayer> foes) {
        Vec3 fwd = forward();
        switch (move) {
            case GULP -> {
                Vec3 mouth = mouth();
                for (ServerPlayer p : foes) {
                    Vec3 rel = middle(p).subtract(mouth);
                    double ahead = rel.dot(fwd);
                    double aside = rel.subtract(fwd.scale(ahead)).length();
                    if (OldOneRules.inGulp(ahead, aside)) {
                        p.setDeltaMovement(p.getDeltaMovement().add(rel.normalize().scale(-OldOneRules.GULP_PULL)));
                        p.hurtMarked = true;
                    }
                    if (rel.length() < 1.0) strike(p);
                }
            }
            case SWEEP -> {
                if (phaseTicks != 1) return;
                Vec3 c = centre();
                for (ServerPlayer p : foes) {
                    Vec3 rel = middle(p).subtract(c);
                    if (OldOneRules.sweepHits(Math.sqrt(rel.x * rel.x + rel.z * rel.z), rel.y)) strike(p);
                }
                ((ServerLevel) m.level()).sendParticles(ParticleTypes.SWEEP_ATTACK, c.x, c.y, c.z, 6, 1.5, 0.1, 1.5, 0);
            }
            case CHARGE -> {
                face(chargeLine);
                m.setDeltaMovement(chargeLine.scale(OldOneRules.CHARGE_SPEED));
                m.hurtMarked = true;
                Vec3 c = centre();
                for (ServerPlayer p : foes) {
                    Vec3 rel = middle(p).subtract(c);
                    double along = rel.dot(chargeLine);
                    if (Math.abs(along) <= Kind.OLD_ONE.height / 2 && OldOneRules.chargeHits(rel.subtract(chargeLine.scale(along)).length())) strike(p);
                }
            }
        }
    }

    /** A move lands on a Spawnling, once per move. */
    private void strike(ServerPlayer p) {
        if (!hitThisMove.add(p.getUUID())) return;
        p.hurt(m.damageSources().mobAttack(m), move.damage);
    }

    /** No fighter near for a while: it heals and swims off. */
    private void giveUp() {
        fighting = false;
        fighters.clear();
        hurtBy.clear();
        var hp = m.getAttribute(net.minecraft.world.entity.ai.attributes.Attributes.MAX_HEALTH);
        if (hp != null) hp.setBaseValue(OldOneRules.BASE_HEALTH);
        m.setHealth(m.getMaxHealth());
        lived = SHADOW_TICKS - 200;
    }

    /** Passing as a shadow: harmless, but what swims into its open mouth is bitten. Gone after a while. */
    private void shadow() {
        if (++lived > SHADOW_TICKS || nearSpawnlings(64).stream().noneMatch(p -> OldOneRules.shows(TidePool.data(p).step()))) {
            m.discard();
            return;
        }
        mouthBite(List.of());
    }

    /** Bites a Spawnling outside the fight that swims into its mouth, at most once a second each. */
    private void mouthBite(List<ServerPlayer> foes) {
        Vec3 mouth = mouth();
        for (ServerPlayer p : nearSpawnlings(3)) {
            if (foes.contains(p) || middle(p).distanceTo(mouth) > 0.9 || !OldOneRules.hurts(false, true)) continue;
            int last = mouthed.getOrDefault(p.getUUID(), -1000);
            if (m.tickCount - last < 20) continue;
            mouthed.put(p.getUUID(), m.tickCount);
            p.hurt(m.damageSources().mobAttack(m), Move.GULP.damage);
        }
    }

    private List<ServerPlayer> nearSpawnlings(double range) {
        return m.level().getEntitiesOfClass(ServerPlayer.class, m.getBoundingBox().inflate(range), TidePool::isSpawnling);
    }

    private List<ServerPlayer> fighters() {
        return nearSpawnlings(FIGHT_RANGE).stream().filter(p -> fighters.contains(p.getUUID()) && p.isAlive()).toList();
    }

    // ---- beaten -----------------------------------------------------------------------------------------------

    /** It died: everyone whose bite counted is paid alike, and the pool is clear of it for a few days. */
    void beaten() {
        if (!(m.level() instanceof ServerLevel level)) return;
        int n = hurtBy.size();
        Data data = Data.get(level.getServer());
        long today = dev.primordia.neoforge.clock.WorldClock.day(level.getServer());
        if (pool != null) data.beaten(pool, today);
        for (UUID id : hurtBy) {
            if (!(level.getServer().getPlayerList().getPlayer(id) instanceof ServerPlayer p) || !TidePool.isSpawnling(p)) continue;
            reward(p, n);
            // Everyone paid rests their own pool too, so friends with different pools can't have one sent to each in turn.
            TidePool.data(p).pool().ifPresent(own -> data.beaten(poolKey(own), today));
        }
        level.sendParticles(ParticleTypes.GLOW, m.getX(), m.getY() + 1, m.getZ(), 40, 1, 1, 1, 0.05);
    }

    private void reward(ServerPlayer p, int fightersPaid) {
        Progression.giveDna(p, OldOneRules.DNA, TidePool.DNA_HUNT);
        dev.primordia.neoforge.data.Journals.note(p, dev.primordia.core.journal.Chronicle.Kind.BEAST, "The Old One",
                fightersPaid > 1 ? "Beaten in the Tide Pool, with " + (fightersPaid - 1) + " other" + (fightersPaid > 2 ? "s" : "") : "Beaten in the Tide Pool");
        if (fightersPaid == 1) dev.primordia.neoforge.progress.StageDeeds.feat(p, dev.primordia.core.progress.StageBadges.Feat.OLD_ONE_ALONE);
        Notify.news(p, Notify.Tone.NEWS, "tidepool.old_one.beaten", OldOneRules.DNA);
        var d = Evolution.get(p);
        if (OldOneRules.crest(p.getRandom().nextDouble()) && !d.unlockedParts().contains(OldOneRules.CREST)) {
            Evolution.set(p, d.unlock(OldOneRules.CREST));
            dev.primordia.neoforge.data.Journals.foundPart(p, OldOneRules.CREST, dev.primordia.core.journal.PartFind.SWIMMER);
            Notify.news(p, Notify.Tone.NEWS, "tidepool.old_one.crest");
        }
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.REWARD_CHIME.get(), SoundSource.PLAYERS, 0.7f, 1.2f);
    }

    // ---- its flank, for a sucker ------------------------------------------------------------------------------

    @Override
    public boolean weakSpotAt(Vec3 where) {
        for (int i = 0; i < OldOneRules.SPOTS; i++) if (where.distanceTo(spotAt(i)) <= OldOneRules.SPOT_REACH / 2) return true;
        return false;
    }

    @Override
    public boolean takesSucker(ServerPlayer p) {
        return m.getPassengers().isEmpty();
    }

    @Override
    public void suckedBy(ServerPlayer p, int growth) {
        // Its flank feeds a rider without hurting it: the fight is won at the weak spots.
    }

    // ---- sending it -------------------------------------------------------------------------------------------

    /** The key a pool is saved under. */
    public static String poolKey(GlobalPos pos) {
        return pos.dimension().location() + "|" + pos.pos().asLong();
    }

    /** Maybe sends the Old One past a step 3+ Spawnling: one per pool, never while it is away after a defeat. */
    static void maybeSend(ServerPlayer p, int step) {
        if (!OldOneRules.shows(step) || !PrimordiaConfig.get(PrimordiaConfig.TIDE_POOL_BOSS)) return;
        if (p.getRandom().nextInt(SEND_ONE_IN) != 0) return;
        Optional<GlobalPos> pool = TidePool.data(p).pool();
        if (pool.isEmpty()) return;
        String key = poolKey(pool.get());
        ServerLevel level = p.serverLevel();
        if (!Data.get(level.getServer()).back(key, dev.primordia.neoforge.clock.WorldClock.day(level.getServer()))) return;
        if (!level.getEntitiesOfClass(MicroSwimmer.class, p.getBoundingBox().inflate(96), s -> s.kind() == Kind.OLD_ONE).isEmpty()) return;
        var rng = p.getRandom();
        for (int i = 0; i < 12; i++) {
            double a = rng.nextDouble() * Math.PI * 2;
            int d = dev.primordia.core.tidepool.MicroSwimmers.SPAWN_MAX + 4 + rng.nextInt(8);
            BlockPos b = BlockPos.containing(p.getX() + Math.cos(a) * d, p.getY() - 2 - rng.nextInt(3), p.getZ() + Math.sin(a) * d);
            if (!roomy(level, b)) continue;
            spawn(level, Vec3.atCenterOf(b), key);
            return;
        }
    }

    /** Whether there is water enough for its body around this spot. */
    private static boolean roomy(ServerLevel level, BlockPos b) {
        for (BlockPos q : BlockPos.betweenClosed(b.offset(-1, 0, -1), b.offset(1, 2, 1)))
            if (!level.getFluidState(q).is(net.minecraft.tags.FluidTags.WATER)) return false;
        return true;
    }

    /** Puts an Old One in the water, sent to the pool saved under {@code poolKey} (null: none). */
    public static MicroSwimmer spawn(ServerLevel level, Vec3 at, String poolKey) {
        MicroSwimmer o = MicroSwimmer.create(level, at, Kind.OLD_ONE);
        o.boss = new OldOne(o, poolKey);
        level.addFreshEntity(o);
        return o;
    }

    // ---- what is saved: the day each pool last beat it ---------------------------------------------------------

    public static final class Data extends SavedData {
        public static final String NAME = "primordia_tide_pool";
        public static final Factory<Data> FACTORY = new Factory<>(Data::new, Data::load, null);
        final Map<String, Long> beaten = new HashMap<>();

        public static Data get(MinecraftServer server) {
            return server.overworld().getDataStorage().computeIfAbsent(FACTORY, NAME);
        }

        /** Whether it is back at this pool today. */
        public boolean back(String pool, long today) {
            return OldOneRules.back(beaten.getOrDefault(pool, -1L), today);
        }

        public void beaten(String pool, long day) {
            beaten.put(pool, day);
            setDirty();
        }

        @Override
        public CompoundTag save(CompoundTag tag, HolderLookup.Provider reg) {
            CompoundTag pools = new CompoundTag();
            beaten.forEach(pools::putLong);
            tag.put("old_one_beaten", pools);
            return dev.primordia.neoforge.save.Versioned.stamp(tag, dev.primordia.neoforge.save.SaveFormats.TIDE_POOL_WORLD);
        }

        static Data load(CompoundTag saved, HolderLookup.Provider reg) {
            CompoundTag tag = dev.primordia.neoforge.save.Versioned.upgrade(saved, dev.primordia.neoforge.save.SaveFormats.TIDE_POOL_WORLD);
            Data d = new Data();
            CompoundTag pools = tag.getCompound("old_one_beaten");
            for (String k : pools.getAllKeys()) d.beaten.put(k, pools.getLong(k));
            return d;
        }
    }
}
