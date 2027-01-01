package dev.primordia.neoforge.apexmove;

import dev.primordia.core.fx.ApexFx;
import dev.primordia.core.fx.Dye;
import dev.primordia.core.stage.Stage;
import dev.primordia.core.stage.StageRules;
import dev.primordia.core.tribe.ApexMove;
import dev.primordia.neoforge.arena.ArenaLevel;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.civ.war.Sieges;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.data.Evolution;
import dev.primordia.neoforge.entity.ApexShow;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Stuns;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.network.ApexFxPayload;
import dev.primordia.neoforge.network.ApexMovePosePayload;
import dev.primordia.neoforge.network.ApexMovesPayload;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.progress.Crowns;
import dev.primordia.neoforge.stage.CreatureProgress.Goals.Hunts;
import dev.primordia.neoforge.stage.CreatureProgress.Goals.Move;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.tribe.RivalCamps;
import dev.primordia.neoforge.tribe.RivalRaids;
import dev.primordia.neoforge.tribe.RivalSavedData;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import dev.primordia.neoforge.voyage.Interiors;
import dev.primordia.neoforge.weapon.WeaponBlows;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.npc.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.Tags;
import net.neoforged.neoforge.event.entity.living.LivingChangeTargetEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The apexes' own moves in a player's hands ({@link ApexMove}): who has which, when one may be used, and the rules they all share.
 * What each does is in {@link HelpfulMoves} and {@link FightingMoves}. They are won with the apex, and wait until their player founds a
 * tribe or is King of creatures. A move, and an anchor that lies somewhere, are not saved: they end with the visit.
 */
public final class ApexPowers {
    private ApexPowers() {}

    /** A move under way. */
    abstract static class Run {
        final ServerPlayer p;
        final ApexMove move;
        int age;

        Run(ServerPlayer p, ApexMove move) {
            this.p = p;
            this.move = move;
        }

        /** False when it is over. */
        abstract boolean tick(ServerLevel level);

        /** However it ended. */
        void end() {}
    }

    /** Somebody on the way to where a move sends it, whatever it would do itself. */
    private record Carried(LivingEntity who, Vec3 step, int[] left) {}

    private static final ServerScoped<java.util.Set<UUID>> ASKED = ServerScoped.perPlayer(java.util.HashSet::new); // memory-only: who was asked this visit how an old apex ended
    private static final ServerScoped<Map<UUID, Run>> RUNS = ServerScoped.perPlayer(HashMap::new); // memory-only: seconds long
    private static final ServerScoped<Map<UUID, Long>> BLOWS = ServerScoped.perPlayer(HashMap::new); // memory-only: when each player last gave or took a blow
    private static final ServerScoped<Map<UUID, Long>> SPARED = ServerScoped.of(HashMap::new); // memory-only: seconds long
    private static final ServerScoped<List<Carried>> CARRIED = ServerScoped.of(ArrayList::new); // memory-only: less than a second

