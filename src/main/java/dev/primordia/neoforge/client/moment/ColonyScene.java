package dev.primordia.neoforge.client.moment;

import dev.primordia.core.anim.CityPoses;
import dev.primordia.core.anim.FightPose;
import dev.primordia.core.anim.VoyagePoses;
import dev.primordia.core.civ.CityPlan;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.moment.View;
import dev.primordia.core.voyage.ColonyRules;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/** A town's first colony: the kit is set down and a gold line goes up from it; from above, the ring runs out and draws the first plots, and its colonists run to them. */
final class ColonyScene implements VoyageScene {
    private static final double SET = 0.7, ABOVE = 2.5;
    private static final int GOLD = LightRing.Light.GOLD.mid, HOT = LightRing.Light.GOLD.hot, VIOLET = 0xB060FF;

    private final VoyageMoment m;
    private final Vec3 at, near, above, vent;
    private final CreatureEntity hero;
    private final List<CreatureEntity> crowd = new ArrayList<>();
    private final List<Vec3> from = new ArrayList<>(), to = new ArrayList<>(), plots = new ArrayList<>();

    private ColonyScene(VoyageMoment m, Vec3 near, Vec3 above) {
        this.m = m;
        this.near = near;
        this.above = above;
        at = new Vec3(m.at[0], m.at[1], m.at[2]);
        vent = m.m.fact() ? VoyagePlace.on(m.level, m.m.there().getX() + 0.5, m.m.there().getZ() + 0.5) : null;
        // The plots that can stand there first: as many as a colony on bare land may build.
        for (CityPlan.Plot p : CityPlan.plots(ColonyRules.RINGS).subList(0, TerraRules.Stage.BARREN.buildings))
            plots.add(VoyagePlace.on(m.level, at.x + p.minX() + CityPlan.PLOT / 2.0 - 0.5, at.z + p.minZ() + CityPlan.PLOT / 2.0 - 0.5));
        List<Genome> who = VoyagePlace.who(m.level, at.x, at.z);
        Vec3 side = near.subtract(at).multiply(1, 0, 1).normalize();
        Vec3 stand = VoyagePlace.on(m.level, at.x + side.x * 1.2 - side.z * 2, at.z + side.z * 1.2 + side.x * 2);
        hero = who.isEmpty() ? null : m.body(who.get(0), stand.x, stand.y, stand.z, VoyagePlace.facing(stand, at), 1.15);
        for (int i = 0; i < (who.isEmpty() ? 0 : VoyageMoment.few() ? 4 : 8); i++) {
            double a = Math.atan2(-side.z, -side.x) + (i - 3.5) * 0.3, r = 4.5 + i % 3;
            Vec3 s = VoyagePlace.on(m.level, at.x + Math.cos(a) * r, at.z + Math.sin(a) * r), p = plots.get(i % plots.size());
            from.add(s);
            to.add(new Vec3(p.x + (i % 3 - 1) * 1.6, p.y, p.z + (i / 4) * 2 - 1));
            crowd.add(m.body(who.get(i % who.size()), s.x, s.y, s.z, VoyagePlace.facing(s, at), 0.9 + 0.03 * (i % 4)));
        }
    }

    static VoyageScene of(VoyageMoment m) {
        Vec3 at = new Vec3(m.at[0], m.at[1], m.at[2]);
        Vec3 near = VoyagePlace.eye(m.level, at.add(0, 2.2, 0), at.y, 7.6, 2.2, 1), above = VoyagePlace.eye(m.level, at.add(0, 3, 0), at.y, 46, 26, 2.3);
        return near == null || above == null ? null : new ColonyScene(m, near, above);
    }

    @Override
    public void tick(double t) {
        if (m.comes(SET)) VoyageMoment.sound(PrimordiaSounds.HEARTH_LIGHT.get(), 0.9f);
        if (m.comes(ABOVE - LightRing.LEADS)) VoyageMoment.sound(PrimordiaSounds.VOYAGE_RING_GOLD.get(), 1);
        if (m.comes(ABOVE + 0.7)) VoyageMoment.anthem(m.m);
        if (m.comes(m.kind.card)) VoyageMoment.sound(PrimordiaSounds.TOWN_BELL.get(), 0.7f);
        if (hero != null) hero.staged(t < 1.9 ? VoyagePoses.setsDown(SET, 1.2, t) : CityPoses.ours(LightRing.Light.GOLD, 0, t));
        for (int i = 0; i < crowd.size(); i++) {
            Vec3 a = from.get(i), b = to.get(i);
            double k = Ease.soft(ABOVE + 0.5 + 0.1 * i, ABOVE + 3.2 + 0.1 * i, t), x = Ease.mix(a.x, b.x, k), z = Ease.mix(a.z, b.z, k);
            CreatureEntity c = crowd.get(i);
            c.setPos(x, VoyagePlace.ground(m.level, x, z), z);
            if (k > 0) {
                float yaw = (float) VoyagePlace.facing(a, b);
                c.setYRot(yaw);
                c.yBodyRot = c.yHeadRot = yaw;
            }
            c.staged(k > 0 && k < 1 ? FightPose.NONE : CityPoses.ours(LightRing.Light.GOLD, i + 1, t));
        }
    }

