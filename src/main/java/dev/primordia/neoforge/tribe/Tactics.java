package dev.primordia.neoforge.tribe;

import dev.primordia.core.companion.Order;
import dev.primordia.core.companion.PackTactics;
import dev.primordia.core.job.JobCatalogue;
import dev.primordia.core.sim.Roles;
import dev.primordia.core.tribe.Tribe;
import dev.primordia.core.tribe.TribeMember;
import dev.primordia.core.tribe.TribeOrder;
import dev.primordia.core.tribe.TribeTactics;
import dev.primordia.core.tribe.TribeWorkRules;
import dev.primordia.core.voice.Voice;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.PackCommands;
import dev.primordia.neoforge.ownership.Ownership;
import dev.primordia.neoforge.progress.BoneWhistleItem;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * Charge and Hold in the open world, for a player's tribe and its rivals alike ({@link TribeTactics} has the rules): who stands
 * where in a line, who rushes whom, kin who help one another and those who fall back badly hurt. Lines are looked at once a second.
 */
public final class Tactics {
    private Tactics() {}

    private static final int LOOK = 20, HELP_EVERY = 40;

    /** A place in a line, how well its holder keeps it, and until when it is theirs unless told again. */
    record Post(Vec3 at, Vec3 face, double skill, boolean shield, long until) {}

    /** One rushing at a foe: from where, how hard it lands, and until when. */
    private record Rush(LivingEntity foe, Vec3 from, double blow, long until) {}

    /** A tribe's charge: those it was aimed at, whom its kin go on fighting. */
    private record Assault(List<LivingEntity> foes, List<CreatureEntity> kin, long until) {}

    /** Where a chief told the tribe to hold, and the way they looked; or the alarm did, before the Totem or at a drum ({@code post}), and the line turns to whoever comes. */
    private record Planted(String dim, Vec3 at, Vec3 face, boolean alarm, boolean post) {}

    private static final ServerScoped<Map<UUID, Post>> POSTS = ServerScoped.of(HashMap::new); // memory-only: told again every second
    private static final ServerScoped<Map<UUID, Rush>> RUSHES = ServerScoped.of(HashMap::new); // memory-only: seconds long
    private static final ServerScoped<Map<UUID, Assault>> ASSAULTS = ServerScoped.of(HashMap::new); // memory-only: seconds long
    private static final ServerScoped<Map<UUID, Long>> CHARGED = ServerScoped.of(HashMap::new); // memory-only: ten seconds' rest
    private static final ServerScoped<Map<UUID, Planted>> PLANTED = ServerScoped.of(HashMap::new); // memory-only: after a restart the tribe holds its Totem
    private static final ServerScoped<Map<UUID, Long>> HELPED = ServerScoped.of(HashMap::new); // memory-only: seconds long

    /** The first blow of a charge while it is dealt: whose, at whom, what it does and whether it broke on a line. Null at any other time. */
    @Nullable
    private static Blow charging;

    private record Blow(CreatureEntity by, LivingEntity at, double does, boolean broken) {}

    static void register() {
        NeoForge.EVENT_BUS.addListener(Tactics::incoming);
        NeoForge.EVENT_BUS.addListener(Tactics::struck);
        WorldClock.every(LOOK, Tactics::tick);
    }

    /** Cleared between game tests. */
    public static void reset() {
        POSTS.get().clear();
        RUSHES.get().clear();
        ASSAULTS.get().clear();
        CHARGED.get().clear();
        PLANTED.get().clear();
        HELPED.get().clear();
    }

    static void addGoals(CreatureEntity c, GoalSelector goals) {
        goals.addGoal(1, new FallBackGoal(c));
        goals.addGoal(2, new RushGoal(c));
        goals.addGoal(2, new HoldGoal(c));
    }

    private static void tick(MinecraftServer server) {
        long now = server.overworld().getGameTime();
        POSTS.get().values().removeIf(p -> now > p.until());
        RUSHES.get().values().removeIf(r -> now > r.until());
        HELPED.get().values().removeIf(at -> now - at > HELP_EVERY);
        CHARGED.get().values().removeIf(at -> now - at > TribeTactics.REST);
        ASSAULTS.get().values().removeIf(a -> now > a.until() || !fightOn(a));
        for (UUID id : List.copyOf(PLANTED.get().keySet())) TribeSavedData.get(server).get(id).ifPresentOrElse(t -> hold(server, t), () -> PLANTED.get().remove(id));
    }

    // ---- the chief's orders -------------------------------------------------------------------------------------

    /** The chief gave an order: Hold is kept where they stand, looking the way they look. */
    static void ordered(ServerPlayer p, Tribe t, TribeOrder order) {
        ASSAULTS.get().remove(t.id());
        for (TribeMember m : t.members()) forget(m.id());
        if (order != TribeOrder.HOLD) {
            PLANTED.get().remove(t.id());
            return;
        }
        PLANTED.get().put(t.id(), new Planted(p.level().dimension().location().toString(), p.position(), Vec3.directionFromRotation(0, p.getYRot()), false, false));
    }

