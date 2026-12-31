package dev.primordia.neoforge.tribe;

import dev.primordia.core.battle.Impact;
import dev.primordia.core.companion.MoveRules;
import dev.primordia.neoforge.civ.field.FieldLevel;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.BlowPayload;
import dev.primordia.neoforge.network.Net;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

import java.util.function.BooleanSupplier;

/**
 * The weight of a blow in a tribe's fights: whoever is near is told of it, and each client draws the shove, the short pause, the chips and
 * the thud, as in a battle ({@link BlowPayload}). Looks only: it moves nobody and does no damage.
 */
public final class TribeBlows {
    private TribeBlows() {}

    /** Told to players this near. */
    private static final double TOLD = 48;
    /** Charges that land within so many ticks of one another crash once; the others sound like any hard blow. */
    private static final int CRASHES = 4;

    /** The blow being dealt is a charge's, which is told of by itself. */
    private static boolean charge;
    private static long crashed = Long.MIN_VALUE / 2;

    static void register() { NeoForge.EVENT_BUS.addListener(TribeBlows::landed); }

    private static void landed(LivingDamageEvent.Post e) {
        LivingEntity hit = e.getEntity();
        if (charge || e.getNewDamage() <= 0 || !(hit.level() instanceof ServerLevel level) || hit instanceof Player) return;
        if (!(e.getSource().getEntity() instanceof CreatureEntity by) || by == hit || !(by.tribal() || hit instanceof CreatureEntity c && c.tribal())) return;
        if (by.bout() > 0 || by.squadMarks() != 0 || FieldLevel.is(level.dimension())) return; // those have their own
        boolean shot = e.getSource().getDirectEntity() instanceof Projectile;
        if (!shot && e.getSource().getDirectEntity() != by) return; // poison, thorns and the like
        tell(level, by, hit, Impact.of(shot ? Impact.Kind.SHOT : Impact.Kind.HIT, e.getNewDamage() / hit.getMaxHealth(), size(by) / size(hit)));
    }

    /** Deals the first blow of a charge and tells of it: it knocks {@code foe} back, or, broken on a line, whoever charged. */
    static void charge(CreatureEntity by, LivingEntity foe, boolean broken, BooleanSupplier blow) {
        boolean landed;
        charge = true;
        try {
            landed = blow.getAsBoolean();
        } finally {
            charge = false;
        }
        if (!landed || !(by.level() instanceof ServerLevel level)) return;
        long now = level.getServer().overworld().getGameTime();
        boolean crash = Math.abs(now - crashed) > CRASHES;
        if (crash) crashed = now;
        Impact i = Impact.of(broken ? Impact.Kind.STOPPED : Impact.Kind.CHARGED, 1, 1);
        if (!crash) i = new Impact(Impact.Kind.HIT, i.shove(), i.hold(), true);
        if (broken) tell(level, foe, by, i);
        else tell(level, by, foe, i);
    }

    private static void tell(ServerLevel level, LivingEntity by, LivingEntity to, Impact i) {
        if (to instanceof CreatureEntity c && KinFight.strong(c)) i = new Impact(i.kind(), 0, i.hold(), i.heavy()); // a chief or an apex stands like a rock
        BlowPayload msg = null;
        for (ServerPlayer p : level.players()) {
            if (p.distanceToSqr(to) >= TOLD * TOLD) continue;
            if (msg == null) msg = new BlowPayload(to.getId(), by.getId(), (float) Math.atan2(to.getZ() - by.getZ(), to.getX() - by.getX()), i,
                    to instanceof CreatureEntity c ? c.lastHit() : MoveRules.HitKind.PLAIN);
            Net.send(p, msg);
        }
    }

    private static double size(LivingEntity e) { return Math.max(0.1, e.getBbWidth() * e.getBbHeight()); }
}
