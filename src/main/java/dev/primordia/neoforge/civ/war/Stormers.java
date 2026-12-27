package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.Town;
import dev.primordia.core.civ.war.Party;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.neoforge.entity.BattleBodies;
import dev.primordia.neoforge.entity.BattleFallEvent;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.nest.Raids;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The troops of the besiegers' parties in an assault (docs/sieges.md): so many step out of the record beside their leader, and the
 * next when one falls. They go for the defenders, beat at a gate that is shut and else keep up with their leader. Who falls is
 * written down at once.
 */
final class Stormers {
    /** The most in the city at one time, all parties together, and how many step out in a second. */
    static final int OUT = 12, A_SECOND = 2;
    /** How far one looks for a defender, how far above or below itself, and how far it lets its leader get. */
    private static final double SIGHT = 20, HEIGHT = 5, KEEPS_UP = 6;

    /** One in the world: whose party, which of its stacks, and who leads it. */
    private record Body(Party party, Squad stack, UUID leader, CreatureEntity creature) {}

    private final Map<UUID, Body> bodies = new LinkedHashMap<>();
    /** Those who fell, until everybody is put away. */
    private final List<CreatureEntity> down = new ArrayList<>();
    @Nullable
    private ServerLevel level;
    @Nullable
    private AABB area;

    static void register() {
        NeoForge.EVENT_BUS.addListener((BattleFallEvent e) -> {
            for (Sieges.Night n : Sieges.nights().values()) n.stormers.fell(e.troop(), e.killed());
        });
        NeoForge.EVENT_BUS.addListener((LivingIncomingDamageEvent e) -> {
            if (e.getSource().getEntity() != null) for (Sieges.Night n : Sieges.nights().values()) if (n.stormers.friendly(n, e.getEntity(), e.getSource().getEntity())) e.setCanceled(true);
        });
    }

    boolean has(Entity e) {
        return bodies.containsKey(e.getUUID());
    }

    int count() {
        return bodies.size();
    }

    List<CreatureEntity> all() {
        return bodies.values().stream().map(Body::creature).toList();
    }

    /** One second: some step out, everyone is sent somewhere, and all of them count among the {@code attackers}. */
    void tick(ServerLevel level, Sieges.Siege s, Sieges.Geo g, Sieges.Night n, Town t, List<LivingEntity> attackers) {
        this.level = level;
        area = g.area();
        for (Body b : List.copyOf(bodies.values())) if (b.creature.isRemoved() || !b.creature.isAlive()) fell(b.creature, false); // gone some other way
        List<ServerPlayer> leaders = attackers.stream().filter(ServerPlayer.class::isInstance).map(ServerPlayer.class::cast).toList();
        int more = A_SECOND;
        for (ServerPlayer p : leaders) {
            Party party = Armies.with(p).filter(x -> x.town().equals(t.id())).orElse(null);
            while (party != null && more > 0 && bodies.size() < OUT && stepOut(level, p, party)) more--;
        }
        List<CreatureEntity> foes = CityGuards.standing(level, n);
        for (Body b : bodies.values()) {
            if (!(level.getEntity(b.leader) instanceof ServerPlayer p) || !p.isAlive() || !area.contains(p.position())) {
                b.creature.setTarget(null);
                continue; // they hold where they are until somebody leads them again
            }
            order(b.creature, p, s, g, foes);
        }
        for (Body b : bodies.values()) {
            attackers.add(b.creature);
            n.attackers.add(b.creature.getUUID());
        }
    }