    /** The alarm calls everyone before the Totem, facing where the raid comes from, unless the chief has them hold a place already. */
    static void alarm(MinecraftServer server, Tribe t, Vec3 toward) {
        if (PLANTED.get().containsKey(t.id()) || toward.multiply(1, 0, 1).lengthSqr() < 1e-4) return;
        PLANTED.get().put(t.id(), before(t, toward.multiply(1, 0, 1).normalize()));
        hold(server, t);
    }

    /** How far before the Totem the alarm's line stands. */
    private static final int ALARM_OUT = 5;

    private static Planted before(Tribe t, Vec3 face) {
        return new Planted(t.totem().dim(), Vec3.atBottomCenterOf(Tribes.totemPos(t)).add(face.scale(ALARM_OUT)), face, true, false);
    }

    /** Whether the chief has them hold a place, and not the alarm. */
    static boolean chiefHolds(UUID tribe) {
        Planted p = PLANTED.get().get(tribe);
        return p != null && !p.alarm();
    }

    /** The alarm's line stands at a drum ({@link DrumPosts}) and looks {@code face}, until told otherwise. */
    static void post(MinecraftServer server, Tribe t, Vec3 at, Vec3 face) {
        PLANTED.get().put(t.id(), new Planted(t.totem().dim(), at, face, true, true));
        hold(server, t);
    }

    static boolean postedAt(UUID tribe, Vec3 at) {
        Planted p = PLANTED.get().get(tribe);
        return p != null && p.post() && p.at().equals(at);
    }

    /** The alarm's line goes back before the Totem from a drum, if it still stands at one. */
    static void home(MinecraftServer server, Tribe t, Vec3 toward) {
        Planted p = PLANTED.get().get(t.id());
        if (p == null || !p.post()) return;
        PLANTED.get().remove(t.id());
        alarm(server, t, toward);
    }

    /** With no raid on: those of the tribe near a drum, and its guards, stand in line there for the next moments. Their order stays Work. */
    static void muster(ServerLevel level, Tribe t, Vec3 at, Vec3 face, java.util.Set<UUID> elsewhere) {
        List<CreatureEntity> kin = new ArrayList<>(members(level, t).stream().filter(c -> !elsewhere.contains(c.getUUID()) && c.position().distanceTo(at) <= (guard(t, c) ? TribeWorkRules.RALLY_RANGE : dev.primordia.core.tribe.DrumRules.HEARS)).toList());
        stand(level, t, kin, at, face);
    }

    /**
     * So many of the tribe stand in line at a drum that calls only a few: those of {@code had} who still can, then guards, then the
     * nearest, healers last. Whoever fights already isn't taken from it. Returns who they are.
     */
    static java.util.Set<UUID> crew(ServerLevel level, Tribe t, Vec3 at, Vec3 face, int many, java.util.Set<UUID> had, java.util.Set<UUID> elsewhere, boolean raid) {
        List<CreatureEntity> kin = new ArrayList<>(members(level, t).stream().filter(c -> had.contains(c.getUUID()) || !elsewhere.contains(c.getUUID()) && c.getTarget() == null
                && c.position().distanceTo(at) <= (raid || guard(t, c) ? TribeWorkRules.RALLY_RANGE : dev.primordia.core.tribe.DrumRules.HEARS)).toList());
        kin.sort(Comparator.comparingInt((CreatureEntity c) -> had.contains(c.getUUID()) ? 0 : healer(t, c) ? 3 : guard(t, c) ? 1 : 2).thenComparingDouble(c -> c.position().distanceToSqr(at)));
        kin = new ArrayList<>(kin.subList(0, Math.min(many, kin.size())));
        java.util.Set<UUID> who = new java.util.HashSet<>();
        kin.forEach(c -> who.add(c.getUUID()));
        stand(level, t, kin, at, face);
        return who;
    }

    /** The way a line at {@code at} turns to a foe who isn't before it; empty when it need not. */
    static Optional<Vec3> foeWay(ServerLevel level, Tribe t, Vec3 at, Vec3 face) {
        LivingEntity comes = nearestFoe(level, t, at, TribeTactics.SIGHT);
        Vec3 to = comes == null ? Vec3.ZERO : comes.position().subtract(at).multiply(1, 0, 1);
        return to.lengthSqr() > 1 && !TribeTactics.front(face.x, face.z, to.x, to.z) ? Optional.of(to.normalize()) : Optional.empty();
    }

    private static boolean guard(Tribe t, CreatureEntity c) { return TribeRoles.roleOf(t, c.getUUID()).equals(Roles.GUARD); }

