package dev.primordia.neoforge.client.moment;

import dev.primordia.core.anim.CityPoses;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.HeldKind;
import dev.primordia.core.civ.rival.RoadParties;
import dev.primordia.core.fx.CityFx;
import dev.primordia.core.fx.FxPen;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.CityBeats;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.View;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.vehicle.VehicleEntity;
import dev.primordia.neoforge.client.AnthemPlayer;
import dev.primordia.neoforge.client.BargainScreen;
import dev.primordia.neoforge.client.CityOfferScreen;
import dev.primordia.neoforge.client.Touch;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.AnthemPayloads;
import dev.primordia.neoforge.network.CityMomentPayload;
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
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.levelgen.Heightmap;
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
 * A city changes hands ({@link CityBeats}, docs/city-moments.md). Won, it is a scene with a view of its own, whole the first time in each way and
 * then only its end; the bodies in it are this client's, and the real ones are left out until it is over. Lost, the light runs through the
 * streets round a player who keeps the controls.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class CityMoment implements Moment {
    private static final int FIRST_ID = -7_920_000;
    private static final double ALONE = 72;
    /** Ticks it waits for a quiet moment, and that have to pass after a blow. */
    private static final int WAITS = 400, CALM = 60;

    private static CityMoment now;
    private static CityMomentPayload waiting;
    private static int waited, lastHurt = -CALM;
    /** A ring that runs through the streets, by whose clock banners turn, and when it set out. */
    private static LightRing loose;
    private static long looseFrom;
    /** A rival's cart at the gate of a city it has taken. */
    private static VehicleEntity cart;
    private static int cartAge;

    private final ClientLevel level;
    private final CityMomentPayload m;
    private final LightRing.Light way;
    private final LightRing ring;
    private final double from;
    private final double[] at;
    private final CityBeats.Eyes eyes;
    private final double[] tops = new double[CityFx.FLAGS];
    private final MomentCard card;
    private final List<CreatureEntity> bodies = new ArrayList<>();
    private final List<CityBeats.Spot> ours, theirs;
    private final List<CreatureEntity> own = new ArrayList<>(), folk = new ArrayList<>();
    private final CreatureEntity hero;
    private CreatureEntity ruler;
    private VehicleEntity wagon;
    private double seconds, before = -1;

    // ---- how it begins ------------------------------------------------------------------------------------------------------

    /** The server says so. */
    public static void told(CityMomentPayload m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null || m.light() < 0 || m.light() > LightRing.Light.TRADE.ordinal()) return;
        BlockPos bell = new BlockPos(m.x(), m.y(), m.z());
        if (m.what() == CityMomentPayload.ALL) {
            streets(mc, m, -1);
            MomentCard.show(card(m));
            anthem(m, mc.player.blockPosition());
            return;
        }
        if (waiting != null) plain(mc); // another before the last could begin
        if (now != null) MomentPlayer.stop();
        BannerTurn.hold(mc.level, bell, m.far(), m.was(), m.now());
        if (m.what() == CityMomentPayload.LOST) {
            streets(mc, m, m.rgb());
            if (LightRing.Light.values()[m.light()] == LightRing.Light.FORCE) sound(PrimordiaSounds.BATTLE_HORN_THEIRS.get(), 0.8f);
            if (!m.tune().isEmpty()) AnthemPlayer.broken(new AnthemPayloads.Play(m.townId(), mc.player.blockPosition(), m.tune(), false));
            breaks = m.tune().isEmpty() ? 20 : AnthemPlayer.BREAKS - AnthemPlayer.FADES;
            theirCart(mc.level, m);
            return;
        }
        loose = null; // a ring still on its way would turn these banners too
        waiting = m;
        waited = 0;
    }

    /** Ticks until the last chord of a lost city's tune sags and snaps, and one low bell is left. */
    private static int breaks = -1;

    private static void streets(Minecraft mc, CityMomentPayload m, int trail) {
        LightRing.Light light = LightRing.Light.values()[m.light()];
        loose = new LightRing(m.x() + 0.5, m.y() + 1, m.z() + 0.5, m.far(), LightRing.LEADS, LightRing.seconds(m.far()));
        looseFrom = mc.level.getGameTime();
        RingLight.run(mc.level, loose, light, trail);
    }

    /** The light of a last act reaches this city as the stage ends ({@link EndingMoment}, which holds its banners): it runs through the streets. */
    static void runs(ClientLevel level, BlockPos bell, float far, LightRing.Light light) {
        loose = new LightRing(bell.getX() + 0.5, bell.getY() + 1, bell.getZ() + 0.5, far, LightRing.LEADS, LightRing.seconds(far));
        looseFrom = level.getGameTime();
        RingLight.run(level, loose, light, -1);
    }

    private static MomentCard card(CityMomentPayload m) {
        LightRing.Light light = LightRing.Light.values()[m.light()];
        HeldKind kind = light == LightRing.Light.FORCE ? Bar.FORCE.wins : light == LightRing.Light.TRADE ? Bar.TRADE.wins : Bar.SWAY.wins;
        String line = m.many() ? I18n.get("primordia.ui.city_moment.all") : I18n.get("primordia.msg.civ.rival_cities.has_joined", m.city(), m.town(), kind.how);
        return new MomentCard(kind.displayName, m.many() ? m.town() : m.city(), line, light.mid);
    }

    private static void anthem(CityMomentPayload m, BlockPos at) { if (!m.tune().isEmpty()) AnthemPlayer.hear(new AnthemPayloads.Play(m.townId(), at, m.tune(), false)); }

    private static void sound(SoundEvent s, float volume) { RingLight.flat(s, volume, 1); }

    /** Without a scene: the card and its sound, and the banners change. */
    private static void plain(Minecraft mc) {
        CityMomentPayload m = waiting;
        waiting = null;
        BannerTurn.done();
        MomentCard.show(card(m));
        RingLight.sound(LightRing.Light.values()[m.light()], 0.8f);
        anthem(m, mc.player.blockPosition());
    }

    /** Development only: every scene as the first of its kind ({@code VehicleShots}). */
    public static boolean forShotsWhole;

    private static void begin(Minecraft mc) {
        CityMomentPayload m = waiting;
        boolean first = StagedMoments.first("city." + m.light()) | forShotsWhole, whole = first && MomentPlayer.length() == Opening.Length.FULL;
        if (table()) mc.setScreen(null);
        MomentPlayer.stop();
        double from = whole ? 0 : CityBeats.SHORT_FROM;
        CityMoment c = new CityMoment(mc.level, m, from);
        now = c;
        if (!MomentPlayer.play(c, from)) {
            c.ended();
            plain(mc);
            return;
        }
        waiting = null;
        PacketDistributor.sendToServer(new CityMomentPayload.Watch(true));
    }

    /** Whether nothing else has this player's eyes. The bargain a city was bought in gives way. */
    private static boolean free(Minecraft mc) {
        LocalPlayer me = mc.player;
        return me.isAlive() && !me.isSpectator() && me.tickCount - lastHurt >= CALM && (me.onGround() || me.isInWater() || me.isPassenger() || me.getAbilities().flying) && !MomentPlayer.holding()
                && (mc.screen == null || table() && waited >= 30);
    }

    /** Whether the player still sits at the table where they won it. */
    private static boolean table() {
        var on = Minecraft.getInstance().screen;
        return on instanceof BargainScreen || on instanceof CityOfferScreen;
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        BannerTurn.tick(mc.level);
        if (mc.level == null || mc.player == null) {
            waiting = null;
            loose = null;
            cart = null;
            breaks = -1;
            return;
        }
        if (mc.isPaused()) return;
        if (mc.player.hurtTime > 0 || mc.player.tickCount < lastHurt) lastHurt = mc.player.hurtTime > 0 ? mc.player.tickCount : -CALM;
        if (loose != null) {
            double t = (mc.level.getGameTime() - looseFrom) / 20.0;
            BannerTurn.turn(loose, t);
            if (loose.over(t)) {
                loose = null;
                BannerTurn.done();
            }
        }
        if (breaks >= 0 && breaks-- == 0) sound(PrimordiaSounds.CITY_ANTHEM_BREAKS.get(), 0.9f);
        if (cart != null) leaves(mc);
        if (now != null) now.walk();
        if (waiting == null) return;
        if (MomentPlayer.length() == Opening.Length.OFF || ++waited > WAITS) plain(mc);
        else if (free(mc)) begin(mc);
    }

    @SubscribeEvent
    public static void loaded(net.neoforged.neoforge.event.level.ChunkEvent.Load e) { if (e.getLevel() instanceof ClientLevel l) BannerTurn.loaded(l, e.getChunk().getPos()); }

    // ---- a rival's cart -----------------------------------------------------------------------------------------------------

    private static final int CART_ID = FIRST_ID - 500;

    private static void theirCart(ClientLevel level, CityMomentPayload m) {
        if (cart != null) level.removeEntity(CART_ID, Entity.RemovalReason.DISCARDED);
        int x = m.x(), z = m.z() + (int) Math.min(m.far() - 2, 45), y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
        if (Math.abs(y - m.y()) > 6) return; // no level ground before the gate
        cart = vehicle(level, RoadParties.design(m.light() == LightRing.Light.TRADE.ordinal() ? RoadParties.Kind.TRADE : m.light() == LightRing.Light.FORCE.ordinal() ? RoadParties.Kind.RAID : RoadParties.Kind.PREACH, m.rgb()),
                new Vec3(x + 0.5, y, z + 0.5), 180, CART_ID);
        cartAge = 0;
    }

    /** It is gone once nobody looks at it. */
    private static void leaves(Minecraft mc) {
        Vec3 to = cart.position().subtract(mc.player.getEyePosition());
        if (cart.level() == mc.level && (++cartAge < 200 || cartAge < 2400 && to.length() < 48 && to.normalize().dot(mc.player.getLookAngle()) > 0.2)) return;
        if (cart.level() == mc.level) mc.level.removeEntity(CART_ID, Entity.RemovalReason.DISCARDED);
        cart = null;
    }

    /** One of this client's own, that is only looked at. */
    static VehicleEntity vehicle(ClientLevel level, dev.primordia.core.civ.vehicle.VehicleDesign d, Vec3 at, double yaw, int id) {
        VehicleEntity v = dev.primordia.neoforge.civ.vehicle.Vehicles.VEHICLE.get().create(level);
        v.setDesign(d, null, true);
        still(v, id);
        v.moveTo(at.x, at.y, at.z, (float) yaw, 0);
        turn(v, yaw);
        level.addEntity(v);
        return v;
    }

    static void still(LivingEntity e, int id) {
        e.setNoGravity(true);
        e.noPhysics = true;
        e.setSilent(true);
        e.setInvulnerable(true);
        e.setId(id);
        e.setUUID(UUID.randomUUID());
    }

    static void turn(LivingEntity e, double yaw) {
        e.setYRot((float) yaw);
        e.yRotO = e.yBodyRot = e.yBodyRotO = e.yHeadRot = e.yHeadRotO = (float) yaw;
    }

    // ---- the scene ------------------------------------------------------------------------------------------------------------

    private CityMoment(ClientLevel level, CityMomentPayload m, double from) {
        this.level = level;
        this.m = m;
        this.from = from;
        way = LightRing.Light.values()[m.light()];
        at = new double[]{m.x() + 0.5, m.y(), m.z() + 0.5};
        ring = CityBeats.ring(way, at[0], at[1], at[2], m.far(), from);
        card = card(m);
        eyes = CityBeats.eyes(ground);
        for (int i = 0; i < tops.length; i++) {
            double[] f = CityFx.flag(i, m.far());
            double top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, (int) Math.floor(at[0] + f[0]), (int) Math.floor(at[2] + f[1])) - at[1];
            tops[i] = Math.abs(top) > 34 ? Double.NaN : top;
        }
        boolean few = few();
        long seed = BlockPos.asLong(m.x(), m.y(), m.z());
        ours = m.heroes().isEmpty() ? List.of() : CityBeats.crowd(way, true, few ? 4 : 8, seed, ground);
        theirs = m.people().isEmpty() ? List.of() : CityBeats.crowd(way, false, few ? 9 : 18, seed, ground);
        hero = m.heroes().isEmpty() ? null : body(m.heroes().get(0), CityBeats.hero(way, ground));
        for (int i = 0; i < ours.size(); i++) own.add(body(m.heroes().get((i + 1) % m.heroes().size()), ours.get(i)));
        for (CityBeats.Spot s : theirs) folk.add(body(m.people().get(0), s));
        if (way == LightRing.Light.TRADE && !m.people().isEmpty()) {
            ruler = body(m.people().get(0), CityBeats.ruler(ground));
            ruler.setDress(m.dress());
        }
        if (way != LightRing.Light.FORCE) {
            double[] c = CityBeats.cart(way);
            double y = ground.top(c[0], c[1]);
            if (!Double.isNaN(y)) wagon = vehicle(level, RoadParties.design(way == LightRing.Light.TRADE ? RoadParties.Kind.TRADE : RoadParties.Kind.PREACH, m.rgb()), new Vec3(at[0] + c[0], at[1] + y, at[2] + c[1]), c[2], FIRST_ID - 400);
        }
        seconds = from;
    }

    /** Half the crowd and less light where the machine has less to give. */
    static boolean few() { return Touch.on() || Minecraft.getInstance().options.particles().get() == ParticleStatus.MINIMAL; }

    private final CityBeats.Ground ground = new CityBeats.Ground() {
        @Override
        public double top(double x, double z) {
            BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
            int bx = (int) Math.floor(at[0] + x), bz = (int) Math.floor(at[2] + z);
            for (int up = 3; up >= -1; up--) {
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

    private CreatureEntity body(Genome g, CityBeats.Spot s) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        c.setNoAi(true);
        c.setGenome(g);
        c.getAttribute(Attributes.SCALE).setBaseValue(s.size());
        still(c, FIRST_ID - bodies.size());
        c.moveTo(at[0] + s.x(), at[1] + s.y(), at[2] + s.z(), (float) s.yaw(), 0);
        turn(c, s.yaw());
        level.addEntity(c);
        bodies.add(c);
        return c;
    }

    /** A beaten city's people come out of the side streets. After the level's own tick, so that they glide from where they were. */
    private void walk() {
        if (way != LightRing.Light.FORCE) return;
        for (int i = 0; i < folk.size(); i++) {
            CityBeats.Spot s = theirs.get(i);
            double away = 5 * (1 - CityBeats.out(s, seconds));
            folk.get(i).setPos(at[0] + s.x() + away, at[1] + s.y(), at[2] + s.z() - away * 0.3);
        }
    }

    private boolean comes(double second) { return before < second && seconds >= second; }

    @Override
    public void tick(double t) {
        before = seconds == from && before < 0 ? from - 0.01 : seconds;
        seconds = t;
        double turns = CityBeats.turns(way, from);
        for (CreatureEntity c : bodies) c.setOnGround(true);
        if (hero != null) hero.staged(CityPoses.hero(way, t));
        if (ruler != null) ruler.staged(CityPoses.ruler(t));
        for (int i = 0; i < own.size(); i++) own.get(i).staged(CityPoses.ours(way, i, t));
        for (int i = 0; i < folk.size(); i++) folk.get(i).staged(CityPoses.theirs(way, i, theirs.get(i).late(), t));
        BannerTurn.turn(ring, t);
        BlockPos here = Minecraft.getInstance().player.blockPosition();
        if (from == 0) switch (way) {
            case INFLUENCE -> {
                if (comes(0.1)) anthem(m, here);
                if (comes(CityBeats.PULLED)) sound(PrimordiaSounds.CHEER.get(), 0.9f);
            }
            case TRADE -> { if (comes(CityBeats.SEALED - CityBeats.STAMPS)) sound(PrimordiaSounds.CITY_SEAL.get(), 1); }
            default -> {
                if (comes(0.2)) sound(PrimordiaSounds.BATTLE_HORN_BROKEN.get(), 0.7f);
                if (comes(CityBeats.PLANTED + 0.3)) sound(PrimordiaSounds.BATTLE_CHEER.get(), 0.9f);
            }
        }
        if (comes(ring.starts() - LightRing.LEADS)) RingLight.sound(way, 1);
        if (comes(turns + 0.1)) {
            sound(way == LightRing.Light.FORCE ? PrimordiaSounds.WAR_HORN.get() : way == LightRing.Light.INFLUENCE ? PrimordiaSounds.FESTIVAL_BELL.get() : PrimordiaSounds.TRADE_DEAL.get(), 0.7f);
            anthem(m, here);
        }
        if (comes(turns + 0.7) && way != LightRing.Light.FORCE) sound(way == LightRing.Light.INFLUENCE ? PrimordiaSounds.CITY_AGREES.get() : PrimordiaSounds.TOWN_BELL.get(), 0.7f);
        if (way == LightRing.Light.FORCE && t >= turns && !few()) for (int i = 0; i < 3; i++) {
            double a = level.random.nextInt(6) * 1.047 + 0.5, r = m.far() * 0.5;
            level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_SIGNAL_SMOKE, true, at[0] + Math.cos(a) * r + level.random.nextGaussian(), at[1] + 7, at[2] + Math.sin(a) * r + level.random.nextGaussian(), 0.01, 0.09, 0);
        }
    }

    @Override
    public double length() { return CityBeats.LENGTH; }

    @Override
    public View view(double t, float partial) { return CityBeats.view(way, at, eyes, t, from); }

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
        if (wagon != null) level.removeEntity(wagon.getId(), Entity.RemovalReason.DISCARDED);
        if (Minecraft.getInstance().level != level) return;
        BannerTurn.done();
        if (Minecraft.getInstance().getConnection() != null) PacketDistributor.sendToServer(new CityMomentPayload.Watch(false));
    }

    @Override
    public void overlay(GuiGraphics g, double t) { card.draw(g, CityBeats.card(way, from), CityBeats.LENGTH, t); }

    // ---- who is in the picture ------------------------------------------------------------------------------------------------

    public static boolean on() { return now != null; }

    /** Which second of one plays, or -1. For pictures of it. */
    public static double playing() { return now == null ? -1 : now.seconds; }

    /** Whether this body is only of a scene, with no name over it. */
    public static boolean actor(Entity e) { return now != null && e.getId() <= FIRST_ID && e.getId() > FIRST_ID - 400 && now.bodies.contains(e); }

    private static boolean near(Entity e) { return now != null && e.level() == now.level && e.distanceToSqr(now.at[0], now.at[1], now.at[2]) < ALONE * ALONE; }

    /** Whether something is left out of the picture: whoever is really there. */
    public static boolean leavesOut(Entity e) { return near(e) && (e instanceof CreatureEntity || e instanceof RemainsEntity) && !actor(e); }

    public static boolean hides(Player p) { return near(p); }

    // ---- what is drawn ----------------------------------------------------------------------------------------------------------

    private static double at(float partial) { return now.seconds + partial / 20; }

    public static int light() { return LevelRenderer.getLightColor(now.level, BlockPos.containing(now.at[0], now.at[1] + 6, now.at[2])); }

    public static void props(FxPen pen, Vec3 cam, float partial) {
        String was = dye(now.m.was()), next = dye(now.m.now());
        CityFx.draw(pen, now.at[0] - cam.x, now.at[1] - cam.y, now.at[2] - cam.z, now.way, was, next, now.ring, now.tops, at(partial), now.from);
    }

    private static String dye(String s) { return net.minecraft.world.item.DyeColor.byName(s, net.minecraft.world.item.DyeColor.WHITE).getName(); }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (now == null || now.level != Minecraft.getInstance().level || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        now.lights(e, at(e.getPartialTick().getGameTimeDeltaPartialTick(false)));
    }

    private static double hash(int a, int b) {
        double x = Math.sin(a * 127.1 + b * 311.7) * 43758.5453;
        return x - Math.floor(x);
    }

    private void lights(RenderLevelStageEvent e, double t) {
        Vec3 cam = e.getCamera().getPosition(), o = new Vec3(at[0] - cam.x, at[1] - cam.y, at[2] - cam.z);
        var buffers = Minecraft.getInstance().renderBuffers().bufferSource();
        GrantLight.night(buffers, CityBeats.air(way), CityBeats.airs(way));
        GrantLight.begin(buffers, e.getCamera());
        double turns = CityBeats.turns(way, from), s = t - turns;
        boolean few = few();
        if (s < 0) square(o, t, few);
        else {
            RingLight.draw(level, ring, way, -1, t, cam);
            GrantLight.glow(o.add(0, 3, 0), 5, way.mid, 0.5 * (1 - Ease.out(0, 1.2, s)));
            if (way == LightRing.Light.INFLUENCE) for (int i = 0; i < (few ? 40 : 110); i++) { // lanterns let go
                double a = 6.283 * hash(i, 1), r = Math.sqrt(hash(i, 2)) * m.far() * 0.8, y = 4 + 8 * hash(i, 3) + s * (4 + 3 * hash(i, 4));
                if (r > ring.radius(t)) continue;
                Vec3 p = o.add(Math.cos(a) * r, y, Math.sin(a) * r);
                GrantLight.spark(p, 0.5, 0xFFF0C0, 0xFFC860, 0.95);
                GrantLight.glow(p, 1.7, 0xFFC050, 0.3);
            }
            if (way == LightRing.Light.FORCE) embers(o, t, few ? 50 : 160, m.far() * 0.6, 22);
        }
        GrantLight.end();
    }

    private void embers(Vec3 o, double t, int n, double wide, double high) {
        for (int i = 0; i < n; i++) {
            double u = (t * (0.12 + 0.1 * hash(i, 1)) + hash(i, 2)) % 1;
            GrantLight.spark(o.add((hash(i, 3) * 2 - 1) * wide + Math.sin(t + i), 1 + u * high, (hash(i, 4) * 2 - 1) * wide), high > 12 ? 0.2 : 0.07, 0xFFD090, 0xFF6A20, Math.sin(Math.PI * u) * 0.9);
        }
    }

    private void square(Vec3 o, double t, boolean few) {
        switch (way) {
            case INFLUENCE -> {
                for (int i = 0; i < folk.size(); i++) { // a small light over each who has taken up the song
                    double k = Ease.soft(CityPoses.joins(theirs.get(i).late()), CityPoses.joins(theirs.get(i).late()) + 0.5, t);
                    CityBeats.Spot p = theirs.get(i);
                    Vec3 over = o.add(p.x(), p.y() + folk.get(i).getBbHeight() + 0.4 + 0.7 * k + 0.1 * Math.sin(t * 3 + i), p.z());
                    int rgb = m.rgb() < 0 ? way.mid : m.rgb();
                    GrantLight.glow(over, 0.7, rgb, 0.6 * k);
                    GrantLight.spark(over, 0.14, 0xFFFFFF, rgb, k);
                }
                for (int i = 0; i < (few ? 12 : 36); i++) note(o, i, t);
                GrantLight.glow(o.add(-3.4, 2.6, 1.6), 3.5, way.mid, 0.3);
            }
            case TRADE -> {
                double k = 1 - Ease.out(0, 1, t - CityBeats.SEALED);
                if (t > CityBeats.SEALED) GrantLight.glow(o.add(0.7, 2, 5.4), 2.2, way.mid, 0.8 * k);
                for (int i = 0; i < 8; i++) GrantLight.spark(o.add(-0.75 + 0.7 * hash(i, 1), 2.05 + 0.4 * hash(i, 2), 4.85 + 0.4 * hash(i, 3)), 0.05, 0xFFFFFF, 0xFFD860, Math.pow(Math.max(0, Math.sin(t * 3 + i * 2.1)), 6));
            }
            default -> {
                embers(o, t, few ? 40 : 120, 10, 9);
                double u = (t - CityBeats.PLANTED) / 0.9;
                if (u > 0 && u < 1) GrantLight.ring(o.add(0.6, 1.07, 3.4), 0.3 + 4 * u, 0.9, 0.5, way.mid, 0.7 * (1 - u));
            }
        }
    }

    private static final String[] NOTE = {"..###", "..#.#", "..#.#", ".##.#", "###.#", "###..", ".#..."};

    /** A note of light that rises from the cart. */
    private void note(Vec3 o, int i, double t) {
        double u = (t * 0.32 + hash(i, 1)) % 1, k = Math.sin(Math.PI * u) * Ease.soft(0, 0.8, t) * 0.9;
        Vec3 p = o.add(-3 + 9 * (hash(i, 2) - 0.35) * (0.3 + u), 2.4 + u * 4.5, 2.4 + 5 * (hash(i, 3) - 0.6));
        for (int y = 0; y < 7; y++) for (int x = 0; x < 5; x++) if (NOTE[y].charAt(x) == '#') GrantLight.pixel(p, (x - 2) * 0.065, (3 - y) * 0.065, 0.065, i % 2 == 0 ? way.mid : 0x4AF0C8, k);
    }
}