    public static void register() {
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post e) -> { if (e.getEntity() instanceof ServerPlayer p) tick(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) stop(p); });
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedInEvent e) -> { if (e.getEntity() instanceof ServerPlayer p) send(p); });
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGH, ApexPowers::incoming);
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (!(e.getSource().getEntity() instanceof LivingEntity by) || by == e.getEntity()) return;
            if (e.getEntity() instanceof ServerPlayer p) BLOWS.get().put(p.getUUID(), now(p));
            if (!(by instanceof ServerPlayer p)) return;
            BLOWS.get().put(p.getUUID(), now(p));
            if (RUNS.get().get(p.getUUID()) instanceof DeepMoves.Snuff s) s.struck = true;
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, (BlockEvent.BreakEvent e) -> {
            if (e.getPlayer() instanceof ServerPlayer p && RUNS.get().get(p.getUUID()) instanceof HelpfulMoves.Slates s) s.broke(e.getPos(), e.getState());
        });
        NeoForge.EVENT_BUS.addListener((LivingChangeTargetEvent e) -> {
            if (e.getNewAboutToBeSetTarget() instanceof ServerPlayer p && RUNS.get().get(p.getUUID()) instanceof DeepMoves.Snuff s && s.blinds(e.getEntity())) e.setCanceled(true);
        });
        WorldClock.every(1, ApexPowers::carry);
        WorldClock.everyPlayer(20, ApexPowers::unlock);
    }

    static long now(ServerPlayer p) { return WorldClock.now(p.server); }

    // ---- who has which ----------------------------------------------------------------------------------------------

    /** Whether their moves are theirs to use: once they are in the Tribe stage, or King of creatures. */
    public static boolean unlocked(ServerPlayer p) {
        return Forms.isEvolved(p) && !Stages.isSpawnling(p)
                && (Stage.order(Stages.holdings(p).furthest()) >= Stage.order(Stage.TRIBE) || Crowns.isKing(p));
    }

    public static List<ApexMove> earned(ServerPlayer p) {
        Hunts h = Crowns.hunts(p);
        var nether = Evolution.get(p).goals().nether(); // it has no lair on their map of lands, and is kept by itself
        java.util.Set<String> friends = new java.util.HashSet<>(h.befriended()), beaten = new java.util.HashSet<>(h.defeated());
        if (nether.dealt()) (nether.calmed() ? friends : beaten).add(ApexMovesPayload.NETHER);
        return ApexMove.earned(friends, beaten);
    }

    /** The move that is ready, resting or not; null before the first is won. */
    @Nullable
    public static ApexMove ready(ServerPlayer p) { return ApexMove.ready(earned(p), Evolution.get(p).goals().hunts().move().ready()); }

    public static int restLeft(ServerPlayer p) { return (int) Math.max(0, Math.min(ApexMove.ARENA_WAIT, Evolution.get(p).goals().hunts().move().rests() - now(p))); }

    private static void save(ServerPlayer p, Move m) {
        var d = Evolution.get(p);
        Evolution.set(p, d.withGoals(d.goals().withHunts(d.goals().hunts().withMove(m))));
    }

    /** From now on it rests, as every other of theirs does. */
    static void rest(ServerPlayer p, ApexMove m) {
        Move had = Evolution.get(p).goals().hunts().move();
        save(p, new Move(had.ready(), now(p) + m.rests(ArenaLevel.borrowed(p.level())), had.told()));
        send(p);
    }

    /** Says once, when they may be used, that all of those won so far are ready. */
    private static void unlock(ServerPlayer p) {
        askOfOld(p);
        Move m = Evolution.get(p).goals().hunts().move();
        if (m.told() || !unlocked(p)) return;
        List<ApexMove> all = earned(p);
        if (all.isEmpty()) return;
        save(p, new Move(m.ready(), m.rests(), true));
        var names = Component.empty();
        for (int i = 0; i < all.size(); i++) names.append(i == 0 ? "" : ", ").append(name(all.get(i)));
        Notify.event(p, "creature", all.size() == 1 ? "apex_move.unlocked_one" : "apex_move.unlocked", names, Component.keybind("key.primordia.apex_move"));
        send(p);
    }

    /** An old save doesn't know how some of their apexes ended, and only they can say: they are asked once a visit, as long as one would teach a move. */
    private static void askOfOld(ServerPlayer p) {
        if (!unlocked(p) || !ASKED.get().add(p.getUUID())) return;
        Hunts h = Crowns.hunts(p);
        long old = h.dealt().stream().filter(l -> !h.befriended().contains(l) && !h.defeated().contains(l) && ApexMove.of(l, true) != null).count();
        if (old > 0) Notify.event(p, "creature", "apex_move.old", old, Component.keybind("key.primordia.apex_move"));
    }

    /** The Test menu's: every move of one kind, rested, whatever they had won before. */
    public static void teachAll(ServerPlayer p, boolean befriended) {
        Hunts had = Evolution.get(p).goals().hunts(), h = Hunts.NONE.withCrown(had.crown());
        for (ApexMove m : ApexMove.values()) if (m.helpful == befriended && !m.land.equals(ApexMovesPayload.NETHER)) h = h.withDealt(m.land, befriended);
        var d = Evolution.get(p);
        var n = d.goals().nether();
        Evolution.set(p, d.withGoals(d.goals().withNether(new dev.primordia.neoforge.stage.CreatureProgress.Goals.NetherLair(n.has(), n.x(), n.z(), true, befriended)).withHunts(h.withMove(new Move("", 0, true)))));
        send(p);
    }

    public static Component name(ApexMove m) { return Component.translatable("primordia.ui.apex_move." + m.id()); }

    /** Tells their game what they have won, what is ready and for how long it still rests. */
    public static void send(ServerPlayer p) {
        Hunts h = Crowns.hunts(p);
        ApexMove m = ready(p);
        Run r = RUNS.get().get(p.getUUID());
        var nether = Evolution.get(p).goals().nether();
        List<ApexMovesPayload.Won> won = new ArrayList<>();
        for (var l : dev.primordia.core.crown.Crown.Land.values()) if (h.dealt().contains(l.name()))
            won.add(new ApexMovesPayload.Won(l.name(), h.befriended().contains(l.name()) ? ApexMovesPayload.FRIEND : h.defeated().contains(l.name()) ? ApexMovesPayload.BEATEN : ApexMovesPayload.UNKNOWN));
        if (nether.dealt()) won.add(new ApexMovesPayload.Won(ApexMovesPayload.NETHER, nether.calmed() ? ApexMovesPayload.FRIEND : ApexMovesPayload.BEATEN));
        Net.send(p, new ApexMovesPayload(won, m == null ? -1 : m.ordinal(), unlocked(p), restLeft(p), r != null || HelpfulMoves.anchored(p) || Clamped.holds(p)));
    }

    // ---- asked for --------------------------------------------------------------------------------------------------

    static boolean refuse(ServerPlayer p, String why, Object... args) {
        Notify.bar(p, Notify.Tone.NOTE, "apex_move." + why, args);
        return false;
    }

    /** Whether an old save knows of an apex they won over, but not how, and saying so would teach a move. */
    public static boolean untold(ServerPlayer p) {
        Hunts h = Crowns.hunts(p);
        return h.dealt().stream().anyMatch(l -> !h.befriended().contains(l) && !h.defeated().contains(l) && ApexMove.of(l, true) != null);
    }

    /** Does the move that is ready, or says why not. True if it began. */
    public static boolean use(ServerPlayer p) {
        if (!Forms.isEvolved(p) || p.isSpectator() || !p.isAlive() || Forms.isDowned(p) || RUNS.get().containsKey(p.getUUID())) return false;
        ApexMove m = ready(p);
        if (m == null) return untold(p) ? refuse(p, "none_told", Component.keybind("key.primordia.apex_move")) : refuse(p, "none");
        if (!unlocked(p)) return refuse(p, "locked");
        if (!Stages.allows(p, StageRules.Feature.ACTIVE_ABILITIES) || p.isSleeping()) return false;
        if (p.isPassenger()) return refuse(p, "riding");
        if (dev.primordia.neoforge.mobpower.MobPowers.busy(p)) return refuse(p, "power_under_way");
        if ((m.staysOut() || Clamped.holds(p)) && fixed(p.level())) return refuse(p, "not_here", name(m));
        if (Clamped.holds(p)) return Clamped.drop(p);
        if (m == ApexMove.ANCHOR && HelpfulMoves.anchored(p)) return HelpfulMoves.haul(p);
        int left = restLeft(p);
        if (left > 0) return refuse(p, "rests", name(m), (left + 19) / 20);
        return m.helpful ? HelpfulMoves.use(p, m) : FightingMoves.use(p, m);
    }

    /** Ground nobody may change, or leave by a move. */
    public static boolean fixed(Level level) { return ArenaLevel.borrowed(level) || level instanceof FieldLevel || level.dimension() == Interiors.KEY; }

    /** Makes another of their moves the one that is ready. */
    public static boolean choose(ServerPlayer p, ApexMove m) {
        if (!earned(p).contains(m) || m == ready(p)) return false;
        if (RUNS.get().containsKey(p.getUUID()) || Clamped.holds(p)) return refuse(p, "under_way");
        if (!calm(p)) return refuse(p, "fighting", ApexMove.CALM / 20);
        if (HelpfulMoves.anchored(p)) HelpfulMoves.dropped(p);
        Move had = Evolution.get(p).goals().hunts().move();
        save(p, new Move(m.land, had.rests(), had.told()));
        Notify.bar(p, Notify.Tone.NEWS, "apex_move.chosen", name(m));
        send(p);
        return true;
    }

    /** An old save's apex, which nobody wrote down the end of: its player says once whether it was befriended or defeated. */
    public static void tell(ServerPlayer p, String land, boolean befriended) {
        var d = Evolution.get(p);
        Hunts h = Crowns.hunts(p), next = h.withWay(land, befriended);
        if (next.equals(h)) return;
        Evolution.set(p, d.withGoals(Evolution.get(p).goals().withHunts(next)));
        Crowns.send(p);
        send(p);
    }

    /** Whether no blow was given or taken lately. */
    public static boolean calm(ServerPlayer p) { return now(p) - BLOWS.get().getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) >= ApexMove.CALM; }

    // ---- while one is under way ---------------------------------------------------------------------------------------

    static void begin(Run r, int poseTicks) {
        RUNS.get().put(r.p.getUUID(), r);
        pose(r.p, r.move, poseTicks);
        send(r.p);
    }

    /** Their body makes the apex's own move, for everyone who sees it. */
    static void pose(ServerPlayer p, ApexMove m, int ticks) {
        var msg = new ApexMovePosePayload(p.getId(), m.ordinal(), ticks);
        Net.send(p, msg);
        Net.watching(p, msg);
    }

    /** Whether one is under way: no mob's power then ({@link dev.primordia.neoforge.mobpower.MobPowers}). */
    public static boolean busy(ServerPlayer p) { return RUNS.get().containsKey(p.getUUID()); }

    /** Once a tick (also called by tests, whose mock players don't tick). */
    public static void tick(ServerPlayer p) {
        HelpfulMoves.anchorTick(p);
        Clamped.tick(p);
        Run r = RUNS.get().get(p.getUUID());
        if (r == null) return;
        r.age++;
        if (p.isAlive() && !Forms.isDowned(p) && !p.isSpectator() && !p.isPassenger() && r.tick(p.serverLevel())) return;
        finish(r);
    }

    private static void finish(Run r) {
        RUNS.get().remove(r.p.getUUID());
        r.end();
        rest(r.p, r.move);
    }

    /** Ends whatever they were at, and it rests. */
    static void stop(ServerPlayer p) {
        Run r = RUNS.get().get(p.getUUID());
        if (r != null) finish(r);
        if (HelpfulMoves.anchored(p)) HelpfulMoves.dropped(p);
        Clamped.leave(p);
    }

    /** Sends a player along: their own game moves them, so it is told every tick. */
    static void drive(ServerPlayer p, double yaw, double speed) {
        double a = Math.toRadians(yaw);
        p.setDeltaMovement(-Math.sin(a) * speed, p.getDeltaMovement().y, Math.cos(a) * speed);
        p.hurtMarked = true;
    }

    static void brake(ServerPlayer p) {
        p.setDeltaMovement(p.getDeltaMovement().multiply(0.2, 1, 0.2));
        p.hurtMarked = true;
    }

    private static int shown;

    public static void show(ServerLevel level, ApexFx what, Vec3 at, double... v) { show(level, what, ApexShow.ground(level, at), at, v); }

    public static void show(ServerLevel level, ApexFx what, Dye dye, Vec3 at, double... v) { ApexFxPayload.show(level, what, dye, ++shown & 0xFFFF, at, v); }

    public static void cry(ServerPlayer p, SoundEvent s, float loud, float pitch) { p.level().playSound(null, p.getX(), p.getY(), p.getZ(), s, SoundSource.PLAYERS, loud, pitch); }

    private static void incoming(LivingIncomingDamageEvent e) {
        var s = e.getSource();
        if (s.getEntity() instanceof ServerPlayer by && RUNS.get().get(by.getUUID()) instanceof FightingMoves.Shell sh && !sh.bursts) {
            e.setCanceled(true); // shut in, nobody strikes
            return;
        }
        if (!(e.getEntity() instanceof ServerPlayer p) || s.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) return;
        boolean apex = s.getEntity() instanceof CreatureEntity c && c.isApex();
        Run r = RUNS.get().get(p.getUUID());
        if (r instanceof FightingMoves.Shell) {
            if (apex) e.setAmount(e.getAmount() * ApexMove.APEX_THROUGH_SHELL);
            else e.setCanceled(true);
        } else if (r instanceof FightingMoves.Roll && s.getEntity() != null && !apex) e.setAmount(e.getAmount() * ApexMove.ROLL_TAKES);
    }

    // ---- whom they strike -----------------------------------------------------------------------------------------------

    /**
     * Whom a fighting move may touch: the wild, monsters, and whoever is a rival's. Never a player, nor anything that belongs to one or
     * to a town: there is no fight yet that two tribes declare on each other. {@code wide} also leaves alone whoever only stands about
     * and never asked for it: folk, farm animals, and the people of a rival who is won.
     */
    public static boolean foe(ServerPlayer p, LivingEntity e, boolean wide) {
        if (e == p || !e.isAlive() || e.isSpectator() || !e.isAttackable() || e instanceof Player) return false;
        boolean after = e instanceof Mob m && m.getTarget() == p;
        if (e instanceof CreatureEntity c) {
            if (c.isOwnedBy(p) || dev.primordia.neoforge.ownership.Ownership.allied(c, p)) return false;
            if (Sieges.fightable(p.server, c, p)) return true;
            if (RivalCamps.isRivals(c) || RivalRaids.isRaider(c))
                return after || RivalCamps.rivalOf(c).flatMap(id -> RivalSavedData.get(p.server).get(id)).filter(r -> r.won()).isEmpty();
            return !c.isTame() && c.groupOwner().isEmpty();
        }
        if (e instanceof OwnableEntity o && o.getOwnerUUID() != null) return false;
        return !wide || after || !(e instanceof Animal || e instanceof AbstractVillager);
    }

    /** A rival chief, an alpha, a giant or an apex, or another mod's or the game's own boss: no move throws one about. */
    public static boolean great(LivingEntity e) {
        return Stuns.boss(e) || e instanceof CreatureEntity c && (c.isAlpha() || RivalCamps.isChief(c)) || e.getType().is(Tags.EntityTypes.BOSSES);
    }

    /** One that doesn't move from its spot for anybody. */
    public static boolean rooted(LivingEntity e) { return e instanceof CreatureEntity c && (c.isGiant() || c.isApex()) || e.getType().is(Tags.EntityTypes.BOSSES); }

    public static boolean hit(ServerPlayer p, LivingEntity e, float damage) {
        e.invulnerableTime = 0;
        return e.hurt(new WeaponBlows.ByOtherMeans(p.damageSources().playerAttack(p)), damage);
    }

    /** What this move does to this one: so many of their plain blows, weapon and all, and to an apex the least it does. */
    static float blow(ServerPlayer p, LivingEntity e, float least, double times) {
        double plain = p.getAttributeValue(net.minecraft.world.entity.ai.attributes.Attributes.ATTACK_DAMAGE) * WeaponBlows.might(p);
        return ApexMove.blow(least, times, plain, e instanceof CreatureEntity c && c.isApex());
    }

    /** A move's blow, which its player feels land: their screen kicks and dust bursts from whoever it struck. */
    static boolean land(ServerPlayer p, LivingEntity e, float damage) {
        if (!hit(p, e, damage)) return false;
        Net.send(p, dev.primordia.neoforge.network.CombatFeedbackPayload.shake(ApexMove.LANDS_SHAKE));
        show(p.serverLevel(), ApexFx.BURST, e.position(), Math.clamp(e.getBbWidth(), 0.8, 2));
        return true;
    }

    /** Fills a share of a greater foe's stagger bar. */
    static void shake(LivingEntity e) {
        if (e instanceof CreatureEntity c && c.staggers()) c.addStagger(c.staggerCapacity() * (c.isApex() ? ApexMove.APEX_STAGGER : ApexMove.GREAT_STAGGER));
    }

    /** Whether a move may hold, pull, throw or knock this one down now. If so, no other may for a while. */
    public static boolean control(LivingEntity e) {
        long now = WorldClock.now(e.getServer());
        SPARED.get().values().removeIf(until -> until <= now);
        if (snared(e)) return false; // a Pit Snare has it, or something like it
        return SPARED.get().putIfAbsent(e.getUUID(), now + ApexMove.SPARED) == null;
    }

    /** How slow whoever a snare holds is. */
    private static final int SNARED = 6;

    private static boolean snared(LivingEntity e) {
        var slowed = e.getEffect(MobEffects.MOVEMENT_SLOWDOWN);
        return slowed != null && slowed.getAmplifier() >= SNARED;
    }

    /** What {@link #control} would say, without taking hold. */
    public static boolean controllable(LivingEntity e) { return !snared(e) && !handled(e); }

    /** Whether a move had hold of it lately: a snare then doesn't. */
    public static boolean handled(LivingEntity e) { return SPARED.get().getOrDefault(e.getUUID(), 0L) > WorldClock.now(e.getServer()); }

    /** It lies there, or stands there spent, for so long. */
    public static void down(LivingEntity e, int ticks) {
        if (e instanceof CreatureEntity c) c.knockDown(ticks);
        else e.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, ticks, 9, false, false));
    }

    /** Takes it so far in so many ticks, as far as nothing is in the way. */
    static void carry(LivingEntity e, Vec3 way, int ticks) { CARRIED.get().add(new Carried(e, way.scale(1.0 / ticks), new int[]{ticks})); }

    private static void carry(MinecraftServer server) {
        CARRIED.get().removeIf(c -> {
            if (!c.who.isAlive() || c.left[0]-- <= 0) return true;
            c.who.setDeltaMovement(Vec3.ZERO);
            c.who.move(MoverType.SELF, c.step);
            c.who.fallDistance = 0;
            return false;
        });
    }

    // ---- tests ------------------------------------------------------------------------------------------------------------

    public static boolean forTestsBusy(ServerPlayer p) { return RUNS.get().containsKey(p.getUUID()); }

    public static void forTestsCarry(MinecraftServer server) { carry(server); }

    public static void forTestsRested(ServerPlayer p) { save(p, new Move(Evolution.get(p).goals().hunts().move().ready(), 0, true)); }

    public static void forTestsReset(ServerPlayer p) {
        stop(p);
        BLOWS.get().remove(p.getUUID());
        SPARED.get().clear();
        CARRIED.get().clear();
        save(p, Move.NONE);
    }
}
