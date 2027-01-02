package dev.primordia.neoforge.civ.field;

import dev.primordia.core.anim.BodyFit;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.anim.FightMoves;
import dev.primordia.core.anim.SquadMarks;
import dev.primordia.core.battle.Army;
import dev.primordia.core.battle.Battle;
import dev.primordia.core.battle.Blows;
import dev.primordia.core.battle.Fighter;
import dev.primordia.core.battle.Ground;
import dev.primordia.core.battle.Group;
import dev.primordia.core.battle.Hour;
import dev.primordia.core.battle.Impact;
import dev.primordia.core.battle.Lessons;
import dev.primordia.core.battle.Order;
import dev.primordia.core.battle.Shape;
import dev.primordia.core.battle.Side;
import dev.primordia.core.battle.Skill;
import dev.primordia.core.battle.Works;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.SquadTuning;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.companion.EvadeRules;
import dev.primordia.core.companion.MoveRules.HitKind;
import dev.primordia.core.companion.MoveRules.Kind;
import dev.primordia.core.companion.MoveRules.Phase;
import dev.primordia.core.companion.WeaponRules;
import dev.primordia.core.field.FieldCommand;
import dev.primordia.core.field.FieldFeed;
import dev.primordia.core.field.FieldMap;
import dev.primordia.core.field.FieldPlaces;
import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.field.FieldRules;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.FieldSize;
import dev.primordia.core.field.FieldTally;
import dev.primordia.core.field.FieldWork;
import dev.primordia.core.field.GroupMood;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.ownership.Owner;
import dev.primordia.core.skill.Boon;
import dev.primordia.core.skill.Talent;
import dev.primordia.core.skill.TechniqueRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.hero.HeroFights;
import dev.primordia.neoforge.civ.war.Armies.Outcome;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Captured;
import dev.primordia.neoforge.data.PartDataLoader;
import dev.primordia.neoforge.entity.BattleBodies;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.entity.Stuns;
import dev.primordia.neoforge.form.Evade;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.form.OwnHands;
import dev.primordia.neoforge.network.BlowPayload;
import dev.primordia.neoforge.network.FieldBlowPayload;
import dev.primordia.neoforge.network.FieldFeedPayload;
import dev.primordia.neoforge.network.FieldGroupsPayload;
import dev.primordia.neoforge.network.FieldMapPayload;
import dev.primordia.neoforge.network.FieldNewsPayload;
import dev.primordia.neoforge.network.FieldOrderPayload;
import dev.primordia.neoforge.network.FieldSidesPayload;
import dev.primordia.neoforge.network.FieldTallyPayload;
import dev.primordia.neoforge.network.HandsPayloads;
import dev.primordia.neoforge.network.Net;
import dev.primordia.neoforge.skill.ClawTechniques;
import dev.primordia.neoforge.skill.PartySkills;
import dev.primordia.neoforge.skill.Techniques;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.tribe.ThrownSpear;
import dev.primordia.neoforge.util.Notify;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.control.MoveControl;
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The bodies of a battle. {@link Battle} decides what everyone wants; this makes a creature for each fighter, tells the battle where
 * they really are, walks them where they want to go, and has them strike and shoot. Players fight for themselves, and the groups each came with follow their orders. The first on a side has the say over the horn and the plan.
 * Everything that hurts goes through the game's own damage, and the battle is told of what was really lost.
 */
final class FieldBattle {
    /** Ticks between writing down what squads have learnt. */
    private static final int WRITTEN = 200;
    /** Creatures made a tick, so that an army forming up is no jolt. */
    private static final int PLACED = 4;
    /** Ticks between shots, and how long a charge or the spikes that stop one keep somebody down. */
    private static final int SHOT = 60, KNOCKED = 30, STOPPED = 20;
    /** Ticks before a blow lands on a player at which the head glints, and how long a bite is seen. */
    private static final int GLINT = 6, BITE = 4;
    /** Ticks a shot is drawn back for before it flies: it is seen coming, and they shoot no less often for it. */
    private static final int DRAW = 10;
    /** Orders one player may give in a second. */
    private static final int MOST_ORDERS = 10;
    /** How much higher or lower somebody can stand and still be struck. */
    private static final double UP = 2.5;

    private final FieldLevel level;
    private final FieldPlan plan;
    private final int middle;
    private final Battle battle;
    private final Map<FieldSide, Army> armies = new HashMap<>();
    private final Map<Army, FieldForce> forces = new HashMap<>();
    /** What whoever leads an army and the heroes with them give its troops, as it was when the battle began: harder blows, and less taken. */
    private record Taught(double blows, double hold) {}
    private final Map<FieldForce.Unit, Taught> taught = new java.util.IdentityHashMap<>();
    private final Map<Army, Owner> owners = new HashMap<>();
    private final Map<UUID, Fighter> fighters = new HashMap<>();
    private final Map<Fighter, LivingEntity> bodies = new HashMap<>();
    /** Everyone who is to have a creature, in the order they are made. */
    private final List<Fighter> troops = new ArrayList<>();
    /** What each of them is in their army. */
    private final Map<Fighter, Soldier> soldiers = new HashMap<>();
    /** What each squad has learnt that isn't written down yet. */
    private final Map<UUID, Double> lessons = new HashMap<>();
    private final Map<Fighter, Integer> ready = new HashMap<>();
    /** What each is seen doing, and until when its bite is. */
    private final Map<Fighter, Phase> shown = new HashMap<>();
    /** The side each was last shown to guard. */
    private final Map<Fighter, Side> guards = new HashMap<>();
    /** When the shot each is drawing back for flies, and until when each is seen to take a blow on its guard. */
    private final Map<Fighter, Integer> drawn = new HashMap<>(), jolted = new HashMap<>();
    private final Map<Fighter, Integer> bites = new HashMap<>();
    private final RandomSource luck = RandomSource.create();
    /** Those who wait for a place on the field, how many of each side stood there first, and the groups and bodies of the units that have come. */
    private final Map<FieldForce.Unit, Integer> waiting = new java.util.IdentityHashMap<>();
    private final Map<Army, Integer> began = new HashMap<>();
    private final Map<FieldForce.Unit, Group> groups = new java.util.IdentityHashMap<>();
    private final Map<FieldForce.Unit, Battle.Body> built = new java.util.IdentityHashMap<>();
    private int placed;
    private boolean fighting, settled;
    /** Which player's a group is, where it came with one. */
    private final Map<Group, UUID> whose = new HashMap<>();
    /** What the troops of each player's who stood on the field are worth, those who came later too. */
    private final Map<UUID, Double> stood = new HashMap<>();
    /** The parties of the lords who fight beside players, each known by its id as a player is by theirs. */
    private final Set<UUID> lords = new HashSet<>();
    /** What the players are called, those who have left too. */
    private final Map<UUID, String> names = new HashMap<>();
    /** The tier of each foe a player brought down with their own blows. */
    private final Map<UUID, List<Integer>> byHand = new HashMap<>();
    /** The sides a player leads. */
    private final Set<Army> led = new HashSet<>();

    /** One of a unit, or with {@code hero} somebody with a name who fights among it. */
    /** The cloth and banner of a hero, whatever their town's colour: gold, so that they are found among its troops. */
    static final int NAMED = 0xFFC83C;

    private record Soldier(FieldForce.Unit unit, @Nullable FieldForce.Lead hero) {
        Soldier(FieldForce.Unit unit) {
            this(unit, null);
        }
    }

