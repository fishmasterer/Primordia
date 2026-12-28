package dev.primordia.neoforge.civ.field;

import dev.primordia.core.anim.FightStyle;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.field.FieldSide;
import dev.primordia.core.field.MeetingRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.civ.war.Armies.Outcome;
import dev.primordia.neoforge.civ.war.Captured;
import dev.primordia.neoforge.entity.BattleBodies;
import dev.primordia.neoforge.contest.RingFight;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.Raids;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiConsumer;

/**
 * A fight too small for a battlefield (docs/battlefields.md, "Where they stand"): eight a side step out of their armies'
 * records at the two banners, and the next when one falls. They fight by the rules of a {@link RingFight}, and so does the player; those who shoot
 * and the player's companions have minds of their own. Who falls is written down at once. A friend of the player's town is in it from the moment
 * they, or a companion of theirs, hurt a foe there; it stays the player's fight, and what a friend fells by hand gives its weapons to them.
 */
final class SmallFight {
    /** Ticks between looks, and how many step out on each side at one. */
    static final int LOOK = 10;
    private static final int A_LOOK = 2;
    private static final ResourceLocation ALONE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "chief_alone");
    /** How far above or below their banner they step out at most. */
    private static final int STEP = 3;
    /** Ticks without anybody falling after which whoever can't be reached is brought down. */
    private static final int STUCK = 20 * 20;
    /** How far one looks for somebody to fight. */
    private static final double SIGHT = 48;

    /** Blocks beyond the banners that they may go in the fight. */
    private static final double ROOM = 32;

    /** One who is to fight. */
    private static final class Fighter {
        final FieldSide side;
        final FieldForce.Unit unit;
        @Nullable CreatureEntity body;
        boolean down;

        Fighter(FieldSide side, FieldForce.Unit unit) {
            this.side = side;
            this.unit = unit;
        }
    }

    /**
     * One who leads the foes and comes last, with a few about them, once all the others have fallen. They ask the player whether to settle it
     * between the two of them (docs/roaming-parties.md, "Hideouts").
     *
     * @param squad  the squad they are, of one
     * @param about  how many come with them
     * @param answer ticks they wait for an answer before all of them fight
     * @param health how many times their health they have alone against the player
     * @param blow   how many times as hard they strike then
     * @param asks   puts the question
     */
    record Chief(UUID squad, int about, int answer, double health, double blow, BiConsumer<ServerPlayer, CreatureEntity> asks) {}

    /** How far it is with the chief: not come yet, come and asking, fighting the player alone, or fighting beside the others. */
    private enum Last { WAITS, ASKS, ALONE, ALL }

    final UUID player;
    private final ServerLevel level;
    /** The player's side is NORTH. */
    private final Map<FieldSide, FieldForce> forces = new EnumMap<>(FieldSide.class);
    private final Map<FieldSide, Vec3> banners = new EnumMap<>(FieldSide.class);
    private final List<Fighter> fighters = new ArrayList<>();
    private final Map<UUID, Fighter> bodies = new HashMap<>();
    private final Map<UUID, Double> lessons = new HashMap<>();
    /** Those of each side who were knocked out. */
    private final Map<FieldSide, Map<FieldForce.Unit, Integer>> knocked = new EnumMap<>(FieldSide.class);
    /** Ticks since anybody fell, and since it was over. */
    private int quiet, over;
    @Nullable private final Chief chief;
    /** The chief, who is the last of these, and those who come with them. */
    private final List<Fighter> held = new ArrayList<>();
    private Last last = Last.WAITS;
    private int asking;
    /** Who fights the chief alone: another after they died. */
    @Nullable private ServerPlayer opponent;
    /** The player has nobody with them: it is lost when they die, and nobody's if they get away. */
    private final boolean lone;
    private boolean died;
    /** Friends who have hurt a foe here and are in it now, and the tier of each foe a friend felled. */
    private final Set<UUID> friends = new HashSet<>();
    private final Map<UUID, List<Integer>> byHand = new HashMap<>();
    /** The friends, and everybody's companions, who came into the ring. */
    private final Set<LivingEntity> beside = new HashSet<>();
    /** How they fight hand to hand. */
    private RingFight ring;

    SmallFight(ServerPlayer p, FieldForce own, Vec3 ownBanner, FieldForce foes, Vec3 foesBanner) {
        this(p, own, ownBanner, foes, foesBanner, null);
    }

    SmallFight(ServerPlayer p, FieldForce own, Vec3 ownBanner, FieldForce foes, Vec3 foesBanner, @Nullable Chief chief) {
        this.chief = chief;
        lone = own.count() == 0;
        player = p.getUUID();
        level = p.serverLevel();
        forces.put(FieldSide.NORTH, own);
        forces.put(FieldSide.SOUTH, foes);
        banners.put(FieldSide.NORTH, ownBanner);
        banners.put(FieldSide.SOUTH, foesBanner);
        ring = ring(foesBanner);
        forces.forEach((side, force) -> fighters.addAll(pick(side, force)));
        if (chief != null) {
            List<Fighter> theirs = fighters.stream().filter(f -> f.side == FieldSide.SOUTH && !chief.squad.equals(f.unit.squad())).toList();
            held.addAll(theirs.subList(theirs.size() - Math.min(chief.about, theirs.size()), theirs.size()));
            fighters.stream().filter(f -> f.side == FieldSide.SOUTH && chief.squad.equals(f.unit.squad())).findFirst().ifPresentOrElse(held::add, held::clear); // hurt, they are not there
        }
    }

    private RingFight ring(Vec3 foesBanner) {
        Vec3 own = banners.get(FieldSide.NORTH);
        double wide = own.distanceTo(foesBanner) / 2 + ROOM;
        return new RingFight(level, own.add(foesBanner).scale(0.5), wide, wide, level.getRandom().nextLong());
    }

    /** Every tick: how they fight. */
    void fights() {
        ring.tick(over == 0 && last != Last.ASKS);
    }

    /** Before a blow between two of them lands. */
    void struck(LivingIncomingDamageEvent e) {
        if (over == 0) ring.struck(e);
    }

    /** Whoever is in it now that wasn't, or isn't any more: the player and their companions come and go. */
    private void joins() {
        if (last == Last.ALONE) return;
        for (UUID id : List.copyOf(friends)) {
            ServerPlayer p = level.getServer().getPlayerList().getPlayer(id);
            if (p != null && p.level() == level && p.isAlive() && p.position().distanceTo(banners.get(FieldSide.NORTH)) <= MeetingRules.LEFT) continue;
            friends.remove(id);
            beside.removeIf(e -> {
                if (!id.equals(whose(e))) return false;
                ring.out(e);
                return true;
            });
        }
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, AABB.ofSize(banners.get(FieldSide.NORTH).add(banners.get(FieldSide.SOUTH)).scale(0.5), 2 * SIGHT, 2 * SIGHT, 2 * SIGHT), this::ours)) {
            boolean in = e.isAlive() && foe(FieldSide.SOUTH, e);
            if (in == ring.has(e)) continue;
            if (in) beside.add(e);
            if (!in) ring.out(e);
            else if (e instanceof ServerPlayer p) ring.add(p, side(FieldSide.NORTH));
            else if (e instanceof CreatureEntity c) ring.beside(c, side(FieldSide.NORTH));
        }
    }

    private static int side(FieldSide s) {
        return s == FieldSide.NORTH ? 0 : 1;
    }

    /** Whether one keeps its distance and shoots, and so fights with its own mind. */
    private static boolean shoots(Fighter f) {
        return f.unit.troop().role().range() > 0;
    }

    /** All of them in the order they step out: one of each squad in turn, the best squads first. */
    private static List<Fighter> pick(FieldSide side, FieldForce force) {
        List<FieldForce.Unit> units = force.units().stream().sorted(Comparator.comparingInt((FieldForce.Unit u) -> -u.troop().tier())).toList();
        List<Fighter> out = new ArrayList<>();
        for (int i = 0; out.size() < force.count(); i++) for (FieldForce.Unit u : units)
            if (i < u.count()) out.add(new Fighter(side, u));
        return out;
    }

    boolean has(Entity e) {
        return bodies.containsKey(e.getUUID());
    }

    /** Every {@link #LOOK} ticks. False once everything is put away. */
    boolean tick() {
        quiet += LOOK;
        if (over > 0) {
            over += LOOK;
            if (over < MeetingRules.AFTER) return true;
            clear();
            return false;
        }
        if (!held.isEmpty() && last == Last.WAITS && fighters.stream().allMatch(f -> f.side == FieldSide.NORTH || f.down || held.contains(f))) last = Last.ASKS;
        for (FieldSide side : forces.keySet()) stepOut(side);
        joins();
        for (Fighter f : List.copyOf(fighters)) if (f.body != null && !f.down && (f.body.isRemoved() || !f.body.isAlive())) down(f, false); // gone some other way
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(player);
        boolean here = p != null && p.level() == level && p.position().distanceTo(banners.get(FieldSide.NORTH)) <= MeetingRules.LEFT;
        if (last == Last.ASKS) ask(p);
        if (last == Last.ALONE) {
            if (held.getLast().down) for (Fighter f : held) if (!f.down) down(f, false); // the others give themselves up
            if (!held.getLast().down && (p != opponent || !p.isAlive())) {
                end(FieldSide.SOUTH);
                return true;
            }
        }
        boolean own = beaten(FieldSide.NORTH), foes = beaten(FieldSide.SOUTH);
        if (own || foes) end(own && foes ? null : own ? FieldSide.SOUTH : FieldSide.NORTH);
        else if (!here) end(lone ? null : FieldSide.SOUTH); // whoever leaves their own in the middle of a fight has lost it; one alone has got away
        else if (quiet >= MeetingRules.QUIET) end(null);
        else for (Fighter f : fighters) {
            aim(f, p);
            if (quiet > 0 && quiet % STUCK == 0) reach(f);
        }
        return true;
    }

    /** The chief and those with them have come, and stand there until the player has answered. */
    private void ask(@Nullable ServerPlayer p) {
        CreatureEntity c = held.getLast().body;
        if (c == null || p == null) return;
        if (asking == 0) chief.asks.accept(p, c);
        asking += LOOK;
        quiet = 0;
        if (asking > chief.answer) {
            p.closeContainer(); // the question, if it is still open
            answer(p, false);
        }
    }

    /** What the player says to the chief: the two of them alone, or everybody. */
    void answer(ServerPlayer p, boolean alone) {
        if (last != Last.ASKS || over > 0) return;
        last = alone ? Last.ALONE : Last.ALL;
        opponent = p;
        for (Fighter f : held) if (f.body != null && (!alone || f == held.getLast())) stand(f.body, false);
        for (Fighter f : fighters) if (f.body != null) f.body.setTarget(null);
        CreatureEntity c = held.getLast().body;
        if (!alone || c == null) return;
        times(c, Attributes.MAX_HEALTH, chief.health);
        times(c, Attributes.ATTACK_DAMAGE, chief.blow);
        c.setHealth(c.getMaxHealth());
        ring.tick(false); // the others stand where they are
        ring = ring(banners.get(FieldSide.SOUTH));
        ring.add(p, side(FieldSide.NORTH));
        ring.add(c, side(FieldSide.SOUTH), held.getLast().unit.troop().tier(), FightStyle.of(held.getLast().unit.troop()));
    }

    private static void times(CreatureEntity c, Holder<Attribute> what, double n) {
        AttributeInstance a = c.getAttribute(what);
        if (a != null) a.addOrUpdateTransientModifier(new AttributeModifier(ALONE, n - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    /** Has one stand and wait, out of the fight, or lets them go on. */
    private static void stand(CreatureEntity c, boolean waits) {
        c.setNoAi(waits);
        c.setInvulnerable(waits);
    }

    /** Whether a player would die by the chief they fight alone. They don't, but the fight is lost. */
    boolean spares(ServerPlayer p, @Nullable Entity by) {
        if (last != Last.ALONE || over > 0 || p != opponent || by == null || by != held.getLast().body) return false;
        end(FieldSide.SOUTH);
        return true;
    }

    /** The player died. */
    void died() {
        died = true;
    }

    private boolean beaten(FieldSide side) {
        if (side == FieldSide.NORTH && lone) return died;
        if (side == FieldSide.SOUTH && !held.isEmpty()) return held.stream().allMatch(f -> f.down) && fighters.stream().allMatch(f -> f.side == FieldSide.NORTH || f.down); // to the last
        return MeetingRules.beaten(forces.get(side).count(), (int) fighters.stream().filter(f -> f.side == side && f.down).count());
    }

    private void stepOut(FieldSide side) {
        int left = Math.min(A_LOOK, MeetingRules.STEP_OUT - (int) fighters.stream().filter(f -> f.side == side && f.body != null && !f.down).count());
        for (Fighter f : fighters) {
            if (left <= 0) return;
            if (f.side != side || f.body != null || f.down || last == Last.WAITS && held.contains(f)) continue;
            left--;
            FieldForce force = forces.get(side);
            CreatureEntity c = force.made(level, f.unit).orElse(null);
            if (c == null) {
                f.down = true; // whoever it was is out of the army since
                continue;
            }
            Vec3 at = banners.get(side);
            int n = fighters.indexOf(f) % MeetingRules.STEP_OUT;
            double turn = n * Math.PI * 2 / MeetingRules.STEP_OUT;
            BlockPos spot = BlockPos.containing(at.x + Math.cos(turn) * 3, at.y, at.z + Math.sin(turn) * 3);
            Vec3 to = banners.get(side == FieldSide.NORTH ? FieldSide.SOUTH : FieldSide.NORTH);
            BlockPos ground = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, spot);
            if (Math.abs(ground.getY() - at.y) > STEP) ground = BlockPos.containing(at); // a roof or a pit, where nobody would reach them
            Armies.set(level, c, ground.below());
            c.setYRot((float) Math.toDegrees(Math.atan2(at.x - to.x, to.z - at.z)));
            c.enterBattle(f.unit.troop().tier(), force.healer(level.getServer(), f.unit), true);
            stand(c, last == Last.ASKS && held.contains(f));
            f.body = c;
            bodies.put(c.getUUID(), f);
            if (level.addFreshEntity(c)) {
                c.addTag(Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
                if (shoots(f)) ring.beside(c, side(side));
                else ring.add(c, side(side), f.unit.troop().tier(), FightStyle.of(f.unit.troop()));
            } else {
                bodies.remove(c.getUUID());
                f.down = true;
                Armies.forget(c);
            }
        }
    }

    /** Sends one at the nearest foe, unless it has one. */
    private void aim(Fighter f, ServerPlayer p) {
        CreatureEntity c = f.body;
        if (c == null || f.down || !c.isAlive()) return;
        if (last == Last.ASKS || last == Last.ALONE && f != held.getLast()) { // everybody looks on
            c.setTarget(null);
            c.getNavigation().stop();
            return;
        }
        if (!shoots(f)) {
            c.setTarget(ring.foe(c));
            return;
        }
        if (c.getTarget() != null && c.getTarget().isAlive() && foe(f.side, c.getTarget())) return;
        LivingEntity best = null;
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, c.getBoundingBox().inflate(SIGHT), e -> e.isAlive() && foe(f.side, e)))
            if (best == null || e.distanceToSqr(c) < best.distanceToSqr(c)) best = e;
        c.setTarget(best);
        if (best == null && c.getNavigation().isDone()) {
            Vec3 to = banners.get(f.side == FieldSide.NORTH ? FieldSide.SOUTH : FieldSide.NORTH);
            c.getNavigation().moveTo(to.x, to.y, to.z, 1.1);
        }
    }

    /** A foe of the player's who stands on a ledge, a roof or in a pit where nobody has reached them for long comes to whom they fight. */
    private void reach(Fighter f) {
        CreatureEntity c = f.body;
        LivingEntity to = c == null || f.down || f.side == FieldSide.NORTH ? null : c.getTarget();
        if (to != null && to.isAlive() && to.onGround() && Math.abs(to.getY() - c.getY()) > STEP) Armies.set(level, c, to.blockPosition().below());
    }

    /** Whether somebody of a side may fight this one: the other side's, and for the player's foes the player and their own creatures. */
    private boolean foe(FieldSide side, LivingEntity e) {
        if (last == Last.ALONE && (side == FieldSide.NORTH || !e.getUUID().equals(player))) return false;
        Fighter f = bodies.get(e.getUUID());
        if (f != null) return f.side != side && !f.down;
        return side == FieldSide.SOUTH && ours(e) && !(e instanceof ServerPlayer p && (p.isCreative() || p.isSpectator())) && !(e instanceof CreatureEntity c && c.isDowned());
    }

    private boolean ours(@Nullable Entity e) {
        UUID who = whose(e);
        return who != null && (who.equals(player) || friends.contains(who));
    }

    /** The player somebody is, or who has them as a companion; null for anybody else. */
    @Nullable
    private static UUID whose(@Nullable Entity e) {
        return e instanceof ServerPlayer ? e.getUUID() : e instanceof TamableAnimal a ? a.getOwnerUUID() : null;
    }

    /** Whether somebody is a player, or a player's companion, who has no part in this and can't take one: of another town, or of none. */
    private boolean outsider(Entity e) {
        UUID who = whose(e);
        if (who == null || ours(e)) return false;
        ServerPlayer p = level.getServer().getPlayerList().getPlayer(who);
        return p == null || !RideIn.helps(p, player);
    }

    /** Whether a blow is one among friends, or to or from a player who has no part in this. Either does nothing. */
    boolean friendly(LivingEntity to, @Nullable Entity by) {
        if (by == null || by == to) return false;
        Fighter a = bodies.get(by.getUUID()), b = bodies.get(to.getUUID());
        if (a == null && b == null) return false;
        if (last == Last.ALONE && over == 0) { // nobody else has a part in it
            Fighter c = held.getLast();
            return !(b == c && by.getUUID().equals(player) || a == c && to.getUUID().equals(player));
        }
        Entity other = a == null ? by : b == null ? to : null; // somebody who didn't step out of either army
        if (other != null && outsider(other)) return true;
        if (other != null && (a != null ? a : b).side == FieldSide.NORTH && whose(other) != null) return true; // a friend who has struck nobody yet is one all the same
        FieldSide x = a != null ? a.side : ours(by) ? FieldSide.NORTH : null, y = b != null ? b.side : ours(to) ? FieldSide.NORTH : null;
        return over > 0 || x != null && x == y;
    }

    void took(LivingDamageEvent.Post e) {
        ring.took(e);
        Entity by = e.getSource().getEntity();
        Fighter a = by == null ? null : bodies.get(by.getUUID()), b = bodies.get(e.getEntity().getUUID());
        UUID who = whose(by);
        if (b != null && b.side == FieldSide.SOUTH && over == 0 && last != Last.ALONE && who != null && !who.equals(player) && level.getServer().getPlayerList().getPlayer(who) != null) friends.add(who);
        if (a != null && b != null && a.side != b.side) teach(a, b, e.getNewDamage() / e.getEntity().getMaxHealth(), false);
    }

    private void teach(Fighter by, Fighter to, double share, boolean felled) {
        if (by.unit.squad() != null) lessons.merge(by.unit.squad(), SquadRules.lesson(by.unit.troop().tier(), to.unit.troop().tier(), Math.min(1, share), felled) * MeetingRules.LESSON, Double::sum);
    }

    void fell(CreatureEntity c, @Nullable Entity by, boolean killed) {
        Fighter f = bodies.get(c.getUUID()), a = by == null ? null : bodies.get(by.getUUID());
        if (f == null || f.down) return;
        if (a != null && a.side != f.side) teach(a, f, 0, true);
        UUID who = whose(by);
        if (f.side == FieldSide.SOUTH && who != null && friends.contains(who) && forces.get(f.side).leaves()) byHand.computeIfAbsent(who, k -> new ArrayList<>()).add(f.unit.troop().tier());
        down(f, killed);
    }

    private void down(Fighter f, boolean killed) {
        f.down = true;
        if (f.body != null) ring.out(f.body);
        quiet = 0;
        if (!killed) knocked.computeIfAbsent(f.side, s -> new java.util.LinkedHashMap<>()).merge(f.unit, 1, Integer::sum);
        forces.get(f.side).fell(level.getServer(), f.unit, killed);
    }

    /** It is decided, or with null it isn't and both go their way. */
    private void end(@Nullable FieldSide won) {
        over = 1;
        for (Fighter f : fighters) if (f.body != null) {
            f.body.setTarget(null);
            if (f.side == won && !f.down && f.body.isAlive()) f.body.celebrate();
        }
        forces.forEach((side, force) -> {
            for (FieldForce.Unit u : force.units()) {
                Double xp = u.squad() == null ? null : lessons.remove(u.squad());
                if (xp != null) force.learnt(level.getServer(), u.squad(), xp, forces.get(side == FieldSide.NORTH ? FieldSide.SOUTH : FieldSide.NORTH));
            }
        });
        if (won != null) {
            FieldSide lost = won == FieldSide.NORTH ? FieldSide.SOUTH : FieldSide.NORTH;
            Map<FieldForce.Unit, Integer> all = new java.util.LinkedHashMap<>();
            for (Fighter f : fighters) if (f.side == lost && f.down) all.merge(f.unit, 1, Integer::sum);
            AfterBattle.won(level.getServer(), forces.get(won), down(lost, knocked.getOrDefault(lost, Map.of())), down(lost, all), null, won == FieldSide.NORTH ? byHand : Map.of());
        }
        forces.forEach((side, force) -> {
            force.fought(level.getServer(), won == null ? Outcome.DRAWN : won == side ? Outcome.WON : Outcome.LOST, forces.get(side == FieldSide.NORTH ? FieldSide.SOUTH : FieldSide.NORTH));
        });
    }

    private List<Captured.Down> down(FieldSide side, Map<FieldForce.Unit, Integer> n) {
        return n.entrySet().stream().map(e -> new Captured.Down(forces.get(side), e.getKey(), e.getValue())).toList();
    }

    boolean forTestsIn(LivingEntity e) {
        return ring.has(e);
    }

    boolean forTestsOurs(LivingEntity e) {
        return bodies.get(e.getUUID()) instanceof Fighter f && f.side == FieldSide.NORTH;
    }

    boolean decided() {
        return over > 0;
    }

    /** Puts everybody away: they are a record again. */
    void clear() {
        if (over == 0) end(null);
        for (Fighter f : fighters) if (f.body != null) {
            Armies.forget(f.body);
            if (!f.body.isRemoved()) f.body.discard();
        }
        for (Vec3 at : banners.values()) BattleBodies.clear(level, AABB.ofSize(at, 2 * SIGHT + 32, 2 * level.getHeight(), 2 * SIGHT + 32));
    }
}
