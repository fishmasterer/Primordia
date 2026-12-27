package dev.primordia.neoforge.client.ground;

import com.mojang.blaze3d.vertex.VertexConsumer;
import dev.primordia.core.fx.FxPen;
import dev.primordia.core.fx.FxSheet;
import dev.primordia.core.fx.MireFx;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.network.ApexFxPayload;
import dev.primordia.neoforge.network.ApexFxPayload.What;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/** Draws the apexes' effects ({@link MireFx}) where the server says there are any ({@link ApexFxPayload}). */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ApexFxClient {
    private ApexFxClient() {}

    private static final class Shown {
        ApexFxPayload msg;
        Vec3 at, was;
        /** Ticks it has been there, and since it was last told of. */
        int age, since;
        /** How long after it was let go the tongue is drawn in, or -1 while it is out. */
        int slack = -1;

        Shown(ApexFxPayload msg) {
            this.msg = msg;
            at = was = new Vec3(msg.x(), msg.y(), msg.z());
        }
    }

    private static final List<Shown> SHOWN = new ArrayList<>();
    private static ClientLevel world;

    public static void told(ApexFxPayload msg) {
        if (Minecraft.getInstance().level != world) {
            SHOWN.clear();
            world = Minecraft.getInstance().level;
        }
        if (msg.what() == What.POP) SHOWN.removeIf(s -> s.msg.what() == What.BUBBLE && s.msg.id() == msg.id());
        if (msg.what().LASTS) for (Shown s : SHOWN) if (s.msg.what() == msg.what() && s.msg.id() == msg.id() && s.slack < 0) {
            s.msg = msg;
            s.since = 0;
            return;
        }
        SHOWN.add(new Shown(msg));
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != world) SHOWN.clear();
        if (SHOWN.isEmpty() || mc.isPaused()) return;
        SHOWN.removeIf(s -> {
            s.age++;
            s.since++;
            s.was = s.at;
            s.at = s.at.lerp(new Vec3(s.msg.x(), s.msg.y(), s.msg.z()), 0.5); // it is told of every few ticks and glides between
            return switch (s.msg.what()) {
                case POP -> s.age >= MireFx.POP_TICKS;
                case SPLASH -> s.age >= MireFx.LAND_TICKS;
                case CROAK -> s.age >= MireFx.WAVE_TICKS;
                case TONGUE -> {
                    if (s.slack < 0 && s.since > ApexFxPayload.EVERY + 1) s.slack = 0;
                    yield s.slack >= 0 && s.slack++ >= MireFx.LETS_GO_TICKS;
                }
                default -> s.since > ApexFxPayload.GONE;
            };
        });
    }

    /** The world's pieces of one frame, by what they are drawn from. */
    private static final class Pen extends FxPen {
        record Piece(float[] p, float u0, float v0, float u1, float v1, int argb, int light) {}

        final Map<FxSheet, List<Piece>> ground = new EnumMap<>(FxSheet.class), air = new EnumMap<>(FxSheet.class);
        int light, shade;

        @Override
        protected void quad(FxSheet sheet, float[] p, float u0, float v0, float u1, float v1, int argb, boolean onGround) {
            if (onGround) argb = argb & 0xFF000000 | (argb >> 16 & 255) * shade / 255 << 16 | (argb >> 8 & 255) * shade / 255 << 8 | (argb & 255) * shade / 255;
            (onGround ? ground : air).computeIfAbsent(sheet, k -> new ArrayList<>()).add(new Piece(p, u0, v0, u1, v1, argb, light));
        }
    }

    private static final Map<FxSheet, ResourceLocation> SHEETS = new EnumMap<>(FxSheet.class);

    static {
        for (FxSheet s : FxSheet.values()) SHEETS.put(s, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/fx/" + s.file + ".png"));
    }

    private static Pen pen;

    @SubscribeEvent
    public static void draw(RenderLevelStageEvent e) {
        boolean ground = e.getStage() == RenderLevelStageEvent.Stage.AFTER_ENTITIES;
        if (!ground && e.getStage() != RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS) return;
        Minecraft mc = Minecraft.getInstance();
        if (SHOWN.isEmpty() || mc.level == null || mc.level != world) {
            pen = null;
            return;
        }
        if (ground) pen = laidOut(mc.level, e.getCamera(), e.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (pen == null) return;
        // What lies on the ground first; the rest once the water is there, or it would be drawn over them.
        var buffers = mc.renderBuffers().bufferSource();
        (ground ? pen.ground : pen.air).forEach((sheet, all) -> put(buffers, ground ? RenderType.entityShadow(SHEETS.get(sheet))
                : (sheet.soft ? GroundTypes.SOFT : GroundTypes.FIRM).apply(SHEETS.get(sheet)), all));
        if (!ground) pen = null;
    }

    private static void put(MultiBufferSource.BufferSource buffers, RenderType type, List<Pen.Piece> all) {
        VertexConsumer vc = buffers.getBuffer(type);
        for (Pen.Piece q : all) for (int i = 0; i < 4; i++)
            vc.addVertex(q.p[i * 3], q.p[i * 3 + 1], q.p[i * 3 + 2]).setColor(q.argb).setUv(i == 0 || i == 3 ? q.u0 : q.u1, i < 2 ? q.v0 : q.v1)
                    .setOverlay(OverlayTexture.NO_OVERLAY).setLight(q.light).setNormal(0, 1, 0);
        buffers.endBatch(type);
    }

    private static Pen laidOut(ClientLevel level, Camera camera, float partial) {
        Pen pen = new Pen();
        var left = camera.getLeftVector();
        var up = camera.getUpVector();
        pen.view(-left.x(), -left.y(), -left.z(), up.x(), up.y(), up.z());
        Vec3 cam = camera.getPosition();
        for (Shown s : SHOWN) {
            ApexFxPayload m = s.msg;
            BlockPos on = BlockPos.containing(s.at.x, s.at.y + 0.5, s.at.z);
            pen.light = LevelRenderer.getLightColor(level, on);
            pen.shade = Prints.shaded(level, on, 0xFFFFFF) & 255;
            Vec3 at = s.was.lerp(s.at, partial).subtract(cam);
            double age = s.age + partial;
            switch (m.what()) {
                case TONGUE_LINE -> {
                    double a = Math.toRadians(m.a());
                    MireFx.tongueLine(pen, at.x, at.y, at.z, -Math.sin(a), Math.cos(a), m.b(), m.c(), age, m.d());
                }
                case TONGUE -> tongue(pen, level, s, at, age, cam, partial);
                case FROTH -> MireFx.froth(pen, at.x, at.y, at.z, m.a(), age);
                case BUBBLE -> MireFx.bubble(pen, at.x, at.y, at.z, age, m.id());
                case POP -> MireFx.pop(pen, at.x, at.y, at.z, age, m.a() > 0, m.id());
                case SHADOW -> MireFx.shadow(pen, at.x, at.y, at.z, m.a(), Math.toRadians(-m.b()), Math.min(1, age / m.d()), age);
                case SPLASH -> MireFx.splash(pen, at.x, at.y, at.z, m.a(), m.b(), age, m.id());
                case CROAK_EDGE -> MireFx.croakEdge(pen, at.x, at.y, at.z, m.a(), age);
                case CROAK -> MireFx.croak(pen, at.x, at.y, at.z, m.a(), m.b(), age, m.id());
            }
        }
        return pen;
    }

    private static void tongue(Pen pen, ClientLevel level, Shown s, Vec3 mouth, double age, Vec3 cam, float partial) {
        ApexFxPayload m = s.msg;
        Entity held = m.target() < 0 ? null : level.getEntity(m.target());
        Vec3 end = held == null ? mouth.add(m.a(), m.b(), m.c()) : held.getPosition(partial).add(0, held.getBbHeight() * 0.55, 0).subtract(cam);
        Vec3 way = end.subtract(mouth);
        if (held != null && way.length() > held.getBbWidth() / 2) way = way.scale(1 - held.getBbWidth() / 2 / way.length()); // it sticks to its side
        double back = s.slack < 0 ? 0 : Mth.clamp((s.slack - 1 + partial) / MireFx.LETS_GO_TICKS, 0, 1);
        way = way.scale(Math.min(1, (age + 0.5) / 2) * (1 - back));
        MireFx.tongue(pen, mouth.x, mouth.y, mouth.z, mouth.x + way.x, mouth.y + way.y, mouth.z + way.z, age, 1 - back);
    }
}
