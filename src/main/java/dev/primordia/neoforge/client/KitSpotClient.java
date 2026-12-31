package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.voyage.Spice;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.KitSpot;
import dev.primordia.neoforge.voyage.Outposts;
import net.minecraft.Util;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BeaconRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterGuiLayersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.gui.VanillaGuiLayers;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import javax.annotation.Nullable;
import java.util.List;

/**
 * Choosing where a colony goes, with an Outpost Kit in the hand (picture 9 of docs/colonies.md): the world stays as it is, with the colony's block and
 * a ring in light where it would stand, green where it can and red where it can't, and a pillar of light over the nearest vent. What it is told of
 * the spot comes from the server ({@link KitSpot}).
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class KitSpotClient {
    private KitSpotClient() {}

    private static final int WHITE = 0xFFFFFAEA, SOFT = 0xFFCDBF9F, GOLD = 0xFFF0C766, GOOD = 0xFF8FE08A, BAD = 0xFFF09A7C;
    private static final int CAN = 0xA9F5B4, CANNOT = 0xFF7A5C;
    /** How long a word from the server holds. */
    private static final long HOLDS = 1500;
    private static final double RING = 6;
    private static final int DASHES = 30, EDGE = 9;
    /** How far off the light over a vent may be drawn: beyond, it stands nearer on the same line. */
    private static final double FAR = 96;

    @Nullable private static KitSpot.Word word;
    private static long at;
    /** The way from the world to the screen as it was last drawn, and from where. */
    private static final Matrix4f toScreen = new Matrix4f();
    private static Vec3 from = Vec3.ZERO;
    @Nullable private static BlockPos spot;
    @Nullable private static Vec3 vent;

    public static void told(KitSpot.Word w) {
        word = w;
        at = Util.getMillis();
    }

    /** Whether the player is choosing a spot now. */
    static boolean on() {
        Minecraft mc = Minecraft.getInstance();
        return word != null && Util.getMillis() - at < HOLDS && mc.player != null && mc.level != null && !CampView.on()
                && !dev.primordia.neoforge.client.moment.VoyageMoment.on() && (mc.player.getMainHandItem().is(Outposts.KIT.get()) || mc.player.getOffhandItem().is(Outposts.KIT.get()));
    }

    // ---- in the world ----------------------------------------------------------------------------------------------------

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES || !on()) return;
        Minecraft mc = Minecraft.getInstance();
        from = e.getCamera().getPosition();
        toScreen.set(e.getProjectionMatrix()).mul(e.getModelViewMatrix());
        spot = KitSpot.of(mc.player).orElse(null);
        PoseStack pose = e.getPoseStack();
        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        if (spot != null) {
            VertexConsumer to = buffers.getBuffer(RenderType.debugQuads());
            int colour = word.no().isEmpty() ? CAN : CANNOT;
            double x = spot.getX() + 0.5, y = spot.getY(), z = spot.getZ() + 0.5;
            // The Outpost block in light, a little larger than it is, in three steps.
            light(pose, to, x, y, z, 0.8, 0.28, 0, colour);
            light(pose, to, x, y + 0.28, z, 0.42, 1.0, 0, colour);
            light(pose, to, x, y + 1.28, z, 0.26, 0.42, 0, colour);
            for (int i = 0; i < DASHES; i++) {
                double a = i * 2 * Math.PI / DASHES, rx = x + Math.cos(a) * RING, rz = z + Math.sin(a) * RING;
                Double ry = ground(mc, rx, y, rz);
                if (ry != null) light(pose, to, rx, ry + 0.02, rz, 0.24, 0.1, -a, colour);
            }
            buffers.endBatch(RenderType.debugQuads());
        }
        vent = null;
        if (!word.vents()) return;
        int vx = word.near().getX(), vz = word.near().getZ();
        double y = mc.level.hasChunk(vx >> 4, vz >> 4) ? mc.level.getHeight(Heightmap.Types.MOTION_BLOCKING, vx, vz) : mc.player.getY();
        Vec3 there = new Vec3(vx + 0.5, y, vz + 0.5).subtract(from);
        double far = Math.max(1, Math.hypot(there.x, there.z)), k = Math.min(far, FAR) / far;
        vent = from.add(there.scale(k)).add(0, 3.2, 0);
        int spice = 0xFF000000 | Spice.byId(word.spice()).map(s -> s.colour).orElse(0xFFD24A);
        pose.pushPose();
        pose.translate(there.x * k - 0.5, there.y * k + 5, there.z * k - 0.5);
        BeaconRenderer.renderBeaconBeam(pose, buffers, BeaconRenderer.BEAM_LOCATION, e.getPartialTick().getGameTimeDeltaPartialTick(false), 1f, mc.level.getGameTime(), 0, 160, spice, 0.6f, 0.9f);
        pose.popPose();
        buffers.endBatch();
    }

    /** The top of the ground near a height, or null for a wall or a hole. */
    @Nullable
    private static Double ground(Minecraft mc, double x, double near, double z) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos(Mth.floor(x), (int) near + 3, Mth.floor(z));
        for (int i = 0; i < 8; i++, p.move(0, -1, 0)) {
            var shape = mc.level.getBlockState(p).getCollisionShape(mc.level, p);
            if (!shape.isEmpty()) return i == 0 ? null : p.getY() + shape.max(net.minecraft.core.Direction.Axis.Y);
        }
        return null;
    }

    /** A box of light on its foot's middle, turned by {@code turn}: its top brighter than its sides, and a paler one round it for its glow. */
    private static void light(PoseStack pose, VertexConsumer to, double x, double y, double z, double half, double high, double turn, int rgb) {
        box(pose, to, x, y, z, half, high, turn, 0xE0000000 | rgb, 0xB4000000 | rgb);
        box(pose, to, x, y, z, half + 0.09, high + 0.09, turn, 0x38000000 | rgb, 0x30000000 | rgb);
    }

    private static void box(PoseStack pose, VertexConsumer to, double x, double y, double z, double half, double high, double turn, int top, int side) {
        var m = pose.last();
        double c = Math.cos(turn) * half, s = Math.sin(turn) * half;
        double[][] foot = {{-c - s, s - c}, {-c + s, s + c}, {c + s, -s + c}, {c - s, -s - c}};
        float x0 = (float) (x - from.x), y0 = (float) (y - from.y), z0 = (float) (z - from.z), y1 = (float) (y0 + high);
        for (double[] f : foot) to.addVertex(m, x0 + (float) f[0], y1, z0 + (float) f[1]).setColor(top);
        for (int i = 0; i < 4; i++) {
            double[] a = foot[i], b = foot[(i + 1) % 4];
            to.addVertex(m, x0 + (float) a[0], y0, z0 + (float) a[1]).setColor(side);
            to.addVertex(m, x0 + (float) b[0], y0, z0 + (float) b[1]).setColor(side);
            to.addVertex(m, x0 + (float) b[0], y1, z0 + (float) b[1]).setColor(side);
            to.addVertex(m, x0 + (float) a[0], y1, z0 + (float) a[1]).setColor(side);
        }
    }

    // ---- on the screen ---------------------------------------------------------------------------------------------------

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    static final class Layers {
        private Layers() {}

        @SubscribeEvent
        static void layers(RegisterGuiLayersEvent e) {
            e.registerBelow(VanillaGuiLayers.HOTBAR, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "kit_spot"), KitSpotClient::words);
        }
    }

    private static String tr(String key, Object... args) { return Tidepool.tr("kit_spot." + key, args); }

    private static void words(GuiGraphics g, DeltaTracker time) {
        Minecraft mc = Minecraft.getInstance();
        if (!on() || mc.options.hideGui || mc.screen != null) return;
        KitSpot.Word is = word;
        boolean can = is.no().isEmpty(), spice = is.dawn() > 0;
        Font font = Tidepool.font();
        String kind = Spice.byId(is.spice()).map(HailScreen::spiceName).orElse("");
        // What the bottom corners have: all beside the hotbar where that is wide enough to read in, else over the hearts.
        double side = Fine.from(g.guiWidth() / 2.0 - 100), w = Fine.from(g.guiWidth()), h = Fine.from(g.guiHeight());
        boolean beside = side >= 240;
        double foot = beside ? h - EDGE : h - Fine.from(Math.max(mc.gui.leftHeight, mc.gui.rightHeight) + 14);
        String press = mc.options.keyUse.getTranslatedKeyMessage().getString();
        int button = font.width(tr("found")) + 15, key = Touch.on() ? 0 : Fine.keyWide(press) + 4;
        double room = beside ? side - EDGE : w - 3 * EDGE - button - key;
        String head = tr(!can ? "cannot" : is.vent() && spice ? "on_vent" : spice ? "gathers" : "no_spice");
        int tone = !can ? BAD : is.vent() && spice ? GOOD : GOLD;
        String body = can ? tr(is.vent() && spice ? "rich" : spice ? "no_vent" : "dead") : Component.translatable("primordia.msg." + is.no(), is.others()).getString();
        List<String> lines = split(font, head + "  " + body, room), then = split(font, tr("walk"), room);
        try (Fine f = Fine.open(g)) {
            f.g.fillGradient(0, 0, (int) Math.ceil(w), 60, 0x8A120B08, 0x00120B08);
            double y = foot - 12 * (lines.size() + then.size());
            f.shade(0, y - 26, w, h - y + 26, 0xB4120B08, true);
            f.say(Tidepool.title(tr("title", is.planet())), EDGE, 9, WHITE, 0);
            if (is.first()) f.say(Component.literal(tr("goal")), EDGE, 24, SOFT, 0);
            for (int i = 0; i < lines.size(); i++, y += 12) {
                String s = lines.get(i);
                f.say(Component.literal(s), EDGE, y, WHITE, 0);
                if (i == 0) f.say(Component.literal(head), EDGE, y, tone, 0);
            }
            for (String s : then) {
                f.say(Component.literal(s), EDGE, y, SOFT, 0);
                y += 12;
            }
            double bx = w - EDGE - button, by = foot - Fine.PLAQUE_H;
            if (can) f.g.setColor(1, 0.87f, 0.52f, 1);
            f.plaque(can ? "" : "off", bx, by, button);
            f.alpha(1);
            f.ink(Component.literal(tr("found")), bx + button / 2.0, by + 3, 0.5);
            if (key > 0) f.key(press, bx - key, by + 1, can);
            if (vent != null) tag(f, font, w, h, vent, tr("vent"), GOLD, kind, SOFT);
            if (spot != null) tag(f, font, w, h, Vec3.atBottomCenterOf(spot).add(0, 2.1, 0), head, tone, !can || !spice ? "" : is.vent() ? tr("works") : tr("dawn", is.dawn()), WHITE);
        }
    }

    private static List<String> split(Font font, String text, double room) {
        return font.getSplitter().splitLines(text, (int) Math.max(60, room), Style.EMPTY).stream().map(q -> q.getString().stripTrailing()).toList();
    }

    /** Two lines over a spot in the world, if it is on the screen. */
    private static void tag(Fine f, Font font, double w, double h, Vec3 at, String line, int colour, String under, int soft) {
        Vec3 to = at.subtract(from);
        Vector4f v = toScreen.transform(new Vector4f((float) to.x, (float) to.y, (float) to.z, 1));
        if (v.w <= 0.05) return;
        double sx = (1 + v.x / v.w) / 2, sy = (1 - v.y / v.w) / 2;
        if (sx < 0 || sx > 1 || sy < 0 || sy > 1) return;
        double wide = Math.max(font.width(line), font.width(under)) + 8, high = under.isEmpty() ? 12 : 22;
        double x = Math.clamp(sx * w - wide / 2, EDGE, Math.max(EDGE, w - EDGE - wide)), y = Math.clamp(sy * h - high, 38, h - high);
        f.box(x, y, wide, high, 0x96160F0B);
        f.box(x, y + high, wide, 1, colour);
        f.say(Component.literal(line), x + wide / 2, y + 2, colour, 0.5);
        if (!under.isEmpty()) f.say(Component.literal(under), x + wide / 2, y + 12, soft, 0.5);
    }
}
