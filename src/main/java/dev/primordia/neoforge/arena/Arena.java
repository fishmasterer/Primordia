package dev.primordia.neoforge.arena;

import dev.primordia.core.arena.ArenaLand;
import dev.primordia.core.arena.ArenaPlan;
import dev.primordia.core.crown.ArenaRules;
import dev.primordia.core.genome.Genome;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.Util;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** One challenge in an arena of its own (docs/crowns.md). {@link Arenas} runs it; {@link ArenaHandler} sees it. */
public final class Arena {
    public enum Phase { MAKING, LOADING, READY, FIGHT, OVER }

    final UUID id = UUID.randomUUID();
    final ArenaLand land;
    final CompletableFuture<ArenaChunks.Ground> making;
    final ArenaHandler handler;
    /** Everyone in it, those still to arrive too, and the companions each brings. */
    final Map<UUID, List<UUID>> players = new LinkedHashMap<>();
    final Set<UUID> arrived = new HashSet<>();
    /** Each one's place in the row they start in. */
    final Map<UUID, Integer> places = new HashMap<>();
    final Map<UUID, Integer> outside = new HashMap<>();
    /** Those who have been told what the curtain at the edge is, since they last came near it. */
    final Set<UUID> toldEdge = new HashSet<>();
    /** How often each was downed. */
    final Map<UUID, Integer> downed = new HashMap<>();
    /** Those who wore armour or used a weapon in this fight. */
    final Set<UUID> geared = new HashSet<>();
    /** The potion effects each left at the door. They get them back on the way out. */
    final Map<UUID, List<net.minecraft.world.effect.MobEffectInstance>> atTheDoor = new HashMap<>();
    final long asked = Util.getMillis();
    Phase phase = Phase.MAKING;
    @Nullable ArenaWorld.Spot spot;
    @Nullable ArenaPlan plan;
    /** Ticks since the phase began. */
    int ticks;
    /** How many came. It stays when somebody leaves. */
    int group;
    boolean started;
    /** One from the Test menu ({@link TestFights}): it counts for nothing, and nobody loses anything by it. */
    boolean test;
    /** In a test: whoever brings fewer companions than they may gets some for the fight. */
    boolean lends;
    /** In a test: what each had when they came. */
    final Map<UUID, TestKept> kept = new HashMap<>();
    /** What they came to do, or null when they only look round. */
    @Nullable Challenges.Challenge challenge;
    /** The harm each player and their pack did it. */
    final Map<UUID, Double> harm = new HashMap<>();
    @Nullable CreatureEntity apex;
    /** They came to befriend it. A blow of theirs turns it into a fight. */
    boolean befriending;
    /** How far that has come, or null for a fight. */
    @Nullable Trial trial;
    private int blindUntil;
    /** How much of the apex's health the arena's things have taken. */
    private double byThings;

    Arena(ArenaLand land, CompletableFuture<ArenaChunks.Ground> making, ArenaHandler handler) {
        this.land = land;
        this.making = making;
        this.handler = handler;
    }

    void to(Phase next) {
        phase = next;
        ticks = 0;
    }

    int middle() {
        return ArenaRules.middle(spot.slot());
    }

    ChunkPos centre() {
        return new ChunkPos(middle() >> 4, 0);
    }

    // ---- what a handler works with --------------------------------------------------------------------------------

    public ArenaLand land() { return land; }

    /** Whether this is a test, which counts for nothing. */
    public boolean test() { return test; }

    public ArenaPlan plan() { return plan; }

    public ServerLevel level() { return spot.level(); }

    /** What runs its things, for tests. */
    public ArenaHandler handler() { return handler; }

    /** Ticks since the fight began; 0 before. */
    public int time() { return phase == Phase.FIGHT ? ticks : 0; }

    /** Whether they have come to befriend the apex, and nobody has struck it yet. */
    public boolean befriending() { return befriending; }

    /** How many players came. A smaller group finds some things spent ({@code ArenaThing.ready}); it stays when somebody leaves. */
    public int group() { return group; }

    /** Where a block of the plan is in the world. */
    public BlockPos at(int x, int y, int z) { return new BlockPos(middle() + x, ArenaRules.FLOOR + y, z); }

    /** Where a spot of the plan is in the world. */
    public Vec3 at(double x, double y, double z) { return new Vec3(middle() + x, ArenaRules.FLOOR + y, z); }

    /** A place in the world as the plan counts it. */
    public Vec3 inPlan(Vec3 world) { return world.subtract(middle(), ArenaRules.FLOOR, 0); }

    public BlockPos inPlan(BlockPos world) { return world.offset(-middle(), -ArenaRules.FLOOR, 0); }

    /** Whether a place in the world is one of this arena's. */
    public boolean holds(BlockPos world) { return ArenaRules.slot(world.getX(), world.getZ()) == spot.slot(); }

    /** Changes a block. Nothing beside it takes notice: water doesn't flow, and sand doesn't fall. False if it couldn't be. */
    public boolean change(BlockPos at, BlockState state) {
        return holds(at) && spot.level().change(at, state);
    }

    /** The same, by its name as the plan writes it. */
    public boolean change(BlockPos at, String block) {
        return change(at, ArenaChunks.state(block));
    }

