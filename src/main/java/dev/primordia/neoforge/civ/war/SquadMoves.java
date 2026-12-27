package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.Troop;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.tribe.TribeSavedData;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * What a troop's traits do in a fight at home ({@link Troop.Trait}, {@link SquadRules#edge}): who does more to whom from the
 * front, the shielded against shots, a flank, and the first blow of a charge.
 */
public final class SquadMoves {
    private SquadMoves() {}

    /** When a troop last struck anybody: it must have been out of the fight a while to charge again. */
    private static final ServerScoped<Map<UUID, Long>> STRUCK = ServerScoped.of(HashMap::new); // memory-only: a charge lasts a moment

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SquadMoves::edge);
        NeoForge.EVENT_BUS.addListener(SquadMoves::charge);
        NeoForge.EVENT_BUS.addListener(SquadMoves::learn);
        dev.primordia.neoforge.clock.WorldClock.every(200, server -> {
            long now = server.overworld().getGameTime();
            STRUCK.get().values().removeIf(at -> now - at > SquadRules.CHARGE_REST);
        });
    }

    private static Troop troop(Entity e) {
        return e instanceof CreatureEntity ? GuardPosts.troopOf(e).orElse(null) : null;
    }

    private static void edge(LivingIncomingDamageEvent e) {
        Entity by = e.getSource().getEntity();
        if (by == null || by.level().isClientSide || by.level() instanceof dev.primordia.neoforge.civ.field.FieldLevel) return; // a battle has rules of its own (core.battle.Blows)
        Troop from = troop(by), to = troop(e.getEntity());
        if (from == null && to == null) return;
        boolean front = front(e.getEntity(), by.position());
        double k = from != null && to != null ? SquadRules.edge(from.role(), to.role(), front)
                // Raiders and beasts have no traits, but a shield stops their shots and their backs can be struck all the same.
                : from != null ? front ? 1 : dev.primordia.core.civ.war.SquadTuning.now().flank()
                : front && to.role().has(Troop.Trait.SHIELDED) && e.getSource().getDirectEntity() instanceof Projectile ? SquadRules.SHIELDED_SHOTS : 1;
        if (k != 1) e.setAmount((float) (e.getAmount() * k));
    }

    /** Whether {@code from} is on the side its body faces: within 100 degrees either way, as its shoulders are its front too. */
    private static boolean front(LivingEntity of, Vec3 from) {
        double dx = from.x - of.getX(), dz = from.z - of.getZ(), yaw = Math.toRadians(of.yBodyRot), far = Math.sqrt(dx * dx + dz * dz);
        return far < 0.1 || (-Math.sin(yaw) * dx + Math.cos(yaw) * dz) / far >= SquadRules.FRONT;
    }

    /** While a town's alarm lasts, its squads learn from each blow and shot that lands on another creature. */
    private static void learn(LivingDamageEvent.Post e) {
        if (!(e.getSource().getEntity() instanceof CreatureEntity c) || c.level().isClientSide || !(e.getEntity() instanceof CreatureEntity foe) || troop(c) == null) return;
        MinecraftServer server = c.level().getServer();
        c.groupOwner().map(dev.primordia.core.ownership.Owner::id).filter(town -> GuardPosts.alarmed(server, town) && TribeSavedData.get(server).get(town).filter(t -> t.has(foe.getUUID())).isEmpty() && Muster.stack(town, foe.getUUID()).isEmpty()).ifPresent(town -> {
            Troop to = troop(foe);
            Garrisons.struck(server, town, c.getUUID(), to == null ? 1 : to.tier(), e.getNewDamage() / foe.getMaxHealth(), foe.isDeadOrDying());
        });
    }

    private static void charge(LivingDamageEvent.Post e) {
        LivingEntity hit = e.getEntity();
        if (!(e.getSource().getDirectEntity() instanceof CreatureEntity c) || c.level().isClientSide || c.level() instanceof dev.primordia.neoforge.civ.field.FieldLevel || hit instanceof Player || !hit.isAlive()) return;
        Troop t = troop(c), foe = troop(hit);
        if (t == null || !t.role().has(Troop.Trait.FAST)) return;
        long now = c.level().getServer().overworld().getGameTime();
        Long was = STRUCK.get().put(c.getUUID(), now);
        if (was != null && now - was < SquadRules.CHARGE_REST || foe != null && front(hit, c.position()) && SquadRules.stopsCharge(foe.role(), t.role())) return;
        if (hit instanceof CreatureEntity down) down.knockDown(SquadRules.KNOCKED_DOWN);
        else hit.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SquadRules.KNOCKED_DOWN, 6));
    }
}
