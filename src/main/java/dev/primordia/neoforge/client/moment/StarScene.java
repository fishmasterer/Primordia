package dev.primordia.neoforge.client.moment;

import dev.primordia.core.anim.CityPoses;
import dev.primordia.core.fx.FxPen;
import dev.primordia.core.fx.StarFx;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.CityBeats;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.moment.LightRing.Light;
import dev.primordia.core.moment.StarBeats;
import dev.primordia.core.moment.View;
import dev.primordia.core.moment.VoyageBeats;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.StarWonView;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.VoyageMomentPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** A star is won ({@link StarBeats}): four seconds where it was decided, by the way it was won, and then from above the star. */
final class StarScene implements VoyageScene {
    /** Level ground for the first half: its middle and how many quarter turns the picture has there. */
    record Place(int x, int y, int z, int turns) {}

    private final VoyageMoment in;
    private final Light way;
    private final String dye;
    private final boolean few = VoyageMoment.few();
    private final StarWonView above;
    private final LightRing ring;
    private final Optional<ShipLayout> ship;
    private final List<CreatureEntity> own = new ArrayList<>(), folk = new ArrayList<>();
    private final List<StarBeats.Spot> theirs;
    private final int turns;
    private final double[] at;
    private final Vec3 eye;

    private StarScene(VoyageMoment in, Place place) {
        this.in = in;
        way = way(in.m);
        var extra = in.m.extra();
        dye = DyeColor.byName(extra.getString("Dye"), DyeColor.CYAN).getName();
        ring = StarBeats.ring(in.whole);
        above = new StarWonView(extra, way, ring, DyeColor.byName(dye, DyeColor.CYAN).getTextureDiffuseColor() & 0xFFFFFF, few);
        ship = StarWonView.ship(extra.getString("Ours"));
        eye = Minecraft.getInstance().player.getEyePosition();
        turns = place == null ? 0 : place.turns;
        at = in.at;
        theirs = place == null ? List.of() : StarBeats.theirs(way, few);
        if (place == null) return;
        at[0] = place.x + 0.5;
        at[1] = place.y;
        at[2] = place.z + 0.5;
        List<Genome> heroes = new ArrayList<>();
        for (Tag t : extra.getList("Heroes", Tag.TAG_COMPOUND)) genome(t).ifPresent(heroes::add);
        if (!heroes.isEmpty()) {
            own.add(stand(heroes.get(0), StarBeats.hero(way)));
            List<StarBeats.Spot> ours = StarBeats.ours(way, few);
            for (int i = 0; i < ours.size(); i++) own.add(stand(heroes.get((i + 1) % heroes.size()), ours.get(i)));
        }
        genome(extra.get("People")).ifPresent(g -> { for (StarBeats.Spot s : theirs) folk.add(stand(g, s)); });
    }

    static VoyageScene make(VoyageMoment in) { return new StarScene(in, in.whole ? place(in.level, in.m).orElse(null) : null); }

    static Light way(VoyageMomentPayload m) { return Light.values()[Math.clamp(m.level(), 0, 2)]; }

