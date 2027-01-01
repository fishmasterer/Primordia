package dev.primordia.neoforge.mobpower;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.primordia.core.companion.MobPower;
import dev.primordia.core.companion.StealthRules;
import dev.primordia.core.companion.WeaponRules;
import dev.primordia.core.genome.PartPlacement;
import dev.primordia.core.part.MovePower;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.apexmove.ApexPowers;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.Stealth;
import dev.primordia.neoforge.network.MobPowerLookPayload;
import dev.primordia.neoforge.network.MobPowersPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.save.SaveFormats;
import dev.primordia.neoforge.save.Versioned;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.weapon.WeaponBlows;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.memory.MemoryModuleType;
import net.minecraft.world.entity.ai.memory.MemoryStatus;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.ICancellableEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.VanillaGameEvent;
import net.neoforged.neoforge.event.entity.ProjectileImpactEvent;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AttackEntityEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ExplosionEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * The powers of Minecraft's mobs in a player's hands ({@link MobPower}): who has which, when one may be used, and the rules they all share.
 * Whoever wears the part has its power. What each does is in the class of its own name. Only players use them, never a pack or the wild.
 */
public final class MobPowers {
    private MobPowers() {}

    /** A power under way. */
    abstract static class Run {
        final ServerPlayer p;
        final MobPower power;
        final ServerLevel level;
        /** Of the part that gives it, as it began. */
        final int tier;
        int age;

        Run(ServerPlayer p, MobPower power) {
            this.p = p;
            this.power = power;
            this.level = p.serverLevel();
            this.tier = Forms.genome(p).map(g -> MovePower.grade(g, PartDataLoader.INSTANCE, power).tier()).filter(t -> t > 0).orElse(1);
        }

        /** Once a tick; false when it is over. */
        abstract boolean tick();

        /** However it ended. */
        void end() {}

        /** The button again while it goes on. */
        boolean press() { return false; }

        /** The button is let go. */
        void release() {}

        /** Ticks they all rest when it ends. */
        int rests() { return rest(); }

        /** The wait after a proper use, shorter with a better part. */
        final int rest() { return MovePower.mobRest(power, tier); }

        /** Whether it takes up the whole body: no blow, no shot, no heavy move. */
        boolean takesAll() { return false; }

        /** Whether it ends when they mount something. */
        boolean afoot() { return false; }

        /** A number everybody may see: how many rods are left. */
        int count() { return 0; }

        /** How long their body shows it from now on, as a guess: it is told when it ends. */
        int lasts() { return 0; }
    }

    /**
     * What is kept of it with the player, also over a death or a visit's end, so that nobody gets out of a wait.
     *
     * @param ready the power that was ready in a save from before each had a key of its own
     * @param rests when one may be used again
     * @param bare  the parts that are spent for now, by power: when they are back
     * @param shed  when the fleece was shed
     */
    public record Kept(String ready, long rests, Map<String, Long> bare, long shed) {
        public static final Kept NONE = new Kept("", 0, Map.of(), 0);
        public static final Codec<Kept> CODEC = Versioned.codec(RecordCodecBuilder.create(i -> i.group(
                Codec.STRING.optionalFieldOf("ready", "").forGetter(Kept::ready),
                Codec.LONG.optionalFieldOf("rests", 0L).forGetter(Kept::rests),
                Codec.unboundedMap(Codec.STRING, Codec.LONG).optionalFieldOf("bare", Map.of()).forGetter(Kept::bare),
                Codec.LONG.optionalFieldOf("shed", 0L).forGetter(Kept::shed)
        ).apply(i, Kept::new)), SaveFormats.MOB_POWERS);

        public Kept { bare = Map.copyOf(bare); }

        public boolean none() { return equals(NONE); }

        Kept withReady(String m) { return new Kept(m, rests, bare, shed); }

        Kept withRests(long until) { return new Kept(ready, until, bare, shed); }

        Kept withShed(long at) { return new Kept(ready, rests, bare, at); }

