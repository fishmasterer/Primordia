package dev.primordia.neoforge.tidepool;

import dev.primordia.core.tidepool.SwimHunting;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.AbstractFish;
import net.minecraft.world.entity.animal.Squid;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Mouth-first biting: a Spawnling that sprint-swims into a swimmer, a fish or a squid with its front bites it, as a
 * strike, with no click ({@link SwimHunting#mouthMeets}). It is the same bite as a click ({@code Player.attack}), so
 * shells, spikes, the flinch and claims all answer it. It never bites players: a Spawnling's click doesn't hurt them either.
 */
public final class MouthFirst {
    private MouthFirst() {}

    /** The game time from which each Spawnling's mouth may bite again. */
    private static final ServerScoped<Map<UUID, Long>> ready = ServerScoped.perPlayer(HashMap::new); // memory-only: half a second

    /** Each tick of a Spawnling: bites what its front has run into. Returns what it bit, or null. Public for game tests (mock players aren't ticked). */
    public static LivingEntity tick(ServerPlayer p) {
        if (!p.isSprinting() || p.isPassenger() || !p.isAlive() || Forms.isDowned(p) || !TidePool.inWater(p)) return null;
        long now = p.level().getGameTime();
        if (now < ready.get().getOrDefault(p.getUUID(), 0L)) return null;
        Vec3 mouth = middle(p), look = p.getLookAngle();
        LivingEntity prey = null;
        double nearest = Double.MAX_VALUE;
        for (LivingEntity e : p.serverLevel().getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(SwimHunting.MOUTH_TOUCH), e -> bites(p, e))) {
            Vec3 to = middle(e).subtract(mouth);
            double d = to.lengthSqr();
            if (d >= nearest || !SwimHunting.mouthMeets(to.dot(look), Math.sqrt(d))) continue;
            nearest = d;
            prey = e;
        }
        if (prey == null) return null;
        ready.get().put(p.getUUID(), now + SwimHunting.MOUTH_TICKS);
        p.swing(InteractionHand.MAIN_HAND, true);
        p.attack(prey);
        // A player's sprinting hit ends the sprint; a charge through a school goes on.
        p.setSprinting(true);
        p.serverLevel().playSound(null, p.blockPosition(), PrimordiaSounds.TIDE_BITE.get(), SoundSource.PLAYERS, 0.4f, 1.8f);
        return prey;
    }

    private static Vec3 middle(LivingEntity e) {
        return e.getBoundingBox().getCenter();
    }

    /** Whether running into this is a bite: food or a foe that a bite can hurt, and nothing a sucker mouth would rather ride. */
    private static boolean bites(ServerPlayer p, LivingEntity e) {
        if (!e.isAlive() || WaterPowers.wouldRide(p, e)) return false;
        return e instanceof MicroSwimmer m ? m.bitable(p) : e instanceof AbstractFish || e instanceof Squid;
    }
}
