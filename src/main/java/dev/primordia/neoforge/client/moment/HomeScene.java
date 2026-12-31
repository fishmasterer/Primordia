package dev.primordia.neoforge.client.moment;

import dev.primordia.core.anim.CityPoses;
import dev.primordia.core.fx.CityFx;
import dev.primordia.core.fx.FxPen;
import dev.primordia.core.fx.StarFx;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.CityBeats;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.HomeBeats;
import dev.primordia.core.moment.HomeBeats.Actor;
import dev.primordia.core.moment.HomeBeats.Who;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.moment.LightRing.Light;
import dev.primordia.core.moment.StarBeats;
import dev.primordia.core.moment.View;
import dev.primordia.core.voice.Voice;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.StarWonView;
import dev.primordia.neoforge.client.StationView;
import dev.primordia.neoforge.data.GenomeCodecs;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.VoyageMomentPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import dev.primordia.neoforge.voice.Voices;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** An empire is won at its headquarters ({@link HomeBeats}): in its leader's hall, from above its star, and from outside. */
final class HomeScene implements VoyageScene {
    private static final int BRIGHT = 0xF000F0;

    private final VoyageMoment in;
    private final Light way;
    private final String dye;
    private final boolean few = VoyageMoment.few(), station;
    private final StarWonView above;
    private final LightRing ring, last;
    private final Optional<ShipLayout> ours, theirs;
    private final HomeBeats.Seat seat;
    private final HomeBeats.Whole whole;
    private final long[] guns;
    private final Vec3 eye;
    /** Which side of the hall the view stands on, and how far off it stands outside; 0 where that can't be shown. */
    private final int side;
    private final double off;
    private final List<Actor> cast = new ArrayList<>();
    private final List<CreatureEntity> bodies = new ArrayList<>();
    private boolean turned;

    private HomeScene(VoyageMoment in, HomeBeats.Seat seat, HomeBeats.Whole whole) {
        this.in = in;
        this.seat = seat;
        this.whole = whole;
        way = StarScene.way(in.m);
        CompoundTag extra = in.m.extra(), home = extra.getCompound("Home");
        dye = DyeColor.byName(extra.getString("Dye"), DyeColor.CYAN).getName();
        ring = StarBeats.ring(true);
        last = whole.ring();
        above = new StarWonView(extra, way, ring, DyeColor.byName(dye, DyeColor.CYAN).getTextureDiffuseColor() & 0xFFFFFF, few);
        ours = StarWonView.ship(extra.getString("Ours"));
        theirs = StarWonView.ship(extra.getString("Theirs"));
        guns = home.getLongArray("Guns");
        station = home.getBoolean("Station");
        eye = Minecraft.getInstance().player.getEyePosition();
        off = home.getBoolean("Same") ? off() : 0;
        side = clear(1, 0).distanceToSqr(head()) >= clear(-1, 0).distanceToSqr(head()) ? 1 : -1;
        if (!in.whole) return;
        in.at[0] = seat.x();
        in.at[1] = seat.y();
        in.at[2] = seat.z();
        List<Genome> heroes = new ArrayList<>();
        for (Tag t : extra.getList("Heroes", Tag.TAG_COMPOUND)) genome(t).ifPresent(heroes::add);
        Optional<Genome> people = genome(extra.get("People"));
        int n = 0;
        for (Actor a : HomeBeats.cast(way, Math.max(0, heroes.size() - 1), few)) {
            boolean mine = a.who() == Who.HERO || a.who() == Who.OURS;
            Genome g = mine ? n < heroes.size() ? heroes.get(n++) : null : people.orElse(null);
            double[] at = seat.at(a.left(), a.front());
            double y = HomeBeats.floor(this::open, at[0], seat.y(), at[1]);
            if (g == null || Double.isNaN(y) && a.who() != Who.HERO && a.who() != Who.LEADER) continue; // no room for them in this hall
            cast.add(a);
            bodies.add(in.body(g, at[0], Double.isNaN(y) ? seat.y() : y, at[1], a.yaw(seat), a.size()));
        }
    }

    static VoyageScene make(VoyageMoment in) {
        double[] s = numbers(in.m, "Seat", 10), w = numbers(in.m, "Whole", 5);
        if (s == null || w == null) return null;
        return new HomeScene(in, new HomeBeats.Seat(s[0], s[1], s[2], s[3], java.util.Arrays.copyOfRange(s, 4, 10)), new HomeBeats.Whole(w[0], w[1], w[2], w[3], w[4]));
    }