    /**
     * @param leaders the players of each side, the one who has the say first, for the sides that have any
     * @param seed    the dice: a battle drawn up anew because a friend came is the same one
     * @param met     where at home the two sides met: a people fights best near where it lives
     * @param places  how many troops, of both sides together, may stand on the field at once
     */
    FieldBattle(FieldLevel level, FieldPlan plan, int middle, FieldSize size, Ground ground, Map<FieldSide, FieldForce> sides, Map<FieldSide, List<ServerPlayer>> leaders, int places, long seed, Vec3 met) {
        this.level = level;
        this.plan = plan;
        this.middle = middle;
        sounds = new FieldSounds(level);
        battle = new Battle(ground, size, seed);
        crossings = new Crossings(level, battle, this::top);
        boolean first = true;
        List<FieldForce> two = java.util.Arrays.stream(FieldSide.values()).map(sides::get).filter(java.util.Objects::nonNull).toList();
        int[] stand = two.size() == 2 ? FieldPlaces.sides(two.get(0).count(), two.get(1).count(), places) : two.stream().mapToInt(FieldForce::count).toArray();
        for (FieldSide side : FieldSide.values()) {
            FieldForce force = sides.get(side);
            if (force == null) continue;
            int here = stand[two.indexOf(force)];
            Army army = battle.army(side, first, force.nature());
            first = false;
            armies.put(side, army);
            forces.put(army, force);
            for (FieldLedger.Own own : force.owns()) {
                Taught t = new Taught(PartySkills.gift(level.getServer(), own.party(), Boon.BLOWS), PartySkills.gift(level.getServer(), own.party(), Boon.HOLD));
                for (FieldForce.Unit u : force.units()) if (own.has(u.squad())) taught.put(u, t);
            }
            owners.put(army, Owner.settlement(UUID.randomUUID()));
            for (FieldForce.Unit u : force.units()) {
                CreatureEntity one = create(army, new Soldier(u)); // only to measure
                built.put(u, FightBodies.body(one, Armies.madeHere(one) ? u.troop() : null).as(force.breed(level.getServer(), u, one.genome().orElse(force.body()))));
                Armies.forget(one);
                waiting.put(u, u.count());
            }
            began.put(army, here);
            enter(army, here, false);
            // Whoever has a name is there from the first, among a unit that is, and is none of its number.
            List<FieldForce.Unit> there = force.units().stream().filter(groups::containsKey).toList();
            Set<FieldForce.Unit> withHero = new HashSet<>();
            for (FieldForce.Lead h : force.heroes()) {
                FieldForce.Unit u = FieldForce.among(h, there, withHero);
                if (u == null && FieldForce.among(h, force.units(), withHero) != null) u = there.stream().max(java.util.Comparator.comparingInt(FieldForce.Unit::count)).orElse(null); // theirs all wait
                if (u == null) continue;
                withHero.add(u);
                CreatureEntity one = create(army, new Soldier(u, h)); // only to measure
                Fighter f = battle.hero(groups.get(u), u.troop(), h.tier(), FightBodies.body(one, null).as(built.get(u).breed()));
                f.grounded = Crossings.grounded(one, u.troop().role());
                Armies.forget(one);
                troops.add(f);
                soldiers.put(f, new Soldier(u, h));
            }
            // Most of a side have to be near where they live for it to fight as at home.
            if (force.units().stream().filter(u -> force.home(level.getServer(), u).filter(x -> x.near(met.x, met.z)).isPresent()).mapToInt(FieldForce.Unit::count).sum() * 2 > force.count()) battle.atHome(army);
            for (FieldForce.Unit u : there) battle.hearten(groups.get(u), force.nerve(level.getServer(), u));
            for (ServerPlayer leader : leaders.getOrDefault(side, List.of())) {
                led.add(army);
                Fighter f = battle.leader(army, new Battle.Body(leader.getMaxHealth(), leader.getAttributeValue(Attributes.ATTACK_DAMAGE), 0.2, 2.5, leader.getBbWidth()));
                f.played = true;
                Forms.genome(leader).ifPresent(g -> {
                    f.bulk = FightBodies.bulk(g);
                    f.breed = dev.primordia.core.battle.Breed.of(g, dev.primordia.core.dwell.Dwelling.LAND, g, PartDataLoader.INSTANCE);
                });
                names.put(leader.getUUID(), leader.getGameProfile().getName());
                fighters.put(leader.getUUID(), f);
                bodies.put(f, leader);
            }
        }
        for (FieldForce force : forces.values()) for (FieldForce.Unit u : force.units()) readyBefore.put(u, force.ready(level.getServer(), u));
        sky();
        battle.deploy();
    }

    // ---- places and reserves -------------------------------------------------------------------------------------

    /** How many of an army have no place on the field yet. */
    int waits(Army a) {
        return forces.get(a).units().stream().mapToInt(u -> waiting.getOrDefault(u, 0)).sum();
    }

    /** So many of those who wait take their places, the best first: beside others of their unit, or as a group of their own. */
    private void enter(Army army, int places, boolean late) {
        List<FieldForce.Unit> units = forces.get(army).units();
        int[] come = FieldPlaces.first(units.stream().mapToInt(u -> u.troop().tier()).toArray(), units.stream().mapToInt(u -> waiting.getOrDefault(u, 0)).toArray(), places);
        for (int i = 0; i < come.length; i++) {
            FieldForce.Unit u = units.get(i);
            if (come[i] == 0) continue;
            waiting.merge(u, -come[i], Integer::sum);
            Group g = groups.get(u);
            List<Fighter> who;
            if (g == null) {
                g = battle.group(army, u.troop(), come[i], built.get(u), u.captain());
                if (late) battle.hearten(g, forces.get(army).nerve(level.getServer(), u));
                groups.put(u, g);
                UUID player = forces.get(army).whose(u);
                if (player != null) whose.put(g, player);
                String lord = player == null ? "" : forces.get(army).lord(level.getServer(), u);
                if (!lord.isEmpty()) { // a lord's own beside players: nobody's to order, and theirs in the telling
                    names.putIfAbsent(player, lord);
                    lords.add(player);
                }
                who = List.copyOf(g.members());
            } else who = battle.join(g, u.troop(), come[i], built.get(u));
            if (whose.containsKey(g)) stood.merge(whose.get(g), come[i] * Squad.Rank.at(u.troop().tier()).strength(), Double::sum);
            for (Fighter f : who) {
                troops.add(f);
                soldiers.put(f, new Soldier(u));
            }
        }
        army.reserve(waits(army));
    }

    /** Whoever still waits comes in once half of those a side began with have fallen or left. */
    private void waves() {
        for (Army a : battle.armies()) {
            int up = 0;
            for (Fighter f : a.fighters()) if (f.up() && !f.leader() && soldiers.get(f).hero() == null) up++;
            int wave = FieldPlaces.wave(began.get(a), up, waits(a));
            if (wave > 0) enter(a, wave, true);
        }
    }

    // ---- making them ------------------------------------------------------------------------------------------

    private CreatureEntity create(Army army, Soldier s) {
        FieldForce force = forces.get(army);
        boolean leads = s.hero() != null && s.hero().leads() != null; // a lord or ruler: one of their own people, in their own cloak
        CreatureEntity c = s.hero() != null && !leads ? HeroFights.copy(level, owners.get(army).id(), s.hero()).orElse(null) : force.made(level, s.unit()).orElse(null);
        if (c == null) {
            c = Primordia.CREATURE.get().create(level);
            c.setGroupOwner(owners.get(army));
            c.setGenome(force.body());
            Armies.ownHealth(c);
        }
        if (leads) force.dress(level.getServer(), s.hero(), c);
        return c;
    }

    /** Whether everyone stands on the field. */
    boolean placed() {
        return placed == troops.size();
    }

    /** Makes the next few. True once everyone stands on the field. */
    boolean place() {
        for (int i = 0; i < PLACED && placed < troops.size(); i++) place(troops.get(placed++));
        return placed == troops.size();
    }

    private void place(Fighter f) {
        Soldier s = soldiers.get(f);
        CreatureEntity c = create(f.army, s);
        Group g = f.group();
        boolean hero = s.hero() != null && s.hero().leads() == null;
        c.setSquadMarks(SquadMarks.of(hero ? NAMED : forces.get(f.army).colour(), g.members().getFirst() == f || s.hero() != null, s.unit().troop()));
        if (s.hero() != null && c.hasCustomName()) c.setCustomNameVisible(true); // whoever has a name is found by it
        var health = c.getAttribute(Attributes.MAX_HEALTH);
        health.setBaseValue(health.getBaseValue() * f.whole / health.getValue());
        if (f.breed.swims()) c.getAttribute(Attributes.WATER_MOVEMENT_EFFICIENCY).setBaseValue(1); // it walks the bed of a ford as it does land
        c.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(0.8); // or a line would be pushed apart by the first blows
        c.setHealth(c.getMaxHealth());
        c.setPersistenceRequired();
        c.enterBattle(f.tier, forces.get(f.army).healer(level.getServer(), s.unit()), true);
        c.setNoAi(false); // whatever stood still at home
        float turn = turn(f.faceX, f.faceZ);
        c.moveTo(middle + f.x, top(f.x, f.z), f.z, turn, 0);
        c.yBodyRot = c.yHeadRot = turn;
        c.joinCrowd(); // a crowd's light shoving, and none of a creature's own goals
        c.goals().removeAllGoals(goal -> true);
        if (!f.has(Troop.Trait.SWIMS)) c.goals().addGoal(1, new FloatGoal(c)); // those lie on the bed of a river
        c.setMoveControl(new Legs(c, f));
        fighters.put(c.getUUID(), f);
        bodies.put(f, c);
        if (!level.place(c)) {
            fighters.remove(c.getUUID());
            bodies.remove(f);
            battle.fell(f, true);
        }
    }

    private double top(double x, double z) {
        return Math.max(plan.ground(Mth.floor(x), Mth.floor(z)), FieldPlan.WATER) + 1;
    }

    private static float turn(double x, double z) {
        return (float) Math.toDegrees(Math.atan2(-x, z));
    }

    /** The hour and the weather as they are now: dusk may fall on them, or rain. */
    private void sky() {
        battle.hour(Hour.at(level.getDayTime()));
        battle.rains(level.isRaining() && level.getBiome(net.minecraft.core.BlockPos.containing(middle, top(0, 0), 0)).value().hasPrecipitation());
    }

    // ---- each tick --------------------------------------------------------------------------------------------

    /** The horn has sounded, with these laid. */
    void begin(List<FieldWork> laid) {
        while (!place());
        laid.forEach(battle::lay);
        fighting = true;
    }

    void tick() {
        for (var e : bodies.entrySet()) see(e.getKey(), e.getValue());
        if (battle.now() % 20 == 0) sky();
        battle.tick();
        for (Fighter f : troops) if (f.staked > 0) staked(f);
        sounds.tick();
        voices();
        if (battle.now() % FieldPlaces.LOOK == 0 && !battle.over()) waves();
        place(); // a wave comes a few at a time, as the armies did
        for (Fighter f : troops) if (f.away() && bodies.get(f) instanceof CreatureEntity c && !c.isRemoved()) c.discard(); // it got off the field
        if (battle.now() % WRITTEN == 0) writeDown();
        if (battle.now() % 10 == 0) for (Group g : List.copyOf(charging)) {
            if (g.count() == 0) charging.remove(g);
            else if (g.order().target() == null || g.order().target().count() == 0) send(g, g.order().kind(), null);
        }
        if (battle.over()) return;
        hands();
        int from = luck.nextInt(troops.size()); // nobody always strikes first
        for (int i = 0; i < troops.size(); i++) act(troops.get((from + i) % troops.size()));
    }

