package dev.primordia.neoforge.civ.war;

import dev.primordia.core.civ.rival.CityRoutine;
import dev.primordia.core.civ.rival.RivalCity;
import dev.primordia.core.civ.war.SiegeRules;
import dev.primordia.neoforge.civ.rival.RivalCityData;
import dev.primordia.neoforge.civ.rival.RivalCityWorld;
import dev.primordia.neoforge.crowd.CrowdGround;
import dev.primordia.neoforge.entity.CreatureEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.phys.Vec3;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

/**
 * The way of a party that is seen into a rival place and out of it: through a gate, and by the door of a house near it, as the townsfolk go in
 * for the night. A place without a wall is entered by the street that a gate would stand on.
 */
final class Gateway {
    /** How far round a gate its streets are read, and how far outside it one stands who is about to go in. */
    private static final int HALF = 40, BEFORE = 8;
    /** A house this far behind the wall at least; with none, one goes this far in. */
    private static final int BEHIND = 3, DEEP = 14;

    private final ServerLevel level;
    private final CrowdGround ground;
    private final int[] front, end;
    private final boolean house;

    private Gateway(ServerLevel level, CrowdGround ground, int[] front, int[] end, boolean house) {
        this.level = level;
        this.ground = ground;
        this.front = front;
        this.end = end;
        this.house = house;
    }

    /** The middle of a gateway, or so far outside a place without a wall. Its gates stand where its wall will be, and its houses end long before that. */
    static Vec3 face(RivalCity c, Sieges.Geo g, SiegeRules.Gate gate, int out) {
        if (g.walled()) return g.face(gate, out);
        double edge = c.ground().wayOut(gate.dx, gate.dz, c.size()) + out;
        return new Vec3(c.x() + 0.5 + gate.dx * edge, c.y() + 1, c.z() + 0.5 + gate.dz * edge);
    }

    /** The one nearest to somewhere, or null if there is no way in now: it isn't built or loaded, or is besieged. */
    @Nullable
    static Gateway of(ServerLevel level, RivalCity c, double x, double z) {
        MinecraftServer server = level.getServer();
        if (!c.placed() || RivalCityWorld.builtSize(RivalCityData.get(server).shown(c.id())).isEmpty() || Sieges.on(server, c.id()).isPresent() || LordSieges.on(server, c.id()).isPresent()) return null;
        Sieges.Geo g = Sieges.Geo.of(server, c);
        Vec3 at = new Vec3(x, 0, z);
        for (SiegeRules.Gate gate : g.gates().stream().sorted(Comparator.comparingDouble(o -> Sieges.flat(at, face(c, g, o, BEFORE)))).toList()) {
            BlockPos middle = BlockPos.containing(face(c, g, gate, 0));
            if (!level.isPositionEntityTicking(middle)) continue;
            CrowdGround ground = CrowdGround.of(level, middle, HALF);
            int[] front = ground.nearest(gate.dx * BEFORE, gate.dz * BEFORE, 6);
            if (front == null) continue;
            int[] end = null;
            int least = Integer.MAX_VALUE;
            boolean house = false;
            for (int[] d : ground.doors()) {
                double dx = middle.getX() + d[0] - g.x(), dz = middle.getZ() + d[1] - g.z();
                if ((g.walled() ? g.out(dx, dz) : c.ground().beyond(dx, dz, c.size())) > -BEHIND) continue;
                int far = ground.way(front, d).size();
                if (far == 0 || far >= least) continue;
                least = far;
                end = d;
                house = true;
            }
            if (end == null) {
                end = ground.nearest(-gate.dx * DEEP, -gate.dz * DEEP, 6);
                if (end == null || ground.way(front, end).isEmpty()) continue;
            }
            return new Gateway(level, ground, front, end, house);
        }
        return null;
    }

    /** Where a party whose way is to (x, z) stands before the gate it comes out of, whether anything of the place is loaded or not. */
    static double[] outside(MinecraftServer server, RivalCity c, double x, double z) {
        return outside(server, c, x, z, BEFORE);
    }

    /** The same, so many blocks before it. */
    static double[] outside(MinecraftServer server, RivalCity c, double x, double z, int before) {
        Vec3 at = face(c, Sieges.Geo.of(server, c), nearest(server, c, x, z), before);
        return new double[]{at.x, at.z};
    }

    /** The gate nearest to somewhere. */
    static SiegeRules.Gate nearest(MinecraftServer server, RivalCity c, double x, double z) {
        Sieges.Geo g = Sieges.Geo.of(server, c);
        Vec3 to = new Vec3(x, 0, z);
        return g.gates().stream().min(Comparator.comparingDouble(o -> Sieges.flat(to, face(c, g, o, BEFORE)))).orElseThrow();
    }

    Vec3 front() {
        return ground.stand(front);
    }

    BlockPos door() {
        return ground.spot(end);
    }

    boolean before(CreatureEntity c, double within) {
        return Sieges.flat(c.position(), front()) <= within;
    }

    /** Whether one is through the door, or where it can be gone from once nobody looks. */
    boolean through(CreatureEntity c) {
        return Sieges.flat(c.position(), ground.stand(end)) <= CityRoutine.AT_DOOR + c.getBbWidth() / 2 && (house || !dev.primordia.neoforge.civ.vehicle.RoadDriver.inSight(level, c.position()));
    }

    /** On through the streets, in or out, beside whoever else goes. */
    void walk(CreatureEntity c, boolean in, int lane, double speed) {
        c.setTarget(null);
        c.restrictTo(ground.spot(in ? end : front), 3);
        if (!c.getNavigation().isDone() && c.getNavigation().getTargetPos() != null && c.getNavigation().getTargetPos().distManhattan(ground.spot(in ? end : front)) <= 3 && c.tickCount % 60 >= 10) return;
        if (!ground.walk(c, in ? end : front, null, 0, speed)) c.getNavigation().moveTo(front().x, front().y, front().z, speed);
    }

    void sound(boolean opens) {
        SoundEvent s = opens ? SoundEvents.WOODEN_DOOR_OPEN : SoundEvents.WOODEN_DOOR_CLOSE;
        if (house) level.playSound(null, door(), s, SoundSource.NEUTRAL, 0.6f, 1f);
    }

    static boolean seen(ServerLevel level, List<CreatureEntity> all) {
        return all.stream().anyMatch(c -> dev.primordia.neoforge.civ.vehicle.RoadDriver.inSight(level, c.position()));
    }
}