    private static double[] numbers(VoyageMomentPayload m, String key, int n) {
        ListTag l = m.extra().getCompound("Home").getList(key, Tag.TAG_DOUBLE);
        return l.size() != n ? null : java.util.stream.IntStream.range(0, n).mapToDouble(l::getDouble).toArray();
    }

    /** It is on its way: until its ring has passed, this player sees the headquarters in the colours it had. */
    static void coming(ClientLevel level, VoyageMomentPayload m) {
        CompoundTag home = m.extra().getCompound("Home");
        double[] w = numbers(m, "Whole", 5);
        if (w == null || !home.getBoolean("Same") || !home.getBoolean("Station")) return; // a city's own cloth stays as it is
        StationView.hold(true);
        if (StarScene.way(m) == Light.FORCE) BannerTurn.hold(level, BlockPos.containing(w[0], w[1], w[2]), w[3] * 1.2, home.getString("Was"), m.extra().getString("Dye"), 100, 100);
    }

    /** It is over, or there was none: everything is as it will be. */
    static void came() {
        StationView.hold(false);
        BannerTurn.done();
    }

    private static Optional<Genome> genome(Tag t) { return t == null ? Optional.empty() : GenomeCodecs.GENOME.parse(NbtOps.INSTANCE, t).result(); }

    // ---- where the view stands --------------------------------------------------------------------------------------

    private boolean open(int x, int y, int z) {
        BlockPos p = new BlockPos(x, y, z);
        return in.level.getBlockState(p).getCollisionShape(in.level, p).isEmpty();
    }

    private Vec3 head() { return new Vec3(seat.x(), seat.y() + 1.9, seat.z()); }

    /** The view in the hall comes in to where nothing stands between it and the leader's place. */
    private Vec3 clear(int side, double t) {
        double[] e = seat.eye(side, t)[0];
        Vec3 to = new Vec3(e[0], e[1], e[2]), head = head(), out = to.subtract(head).normalize(), past = head.add(out.scale(1.2));
        var hit = in.level.clip(new ClipContext(past, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty()));
        return hit.getType() == HitResult.Type.MISS ? to : hit.getLocation().subtract(out.scale(0.5));
    }

    /** How far off the whole of it can be seen from here, or 0. */
    private double off() {
        if (station) return HomeBeats.OFF[0]; // what isn't there in blocks is drawn from far off
        int seen = Minecraft.getInstance().options.getEffectiveRenderDistance() * 16 - 16;
        for (double off : HomeBeats.OFF) {
            double[] e = whole.eye(off, HomeBeats.OUTSIDE)[0];
            if (Math.max(Math.abs(e[0] - eye.x), Math.abs(e[2] - eye.z)) > seen || !in.level.hasChunk((int) Math.floor(e[0]) >> 4, (int) Math.floor(e[2]) >> 4)) continue;
            boolean all = true;
            for (int i = 0; i < 4; i++) {
                double x = whole.x() + (i % 2 == 0 ? 0.7 : -0.7) * whole.half(), z = whole.z() + (i < 2 ? 0.7 : -0.7) * whole.half();
                all &= Math.max(Math.abs(x - eye.x), Math.abs(z - eye.z)) <= seen && in.level.hasChunk((int) Math.floor(x) >> 4, (int) Math.floor(z) >> 4);
            }
            if (all) return off;
        }
        return 0;
    }

    private boolean hall(double t) { return in.whole && t < HomeBeats.OVER; }

    private boolean outside(double t) { return off > 0 && t >= HomeBeats.OUTSIDE; }