    /** The nearest foe round {@code at} that a raider is or one of the tribe can see; not one behind walls or under the ground. */
    @Nullable
    static LivingEntity foeNear(ServerLevel level, Tribe t, Vec3 at, double range) {
        List<CreatureEntity> kin = members(level, t);
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(range, 8, range), e -> foe(t, e) && e.position().distanceTo(at) <= range
                        && (RivalRaids.isRaider(e) || kin.stream().anyMatch(c -> c.distanceTo(e) <= TribeTactics.HEARS && c.hasLineOfSight(e))))
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(at))).orElse(null);
    }

    /** The pack does as the tribe is told, so the wheel has each order once. */
    public static void pack(ServerPlayer p, TribeOrder order) {
        boolean hold = order == TribeOrder.HOLD;
        if (order == TribeOrder.WORK && TribeRoles.commandedBy(p).filter(t -> TribeRoles.order(p.server, t.id()) == TribeOrder.HOLD).isEmpty()) return; // it was never told to hold
        if (hold) PackCommands.hold(p, p.blockPosition().below());
        else for (CreatureEntity c : PackCommands.members(p)) {
            c.hold(null);
            if (c.order() == Order.STAY) c.setOrder(Order.FOLLOW);
        }
        dev.primordia.neoforge.vanilla.VanillaGameplay.orderPets(p, hold ? Order.STAY : Order.FOLLOW, BoneWhistleItem.RANGE);
    }

    /** The Charge order: kin in earshot rush the foe the chief looks at and those with it, then fall in again. False if the player commands no tribe. */
    public static boolean charge(ServerPlayer p) {
        Optional<Tribe> found = TribeRoles.commandedBy(p);
        if (found.isEmpty()) return false;
        Tribe t = found.get();
        long now = p.server.overworld().getGameTime();
        if (now - CHARGED.get().getOrDefault(t.id(), Long.MIN_VALUE / 2) < TribeTactics.REST) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.tactics.out_of_breath");
            return true;
        }
        LivingEntity aimed = BoneWhistleItem.aim(p).target();
        if (aimed instanceof Player || aimed instanceof CreatureEntity a && (t.has(a.getUUID()) || Ownership.allied(a, p)) || aimed instanceof net.minecraft.world.entity.OwnableEntity o && p.getUUID().equals(o.getOwnerUUID())) aimed = null;
        if (aimed == null) aimed = nearestFoe(p.serverLevel(), t, p.position(), TribeTactics.SIGHT);
        if (aimed == null) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.tactics.nobody_to_charge");
            return true;
        }
        List<CreatureEntity> kin = members(p.serverLevel(), t).stream().filter(c -> c.distanceTo(p) <= TribeTactics.HEARS && !healer(t, c)).toList();
        if (kin.isEmpty()) {
            Notify.bar(p, Notify.Tone.NOTE, "tribe.tactics.nobody_hears");
            return true;
        }
        pack(p, TribeOrder.FOLLOW);
        PackCommands.attack(p, aimed);
        if (TribeRoles.order(p.server, t.id()) != TribeOrder.FOLLOW) TribeRoles.setOrder(p.server, t, TribeOrder.FOLLOW);
        ordered(p, t, TribeOrder.FOLLOW);
        List<LivingEntity> foes = with(t, aimed);
        CHARGED.get().put(t.id(), now);
        ASSAULTS.get().put(t.id(), new Assault(foes, kin, now + TribeTactics.FIGHT_ON));
        rush(kin, foes);
        Notify.bar(p, Notify.Tone.NEWS, "tribe.tactics.charge", t.name());
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TRIBE_HORN.get(), SoundSource.PLAYERS, 1.0f, 1.3f);
        return true;
    }

    /** Redstone's own Charge: those of the line at {@code at} whom {@code who} names rush {@code aimed} and those with it. False while the tribe is out of breath, or with nobody there. */
    static boolean ambush(ServerLevel level, Tribe t, java.util.function.Predicate<UUID> who, Vec3 at, LivingEntity aimed) {
        long now = level.getServer().overworld().getGameTime();
        if (now - CHARGED.get().getOrDefault(t.id(), Long.MIN_VALUE / 2) < TribeTactics.REST) return false;
        List<CreatureEntity> kin = members(level, t).stream().filter(c -> who.test(c.getUUID()) && holds(c) && c.position().distanceTo(at) <= TribeTactics.HEARS && !healer(t, c)).toList();
        if (kin.isEmpty()) return false;
        CHARGED.get().put(t.id(), now);
        rush(kin, with(t, aimed));
        return true;
    }

    /** Whoever charged and has nobody left to fight takes the nearest of those they charged. False when there is none left. */
    private static boolean fightOn(Assault a) {
        List<LivingEntity> left = a.foes().stream().filter(LivingEntity::isAlive).toList();
        for (CreatureEntity c : a.kin()) {
            if (!ready(c) || c.getTarget() != null && c.getTarget().isAlive()) continue;
            left.stream().filter(f -> f.level() == c.level() && f.distanceTo(c) <= TribeTactics.SIGHT && c.canAttack(f))
                    .min(Comparator.comparingDouble(c::distanceToSqr)).ifPresent(c::setTarget);
        }
        return !left.isEmpty();
    }

    // ---- who is who ---------------------------------------------------------------------------------------------

    /** The grown members of a tribe who stand, in this world. */
    private static List<CreatureEntity> members(ServerLevel level, Tribe t) {
        List<CreatureEntity> out = new ArrayList<>();
        for (TribeMember m : t.members()) if (level.getEntity(m.id()) instanceof CreatureEntity c && ready(c)) out.add(c);
        return out;
    }

    private static boolean ready(CreatureEntity c) {
        return c.isAlive() && !c.isDowned() && !c.isBaby() && !c.isPassenger() && !c.packFight().fallingBack();
    }

    private static boolean healer(Tribe t, CreatureEntity c) {
        return TribeRoles.roleOf(t, c.getUUID()).equals(JobCatalogue.HEALER);
    }

    /** What a tribe fights without being told: raiders and monsters, whatever is after one of its own, and a rival it means to attack. */
    private static boolean foe(Tribe t, LivingEntity e) {
        if (!(e instanceof Mob m) || !e.isAlive() || t.has(e.getUUID()) || e instanceof CreatureEntity c && (c.isDowned() || c.isKnockedOut())) return false;
        if (HutLife.foe(e)) return true;
        LivingEntity after = m.getTarget();
        if (after != null && (t.has(after.getUUID()) || after.getUUID().equals(t.chief()))) return true;
        return RivalCamps.rivalOf(e).flatMap(id -> RivalSavedData.get(e.getServer()).get(id))
                .filter(r -> r.tribe().equals(t.id()) && !r.won() && TribeTools.attacking(e.getServer(), r)).isPresent();
    }

    @Nullable
    private static LivingEntity nearestFoe(ServerLevel level, Tribe t, Vec3 at, double range) {
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(at, at).inflate(range, 8, range), e -> foe(t, e) && e.position().distanceTo(at) <= range)
                .stream().min(Comparator.comparingDouble(e -> e.distanceToSqr(at))).orElse(null);
    }

    /** {@code aimed}, and those near it who are of its camp or are foes too. */
    static List<LivingEntity> with(Tribe t, LivingEntity aimed) {
        List<LivingEntity> out = new ArrayList<>(List.of(aimed));
        Optional<UUID> camp = RivalCamps.rivalOf(aimed);
        out.addAll(aimed.level().getEntitiesOfClass(LivingEntity.class, aimed.getBoundingBox().inflate(10, 4, 10),
                e -> e != aimed && e.isAlive() && !(e instanceof Player) && (foe(t, e) || camp.isPresent() && camp.equals(RivalCamps.rivalOf(e)))));
        return out;
    }

    /** Shares {@code foes} out among {@code ours}, each a near one. Those who may not attack theirs are left out. */
    static Map<CreatureEntity, LivingEntity> share(List<CreatureEntity> ours, List<? extends LivingEntity> foes) {
        double[][] off = new double[ours.size()][foes.size()];
        for (int i = 0; i < off.length; i++) for (int j = 0; j < foes.size(); j++) off[i][j] = ours.get(i).distanceToSqr(foes.get(j));
        int[] whose = TribeTactics.share(off);
        Map<CreatureEntity, LivingEntity> out = new java.util.LinkedHashMap<>();
        for (int i = 0; i < whose.length; i++)
            if (whose[i] >= 0 && foes.get(whose[i]) != ours.get(i) && ours.get(i).canAttack(foes.get(whose[i]))) out.put(ours.get(i), foes.get(whose[i]));
        return out;
    }

    // ---- charging -----------------------------------------------------------------------------------------------

    /** They shout and run at them, each at one of its own. */
    static void rush(List<CreatureEntity> ours, List<? extends LivingEntity> foes) {
        int[] shouts = {0};
        share(ours, foes).forEach((c, foe) -> {
            forget(c.getUUID());
            c.setTarget(foe);
            if (shouts[0]++ < 3) Voices.say(c, Voice.Utterance.CHALLENGE);
            if (foe instanceof CreatureEntity chief && chief.champion().on()) return; // its places are given out one by one
            RUSHES.get().put(c.getUUID(), new Rush(foe, c.position(), TribeTactics.chargeBlow(TribeRoles.skill(c, Roles.HUNTER)),
                    c.getServer().overworld().getGameTime() + TribeTactics.RUSH_TICKS));
        });
    }

    /** A set spear or a stun ended its run. */
    static void halted(LivingEntity e) { RUSHES.get().remove(e.getUUID()); }

    public static boolean rushes(CreatureEntity c) { return RUSHES.get().containsKey(c.getUUID()); }

    /** It is there: the first blow of the charge, unless its foe stands in a line that faces it. */
    static void arrive(CreatureEntity c, LivingEntity foe, double blow) {
        c.setTarget(foe);
        if (foe instanceof Player) return; // a player gets the wind-up of any blow
        Post post = inPlace(foe);
        boolean breaks = post != null && TribeTactics.front(post.face().x, post.face().z, c.getX() - foe.getX(), c.getZ() - foe.getZ());
        c.swing(InteractionHand.MAIN_HAND, true);
        charging = new Blow(c, foe, breaks ? TribeTactics.BROKEN : blow, breaks);
        try {
            TribeBlows.charge(c, foe, breaks, () -> c.doHurtTarget(foe));
        } finally {
            charging = null;
        }
        if (breaks) KinFight.stop(c, KinFight.strong(c) ? dev.primordia.core.tribe.KinBlows.STUN_STRONG_TICKS : TribeTactics.BREAKS);
        else KinFight.stop(foe, KinFight.strong(foe) ? dev.primordia.core.tribe.KinBlows.STUN_STRONG_TICKS : TribeTactics.LANDS);
    }

    private static final class RushGoal extends Goal {
        private final CreatureEntity c;
        private int repath;

        RushGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public boolean canUse() {
            Rush r = RUSHES.get().isEmpty() ? null : RUSHES.get().get(c.getUUID());
            if (r == null) return false;
            if (r.foe().isAlive() && r.foe().level() == c.level() && ready(c) && c.combatPhase() != dev.primordia.core.companion.MoveRules.Phase.STUNNED
                    && c.getServer().overworld().getGameTime() <= r.until()) return true;
            halted(c);
            return false;
        }

        @Override
        public void start() {
            repath = 0;
            c.setAggressive(true); // it is seen to stand ready
        }

        @Override
        public void stop() {
            c.setAggressive(false);
            c.getNavigation().stop();
        }

        @Override
        public void tick() {
            Rush r = RUSHES.get().get(c.getUUID());
            if (r == null) return;
            c.getLookControl().setLookAt(r.foe(), 30, 30);
            if (c.isWithinMeleeAttackRange(r.foe())) {
                halted(c);
                if (c.position().distanceTo(r.from()) >= TribeTactics.RUN_UP) arrive(c, r.foe(), r.blow());
                return;
            }
            if (--repath > 0) return;
            repath = 5;
            c.getNavigation().moveTo(r.foe(), TribeTactics.PACE);
        }
    }

    // ---- holding a line -----------------------------------------------------------------------------------------

    /** Once a second while the order stands: every grown member near enough has its place where the chief said. */
    static void hold(MinecraftServer server, Tribe t) {
        Planted p = PLANTED.get().get(t.id());
        if (p == null) return;
        if (TribeRoles.order(server, t.id()) != TribeOrder.HOLD) {
            PLANTED.get().remove(t.id());
            return;
        }
        for (ServerLevel level : server.getAllLevels()) {
            if (!level.dimension().location().toString().equals(p.dim())) continue;
            if (p.post()) {
                Optional<Vec3> turn = foeWay(level, t, p.at(), p.face());
                if (turn.isPresent()) PLANTED.get().put(t.id(), p = new Planted(p.dim(), p.at(), turn.get(), true, true));
            } else if (p.alarm()) {
                Vec3 totem = Vec3.atBottomCenterOf(Tribes.totemPos(t));
                LivingEntity comes = nearestFoe(level, t, totem, TribeTactics.SIGHT);
                Vec3 to = comes == null ? Vec3.ZERO : comes.position().subtract(totem).multiply(1, 0, 1);
                if (to.lengthSqr() > 1 && !TribeTactics.front(p.face().x, p.face().z, to.x, to.z)) PLANTED.get().put(t.id(), p = before(t, to.normalize()));
            }
            if (p.post() && DrumPosts.rushing(server, t.id())) return;
            Planted at = p;
            List<CreatureEntity> kin = new ArrayList<>(members(level, t).stream().filter(c -> (!at.alarm() || !DrumPosts.crewed(t.id()).contains(c.getUUID())) && c.position().distanceTo(at.at()) <= TribeWorkRules.RALLY_RANGE).toList());
            stand(level, t, kin, at.at(), at.face());
        }
    }

    /** {@code kin} each have a place in the line and a foe within its reach, for the next seconds. */
    private static void stand(ServerLevel level, Tribe t, List<CreatureEntity> kin, Vec3 at, Vec3 face) {
        boolean shields = TribeRoles.work(level.getServer(), t).hasTool(Roles.GUARD);
        // Guards in the front row, healers at the back.
        kin.sort(Comparator.comparingInt((CreatureEntity c) -> healer(t, c) ? 2 : TribeRoles.roleOf(t, c.getUUID()).equals(Roles.GUARD) ? 0 : 1).thenComparing(CreatureEntity::getUUID));
        line(level, kin, at, face, c -> shields && TribeRoles.roleOf(t, c.getUUID()).equals(Roles.GUARD));
        for (CreatureEntity c : kin) {
            Post post = POSTS.get().get(c.getUUID());
            if (post == null || inReach(c, post)) continue;
            LivingEntity foe = attacker(c);
            if (foe == null) foe = nearestFoe(level, t, post.at(), Math.max(shoots(c), TribeTactics.REACH + c.getBbWidth()));
            if (foe != null && c.canAttack(foe)) c.setTarget(foe);
        }
    }

    private static void line(ServerLevel level, List<CreatureEntity> who, Vec3 at, Vec3 face, java.util.function.Predicate<CreatureEntity> shield) {
        long until = level.getServer().overworld().getGameTime() + 3 * LOOK;
        double gap = TribeTactics.gap(who.stream().mapToDouble(CreatureEntity::getBbWidth).max().orElse(1));
        // In each row whoever is further along it stands further along it, so nobody has to push past another.
        List<CreatureEntity> order = new ArrayList<>(who);
        for (int row = 0; row < order.size(); row += TribeTactics.ROW)
            order.subList(row, Math.min(order.size(), row + TribeTactics.ROW)).sort(Comparator.comparingDouble(c -> {
                Post had = POSTS.get().get(c.getUUID());
                Vec3 off = (had == null ? c.position() : had.at()).subtract(at);
                return off.z * face.x - off.x * face.z;
            }));
        for (int i = 0; i < order.size(); i++) {
            CreatureEntity c = order.get(i);
            double[] off = TribeTactics.place(i, order.size(), gap);
            Vec3 spot = KinFight.ground(level, at.add(-face.z * off[0] - face.x * off[1], 0, face.x * off[0] - face.z * off[1]));
            Post had = POSTS.get().get(c.getUUID());
            double skill = had != null ? had.skill() : TribeRoles.skill(c, Roles.GUARD); // worked out once: it reads the whole body
            POSTS.get().put(c.getUUID(), new Post(spot, face, skill, shield.test(c), until));
        }
    }

    static void forget(UUID id) {
        POSTS.get().remove(id);
        RUSHES.get().remove(id);
    }

    @Nullable
    static Post post(LivingEntity e) { return POSTS.get().isEmpty() ? null : POSTS.get().get(e.getUUID()); }

    public static boolean holds(LivingEntity e) { return post(e) != null; }

    /** For tests: where it is told to stand. */
    @Nullable
    public static Vec3 forTestsPost(LivingEntity e) { return post(e) == null ? null : post(e).at(); }

    /** Its post, if it has one and stands there: on the way to it nobody is in line yet. */
    @Nullable
    private static Post inPlace(LivingEntity e) {
        Post p = post(e);
        return p != null && !(e instanceof CreatureEntity c && c.isDowned())
                && p.at().subtract(e.position()).horizontalDistance() <= TribeTactics.REACH + e.getBbWidth() / 2 ? p : null;
    }

    /** Whether whoever it fights has come near enough to its place. */
    private static boolean inReach(CreatureEntity c, Post p) {
        LivingEntity t = c.getTarget();
        return t != null && t.isAlive() && (t == attacker(c) || t.position().distanceTo(p.at()) <= TribeTactics.REACH + (c.getBbWidth() + t.getBbWidth()) / 2);
    }

    /** Whoever struck it just now from beside it, wherever it stands: it isn't cut down on the way to its place. */
    @Nullable
    private static LivingEntity attacker(CreatureEntity c) {
        LivingEntity by = c.getLastHurtByMob();
        return by != null && by.isAlive() && by.level() == c.level() && c.tickCount - c.getLastHurtByMobTimestamp() < 40 && beside(c, by) && c.canAttack(by) ? by : null;
    }

    private static boolean beside(CreatureEntity c, LivingEntity e) { return c.distanceTo(e) <= TribeTactics.REACH + (c.getBbWidth() + e.getBbWidth()) / 2; }

    /** How far off it shoots from its place in the line; 0 for a body with nothing to shoot. */
    private static double shoots(CreatureEntity c) {
        return dev.primordia.core.companion.Shot.of(c.abilities()).map(s -> s.range).orElse(0.0);
    }

    /** Stands in line and looks ahead; a foe that comes within reach is fought, and let go once it leaves. */
    private static final class HoldGoal extends Goal {
        private final CreatureEntity c;
        private int repath;

        HoldGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public boolean canUse() {
            Post p = post(c);
            return p != null && !c.isDowned() && !inReach(c, p);
        }

        @Override
        public void start() {
            repath = 0;
            c.setAggressive(true); // it is seen to stand ready
        }

        @Override
        public void stop() {
            c.setAggressive(false);
            c.getNavigation().stop();
        }

        @Override
        public void tick() {
            Post p = post(c);
            if (p == null) return;
            if (p.at().subtract(c.position()).horizontalDistance() > 0.7) {
                if (--repath > 0 && !c.getNavigation().isDone()) return;
                repath = 10;
                if (c.getNavigation().moveTo(p.at().x, p.at().y, p.at().z, 1.3)) return;
            }
            c.getNavigation().stop();
            LivingEntity t = c.getTarget();
            if (t != null && t.isAlive() && t.distanceTo(c) <= shoots(c)) { // it shoots from where it stands
                c.getLookControl().setLookAt(t, 30, 30);
                return;
            }
            float yaw = (float) dev.primordia.core.companion.MoveRules.yawToward(p.face().x, p.face().z);
            c.setYRot(yaw);
            c.setYBodyRot(yaw);
            c.setYHeadRot(yaw);
        }
    }

    // ---- a rival's line -----------------------------------------------------------------------------------------

    /** Where a rival's people stand in line, the way they look and since when. */
    static final class Line {
        final Vec3 at;
        Vec3 face;
        private final long since;
        private long passed;

        Line(Vec3 at, Vec3 face, long now) {
            this.at = at;
            this.face = face;
            this.since = now;
        }
    }

    /**
     * Once a look: {@code who} keep their line against {@code foes}, turning only some time after somebody has gone round it.
     * Returns false when they have had enough of it: it stood long, or somebody shoots at them from afar.
     */
    static boolean stand(ServerLevel level, List<CreatureEntity> who, Line line, List<? extends LivingEntity> foes, boolean tires) {
        long now = level.getServer().overworld().getGameTime();
        boolean shot = who.stream().anyMatch(c -> c.getLastHurtByMob() != null && c.tickCount - c.getLastHurtByMobTimestamp() < 40
                && !beside(c, c.getLastHurtByMob()) && shoots(c) == 0);
        if (shot || tires && now - line.since > TribeTactics.STANDS) {
            who.forEach(c -> forget(c.getUUID()));
            return false;
        }
        LivingEntity near = foes.stream().min(Comparator.comparingDouble(f -> f.distanceToSqr(line.at))).orElse(null);
        if (near == null || TribeTactics.front(line.face.x, line.face.z, near.getX() - line.at.x, near.getZ() - line.at.z)) line.passed = 0;
        else if (line.passed == 0) line.passed = now;
        else if (now - line.passed >= TribeTactics.TURNS) {
            line.face = near.position().subtract(line.at).multiply(1, 0, 1).normalize();
            line.passed = 0;
        }
        line(level, who, line.at, line.face, c -> false);
        for (CreatureEntity c : who) {
            Post p = POSTS.get().get(c.getUUID());
            if (p == null || inReach(c, p)) continue;
            LivingEntity by = attacker(c);
            if (by != null) {
                c.setTarget(by);
                continue;
            }
            foes.stream().filter(f -> f.position().distanceTo(p.at()) <= Math.max(shoots(c), TribeTactics.REACH + (c.getBbWidth() + f.getBbWidth()) / 2) && c.canAttack(f))
                    .min(Comparator.comparingDouble(c::distanceToSqr)).ifPresent(c::setTarget);
        }
        return true;
    }

    // ---- blows --------------------------------------------------------------------------------------------------

    private static void incoming(LivingIncomingDamageEvent e) {
        LivingEntity hit = e.getEntity();
        if (hit.level().isClientSide()) return;
        Blow blow = charging;
        if (blow != null && blow.at() == hit && e.getSource().getEntity() == blow.by()) {
            charging = null; // this one only, not what it sets off
            e.setAmount((float) (e.getAmount() * blow.does()));
            if (blow.broken()) return; // the line has had its say
        }
        Post p = inPlace(hit);
        Vec3 from = e.getSource().getSourcePosition();
        if (p == null || from == null || e.getSource().getEntity() == null) return;
        boolean front = TribeTactics.front(p.face().x, p.face().z, from.x - hit.getX(), from.z - hit.getZ());
        e.setAmount((float) (e.getAmount() * TribeTactics.heldTakes(front, p.shield(), p.skill())));
    }

    /** One of a tribe's own is struck: the nearest few who aren't fighting come to help, unless they were told to hold. */
    private static void struck(LivingDamageEvent.Post e) {
        if (!(e.getEntity() instanceof CreatureEntity c) || c.level().isClientSide() || c.groupOwner().isEmpty()
                || !(e.getSource().getEntity() instanceof LivingEntity by) || by instanceof Player) return;
        long now = c.getServer().overworld().getGameTime();
        if (now - HELPED.get().getOrDefault(c.getUUID(), Long.MIN_VALUE / 2) < HELP_EVERY) return;
        Optional<Tribe> t = TribeRoles.tribeOf(c);
        if (t.isEmpty() || !TribeRoles.folds(c.getServer(), t.get().id()) || TribeRoles.order(c.getServer(), t.get().id()) == TribeOrder.HOLD) return;
        HELPED.get().put(c.getUUID(), now);
        List<CreatureEntity> kin = members((ServerLevel) c.level(), t.get());
        int already = (int) kin.stream().filter(k -> k != c && k.getTarget() == by).count();
        List<CreatureEntity> free = kin.stream().filter(k -> k != c && k.getTarget() == null && !healer(t.get(), k) && k.canAttack(by) && !Ownership.allied(k, by)).toList();
        for (int i : TribeTactics.helpers(free.stream().mapToDouble(k -> k.distanceTo(c)).toArray(), already)) free.get(i).setTarget(by);
    }

    // ---- falling back -------------------------------------------------------------------------------------------

    /** A badly hurt member leaves the fight as a companion does ({@link PackTactics}): to its healer, the Totem or its leader, whichever is near. */
    private static final class FallBackGoal extends Goal {
        private static final double BEHIND = 7;
        private final CreatureEntity c;
        private int left;
        private long restUntil;
        private Vec3 to;

        FallBackGoal(CreatureEntity c) {
            this.c = c;
            setFlags(EnumSet.of(Flag.MOVE));
        }

        private boolean should(boolean already) {
            return PackTactics.fallsBack(c.getHealth() / c.getMaxHealth(), Order.FOLLOW, already);
        }

        @Override
        public boolean requiresUpdateEveryTick() { return true; }

        @Override
        public boolean canUse() {
            if (c.groupOwner().isEmpty() || c.isDowned() || !should(false) || c.level().getGameTime() < restUntil) return false;
            boolean fights = c.getTarget() != null || c.getLastHurtByMob() != null && c.tickCount - c.getLastHurtByMobTimestamp() < 100;
            if (!fights) return false;
            to = TribeRoles.tribeOf(c).filter(t -> TribeRoles.folds(c.getServer(), t.id())).map(this::safe).orElse(null);
            return to != null; // with nowhere to go it fights on
        }

        @Override
        public boolean canContinueToUse() { return left > 0 && !c.isDowned() && should(true); }

        @Override
        public void start() {
            left = PackTactics.RETREAT_TICKS;
            forget(c.getUUID());
            c.packFight().fallingBack(true);
        }

        @Override
        public void stop() {
            restUntil = c.level().getGameTime() + PackTactics.RETREAT_TICKS;
            c.packFight().fallingBack(false);
            c.getNavigation().stop();
        }

        @Override
        public void tick() {
            left--;
            if (c.getTarget() != null) c.setTarget(null);
            if (left % 10 != 0) return;
            if (to.distanceTo(c.position()) <= PackTactics.RETREAT_TO) c.getNavigation().stop();
            else c.getNavigation().moveTo(to.x, to.y, to.z, 1.3);
        }

        @Nullable
        private Vec3 safe(Tribe t) {
            ServerLevel level = (ServerLevel) c.level();
            for (TribeMember m : t.members())
                if (!m.id().equals(c.getUUID()) && m.role().equals(JobCatalogue.HEALER) && level.getEntity(m.id()) instanceof CreatureEntity h && !h.isDowned() && h.distanceTo(c) <= 24)
                    return h.position();
            Vec3 totem = Vec3.atBottomCenterOf(Tribes.totemPos(t));
            if (level.dimension().location().toString().equals(t.totem().dim()) && totem.distanceTo(c.position()) <= 32) {
                // Past the Totem, so that whoever follows it isn't led to the food.
                LivingEntity from = c.getLastHurtByMob() != null ? c.getLastHurtByMob() : c.getTarget();
                Vec3 away = totem.subtract(from == null ? c.position() : from.position()).multiply(1, 0, 1);
                return away.lengthSqr() < 1 ? totem : KinFight.ground(level, totem.add(away.normalize().scale(BEHIND)));
            }
            ServerPlayer chief = c.getServer().getPlayerList().getPlayer(t.chief());
            return chief != null && chief.level() == level && chief.distanceTo(c) <= 32 ? chief.position() : null;
        }
    }

    // ---- for tests ----------------------------------------------------------------------------------------------

    public static void forTestsHold(MinecraftServer server, Tribe t, ServerPlayer p) {
        ordered(p, t, TribeOrder.HOLD);
        hold(server, t);
    }

    public static void forTestsArrive(CreatureEntity c, LivingEntity foe, double blow) { arrive(c, foe, blow); }
}