    // ---- defences ---------------------------------------------------------------------------------------------------

    /** What a side that no player leads lays before the horn. */
    List<FieldWork> chosen(FieldSide side) {
        Army a = armies.get(side);
        return a == null || led.contains(a) ? List.of() : Works.choose(a);
    }

    /** Those that have broken since this was last asked. */
    List<FieldWork> broken() {
        return battle.brokenWorks();
    }

    /** Chargers whom stakes have stopped so far. */
    private int stopped;

    int forTestsStopped() {
        return stopped;
    }

    /** A charger has run onto stakes. */
    private void staked(Fighter f) {
        if (!f.up() || !(bodies.get(f) instanceof CreatureEntity c) || !c.isAlive()) return;
        stopped++;
        down(f, c, battle.now() + STOPPED);
        c.setDeltaMovement(0, c.getDeltaMovement().y, 0);
        c.invulnerableTime = 0;
        c.hurt(level.damageSources().generic(), (float) (f.staked * f.whole));
        level.playSound(null, c.getX(), c.getY(), c.getZ(), SoundEvents.WOOD_BREAK, SoundSource.HOSTILE, 1.2f, 0.7f);
        level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, FieldDefences.STAKES.get().defaultBlockState()), c.getX(), c.getY() + 0.6, c.getZ(), 14, 0.4, 0.3, 0.4, 0.05);
    }

    // ---- what is heard --------------------------------------------------------------------------------------------

    /** Ticks a broken army's blow is slowed for, and ticks between two roars of one group. */
    private static final int SLOWED = 21, ROARS = 320;
    /** Captains who answer one order, and ticks between two answers: the wheel that turns their shape can be quick. */
    private static final int ANSWERS = 3, ANSWERED = 10;
    private final FieldSounds sounds;
    private final Crossings crossings;
    /** What each group was last seen doing, and when it last roared. */
    private final Map<Group, Order.Kind> doing = new HashMap<>();
    private final Map<Group, Integer> roared = new HashMap<>();
    private final Set<Army> brokeUp = new HashSet<>();
    private long answered;

    /** Sounds a player's own horn and the enemy's. */
    void horns(ServerPlayer p) {
        Fighter f = fighters.get(p.getUUID());
        for (Army a : battle.armies()) if (f != null && a != f.army) sounds.horns(p, middle(a));
    }

    /** A group sent at the enemy roars, on either side, and an army that breaks is heard and seen to. */
    private void voices() {
        if (battle.now() % 5 == 0) for (Army a : battle.armies()) for (Group g : a.groups()) {
            Order.Kind is = g.count() == 0 || g.order() == null ? null : g.order().kind();
            if (doing.put(g, is) == is || is != Order.Kind.CHARGE || battle.now() - roared.getOrDefault(g, -ROARS) < ROARS) continue;
            roared.put(g, battle.now());
            List<CreatureEntity> up = up(g.members());
            sounds.roar(at(g.x(), g.z()), g.count(), width(g), some(up, 2 + up.size() / 8));
        }
        for (Army a : battle.armies()) if (a.broken() && brokeUp.add(a)) {
            sounds.broken(middle(a));
            level.slow(SLOWED);
            for (Army b : battle.armies()) {
                for (Fighter l : b.leaders()) if (bodies.get(l) instanceof ServerPlayer p) Net.send(p, new FieldNewsPayload(a == b ? FieldNewsPayload.What.OURS_BREAKS : FieldNewsPayload.What.THEIRS_BREAKS, Troop.Group.LINE, 0));
                if (a != b && !b.broken()) sounds.in(12, () -> cheer(b, 6, true));
            }
        }
    }

    private Vec3 at(double x, double z) {
        return new Vec3(middle + x, top(x, z) + 1, z);
    }

    /** The middle of those of an army still on the field. */
    private Vec3 middle(Army a) {
        double x = 0, z = 0;
        int n = 0;
        for (Fighter f : a.fighters()) if (f.up()) {
            x += f.x;
            z += f.z;
            n++;
        }
        return n == 0 ? at(a.home.x * battle.size.between / 2.0, a.home.z * battle.size.between / 2.0) : at(x / n, z / n);
    }

    private List<CreatureEntity> up(List<Fighter> who) {
        List<CreatureEntity> out = new ArrayList<>();
        for (Fighter f : who) if (f.up() && bodies.get(f) instanceof CreatureEntity c && c.isAlive() && !c.isRemoved()) out.add(c);
        return out;
    }

    private List<CreatureEntity> some(List<CreatureEntity> of, int most) {
        List<CreatureEntity> out = new ArrayList<>(of);
        while (out.size() > most) out.remove(luck.nextInt(out.size()));
        return out;
    }

    private void cheer(Army a, int voices, boolean crowd) {
        List<CreatureEntity> up = up(a.fighters());
        if (!up.isEmpty()) sounds.cheer(middle(a), up.size(), up.getFirst().getBbWidth(), some(up, voices), crowd);
    }

    /** The captains of those told answer, so that an order is known to be taken. */
    private void answer(ServerPlayer p, List<Group> told, FieldCommand.Say say) {
        if (level.getGameTime() - answered < ANSWERED && answered > 0) return;
        answered = level.getGameTime();
        sounds.answer(p, switch (say) {
            case HOLD, RESERVE, FACE, SHAPE, SHOTS -> FieldSounds.Call.HOLD;
            case FALL_BACK, RETREAT, FOLLOW -> FieldSounds.Call.BACK;
            default -> FieldSounds.Call.GO;
        }, told.stream().sorted(java.util.Comparator.comparingInt(g -> -g.count())).limit(ANSWERS).map(g -> at(g.x(), g.z())).toList());
    }

    /** Ticks the winners go on cheering, and when they next do. */
    private static final int CHEERS = 200;
    private int cheersAt;

    /** A tick once it is decided: whoever won is glad of it, at first all together and then one now and then, and the beaten go on running. */
    void after(int since) {
        sounds.tick();
        Army won = battle.won();
        for (Fighter f : troops) if (f.up() && f.army.broken() && f.army != won && bodies.get(f) instanceof CreatureEntity c && !c.isRemoved()) {
            f.goX = f.lookX = f.army.home.x;
            f.goZ = f.lookZ = f.army.home.z;
            f.pushX = f.pushZ = 0;
            f.pace = 1;
            if ((c.getX() - middle) * f.goX + c.getZ() * f.goZ > battle.size.half()) c.discard();
        }
        if (won == null || since < cheersAt) return;
        if (since < CHEERS) {
            cheer(won, 3 + luck.nextInt(5), true);
            cheersAt = since + 34 + luck.nextInt(40);
        } else {
            cheer(won, 1 + luck.nextInt(2), false);
            cheersAt = since + 120 + luck.nextInt(260);
        }
    }

    /** Tells the battle how one really stands. */
    private void see(Fighter f, LivingEntity body) {
        if (!f.up()) return;
        if (body.isRemoved() || !body.isAlive() || body.level() != level) {
            fallen(f, null, true); // gone some other way
            return;
        }
        double x = body.getX() - middle, z = body.getZ();
        if (body instanceof ServerPlayer p) battle.moved(f, Math.hypot(x - f.x, z - f.z), p.isSprinting());
        f.x = x;
        f.z = z;
        float turn = (body instanceof ServerPlayer ? body.getYRot() : body.yBodyRot) * Mth.DEG_TO_RAD;
        f.faceX = -Mth.sin(turn);
        f.faceZ = Mth.cos(turn);
        f.health = body.getHealth();
        if (body instanceof ServerPlayer p) battle.guarding(f, Evade.isBracing(p), OwnHands.braced(p));
    }

    /** A leader's own blows and braces, by sides like their troops'. */
    private void hands() {
        for (var e : bodies.entrySet()) if (e.getKey().played && e.getKey().up() && e.getValue() instanceof ServerPlayer p) {
            Fighter f = e.getKey();
            OwnHands.fights(p, f, battle.now());
            if (!f.lands) continue;
            OwnHands.strikes(p, to -> fighters.get(to.getUUID()) instanceof Fighter o && o.up() && o.army != f.army);
            f.own.done();
        }
    }

    private void act(Fighter f) {
        if (!f.up() || !(bodies.get(f) instanceof CreatureEntity by) || !by.isAlive()) return;
        if (f.has(Troop.Trait.SWIMS)) by.setAirSupply(by.getMaxAirSupply());
        int now = battle.now();
        LivingEntity to = f.foe == null || !f.foe.up() || now < f.downUntil ? null : bodies.get(f.foe);
        boolean fights = to != null && to.isAlive();
        if (!fights || !f.shoots) drawn.remove(f);
        else if (!drawn.containsKey(f) && now >= ready.getOrDefault(f, 0) - DRAW) drawn.put(f, now + DRAW);
        show(f, by, now);
        if (f.thrownX != 0 || f.thrownZ != 0) { // shoved: it slides so far and comes to rest
            double moves = leapt.remove(f) ? 1 : 1 - Techniques.stands(by); // but for a leap of its own
            by.setDeltaMovement(by.getDeltaMovement().add(f.thrownX * FightBodies.SLIDES * moves, 0, f.thrownZ * FightBodies.SLIDES * moves));
            f.thrownX = f.thrownZ = 0;
        }
        if (!fights) return;
        if (f.shoots) {
            if (now < drawn.getOrDefault(f, Integer.MAX_VALUE)) return;
            drawn.remove(f);
            ready.put(f, now + (int) ((SHOT + luck.nextInt(20)) * Skill.takes(f.tier)));
            by.swing(InteractionHand.MAIN_HAND);
            ThrownSpear.launchFar(by, to, f.damage, battle.strays(f));
            battle.loosed(f);
        } else if (f.lands) strike(f, by, f.foe, to, now);
    }

    /** Lets everyone see a blow coming, and who is off their balance, in the way a creature's own bite shows it. */
    private void show(Fighter f, CreatureEntity c, int now) {
        if (now < f.downUntil) {
            shown.remove(f); // it lies there, and shows that itself
            return;
        }
        int in = f.landsIn(now);
        Integer flies = drawn.get(f);
        if (in < 0 && flies != null) {
            Phase was = shown.put(f, flies > now ? Phase.TELL : Phase.STRIKE);
            if (flies > now ? was != Phase.TELL : was != Phase.STRIKE) c.showMove(Kind.SPIT, flies > now ? Phase.TELL : Phase.STRIKE, flies > now ? flies - now : BITE);
            if (flies <= now) bites.put(f, now + BITE);
            return;
        }
        if (in == GLINT && bodies.get(f.foe) instanceof ServerPlayer p) {
            boolean guarded = f.blow == null || f.blow.guarded();
            c.glintBlow(guarded);
            Net.send(p, new FieldBlowPayload(c.getId(), in, !guarded));
        }
        Phase was = shown.getOrDefault(f, Phase.NONE), is = in >= 0 ? Phase.TELL : f.held(now) ? Phase.RECOVERY : f.lands || f.holding(now) || now < bites.getOrDefault(f, 0) ? Phase.STRIKE
                : f.guards(now) || f.fooled(now) || f.braces(now) || now < jolted.getOrDefault(f, 0) ? Phase.GUARD : f.open(now) ? Phase.RECOVERY : Phase.NONE;
        if (f.lands) bites.put(f, now + BITE);
        if (is == Phase.TELL && was != Phase.TELL && bodies.get(f.foe) instanceof ServerPlayer p) Net.send(p, new HandsPayloads.Comes(c.getId(), in, f.side == null ? null : f.side.across(), f.blow != null && !f.blow.guarded()));
        Side side = is == Phase.TELL || is == Phase.STRIKE ? f.side : is == Phase.GUARD ? f.guardSide : null;
        if (is == was && (is != Phase.GUARD || guards.get(f) == side)) return;
        shown.put(f, is);
        guards.put(f, side);
        c.showMove(Kind.SNAP, is, is == Phase.TELL ? in : is == Phase.NONE ? 0 : BITE, is == Phase.TELL || is == Phase.STRIKE ? f.blow : null,
                side);
    }

    private void strike(Fighter f, CreatureEntity by, Fighter foe, LivingEntity to, int now) {
        by.swing(InteractionHand.MAIN_HAND);
        if (Math.abs(by.getY() - to.getY()) > UP) {
            battle.foiled(f);
            return;
        }
        List<Fighter> swept = battle.swept(f);
        came(f, by, foe, to, battle.land(f), now);
        for (Fighter o : swept) if (o.up() && bodies.get(o) instanceof LivingEntity body && body.isAlive() && Math.abs(by.getY() - body.getY()) <= UP) came(f, by, o, body, battle.sweeps(f, o), now);
    }

    /** What a blow came to for one it was dealt to. */
    private void came(Fighter f, CreatureEntity by, Fighter foe, LivingEntity to, Battle.Blow blow, int now) {
        switch (blow.met()) {
            case STOPPED -> { // it runs onto the spikes
                down(f, by, now + STOPPED);
                lands = Impact.Kind.STOPPED;
                hurt(to, by, foe.damage * blow.times());
                lands = Impact.Kind.HIT;
            }
            case GUARDED -> guarded(f, foe, to instanceof CreatureEntity c ? c : null, now);
            case DODGED -> felt(f, foe, Impact.Kind.MISSED, 0);
            case HIT, BROKEN -> {
                if (blow.knocks() && to instanceof CreatureEntity c) down(foe, c, now + KNOCKED);
                if (foe.played && battle.crossed(f, foe)) {
                    guarded(f, foe, null, now);
                    return;
                }
                boolean safe = to.invulnerableTime > 10; // a player just hit by somebody else
                boolean charge = blow.knocks() && f.blow == null;
                lands = charge ? Impact.Kind.CHARGED : blow.met() == Battle.Met.BROKEN ? Impact.Kind.BROKEN : Impact.Kind.HIT;
                boolean hurt = hurt(by, to, f.damage * blow.times());
                lands = Impact.Kind.HIT;
                if (hurt && charge) beside(f, foe);
                if (hurt && blow.shoves() > 0 && to instanceof ServerPlayer p) p.knockback(blow.shoves() * 0.5, f.x - foe.x, f.z - foe.z);
                if (hurt || safe) return;
                EvadeRules.Result met = to instanceof ServerPlayer p ? Evade.met(p) : EvadeRules.Result.THROUGH;
                if (met == EvadeRules.Result.STOPPED || met == EvadeRules.Result.PARRIED) battle.stopped(f, met == EvadeRules.Result.PARRIED);
                else battle.foiled(f); // a shield, or a step aside
            }
        }
    }

    // ---- what a blow looks and sounds like ------------------------------------------------------------------------

    /** Players this near are told of a blow, in blocks: a charge is heard further off than any other. */
    private static final double TOLD = 64;
    /** What kind of blow is being dealt just now. */
    private Impact.Kind lands = Impact.Kind.HIT;

    /** Tells whoever is near of a blow that landed, for their clients to show. Nobody is moved by it. */
    private void felt(Fighter by, Fighter to, Impact.Kind kind, double damage) {
        LivingEntity a = bodies.get(by), b = bodies.get(to);
        if (a == null || b == null) return;
        BlowPayload msg = new BlowPayload(b.getId(), a.getId(), (float) Math.atan2(to.z - by.z, to.x - by.x), Impact.of(by, to, kind, damage), b instanceof CreatureEntity c ? c.lastHit() : HitKind.PLAIN);
        for (ServerPlayer p : level.players()) if (p.distanceToSqr(b) < TOLD * TOLD) Net.send(p, msg);
    }

    /** Those who stand by one whom a charge hit are pushed too. */
    private void beside(Fighter by, Fighter to) {
        int n = 0;
        for (Fighter o : to.army.fighters()) {
            if (o == to || !o.up() || Math.hypot(o.x - to.x, o.z - to.z) > Impact.NEAR) continue;
            felt(by, o, Impact.Kind.PUSHED, 0);
            if (++n == Impact.PUSHED) return;
        }
    }

    private void down(Fighter f, CreatureEntity c, int until) {
        f.downUntil = until;
        c.knockDown(until - battle.now());
    }

    private static boolean hurt(LivingEntity by, LivingEntity to, double damage) {
        if (to instanceof CreatureEntity) to.invulnerableTime = 0; // blows from many sides all count. A player keeps the moment of safety they always have
        return to.hurt(by.damageSources().mobAttack(by), (float) damage);
    }

    /** Walks a body the way its fighter wants to go, and turns it, sideways or backwards if need be. */
    private final class Legs extends MoveControl {
        private final Fighter f;

        Legs(CreatureEntity c, Fighter f) {
            super(c);
            this.f = f;
        }

        @Override
        public void tick() {
            boolean carried = crossings.moves(f, (CreatureEntity) mob);
            boolean goes = fighting && f.up() && (!battle.over() || f.army.broken() && f.army != battle.won()) && battle.now() >= f.downUntil;
            if (goes && (f.lookX != 0 || f.lookZ != 0)) {
                float turn = Mth.approachDegrees(mob.getYRot(), turn(f.lookX, f.lookZ), 9 + 2 * f.tier);
                mob.setYRot(turn);
                mob.yBodyRot = turn;
                mob.yHeadRot = turn;
            }
            if (carried) return;
            double go = Math.hypot(f.goX, f.goZ), walk = goes && go > 1e-6 ? f.pace * f.speed / go * (battle.wades(f) ? FieldWork.WADES : 1) * battle.sinks(f) : 0, push = Math.hypot(f.pushX, f.pushZ), pressed = goes && push > 0.005 ? Math.min(1, FightBodies.PRESSED / push) : 0;
            double wayX = f.goX * walk + f.pushX * pressed, wayZ = f.goZ * walk + f.pushZ * pressed, pace = Math.hypot(wayX, wayZ);
            mob.setSpeed((float) (pace / FightBodies.DRAG));
            if (pace < 1e-6) {
                mob.setZza(0);
                mob.setXxa(0);
                return;
            }
            float yaw = mob.getYRot() * Mth.DEG_TO_RAD;
            double x = wayX / pace, z = wayZ / pace;
            mob.setZza((float) (z * Mth.cos(yaw) - x * Mth.sin(yaw)));
            mob.setXxa((float) (x * Mth.cos(yaw) + z * Mth.sin(yaw)));
            if (mob.horizontalCollision && mob.onGround()) mob.getJumpControl().jump();
        }
    }

    // ---- a player's orders --------------------------------------------------------------------------------------

    /** How far off a leader can point out an enemy that none of their side has reported yet. */
    private static final double POINTS = 64;
    /** How far behind its front a side's reserve waits. */
    private static final double RESERVE = 22;
    /** The plan each player picked for their captains, of {@link FieldCommand#PLANS}. */
    private final Map<Army, Integer> picked = new HashMap<>();
    /** Who has been sent the map. */
    private final Set<UUID> mapped = new HashSet<>();

    /** Those told to shoot no more, and those sent at the enemy, who go for the next when theirs is gone. */
    private final Set<Group> quiet = new HashSet<>(), charging = new HashSet<>();

    /** Whether a player leads a group: it came with them, or it is nobody's and they have the say on its side. */
    private boolean leads(Fighter f, Group g) {
        if (f == null || !f.leader() || f.army != g.army || !(bodies.get(f) instanceof ServerPlayer p)) return false;
        return whose.containsKey(g) ? whose.get(g).equals(p.getUUID()) : g.army.leader() == f;
    }

    private List<Group> led(Fighter f) {
        return f.army.groups().stream().filter(g -> leads(f, g)).toList();
    }

    /** The groups a player leads: those they came to the field with, whether or not they have fallen since. */
    private List<Group> led(ServerPlayer p) {
        Fighter f = fighters.get(p.getUUID());
        return f == null ? List.of() : led(f);
    }

    void order(ServerPlayer p, FieldOrderPayload o) {
        List<Group> all = led(p);
        List<Group> to = all.stream().filter(g -> (o.groups() & 1 << g.type.ordinal()) != 0 && g.count() > 0).toList();
        if (to.isEmpty() || battle.over() || !hears(p)) return;
        double x = o.x() - middle, z = o.z();
        boolean on = battle.size.holds(x, z); // as far off as they like: the map reaches everywhere
        switch (o.say()) {
            case GO -> {
                double d = Math.hypot(o.faceX(), o.faceZ());
                if (!on || d < 0.5) return;
                double fx = o.faceX() / d, fz = o.faceZ() / d;
                double wide = o.width() <= 0 ? 0 : Mth.clamp(o.width(), FieldCommand.NARROW, FieldCommand.WIDEST);
                List<FieldCommand.Spot> spots = lay(to, x, z, fx, fz, wide);
                for (int i = 0; i < to.size(); i++) give(to.get(i), Order.goTo(spots.get(i).x(), spots.get(i).z(), fx, fz, null).withWidth(spots.get(i).width()));
            }
            case ATTACK -> {
                Entity at = level.getEntity(o.target());
                Fighter foe = by(at);
                Group g = foe == null || foe.army == to.getFirst().army ? null : foe.group();
                // A group their side knows of, or one the leader points at with nothing between.
                if (g != null && (battle.lastSeen(to.getFirst().army, g).isPresent() || p.distanceToSqr(at) < POINTS * POINTS && p.hasLineOfSight(at))) for (Group t : to) charge(t, g);
            }
            case ATTACK_GROUP -> {
                Army own = to.getFirst().army;
                for (Army a : battle.armies()) if (a != own) for (Group g : a.groups()) if (g.id == o.target() && battle.lastSeen(own, g).isPresent()) for (Group t : to) charge(t, g);
            }
            case ADVANCE -> to.forEach(g -> send(g, Order.Kind.ADVANCE, null));
            case ROUND_LEFT -> to.forEach(g -> send(g, Order.Kind.GO_ROUND_LEFT, null));
            case ROUND_RIGHT -> to.forEach(g -> send(g, Order.Kind.GO_ROUND_RIGHT, null));
            case RESERVE -> {
                FieldSide home = to.getFirst().army.home;
                double out = battle.size.between / 2.0 + RESERVE;
                List<FieldCommand.Spot> spots = lay(to, home.x * out, home.z * out, -home.x, -home.z, 0);
                for (int i = 0; i < to.size(); i++) give(to.get(i), new Order(Order.Kind.RESERVE, spots.get(i).x(), spots.get(i).z(), -home.x, -home.z, 0, null, null, null, true));
            }
            case PLAN -> {
                if (!says(p)) { // the captains of a friend's troops go by the plan of the whole side
                    to.forEach(g -> give(g, Order.of(Order.Kind.YOUR_CALL, null, null)));
                    Notify.bar(p, Notify.Tone.NOTE, "civ.battlefield.plan_other", sayer(p));
                    return;
                }
                boolean known = o.target() >= 0 && o.target() < FieldCommand.PLANS.size();
                picked.put(to.getFirst().army, known ? o.target() : -1);
                battle.plan(to.getFirst().army, known ? FieldCommand.PLANS.get(o.target()) : null);
                for (Group g : all) if (g.count() > 0) give(g, Order.of(Order.Kind.YOUR_CALL, null, null)); // their captains carry it out
            }
            case FACE -> {
                if (on) for (Group g : to) {
                    double dx = x - g.x(), dz = z - g.z(), d = Math.hypot(dx, dz);
                    if (d < 1) continue;
                    Order was = g.told() && g.order().kind() == Order.Kind.GO_TO ? g.order() : Order.of(Order.Kind.HOLD, null, null);
                    give(g, new Order(was.kind(), was.x(), was.z(), dx / d, dz / d, was.width(), null, null, null, true));
                }
            }
            case SHAPE -> {
                for (Group g : to) {
                    if (o.shape() == Shape.RING && charging.contains(g)) give(g, Order.of(Order.Kind.HOLD, null, null).withShape(o.shape())); // a ring stands
                    else give(g, (g.told() ? g.order() : Order.of(Order.Kind.HOLD, null, null)).withShape(o.shape()), charging.contains(g));
                }
            }
            case FOLLOW -> to.forEach(g -> give(g, Order.follow(fighters.get(p.getUUID()))));
            case CHARGE -> to.forEach(g -> charge(g, null));
            case HOLD -> to.forEach(g -> give(g, Order.of(Order.Kind.HOLD, null, null)));
            case FALL_BACK -> to.forEach(g -> give(g, Order.of(Order.Kind.FALL_BACK, null, null)));
            case RETREAT -> to.forEach(g -> give(g, Order.of(Order.Kind.RETREAT, null, null)));
            case SHOTS -> {
                boolean hold = to.stream().noneMatch(quiet::contains);
                for (Group g : to) {
                    if (hold) quiet.add(g);
                    else quiet.remove(g);
                    give(g, g.told() ? g.order() : Order.of(Order.Kind.HOLD, null, null), charging.contains(g));
                }
            }
            case OWN_CALL -> to.forEach(g -> {
                quiet.remove(g);
                give(g, Order.of(Order.Kind.YOUR_CALL, null, null));
            });
            case HORN -> { // Fields sees to it
                return;
            }
        }
        answer(p, to, o.say());
        tell();
    }

    /** Orders heard from each player in the second that began at the first number. */
    private final Map<UUID, long[]> heard = new HashMap<>();

    /** Whether they have not said more in this second than anyone's fingers could. */
    private boolean hears(ServerPlayer p) {
        long[] h = heard.computeIfAbsent(p.getUUID(), id -> new long[]{level.getGameTime(), 0});
        if (level.getGameTime() - h[0] >= 20) {
            h[0] = level.getGameTime();
            h[1] = 0;
        }
        return ++h[1] <= MOST_ORDERS;
    }

    private void give(Group g, Order o) {
        give(g, o, false);
    }

    private void give(Group g, Order o, boolean charges) {
        if (charges) charging.add(g);
        else charging.remove(g);
        battle.give(g, o.shooting(!quiet.contains(g)));
    }

    private static List<FieldCommand.Spot> lay(List<Group> groups, double x, double z, double fx, double fz, double wide) {
        return FieldCommand.lay(groups.stream().map(g -> new FieldCommand.Part(g.count(), width(g), g.shape(), FieldCommand.behind(g.type))).toList(), x, z, fx, fz, wide);
    }

    private void charge(Group g, @Nullable Group at) {
        send(g, Order.Kind.CHARGE, at);
    }

    /** Sends a group at another, or with none named at the nearest that still stands, or runs if none does. */
    private void send(Group g, Order.Kind how, @Nullable Group at) {
        Group foe = at;
        double least = Double.MAX_VALUE;
        if (foe == null) for (Army a : battle.armies()) if (a != g.army) for (Group e : a.groups()) {
            if (e.count() == 0) continue;
            double d = Math.hypot(e.x() - g.x(), e.z() - g.z()) + (e.broken() ? 1000 : 0);
            if (d < least) {
                least = d;
                foe = e;
            }
        }
        if (foe == null) return;
        Order o = Order.of(how, null, foe);
        give(g, g.shape() == Shape.RING ? o.withShape(Shape.LINE) : o, true); // a ring opens to charge
    }

    private static double width(Group g) {
        return g.members().getFirst().body;
    }

    private static double deep(Group g) {
        return g.members().getFirst().deep;
    }

    /** Seconds until the horn. */
    private int horn;
    /** How each group held when it was last told of. */
    private final Map<Group, GroupMood> moods = new HashMap<>();

    /** The same with so many seconds until the horn. */
    void tell(int horn) {
        this.horn = horn;
        tell();
    }

    /** Tells the players how their groups are. */
    void tell() {
        for (Army a : battle.armies()) for (Fighter l : a.leaders()) if (bodies.get(l) instanceof ServerPlayer p && p.level() == level) {
            if (mapped.add(p.getUUID())) {
                Net.send(p, new FieldMapPayload(middle, FieldMap.of(battle.ground, battle.size)));
                for (Army b : battle.armies()) if (b != a) Net.send(p, new FieldSidesPayload(face(a), face(b)));
            }
            Net.send(p, report(a, l));
        }
    }

    /** Who stands for a side: the troop it has most of. */
    private FieldSidesPayload.Side face(Army a) {
        FieldForce force = forces.get(a);
        return new FieldSidesPayload.Side(force.body(), force.units().stream().max(java.util.Comparator.comparingInt(FieldForce.Unit::count)).map(u -> u.troop().id()).orElse(""), force.colour());
    }

    private GroupMood mood(Group g) {
        return moods.merge(g, GroupMood.of(GroupMood.STEADY, g.nerve(), g.broken()), (was, is) -> GroupMood.of(was, g.nerve(), g.broken()));
    }

    /** How many of an army's troops can still fight, those who wait for a place too. */
    private int standing(Army a) {
        return a.groups().stream().mapToInt(Group::count).sum() + waits(a);
    }

    private FieldGroupsPayload report(Army a, Fighter l) {
        return new FieldGroupsPayload(battle.over() ? List.of() : led(l).stream().map(g -> new FieldGroupsPayload.Row(g.type, g.count(), g.came(), (int) Math.round(g.nerve()),
                    (float) width(g), (float) deep(g), g.shape(), g.count() == 0, quiet.contains(g), g.told() ? Optional.of(g.order().kind()) : Optional.empty(), (float) g.x(), (float) top(g.x(), g.z()), (float) g.z(), mood(g))).toList(),
                    battle.over() ? List.of() : seen(a), picked.getOrDefault(a, -1), standing(a),
                    battle.armies().stream().filter(b -> b != a).mapToInt(this::standing).sum(), waits(a), horn,
                    battle.over() ? List.of() : a.groups().stream().filter(g -> g.count() > 0 && !leads(l, g)).map(g -> new FieldGroupsPayload.Foe(g.id, g.type, g.count(), g.came(), (float) g.x(), (float) top(g.x(), g.z()), (float) g.z(), g.broken(), true, mood(g))).toList(),
                    a.leader() == l);
    }

    /** What a player who leads is told of their groups. */
    Optional<FieldGroupsPayload> report(ServerPlayer p) {
        return Optional.ofNullable(fighters.get(p.getUUID())).map(f -> report(f.army, f));
    }

    /** The enemy's groups as far as an army knows of them. */
    private List<FieldGroupsPayload.Foe> seen(Army a) {
        List<FieldGroupsPayload.Foe> out = new ArrayList<>();
        for (Army b : battle.armies()) if (b != a) for (Group g : b.groups()) if (g.count() > 0) battle.lastSeen(a, g).ifPresent(at -> {
            boolean now = battle.sees(a, g);
            out.add(new FieldGroupsPayload.Foe(g.id, g.type, at.count(), g.came(), (float) at.x(), (float) top(at.x(), at.z()), (float) at.z(), g.broken(), now, now ? mood(g) : moods.getOrDefault(g, GroupMood.STEADY)));
        });
        return out;
    }

    // ---- being hurt -------------------------------------------------------------------------------------------

    boolean has(Entity e) {
        return fighters.containsKey(e.getUUID());
    }

    /** Whether a shot by one may hit the other. Empty when it is no matter of this battle. */
    Optional<Boolean> foes(Entity a, Entity b) {
        Fighter x = fighters.get(a.getUUID()), y = fighters.get(b.getUUID());
        return x == null || y == null ? Optional.empty() : Optional.of(x.army != y.army);
    }

    /** Whether this is a battle between two lords that players took sides in. */
    private boolean sidesTaken() {
        return forces.values().stream().anyMatch(f -> f.ledger() instanceof FieldLedger.Allied);
    }

    /** Whether two players are of towns that are at war with each other, on a server that lets players harm each other. */
    private boolean atWar(Entity a, Entity b) {
        if (!(a instanceof ServerPlayer x) || !(b instanceof ServerPlayer y) || !level.getServer().isPvpAllowed()) return false;
        UUID one = dev.primordia.neoforge.civ.rival.RivalCities.townOf(level.getServer(), x.getUUID()).map(dev.primordia.core.civ.Town::id).orElse(null);
        UUID other = dev.primordia.neoforge.civ.rival.RivalCities.townOf(level.getServer(), y.getUUID()).map(dev.primordia.core.civ.Town::id).orElse(null);
        return one != null && other != null && !one.equals(other) && dev.primordia.neoforge.civ.Diplomacy.rivalsEitherWay(level.getServer(), one, other);
    }

    /** Before a blow lands: nothing before the horn or after the end, nothing from one's own side, nothing to or from a leader who has fallen, and a shot counts for what it hits. */
    void struck(LivingIncomingDamageEvent e) {
        Fighter to = fighters.get(e.getEntity().getUUID()), by = by(e.getSource().getEntity());
        if (!fighting || battle.over() || by != null && by.army == to.army && by != to || out(to) || by != null && out(by) || to.under() || to.aloft() && by != null && !(e.getSource().getDirectEntity() instanceof Projectile)) {
            e.setCanceled(true);
            return;
        }
        // Where towns took sides between two lords, their players harm each other only if the towns themselves are at war (docs/joining-battles.md).
        if (by != null && by != to && by.played && to.played && sidesTaken() && !atWar(bodies.get(by), bodies.get(to))) {
            e.setCanceled(true);
            return;
        }
        if (by != null && by.played && !to.played && e.getAmount() > 0 && e.getSource().getDirectEntity() == e.getSource().getEntity() && !e.getSource().is(DamageTypes.THORNS)) played(e, by, to);
        if (to.played && by != null && !by.played) e.setAmount(e.getAmount() * (float) SquadTuning.now().fieldHurtsPlayer());
        if (by != null && !by.leader() && taught.get(soldiers.get(by).unit()) instanceof Taught t) e.setAmount((float) (e.getAmount() * (1 + t.blows)));
        if (!to.leader() && taught.get(soldiers.get(to).unit()) instanceof Taught t) e.setAmount((float) (e.getAmount() * (1 - t.hold)));
        if (by != null && !by.leader() && e.getSource().getDirectEntity() instanceof Projectile) e.setAmount(e.getAmount() * (float) Blows.shot(by, to, battle.ground));
    }

    /** A player's own blow at a troop: it may guard, and theirs does more to one who can't. */
    private void played(LivingIncomingDamageEvent e, Fighter by, Fighter to) {
        LivingEntity player = bodies.get(by);
        if (player == null || !(e.getEntity() instanceof CreatureEntity c)) return;
        if (!battle.mayStrike(by)) {
            e.setCanceled(true);
            return;
        }
        c.invulnerableTime = 0; // a troop another has just struck is no safer from a player
        Battle.Blow blow = battle.played(by, to);
        int now = battle.now();
        switch (blow.met()) {
            case STOPPED -> { // they ran onto the spikes
                e.setCanceled(true);
                lands = Impact.Kind.STOPPED;
                hurt(c, player, to.damage * blow.times());
                lands = Impact.Kind.HIT;
            }
            case GUARDED -> {
                e.setCanceled(true);
                guarded(by, to, c, now);
            }
            default -> {
                e.setAmount((float) (e.getAmount() * blow.times() * (by.own.lands() ? by.own.makes() : 1) * SquadTuning.now().fieldPlayerHurts()));
                if (!blow.knocks()) return;
                down(to, c, now + KNOCKED);
                beside(by, to);
                if (player instanceof ServerPlayer p) ClawTechniques.down(p, c);
            }
        }
    }

    /** One is seen and heard to take a blow on its guard. */
    private void guarded(Fighter by, Fighter to, @Nullable CreatureEntity c, int now) {
        if (c != null && to.landsIn(now) < 0) {
            jolted.put(to, now + BITE);
            shown.put(to, Phase.GUARD);
            guards.put(to, to.guardSide);
            c.showMove(Kind.SNAP, Phase.GUARD, (now & 1) == 0 ? FightMoves.JOLT : FightMoves.JOLT_AGAIN, null, to.guardSide);
        }
        felt(by, to, Impact.Kind.GUARDED, by.damage);
    }

    /** A player roars, and their own near them take heart. */
    void roar(ServerPlayer p) {
        Fighter f = fighters.get(p.getUUID());
        if (fighting && f != null && battle.roar(f)) Notify.bar(p, Notify.Tone.HINT, "civ.battlefield.roar");
    }

    /** A player who has fallen: they lead on from behind their line, and fight no more. */
    private static boolean out(Fighter f) {
        return f.leader() && !f.up();
    }

    /** After it has: what it really took. */
    void took(LivingDamageEvent.Post e) {
        Fighter to = fighters.get(e.getEntity().getUUID()), by = by(e.getSource().getEntity());
        to.health = e.getEntity().getHealth();
        if (by != null && by.army != to.army) teach(by, to, e.getNewDamage() / to.whole, false);
        if (by != null && by.army != to.army) {
            boolean shot = e.getSource().getDirectEntity() instanceof Projectile;
            battle.struck(by, to, e.getNewDamage(), shot);
            if (!by.played && to.up() && to.health > 0 && e.getEntity() instanceof CreatureEntity c && !Stuns.isMove(e.getSource())) lessons(by, to, c, shot);
            felt(by, to, shot ? Impact.Kind.SHOT : lands == Impact.Kind.HIT && to.broken(battle.now()) ? Impact.Kind.BROKEN : lands, e.getNewDamage());
        }
    }

    // ---- what players have taught their own (core/battle/Lessons) -----------------------------------------------------

    /** Who last hurt each, and when; when each was last kept from shooting; and who leaps by itself this tick. */
    private record Hurt(Fighter by, UUID of, int at) {}
    private final Map<Fighter, Hurt> lastHurt = new HashMap<>();
    private final Map<Fighter, Integer> keptFrom = new HashMap<>();
    private final Set<Fighter> leapt = new HashSet<>();

    /** The player a troop or a hero is led by. */
    Optional<UUID> leaderOf(Entity e) {
        Fighter f = fighters.get(e.getUUID());
        if (f == null || f.leader() || soldiers.get(f) == null) return Optional.empty();
        if (soldiers.get(f).hero() != null && soldiers.get(f).hero().leads() == null) return Optional.of(soldiers.get(f).hero().owner());
        Group g = f.group();
        return whose.containsKey(g) ? Optional.of(whose.get(g)).filter(id -> !lords.contains(id)) : Optional.ofNullable(g.army.leader()).map(bodies::get).filter(ServerPlayer.class::isInstance).map(Entity::getUUID);
    }

    private java.util.function.Predicate<Fighter> theirs(ServerPlayer p) {
        return f -> bodies.get(f) instanceof CreatureEntity c && c.isAlive() && leaderOf(c).filter(p.getUUID()::equals).isPresent();
    }

    /** A troop hurt one of the other side: what it was taught comes to. */
    private void lessons(Fighter by, Fighter to, CreatureEntity hit, boolean shot) {
        if (!(bodies.get(by) instanceof CreatureEntity c)) return;
        Set<Talent> knows = Techniques.onField(c);
        if (shot) {
            if (knows.contains(Talent.PIN_DOWN)) holdFire(hit);
            return;
        }
        UUID of = leaderOf(c).orElse(null);
        int now = battle.now();
        Hurt was = of == null ? null : lastHurt.put(to, new Hurt(by, of, now));
        if (knows.isEmpty()) return;
        Fighter other = was != null && was.of.equals(of) && now - was.at <= TechniqueRules.PIN_WITHIN_TICKS ? was.by : null;
        if (battle.lessons().landed(by, to, other, knows) == Lessons.Came.DOWN) down(to, hit, to.downUntil);
    }

    boolean trips(LivingEntity e, int ticks) {
        Fighter f = fighters.get(e.getUUID());
        if (f == null || !(e instanceof CreatureEntity c) || !battle.lessons().trips(f, ticks)) return false;
        down(f, c, f.downUntil);
        return true;
    }

    void grips(LivingEntity e, int ticks) {
        if (fighters.get(e.getUUID()) instanceof Fighter f) battle.lessons().grips(f, ticks);
    }

    void sends(ServerPlayer p, LivingEntity at, boolean busy) {
        if (fighting && fighters.get(at.getUUID()) instanceof Fighter to) battle.lessons().sends(fighters.get(p.getUUID()), to, theirs(p), busy);
    }

    void leaps(ServerPlayer p, LivingEntity at) {
        if (!fighting || !(fighters.get(at.getUUID()) instanceof Fighter to)) return;
        for (Fighter f : battle.lessons().leaps(fighters.get(p.getUUID()), to, theirs(p))) if ((f.thrownX != 0 || f.thrownZ != 0) && bodies.get(f) instanceof CreatureEntity c) {
            leapt.add(f);
            c.setDeltaMovement(c.getDeltaMovement().add(0, TechniqueRules.FOLLOW_UP, 0));
            c.playSound(PrimordiaSounds.LEAP.get(), 0.8f, 1.1f);
        }
    }

    void drawsOff(ServerPlayer p) {
        if (fighting) battle.lessons().drawsOff(fighters.get(p.getUUID()), theirs(p));
    }

    /** They draw back at once and let fly with the player. Only those who have waited half the time between two shots: a player shoots oftener than they can. */
    void volley(ServerPlayer p) {
        if (!fighting) return;
        Fighter at = fighters.get(p.getUUID());
        int now = battle.now();
        at.army.fighters().stream().filter(f -> f.up() && f.shoots && f.foe != null && !drawn.containsKey(f) && ready.getOrDefault(f, 0) - now <= SHOT / 2 && Math.hypot(f.x - at.x, f.z - at.z) <= TechniqueRules.TAUGHT_NEAR && theirs(p).test(f))
                .sorted(java.util.Comparator.comparingDouble(f -> Math.hypot(f.x - at.x, f.z - at.z))).limit(TechniqueRules.TAUGHT_MOST).forEach(f -> ready.put(f, now));
    }

    void holdFire(LivingEntity e) {
        Fighter f = fighters.get(e.getUUID());
        int now = battle.now();
        if (f == null || f.leader() || f.range() <= 0 || now < keptFrom.getOrDefault(f, Integer.MIN_VALUE / 2) + WeaponRules.SLOW_EVERY_TICKS) return;
        keptFrom.put(f, now);
        drawn.remove(f);
        ready.put(f, Math.max(ready.getOrDefault(f, 0), now + TechniqueRules.PIN_DOWN_TICKS));
    }

    /** A troop or a player is down. What fells a troop decides whether it lives (docs/knock-outs.md). */
    void fell(Entity e, @Nullable Entity to, boolean killed) {
        Fighter f = fighters.get(e.getUUID());
        if (f == null || !f.up()) return;
        Fighter by = by(to);
        if (by != null && e instanceof CreatureEntity c) { // thrown the way the blow went
            Vec3 way = new Vec3(f.x - by.x, 0, f.z - by.z).normalize().scale(Impact.of(by, f, lands, by.damage).throwsAt());
            c.fling(way.add(0, 0.2, 0));
        }
        fallen(f, by, !killed);
    }

    /** Those knocked out, who will mend. */
    private final Set<Fighter> hurt = new HashSet<>();
    /** How many each player felled, what each army came to, and how many of each unit were ready for the next rank before. */
    private final Map<Fighter, Integer> felled = new HashMap<>();
    /** Everyone who fell, whether they live or not. */
    private final Set<Fighter> fell = new HashSet<>();
    private final Map<Army, Map<FieldForce.Unit, Integer>> became = new HashMap<>();
    private final Map<FieldForce.Unit, Integer> readyBefore = new HashMap<>();

    /** Who has become ready for the next rank here. Asked before a beaten army goes home, and is no longer one to ask. */
    private void ranks() {
        for (var e : forces.entrySet()) for (FieldForce.Unit u : e.getValue().units()) {
            int ready = e.getValue().ready(level.getServer(), u);
            if (ready > readyBefore.getOrDefault(u, 0)) became.computeIfAbsent(e.getKey(), a -> new java.util.IdentityHashMap<>()).put(u, ready);
        }
    }

    /** Whether a unit is a player's, whether or not any of it came to the field. */
    private boolean leads(Fighter l, FieldForce.Unit u) {
        UUID player = forces.get(l.army).whose(u);
        return player == null ? l.army.leader() == l : bodies.get(l) instanceof ServerPlayer p && p.getUUID().equals(player);
    }

    /** Tells each player what it came to for theirs. */
    void tally() {
        for (Army a : battle.armies()) for (Fighter l : a.leaders()) {
            if (!(bodies.get(l) instanceof ServerPlayer p) || p.level() != level) continue;
            FieldTally.Count c = new FieldTally.Count();
            became.getOrDefault(a, Map.of()).forEach((u, n) -> {
                if (leads(l, u)) c.ready(u.troop().role().group(), n);
            });
            for (Group g : led(l)) for (Fighter f : g.members())
                c.one(g.type, f.away() ? FieldTally.Fate.RAN : f.up() ? FieldTally.Fate.STANDS : hurt.contains(f) ? FieldTally.Fate.HURT : FieldTally.Fate.DEAD);
            for (FieldForce.Unit u : forces.get(a).units()) if (leads(l, u)) for (int i = waiting.getOrDefault(u, 0); i > 0; i--) c.one(u.troop().role().group(), FieldTally.Fate.STANDS); // they never had to come
            Net.send(p, new FieldTallyPayload(c.end(battle.won() == null ? FieldTally.End.DRAWN : battle.won() == a ? FieldTally.End.WON : FieldTally.End.LOST, felled.getOrDefault(l, 0))));
        }
    }

    /** Whether a player has the say on their side: over the horn and the plan. */
    boolean says(ServerPlayer p) {
        Fighter f = fighters.get(p.getUUID());
        return f != null && f.army.leader() == f;
    }

    /** The name of whoever has the say on a player's side. */
    String sayer(ServerPlayer p) {
        Fighter f = fighters.get(p.getUUID());
        return f != null && bodies.get(f.army.leader()) instanceof ServerPlayer l ? l.getGameProfile().getName() : "";
    }

    /** A player has gone. Their troops fight on under their captains, while anyone of their side is here. */
    void left(ServerPlayer p) {
        Fighter f = fighters.get(p.getUUID());
        if (f == null || !f.leader()) return;
        if (!battle.over()) for (Group g : led(f)) {
            quiet.remove(g);
            give(g, Order.of(Order.Kind.YOUR_CALL, null, null));
        }
        battle.withdraw(f);
        fighters.remove(p.getUUID());
        bodies.remove(f);
    }

    /** The orders and the plan given in this same battle before it was drawn up anew for a friend who came. */
    void carry(FieldBattle was) {
        was.names.forEach(names::putIfAbsent);
        Map<Group, Group> now = new HashMap<>();
        was.groups.forEach((u, g) -> {
            if (groups.containsKey(u)) now.put(g, groups.get(u));
        });
        was.picked.forEach((a, plan) -> {
            Army b = armies.get(a.home);
            picked.put(b, plan);
            battle.plan(b, plan < 0 ? null : FieldCommand.PLANS.get(plan));
        });
        now.forEach((g, to) -> {
            if (was.quiet.contains(g)) quiet.add(to);
            if (!g.told()) return;
            Order o = g.order();
            Fighter leader = o.leader() != null && was.bodies.get(o.leader()) instanceof ServerPlayer p ? fighters.get(p.getUUID()) : null;
            give(to, new Order(o.kind(), o.x(), o.z(), o.faceX(), o.faceZ(), o.width(), o.shape(), o.target() == null ? null : now.get(o.target()), leader, o.shoot()), was.charging.contains(g));
        });
    }

    /** Whether a player leads troops here or came alone, and so has the battle's own screen. */
    boolean leads(ServerPlayer p) {
        Fighter f = fighters.get(p.getUUID());
        return f != null && f.leader();
    }

    private void fallen(Fighter f, @Nullable Fighter by, boolean lives) {
        battle.fell(f, lives);
        if (bodies.get(f) instanceof CreatureEntity c) crossings.lands(f, c);
        if (lives) hurt.add(f);
        fell.add(f);
        if (by != null && by.leader() && by.army != f.army && f.group() != null && bodies.get(by) instanceof ServerPlayer p) {
            if (soldiers.get(f).hero() == null && forces.get(f.army).leaves(soldiers.get(f).unit())) byHand.computeIfAbsent(p.getUUID(), k -> new ArrayList<>()).add(soldiers.get(f).unit().troop().tier());
            Net.send(p, new FieldNewsPayload(FieldNewsPayload.What.FELLED, f.group().type, felled.merge(by, 1, Integer::sum)));
        }
        for (Army a : battle.armies()) for (Fighter l : a.leaders()) if (l != f && (by == null || by != l || by.army == f.army) && f.group() != null && bodies.get(l) instanceof ServerPlayer p) // their own are told under the bar
            Net.send(p, new FieldFeedPayload(Optional.ofNullable(by).filter(x -> x.group() != null).map(x -> who(x, l)), who(f, l)));
        if (by != null && by.army != f.army) teach(by, f, 0, true);
        Soldier s = soldiers.get(f);
        if (s != null && s.hero() != null && s.hero().leads() != null) {
            battle.leaderFell(f);
            forces.get(f.army).leaderFell(level.getServer(), s.hero());
        } else if (s != null && s.hero() != null) HeroFights.fell(level.getServer(), s.hero().id());
        else if (s != null) forces.get(f.army).fell(level.getServer(), s.unit(), !lives);
    }

    /** Somebody in the words of one player's feed: a player or hero by name, a friend's troop by whose it is, anybody else by their sort. */
    private FieldFeed.Who who(Fighter f, Fighter to) {
        Soldier s = soldiers.get(f);
        UUID friend = f.army != to.army || f.leader() || s != null && s.hero() != null || leads(to, f.group()) ? null : whose.get(f.group());
        if (friend != null) return new FieldFeed.Who(Notify.text("civ.battlefield.troops_of", names.getOrDefault(friend, "")).getString(), f.group().type, true);
        String name = bodies.get(f) instanceof LivingEntity b && (f.leader() || s != null && s.hero() != null) ? b.getName().getString() : "";
        return new FieldFeed.Who(name, f.group().type, f.army == to.army);
    }

    /** A squad learns from the blows its own land. */
    private void teach(Fighter by, Fighter to, double share, boolean felled) {
        Soldier s = soldiers.get(by);
        if (s != null && s.hero() == null && s.unit().squad() != null) lessons.merge(s.unit().squad(), SquadRules.lesson(by.tier, to.tier, share, felled), Double::sum);
    }

    private void writeDown() {
        for (var e : forces.entrySet()) for (FieldForce.Unit u : e.getValue().units()) {
            Double xp = u.squad() == null ? null : lessons.remove(u.squad());
            if (xp != null) for (var o : forces.entrySet()) if (o.getKey() != e.getKey()) e.getValue().learnt(level.getServer(), u.squad(), xp, o.getValue());
        }
    }

    /**
     * Writes down how it ended for the armies that are real, once. One whose players all left it has lost, unless it had already won.
     *
     * @param here the players still on the field, who share what the beaten leave
     */
    void settle(Set<UUID> here) {
        if (settled || !fighting) return;
        settled = true;
        writeDown();
        ranks();
        for (Army a : forces.keySet()) if (outcome(a) == Outcome.WON) {
            Map<UUID, Double> worth = new HashMap<>(stood);
            worth.keySet().removeIf(k -> !here.contains(k) && !lords.contains(k)); // a lord who fought beside them has his part
            byHand.keySet().retainAll(here);
            firstOnThisLand(a, worth);
            AfterBattle.won(level.getServer(), forces.get(a), beaten(a, false), beaten(a, true), worth, byHand);
        }
        boolean left = battle.won() == null && !battle.over();
        for (var e : forces.entrySet()) for (var foe : forces.entrySet()) if (foe.getKey() != e.getKey()) e.getValue().fought(level.getServer(), outcome(e.getKey()), foe.getValue(), left);
    }

    /** Whoever led a real army that beat another real one learns something of the land ({@code CivFirsts}): of friends, each who had a part in it. */
    private void firstOnThisLand(Army a, Map<UUID, Double> worth) {
        if (!(level instanceof FieldLevel f)) return;
        if (forces.entrySet().stream().noneMatch(e -> e.getKey() != a && e.getValue().leaves())) return;
        List<FieldLedger.Own> owns = forces.get(a).owns();
        for (FieldLedger.Own own : owns) {
            if (owns.size() > 1 && worth.getOrDefault(own.leader(), 0.0) <= 0) continue;
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(own.leader());
            if (p != null) dev.primordia.neoforge.progress.CivFirstEvents.battle(p, f.land());
        }
    }

    /** Those who fought against an army and lie knocked out, unit by unit, or with {@code all} the dead too. */
    private List<Captured.Down> beaten(Army by, boolean all) {
        Map<Army, Map<FieldForce.Unit, Integer>> n = new HashMap<>();
        for (Fighter f : all ? fell : hurt) if (f.army != by && soldiers.containsKey(f) && soldiers.get(f).hero() == null) n.computeIfAbsent(f.army, k -> new HashMap<>()).merge(soldiers.get(f).unit(), 1, Integer::sum);
        List<Captured.Down> out = new ArrayList<>();
        n.forEach((army, units) -> units.forEach((unit, k) -> out.add(new Captured.Down(forces.get(army), unit, k))));
        return out;
    }

    /** Whoever leaves in the middle of a battle has lost it, and the others hold the field. */
    private Outcome outcome(Army army) {
        if (battle.won() != null) return battle.won() == army ? Outcome.WON : Outcome.LOST;
        if (battle.over()) return Outcome.DRAWN;
        return led.contains(army) ? Outcome.LOST : Outcome.WON;
    }

    @Nullable
    private Fighter by(@Nullable Entity e) {
        return e == null ? null : fighters.get(e.getUUID());
    }

    /** Has the battle take a player to stand so far in front of a foe, or behind it. False for anyone else. */
    /** What one is at: whom it goes for, and whether it is held, down, or kept from shooting. */
    FieldLessons.At forTestsAt(Entity e) {
        Fighter f = fighters.get(e.getUUID());
        int now = battle.now();
        return new FieldLessons.At(f.foe == null ? null : bodies.get(f.foe), f.held(now), now < f.downUntil, now < keptFrom.getOrDefault(f, Integer.MIN_VALUE / 2) + TechniqueRules.PIN_DOWN_TICKS, f.range() > 0);
    }

    boolean forTestsStand(ServerPlayer p, CreatureEntity foe, double ahead) {
        if (!foes(p, foe).orElse(false)) return false;
        Fighter f = fighters.get(p.getUUID()), o = fighters.get(foe.getUUID());
        f.x = o.x + o.faceX * ahead;
        f.z = o.z + o.faceZ * ahead;
        return true;
    }

    // ---- what it has come to ----------------------------------------------------------------------------------

    boolean over() {
        return battle.over();
    }

    /** Whether a side won; empty for a draw. */
    Optional<FieldSide> won() {
        return Optional.ofNullable(battle.won()).map(a -> a.home);
    }

    void clear() {
        for (LivingEntity b : bodies.values()) if (b instanceof CreatureEntity c) {
            Armies.forget(c);
            c.discard();
        }
        BattleBodies.clear(level, AABB.ofSize(new Vec3(middle, 0, 0), FieldRules.APART / 2.0, 2 * level.getHeight(), FieldRules.APART / 2.0));
    }
}
