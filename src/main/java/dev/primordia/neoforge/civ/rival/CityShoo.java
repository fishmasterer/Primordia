package dev.primordia.neoforge.civ.rival;

import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.rival.RivalCityLayout;
import dev.primordia.core.stage.Stage;
import dev.primordia.neoforge.clock.WorldClock;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.form.Forms;
import dev.primordia.neoforge.stage.Stages;
import dev.primordia.neoforge.util.Notify;
import dev.primordia.neoforge.util.ServerScoped;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.phys.Vec3;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * To a city a player at the Creature stage is an animal (docs/early-peoples.md): whoever of its people is nearest walks
 * up and shoves it toward the edge of the city's land. A shove never hurts, and nobody follows it off the land.
 */
public final class CityShoo {
    private CityShoo() {}

    /** Its people come from this far, and shove from this near. */
    static final double SEES = 16, REACHES = 3;
    /** Ticks between two looks, and between two tellings. */
    static final int PERIOD = 20, TELL_AGAIN = 20 * 60;

    private static final ServerScoped<Map<UUID, Long>> told = ServerScoped.of(() -> new HashMap<>()); // memory-only: when each player was last told

    static void register() {
        WorldClock.everyPlayer(PERIOD, CityShoo::look);
    }

    private static void look(ServerPlayer p) {
        if (p.isCreative() || p.isSpectator() || !p.isAlive() || !RivalCities.enabled()) return;
        if (!Forms.isEvolved(p) || !Stage.CREATURE.equals(Stages.current(p)) || RivalCities.townOf(p.server, p.getUUID()).isPresent()) return;
        String dim = p.level().dimension().location().toString();
        for (RivalCity c : RivalCityData.get(p.server).places())
            if (c.placed() && c.dim().equals(dim) && onLand(c, p.getX(), p.getZ()) && RivalActs.holder(p.server, c.id()).isEmpty()) {
                shoo(p, c);
                return;
            }
    }

    static boolean onLand(RivalCity c, double x, double z) {
        if (c.castle()) return dev.primordia.core.civ.CastlePlan.out((int) Math.floor(x) - c.x(), (int) Math.floor(z) - c.z()) <= 4;
        int half = RivalCityLayout.footprint(c.size());
        return Math.abs(x - c.x()) <= half && Math.abs(z - c.z()) <= half;
    }

    /** Sends the nearest of its people, and shoves once they are there. Returns whether it shoved. */
    public static boolean shoo(ServerPlayer p, RivalCity c) {
        CreatureEntity by = null;
        for (CreatureEntity e : p.serverLevel().getEntitiesOfClass(CreatureEntity.class, p.getBoundingBox().inflate(SEES),
                e -> e.isAlive() && RivalCityWorld.cityOf(e).filter(c.id()::equals).isPresent()))
            if (by == null || e.distanceToSqr(p) < by.distanceToSqr(p)) by = e;
        if (by == null) return false;
        by.getLookControl().setLookAt(p);
        if (by.distanceTo(p) > REACHES + (by.getBbWidth() + p.getBbWidth()) / 2) {
            by.getNavigation().moveTo(p, 1.1);
            return false;
        }
        Vec3 out = new Vec3(p.getX() - c.x(), 0, p.getZ() - c.z());
        out = out.lengthSqr() < 1 ? new Vec3(1, 0, 0) : out.normalize();
        p.knockback(0.9, -out.x, -out.z);
        p.hurtMarked = true;
        by.playAmbientSound();
        long now = p.serverLevel().getGameTime();
        if (now - told.get().getOrDefault(p.getUUID(), -(long) TELL_AGAIN) >= TELL_AGAIN) {
            told.get().put(p.getUUID(), now);
            Notify.news(p, Notify.Tone.NOTE, "civ.shoo.first", c.name());
        }
        return true;
    }
}
