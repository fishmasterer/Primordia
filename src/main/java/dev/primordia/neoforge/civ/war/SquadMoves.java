package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.war.GuardRules;
import dev.primordia.core.civ.war.Squad;
import dev.primordia.core.civ.war.SquadRules;
import dev.primordia.core.civ.war.TownSquad;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

/**
 * The one move each kind of squad learns as Veterans: Wardens lock shields against arrows, Watchers shoot fire arrows and
 * Brawlers rush, knocking down whoever they strike first.
 */
public final class SquadMoves {
    private SquadMoves() {}

    /** Whom a Brawler last struck, and when. */
    private record Struck(UUID who, long at) {}

    private static final ServerScoped<Map<UUID, Struck>> STRUCK = ServerScoped.of(HashMap::new); // memory-only: a rush lasts a moment

    public static void register() {
        NeoForge.EVENT_BUS.addListener(SquadMoves::lockShields);
        NeoForge.EVENT_BUS.addListener(SquadMoves::rush);
        dev.primordia.neoforge.clock.WorldClock.every(200, server -> {
            long now = server.overworld().getGameTime();
            STRUCK.get().values().removeIf(s -> now - s.at() > SquadRules.RUSH_REST);
        });
    }

    /** The squad of Veterans of this kind that a guard serves in. */
    private static Optional<TownSquad> veteran(CreatureEntity c, GuardRules.Kit kind) {
        return GuardPosts.townOf(c).flatMap(town -> Garrisons.squadOf(c.getServer(), town, c.getUUID()))
                .filter(s -> s.squad().rank() == Squad.Rank.VETERAN && s.squad().kit() == kind);
    }

    private static void lockShields(LivingIncomingDamageEvent e) {
        if (!(e.getSource().getDirectEntity() instanceof Projectile) || !(e.getEntity() instanceof CreatureEntity c) || c.level().isClientSide) return;
        veteran(c, GuardRules.Kit.WARDEN).ifPresent(s -> {
            boolean close = !c.level().getEntitiesOfClass(CreatureEntity.class, c.getBoundingBox().inflate(SquadRules.LOCK_RANGE),
                    o -> o != c && !o.isDowned() && s.members().containsKey(o.getUUID())).isEmpty();
            if (close) e.setAmount((float) (e.getAmount() * SquadRules.LOCKED_ARROWS));
        });
    }

    private static void rush(LivingDamageEvent.Post e) {
        LivingEntity hit = e.getEntity();
        if (!(e.getSource().getDirectEntity() instanceof CreatureEntity c) || c.level().isClientSide || hit instanceof Player || !hit.isAlive()
                || veteran(c, GuardRules.Kit.BRAWLER).isEmpty()) return;
        long now = c.level().getServer().overworld().getGameTime();
        Struck was = STRUCK.get().put(c.getUUID(), new Struck(hit.getUUID(), now));
        if (was != null && (was.who().equals(hit.getUUID()) || now - was.at() < SquadRules.RUSH_REST)) return;
        if (hit instanceof CreatureEntity foe) foe.knockDown(SquadRules.KNOCKED_DOWN);
        else hit.addEffect(new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, SquadRules.KNOCKED_DOWN, 6));
    }

    /** A Watcher's arrow as it leaves: a Veteran's burns. */
    static void light(CreatureEntity c, AbstractArrow arrow) {
        if (veteran(c, GuardRules.Kit.WATCHER).isPresent()) arrow.igniteForSeconds(5);
    }
}