    /** Puts something in: a falling block, a cloud, a swarm. It goes with the arena. */
    public boolean place(Entity e) {
        return holds(e.blockPosition()) && spot.level().place(e);
    }

    /** The players who are there now. */
    public List<ServerPlayer> players() {
        List<ServerPlayer> out = new ArrayList<>();
        for (UUID id : arrived) if (spot.level().getPlayerByUUID(id) instanceof ServerPlayer p) out.add(p);
        return out;
    }

    /** The companions who are there now, of everyone. */
    public List<CreatureEntity> packs() {
        List<CreatureEntity> out = new ArrayList<>();
        for (ServerPlayer p : players()) out.addAll(ArenaPacks.here(p, spot.level()));
        return out;
    }

    /** The apex, or null while there is none. */
    @Nullable
    public CreatureEntity apex() { return apex != null && apex.isAlive() ? apex : null; }

    /** Whether a creature of the challenge is charging, and would run into what stands in its way. */
    public boolean charging(CreatureEntity c) { return c.isCharging(); }

    /** The apex loses sight of everyone, and goes for nobody for so many ticks, unless somebody hits it. */
    public void apexLoses(int ticks) {
        blindUntil = Math.max(blindUntil, time() + ticks);
        if (apex() != null) apex.setTarget(null);
    }

    /** How hard the land's apex is, or null when they only look round. */
    @Nullable
    public dev.primordia.core.crown.Crown.Step step() {
        return challenge == null ? null : dev.primordia.core.crown.Crown.Land.valueOf(challenge.land().name()).step;
    }

    /** The trial of those who came to befriend the apex, while it goes on. */
    @Nullable
    public Trial trial() { return befriending ? trial : null; }

    /** Whether the apex would see anybody now. */
    public boolean apexSees() { return time() >= blindUntil; }

    /** The apex goes under the ground, or comes up. */
    public void dug(boolean under) { handler.dug(this, under); }

    /** Whether nothing that digs comes through the ground at a place in the world. */
    public boolean floored(Vec3 at) { return handler.floored(this, at); }

    /** Whether the apex is under the ground now. */
    public boolean apexBuried() { return apex() != null && apex.brain().kit().buried(); }

    /** The apex slams the ground, which is felt as far as {@code reach}. */
    public void slammed(Vec3 at, double reach) { if (phase == Phase.FIGHT) handler.slammed(this, at, reach); }

    /** The apex roars, which is heard as far as {@code reach}. */
    public void roared(Vec3 at, double reach) { if (phase == Phase.FIGHT) handler.roared(this, at, reach); }

    /** Fire comes down somewhere. */
    public void burned(Vec3 at) { if (phase == Phase.FIGHT) handler.burned(this, at); }

    /** Whether a player may befriend the apex: Allied with a species of its land when they came. */
    public boolean trusts(ServerPlayer p) { return challenge != null && challenge.allied().contains(p.getUUID()); }

    /** The species of the land its lair is in. */
    public List<Genome> kin() { return challenge == null ? List.of() : challenge.kin(); }

    /**
     * One of the arena's things hurts the apex. It does nothing while the apex is being befriended.
     *
     * @param share how much, as a share of the health it would have against one player alone; about 0.08 is usual
     * @param by    who set the thing off, a player or a companion: the blow counts as theirs. Null for nobody
     * @return what it did, in health. All things together take only {@link ArenaRules#THINGS_CAP} of it in one challenge
     */
    public double hurtApex(double share, @Nullable LivingEntity by) {
        CreatureEntity a = apex();
        if (a == null || phase != Phase.FIGHT || befriending) return 0;
        double blow = ArenaRules.things(share * soloHealth(), byThings, a.getMaxHealth());
        if (blow <= 0) return 0;
        float before = a.getHealth();
        var from = new FromThing(a, by);
        a.invulnerableTime = 0;
        a.hurt(from, (float) blow);
        double did = Math.max(0, before - a.getHealth());
        byThings += did;
        return did;
    }

    /** What all of the arena's things have done to the apex so far, in health. */
    public double thingsDid() { return byThings; }

    /**
     * A blow from one of the arena's things: theirs who set it off, but from nowhere. A falling stone doesn't heed which side they stand on
     * or whether the apex could get to them, and is not dodged.
     */
    public static final class FromThing extends DamageSource {
        FromThing(CreatureEntity apex, @Nullable LivingEntity by) { super(apex.damageSources().generic().typeHolder(), null, by); }
    }

    /** The apex can do nothing for so many ticks, and lies open. Nothing while it is being befriended. */
    public void dazeApex(int ticks) {
        CreatureEntity a = apex();
        if (a != null && phase == Phase.FIGHT && !befriending) a.stunned(ticks);
    }

    /** The apex gets some health back, as a share of what it would have against one player. */
    public void healApex(double share) {
        CreatureEntity a = apex();
        if (a != null && phase == Phase.FIGHT) a.heal((float) (share * soloHealth()));
    }

    /** The health the apex would have against one player. */
    private double soloHealth() { return apex.getMaxHealth() / ArenaRules.health(group); }
}
