package dev.primordia.neoforge.client.moment;

import dev.primordia.core.anim.VoyagePoses;
import dev.primordia.core.fx.FxPen;
import dev.primordia.core.fx.VoyageFx;
import dev.primordia.core.galaxy.SkyBall;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.View;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.voyage.Planets;
import dev.primordia.neoforge.voyage.ShipEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * A player's first planet, looked back at once the ship is down: it settles on four lines of light and dust goes up; then they step out, and home hangs in the
 * sky where it does. The ship really stands there all the while; it is only drawn higher ({@link #lift}).
 */
final class LandingScene implements VoyageScene {
    private static final double DOWN = 2.5, OUT = 3, UP = 5.4, HIGH = 9;
    private static final int LINES = 0x9FE8FF;

    private final VoyageMoment m;
    private final ShipEntity ship;
    private final Vec3 at, eye, low, look;
    private final List<CreatureEntity> bodies = new ArrayList<>();
    private final List<Vec3> spots = new ArrayList<>();
    private final Vec3 hatch;
    private final boolean air;
    private final String ground;

    private LandingScene(VoyageMoment m, ShipEntity ship, Vec3 eye) {
        this.m = m;
        this.ship = ship;
        this.eye = eye;
        at = ship.position();
        air = Planets.at(m.level).map(p -> !p.hazards().contains("no_air")).orElse(true);
        var block = m.level.getBlockState(BlockPos.containing(at.x, at.y - 0.5, at.z));
        var id = BuiltInRegistries.BLOCK.getKey((block.isAir() ? net.minecraft.world.level.block.Blocks.GRAVEL : block.getBlock()));
        ground = id.getNamespace().equals("minecraft") ? "block/gravel" : "block/tuff";
        // They step out to the side that has home, or the sun, before them.
        double[] d = m.m.fact() ? SkyBall.HOME_AT : new double[]{-0.7, 0.45, 0.55};
        double flat = Math.hypot(d[0], d[2]), dx = d[0] / flat, dz = d[2] / flat, off = ship.getBbWidth() / 2 + 5;
        Vec3 stand = VoyagePlace.on(m.level, at.x - dz * off, at.z + dx * off);
        hatch = VoyagePlace.on(m.level, at.x - dz * (off - 3.5), at.z + dx * (off - 3.5));
        double back = 6.2;
        low = new Vec3(stand.x - dx * back - dz * 2.2, VoyagePlace.ground(m.level, stand.x - dx * back - dz * 2.2, stand.z - dz * back + dx * 2.2) + 1.1, stand.z - dz * back + dx * 2.2);
        look = low.add(dx, 0.36, dz);
        List<Genome> who = VoyagePlace.who(m.level, at.x, at.z);
        for (int i = 0; i < (who.isEmpty() ? 0 : VoyageMoment.few() ? 2 : 4); i++) {
            Vec3 s = i == 0 ? stand : VoyagePlace.on(m.level, stand.x + dz * (0.6 + i * 1.7) + dx * (1.5 + i), stand.z - dx * (0.6 + i * 1.7) + dz * (1.5 + i));
            if (Math.abs(s.y - stand.y) > 2.5) continue;
            spots.add(s);
            bodies.add(m.body(who.get(i % who.size()), s.x, s.y, s.z, VoyagePlace.facing(Vec3.ZERO, new Vec3(dx, 0, dz)), i == 0 ? 1.15 : 0.95));
        }
    }

    static VoyageScene of(VoyageMoment m) {
        ShipEntity ship = m.level.getEntitiesOfClass(ShipEntity.class, new AABB(m.m.at()).inflate(24)).stream().filter(s -> s.getType() == dev.primordia.neoforge.voyage.Voyage.SHIP.get())
                .min(Comparator.comparingDouble(s -> s.distanceToSqr(m.at[0], m.at[1], m.at[2]))).orElse(null);
        if (ship == null) return null;
        Vec3 mid = ship.position().add(0, ship.getBbHeight() + 1.5, 0);
        Vec3 eye = VoyagePlace.eye(m.level, mid, ship.getY(), ship.getBbWidth() + 11, 2.4, 1);
        return eye == null ? null : new LandingScene(m, ship, eye);
    }

    /** How much higher than it stands a ship is drawn. */
    double lift(Entity e, double t) { return e != ship || t >= DOWN ? 0 : HIGH * Math.pow(1 - Ease.line(0, DOWN, t), 2); }

    @Override
    public void tick(double t) {
        if (m.comes(0.1)) VoyageMoment.sound(PrimordiaSounds.VOYAGE_TOUCHDOWN.get(), 1);
        if (m.comes(OUT)) VoyageMoment.sound(PrimordiaSounds.VOYAGE_NEW_GROUND.get(), 1);
        for (int i = 0; i < bodies.size(); i++) {
            Vec3 s = spots.get(i);
            double k = Ease.soft(OUT - 0.3 + i * 0.15, OUT + 1.3 + i * 0.25, t), x = Ease.mix(hatch.x, s.x, k), z = Ease.mix(hatch.z, s.z, k);
            bodies.get(i).setPos(x, VoyagePlace.ground(m.level, x, z), z);
            bodies.get(i).staged(VoyagePoses.looksUp(i, i == 0 ? OUT + 1.2 : UP, t));
        }
    }

    @Override
    public View view(double t, float partial) {
        if (t < OUT) {
            double k = 0.05 * Ease.line(0, OUT, t);
            Vec3 to = at.add(0, ship.getBbHeight() * 0.5 + lift(ship, t) * 0.6, 0), e = eye.lerp(to, k);
            return View.at(new double[]{e.x, e.y, e.z}, new double[]{to.x, to.y, to.z}, 58).shaken(0.9 * Math.exp(-Math.abs(t - DOWN) * 6)).faded(Ease.soft(OUT - 0.15, OUT, t), 0);
        }
        Vec3 e = low.lerp(look, 0.6 * Ease.line(OUT, m.length(), t)), to = e.add(look.subtract(low));
        return View.at(new double[]{e.x, e.y, e.z}, new double[]{to.x, to.y, to.z}, 66).faded(1 - Ease.soft(OUT, OUT + 0.15, t), 0);
    }

    @Override
    public void lights(Vec3 o, Vec3 cam, double t) {
        if (t >= OUT) return;
        double k = 1 - Ease.soft(DOWN - 0.1, DOWN + 0.35, t), up = lift(ship, t), half = ship.getBbWidth() * 0.32;
        Vec3 s = at.subtract(cam);
        for (int x = -1; x <= 1; x += 2) for (int z = -1; z <= 1; z += 2) {
            GrantLight.pillar(s.add(x * half, 0.05, z * half), 0.22, up + 1.2, LINES, 0.9 * k);
            GrantLight.glow(s.add(x * half, 0.3, z * half), 1.6, LINES, 0.55 * k);
        }
        GrantLight.ring(s.add(0, 0.08, 0), 2 + 5 * Ease.line(0.4, DOWN, t), 2, 0.5, LINES, 0.35 * k);
    }

    @Override
    public void props(FxPen pen, Vec3 cam, double t) {
        VoyageFx.dust(pen, ground, at.x - cam.x, at.y - cam.y, at.z - cam.z, ship.getBbWidth(), 0.5, DOWN, t, air, VoyageMoment.few() ? 90 : 260);
    }

    @Override
    public double alone() { return 48; }
}
