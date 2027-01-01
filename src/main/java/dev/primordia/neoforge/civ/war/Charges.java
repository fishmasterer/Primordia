package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.AssaultRules;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.core.civ.war.SiegeTuning;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Those who beat at a shut gate or at the Hall's doors (docs/sieges.md, "Rammers"): a body that rams draws back, runs in and strikes with all its
 * weight, and one that is hurt on the way loses that charge. The others strike with their own blows. Only so many have room before it at once.
 */
final class Charges {
    /** How near a gate somebody counts as at it, and how far from it one draws back to. */
    static final double REACH = 7;
    private static final int BACK = 6;
    /** Ticks of a charge that are the run at the gate, and how near one has to be to strike. */
    private static final int RUN = 2 * SiegeRules.SECOND;
    private static final double STRIKES = SiegeRules.AT_GATE;

    /** Ticks since each last struck or was held up. */
    private final Map<UUID, Integer> since = new HashMap<>();
    /** When each player last rammed, in the world's ticks. */
    private final Map<UUID, Long> players = new HashMap<>();

    /**
     * One second of those before a gate. Returns their blows.
     *
     * @param at   the ground before it
     * @param away the way out from it
     * @param ram  how many who ram have room at once, and {@code all} how many strike in all
     */
    List<Double> second(ServerLevel level, List<LivingEntity> attackers, Vec3 at, Vec3 away, int ram, int all) {
        List<LivingEntity> there = attackers.stream().filter(a -> !(a instanceof Player) && a.getVehicle() == null && a.isAlive() && Math.abs(a.getY() - at.y) <= 6 && Sieges.flat(a.position(), at) <= REACH
                && !(a instanceof Mob m && fights(m.getTarget())) && a.getAttributes().hasAttribute(Attributes.ATTACK_DAMAGE)).toList();
        Map<LivingEntity, Limbs> limbs = new HashMap<>();
        for (LivingEntity a : there) limbs.put(a, Limbs.of(a));
        // Who has begun keeps its place.
        List<LivingEntity> rams = there.stream().filter(a -> limbs.get(a).ram() > 0).sorted(Comparator.comparing((LivingEntity a) -> !since.containsKey(a.getUUID())).thenComparingDouble(a -> Sieges.flat(a.position(), at))).limit(ram).toList();
        since.keySet().removeIf(id -> there.stream().anyMatch(a -> a.getUUID().equals(id)) && rams.stream().noneMatch(a -> a.getUUID().equals(id)));
        List<Double> out = new ArrayList<>();
        int every = SiegeTuning.now().ramCharge() * SiegeRules.SECOND;
        Vec3 side = new Vec3(-away.z, 0, away.x);
        for (int i = 0; i < rams.size(); i++) {
            LivingEntity a = rams.get(i);
            int t = hurt(a) ? 0 : since.getOrDefault(a.getUUID(), 0) + SiegeRules.SECOND;
            if (t >= every && Sieges.flat(a.position(), at) <= STRIKES + a.getBbWidth() / 2) {
                a.swing(InteractionHand.MAIN_HAND);
                out.add(AssaultRules.charge(limbs.get(a).ram(), limbs.get(a).both()));
                t = 0;
            }
            since.put(a.getUUID(), t);
            if (!(a instanceof Mob m)) continue;
            boolean runs = t >= every - RUN;
            Vec3 to = at.add(side.scale((i - (rams.size() - 1) / 2.0) * 1.5)).add(away.scale(runs ? -1 : BACK - 2));
            m.getNavigation().moveTo(to.x, to.y, to.z, runs ? 1.7 : 1.1);
        }
        there.stream().filter(a -> !rams.contains(a) && Sieges.flat(a.position(), at) <= STRIKES).sorted(Comparator.comparingDouble(a -> Sieges.flat(a.position(), at))).limit(Math.max(0, all - rams.size())).forEach(a -> {
            a.swing(InteractionHand.MAIN_HAND);
            out.add(AssaultRules.onGate(a.getAttributeValue(Attributes.ATTACK_DAMAGE)));
        });
        return out;
    }

    /** Whether whoever one goes for is still a foe to fight. */
    private static boolean fights(@Nullable LivingEntity foe) {
        return foe != null && foe.isAlive() && !(foe instanceof CreatureEntity c && c.isDowned());
    }

    /** Whether somebody has just struck or shot at it. */
    private static boolean hurt(LivingEntity a) {
        return a.getLastHurtByMob() != null && a.tickCount - a.getLastHurtByMobTimestamp() < SiegeTuning.now().ramFlinch() * SiegeRules.SECOND;
    }

    /** What a player's own charge takes, or 0 if this blow is none: they run at it with a body that rams, and not sooner than another could. */
    double player(ServerPlayer p) {
        long now = p.level().getGameTime();
        if (!p.isSprinting() || now - players.getOrDefault(p.getUUID(), Long.MIN_VALUE / 2) < SiegeTuning.now().ramCharge() * (long) SiegeRules.SECOND) return 0;
        Limbs l = Limbs.of(p);
        if (l.ram() <= 0) return 0;
        players.put(p.getUUID(), now);
        return AssaultRules.charge(l.ram(), l.both());
    }
}
