package dev.primordia.neoforge.client.moment;

import dev.primordia.core.anim.EndingPoses;
import dev.primordia.core.civ.Ending;
import dev.primordia.core.fx.EndingFx;
import dev.primordia.core.fx.FxPen;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.CityBeats;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.EndingBeats;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.View;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.AnthemPlayer;
import dev.primordia.neoforge.client.Touch;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.AnthemPayloads;
import dev.primordia.neoforge.network.CityMomentPayload;
import dev.primordia.neoforge.network.EndingPayload;
import dev.primordia.neoforge.remains.RemainsEntity;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * The Civilization stage ends ({@link EndingBeats}, docs/city-moments.md). Who is at the Spire, or at the Hall, sees a scene with a view of its own;
 * the bodies in it are this client's, and the real ones are left out until it is over. A member elsewhere keeps the controls and sees its light
 * over the horizon, and then the card.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class EndingMoment implements Moment {
    private static final int FIRST_ID = -7_940_000, BODIES = 100;
    private static final double ALONE = 72;
    /** Ticks it waits for a quiet moment, and that have to pass after a blow. */
    private static final int WAITS = 400, CALM = 60;
    /** Seconds a light stands over the horizon for one who is elsewhere. */
    private static final double FAR = 10;

    private static EndingMoment now;
    private static EndingPayload waiting;
    private static int waited, lastHurt = -CALM;
    /** What one who is elsewhere sees, and when it began. */
    private static EndingPayload away;
    private static long awayFrom;
    private static boolean ran;

    private final ClientLevel level;
    private final EndingPayload m;
    private final Ending ending;
    private final int mid;
    private final double[] at;
    private final double top;
    private final EndingBeats.Eyes eyes;
    private final LightRing ring;
    private final MomentCard card;
    private final List<EndingFx.Flag> flags = new ArrayList<>();
    /** The ground under each lamp of the roads that light up after The Grand Bargain. */
    private final double[][] lamps;
    private final List<EndingPayload.City> cities;
    private final List<CityBeats.Spot> rulers;
    private final List<String> dyes = new ArrayList<>();
    private final List<CreatureEntity> bodies = new ArrayList<>(), town = new ArrayList<>(), kings = new ArrayList<>();
    private final CreatureEntity hero;
    private double seconds, before = -0.01;

    // ---- how it begins ------------------------------------------------------------------------------------------------------

    /** The server says so. */
    public static void told(EndingPayload m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || Ending.byId(m.ending()).isEmpty() || m.light() > LightRing.Light.TRADE.ordinal()) return;
        waited = 0;
        if (m.how() == EndingPayload.SCENE || m.how() == EndingPayload.CARD) {
            waiting = m;
            return;
        }
        away = m;
        awayFrom = mc.level.getGameTime();
        ran = false;
        flat(PrimordiaSounds.SPIRE_BELL.get(), 0.5f, 0.7f);
        m.here().ifPresent(h -> BannerTurn.hold(mc.level, new BlockPos(h.x(), h.y(), h.z()), h.far(), h.was(), m.dye()));
    }

    private static void flat(net.minecraft.sounds.SoundEvent s, float volume, float pitch) { RingLight.flat(s, volume, pitch); }

    private static int colour(EndingPayload m) { return m.light() >= 0 ? LightRing.Light.values()[m.light()].mid : m.ending().equals(Ending.UNION.id) ? EndingBeats.UNITED : m.rgb(); }

    private static MomentCard card(EndingPayload m) {
        String kick = switch (Ending.byId(m.ending()).orElseThrow()) {
            case EVERY_CITY -> I18n.get("primordia.msg.civ.spire.last_banner");
            case UNION -> I18n.get("primordia.msg.civ.union.title");
            case LAST_ACT -> I18n.get(m.act().isEmpty() ? "primordia.msg.civ.spire.last_banner" : "primordia.msg.civ.acts.name." + m.act());
        };
        return new MomentCard(kick, I18n.get("primordia.msg.civ.spire.one", m.town()), I18n.get(m.ending().equals(Ending.LAST_ACT.id) ? "primordia.ui.city_moment.all" : "primordia.ui.ending." + m.ending()), colour(m));
    }

    private static void anthem(EndingPayload m) {
        if (!m.tune().isEmpty()) AnthemPlayer.hear(new AnthemPayloads.Play(m.townId(), Minecraft.getInstance().player.blockPosition(), m.tune(), false));
    }

    /** Without a scene: the card and its sounds. */
    private static void plain(EndingPayload m) {
        waiting = null;
        MomentCard.show(card(m));
        if (m.how() == EndingPayload.SCENE) flat(PrimordiaSounds.SPIRE_BELL.get(), 0.8f, 0.7f);
        flat(PrimordiaSounds.STAGE_ADVANCE.get(), 0.8f, 1);
        anthem(m);
    }

    private static void begin(Minecraft mc, EndingPayload m) {
        waiting = null;
        MomentPlayer.stop();
        EndingMoment c = new EndingMoment(mc.level, m);
        now = c;
        if (!MomentPlayer.play(c, 0)) {
            c.ended();
            plain(m);
            return;
        }
        PacketDistributor.sendToServer(new CityMomentPayload.Watch(true));
    }

    /** Whether nothing else has this player's eyes. The page the act or the union was called from gives way. */
    private static boolean free(Minecraft mc) {
        LocalPlayer me = mc.player;
        return me.isAlive() && !me.isSpectator() && me.tickCount - lastHurt >= CALM && (me.onGround() || me.isInWater() || me.isPassenger() || me.getAbilities().flying) && !MomentPlayer.holding()
                && (mc.screen == null || waited >= 30 && !(mc.screen instanceof net.minecraft.client.gui.screens.inventory.AbstractContainerScreen<?>));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            waiting = null;
            away = null;
            return;
        }
        if (mc.isPaused()) return;
        if (mc.player.hurtTime > 0 || mc.player.tickCount < lastHurt) lastHurt = mc.player.hurtTime > 0 ? mc.player.tickCount : -CALM;
        if (away != null) goesOver(mc);
        if (waiting == null) return;
        waited++;
        if (waiting.how() == EndingPayload.CARD) {
            if (mc.screen == null && waited > 60) plain(waiting);
        } else if (MomentPlayer.length() == Opening.Length.OFF || waited > WAITS) plain(waiting);
        else if (free(mc)) {
            if (mc.screen != null) mc.setScreen(null);
            begin(mc, waiting);
        }
    }

    /** For one who is elsewhere: the ring of a last act runs through the streets they are in as it gets there, and at the end the card comes. */
    private static void goesOver(Minecraft mc) {
        double t = (mc.level.getGameTime() - awayFrom) / 20.0;
        EndingPayload m = away;
        if (m.here().isPresent() && m.light() >= 0) {
            EndingPayload.Here h = m.here().get();
            if (t >= 3 && !ran) {
                ran = true;
                CityMoment.runs(mc.level, new BlockPos(h.x(), h.y(), h.z()), h.far(), LightRing.Light.values()[m.light()]);
            }
        }
        glad(mc, m, t);
        if (t < FAR) return;
        away = null;
        plain(m);
    }

    /** The people of a city that a last act takes, as its light has gone by them: they bow, or cheer, or nod to each other. */
    private static void glad(Minecraft mc, EndingPayload m, double t) {
        if (m.here().isEmpty() || m.light() < 0) return;
        EndingPayload.Here h = m.here().get();
        LightRing.Light way = LightRing.Light.values()[m.light()];
        LightRing ring = new LightRing(h.x() + 0.5, h.y() + 1, h.z() + 0.5, h.far(), 3 + LightRing.LEADS, LightRing.seconds(h.far()));
        for (CreatureEntity c : mc.level.getEntitiesOfClass(CreatureEntity.class, new AABB(new BlockPos(h.x(), h.y(), h.z())).inflate(h.far(), 24, h.far()), EndingMoment::citizen)) {
            double s = t - ring.starts() - ring.lasts() * Math.hypot(c.getX() - ring.x(), c.getZ() - ring.z()) / Math.max(1, ring.far());
            c.staged(t >= FAR || s < 0 || s > EndingPoses.GLAD ? null : EndingPoses.street(way, c.getId(), s));
        }
    }

    /** One who stands about in a town, not somebody's companion, nor in a fight, nor asleep. */
    private static boolean citizen(CreatureEntity c) { return c.isDoorWidth() && !c.isCompanion() && c.isAlive() && c.activity() != dev.primordia.core.anim.Activity.REST && !c.isDowned() && !c.isPassenger() && !c.isAggressive() && c.hurtTime == 0; }

    // ---- the scene ------------------------------------------------------------------------------------------------------------

    private EndingMoment(ClientLevel level, EndingPayload m) {
        this.level = level;
        this.m = m;
        ending = Ending.byId(m.ending()).orElseThrow();
        mid = colour(m);
        at = new double[]{m.x() + 0.5, m.y(), m.z() + 0.5};
        top = m.spire() ? EndingBeats.SPIRE_TOP : roof();
        cities = m.cities();
        double sight = Math.max(64, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16 - 24);
        List<double[]> places = cities.stream().map(c -> EndingBeats.seen(c.x() + 0.5 - at[0], c.z() + 0.5 - at[2], sight)).toList();
        ring = EndingBeats.ring(at[0], at[1] + 1, at[2], sight);
        eyes = EndingBeats.eyes(ground, top, places);
        card = card(m);
        for (int i = 0; i < places.size(); i++) {
            double[] p = places.get(i);
            double y = height(p[0], p[1]);
            flags.add(new EndingFx.Flag(p[0], y, p[1], lands(i, p)));
        }
        lamps = new double[flags.size()][33];
        for (int i = 0; i < lamps.length; i++) {
            EndingFx.Flag f = flags.get(i);
            double far = Math.max(1, Math.hypot(f.x(), f.z())), n = Math.min(few() ? 14 : 32, (int) (far / 4));
            for (int j = 0; j < n; j++) {
                double v = j / n, bend = Math.sin(v * Math.PI * 2 + i) * 5;
                lamps[i][j] = height(f.x() * v - f.z() / far * bend, f.z() * v + f.x() / far * bend);
            }
        }
        List<Genome> heroes = m.heroes();
        hero = heroes.isEmpty() ? null : body(heroes.get(0), EndingBeats.hero(eyes, ground), 0);
        int others = Math.min(heroes.size() - 1, few() ? 3 : EndingPayload.HEROES);
        if (others > 0) {
            List<CityBeats.Spot> spots = EndingBeats.town(eyes, others, ground);
            for (int i = 0; i < spots.size(); i++) town.add(body(heroes.get(i + 1), spots.get(i), 0));
        }
        rulers = EndingBeats.rulers(eyes, m.rulers().size(), ground);
        for (int i = 0; i < rulers.size(); i++) {
            EndingPayload.Ruler r = m.rulers().get(i);
            dyes.add(r.dye());
            kings.add(rulers.get(i) == null ? null : body(r.genome(), rulers.get(i), r.dress()));
        }
    }

    /** The second the i-th city's flag opens: as its arc lands, or as the ring goes over it. */
    private double lands(int i, double[] p) {
        if (ending != Ending.LAST_ACT) return EndingBeats.arc(i, cities.size()) + EndingBeats.FLIES;
        double t = ring.starts();
        while (t < ring.starts() + ring.lasts() && !ring.passed(at[0] + p[0], at[2] + p[1], t)) t += 0.05;
        return t;
    }

    /** How high the light stands over a Hall: a little over its roof. */
    private double roof() {
        double h = 0;
        for (int dx = -6; dx <= 6; dx += 2) for (int dz = -6; dz <= 6; dz += 2) h = Math.max(h, level.getHeight(Heightmap.Types.MOTION_BLOCKING, m.x() + dx, m.z() + dz) - m.y());
        return Math.clamp(h + 3, 8, 24);
    }

    /** The ground at a place, or that of the town where this client has none. */
    private double height(double x, double z) {
        BlockPos p = BlockPos.containing(at[0] + x, 0, at[2] + z);
        if (!level.hasChunk(p.getX() >> 4, p.getZ() >> 4)) return 0;
        return Math.clamp(level.getHeight(Heightmap.Types.MOTION_BLOCKING, p.getX(), p.getZ()) - at[1], -24, 60);
    }

    private static boolean few() { return Touch.on() || Minecraft.getInstance().options.particles().get() == ParticleStatus.MINIMAL; }

    private final CityBeats.Ground ground = new CityBeats.Ground() {
        @Override
        public double top(double x, double z) {
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            int bx = (int) Math.floor(at[0] + x), bz = (int) Math.floor(at[2] + z);
            for (int up = 3; up >= -3; up--) {
                if (!empty(p.set(bx, m.y() + up, bz)) || !empty(p.set(bx, m.y() + up + 1, bz))) continue;
                var shape = level.getBlockState(p.set(bx, m.y() + up - 1, bz)).getCollisionShape(level, p);
                if (!shape.isEmpty()) return up - 1 + Math.min(1, shape.max(net.minecraft.core.Direction.Axis.Y));
            }
            return Double.NaN;
        }

        private boolean empty(BlockPos p) { return level.getBlockState(p).getCollisionShape(level, p).isEmpty(); }

        @Override
        public boolean clear(double[] a, double[] b) {
            Vec3 from = new Vec3(at[0] + a[0], at[1] + a[1], at[2] + a[2]), to = new Vec3(at[0] + b[0], at[1] + b[1], at[2] + b[2]);
            return level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, CollisionContext.empty())).getType() == HitResult.Type.MISS;
        }
    };

    private CreatureEntity body(Genome g, CityBeats.Spot s, int dress) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        c.setNoAi(true);
        c.setGenome(g);
        c.getAttribute(Attributes.SCALE).setBaseValue(s.size());
        c.setNoGravity(true);
        c.noPhysics = true;
        c.setSilent(true);
        c.setInvulnerable(true);
        c.setId(FIRST_ID - bodies.size());
        c.setUUID(UUID.randomUUID());
        if (dress != 0) c.setDress(dress);
        float yaw = (float) s.yaw();
        c.moveTo(at[0] + s.x(), at[1] + s.y(), at[2] + s.z(), yaw, 0);
        c.yRotO = c.yBodyRot = c.yBodyRotO = c.yHeadRot = c.yHeadRotO = yaw;
        level.addEntity(c);
        bodies.add(c);
        return c;
    }

    private boolean comes(double second) { return before < second && seconds >= second; }

    @Override
    public void tick(double t) {
        before = seconds == 0 ? -0.01 : seconds;
        seconds = t;
        for (CreatureEntity c : bodies) c.setOnGround(true);
        if (hero != null) hero.staged(EndingPoses.hero(t));
        for (int i = 0; i < town.size(); i++) town.get(i).staged(EndingPoses.town(i, t));
        for (int i = 0; i < kings.size(); i++) if (kings.get(i) != null) kings.get(i).staged(EndingPoses.ruler(i, kings.size(), t));
        if (comes(0.2) || comes(2)) flat(PrimordiaSounds.SPIRE_BELL.get(), 0.9f, 0.7f);
        if (ending == Ending.LAST_ACT && m.light() >= 0 && comes(ring.starts() - LightRing.LEADS)) RingLight.sound(LightRing.Light.values()[m.light()], 1);
        if (comes(EndingBeats.OPENS + 1)) anthem(m);
        if (ending == Ending.UNION) for (int i = 0; i < kings.size(); i++) if (comes(EndingBeats.beam(i, kings.size()))) flat(PrimordiaSounds.FESTIVAL_BELL.get(), 0.6f, (float) Math.pow(2, Math.min(12, i * 2) / 12.0));
        if (ending == Ending.EVERY_CITY && comes(EndingBeats.OPENS + 2)) flat(PrimordiaSounds.CHEER.get(), 0.8f, 1);
        if (ending == Ending.LAST_ACT && m.light() >= 0) for (int i = 0; i < flags.size(); i++) {
            EndingFx.Flag f = flags.get(i);
            LightRing.Light way = LightRing.Light.values()[m.light()];
            if (way == LightRing.Light.INFLUENCE && i < 6 && comes(f.from())) flat(PrimordiaSounds.CITY_AGREES.get(), 0.5f, 0.9f + 0.05f * i);
            if (way == LightRing.Light.FORCE && t > f.from() && !few() && (int) (t * 20) % 3 == i % 3)
                level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, at[0] + f.x() + level.random.nextGaussian() * 12, at[1] + f.y() + 5, at[2] + f.z() + level.random.nextGaussian() * 12, 0.06, 0.09, 0);
        }
        if (comes(EndingBeats.CARD)) flat(PrimordiaSounds.STAGE_ADVANCE.get(), 1, 1);
    }

    @Override
    public double length() { return EndingBeats.LENGTH; }

    @Override
    public View view(double t, float partial) { return EndingBeats.view(ending, at, eyes, top, t); }

    @Override
    public boolean holds() { return true; }

    @Override
    public boolean alive() { return Minecraft.getInstance().level == level; }

    @Override
    public boolean canSkip(double t) { return true; }

    @Override
    public void skip() { MomentPlayer.stop(); }

    @Override
    public boolean hintAtOnce() { return true; }

    @Override
    public void ended() {
        if (now == this) now = null;
        for (Entity e : bodies) level.removeEntity(e.getId(), Entity.RemovalReason.DISCARDED);
        if (Minecraft.getInstance().level != level) return;
        if (seconds < EndingBeats.CARD + 1) MomentCard.show(card); // one who skipped it still reads how it ended
        if (Minecraft.getInstance().getConnection() != null) PacketDistributor.sendToServer(new CityMomentPayload.Watch(false));
    }

    @Override
    public void overlay(GuiGraphics g, double t) { card.draw(g, EndingBeats.CARD, EndingBeats.LENGTH, t); }

    // ---- who is in the picture ------------------------------------------------------------------------------------------------

    public static boolean on() { return now != null; }

    /** Which second of one plays, or -1. For pictures of it. */
    public static double playing() { return now == null ? -1 : now.seconds; }

    /** Whether this body is only of a scene, with no name over it. */
    public static boolean actor(Entity e) { return now != null && e.getId() <= FIRST_ID && e.getId() > FIRST_ID - BODIES && now.bodies.contains(e); }

    private static boolean near(Entity e) { return now != null && e.level() == now.level && e.distanceToSqr(now.at[0], now.at[1], now.at[2]) < ALONE * ALONE; }

    /** Whether something is left out of the picture: whoever is really there. */
    public static boolean leavesOut(Entity e) { return near(e) && (e instanceof CreatureEntity || e instanceof RemainsEntity) && !actor(e); }

    public static boolean hides(Player p) { return near(p); }

    // ---- what is drawn ----------------------------------------------------------------------------------------------------------

    public static int light() { return LevelRenderer.getLightColor(now.level, BlockPos.containing(now.at[0], now.at[1] + now.top, now.at[2])); }

    public static void props(FxPen pen, Vec3 cam, float partial) {
        EndingFx.draw(pen, now.at[0] - cam.x, now.at[1] - cam.y, now.at[2] - cam.z, now.ending, now.m.dye(), now.top, now.flags, now.rulers, now.dyes, now.m.rulers().stream().map(EndingPayload.Ruler::cities).toList(), now.seconds + partial / 20);
    }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        ClientLevel level = Minecraft.getInstance().level;
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || level == null) return;
        float pt = e.getPartialTick().getGameTimeDeltaPartialTick(false);
        if (now != null && now.level == level) now.lights(e, now.seconds + pt / 20);
        else if (away != null) over(e, (level.getGameTime() - awayFrom + pt) / 20);
    }

    /** A column where the Spire lies, for one who is elsewhere, drawn as far off as their game shows. */
    private static void over(RenderLevelStageEvent e, double t) {
        Vec3 cam = e.getCamera().getPosition();
        double sight = Math.max(64, Minecraft.getInstance().options.getEffectiveRenderDistance() * 16 - 24), k = Ease.soft(0.4, 1.6, t) * (1 - Ease.soft(FAR - 1.5, FAR, t));
        double[] p = EndingBeats.seen(away.x() + 0.5 - cam.x, away.z() + 0.5 - cam.z, sight);
        Vec3 o = new Vec3(p[0], Math.clamp(away.y() - cam.y, -40, 40), p[1]);
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        GrantLight.night(buffers, colour(away), 0.1 * k);
        GrantLight.begin(buffers, e.getCamera());
        GrantLight.pillar(o, 7, 150, colour(away), 0.8 * k);
        GrantLight.pillar(o, 2, 150, 0xFFFFFF, 0.6 * k);
        GrantLight.end();
    }

    private static double hash(int a, int b) {
        double x = Math.sin(a * 127.1 + b * 311.7) * 43758.5453;
        return x - Math.floor(x);
    }

    private void lights(RenderLevelStageEvent e, double t) {
        Vec3 cam = e.getCamera().getPosition(), o = new Vec3(at[0] - cam.x, at[1] - cam.y, at[2] - cam.z), head = o.add(0, top, 0);
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        GrantLight.night(buffers, EndingBeats.air(ending), EndingBeats.airs(ending, t));
        GrantLight.begin(buffers, e.getCamera());
        double lit = Ease.soft(EndingBeats.OPENS, EndingBeats.OPENS + 0.8, t);
        GrantLight.glow(head, 5, mid, 0.7 * lit);
        GrantLight.glow(head, 1.8, 0xFFFFFF, 0.8 * lit);
        if (ending == Ending.UNION) union(o, head, t);
        else {
            if (ending == Ending.LAST_ACT && m.light() >= 0) RingLight.draw(level, ring, LightRing.Light.values()[m.light()], -1, t, cam);
            for (int i = 0; i < flags.size(); i++) {
                city(o, i, t);
                if (ending == Ending.LAST_ACT && m.light() >= 0) after(o, i, t, LightRing.Light.values()[m.light()]);
            }
        }
        stars(t);
        GrantLight.end();
    }

    /** The arc that goes to a city, and the column that stands there. */
    private void city(Vec3 o, int i, double t) {
        EndingFx.Flag f = flags.get(i);
        int rgb = ending == Ending.EVERY_CITY ? m.rgb() : mid;
        if (ending == Ending.EVERY_CITY) {
            double u = (t - EndingBeats.arc(i, flags.size())) / EndingBeats.FLIES, fades = 1 - Ease.soft(EndingBeats.CARD, EndingBeats.CARD + 2, t);
            int n = few() ? 14 : 34;
            for (int k = 0; k <= n; k++) {
                double v = (double) k / n;
                if (v > u) break;
                double[] p = EndingBeats.along(top, f.x(), f.y(), f.z(), v);
                double hot = Math.max(0.35, 1 - (u - v) * 3) * fades;
                GrantLight.spark(o.add(p[0], p[1], p[2]), 0.5 + 0.9 * v, 0xFFF4D0, 0xFFC84A, hot);
            }
        }
        double k = Ease.out(0, 0.9, t - f.from()) * (1 - 0.6 * Ease.soft(EndingBeats.CARD, EndingBeats.STARS, t));
        if (k <= 0.01) return;
        Vec3 foot = o.add(f.x(), f.y(), f.z());
        GrantLight.pillar(foot, 5, 60 * k, rgb, 0.75 * k);
        GrantLight.pillar(foot, 1.6, 60 * k, 0xFFFFFF, 0.5 * k);
        GrantLight.glow(foot.add(0, 4, 0), 9 * k, rgb, 0.5 * (1 - Ease.soft(0, 1.5, t - f.from())));
    }

    /**
     * What a last act leaves behind its ring at a city: fires after The Last March, lights that rise after The Great Chorus, and after The Grand
     * Bargain bright windows and a road of lamps from the Spire.
     */
    private void after(Vec3 o, int i, double t, LightRing.Light way) {
        EndingFx.Flag f = flags.get(i);
        double s = t - f.from(), k = Ease.soft(0, 0.8, s);
        if (way == LightRing.Light.TRADE) {
            double u = Ease.line(ring.starts(), f.from() + 0.4, t);
            int n = Math.min(few() ? 14 : 32, (int) (Math.hypot(f.x(), f.z()) / 4));
            for (int j = 3; j < n && j <= n * u; j++) {
                double v = (double) j / n, bend = Math.sin(v * Math.PI * 2 + i) * 5, far = Math.max(1, Math.hypot(f.x(), f.z()));
                Vec3 p = o.add(f.x() * v - f.z() / far * bend, lamps[i][j] + 2, f.z() * v + f.x() / far * bend);
                GrantLight.spark(p, 0.7, 0xFFF6D8, 0xFFD070, 0.95);
                GrantLight.glow(p, 2.6, 0xFFC860, 0.35);
            }
        }
        if (k < 0.01) return;
        int n = Math.min(few() ? 8 : 22, (few() ? 100 : 300) / Math.max(1, flags.size()));
        for (int j = 0; j < n; j++) {
            double a = 6.283 * hash(i * 97 + j, 1), r = 26 * Math.sqrt(hash(i * 97 + j, 2)), u = (t * (0.1 + 0.08 * hash(j, 3)) + hash(j, 4)) % 1;
            Vec3 foot = o.add(f.x() + Math.cos(a) * r, f.y(), f.z() + Math.sin(a) * r);
            switch (way) {
                case FORCE -> {
                    double burns = k * (0.75 + 0.25 * Math.sin(t * 7 + j));
                    if (j % 3 == 0) GrantLight.glow(foot.add(0, 1.5, 0), 3.5, 0xFF5A20, 0.5 * burns);
                    GrantLight.spark(foot.add(4 * u, 1 + 16 * u, 0), 0.4, 0xFFD090, 0xFF6A20, k * Math.sin(Math.PI * u));
                }
                case INFLUENCE -> GrantLight.spark(foot.add(Math.sin(t + j), 3 + 22 * u, 0), 0.6, 0xFFF0C0, 0xFFC860, k * Math.sin(Math.PI * u));
                default -> GrantLight.spark(foot.add(0, 3 + 4 * hash(j, 5), 0), 0.6, 0xFFFFFF, 0x9AD0FF, k * (0.8 + 0.2 * Math.sin(t * 2 + j)));
            }
        }
    }

    /** Each ruler's beam in its own colour, and all of them white once the last has come. */
    private void union(Vec3 o, Vec3 head, double t) {
        int n = rulers.size();
        double white = Ease.soft(EndingBeats.meets(n) - 0.4, EndingBeats.meets(n), t);
        for (int i = 0; i < n; i++) {
            CityBeats.Spot s = rulers.get(i);
            double u = Ease.out(0, 0.8, t - EndingBeats.beam(i, n));
            if (s == null || u <= 0) continue;
            beam(o.add(s.x(), s.y() + 2.2, s.z()), head, u, GrantLight.mix(m.rulers().get(i).rgb(), 0xFFFFFF, white));
        }
        if (hero != null) beam(o.add(hero.getX() - at[0], 2.2, hero.getZ() - at[2]), head, Ease.out(0, 0.8, t - EndingBeats.OPENS), GrantLight.mix(m.rgb(), 0xFFFFFF, white));
        GrantLight.pillar(head, 3, 70 * white, 0xFFF8E8, 0.9 * white);
        GrantLight.glow(head, 9, 0xFFF8E8, 0.6 * white);
    }

    private static void beam(Vec3 from, Vec3 to, double u, int rgb) {
        int n = few() ? 16 : 40;
        for (int k = 0; k <= n * u; k++) {
            Vec3 p = from.lerp(to, (double) k / n);
            GrantLight.spark(p, 0.32, 0xFFFFFF, rgb, 0.8);
            if (k % 3 == 0) GrantLight.glow(p, 0.9, rgb, 0.35);
        }
    }

    /** The stars come out for the last seconds, whatever the hour. */
    private void stars(double t) {
        double k = Ease.soft(EndingBeats.STARS - 0.2, EndingBeats.STARS + 0.8, t);
        if (k < 0.01) return;
        for (int i = 0; i < (few() ? 60 : 160); i++) {
            double a = 6.283 * hash(i, 1), up = 0.15 + 0.85 * hash(i, 2), flat = Math.sqrt(1 - up * up);
            GrantLight.spark(new Vec3(Math.cos(a) * flat * 90, up * 90, Math.sin(a) * flat * 90), 0.25 + 0.35 * hash(i, 3), 0xFFFFFF, 0xBFD4FF, k * (0.6 + 0.4 * Math.sin(t * 2 + i)));
        }
    }
}
