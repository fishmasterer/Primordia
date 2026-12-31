package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.primordia.core.galaxy.AutoRoute;
import dev.primordia.core.galaxy.DeepRules;
import dev.primordia.core.galaxy.GlobePin;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.galaxy.deep.BallLook;
import dev.primordia.core.galaxy.deep.BallMap;
import dev.primordia.core.galaxy.deep.CityLight;
import dev.primordia.core.galaxy.deep.DeepScene;
import dev.primordia.core.galaxy.deep.Descent;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import dev.primordia.neoforge.voyage.space.Deep;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterDimensionSpecialEffectsEvent;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Vector4f;
import org.lwjgl.glfw.GLFW;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The Deep on the client: what the server said is round this star, the strip along the top that shows which way each
 * thing is, the galaxy map's key, and how you move outside the ship.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class DeepClient {
    private DeepClient() {}

    /** Opens the galaxy map from the pilot's seat. */
    public static final KeyMapping MAP = new KeyMapping("key.primordia.galaxy_map", InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_M, "key.categories.primordia");

    private static final int GOLD = 0xFFF2C14E, TEAL = 0xFF7FE3D4, INK = 0xB0081420, TEXT = 0xFFE4EEF8, FOE = 0xFFFF9A7A, FREIGHT = 0xFFE8D9A0;
    /** The strip shows this much to each side, in degrees, over this many pixels. */
    private static final double SIDE = 80;
    private static final int HALF = 104;

    private static SystemLayout layout;
    private static Star.Kind kind = Star.Kind.YELLOW;
    /** A double star's two suns, or null. */
    @javax.annotation.Nullable
    private static dev.primordia.core.galaxy.StarPairs.Pair pair;
    private static String name = "", course = "", warpTo = "";
    private static int[] sky = {}, ships = {};
    /** Your own places on the planets, by planet. */
    private static Map<String, List<GlobePin>> pins = Map.of();
    /** How the world was last seen: from the eye to the screen. */
    private static final Matrix4f lens = new Matrix4f();
    private static final Map<String, Integer> airs = new HashMap<>();
    private static final Map<String, dev.primordia.core.galaxy.PlanetCharacter.Sky> heavens = new HashMap<>();
    /** How each planet looks from space, worked out when first asked for. */
    private static final Map<String, BallLook> looks = new HashMap<>();
    /** The real ground of home and the story's planets, where the server has looked them over. */
    private static final Map<String, BallMap> grounds = new HashMap<>();
    /** The cities on each planet that has any. */
    private static final Map<String, List<CityLight>> cities = new HashMap<>();
    /** Planets whose water has moved, as {now, then}. */
    private static final Map<String, int[]> waters = new HashMap<>();
    private static long shipsAt, warpFrom, warpEnds, flash = -10000;
    /** The ship's way, for screenshots taken with no world open; null in play. */
    private static double[] shotWay;

    // ---- what the server sent ---------------------------------------------------------------------------------

    /** The empire's station here, as the server says it: {@code Empire}, {@code Kind}, {@code Colour} and where its middle is. */
    @javax.annotation.Nullable private static CompoundTag station;

    public static void system(CompoundTag t) {
        airs.clear();
        heavens.clear();
        waters.clear();
        looks.clear();
        grounds.clear();
        cities.clear();
        ships = new int[0];
        station = t.contains("Station") ? t.getCompound("Station") : null;
        if (t.isEmpty()) {
            layout = null;
            sky = new int[0];
            return;
        }
        layout = Deep.read(t);
        kind = Star.Kind.byId(t.getString("Kind"));
        pair = dev.primordia.core.galaxy.StarPairs.Pair.byId(t.getString("Pair")).orElse(null);
        name = t.getString("Name");
        sky = t.getIntArray("Sky");
        for (Tag b : t.getList("Bodies", Tag.TAG_COMPOUND)) {
            if (b instanceof CompoundTag c && c.contains("Air")) airs.put(c.getString("Id"), c.getInt("Air") & 0xFFFFFF);
            if (b instanceof CompoundTag c && c.getIntArray("Water").length == 2) waters.put(c.getString("Id"), c.getIntArray("Water"));
            if (b instanceof CompoundTag c && c.contains("Look")) BallLook.unpack(c.getIntArray("Look"))
                    .ifPresent(l -> looks.put(c.getString("Id"), watered(c.getString("Id"), l.on(BallMap.unpack(c.getByteArray("Ground")).orElse(null)).lit(CityLight.unpack(c.getIntArray("Cities"))))));
            else if (b instanceof CompoundTag g && g.contains("Ground")) BallMap.unpack(g.getByteArray("Ground")).ifPresent(m -> grounds.put(g.getString("Id"), m));
            if (b instanceof CompoundTag c && c.contains("Cities")) cities.put(c.getString("Id"), CityLight.unpack(c.getIntArray("Cities")));
            if (b instanceof CompoundTag c && c.contains("Heavens")) heavens.put(c.getString("Id"), dev.primordia.core.galaxy.PlanetHeavens.unpack(c.getIntArray("Heavens")));
        }
    }

    public static void pins(CompoundTag t) {
        pins = PinMarks.read(t);
    }

    public static void course(String body) {
        course = body;
    }

    /** What the autopilot does, as the server said last, and when that was. */
    private static dev.primordia.neoforge.voyage.space.DeepPayloads.Auto auto;
    private static long autoAt;

    public static void auto(dev.primordia.neoforge.voyage.space.DeepPayloads.Auto a) {
        auto = a.on() ? a : null;
        autoAt = Util.getMillis();
    }

    /** Whether the autopilot flies the ship the player is in. It is told of once a second. */
    static boolean auto() {
        return auto != null && Util.getMillis() - autoAt < 5000;
    }

    /** What the line about it says. */
    private static String autoLine() {
        String to = auto.body().equals(AutoRoute.STATION) ? station == null ? "" : Tidepool.tr("voyage.deep.station", station.getString("Empire"))
                : layout == null ? "" : layout.body(auto.body()).map(DeepClient::title).orElse("");
        int left = (int) Math.max(0, auto.seconds() - (Util.getMillis() - autoAt) / 1000);
        return to.isEmpty() ? Tidepool.tr("voyage.auto.line") : left == 0 ? Tidepool.tr("voyage.auto.line_to", to) : Tidepool.tr("voyage.auto.line_left", to, left);
    }

    public static void warp(int ticks, String star) {
        long now = Util.getMillis();
        if (ticks == 0 && warpEnds != 0 && warpEnds - now < 700) flash = now; // it got there
        warpFrom = now;
        warpEnds = ticks == 0 ? 0 : now + ticks * 50L;
        warpTo = star;
        if (ticks > 0 && Minecraft.getInstance().screen instanceof GalaxyMapScreen) Minecraft.getInstance().setScreen(null);
    }

    /** Whether an empire's freighter is about near enough to hail. */
    static boolean freighterNear() {
        var p = net.minecraft.client.Minecraft.getInstance().player;
        if (p == null) return false;
        double far = dev.primordia.core.voyage.errand.ErrandRules.HAIL;
        return !p.level().getEntitiesOfClass(dev.primordia.neoforge.voyage.Voids.CorsairEntity.class, p.getBoundingBox().inflate(far),
                c -> c.getType() == dev.primordia.neoforge.voyage.Voids.EMPIRE_SHIP.get()).isEmpty();
    }

    public static void ships(int[] at) {
        ships = at;
        shipsAt = Util.getMillis();
    }

    static SystemLayout layout() { return layout; }

    /** The empire's station here, as the server said it. */
    @javax.annotation.Nullable
    static CompoundTag station() { return station; }

    static Star.Kind kind() { return kind; }

    @javax.annotation.Nullable
    static dev.primordia.core.galaxy.StarPairs.Pair pair() { return pair; }

    static int[] sky() { return sky; }

    /** A made planet's own colour, or -1. */
    static int air(String id) { return airs.getOrDefault(id, -1); }

    /** A planet's water now and where it began, or null where it hasn't moved. */
    static int[] water(String id) { return waters.get(id); }

    /** What a planet looks like from space: made ones as the server says, home and the story's their own. */
    static BallLook look(SystemLayout.Body b) {
        return looks.computeIfAbsent(b.id(), id -> {
            var own = b.kind() == SystemLayout.Kind.HOME ? java.util.Optional.of(BallLook.HOME) : BallLook.story(id);
            DeepSky.Paint p = DeepSky.own(b);
            return watered(id, own.orElseGet(() -> BallLook.plain(p.land(), p.sea(), p.air())).surveyed(grounds.get(id))).lit(cities.getOrDefault(id, List.of()));
        });
    }

    private static BallLook watered(String id, BallLook l) {
        int[] w = waters.get(id);
        return w == null ? l : l.watered(w[0], w[1]);
    }

    /** A made planet's moons and ring, or null. */
    static dev.primordia.core.galaxy.PlanetCharacter.Sky heavens(String id) { return heavens.get(id); }

    /** How far into a warp the ship is, 0 to 1; 0 when it isn't in one. */
    static double warping() {
        if (warpEnds == 0) return 0;
        long now = Util.getMillis();
        if (now > warpEnds + 3000) warpEnds = 0; // the server never answered
        return warpEnds == 0 ? 0 : Math.max(0.001, Math.min(1, (now - warpFrom) / (double) Math.max(1, warpEnds - warpFrom)));
    }

    /** The way the ship you are in points, level. */
    static double[] forward() {
        if (shotWay != null) return shotWay;
        LocalPlayer p = Minecraft.getInstance().player;
        double yaw = Math.toRadians(p == null ? 0 : RideClient.place(0) != null ? RideClient.place(0).yaw() : p.getVehicle() != null ? p.getVehicle().getYRot() : p.getYRot());
        return new double[]{-Math.sin(yaw), 0, Math.cos(yaw)};
    }

    // ---- set up -----------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void effects(RegisterDimensionSpecialEffectsEvent e) {
        e.register(Deep.KEY.location(), new DeepSky());
        Deep.seen = () -> layout;
    }

    @SubscribeEvent
    public static void keys(RegisterKeyMappingsEvent e) {
        e.register(MAP);
    }

    @SubscribeEvent
    public static void layers(RegisterGuiLayersEvent e) {
        e.registerAbove(VanillaGuiLayers.BOSS_OVERLAY, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "deep"), DeepClient::hud);
    }

    @SubscribeEvent
    public static void left(ClientPlayerNetworkEvent.LoggingOut e) {
        PlanetSkies.left();
        system(new CompoundTag());
        course = "";
        pins = Map.of();
        auto = null;
        warpEnds = 0;
    }

    /** Whether the player flies the ship they are in. */
    static boolean atHelm() {
        LocalPlayer p = Minecraft.getInstance().player;
        return p != null && p.getVehicle() instanceof ShipEntity s && s.getControllingPassenger() == p;
    }

    /** Asks the server for the galaxy map; it opens when it comes. */
    static void openMap() {
        PacketDistributor.sendToServer(new VoyagePayloads.AskChart(0));
    }

    // ---- each tick --------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer p = mc.player;
        if (p == null) return;
        // Away from a helm the key answers an empire that is calling; with nobody calling, the server says why there is no map.
        while (MAP.consumeClick()) {
            if (atHelm() || ShipClient.callers().isEmpty() && p.getVehicle() instanceof ShipEntity) openMap();
            else ShipClient.answerCall();
        }
        steady(p);
        if (!Deep.is(p.level()) || p.isPassenger() || p.isSpectator() || p.getAbilities().flying || mc.isPaused()) return;
        // Outside the ship: the walking keys push you about as in any fall, jump and sneak push you up and down.
        if (p.getGravity() > 0) return; // in a station's air one walks
        Vec3 v = p.getDeltaMovement();
        double up = mc.screen != null ? 0 : (p.input.jumping ? DeepRules.THRUST : 0) - (p.input.shiftKeyDown ? DeepRules.THRUST : 0);
        double[] next = Deep.steer(p.level(), p.position(), new double[]{v.x, (v.y + up) * DeepRules.DRIFT, v.z}, 1);
        p.setDeltaMovement(next[0], next[1], next[2]);
        p.resetFallDistance();
    }

    // ---- the way down -----------------------------------------------------------------------------------------

    /** How the ship the player is in moves, blocks a second, eased so that the mark on a planet doesn't shake. */
    private static final double[] moving = new double[3];

    private static void steady(LocalPlayer p) {
        ShipEntity s = Deep.is(p.level()) && p.getVehicle() instanceof ShipEntity in ? in : null;
        double[] now = s == null ? new double[3] : new double[]{(s.getX() - s.xo) * 20, (s.getY() - s.yo) * 20, (s.getZ() - s.zo) * 20};
        for (int i = 0; i < 3; i++) moving[i] = s == null || Math.abs(now[i]) > 1500 ? 0 : moving[i] + (now[i] - moving[i]) * 0.35;
    }

    /** The spot on a planet the ship the player is in is headed for, or null. */
    @javax.annotation.Nullable
    static Descent.Aim aim() {
        Minecraft mc = Minecraft.getInstance();
        if (layout == null || mc.player == null || !Deep.is(mc.level) || !(mc.player.getVehicle() instanceof ShipEntity s)) return null;
        Vec3 at = s.getPosition(mc.getTimer().getGameTimeDeltaPartialTick(false)), on = Vec3.directionFromRotation(s.getXRot(), s.getYRot());
        return Descent.aim(layout, at.x, at.y, at.z, moving, new double[]{on.x, on.y, on.z}).orElse(null);
    }

    /** How fast that ship goes, blocks a second. */
    static double pace() {
        return Math.sqrt(moving[0] * moving[0] + moving[1] * moving[1] + moving[2] * moving[2]);
    }

    // ---- the strip --------------------------------------------------------------------------------------------

    private static void hud(GuiGraphics g, DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.player.isSpectator()) return;
        if (auto() && !Deep.is(mc.level) && (mc.player.getVehicle() instanceof ShipEntity || dev.primordia.neoforge.voyage.Interiors.is(mc.level))) {
            int top = Math.max(4, Hud.bossBottom() + 2);
            Tidepool.centred(g, Tidepool.font(), autoLine(), g.guiWidth() / 2, top, TEAL, true);
            Hud.takeTop(top + 11);
        }
        if (layout != null && Deep.is(mc.level)) {
            Vec3 at = mc.gameRenderer.getMainCamera().getPosition();
            if (warping() == 0) places(g, Tidepool.font(), at.x, at.y, at.z, lens);
            int top = Math.max(4, Hud.bossBottom() + 2);
            strip(g, Tidepool.font(), at.x, at.y, at.z, mc.gameRenderer.getMainCamera().getYRot(), top);
            Hud.takeTop(top + 17 + 3 * 11); // room for all three lines under it, so the goals don't jump as you look round
        }
        warpLine(g, Tidepool.font());
    }

    @SubscribeEvent
    public static void seen(RenderLevelStageEvent e) {
        if (e.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY && layout != null) lens.set(e.getProjectionMatrix()).mul(e.getModelViewMatrix());
    }

    /** A globe smaller than this on the screen has no marks yet, and by twice that they are at their full strength. */
    private static final double MARKED = 14;

    /** The marks of your own places on the globes in sight, and the name of the one you look at. */
    static void places(GuiGraphics g, Font font, double x, double y, double z, Matrix4f lens) {
        double w = g.guiWidth(), h = g.guiHeight();
        PinMarks.Mark named = null;
        for (SystemLayout.Body b : layout.bodies()) {
            List<GlobePin> all = pins.getOrDefault(b.id(), List.of());
            double dx = b.x() - x, dy = b.y() - y, dz = b.z() - z, big = b.radius() / Math.max(1, Math.sqrt(dx * dx + dy * dy + dz * dz)) * h * 0.7;
            if (all.isEmpty() || big < MARKED) continue;
            List<PinMarks.Mark> marks = new ArrayList<>();
            for (GlobePin pin : all) {
                if (!pin.faces(-dx / b.radius(), -dy / b.radius(), -dz / b.radius())) continue;
                double[] u = pin.up();
                double px = dx + u[0] * b.radius(), py = dy + u[1] * b.radius(), pz = dz + u[2] * b.radius();
                Vector4f s = lens.transform(new Vector4f((float) px, (float) py, (float) pz, 1));
                if (s.w <= 0 || Math.abs(s.x) > s.w || Math.abs(s.y) > s.w || layout.bodies().stream().anyMatch(o -> o != b && between(o, x, y, z, px, py, pz))) continue;
                PinMarks.place(marks, pin.kind(), (s.x / s.w + 1) / 2 * w, (1 - s.y / s.w) / 2 * h);
            }
            PinMarks.draw(g, marks, big / MARKED - 1);
            for (PinMarks.Mark m : marks) if (big > MARKED * 1.5 && off(m, w, h) < (named == null ? 24 : off(named, w, h))) named = m;
        }
        if (named != null) Tidepool.centred(g, font, PinMarks.name(named.kind(), 1), named.atX(), named.atY() - 14, TEXT, true);
    }

    private static double off(PinMarks.Mark m, double w, double h) {
        return Math.hypot(m.atX() - w / 2, m.atY() - h / 2);
    }

    /** Whether a ball stands in the way of a spot, given from the eye. */
    static boolean between(SystemLayout.Body o, double x, double y, double z, double px, double py, double pz) {
        double ox = o.x() - x, oy = o.y() - y, oz = o.z() - z, k = (ox * px + oy * py + oz * pz) / (px * px + py * py + pz * pz);
        return k > 0 && k < 1 && Mth.square(ox - px * k) + Mth.square(oy - py * k) + Mth.square(oz - pz * k) < o.radius() * o.radius();
    }

    /** Something the strip can show: which way it is, how far to its surface, and how it looks. */
    private record Mark(double turn, double far, String name, int rgb, boolean picked, boolean sun, boolean ship) {}

    static void strip(GuiGraphics g, Font font, double x, double y, double z, double yaw, int top) {
        if (layout == null) return;
        int mid = g.guiWidth() / 2;
        List<Mark> marks = new ArrayList<>();
        for (SystemLayout.Body b : layout.bodies())
            marks.add(new Mark(turn(b.x() - x, b.z() - z, yaw), Math.max(0, b.distance(x, y, z) - b.radius()), title(b), DeepSky.paint(b).land(),
                    b.id().equals(course) && !course.isEmpty(), !b.planet(), false));
        if (station != null) {
            double sx = station.getInt("X") - x, sy = station.getInt("Y") - y, sz = station.getInt("Z") - z;
            marks.add(new Mark(turn(sx, sz, yaw), Math.sqrt(sx * sx + sy * sy + sz * sz), Tidepool.tr("voyage.deep.station", station.getString("Empire")), station.getInt("Colour"), course.equals(AutoRoute.STATION), false, false));
        }
        if (Util.getMillis() - shipsAt < 2000) for (int i = 0; i + 3 < ships.length; i += 4)
            marks.add(new Mark(turn(ships[i] - x, ships[i + 2] - z, yaw), Math.sqrt(Mth.square(ships[i] - x) + Mth.square(ships[i + 1] - y) + Mth.square(ships[i + 2] - z)),
                    Tidepool.tr(switch (ships[i + 3]) {
                        case 1 -> "voyage.deep.friend";
                        case 2 -> "voyage.deep.freighter";
                        case 3 -> "voyage.deep.attacked";
                        default -> "voyage.deep.ship";
                    }), switch (ships[i + 3]) {
                        case 1 -> TEAL;
                        case 2 -> FREIGHT;
                        default -> FOE;
                    }, false, false, true));
        marks.sort(Comparator.comparing(Mark::picked).thenComparing(Comparator.comparingDouble(Mark::far).reversed()));

        g.fill(mid - HALF, top, mid + HALF, top + 13, INK);
        g.fill(mid - HALF, top + 13, mid + HALF, top + 14, 0xFF2A4666);
        for (int d = -75; d <= 75; d += 15) {
            int tx = mid + (int) Math.round(d / SIDE * HALF);
            g.fill(tx, top + 10, tx + 1, top + 13, 0xFF3C5E86);
        }
        Mark ahead = null, picked = null;
        for (Mark m : marks) {
            if (m.picked) picked = m;
            if (Math.abs(m.turn) < 7 && (ahead == null || Math.abs(m.turn) < Math.abs(ahead.turn))) ahead = m;
            boolean off = Math.abs(m.turn) > SIDE;
            if (off && !m.picked) continue;
            int px = mid + (int) Math.round(Mth.clamp(m.turn / SIDE, -1, 1) * (HALF - 5)), c = 0xFF000000 | m.rgb;
            if (off) { // round behind you: an arrow at the end of the strip
                for (int i = 0; i < 4; i++) g.fill(px + (m.turn < 0 ? i - 2 : 1 - i), top + 6 - i, px + (m.turn < 0 ? i - 1 : 2 - i), top + 7 + i, GOLD);
                continue;
            }
            if (m.ship) {
                for (int i = 0; i < 3; i++) g.fill(px - i, top + 4 + i, px + i + 1, top + 5 + i, c);
                continue;
            }
            int r = m.sun ? 4 : 3;
            if (m.picked) dot(g, px, top + 6, r + 1, GOLD);
            dot(g, px, top + 6, r, c);
            if (!m.picked) g.fill(px - 1, top + 4, px, top + 5, 0xFFFFFFFF);
        }
        g.fill(mid, top, mid + 1, top + 3, TEXT);
        int line = top + 17;
        if (auto()) {
            Tidepool.centred(g, font, autoLine(), mid, line, TEAL, true);
            line += 11;
        } else if (picked != null) {
            Tidepool.centred(g, font, Tidepool.tr("voyage.deep.away", picked.name, distance(picked.far)), mid, line, GOLD, true);
            line += 11;
        }
        if (ahead != null && ahead != picked) {
            Tidepool.centred(g, font, Tidepool.tr("voyage.deep.away", ahead.name, distance(ahead.far)), mid, line, TEXT, true);
            line += 11;
        }
        Descent.Aim aim = aim();
        if (aim == null) return;
        BallLook look = look(aim.body());
        if (look.map() == null) return; // nobody knows yet what is there
        boolean wet = look.map().wet(aim.way());
        String over = wet ? look.under(aim.body().id()).name().toLowerCase(java.util.Locale.ROOT) : "land";
        Tidepool.centred(g, font, Tidepool.tr("voyage.deep.down." + over), mid, line, 0xFF000000 | (wet ? DeepScene.WET : DeepScene.LAND), true);
    }

    private static void dot(GuiGraphics g, int x, int y, int r, int c) {
        g.fill(x - r + 1, y - r, x + r - 1, y + r, c);
        g.fill(x - r, y - r + 1, x + r, y + r - 1, c);
    }

    /** How far to turn to face something, in degrees, right being more. */
    private static double turn(double dx, double dz, double yaw) {
        return Mth.wrapDegrees(Math.toDegrees(Math.atan2(-dx, dz)) - yaw);
    }

    private static String distance(double blocks) {
        return String.format(java.util.Locale.ROOT, "%,d", Math.round(blocks / 10) * 10);
    }

    /** What the strip calls a body, by the map's own names. */
    private static String title(SystemLayout.Body b) {
        if (!b.name().isEmpty()) return b.name();
        return switch (b.kind()) {
            case HOME -> Tidepool.tr("voyage.chart.home");
            case GENERATED, STORY -> Tidepool.tr("voyage.chart.planet", b.index() + 1);
            default -> name;
        };
    }

    /** The warp's countdown, and the flash as it ends. */
    static void warpLine(GuiGraphics g, Font font) {
        long now = Util.getMillis();
        double k = warping();
        if (k > 0) {
            int w = g.guiWidth(), y = g.guiHeight() / 4, left = (int) Math.max(0, Math.ceil((warpEnds - now) / 1000.0));
            Tidepool.centred(g, font, warpTo.isEmpty() ? Tidepool.tr("voyage.deep.warp", left) : Tidepool.tr("voyage.deep.warp_to", warpTo, left), w / 2, y, TEAL, true);
            g.fill(w / 2 - 50, y + 12, w / 2 + 50, y + 15, INK);
            g.fill(w / 2 - 49, y + 13, w / 2 - 49 + (int) (98 * k), y + 14, TEAL);
        }
        double after = (now - flash) / 600.0;
        if (after >= 0 && after < 1) g.fill(0, 0, g.guiWidth(), g.guiHeight(), (int) (220 * (1 - after) * (1 - after)) << 24 | 0xEAF4FF);
    }

    // ---- for development screenshots (DevShots) ----------------------------------------------------------------

    /** Pretends the ship points this way and is {@code k} of the way through a warp; null to stop. */
    static void devWarp(double[] way, double k, String star) {
        shotWay = way;
        long now = Util.getMillis();
        warpFrom = now - (long) (10000 * k);
        warpEnds = way == null ? 0 : warpFrom + 10000;
        warpTo = star;
    }
}
