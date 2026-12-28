package dev.primordia.neoforge.tribe;

import dev.primordia.core.anim.Activity;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.PartyRules;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.companion.ChampionRules;
import dev.primordia.core.companion.CombatRules;
import dev.primordia.core.field.MeetingRules;
import dev.primordia.core.tribe.RivalTribe;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.field.Meetings;
import dev.primordia.neoforge.civ.war.Armies;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.BattleBodies;
import dev.primordia.neoforge.entity.BattleFallEvent;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.Raids;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.ai.attributes.Attribute;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * A player's party beside them against the people of a tribe's camp (docs/villages.md, "Your troops"). Eight step out of the
 * party's record at its banner, and the next when one falls. It begins when the player strikes one of the camp or raids it, and
 * whoever falls is written down at once.
 */
public final class CampFight {
    private static final ResourceLocation MATCH = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "camp_fight");
    /** Ticks between looks, and how many step out at one. */
    private static final int LOOK = 10, A_LOOK = 2;
    /** Ticks without a blow after which it is over, and for which the camp has to be empty for it to be won. */
    private static final int QUIET = 30 * 20, EMPTY = 3 * 20;
    /** How far from the camp they fight, and how far they stray from their leader with nobody to fight. */
    private static final double REACH = 48, KEEPS_UP = 6;
    /** So many go for one at no cost; each more makes it count as this many blocks further off. */
    private static final int TOGETHER = 2;
    private static final double CROWDED = 6;
    /** How much harder they strike here: enough that 24 of the lowest troops beat a camp and lose about a fifth. */
    private static final double BLOW = 2;
    /** What one of the camp and its chief count as when they teach a troop something. */
    private static final int FOLK_TIER = 1, CHIEF_TIER = 3;

    private record Key(UUID rival, UUID player) {}

    /** How long one picks something up or sets it down as they loot, and the most it takes over the way there. */
    private static final int HANDS = 2 * 20, WAY = 12 * 20;
    /** How far from the Totem they look for things to take, in blocks. */
    private static final int[] HUTS = {6, 13};
    /** For how long after the raid last said so they loot. */
    private static final int LOOTS = 2 * 20;

    /** One in the world, and the stack it is of. */
    private static final class Body {
        final UUID stack;
        final int tier;
        final CreatureEntity creature;
        /** As they loot: where it goes, whether with something in its hands, and the ticks until it is there or done there. */
        @Nullable Vec3 to;
        boolean laden, there;
        int left;

        Body(UUID stack, int tier, CreatureEntity creature) {
            this.stack = stack;
            this.tier = tier;
            this.creature = creature;
        }

        CreatureEntity creature() {
            return creature;
        }
    }

    private static final ServerScoped<Map<Key, CampFight>> FIGHTS = ServerScoped.of(LinkedHashMap::new); // memory-only: a restart ends the fight; who fell is written down already

    private final Key key;
    private final Party party;
    private final ServerLevel level;
    private final RivalTribe tribe;
    private final Vec3 camp;
    /** How many came who could fight, and how many of them fell. */
    private int came, fallen;
    /** Ticks since the last blow, since the camp was empty, and since it was decided; and those for which they still loot. */
    private int quiet, empty, over, loots;
    private final Map<UUID, Body> bodies = new LinkedHashMap<>();
    private final Map<UUID, Double> lessons = new HashMap<>();
    /** Those who fell, until everybody is put away. */
    private final List<CreatureEntity> down = new ArrayList<>();

    private CampFight(Key key, Party party, ServerLevel level, RivalTribe tribe, int came) {
        this.key = key;
        this.party = party;
        this.level = level;
        this.tribe = tribe;
        this.camp = Vec3.atBottomCenterOf(RivalCamps.campPos(tribe));
        this.came = came;
    }

    static void register() {
        WorldClock.every(LOOK, server -> FIGHTS.get().values().removeIf(f -> !f.tick()));
        NeoForge.EVENT_BUS.addListener((BattleFallEvent e) -> of(e.troop()).ifPresent(f -> f.fell(e.troop(), e.killed())));
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (!FIGHTS.get().isEmpty() && e.getSource().getEntity() != null && friendly(e.getEntity(), e.getSource().getEntity())) e.setCanceled(true);
        });
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post e) -> {
            if (!(e.getEntity() instanceof CreatureEntity c) || c.level().isClientSide()) return;
            Entity by = e.getSource().getEntity();
            if (by instanceof ServerPlayer p) RivalCamps.rivalOf(c).flatMap(id -> RivalSavedData.get(p.server).get(id))
                    .filter(r -> RivalCamps.folk(p.server, r.id()).contains(c)).ifPresent(r -> join(p, r));
            if (by != null) of(by).ifPresent(f -> f.struck(by, c, e.getNewDamage()));
            of(c).ifPresent(f -> f.quiet = 0);
        });
    }

    private static Optional<CampFight> of(Entity e) {
        for (CampFight f : FIGHTS.get().values()) if (f.bodies.containsKey(e.getUUID())) return Optional.of(f);
        return Optional.empty();
    }

    /** Whether a party fights in a camp now. */
    public static boolean fights(UUID party) {
        return FIGHTS.get().values().stream().anyMatch(f -> f.party.id().equals(party));
    }

    /** The player whose troop this is, if it fights in a camp now. */
    @Nullable
    static ServerPlayer leader(Entity e) {
        return of(e).map(f -> f.level.getServer().getPlayerList().getPlayer(f.key.player)).orElse(null);
    }

    /** A player fights the people of a camp: their party, if it is with them, joins in, or goes on. An ally's camp it leaves alone. */
    static void join(ServerPlayer p, RivalTribe r) {
        CampFight on = FIGHTS.get().get(new Key(r.id(), p.getUUID()));
        if (on != null) {
            on.quiet = 0;
            if (on.over > 0 && !RivalCamps.folk(p.server, r.id()).isEmpty()) on.again(Armies.number(p.server, on.party)); // more of the camp are back
            return;
        }
        begin(p, r).ifPresent(f -> Notify.bar(p, Notify.Tone.NEWS, "tribe.camp_fight.joins"));
    }

    /** The camp is beaten and a raid takes its goods: their party carries them to the Totem, if it is with them. Say so each second. */
    static void loot(ServerPlayer p, RivalTribe r) {
        CampFight f = FIGHTS.get().get(new Key(r.id(), p.getUUID()));
        if (f == null) {
            f = begin(p, r).orElse(null);
            if (f != null) f.over = 1; // they have nobody left to fight
        }
        if (f != null) f.loots = LOOTS;
    }

    private static Optional<CampFight> begin(ServerPlayer p, RivalTribe r) {
        if (r.won() || Meetings.fightsHere(p.getUUID()) || RivalCamps.holdsOff(p.server, r.id())) return Optional.empty();
        Party party = Armies.with(p).orElse(null);
        if (party == null || fights(party.id())) return Optional.empty();
        int fit = Armies.number(p.server, party);
        if (fit <= 0) return Optional.empty();
        CampFight f = new CampFight(new Key(r.id(), p.getUUID()), party, p.serverLevel(), r, fit);
        FIGHTS.get().put(f.key, f);
        return Optional.of(f);
    }

    private void again(int fit) {
        came = fit;
        fallen = quiet = empty = over = loots = 0;
        for (Body b : bodies.values()) {
            b.creature.setActivity(Activity.NONE);
            b.to = null;
        }
    }

    /** False once everybody is put away. */
    private boolean tick() {
        MinecraftServer server = level.getServer();
        if (loots > 0 && over > 0 && !MeetingRules.beaten(came, fallen)) {
            loots -= LOOK;
            if (server.getPlayerList().getPlayer(key.player) instanceof ServerPlayer p && p.level() == level) {
                for (int i = 0; i < A_LOOK && bodies.size() < MeetingRules.STEP_OUT; i++) if (!stepOut(p)) break;
                bodies.values().removeIf(b -> b.creature.isRemoved() || !b.creature.isAlive());
                bodies.values().forEach(this::carry);
                return true;
            }
        }
        if (over > 0) {
            over += LOOK;
            if (over < MeetingRules.AFTER) return true;
            clear();
            return false;
        }
        for (Body b : List.copyOf(bodies.values())) if (b.creature.isRemoved() || !b.creature.isAlive()) fell(b.creature, false); // gone some other way
        ServerPlayer p = server.getPlayerList().getPlayer(key.player);
        List<CreatureEntity> foes = RivalCamps.folk(server, key.rival).stream().filter(c -> c.level() == level && !c.isDowned() && c.position().closerThan(camp, REACH)).toList();
        quiet += LOOK;
        empty = foes.isEmpty() ? empty + LOOK : 0;
        boolean here = p != null && p.level() == level && p.isAlive() && !p.isSpectator() && p.position().closerThan(camp, PartyRules.WITH);
        if (!here || quiet >= QUIET || RivalCamps.holdsOff(server, key.rival) || Armies.with(p).filter(x -> x.id().equals(party.id())).isEmpty()) {
            learn();
            clear();
            return false;
        }
        if (MeetingRules.beaten(came, fallen)) end(Armies.Outcome.LOST);
        else if (empty >= EMPTY) {
            if (bodies.isEmpty()) return false; // it was over before any of them came
            end(Armies.Outcome.WON);
        } else {
            if (!foes.isEmpty()) for (int i = 0; i < A_LOOK && bodies.size() < MeetingRules.STEP_OUT; i++) if (!stepOut(p)) break;
            for (Body b : bodies.values()) aim(b.creature, p, foes);
            for (CreatureEntity c : foes) if (c.getTarget() == null && !c.champion().on() && !RivalCamps.running(server, key.rival)) c.setTarget(nearest(c));
        }
        return true;
    }

    /** The next of them steps out at the banner, or beside their leader, from the best stack that has somebody left. */
    private boolean stepOut(ServerPlayer p) {
        Vec3 from = Armies.bearer(party.id()).filter(b -> b.level() == level && b.position().closerThan(p.position(), REACH)).map(Entity::position)
                .orElse(p.onGround() || p.isInWater() ? p.position() : null);
        if (from == null) return false; // its leader flies and the banner isn't there yet
        Armies.Unit next = Armies.units(level.getServer(), party).stream()
                .filter(u -> u.fit() > bodies.values().stream().filter(b -> b.stack.equals(u.squad().id())).count())
                .max(Comparator.comparingInt(u -> u.squad().rank().tier())).orElse(null);
        CreatureEntity c = next == null ? null : Armies.fighter(level, party, next.squad().id()).orElse(null);
        if (c == null) return false;
        double turn = bodies.size() * Math.PI * 2 / MeetingRules.STEP_OUT;
        c.moveTo(from.x + Math.cos(turn) * 1.8, from.y, from.z + Math.sin(turn) * 1.8, p.getYRot(), 0);
        if (!level.noCollision(c)) c.moveTo(from.x, from.y, from.z, p.getYRot(), 0);
        c.enterBattle(next.squad().rank().tier(), Armies.healer(level.getServer(), party), true);
        match(c);
        bodies.put(c.getUUID(), new Body(next.squad().id(), next.squad().rank().tier(), c));
        if (level.addFreshEntity(c)) {
            c.addTag(Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
            return true;
        }
        bodies.remove(c.getUUID());
        Armies.forget(c);
        return false;
    }

    /** The camp's people have a wild creature's health, so its foes have too, and strike the harder for it. */
    private static void match(CreatureEntity c) {
        more(c, Attributes.MAX_HEALTH, CombatRules.WILD_HEALTH_MULTIPLIER);
        more(c, Attributes.ATTACK_DAMAGE, BLOW);
        c.setHealth(c.getMaxHealth());
    }

    private static void more(CreatureEntity c, Holder<Attribute> what, double times) {
        AttributeInstance a = c.getAttribute(what);
        if (a != null) a.addOrUpdateTransientModifier(new AttributeModifier(MATCH, times - 1, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL));
    }

    /** Sends one at the nearest of the camp, spread out over them, or back to its leader. Its champion has room for a few only, as for the player's kin. */
    private void aim(CreatureEntity c, ServerPlayer p, List<CreatureEntity> foes) {
        if (c.getTarget() instanceof CreatureEntity f && foes.contains(f)) return;
        c.setTarget(foes.stream().filter(f -> !f.champion().on() || on(f) < ChampionRules.KIN_PLACES)
                .min(Comparator.comparingDouble(f -> f.distanceTo(c) + CROWDED * Math.max(0, on(f) + 1 - TOGETHER))).orElse(null));
        if (c.getTarget() == null && c.getNavigation().isDone() && c.distanceTo(p) > KEEPS_UP) c.getNavigation().moveTo(p, 1.15);
    }

    /** One look of somebody who loots: to a hut, picks something up, and sets it down by the Totem. */
    private void carry(Body b) {
        CreatureEntity c = b.creature;
        c.setTarget(null);
        b.left -= LOOK;
        if (b.to == null || b.there && b.left <= 0) {
            if (b.to != null) b.laden = !b.laden;
            double turn = level.random.nextDouble() * Math.PI * 2, out = b.laden ? 2.5 : HUTS[0] + level.random.nextInt(HUTS[1] - HUTS[0] + 1);
            BlockPos at = BlockPos.containing(camp.x + Math.cos(turn) * out, camp.y, camp.z + Math.sin(turn) * out);
            b.to = Vec3.atBottomCenterOf(tribe.dwelling().buildable() ? Rivals.stand(level, at.getX(), at.getZ(), tribe.camp().y()) : at);
            b.there = false;
            b.left = WAY;
            c.setActivity(Activity.NONE);
        }
        if (!b.there && (b.left <= 0 || c.position().closerThan(b.to, 2))) { // whatever it couldn't get to, it finds something where it is
            b.there = true;
            b.left = HANDS;
            c.getNavigation().stop();
            c.setActivity(b.laden ? Activity.GIVE : Activity.LIFT);
            level.playSound(null, c.blockPosition(), b.laden ? SoundEvents.WOOD_PLACE : SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.5f, 0.8f);
        }
        if (!b.there && c.getNavigation().isDone()) c.getNavigation().moveTo(b.to.x, b.to.y, b.to.z, 1);
    }

    private long on(CreatureEntity foe) {
        return bodies.values().stream().filter(b -> b.creature.getTarget() == foe).count();
    }

    @Nullable
    private CreatureEntity nearest(CreatureEntity to) {
        return bodies.values().stream().map(Body::creature).filter(c -> c.isAlive() && c.distanceTo(to) <= RivalCamps.SHOW_RANGE / 2.0 && to.canAttack(c)).min(Comparator.comparingDouble(to::distanceToSqr)).orElse(null);
    }

    /** One of them struck one of the camp, which teaches its stack something. */
    private void struck(Entity by, CreatureEntity to, float damage) {
        quiet = 0;
        Body b = bodies.get(by.getUUID());
        if (RivalCamps.rivalOf(to).filter(key.rival::equals).isEmpty()) return;
        lessons.merge(b.stack, SquadRules.lesson(b.tier, RivalCamps.isChief(to) ? CHIEF_TIER : FOLK_TIER, damage / to.getMaxHealth(), to.isDeadOrDying()) * MeetingRules.LESSON, Double::sum);
    }

    private void fell(CreatureEntity c, boolean killed) {
        Body b = bodies.remove(c.getUUID());
        if (b == null || over > 0) return;
        fallen++;
        quiet = 0;
        Armies.fell(level.getServer(), party, b.stack, killed);
        down.add(c);
    }

    private void learn() {
        lessons.forEach((stack, xp) -> Armies.learnt(level.getServer(), party, stack, xp));
        lessons.clear();
    }

    private void end(Armies.Outcome how) {
        over = 1;
        learn();
        for (Body b : bodies.values()) {
            b.creature.setTarget(null);
            if (how == Armies.Outcome.WON) b.creature.celebrate();
        }
        Armies.fought(level.getServer(), party, how);
    }

    /** Whether a blow is one among those who attack the same camp, which does nothing. */
    private static boolean friendly(LivingEntity to, Entity by) {
        if (by == to) return false;
        CampFight f = of(to).or(() -> of(by)).orElse(null);
        return f != null && side(f.key.rival, to) && side(f.key.rival, by);
    }

    private static boolean side(UUID rival, Entity e) {
        for (CampFight f : FIGHTS.get().values()) if (f.key.rival.equals(rival)
                && (f.bodies.containsKey(e.getUUID()) || f.key.player.equals(e.getUUID()) || e instanceof TamableAnimal a && f.key.player.equals(a.getOwnerUUID()))) return true;
        return false;
    }

    /** Puts everybody away: they are a record again. */
    private void clear() {
        for (Body b : bodies.values()) down.add(b.creature);
        bodies.clear();
        for (CreatureEntity c : down) {
            Armies.forget(c);
            if (!c.isRemoved()) c.discard();
        }
        down.clear();
        BattleBodies.clear(level, new AABB(camp, camp).inflate(PartyRules.WITH));
    }

    // ---- for tests --------------------------------------------------------------------------------------------------

    /** Those of a player's party who fight in a camp now. */
    public static List<CreatureEntity> forTestsOut(ServerPlayer p) {
        return FIGHTS.get().values().stream().filter(f -> f.key.player.equals(p.getUUID())).flatMap(f -> f.bodies.values().stream()).map(Body::creature).toList();
    }
}