        Kept withBare(MobPower m, long until) {
            Map<String, Long> b = new HashMap<>(bare);
            b.put(m.name(), until);
            return new Kept(ready, rests, b, shed);
        }
    }

    private static final ServerScoped<Map<UUID, Run>> RUNS = ServerScoped.perPlayer(HashMap::new); // memory-only: seconds long
    private static final ServerScoped<Map<UUID, Long>> GRACE = ServerScoped.perPlayer(HashMap::new); // memory-only: a second long
    private static final ServerScoped<Map<UUID, MobPowersPayload>> TOLD = ServerScoped.perPlayer(HashMap::new); // memory-only: what each game was told last
    private static final ServerScoped<Map<UUID, Integer>> SEEN = ServerScoped.perPlayer(HashMap::new); // memory-only: which parts were last shown as spent
    private static final ResourceLocation HOLDS = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "mob_power");

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> { if (e.getEntity() instanceof ServerPlayer p) tick(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) stop(p); });
        // At once, or a quick respawn would copy what is kept before the wait is in it.
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (net.neoforged.neoforge.event.entity.living.LivingDeathEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) stop(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) arrives(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) arrives(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerChangedDimensionEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) arrives(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.StartTracking e) -> {
            if (e.getEntity() instanceof ServerPlayer by && e.getTarget() instanceof ServerPlayer p) Net.send(by, look(p));
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, MobPowers::blowBegins);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, MobPowers::blowLands);
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (e.getNewDamage() <= 0) return;
            if (e.getEntity() instanceof ServerPlayer p && RUNS.get().get(p.getUUID()) instanceof PlayDead d) d.hurt();
            if (!(e.getSource().getEntity() instanceof ServerPlayer by) || by == e.getEntity()) return;
            acted(by);
            if (e.getEntity() instanceof Mob m && RUNS.get().get(by.getUUID()) instanceof Shed s) s.struck(m);
        });
        NeoForge.EVENT_BUS.addListener((LivingChangeTargetEvent e) -> {
            if (e.getNewAboutToBeSetTarget() instanceof ServerPlayer p && !ApexPowers.great(e.getEntity()) && unseen(p)) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, Fuse::falls);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, MobPowers::impact);
        NeoForge.EVENT_BUS.addListener((ExplosionEvent.Detonate e) -> Whirl.bursts(e));
        NeoForge.EVENT_BUS.addListener((VanillaGameEvent e) -> { if (hushed && e.getVanillaEvent().is(GameEvent.ENTITY_DAMAGE.key())) e.setCanceled(true); });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (AttackEntityEvent e) -> { if (e.getEntity() instanceof ServerPlayer p && !holdsStill(e, p)) acted(p); });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerInteractEvent.RightClickBlock e) -> {
            if (e.getEntity() instanceof ServerPlayer p && !holdsStill(e, p) && e.getHand() == InteractionHand.MAIN_HAND && Shed.grazes(p, e.getPos())) {
                e.setCancellationResult(InteractionResult.SUCCESS);
                e.setCanceled(true);
            }
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerInteractEvent.RightClickItem e) -> { if (e.getEntity() instanceof ServerPlayer p) holdsStill(e, p); });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerInteractEvent.LeftClickBlock e) -> { if (e.getEntity() instanceof ServerPlayer p) holdsStill(e, p); });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerInteractEvent.EntityInteract e) -> { if (e.getEntity() instanceof ServerPlayer p) holdsStill(e, p); });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, (PlayerInteractEvent.EntityInteractSpecific e) -> { if (e.getEntity() instanceof ServerPlayer p) holdsStill(e, p); });
        WorldClock.everyPlayer(10, MobPowers::send);
    }

    /** Whoever plays dead does nothing with their hands. */
    private static boolean holdsStill(ICancellableEvent e, ServerPlayer p) {
        boolean still = liesDown(p);
        if (still) e.setCanceled(true);
        return still;
    }

    static long now(ServerPlayer p) { return WorldClock.now(p.server); }

    // ---- who has which ----------------------------------------------------------------------------------------------

    public static List<MobPower> has(ServerPlayer p) {
        if (!Forms.isEvolved(p) || Stages.isSpawnling(p)) return List.of();
        return Forms.genome(p).map(g -> MobPower.of(g.parts().stream().map(PartPlacement::partId).toList())).orElse(List.of());
    }

    static Kept kept(ServerPlayer p) { return p.getData(Primordia.MOB_POWERS); }

    static void keep(ServerPlayer p, Kept k) { p.setData(Primordia.MOB_POWERS, k); }

    /** The first of them, or the one an old save had ready: it is the first to get a key ({@code PlayerMoves}). Null with none. */
    @Nullable
    public static MobPower ready(ServerPlayer p) { return MobPower.ready(has(p), kept(p).ready()); }

    /** Ticks until any of them may be used. */
    public static int restLeft(ServerPlayer p) { return (int) Math.clamp(kept(p).rests() - now(p), 0, MobPower.LONGEST_REST); }

    /** Ticks until the part that was spent for this power is back. */
    public static int bareLeft(ServerPlayer p, MobPower m) { return (int) Math.clamp(kept(p).bare().getOrDefault(m.name(), 0L) - now(p), 0, MobPower.FLEECE_GROWS); }

    /** The parts that are spent for now, a bit for each power. */
    static int bare(ServerPlayer p) {
        int all = 0;
        for (MobPower m : MobPower.values()) if (bareLeft(p, m) > 0) all |= 1 << m.ordinal();
        return all;
    }

    /** From now on this part is spent for so many ticks. */
    static void spend(ServerPlayer p, MobPower m, int ticks) { keep(p, kept(p).withBare(m, now(p) + ticks)); }

    // ---- told ---------------------------------------------------------------------------------------------------------

    public static Component name(MobPower m) { return Component.translatable("primordia.ui.mob_power." + m.id()); }

    private static void arrives(ServerPlayer p) {
        TOLD.get().remove(p.getUUID());
        SEEN.get().remove(p.getUUID());
        send(p);
    }

    /** Tells their game what they have, which is under way and for how long they still rest, and everybody what is to be seen; only when it changed. */
    public static void send(ServerPlayer p) {
        int mask = 0;
        for (MobPower h : has(p)) mask |= 1 << h.ordinal();
        Run r = RUNS.get().get(p.getUUID());
        int left = restLeft(p), fleece = (mask & 1 << MobPower.SHED.ordinal()) == 0 ? 0 : bareLeft(p, MobPower.SHED);
        MobPowersPayload had = TOLD.get().get(p.getUUID()), msg = new MobPowersPayload(mask, r == null ? -1 : r.power.ordinal(), now(p) + left, left, now(p) + fleece, fleece);
        boolean same = had != null && had.has() == msg.has() && had.at() == msg.at() && ends(p, had.until(), msg.until(), left) && ends(p, had.fleeceUntil(), msg.fleeceUntil(), fleece);
        if (!same) {
            TOLD.get().put(p.getUUID(), msg);
            Net.send(p, msg);
        }
        int bare = bare(p);
        if (SEEN.get().getOrDefault(p.getUUID(), 0) != bare) show(p);
    }

    /** Whether a wait ends when their game was told it would. */
    private static boolean ends(ServerPlayer p, long told, long is, int left) { return left == 0 ? told <= now(p) : told == is; }

    private static MobPowerLookPayload look(ServerPlayer p) {
        Run r = RUNS.get().get(p.getUUID());
        return r == null ? new MobPowerLookPayload(p.getId(), -1, 0, 0, 0, bare(p)) : new MobPowerLookPayload(p.getId(), r.power.ordinal(), r.age, r.lasts(), r.count(), bare(p));
    }

    /** Everyone who sees them sees what their body does now. */
    static void show(ServerPlayer p) {
        var msg = look(p);
        SEEN.get().put(p.getUUID(), msg.bare());
        Net.send(p, msg);
        Net.watching(p, msg);
    }

    // ---- asked for --------------------------------------------------------------------------------------------------

    static boolean refuse(ServerPlayer p, String why, Object... args) {
        Notify.bar(p, Notify.Tone.NOTE, "mob_power." + why, args);
        return false;
    }

    public static boolean busy(ServerPlayer p) { return RUNS.get().containsKey(p.getUUID()); }

    /** Whether a power takes up the whole body: it neither bites nor shoots meanwhile. */
    public static boolean takesAll(ServerPlayer p) { return RUNS.get().get(p.getUUID()) instanceof Run r && r.takesAll(); }

    public static boolean liesDown(ServerPlayer p) { return RUNS.get().get(p.getUUID()) instanceof PlayDead; }

    /** As {@link #press(ServerPlayer, MobPower)}, for whoever has only one: the tests do. */
    public static boolean press(ServerPlayer p) { return press(p, ready(p)); }

    /** Its button goes down: does this power of theirs, or says why not. True if something came of it. */
    public static boolean press(ServerPlayer p, @Nullable MobPower m) {
        if (!Forms.isEvolved(p) || p.isSpectator() || !p.isAlive() || Forms.isDowned(p) || p.isSleeping()) return false;
        Run r = RUNS.get().get(p.getUUID());
        if (r != null) return r.power == m ? r.press() : refuse(p, "under_way");
        if (m == null || !has(p).contains(m)) return refuse(p, "none");
        if (!Stages.allows(p, StageRules.Feature.ACTIVE_ABILITIES)) return false;
        if (ApexPowers.busy(p)) return refuse(p, "apex_under_way");
        int left = restLeft(p);
        if (left > 0) return refuse(p, "rests", name(m), (left + 19) / 20);
        Run next = switch (m) {
            case FUSE -> Fuse.start(p);
            case SWAP -> Swap.start(p);
            case ROD_RING -> RodRing.start(p);
            case SHED -> Shed.start(p);
            case PLAY_DEAD -> PlayDead.start(p);
            case WHIRL -> new Whirl(p);
        };
        if (next == null) return false;
        acted(p);
        Stealth.reveal(p, StealthRules.Reveal.ABILITY);
        RUNS.get().put(p.getUUID(), next);
        show(p);
        send(p);
        return true;
    }

    /** The button is let go. */
    public static void release(ServerPlayer p) {
        Run r = RUNS.get().get(p.getUUID());
        if (r != null) r.release();
    }

    // ---- while one is under way ---------------------------------------------------------------------------------------

    /** Once a tick (also called by tests, whose mock players don't tick). */
    public static void tick(ServerPlayer p) {
        Fuse.risen(p);
        Run r = RUNS.get().get(p.getUUID());
        if (r == null) return;
        r.age++;
        if (r.p == p && p.isAlive() && !Forms.isDowned(p) && !p.isSpectator() && p.level() == r.level && !(r.afoot() && p.isPassenger()) && r.tick()) return;
        finish(r);
    }

    static void finish(Run r) {
        if (!RUNS.get().remove(r.p.getUUID(), r)) return;
        r.end();
        if (r.rests() > 0) keep(r.p, kept(r.p).withRests(now(r.p) + r.rests()));
        show(r.p);
        send(r.p);
    }

    /** Ends whatever they were at, and it rests. */
    static void stop(ServerPlayer p) {
        Run r = RUNS.get().get(p.getUUID());
        if (r != null) finish(r);
    }

    /** They walk at so much of their pace from now on, and jump as high; 1 for all of it again. */
    static void slow(ServerPlayer p, double walk, double jump) {
        slow(p, Attributes.MOVEMENT_SPEED, walk);
        slow(p, Attributes.JUMP_STRENGTH, jump);
    }

    private static void slow(ServerPlayer p, net.minecraft.core.Holder<net.minecraft.world.entity.ai.attributes.Attribute> what, double to) {
        var a = p.getAttribute(what);
        if (a == null) return;
        if (to >= 1) a.removeModifier(HOLDS);
        else a.addOrUpdateTransientModifier(new AttributeModifier(HOLDS, to - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    // ---- whom they look for --------------------------------------------------------------------------------------------

    /** The nearest foe before them and in sight, or null. */
    @Nullable
    static LivingEntity ahead(ServerPlayer p, double far) {
        Vec3 eye = p.getEyePosition(), look = p.getLookAngle();
        double least = Math.cos(Math.toRadians(MobPower.CONE));
        return p.level().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(far), e -> {
            Vec3 to = e.getBoundingBox().getCenter().subtract(eye);
            return ApexPowers.foe(p, e, true) && apart(p.getBoundingBox(), e.getBoundingBox()) <= far && to.normalize().dot(look) >= least && p.hasLineOfSight(e);
        }).stream().min(Comparator.comparingDouble(e -> apart(p.getBoundingBox(), e.getBoundingBox()))).orElse(null);
    }

    /** Blocks between two bodies, edge to edge. */
    static double apart(AABB a, AABB b) {
        double x = Math.max(0, Math.max(a.minX - b.maxX, b.minX - a.maxX)), y = Math.max(0, Math.max(a.minY - b.maxY, b.minY - a.maxY)), z = Math.max(0, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ));
        return Math.sqrt(x * x + y * y + z * z);
    }

    /** Sends a mob after somebody else, or after nobody. */
    static void turn(Mob m, @Nullable LivingEntity to) {
        m.setTarget(to);
        if (m.getBrain().checkMemory(MemoryModuleType.ATTACK_TARGET, MemoryStatus.REGISTERED)) {
            if (to == null) m.getBrain().eraseMemory(MemoryModuleType.ATTACK_TARGET);
            else m.getBrain().setMemory(MemoryModuleType.ATTACK_TARGET, to);
        }
        if (to == null) m.getNavigation().stop();
    }

    // ---- lying there, and just up ----------------------------------------------------------------------------------------

    private static boolean unseen(ServerPlayer p) {
        return RUNS.get().get(p.getUUID()) instanceof PlayDead d && d.fools() || GRACE.get().getOrDefault(p.getUUID(), 0L) > now(p);
    }

    static void grace(ServerPlayer p) { GRACE.get().put(p.getUUID(), now(p) + MobPower.DEAD_GRACE); }

    /** They struck or used an ability: nobody is fooled any more. */
    public static void acted(ServerPlayer p) { GRACE.get().remove(p.getUUID()); }

    // ---- blows -----------------------------------------------------------------------------------------------------------

    /** What a power does: whoever it hits, by entity id, and how much so far, with a part of this tier. */
    static final class Done {
        private final double more;

        Done(int tier) { more = MovePower.mobDamage(tier); }

        private final Map<Integer, Float> by = new HashMap<>();
    }

    /** What a player has taken of their own shots since then. */
    private record Returned(float had, long since) {}

    private static boolean striking, hushed;
    /** The blow a power deals just now, and the most it may come to before armour. */
    private static DamageContainer blow;
    private static float most;
    private static final ServerScoped<Map<UUID, Returned>> RETURNED = ServerScoped.of(HashMap::new); // memory-only: what a player took from their own shots these five seconds, and when that began

    /** Hits a foe for as much as one use may still do to it, half to a greater one. Nobody is set alight, thrown or hushed by it. */
    static boolean hit(ServerPlayer p, LivingEntity e, float damage, Done done) {
        float had = done.by.getOrDefault(e.getId(), 0f), now = MobPower.under(had, (float) (damage * done.more), done.more);
        if (now <= 0) return false;
        done.by.put(e.getId(), had + now);
        int spared = e.invulnerableTime;
        float last = e.lastHurt;
        boolean resists = e.getAttribute(Attributes.KNOCKBACK_RESISTANCE) != null;
        striking = hushed = true;
        try {
            if (resists) e.getAttribute(Attributes.KNOCKBACK_RESISTANCE).addOrUpdateTransientModifier(new AttributeModifier(HOLDS, 1, AttributeModifier.Operation.ADD_VALUE));
            return ApexPowers.hit(p, e, ApexPowers.great(e) ? now * ApexMove.GREAT_TAKES : now);
        } finally {
            striking = hushed = false;
            if (resists) e.getAttribute(Attributes.KNOCKBACK_RESISTANCE).removeModifier(HOLDS);
            e.invulnerableTime = spared; // it protects from nobody else's blow, or a ring would shield whoever it burns
            e.lastHurt = last;
        }
    }

    /** Whether this is a power's own blow, or a shot that Whirl sent back. */
    public static boolean strikes(DamageSource by) { return striking && by instanceof WeaponBlows.ByOtherMeans || Whirl.turned(by.getDirectEntity()); }

    private static void blowBegins(LivingIncomingDamageEvent e) {
        if (strikes(e.getSource())) {
            blow = e.getContainer();
            most = e.getAmount();
        }
    }

    /** No skill, talent or ambush adds to a power, and a player's own shots that come back do only so much. */
    private static void blowLands(LivingIncomingDamageEvent e) {
        if (blow == null || e.getContainer() != blow) return;
        blow = null;
        float n = Math.min(e.getAmount(), most);
        if (e.getEntity() instanceof Player o) {
            long now = WorldClock.now(o.getServer());
            RETURNED.get().values().removeIf(b -> now - b.since() >= WeaponRules.CAP_TICKS);
            Returned had = RETURNED.get().getOrDefault(o.getUUID(), new Returned(0, now));
            n = Math.min(n, WeaponRules.PLAYER_CAP - had.had());
            if (n <= 0) {
                e.setCanceled(true);
                return;
            }
            RETURNED.get().put(o.getUUID(), new Returned(had.had() + n, had.since()));
        }
        e.setAmount(n);
    }

    private static void impact(ProjectileImpactEvent e) {
        if (e.getProjectile() instanceof net.minecraft.world.entity.projectile.SmallFireball f && Whirl.turned(f) && e.getRayTraceResult() instanceof net.minecraft.world.phys.BlockHitResult) {
            e.setCanceled(true); // it would light the block
            f.discard();
            return;
        }
        if (!(e.getRayTraceResult() instanceof net.minecraft.world.phys.EntityHitResult hit) || e.getProjectile().level().isClientSide) return;
        if (hit.getEntity() instanceof ServerPlayer p && RUNS.get().get(p.getUUID()) instanceof Whirl w && w.catches(e.getProjectile(), true)) {
            e.setCanceled(true); // too quick to be met on its way
            return;
        }
        if (Whirl.turned(e.getProjectile()) && !Whirl.mayHit(e.getProjectile(), hit.getEntity())) e.setCanceled(true);
    }

    /** The Test menu's: no wait, and every part whole. */
    public static void rested(ServerPlayer p) { rested(p, kept(p).ready()); }

    /** And with that one ready, in a fight too. */
    public static void rested(ServerPlayer p, String ready) {
        stop(p);
        keep(p, new Kept(ready, 0, Map.of(), 0));
        send(p);
    }

    // ---- tests ------------------------------------------------------------------------------------------------------------

    public static void forTestsRested(ServerPlayer p) { keep(p, kept(p).withRests(0)); }

    /** As if so many ticks had passed. */
    public static void forTestsLater(ServerPlayer p, int ticks) {
        Kept k = kept(p);
        Map<String, Long> bare = new HashMap<>();
        k.bare().forEach((m, t) -> bare.put(m, t - ticks));
        keep(p, new Kept(k.ready(), k.rests() - ticks, bare, k.shed() - ticks));
    }

    public static void forTestsReset(ServerPlayer p) {
        stop(p);
        GRACE.get().remove(p.getUUID());
        RETURNED.get().clear();
        keep(p, Kept.NONE);
    }
}
