package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.voyage.ShipEntity;
import dev.primordia.neoforge.voyage.Voyage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;

/** Voyage on the client: the ship's renderer, and the jump key it climbs with. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class ShipClient {
    private ShipClient() {}

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
        e.registerEntityRenderer(Voyage.SHIP.get(), ShipRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.voyage.Voids.CORSAIR.get(), ShipRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.voyage.EmpireShips.ALLY_SHIP.get(), ShipRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.voyage.ShipTools.SHOT.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.voyage.Voids.FOLD.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        ShipEntity.climbKey = () -> Minecraft.getInstance().options.keyJump.isDown();
        ShipEntity.noScreen = () -> Minecraft.getInstance().screen == null;
    }

    /** The server opened the galaxy map: the pilot reached the clouds. */
    public static void openChart(dev.primordia.neoforge.voyage.VoyagePayloads.Chart msg) {
        // An open map keeps its view and flies the ship to where it is now.
        if (Minecraft.getInstance().screen instanceof GalaxyMapScreen open) open.refresh(msg.chart());
        else Minecraft.getInstance().setScreen(new GalaxyMapScreen(msg.chart()));
    }

    /** The planets of the star the ship is at have been read: an open map shows them. */
    public static void scan(dev.primordia.neoforge.voyage.VoyagePayloads.Scan msg) {
        if (Minecraft.getInstance().screen instanceof GalaxyMapScreen map) map.scanned(msg.planets());
    }

    /** A planet made while the server runs opened or closed: the client's list of dimensions, which commands suggest from, follows. */
    public static void planetListed(dev.primordia.neoforge.worldgen.PlanetListed msg) {
        var connection = Minecraft.getInstance().getConnection();
        if (connection == null) return;
        var key = net.minecraft.resources.ResourceKey.create(net.minecraft.core.registries.Registries.DIMENSION, msg.dimension());
        if (msg.there()) connection.levels().add(key);
        else connection.levels().remove(key);
    }

    /** The server opened (or refreshed) the hail screen: the player used a Trade Post or its envoy, or hailed from the galaxy map. */
    public static void openEnvoy(dev.primordia.neoforge.voyage.VoyagePayloads.Envoy msg) {
        if (msg.screen().isEmpty()) return;
        if (Minecraft.getInstance().screen instanceof HailScreen open) open.refresh(msg.screen());
        else Minecraft.getInstance().setScreen(new HailScreen(msg.screen(), Minecraft.getInstance().screen instanceof GalaxyMapScreen map ? map : null));
    }

    /** The server opened the Ship Editor: the pilot used a pad with their ship parked on it. */
    public static void openEditor(dev.primordia.neoforge.voyage.VoyagePayloads.ShipEditor msg) {
        Minecraft.getInstance().setScreen(new ShipEditorScreen(msg));
    }

    /** The local player's species colour, which tints their ship's trim. */
    static int speciesPaint(net.minecraft.world.entity.player.Player owner) {
        if (owner != null) {
            var g = dev.primordia.neoforge.form.Forms.get(owner).genome();
            if (g.isPresent()) return g.get().paint().base() & 0xFFFFFF;
        }
        return 0x368CA0;
    }

    private static float meter;
    private static String hazard = "";

    private static dev.primordia.core.journal.PlanetPage planets = dev.primordia.core.journal.PlanetPage.NONE;

    /** The journal's Planets tab, sent just before the journal's pages. */
    public static dev.primordia.core.journal.PlanetPage planets() {
        return planets;
    }

    public static void planetPages(dev.primordia.neoforge.voyage.VoyagePayloads.PlanetPages msg) {
        planets = dev.primordia.neoforge.voyage.PlanetLife.read(msg.pages());
    }

    private static dev.primordia.core.journal.DeedPage deeds = dev.primordia.core.journal.DeedPage.NONE;

    /** The player's philosophy, rank and badges, for the journal's Deeds tab and the galaxy map. */
    public static dev.primordia.core.journal.DeedPage deeds() {
        return deeds;
    }

    public static void deedPage(dev.primordia.core.journal.DeedPage page) {
        deeds = page;
    }

    /** The server's exposure meter for this player, 0 to 1, and the hazard filling it. */
    public static void exposure(dev.primordia.neoforge.voyage.VoyagePayloads.Exposure msg) {
        meter = msg.meter();
        hazard = msg.hazard();
    }

    @SubscribeEvent
    public static void layers(net.neoforged.neoforge.client.event.RegisterGuiLayersEvent e) {
        e.registerAbove(net.neoforged.neoforge.client.gui.VanillaGuiLayers.AIR_LEVEL,
                ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "exposure"), ShipClient::drawExposure);
    }

    /**
     * The exposure meter, a row of pale bubbles above the hearts that pop as it fills, like holding your breath. Shown
     * only on a planet whose hazards reach you, or while it drains.
     */
    static void drawExposure(net.minecraft.client.gui.GuiGraphics g, net.minecraft.client.DeltaTracker dt) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.options.hideGui || mc.player.isSpectator() || (meter <= 0 && hazard.isEmpty())) return;
        int w = g.guiWidth(), h = g.guiHeight();
        int x = w / 2 - 91, y = h - 39 - 10 - (mc.player.getArmorValue() > 0 ? 10 : 0) - 2;
        int left = (int) Math.ceil((1 - meter) * 10);
        boolean flash = meter >= 0.95f && (mc.player.tickCount / 5) % 2 == 0;
        for (int i = 0; i < 10; i++) {
            int bx = x + i * 8;
            int rim = flash ? 0xFFFF6A5A : 0xFF2A3A4A;
            g.fill(bx + 1, y, bx + 7, y + 7, rim);
            if (i < left) {
                g.fill(bx + 2, y + 1, bx + 6, y + 6, hazardColour());
                g.fill(bx + 2, y + 1, bx + 3, y + 2, 0xFFFFFFFF);
            } else g.fill(bx + 2, y + 1, bx + 6, y + 6, 0xFF101820);
        }
        if (!hazard.isEmpty()) {
            String label = dev.primordia.neoforge.client.ui.Tidepool.tr("voyage.hazard." + hazard);
            g.drawString(mc.font, label, x + 82, y, 0xFFD8E4EE, true);
        }
    }

    private static int hazardColour() {
        return switch (hazard) {
            case "heat" -> 0xFFF0864A;
            case "cold" -> 0xFFBFE8F8;
            case "pressure" -> 0xFF5A96E8;
            case "dark" -> 0xFF9AD07A;
            default -> 0xFFDDEFFA;
        };
    }

    /**
     * Draws a ship from {@link ShipMesh}'s model and its own texture, the trim in the owner's species colour. It
     * banks into turns and noses up or down with its climb, like a plane, and flashes red when hit.
     */
    public static class ShipRenderer extends EntityRenderer<ShipEntity> {
        public ShipRenderer(EntityRendererProvider.Context ctx) {
            super(ctx);
            shadowRadius = 1.0f;
        }

        private static final java.util.Map<dev.primordia.core.voyage.Hull, java.util.List<ShipMesh.Face>> FACES =
                new java.util.EnumMap<>(dev.primordia.core.voyage.Hull.class);

        static java.util.List<ShipMesh.Face> faces(dev.primordia.core.voyage.Hull h) {
            return FACES.computeIfAbsent(h, ShipMesh::faces);
        }

        /** Each hull's own texture, painted by tools/ship-preview/paint.py. */
        static ResourceLocation texture(dev.primordia.core.voyage.Hull h) {
            return ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/entity/ship/" + h.id + ".png");
        }

        static float[] normal(char side) {
            return switch (side) {
                case 'u' -> new float[]{0, 1, 0};
                case 'd' -> new float[]{0, -1, 0};
                case 's' -> new float[]{0, 0, 1};
                case 'n' -> new float[]{0, 0, -1};
                case 'e' -> new float[]{1, 0, 0};
                default -> new float[]{-1, 0, 0};
            };
        }

        @Override
        public ResourceLocation getTextureLocation(ShipEntity s) {
            return texture(s.hull());
        }

        @Override
        public void render(ShipEntity s, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            pose.pushPose();
            float rot = Mth.rotLerp(partial, s.yRotO, s.getYRot());
            pose.mulPose(Axis.YP.rotationDegrees(-rot));
            var v = s.getDeltaMovement();
            double speed = Math.max(0.05, v.horizontalDistance());
            float pitch = (float) Math.toDegrees(Math.atan2(v.y, speed)) * 0.5f;
            float bank = Mth.clamp((s.getYRot() - s.yRotO) * 3f, -20f, 20f);
            pose.translate(0, 0.5, 0);
            pose.mulPose(Axis.XP.rotationDegrees(-pitch));
            pose.mulPose(Axis.ZP.rotationDegrees(bank));
            pose.translate(0, -0.5, 0);
            // Corsairs fly in raider red.
            int paint = s instanceof dev.primordia.neoforge.voyage.Voids.CorsairEntity ? 0xB02A22
                    : speciesPaint(s.owner() == null ? null : s.level().getPlayerByUUID(s.owner()));
            int overlay = OverlayTexture.pack(0, OverlayTexture.v(s.hurtTime > 0));
            draw(s.design(), pose, buffers, light, overlay, paint);
            pose.popPose();
            super.render(s, yaw, partial, pose, buffers, light);
        }

        /** The parts' own texture, painted by tools/ship-preview/paint.py: one for every hull. */
        static final ResourceLocation PARTS = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/entity/ship/parts.png");

        /** Draws a design: its hull from the hull's texture, then what is fitted to it from the parts texture. The
         * design's own paint wins over {@code paint}, the owner's species colour. */
        public static void draw(dev.primordia.core.voyage.ShipDesign d, PoseStack pose, MultiBufferSource buffers, int light, int overlay, int paint) {
            int trim = d.trimPaint() >= 0 ? d.trimPaint() : paint, plates = d.hullPaint() >= 0 ? d.hullPaint() : 0xFFFFFF;
            quads(buffers.getBuffer(RenderType.entityCutoutNoCull(texture(d.hull()))), pose, faces(d.hull()), ShipMesh.atlasHeight(d.hull()), light, overlay, trim, plates);
            java.util.List<ShipMesh.Face> parts = ShipMesh.partFaces(d);
            if (!parts.isEmpty()) quads(buffers.getBuffer(RenderType.entityCutoutNoCull(PARTS)), pose, parts, ShipMesh.partsHeight(), light, overlay, trim, plates);
        }

        static void quads(VertexConsumer vc, PoseStack pose, java.util.List<ShipMesh.Face> faces, float ah, int light, int overlay, int paint, int plates) {
            var last = pose.last();
            float aw = ShipMesh.ATLAS_W;
            for (ShipMesh.Face f : faces) {
                ShipMesh.Mat m = f.box().mat();
                int argb = 0xFF000000 | (m == ShipMesh.Mat.TRIM ? paint : m == ShipMesh.Mat.HULL ? plates : 0xFFFFFF);
                int lit = m.lit() ? LightTexture.FULL_BRIGHT : light;
                float[] n = normal(f.side());
                float[][] uv = {{f.u(), f.v()}, {f.u() + f.w(), f.v()}, {f.u() + f.w(), f.v() + f.h()}, {f.u(), f.v() + f.h()}};
                for (int k = 0; k < 4; k++) {
                    float[] c = f.corners()[k];
                    vc.addVertex(last, c[0] / 16f, c[1] / 16f, c[2] / 16f).setColor(argb).setUv(uv[k][0] / aw, uv[k][1] / ah)
                            .setOverlay(overlay).setLight(lit).setNormal(last, n[0], n[1], n[2]);
                }
            }
        }
    }
}