    private static Optional<Genome> genome(Tag t) { return t == null ? Optional.empty() : GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, t).result(); }

    // ---- where it was decided ---------------------------------------------------------------------------------------

    /** Open, level ground near the player with room for the picture, or none. */
    static Optional<Place> place(ClientLevel level, VoyageMomentPayload m) {
        BlockPos p = m.at();
        Light way = way(m);
        for (int far = 0; far <= 12; far += 3) for (int i = 0; i < (far == 0 ? 1 : 8); i++) {
            int x = p.getX() + (int) Math.round(Math.cos(i * Math.PI / 4) * far), z = p.getZ() + (int) Math.round(Math.sin(i * Math.PI / 4) * far), y = top(level, x, z);
            if (Math.abs(y - p.getY()) > 5) continue;
            for (int q = 0; q < 4; q++) if (fits(level, way, new Place(x, y, z, q))) return Optional.of(new Place(x, y, z, q));
        }
        return Optional.empty();
    }

    private static int top(ClientLevel level, int x, int z) { return level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z); }

    private static boolean fits(ClientLevel level, Light way, Place p) {
        List<StarBeats.Spot> all = new ArrayList<>(StarBeats.theirs(way, false));
        all.addAll(StarBeats.ours(way, false));
        all.add(StarBeats.hero(way));
        all.add(new StarBeats.Spot(0, 0, 0, 1, 0));
        for (StarBeats.Spot s : all) {
            double[] at = turned(s.x(), s.z(), p.turns);
            int x = (int) Math.floor(p.x + 0.5 + at[0]), z = (int) Math.floor(p.z + 0.5 + at[1]);
            if (Math.abs(top(level, x, z) - p.y) > 1 || !level.getFluidState(new BlockPos(x, top(level, x, z) - 1, z)).isEmpty()) return false;
        }
        for (double t : new double[]{0, StarBeats.OVER}) {
            double[][] e = StarBeats.eye(way, t);
            Vec3 from = in(p, e[0]), to = in(p, new double[]{0, 1.3, 0});
            if (level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.ANY, CollisionContext.empty())).getType() != HitResult.Type.MISS || !level.getBlockState(BlockPos.containing(from)).isAir()) return false;
        }
        return true;
    }

    private static Vec3 in(Place p, double[] at) {
        double[] flat = turned(at[0], at[2], p.turns);
        return new Vec3(p.x + 0.5 + flat[0], p.y + at[1], p.z + 0.5 + flat[1]);
    }

    private static double[] turned(double x, double z, int quarters) {
        for (int i = 0; i < quarters; i++) {
            double was = x;
            x = -z;
            z = was;
        }
        return new double[]{x, z};
    }

    private CreatureEntity stand(Genome g, StarBeats.Spot s) {
        double[] flat = turned(s.x(), s.z(), turns);
        double x = at[0] + flat[0], z = at[2] + flat[1];
        return in.body(g, x, top(in.level, (int) Math.floor(x), (int) Math.floor(z)), z, s.yaw() + 90 * turns, s.size());
    }

    // ---- as it plays ------------------------------------------------------------------------------------------------

    private boolean ground(double t) { return in.whole && t < StarBeats.OVER; }

    @Override
    public View view(double t, float partial) {
        if (!ground(t)) return View.at(new double[]{eye.x, eye.y, eye.z}, new double[]{eye.x, eye.y, eye.z + 1}, 60); // all of it is drawn over
        double[][] e = StarBeats.eye(way, t);
        double[] from = turned(e[0][0], e[0][2], turns), to = turned(e[1][0], e[1][2], turns);
        return View.at(new double[]{at[0] + from[0], at[1] + e[0][1], at[2] + from[1]}, new double[]{at[0] + to[0], at[1] + e[1][1], at[2] + to[1]}, 60)
                .faded(Ease.soft(StarBeats.OVER - 0.3, StarBeats.OVER - 0.02, t), 0);
    }

    @Override
    public void tick(double t) {
        for (int i = 0; i < own.size(); i++) own.get(i).staged(i == 0 ? CityPoses.hero(way, t) : CityPoses.ours(way, i, t));
        for (int i = 0; i < folk.size(); i++) folk.get(i).staged(way == Light.TRADE && i == 0 ? CityPoses.ruler(t) : CityPoses.theirs(way, i, way == Light.FORCE ? 0.4 * theirs.get(i).late() - 1.2 : theirs.get(i).late(), t));
        if (in.whole) switch (way) {
            case TRADE -> {
                if (in.comes(StarBeats.SEALED - CityBeats.STAMPS)) VoyageMoment.sound(PrimordiaSounds.CITY_SEAL.get(), 1);
                if (in.comes(StarBeats.SEALED + 0.4)) VoyageMoment.sound(PrimordiaSounds.TRADE_DEAL.get(), 0.8f);
            }
            case FORCE -> {
                if (in.comes(0.2)) VoyageMoment.sound(PrimordiaSounds.BATTLE_HORN_BROKEN.get(), 0.7f);
                if (in.comes(CityBeats.PLANTED + 0.3)) VoyageMoment.sound(PrimordiaSounds.BATTLE_CHEER.get(), 0.9f);
            }
            default -> { if (in.comes(0.1)) VoyageMoment.anthem(in.m); }
        }
        if (in.comes(Math.max(in.from, ring.starts() - LightRing.LEADS))) VoyageMoment.sound(sound(way), 1);
    }

    static net.minecraft.sounds.SoundEvent sound(Light way) {
        return (way == Light.TRADE ? PrimordiaSounds.VOYAGE_STAR_TRADE : way == Light.FORCE ? PrimordiaSounds.VOYAGE_STAR_FORCE : PrimordiaSounds.VOYAGE_STAR_INFLUENCE).get();
    }

    @Override
    public double alone() { return in.whole ? 26 : 0; }

    @Override
    public void props(FxPen pen, Vec3 cam, double t) { if (ground(t)) StarFx.draw(pen, at[0] - cam.x, at[1] - cam.y, at[2] - cam.z, way, dye, t); }

    @Override
    public void night() {
        if (way == Light.INFLUENCE) GrantLight.night(Minecraft.getInstance().renderBuffers().bufferSource(), 0x0A1030, 0.5);
    }

    @Override
    public void lights(Vec3 o, Vec3 cam, double t) {
        if (!ground(t)) return;
        switch (way) {
            case TRADE -> {
                Vec3 star = o.add(0, StarFx.MODEL, 0);
                double k = Ease.soft(0.1, 0.9, t);
                GrantLight.glow(star, 1.1, 0xFFD890, 0.55 * k);
                for (int i = 0; i < 3; i++) GrantLight.ring(star, (0.45 + 0.22 * i) * k, 0.03, 0.01, way.mid, 0.6 * k);
            }
            case INFLUENCE -> {
                GrantLight.glow(o.add(0, 0.8, 0), 3.6, 0xFF9040, 0.4 + 0.05 * Math.sin(t * 9));
                for (int i = 0; i < theirs.size(); i++) { // a light goes up from each as it takes up the song
                    StarBeats.Spot s = theirs.get(i);
                    double since = t - CityPoses.joins(s.late()) * 0.6;
                    if (since < 0) continue;
                    double[] flat = turned(s.x(), s.z(), turns);
                    Vec3 foot = o.add(flat[0], 1.4, flat[1]), top = foot.add(-flat[0] * 0.04 * since, 1.2 * since + 1.6 * since * since, -flat[1] * 0.04 * since);
                    GrantLight.line(foot, top, 0.035, way.mid, 0.3);
                    GrantLight.spark(top, 0.24, way.hot, way.mid, 0.95);
                    GrantLight.glow(top, 0.9, way.mid, 0.35);
                }
            }
            default -> {
                GrantLight.glow(o.add(0, 0.2, 0), 2.6, way.mid, 0.6 * Ease.soft(CityBeats.PLANTED - 0.1, CityBeats.PLANTED, t) * (1 - Ease.soft(CityBeats.PLANTED, CityBeats.PLANTED + 0.9, t)));
                for (int i = 0; i < (few ? 14 : 34); i++) { // embers
                    double u = (i * 0.618 + t * 0.16) % 1, a = i * 2.4, r = 2 + 6 * ((i * 0.37) % 1);
                    GrantLight.spark(o.add(Math.cos(a) * r + 0.4 * Math.sin(t + i), 5.5 * u, Math.sin(a) * r), 0.06, way.hot, way.mid, 0.8 * (1 - u));
                }
            }
        }
    }

    /** The one who won it has their ship over the square. */
    @Override
    public void solids(Vec3 o, double t) {
        if (!ground(t) || way == Light.INFLUENCE) return;
        double[] flat = turned(way == Light.FORCE ? -5 + 0.5 * t : 6, -9, turns);
        ship.ifPresent(d -> StarWonView.hover(d, o.x + flat[0], o.y + 9 + 0.15 * Math.sin(t * 1.3), o.z + flat[1], 60 + 90 * turns, 0, StarWonView.ownPaint(), Minecraft.getInstance().renderBuffers().bufferSource(), VoyageMoment.light()));
    }

    @Override
    public void overlay(GuiGraphics g, double t) { if (!ground(t)) above.draw(g, t); }

    @Override
    public void ended() { above.close(); }
}