    /** The next of a party steps out beside its leader, from the best stack that has somebody left. */
    private boolean stepOut(ServerLevel level, ServerPlayer p, Party party) {
        Armies.Unit next = Armies.units(level.getServer(), party).stream()
                .filter(u -> u.fit() > bodies.values().stream().filter(b -> b.party.id().equals(party.id()) && b.stack.id().equals(u.squad().id())).count())
                .max(Comparator.comparingInt(u -> u.squad().rank().tier())).orElse(null);
        CreatureEntity c = next == null ? null : Armies.fighter(level, party, next.squad().id()).orElse(null);
        if (c == null) return false;
        double turn = bodies.size() * Math.PI * 2 / 6;
        Vec3 at = p.position().add(Math.cos(turn) * 1.5, 0, Math.sin(turn) * 1.5);
        c.moveTo(at.x, at.y, at.z, p.getYRot(), 0);
        if (!level.noCollision(c)) c.moveTo(p.getX(), p.getY(), p.getZ(), p.getYRot(), 0);
        c.enterBattle(next.squad().rank().tier(), Armies.healer(level.getServer(), party), true);
        c.setNoAi(false);
        bodies.put(c.getUUID(), new Body(party, next.squad(), p.getUUID(), c));
        if (level.addFreshEntity(c)) {
            c.addTag(Raids.RAIDER_TAG); // keeps plant-eaters from fleeing people
            return true;
        }
        bodies.remove(c.getUUID());
        Armies.forget(c);
        return false;
    }

    /** At a defender near it, else at the nearest gate that is shut while its leader is outside, else after its leader. */
    private static void order(CreatureEntity c, ServerPlayer p, Sieges.Siege s, Sieges.Geo g, List<CreatureEntity> foes) {
        if (c.getTarget() instanceof CreatureEntity f && f.isAlive() && !f.isDowned() && foes.contains(f)) return;
        CreatureEntity foe = foes.stream().filter(f -> f.distanceTo(c) <= SIGHT && Math.abs(f.getY() - c.getY()) <= HEIGHT).min(Comparator.comparingDouble(f -> f.distanceToSqr(c))).orElse(null);
        c.setTarget(foe);
        if (foe != null) return;
        Vec3 to = p.position();
        double near = KEEPS_UP;
        if (g.walled() && !Sieges.anyOpen(s.open) && Math.max(Math.abs(p.getX() - g.x()), Math.abs(p.getZ() - g.z())) > g.ring()) {
            to = java.util.Arrays.stream(SiegeRules.Gate.values()).map(x -> g.face(x, 2)).min(Comparator.comparingDouble(v -> v.distanceToSqr(p.position()))).orElse(to);
            near = 1.5;
        }
        if (c.position().distanceTo(to) > near) c.getNavigation().moveTo(to.x, to.y, to.z, 1.15);
    }

    private void fell(CreatureEntity c, boolean killed) {
        Body b = bodies.remove(c.getUUID());
        if (b == null || level == null) return;
        Armies.fell(level.getServer(), b.party, b.stack.id(), killed);
        down.add(c);
    }

    /** Whether a blow is one among the besiegers, which does nothing. */
    private boolean friendly(Sieges.Night n, LivingEntity to, Entity by) {
        if (!has(by) && !has(to) || by == to) return false;
        return n.attackers.contains(by.getUUID()) && n.attackers.contains(to.getUUID());
    }

    /** What the besiegers' troops learnt from the defenders who lie there, shared among those of each party who came. */
    void taught(ServerLevel level, List<Squad> fallen) {
        Map<UUID, Party> parties = new LinkedHashMap<>();
        for (Body b : bodies.values()) parties.putIfAbsent(b.party.id(), b.party);
        for (Party p : parties.values()) {
            List<Armies.Unit> units = Armies.units(level.getServer(), Armies.get(level.getServer(), p.id()).orElse(p));
            int all = units.stream().mapToInt(Armies.Unit::fit).sum();
            for (Armies.Unit u : units) if (all > 0 && u.fit() > 0) {
                double xp = 0;
                for (Squad f : fallen) xp += SquadRules.lesson(u.squad().rank().tier(), f.rank().tier(), 1, true);
                Armies.learnt(level.getServer(), p, u.squad().id(), xp * u.fit() / all / parties.size());
            }
        }
    }

    /** Puts everybody away: they are a record again. */
    void clear(ServerLevel level) {
        for (Body b : bodies.values()) down.add(b.creature);
        bodies.clear();
        for (CreatureEntity c : down) {
            Armies.forget(c);
            if (!c.isRemoved()) c.discard();
        }
        down.clear();
        if (area != null) BattleBodies.clear(level, area);
        area = null;
    }
}