    @Override
    public View view(double t, float partial) {
        boolean up = t >= ABOVE;
        Vec3 aim = at.add(0, up ? 1 : 2.1, 0), e = (up ? above : near).lerp(aim, 0.06 * (up ? Ease.line(ABOVE, m.length(), t) : Ease.line(0, ABOVE, t)));
        return View.at(new double[]{e.x, e.y, e.z}, new double[]{aim.x, aim.y, aim.z}, up ? 46 : 60);
    }

    @Override
    public void lights(Vec3 o, Vec3 cam, double t) {
        double k = Ease.soft(SET, SET + 0.4, t);
        GrantLight.pillar(o.add(0, 1, 0), t < ABOVE ? 0.16 : 0.4, 60, GOLD, 0.95 * k);
        GrantLight.glow(o.add(0, 1.2, 0), 2.4, GOLD, 0.7 * k);
        for (int i = 0; i < (VoyageMoment.few() ? 14 : 40); i++) {
            double u = (t * 0.5 + i * 0.377) % 1, a = i * 2.39996;
            GrantLight.spark(o.add(Math.cos(a) * (0.3 + u), 1 + u * 3.5, Math.sin(a) * (0.3 + u)), t < ABOVE ? 0.08 : 0.2, HOT, GOLD, k * Math.sin(Math.PI * u));
        }
        if (vent != null) vent(vent.subtract(cam), t);
        if (t >= ABOVE) for (int i = 0; i < plots.size(); i++) {
            Vec3 p = plots.get(i);
            double seen = m.ring.passed(p.x, p.z, t) ? 1 : 0, comes = ABOVE + 0.8 + 0.15 * i;
            house(p.subtract(cam), i, Ease.soft(comes, comes + 1, t) * seen);
        }
    }

    private void vent(Vec3 v, double t) {
        double k = Ease.soft(SET + 0.4, SET + 1.4, t);
        GrantLight.glow(v.add(0, 0.6, 0), 2.6, VIOLET, 0.75 * k);
        for (int i = 0; i < (VoyageMoment.few() ? 10 : 34); i++) {
            double u = (t * 0.35 + i * 0.618) % 1, a = i * 2.39996;
            GrantLight.spark(v.add(Math.cos(a) * 0.4 * u, u * 6, Math.sin(a) * 0.4 * u), t < ABOVE ? 0.11 : 0.24, 0xF0D0FF, VIOLET, k * (1 - u));
        }
    }

    /** A house drawn in lines, as high so far as {@code k} of it. Its gable goes up in steps, as blocks do. */
    private static void house(Vec3 p, int i, double k) {
        if (k < 0.02) return;
        double w = 3.5, d = 3, high = 4 * k;
        double[][] c = {{-w, -d}, {w, -d}, {w, d}, {-w, d}};
        for (int s = 0; s < 4; s++) {
            double[] a = c[s], b = c[(s + 1) % 4];
            line(p, a, b, 0.05, k);
            line(p, a, b, high, k);
            GrantLight.wall(p.x + a[0], p.z + a[1], p.x + a[0] + 0.12, p.z + a[1] + 0.12, p.y, high, HOT, 0.8 * k, GOLD, 0.8 * k);
        }
        if (k > 0.75) for (int s = 1; s <= 3; s++) for (double z : new double[]{-d, d}) line(p, new double[]{-w + s, z}, new double[]{w - s, z}, 4 + s * (k - 0.75) * 4, k);
        if (k > 0.75) line(p, new double[]{0, -d}, new double[]{0, d}, 4 + 3 * (k - 0.75) * 4, k);
    }

    private static void line(Vec3 p, double[] a, double[] b, double y, double k) {
        GrantLight.wall(p.x + a[0], p.z + a[1], p.x + b[0], p.z + b[1], p.y + y, 0.14, HOT, 0.85 * k, GOLD, 0.85 * k);
    }

    @Override
    public double alone() { return 48; }
}
