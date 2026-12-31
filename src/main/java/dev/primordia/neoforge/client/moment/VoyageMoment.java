package dev.primordia.neoforge.client.moment;

import dev.primordia.core.fx.FxPen;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.moment.Ease;
import dev.primordia.core.moment.LightRing;
import dev.primordia.core.moment.Opening;
import dev.primordia.core.moment.View;
import dev.primordia.core.moment.VoyageBeats;
import dev.primordia.core.voyage.TerraRules;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.AnthemPlayer;
import dev.primordia.neoforge.client.CityTalkScreen;
import dev.primordia.neoforge.client.HailScreen;
import dev.primordia.neoforge.client.Touch;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.AnthemPayloads;
import dev.primordia.neoforge.network.CityMomentPayload;
import dev.primordia.neoforge.network.VoyageMomentPayload;
import dev.primordia.neoforge.sound.PrimordiaSounds;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.resources.language.I18n;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.network.PacketDistributor;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Plays the space stage's big moments (docs/space-moments.md), as {@link CityMoment} does a town's. This is what they share: waiting for a
 * quiet second, the ring, the card, and giving everything back. What each shows is its {@link VoyageScene}; a kind without one, a player who
 * turned staged moments off and one who is never at rest get its ring and card over play.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class VoyageMoment implements Moment {
    private static final int FIRST_ID = -7_930_000, MOST_BODIES = 400;
    /** Ticks it waits for a quiet moment, and that have to pass after a blow. */
    private static final int WAITS = 400, CALM = 60;

    interface Maker {
        /** Its scene, or null where the place doesn't allow one. */
        VoyageScene make(VoyageMoment m);
    }

    /** Each kind's scene. A new one is put in here. */
    private static final Map<VoyageBeats.Kind, Maker> SCENES = new EnumMap<>(Map.of(VoyageBeats.Kind.LANDING, LandingScene::of, VoyageBeats.Kind.COLONY, ColonyScene::of,
            VoyageBeats.Kind.LIFE, LifeScene::of));

    static {
        SCENES.put(VoyageBeats.Kind.STAR, StarScene::make);
        SCENES.put(VoyageBeats.Kind.KILN, KilnScene::make);
        SCENES.put(VoyageBeats.Kind.WOKEN, WakeScene::make);
        SCENES.put(VoyageBeats.Kind.HOME, HomeScene::make);
    }

    private static VoyageMoment now;
    private static VoyageMomentPayload waiting;
    private static int waited, lastHurt = -CALM;

    final ClientLevel level;
    final VoyageMomentPayload m;
    final VoyageBeats.Kind kind;
    /** The second it begins at. */
    final double from;
    /** The middle of its place, on the ground. */
    final double[] at;
    /** Its ring, or null. */
    final LightRing ring;
    private final MomentCard card;
    private final List<CreatureEntity> bodies = new ArrayList<>();
    private VoyageScene scene;
    private double seconds, before;

    private VoyageMoment(ClientLevel level, VoyageMomentPayload m, boolean whole) {
        this.level = level;
        this.m = m;
        kind = m.what();
        from = kind.from(whole);
        at = new double[]{m.at().getX() + 0.5, m.at().getY(), m.at().getZ() + 0.5};
        ring = kind.turns < 0 ? null : kind.ring(at[0], at[1], at[2], whole);
        card = card(m);
        this.whole = whole;
        seconds = from;
        before = from - 0.01;
    }

    final boolean whole;

    // ---- how it begins --------------------------------------------------------------------------------------------

    /** The server says so. */
    public static void told(VoyageMomentPayload m) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) return;
        if (m.what() == VoyageBeats.Kind.GREET) {
            Greeting.told(m);
            return;
        }
        if (m.what() == VoyageBeats.Kind.RAID) {
            RaidScene.told(m);
            return;
        }
        if (m.what() == VoyageBeats.Kind.CROSSING) {
            CrossingScene.told(m);
            return;
        }
        if (m.what() == VoyageBeats.Kind.KILN && !m.fact()) {
            KilnFlare.told();
            return;
        }
        if (!m.takesView() || !SCENES.containsKey(m.what())) {
            plain(mc, m);
            return;
        }
        if (waiting != null) plain(mc, waiting); // another before the last could begin
        waiting = m;
        waited = 0;
        if (m.what() == VoyageBeats.Kind.HOME) HomeScene.coming(mc.level, m);
    }

    /** What comes after it, as the forge's voice does after its fires: at once where none waits or plays, else when that one is over and its card has been read. */
    public static void then(Runnable r) {
        if (waiting == null && now == null && !MomentCard.up()) r.run();
        else next = r;
    }

    private static Runnable next;

    static LightRing.Light light(VoyageBeats.Kind kind) { return kind == VoyageBeats.Kind.LIFE ? LightRing.Light.LIFE : LightRing.Light.GOLD; }

    private static MomentCard card(VoyageMomentPayload m) {
        String k = "primordia.ui.voyage_moment.", kick, line;
        switch (m.what()) {
            case LANDING -> {
                kick = I18n.get(k + "landing");
                line = I18n.get(k + (m.fact() ? "landing.home" : "landing.far"));
            }
            case COLONY -> {
                kick = I18n.get(k + (m.first() ? "colony.first" : "colony"));
                line = I18n.get(k + (m.fact() ? "colony.vent" : "colony.no_vent"));
            }
            case STAR -> {
                String way = switch (StarScene.way(m)) {
                    case TRADE -> "trade";
                    case FORCE -> "force";
                    default -> "influence";
                };
                kick = I18n.get(k + "star." + way);
                line = I18n.get(k + "star." + way + ".line", m.planet());
                return new MomentCard(kick, m.planet(), line, StarScene.way(m).mid);
            }
            case HOME -> {
                String won = switch (StarScene.way(m)) {
                    case TRADE -> "partnership";
                    case FORCE -> "conquest";
                    default -> "union";
                };
                return new MomentCard(I18n.get(k + "home." + won), m.planet(), I18n.get(k + "home." + won + ".line"), StarScene.way(m).mid);
            }
            case WOKEN -> {
                boolean last = m.first();
                kick = I18n.get(k + (last ? "woken.five" : "woken"));
                line = last ? I18n.get(k + "woken.five.line") : I18n.get(k + "woken.line", m.level(), dev.primordia.core.voyage.Kindling.WAKE);
                return new MomentCard(kick, m.planet(), line, LightRing.Light.LIFE.mid);
            }
            case KILN -> {
                kick = I18n.get(k + "kiln");
                line = I18n.get(k + "kiln.line");
            }
            case CEDED -> {
                int stars = m.extra().getInt("Stars");
                String of = m.extra().getString("Of");
                return new MomentCard(I18n.get(k + "star.force"), stars > 1 ? of : m.planet(), stars > 1 ? I18n.get(k + "ceded.all") : I18n.get(k + "ceded", of), LightRing.Light.FORCE.mid);
            }
            default -> {
                TerraRules.Stage s = TerraRules.Stage.of(m.level());
                boolean living = s == TerraRules.Stage.LIVING;
                kick = living ? I18n.get(k + "life") : I18n.get(k + "rose", s.title);
                line = living ? I18n.get(k + (m.fact() ? "life.air" : "life.safe")) : I18n.get(k + "rose.line", s.buildings);
            }
        }
        return new MomentCard(kick, m.planet(), line, light(m.what()).mid);
    }

    /** Without a scene: the ring round its place, the card and its sound. */
    private static void plain(Minecraft mc, VoyageMomentPayload m) {
        VoyageBeats.Kind kind = m.what();
        double far = kind == VoyageBeats.Kind.LIFE ? VoyageBeats.risesFar(m.level()) : kind.far;
        if (kind.turns >= 0 && far > 0)
            RingLight.run(mc.level, new LightRing(m.at().getX() + 0.5, m.at().getY(), m.at().getZ() + 0.5, far, LightRing.LEADS, LightRing.seconds(far)), light(kind), -1);
        if (kind == VoyageBeats.Kind.LANDING) sound(PrimordiaSounds.VOYAGE_NEW_GROUND.get(), 0.9f);
        if (kind == VoyageBeats.Kind.COLONY) {
            sound(PrimordiaSounds.VOYAGE_RING_GOLD.get(), 0.9f);
            anthem(m);
        }
        if (kind == VoyageBeats.Kind.KILN) sound(PrimordiaSounds.VOYAGE_KILN_COLUMN.get(), 0.9f);
        if (kind == VoyageBeats.Kind.WOKEN) sound(PrimordiaSounds.VOYAGE_FIFTH_WORLD.get(), m.first() ? 0.9f : 0.5f);
        if (kind == VoyageBeats.Kind.STAR) sound(StarScene.sound(StarScene.way(m)), 0.8f);
        if (kind == VoyageBeats.Kind.HOME) {
            sound(HomeScene.sound(StarScene.way(m)), 0.8f);
            HomeScene.came();
        }
        MomentCard.show(card(m));
    }

    static void sound(SoundEvent s, float volume) { RingLight.flat(s, volume, 1); }

    static void anthem(VoyageMomentPayload m) {
        if (!m.tune().isEmpty()) AnthemPlayer.hear(new AnthemPayloads.Play(m.townId(), Minecraft.getInstance().player.blockPosition(), m.tune(), false));
    }

    private static void begin(Minecraft mc) {
        VoyageMomentPayload m = waiting;
        waiting = null;
        MomentPlayer.stop();
        if (mc.screen instanceof HailScreen || mc.screen instanceof CityTalkScreen) mc.setScreen(null);
        VoyageMoment v = new VoyageMoment(mc.level, m, m.first() && MomentPlayer.length() == Opening.Length.FULL && (m.what() != VoyageBeats.Kind.STAR || wholeStar(mc, m)));
        now = v;
        v.scene = SCENES.get(v.kind).make(v);
        if (v.scene == null || !MomentPlayer.play(v, v.from)) {
            v.ended();
            plain(mc, m);
            return;
        }
        PacketDistributor.sendToServer(new CityMomentPayload.Watch(true));
    }

    /** A star's whole scene needs level ground, and comes once for each way to win one. */
    private static boolean wholeStar(Minecraft mc, VoyageMomentPayload m) { return StarScene.place(mc.level, m).isPresent() && (forShotsWhole | StagedMoments.first("star." + m.level())); }

    /** Development only: every star's scene as the first of its kind. */
    public static boolean forShotsWhole;

    /** Whether nothing else has this player's eyes, and they are at rest ({@link VoyageBeats#rests}). */
    private static boolean free(Minecraft mc) {
        LocalPlayer me = mc.player;
        Entity in = me.getRootVehicle();
        return me.isAlive() && !me.isSpectator() && me.tickCount - lastHurt >= CALM && VoyageBeats.rests(me.onGround() || me.isInWater(), in != me || me.getAbilities().flying, in.getDeltaMovement().lengthSqr())
                && !MomentPlayer.holding() && (mc.screen == null || waited >= 50 && (waiting.what() == VoyageBeats.Kind.STAR && mc.screen instanceof HailScreen || waiting.what() == VoyageBeats.Kind.HOME && mc.screen instanceof CityTalkScreen)); // long enough to read what they said
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.player == null) {
            waiting = null;
            next = null;
            return;
        }
        if (mc.isPaused()) return;
        if (next != null && waiting == null && now == null && !MomentCard.up() && mc.screen == null) {
            Runnable r = next;
            next = null;
            r.run();
        }
        if (mc.player.hurtTime > 0 || mc.player.tickCount < lastHurt) lastHurt = mc.player.hurtTime > 0 ? mc.player.tickCount : -CALM;
        if (waiting == null) return;
        if (MomentPlayer.length() == Opening.Length.OFF || ++waited > WAITS) {
            VoyageMomentPayload m = waiting;
            waiting = null;
            plain(mc, m);
        } else if (free(mc)) begin(mc);
    }

    // ---- the scene ----------------------------------------------------------------------------------------------

    /** Half the crowd and less light where the machine has less to give. */
    static boolean few() { return Touch.on() || Minecraft.getInstance().options.particles().get() == ParticleStatus.MINIMAL; }

    /** Whether this is the tick a second comes, for a sound or a deed. */
    boolean comes(double second) { return before < second && seconds >= second; }

    /** A body that is only in the picture, standing where it is put, {@code x, y, z} in the world. It goes with the scene. */
    CreatureEntity body(Genome g, double x, double y, double z, double yaw, double size) {
        CreatureEntity c = Primordia.CREATURE.get().create(level);
        c.setNoAi(true);
        c.setGenome(g);
        c.getAttribute(Attributes.SCALE).setBaseValue(size);
        c.setNoGravity(true);
        c.noPhysics = true;
        c.setSilent(true);
        c.setInvulnerable(true);
        c.setId(FIRST_ID - bodies.size());
        c.setUUID(UUID.randomUUID());
        c.moveTo(x, y, z, (float) yaw, 0);
        c.setYRot((float) yaw);
        c.yRotO = c.yBodyRot = c.yBodyRotO = c.yHeadRot = c.yHeadRotO = (float) yaw;
        level.addEntity(c);
        bodies.add(c);
        return c;
    }

    @Override
    public void tick(double t) {
        before = seconds == from && before < from ? before : seconds;
        seconds = t;
        for (CreatureEntity c : bodies) c.setOnGround(true);
        if (ring != null && comes(Math.max(from, ring.starts() - LightRing.LEADS)) && light(kind) != LightRing.Light.GOLD) RingLight.sound(light(kind), 1);
        scene.tick(t);
    }

    @Override
    public double length() { return kind.length; }

    @Override
    public View view(double t, float partial) {
        View v = scene == null ? null : scene.view(t, partial);
        if (v == null) return null;
        double black = Math.max(1 - Ease.soft(from, from + 0.4, t), Ease.soft(kind.length - 0.4, kind.length - 0.05, t));
        return v.outside().bars(1).faded(Math.max(black, v.black()), v.white());
    }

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
    public void overlay(GuiGraphics g, double t) {
        if (scene != null) scene.overlay(g, t);
        card.draw(g, kind.cardAt(whole), kind.length, t);
    }

    @Override
    public void ended() {
        if (scene != null) scene.ended();
        if (now == this) now = null;
        for (Entity e : bodies) level.removeEntity(e.getId(), Entity.RemovalReason.DISCARDED);
        if (Minecraft.getInstance().getConnection() != null) PacketDistributor.sendToServer(new CityMomentPayload.Watch(false));
    }

    // ---- who is in the picture ------------------------------------------------------------------------------------

    public static boolean on() { return now != null; }

    /** Whether a scene plays or is about to, for the picture sets. */
    public static boolean due() { return now != null || waiting != null; }

    /** Which second of one plays, or -1. For pictures of it. */
    public static double playing() { return now == null ? -1 : now.seconds; }

    /** Whether this body is only of a scene, with no name over it. */
    public static boolean actor(Entity e) { return now != null && e.getId() <= FIRST_ID && e.getId() > FIRST_ID - MOST_BODIES && now.bodies.contains(e); }

    private static boolean near(Entity e) {
        if (now == null || now.scene == null || e.level() != now.level) return false;
        double r = now.scene.alone();
        return r > 0 && e.distanceToSqr(now.at[0], now.at[1], now.at[2]) < r * r;
    }

    /** Whether something is left out of the picture: whoever is really there. */
    public static boolean leavesOut(Entity e) { return near(e) && !(e instanceof Player) && !actor(e); }

    public static boolean hides(Player p) { return near(p); }

    /** How much higher than it stands this ship is drawn now. */
    public static double lift(Entity ship, float partial) { return now != null && now.scene instanceof LandingScene l ? l.lift(ship, now.seconds + partial / 20) : 0; }

    // ---- what is drawn --------------------------------------------------------------------------------------------

    public static int light() { return net.minecraft.client.renderer.LevelRenderer.getLightColor(now.level, now.m.at().above(4)); }

    public static void props(FxPen pen, Vec3 cam, float partial) { if (now != null && now.scene != null) now.scene.props(pen, cam, now.seconds + partial / 20); }

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (now == null || now.scene == null || now.level != Minecraft.getInstance().level || e.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES) return;
        double t = now.seconds + e.getPartialTick().getGameTimeDeltaPartialTick(false) / 20;
        Vec3 cam = e.getCamera().getPosition();
        now.scene.night();
        GrantLight.begin(Minecraft.getInstance().renderBuffers().bufferSource(), e.getCamera());
        if (now.ring != null) RingLight.draw(now.level, now.ring, light(now.kind), -1, t, cam);
        Vec3 o = new Vec3(now.at[0] - cam.x, now.at[1] - cam.y, now.at[2] - cam.z);
        now.scene.lights(o, cam, t);
        GrantLight.end();
        now.scene.solids(o, t);
    }
}
