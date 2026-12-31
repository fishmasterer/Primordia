package dev.primordia.neoforge.client.moment;

import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.moment.View;
import net.minecraft.world.phys.Vec3;

/** A world comes to life: the white ring rolls out from its colony, seen from above, then the ground among the colonists and the creatures who live there. All of them are really there. */
final class LifeScene implements VoyageScene {
    private final VoyageMoment m;
    private final Vec3 at, above, low;
    private final double turns;

    private LifeScene(VoyageMoment m, Vec3 above, Vec3 low) {
        this.m = m;
        this.above = above;
        this.low = low;
        at = new Vec3(m.at[0], m.at[1], m.at[2]);
        turns = m.kind.card - 0.2;
    }

    static VoyageScene of(VoyageMoment m) {
        Vec3 at = new Vec3(m.at[0], m.at[1], m.at[2]);
        Vec3 above = VoyagePlace.eye(m.level, at.add(0, 8, 0), at.y, 58, 32, 2.3), low = VoyagePlace.eye(m.level, at.add(0, 2.5, 0), at.y, 12, 1.9, 1.2);
        return above == null || low == null ? null : new LifeScene(m, above, low);
    }

    private boolean over(double t) { return t < turns || !m.whole; }

    @Override
    public View view(double t, float partial) {
        boolean up = over(t);
        Vec3 aim = at.add(0, up ? 0 : 3.4, 0), e = (up ? above : low).lerp(aim, 0.07 * (up ? Ease.line(m.from, m.whole ? turns : m.length(), t) : Ease.line(turns, m.length(), t)));
        return View.at(new double[]{e.x, e.y, e.z}, new double[]{aim.x, aim.y, aim.z}, up ? 50 : 62);
    }

    @Override
    public void lights(Vec3 o, Vec3 cam, double t) {
        LightRing r = m.ring;
        boolean few = VoyageMoment.few();
        double shown = 1 - Ease.soft(m.length() - 1, m.length() - 0.3, t);
        for (int i = 0; i < (few ? 60 : 190); i++) { // what rises where the ring has been
            double a = i * 2.39996, d = Math.sqrt((i * 0.618) % 1) * (over(t) ? Math.min(r.radius(t), 60) : 14), u = (t * 0.2 + i * 0.377) % 1;
            if (d > r.radius(t)) continue;
            double x = at.x + Math.cos(a) * d, z = at.z + Math.sin(a) * d;
            GrantLight.spark(new Vec3(x, VoyagePlace.ground(m.level, x, z) + 0.4 + u * 6, z).subtract(cam), over(t) ? 0.22 : 0.06, 0xFFFFFF, LightRing.Light.LIFE.mid, shown * Math.sin(Math.PI * u) * 0.8);
        }
    }
}
