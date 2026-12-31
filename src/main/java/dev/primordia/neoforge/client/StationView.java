package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import dev.primordia.core.civ.CityKit;
import dev.primordia.core.galaxy.SystemLayout;
import dev.primordia.core.voyage.headquarters.HqKind;
import dev.primordia.core.voyage.headquarters.HqModels;
import dev.primordia.core.voyage.headquarters.HqPlace;
import dev.primordia.core.voyage.headquarters.HqPlan;
import dev.primordia.core.voyage.headquarters.HqState;
import dev.primordia.core.voyage.headquarters.station.FarStation;
import dev.primordia.core.voyage.headquarters.station.StationMoves;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.headquarters.StationBlocks;
import dev.primordia.neoforge.voyage.space.Deep;
import dev.primordia.neoforge.work.Building;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterColorHandlersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

/**
 * An empire's station as players see it, beyond its blocks: its shape from as far as it can be made out ({@link FarStation}), what
 * moves on it ({@link StationMoves}), its empire's colour, and a dimmer light round it so that its lamps show.
 */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class StationView {
    private StationView() {}

    /** Further off than this it is a mark on the strip and no more. */
    private static final double FAR = 6000;
    /** From this far off its light is the Deep's own again. */
    private static final double GLOOM = 220;

    /** What is worked out once for a station. */
    private record Model(HqPlan plan, Map<FarStation.Column, List<FarStation.Face>> far, List<StationMoves.Part> parts) {}

    private record Known(BlockPos at, HqKind kind, String dye, String look, CompletableFuture<Model> model) {}

    @Nullable private static CompoundTag told;
    @Nullable private static Known known;
    /** The colour of its cloth; asked for by the threads that build chunks. */
    private static volatile int cloth = 0xFFFFFF;

    /** Until when it is shown as it was, whatever the server says: while the scene of its winning hasn't come to its change. */
    private static long held;

    public static void hold(boolean on) { held = on ? Util.getMillis() + 40_000 : 0; }

    /** The station here, worked out from what the server said of it. */
    @Nullable
    private static Known here() {
        CompoundTag t = DeepClient.station();
        if (held > 0 && known != null && t != null && known.at.equals(new BlockPos(t.getInt("X"), t.getInt("Y"), t.getInt("Z"))) && Util.getMillis() < held) return known;
        if (t == told) return known;
        told = t;
        HqKind kind = t == null ? null : HqKind.of(t.getString("Kind")).orElse(null);
        BlockPos at = t == null ? BlockPos.ZERO : new BlockPos(t.getInt("X"), t.getInt("Y"), t.getInt("Z"));
        String dye = t == null ? "" : CityKit.nearestColour(t.getInt("Colour"));
        // How things stand there: whose it is now, or that it is fought for, and which of its guns are out.
        HqState state = t == null ? HqState.BUSY : HqState.values()[Math.floorMod(t.getInt("State"), HqState.values().length)];
        String other = t == null ? "" : t.getString("Other"), look = t == null ? "" : state + other + java.util.Arrays.toString(t.getIntArray("Out"));
        Set<Integer> out = new HashSet<>();
        if (t != null) for (int i : t.getIntArray("Out")) out.add(i);
        // Its blocks stay as they are while it is fought for: only its guns and its lights turn.
        HqState stands = state == HqState.ATTACKED ? HqState.BUSY : state;
        if (kind == null) {
            forget();
            return null;
        }
        if (known != null && known.at.equals(at) && known.kind == kind && known.dye.equals(dye) && known.look.equals(look)) return known;
        forget();
        cloth = DyeColor.byName(stands == HqState.CONQUERED ? other : dye, DyeColor.WHITE).getTextureDiffuseColor() & 0xFFFFFF;
        int shade = cloth;
        known = new Known(at, kind, dye, look, CompletableFuture.supplyAsync(() -> {
            HqPlan plan = HqModels.plan(kind, new HqModels.Dress(dye, 0), other, stands, Set.of());
            return new Model(plan, FarStation.of(plan, at.getX() & 15, at.getZ() & 15, b -> colour(b, shade)), StationMoves.of(kind, plan, state, out));
        }, Util.backgroundExecutor()).exceptionally(e -> {
            LogUtils.getLogger().error("Primordia: the far view of a station could not be made", e);
            return new Model(new HqPlan(kind.form, new dev.primordia.core.civ.CityBuilder.Plan(1), List.of(), List.of(), List.of()), Map.of(), List.of());
        }));
        recolour(at);
        return known;
    }

    private static void forget() {
        known = null;
        real = null;
        found = null;
        if (far != null) far.close();
        far = null;
        moving.forEach(VertexBuffer::close);
        moving = List.of();
    }

    /** Chunks that were drawn before anyone knew whose colour it is are drawn again. */
    private static void recolour(BlockPos at) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || mc.levelRenderer == null || !Deep.is(mc.level)) return;
        HqPlan.Box r = HqPlan.STATION.moved(at.getX(), at.getY(), at.getZ());
        for (int x = r.x0() >> 4; x <= r.x1() >> 4; x++) for (int z = r.z0() >> 4; z <= r.z1() >> 4; z++)
            if (mc.level.getChunkSource().getChunk(x, z, ChunkStatus.FULL, false) != null)
                for (int y = r.y0() >> 4; y <= r.y1() >> 4; y++) mc.levelRenderer.setSectionDirty(x, y, z);
    }

    // ---- colours ----------------------------------------------------------------------------------------------

    /** A block's colour from far off. */
    private static int colour(String block, int cloth) {
        BlockState s = Building.stateOf(block).orElse(null);
        if (s == null || s.isAir()) return FarStation.NOTHING;
        boolean lit = s.getLightEmission() >= 9;
        String id = block.startsWith("primordia:station_") ? block.substring(18).split("\\[")[0] : "";
        int c = switch (id) { // about what the middle of each picture is
            case "hull" -> 0xE8E2D6;
            case "band" -> cloth;
            case "trim", "railing" -> 0xC89658;
            case "rib" -> 0x4A4C56;
            case "truss", "grate" -> 0x6A5B55;
            case "panel" -> 0xCAB69A;
            case "deck" -> 0xAFA99F;
            case "deck_dark", "deck_lit" -> 0x676363;
            case "skirting" -> 0x544034;
            case "prices" -> 0x9A6A34;
            case "glass" -> 0x8A7350; // a warm room behind it
            case "lamp", "strip" -> 0xFFEBC0;
            case "alarm" -> 0xFF4A32;
            case "strip_cool" -> 0xC4E2FF;
            default -> s.getMapColor(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).col;
        };
        if (c == 0) return FarStation.NOTHING;
        return lit && !id.equals("prices") && !id.equals("deck_lit") ? c | FarStation.LIT : c;
    }

    @EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT, bus = EventBusSubscriber.Bus.MOD)
    public static final class Colours {
        @SubscribeEvent
        public static void blocks(RegisterColorHandlersEvent.Block e) {
            e.register((state, level, pos, tint) -> 0xFF000000 | cloth, StationBlocks.BAND.get());
        }
    }

    // ---- from far off -----------------------------------------------------------------------------------------

    /** The columns whose own blocks are there, as {@link #far} was last made without; null before that. */
    @Nullable private static Set<FarStation.Column> real;
    /** The columns that were there when they were last looked at, which may be all of them, and then nothing is made. */
    @Nullable private static Set<FarStation.Column> found;
    @Nullable private static VertexBuffer far;
    private static List<VertexBuffer> moving = List.of();
    private static long looked;

    /**
     * Draws as much of the station as isn't there in blocks, behind everything that is.
     *
     * @param view   turns the world the camera's way
     * @param blocks whether the world's own blocks are drawn from this eye; not from a ship's window
     */
    static void behind(Matrix4f view, double x, double y, double z, double seconds, boolean blocks) {
        Known k = here();
        if (k == null || !k.model.isDone()) return;
        double dx = k.at.getX() - x, dy = k.at.getY() - y, dz = k.at.getZ() - z, d = Math.sqrt(dx * dx + dy * dy + dz * dz);
        if (d > FAR || hidden(x, y, z, dx, dy, dz)) return;
        Model m = k.model.join();
        Set<FarStation.Column> now = blocks ? there(k, m) : Set.of();
        if (now.size() >= m.far.size()) return;
        if (!now.equals(real) || far == null) build(m, now);
        // Drawn small and near, which looks the same, as the game shows nothing past a few times its view distance.
        float s = (float) Math.min(1, 100 / (d + 200));
        Matrix4f at = new Matrix4f(RenderSystem.getModelViewMatrix()).mul(view).scale(s).translate((float) dx, (float) dy, (float) dz);
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.enableCull();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        draw(far, at);
        parts(m, at, seconds, p -> !now.contains(column(k, p)));
        RenderSystem.enableBlend();
        RenderSystem.disableCull();
    }

    /** Whether a planet or a moon stands in the way. */
    private static boolean hidden(double x, double y, double z, double dx, double dy, double dz) {
        SystemLayout s = DeepClient.layout();
        return s != null && s.bodies().stream().anyMatch(b -> DeepClient.between(b, x, y, z, dx, dy, dz));
    }

    /** Which columns are there in blocks. A chunk may come before the station is laid in it. */
    private static Set<FarStation.Column> there(Known k, Model m) {
        long now = Util.getMillis();
        ClientLevel level = Minecraft.getInstance().level;
        if (found != null && now - looked < 250) return found;
        looked = now;
        Set<FarStation.Column> out = new HashSet<>();
        found = out;
        if (level == null || !Deep.is(level)) return out;
        for (FarStation.Column c : m.far.keySet()) {
            var chunk = level.getChunkSource().getChunk((k.at.getX() >> 4) + c.x(), (k.at.getZ() >> 4) + c.z(), ChunkStatus.FULL, false);
            if (chunk instanceof LevelChunk l && !empty(l)) out.add(c);
        }
        return out;
    }

    private static boolean empty(LevelChunk c) {
        for (var s : c.getSections()) if (!s.hasOnlyAir()) return false;
        return true;
    }

    private static void build(Model m, Set<FarStation.Column> without) {
        real = Set.copyOf(without);
        List<FarStation.Face> faces = new ArrayList<>();
        m.far.forEach((c, f) -> { if (!without.contains(c)) faces.addAll(f); });
        if (far == null) far = new VertexBuffer(VertexBuffer.Usage.STATIC);
        fill(far, faces);
        if (moving.isEmpty() && !m.parts.isEmpty()) moving = m.parts.stream().map(p -> {
            VertexBuffer b = new VertexBuffer(VertexBuffer.Usage.STATIC);
            fill(b, faces(p));
            return b;
        }).toList();
    }

    private static List<FarStation.Face> faces(StationMoves.Part p) {
        List<FarStation.Face> out = new ArrayList<>();
        for (StationMoves.Box b : p.boxes()) for (int f = 0; f < 6; f++)
            out.add(new FarStation.Face(FarStation.side(b.x0(), b.y0(), b.z0(), b.x1(), b.y1(), b.z1(), f), b.lit() ? b.rgb() : SpaceDraw.shade(b.rgb(), 0.75 * FarStation.shade(f)) & 0xFFFFFF));
        return out;
    }

    private static void fill(VertexBuffer to, List<FarStation.Face> faces) {
        BufferBuilder b = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_COLOR);
        for (FarStation.Face f : faces) for (int i = 0; i < 12; i += 3) b.addVertex(f.at()[i], f.at()[i + 1], f.at()[i + 2]).setColor(0xFF000000 | f.rgb());
        MeshData mesh = b.build();
        if (mesh == null) return; // nothing to show, and nothing is drawn then
        to.bind();
        to.upload(mesh);
        VertexBuffer.unbind();
    }

    private static void draw(VertexBuffer b, Matrix4f at) {
        if (b.getFormat() == null) return;
        b.bind();
        b.drawWithShader(at, RenderSystem.getProjectionMatrix(), GameRenderer.getPositionColorShader());
        VertexBuffer.unbind();
    }

    // ---- what moves -------------------------------------------------------------------------------------------

    private static FarStation.Column column(Known k, StationMoves.Part p) {
        return new FarStation.Column(Math.floorDiv((k.at.getX() & 15) + Mth.floor(p.x()), 16), Math.floorDiv((k.at.getZ() & 15) + Mth.floor(p.z()), 16));
    }

    private static void parts(Model m, Matrix4f at, double seconds, java.util.function.Predicate<StationMoves.Part> which) {
        for (int i = 0; i < moving.size(); i++) {
            StationMoves.Part p = m.parts.get(i);
            if (!which.test(p)) continue;
            // As the core counts it: x to y, x to z and y to z.
            float a = (float) Math.toRadians(p.at(seconds));
            Matrix4f t = new Matrix4f(at).translate((float) p.x(), (float) p.y(), (float) p.z());
            draw(moving.get(i), switch (p.axis()) { case 'y' -> t.rotateY(-a); case 'z' -> t.rotateZ(a); default -> t.rotateX(a); });
        }
    }

    /** The moving parts of what is there in blocks. */
    @SubscribeEvent
    public static void near(RenderLevelStageEvent e) {
        if (e.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES) return;
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null || !Deep.is(level)) return;
        Known k = here();
        if (k == null || !k.model.isDone()) return;
        Model m = k.model.join();
        Vec3 eye = e.getCamera().getPosition();
        Set<FarStation.Column> now = there(k, m);
        if (now.isEmpty()) return;
        if (moving.isEmpty() && !m.parts.isEmpty()) build(m, now);
        Matrix4f at = new Matrix4f(e.getModelViewMatrix()).translate((float) (k.at.getX() - eye.x), (float) (k.at.getY() - eye.y), (float) (k.at.getZ() - eye.z));
        RenderSystem.enableDepthTest();
        RenderSystem.depthMask(true);
        RenderSystem.disableBlend();
        RenderSystem.setShaderColor(1, 1, 1, 1);
        parts(m, at, (e.getRenderTick() + e.getPartialTick().getGameTimeDeltaPartialTick(false)) / 20.0, p -> now.contains(column(k, p)));
    }

    // ---- its light --------------------------------------------------------------------------------------------

    /** How bright it is where no lamp shines: outside, on an open dock, and in a room. */
    private static final float OUTSIDE = 0.5f, DOCKS = 0.39f, ROOMS = 0.235f;
    private static float ambient = OUTSIDE;
    private static long eased;

    /** Dims the Deep's even light near a station, so that what its lamps light stands out. */
    static void light(ClientLevel level, int block, Vector3f colours) {
        Known k = here();
        var camera = Minecraft.getInstance().gameRenderer.getMainCamera();
        if (k == null || !camera.isInitialized() || !Deep.is(level)) return;
        Vec3 p = camera.getPosition().subtract(k.at.getX(), k.at.getY(), k.at.getZ());
        HqPlan.Box r = HqPlan.STATION;
        double x = Math.max(0, Math.max(r.x0() - p.x, p.x - r.x1())), y = Math.max(0, Math.max(r.y0() - p.y, p.y - r.y1())), z = Math.max(0, Math.max(r.z0() - p.z, p.z - r.z1()));
        float near = (float) Mth.clamp(1 - Math.sqrt(x * x + y * y + z * z) / GLOOM, 0, 1);
        if (near <= 0) return;
        if (block == 0) ease(k, p);
        float shine = block / 15f, lamp = shine / (4 - 3 * shine);
        float a = Mth.lerp(1 - near, ambient, 0.8f), more = (1 - a) * lamp;
        Vector3f here = new Vector3f(a + more, a + more * 0.95f, a * 1.04f + more * 0.82f);
        colours.lerp(here, near);
    }

    private static void ease(Known k, Vec3 p) {
        float to = OUTSIDE;
        if (k.model.isDone()) {
            HqPlan plan = k.model.join().plan;
            if (plan.airAt(p.x, p.y, p.z)) to = plan.placeAt(p.x, p.y, p.z).orElse(null) == HqPlace.DOCK ? DOCKS : ROOMS;
        }
        long now = Util.getMillis();
        ambient += (to - ambient) * (float) (1 - Math.exp(-Math.min(1000, now - eased) / 400.0));
        eased = now;
    }
}