    @Override
    public View view(double t, float partial) {
        if (hall(t)) {
            Vec3 e = clear(side, t);
            return View.at(new double[]{e.x, e.y, e.z}, seat.eye(side, t)[1], 64).faded(Ease.soft(HomeBeats.OVER - 0.3, HomeBeats.OVER - 0.02, t), 0);
        }
        if (!outside(t)) return View.at(new double[]{eye.x, eye.y, eye.z}, new double[]{eye.x, eye.y, eye.z + 1}, 60); // all of it is drawn over
        double[][] e = whole.eye(off, t);
        if (!station) e[0][1] = Math.max(e[0][1], in.level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(e[0][0]), (int) Math.floor(e[0][2])) + 6); // hills
        return View.at(e[0], e[1], 60).faded(1 - Ease.soft(HomeBeats.OUTSIDE, HomeBeats.OUTSIDE + 0.35, t), 0);
    }

    @Override
    public double alone() { return in.whole ? 26 : 0; }

    // ---- as it plays ------------------------------------------------------------------------------------------------

    @Override
    public void tick(double t) {
        for (int i = 0; i < bodies.size(); i++) {
            Actor a = cast.get(i);
            bodies.get(i).staged(switch (a.who()) {
                case HERO -> CityPoses.hero(way, t);
                case OURS -> CityPoses.ours(way, i, t);
                case LEADER -> way == Light.TRADE ? CityPoses.ruler(t) : CityPoses.theirs(way, i, 0, t);
                case GUARD -> CityPoses.theirs(Light.FORCE, i, 0.4 * a.late() - 0.6, t);
                case THEIRS -> CityPoses.theirs(way, i, a.late(), t);
            });
        }
        if (in.whole) switch (way) {
            case TRADE -> {
                if (in.comes(CityBeats.SEALED - CityBeats.STAMPS)) VoyageMoment.sound(PrimordiaSounds.CITY_SEAL.get(), 1);
                if (in.comes(CityBeats.SEALED + 0.4)) VoyageMoment.sound(PrimordiaSounds.TRADE_DEAL.get(), 0.8f);
            }
            case FORCE -> {
                if (in.comes(0.2)) VoyageMoment.sound(PrimordiaSounds.BATTLE_HORN_BROKEN.get(), 0.8f);
                if (in.comes(CityBeats.PLANTED + 0.3) && !bodies.isEmpty()) for (Voice.Layer l : Voice.speak(Voices.profile(bodies.get(0)), Voice.Utterance.ROAR, new java.util.Random())) {
                    SoundEvent v = Voices.sound(l.sound());
                    if (v != null) RingLight.flat(v, l.volume(), l.pitch());
                }
            }
            default -> { if (in.comes(0.1)) VoyageMoment.anthem(in.m); }
        }
        if (in.comes(Math.max(in.from, ring.starts() + HomeBeats.STAR - LightRing.LEADS))) VoyageMoment.sound(StarScene.sound(way), 1);
        if (in.comes(HomeBeats.OUTSIDE)) VoyageMoment.sound(sound(way), 1);
        if (!turned && t >= last.starts() + last.lasts() * 0.4) {
            turned = true;
            StationView.hold(false);
        }
        BannerTurn.turn(last, t);
        if (outside(t) && way == Light.FORCE && !few) for (long g : guns) if (in.level.random.nextInt(3) == 0) {
            BlockPos p = BlockPos.of(g);
            in.level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, p.getX() + in.level.random.nextDouble(), p.getY() + 2, p.getZ() + in.level.random.nextDouble(), 0, 0.09, 0);
        }
    }

    static SoundEvent sound(Light way) {
        return (way == Light.TRADE ? PrimordiaSounds.VOYAGE_HQ_PARTNERSHIP : way == Light.FORCE ? PrimordiaSounds.VOYAGE_HQ_CONQUEST : PrimordiaSounds.VOYAGE_HQ_UNION).get();
    }

    /** The table they sign over; the town's banner by whoever took the hall, or beside the leader's own. */
    @Override
    public void props(FxPen pen, Vec3 cam, double t) {
        if (!hall(t)) return;
        if (way == Light.TRADE) {
            Vec3 at = table();
            StarFx.draw(pen, at.x - cam.x, at.y - cam.y, at.z - cam.z, way, dye, t);
        }
        double k = way == Light.FORCE ? Ease.in(CityBeats.FALLEN, CityBeats.PLANTED, t) : Ease.out(1, 2, t);
        if (way == Light.FORCE && t < CityBeats.FALLEN) return;
        double[] at = seat.at(way == Light.TRADE ? -1.9 : 2.1, way == Light.TRADE ? 1.2 : -0.2);
        double y = HomeBeats.floor(this::open, at[0], seat.y(), at[1]);
        if (!Double.isNaN(y)) CityFx.planted(pen, at[0] - cam.x, y - cam.y + (way == Light.FORCE ? 3 : -3) * (1 - k), at[1] - cam.z, 3.4, 1.5, 1.1, "block/" + dye + "_wool", t);
    }

    private Vec3 table() {
        double[] at = seat.at(0, 2.2);
        double y = HomeBeats.floor(this::open, at[0], seat.y(), at[1]);
        return new Vec3(at[0], Double.isNaN(y) ? seat.y() : y, at[1]);
    }

    @Override
    public void lights(Vec3 o, Vec3 cam, double t) {
        if (hall(t)) {
            switch (way) {
                case TRADE -> {
                    Vec3 star = table().add(0, StarFx.MODEL, 0).subtract(cam);
                    double k = Ease.soft(0.1, 0.9, t);
                    GrantLight.glow(star, 1.1, 0xFFD890, 0.55 * k);
                    for (int i = 0; i < 3; i++) GrantLight.ring(star, (0.45 + 0.22 * i) * k, 0.03, 0.01, way.mid, 0.6 * k);
                }
                case FORCE -> {
                    for (int i = 0; i < (few ? 10 : 24); i++) { // embers
                        double u = (i * 0.618 + t * 0.16) % 1, a = i * 2.4, r = 1.5 + 4 * ((i * 0.37) % 1);
                        GrantLight.spark(o.add(Math.cos(a) * r, 4.5 * u, Math.sin(a) * r), 0.06, way.hot, way.mid, 0.8 * (1 - u));
                    }
                }
                default -> {
                    for (int i = 0; i < bodies.size(); i++) { // a light goes up from each as it takes up the song
                        double since = t - 0.6 * CityPoses.joins(cast.get(i).late());
                        if (since < 0) continue;
                        Vec3 foot = bodies.get(i).position().subtract(cam).add(0, 1.4, 0), top = foot.add(0, 1.2 * since + 1.2 * since * since, 0);
                        GrantLight.line(foot, top, 0.035, way.mid, 0.3);
                        GrantLight.spark(top, 0.22, way.hot, way.mid, 0.95);
                        GrantLight.glow(top, 0.9, way.mid, 0.35);
                    }
                }
            }
        } else if (outside(t)) {
            if (!station) {
                RingLight.draw(in.level, last, way, -1, t, cam);
                return;
            }
            double r = last.radius(t), k = last.strength(t);
            Vec3 middle = new Vec3(whole.x(), whole.y(), whole.z()).subtract(cam);
            if (r > 1 && k > 0.02) { // round a station there is no ground for it to run on
                GrantLight.ring(middle, r, 1.2, 0.4, way.hot, k);
                GrantLight.ring(middle, r, 5, 1.5, way.mid, 0.5 * k);
            }
        }
    }

    @Override
    public void solids(Vec3 o, double t) {
        if (!outside(t)) return;
        double[][] e = whole.eye(off, t);
        double ax = e[1][0] - e[0][0], az = e[1][2] - e[0][2], n = Math.hypot(ax, az);
        ax /= n;
        az /= n;
        Vec3 cam = new Vec3(in.at[0], in.at[1], in.at[2]).subtract(o);
        for (StarBeats.Ship s : HomeBeats.ships(way, t - HomeBeats.OUTSIDE, few)) {
            ShipLayout d = (s.ours() ? ours.or(() -> theirs) : theirs.or(() -> ours)).orElse(null);
            if (d == null) continue;
            // Right of the view is -az, ax.
            double x = whole.x() + whole.half() * (-az * s.right() + ax * s.away()) - cam.x, z = whole.z() + whole.half() * (ax * s.right() + az * s.away()) - cam.z, y = whole.y() + whole.half() * s.h() - cam.y;
            double nx = -az * s.toRight() + ax * s.toAway(), nz = ax * s.toRight() + az * s.toAway();
            StarWonView.hover(d, x, y, z, Math.toDegrees(Math.atan2(-nx, nz)), 0, s.ours() ? StarWonView.ownPaint() : -1, Minecraft.getInstance().renderBuffers().bufferSource(), BRIGHT);
        }
    }

    @Override
    public void overlay(GuiGraphics g, double t) { if (!hall(t) && !outside(t)) above.draw(g, t - HomeBeats.STAR); }

    @Override
    public void ended() {
        above.close();
        came();
    }
}
