package dev.primordia.neoforge.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.voyage.ShipMesh;
import dev.primordia.core.voyage.ship.ModuleSkin;
import dev.primordia.core.voyage.ship.ShipAnim;
import dev.primordia.core.voyage.ship.ShipLayout;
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
        e.registerEntityRenderer(dev.primordia.neoforge.voyage.Voids.EMPIRE_SHIP.get(), ShipRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.voyage.Hulks.HULK.get(), ShipRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.voyage.Hunts.DRIFTER.get(), ShipRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.voyage.EmpireShips.ALLY_SHIP.get(), ShipRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.voyage.VisitorShips.VISITOR_SHIP.get(), ShipRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.voyage.ShipTools.SHOT.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.voyage.HqFights.GUN.get(), net.minecraft.client.renderer.entity.NoopRenderer::new); // the station's model draws it
        e.registerEntityRenderer(dev.primordia.neoforge.voyage.Perch.PERCH.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
        e.registerEntityRenderer(dev.primordia.neoforge.voyage.Voids.FOLD.get(), net.minecraft.client.renderer.entity.NoopRenderer::new);
    }

    @SubscribeEvent
    public static void setup(FMLClientSetupEvent e) {
        ShipEntity.climbKey = () -> Minecraft.getInstance().options.keyJump.isDown();
        ShipEntity.sinkKey = () -> Minecraft.getInstance().options.keySprint.isDown();
        ShipEntity.helm = HelmClient.HELM;
        ShipEntity.noScreen = () -> Minecraft.getInstance().screen == null;
    }

    /** The server opened the galaxy map: the pilot reached the clouds. */
    public static void openChart(dev.primordia.neoforge.voyage.VoyagePayloads.Chart msg) {
        // An open map keeps its view and flies the ship to where it is now.
        if (Minecraft.getInstance().screen instanceof GalaxyMapScreen open) open.refresh(msg.chart());
        else Minecraft.getInstance().setScreen(msg.chart().contains("Table") ? new ChartTableScreen(msg.chart()) : new GalaxyMapScreen(msg.chart()));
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

    /** An empire that is calling this pilot. */
    public record Caller(String empire, String name, int colour, String kind) {}

    private static java.util.List<Caller> callers = java.util.List.of();

    /** The calls that wait, most pressing first. */
    public static java.util.List<Caller> callers() {
        return callers;
    }

    /** The server's list of the calls that wait: a new one rings once. */
    public static void calls(dev.primordia.neoforge.voyage.VoyagePayloads.Calls msg) {
        java.util.List<Caller> next = new java.util.ArrayList<>();
        for (net.minecraft.nbt.Tag t : msg.calls().getList("Calls", net.minecraft.nbt.Tag.TAG_COMPOUND)) {
            net.minecraft.nbt.CompoundTag c = (net.minecraft.nbt.CompoundTag) t;
            next.add(new Caller(c.getString("Empire"), c.getString("Name"), c.getInt("Colour"), c.getString("Kind")));
        }
        next.sort(java.util.Comparator.comparingInt((Caller c) -> dev.primordia.core.voyage.talk.Calls.Kind.byId(c.kind()).map(k -> k.weight).orElse(0)).reversed());
        boolean rings = next.stream().anyMatch(c -> !callers.contains(c));
        callers = java.util.List.copyOf(next);
        var player = Minecraft.getInstance().player;
        if (rings && player != null) player.playNotifySound(dev.primordia.neoforge.sound.PrimordiaSounds.INSTINCT_CHIME.get(), net.minecraft.sounds.SoundSource.PLAYERS, 0.7f, 0.8f);
    }

    /** Answers the most pressing call, if one waits. */
    public static boolean answerCall() {
        if (callers.isEmpty()) return false;
        net.neoforged.neoforge.network.PacketDistributor.sendToServer(new dev.primordia.neoforge.voyage.VoyagePayloads.EnvoyAct(HailScreen.callPlace(callers.get(0).empire()), "answer", ""));
        return true;
    }

    /** The server opened (or refreshed) the hail screen: the player used a Trade Post or its envoy, or hailed from the galaxy map. */
    public static void openEnvoy(dev.primordia.neoforge.voyage.VoyagePayloads.Envoy msg) {
        if (msg.screen().isEmpty()) return;
        boolean whole = msg.screen().contains("Planet");
        if (whole && Minecraft.getInstance().screen instanceof HailScreen open) open.refresh(msg.screen());
        // The Gloam are asked for war or peace, unless they were the ones to call.
        else if (msg.screen().contains("Gloam") && !msg.screen().getCompound("Talk").getBoolean("Remote")) WarPeaceScreen.open(msg.screen());
        else Minecraft.getInstance().setScreen(new HailScreen(msg.screen(), Minecraft.getInstance().screen instanceof GalaxyMapScreen map ? map : null));
    }

    /** Who crews the ship they are in: an open screen shows the change. */
    public static void shipmates(dev.primordia.neoforge.voyage.VoyagePayloads.Shipmates msg) {
        if (Minecraft.getInstance().screen instanceof ShipmatesScreen open) open.refresh(msg.tag());
        else if (msg.tag().contains("Rooms")) Minecraft.getInstance().setScreen(new ShipmatesScreen(msg.tag())); // else it answers a screen that has closed
    }

    /** The ship's stove: a screen opens, or an open one hears what was cooked. */
    public static void kitchen(dev.primordia.neoforge.voyage.VoyagePayloads.Kitchen msg) {
        if (msg.tag().getBoolean("Open")) Minecraft.getInstance().setScreen(new GalleyScreen(msg.tag()));
        else if (Minecraft.getInstance().screen instanceof GalleyScreen open) open.refresh(msg.tag());
    }

    /** The Lab's bench: a screen opens, or an open one hears how the study goes. */
    public static void study(dev.primordia.neoforge.voyage.VoyagePayloads.Study msg) {
        if (msg.tag().getBoolean("Open")) Minecraft.getInstance().setScreen(new StudyScreen(msg.tag()));
        else if (Minecraft.getInstance().screen instanceof StudyScreen open) open.refresh(msg.tag());
    }

    /** The Ship Display's full view. */
    public static void status(dev.primordia.neoforge.voyage.VoyagePayloads.ShipStatus msg) {
        Minecraft.getInstance().setScreen(new ShipStatusScreen(msg.tag()));
    }

    /** The Greenhouse's beds: a screen opens, or an open one hears what grows. */
    public static void grow(dev.primordia.neoforge.voyage.VoyagePayloads.Grow msg) {
        if (msg.tag().getBoolean("Open")) Minecraft.getInstance().setScreen(new GrowScreen(msg.tag()));
        else if (Minecraft.getInstance().screen instanceof GrowScreen open) open.refresh(msg.tag());
    }

    /** The pilot used a pad with their ship parked on it, or something there changed: the dock opens, or the Shipyard on what it is to work on. */
    public static void openEditor(dev.primordia.neoforge.voyage.VoyagePayloads.ShipEditor msg) {
        var open = Minecraft.getInstance().screen;
        if (open instanceof ShipCrewScreen crew) {
            crew.refresh(msg);
            return;
        }
        if (open instanceof DockScreen dock && dock.at(msg.pos())) {
            dock.refresh(msg);
            return;
        }
        // The pad shows the ships first. A plan to work on, and a first ship, go straight to the Shipyard.
        if (!(open instanceof ShipEditorScreen) && !msg.yard().getBoolean("Straight") && !msg.yard().getBoolean("None")) {
            Minecraft.getInstance().setScreen(new DockScreen(msg));
            return;
        }
        ShipBuilderScreen next = new ShipBuilderScreen(msg);
        if (open instanceof ShipEditorScreen old) next.like(old); // brought up to date
        Minecraft.getInstance().setScreen(next);
    }

    /** Plates were laid from the Shipyard: its flight check hears of it. */
    public static void deck(dev.primordia.neoforge.voyage.VoyagePayloads.DeckNow msg) {
        if (Minecraft.getInstance().screen instanceof ShipEditorScreen s) s.deck(msg.deck());
    }

    /** A hulk is alongside: what can be done with it. */
    public static void hulk(dev.primordia.neoforge.voyage.VoyagePayloads.Hulk msg) {
        var mc = Minecraft.getInstance();
        if (mc.screen == null || mc.screen instanceof HulkScreen) mc.setScreen(new HulkScreen(msg));
    }

    /** How far the dry dock has got: the pad opened its screen, or an open one is brought up to date. */
    public static void dock(dev.primordia.neoforge.voyage.VoyagePayloads.Dock msg) {
        var mc = Minecraft.getInstance();
        boolean there = mc.screen instanceof DockScreen s && s.about(msg);
        if (msg.steps() == 0) {
            if (there) mc.setScreen(null);
        } else if (there) ((DockScreen) mc.screen).show(msg);
        else if (msg.open()) mc.setScreen(new DockScreen(msg));
    }

    /** The local player's species colour, which tints their ship's trim. */
    static int speciesPaint(net.minecraft.world.entity.player.Player owner) {
        return dev.primordia.neoforge.voyage.Outlook.speciesPaint(owner);
    }

    private static dev.primordia.core.journal.PlanetPage planets = dev.primordia.core.journal.PlanetPage.NONE;

    /** The journal's Planets tab, sent just before the journal's pages. */
    public static dev.primordia.core.journal.PlanetPage planets() {
        return planets;
    }

    /** The Kiln's forge speaks. */
    public static void kilnScene(dev.primordia.neoforge.voyage.VoyagePayloads.KilnScene msg) {
        dev.primordia.neoforge.client.moment.VoyageMoment.then(() -> net.minecraft.client.Minecraft.getInstance().setScreen(new KilnSceneScreen(msg.scene())));
    }

    private static java.util.Map<String, String> relics = java.util.Map.of();

    /** The team's relics, by id, with where each was found: for the journal's Relics tab. */
    public static java.util.Map<String, String> relics() {
        return relics;
    }

    public static void planetPages(dev.primordia.neoforge.voyage.VoyagePayloads.PlanetPages msg) {
        planets = dev.primordia.neoforge.voyage.PlanetLife.read(msg.pages());
        java.util.Map<String, String> r = new java.util.LinkedHashMap<>();
        var t = msg.pages().getCompound("Relics");
        for (String k : t.getAllKeys()) r.put(k, t.getString(k));
        relics = r;
    }

    private static dev.primordia.core.journal.DeedPage deeds = dev.primordia.core.journal.DeedPage.NONE;

    /** The player's philosophy, rank and badges, for the journal's Deeds tab and the galaxy map. */
    public static dev.primordia.core.journal.DeedPage deeds() {
        return deeds;
    }

    public static void deedPage(dev.primordia.core.journal.DeedPage page) {
        deeds = page;
    }

    /**
     * Draws a ship from {@link ShipMesh}'s model of its modules, the trim in the owner's species colour. It
     * banks into turns and noses up or down with its climb, like a plane. Hits show as {@link HurtLooks} has them.
     */
    public static class ShipRenderer extends EntityRenderer<ShipEntity> {
        public ShipRenderer(EntityRendererProvider.Context ctx) {
            super(ctx);
            shadowRadius = 1.0f;
        }

        @Override
        public boolean shouldRender(ShipEntity s, net.minecraft.client.renderer.culling.Frustum frustum, double x, double y, double z) {
            return !YardView.hides(s) && super.shouldRender(s, frustum, x, y, z);
        }

        @Override
        protected float getShadowRadius(ShipEntity s) {
            return s.getBbWidth() / 2;
        }

        private static final ResourceLocation MODULES = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "ship_modules");
        /** The {@link ModuleSkin} on the graphics card, or none yet. */
        private static int painted = -1;

        /** The modules' texture, painted when it is first needed and again when the modules are loaded again. Render thread only. */
        static ResourceLocation modules() {
            ModuleSkin skin = ModuleSkin.current();
            if (painted != skin.version) {
                var image = new com.mojang.blaze3d.platform.NativeImage(ModuleSkin.WIDTH, skin.height, false);
                int[] argb = skin.paint();
                for (int y = 0; y < skin.height; y++) for (int x = 0; x < ModuleSkin.WIDTH; x++)
                    image.setPixelRGBA(x, y, net.minecraft.util.FastColor.ABGR32.fromArgb32(argb[y * ModuleSkin.WIDTH + x]));
                Minecraft.getInstance().getTextureManager().register(MODULES, new net.minecraft.client.renderer.texture.DynamicTexture(image));
                painted = skin.version;
            }
            return MODULES;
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
            return modules();
        }

        @Override
        public void render(ShipEntity s, float yaw, float partial, PoseStack pose, MultiBufferSource buffers, int light) {
            pose.pushPose();
            pose.translate(0, dev.primordia.neoforge.client.moment.VoyageMoment.lift(s, partial), 0);
            HelmClient.lie(pose, s, partial);
            now = s.anim.at(partial);
            if (now.dip > 0) pose.translate(0, -now.dip, 0);
            float shake = ShipFeel.shake(s, partial);
            if (shake > 0) {
                double t = s.tickCount + partial;
                pose.translate(Math.sin(t * 2.7) * shake * 0.04, Math.sin(t * 3.9 + 1) * shake * 0.05, 0);
            }
            // Corsairs fly in raider red.
            int paint = s.getType() == dev.primordia.neoforge.voyage.Voids.CORSAIR.get() ? dev.primordia.neoforge.voyage.Outlook.CORSAIR_PAINT
                    : speciesPaint(s.owner() == null ? null : s.level().getPlayerByUUID(s.owner()));
            int overlay = OverlayTexture.NO_OVERLAY;
            boolean whole = s.work() == null;
            if (whole) glowLevel = s.wear.lamps(partial);
            // With a shader pack on: its lamps glow, and each part of its hull has the light of where it is.
            boolean pack = dev.primordia.neoforge.client.ground.ShaderPack.on() && DoorView.litBy() == 0;
            glowing = pack && !dev.primordia.neoforge.client.ground.ShaderPack.shadowPass();
            // The ship being built in a dark yard is lit as in the Shipyard, whatever the hour.
            int lit = WalkClient.lit(s) ? LightTexture.FULL_BRIGHT : light;
            if (HelmClient.inside(s)) ShipCockpit.draw(s, Minecraft.getInstance().getCameraEntity(), partial, pose, buffers, lit, overlay, paint);
            else if (s.work() == null) {
                if (pack && lit == light) round = HullLight.of(s, s.laid().faces(), pose, light);
                draw(s.laid(), s.design(), pose, buffers, lit, overlay, paint, s.gear(partial), s.ramp(partial));
                round = null;
                WalkClient.drawPlan(s, pose, buffers);
            }
            else DryDockArm.draw(s, partial, pose, buffers, light, overlay, paint);
            now = ShipAnim.Moment.STILL;
            glowLevel = 1;
            glowing = false;
            if (whole) HurtLooks.draw(s, HelmClient.inside(s) ? ShipCockpit.drawn(s) : s.laid(), partial, pose, buffers);
            pose.popPose();
            // One of the two draws the sleeve between them; a ship that is boarded isn't docked itself, so its boarders' does.
            if (s.docked() != 0 && s.docked() != s.getId() && s.level().getEntity(s.docked()) instanceof ShipEntity other && (other.docked() != s.getId() || s.docked() > s.getId()))
                s.collar().ifPresent(a -> other.joint().ifPresent(b -> {
                    pose.pushPose();
                    var at = s.getPosition(partial);
                    pose.translate(-at.x, -at.y, -at.z);
                    gangway(pose, buffers, a[0], b[0], 0.9f, light, overlay);
                    pose.popPose();
                }));
            // At a berth it reaches from the collar to the doorway in the wall, as wide as that.
            if (s.docked() == s.getId() && s.sleeve() > 0) s.collar().ifPresent(a -> {
                pose.pushPose();
                var at = s.getPosition(partial);
                pose.translate(-at.x, -at.y, -at.z);
                gangway(pose, buffers, a[0], a[0].add(a[1].subtract(a[0]).normalize().scale(s.sleeve())), 1.3f, light, overlay);
                pose.popPose();
            });
            super.render(s, yaw, partial, pose, buffers, light);
        }

        private static final ResourceLocation TUBE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/block/ship_wall.png"),
                RING = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/block/ship_console_side.png");

        /** The tube two docked ships' crews cross by, from collar to collar, with a ring every two blocks. */
        static void gangway(PoseStack pose, MultiBufferSource buffers, net.minecraft.world.phys.Vec3 a, net.minecraft.world.phys.Vec3 b, float r, int light, int overlay) {
            var d = b.subtract(a);
            float len = (float) d.length();
            if (len < 0.05f) return;
            pose.pushPose();
            pose.translate(a.x, a.y, a.z);
            pose.mulPose(Axis.YP.rotation((float) Math.atan2(d.x, d.z)));
            pose.mulPose(Axis.XP.rotation((float) -Math.atan2(d.y, d.horizontalDistance())));
            pipe(buffers.getBuffer(RenderType.entityCutoutNoCull(TUBE)), pose, r, 0, len, light, overlay);
            VertexConsumer rings = buffers.getBuffer(RenderType.entityCutoutNoCull(RING));
            int n = Math.max(1, Math.round(len / 2));
            for (int i = 0; i <= n; i++) {
                float z = i * len / n;
                pipe(rings, pose, r + 0.1f, Math.max(0, z - 0.12f), Math.min(len, z + 0.12f), light, overlay);
            }
            pose.popPose();
        }

        /** Four sides of a square pipe along z, {@code r} blocks from its middle. */
        private static void pipe(VertexConsumer vc, PoseStack pose, float r, float z0, float z1, int light, int overlay) {
            var last = pose.last();
            float[][] round = {{-r, r}, {r, r}, {r, -r}, {-r, -r}, {-r, r}}, out = {{0, 1}, {1, 0}, {0, -1}, {-1, 0}};
            for (int i = 0; i < 4; i++) {
                float[] p = round[i], q = round[i + 1], n = out[i];
                float[][] at = {{p[0], p[1], z0, 0}, {q[0], q[1], z0, 1}, {q[0], q[1], z1, 1}, {p[0], p[1], z1, 0}};
                for (float[] c : at) vc.addVertex(last, c[0], c[1], c[2]).setColor(0xFFFFFFFF).setUv(c[3], c[2]).setOverlay(overlay).setLight(light).setNormal(last, n[0], n[1], 0);
            }
        }

        /** The belt tools' own texture, painted by tools/ship-preview/paint.py. */
        static final ResourceLocation PARTS = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/entity/ship/parts.png");

        /** Draws a ship: its modules, then the tools on its mounts. The ship's own paint wins over {@code paint}, the
         * owner's species colour. */
        public static void draw(ShipLayout l, PoseStack pose, MultiBufferSource buffers, int light, int overlay, int paint) {
            draw(l, pose, buffers, light, overlay, paint, 0, 0);
        }

        /** As above, with the landing gear and the ramp part of the way up, 0 to 1. */
        /** As {@link #draw}, to be drawn see-through. */
        static void faint(ShipLayout l, PoseStack pose, MultiBufferSource buffers, int paint) {
            quads(buffers.getBuffer(RenderType.entityTranslucentCull(modules())), pose, ShipMesh.model(l).faces(), ModuleSkin.current().sheet(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    Coats.of(l, paint), 0, 0, 0xFF, tall(l));
        }

        /** How bright engine glow is drawn, 0 to 1: the Shipyard's Test button lights the engines up from dark. Render thread only. */
        static float glowLevel = 1;

        /** As {@link #draw}, see-through and in one colour: Walk mode's planned modules, blue for what is added and red for what comes off. */
        static void ghost(ShipMesh.Model m, PoseStack pose, MultiBufferSource buffers, int rgb, int alpha) {
            quads(buffers.getBuffer(RenderType.entityTranslucentCull(modules())), pose, m.faces(), ModuleSkin.current().sheet(), LightTexture.FULL_BRIGHT, OverlayTexture.NO_OVERLAY,
                    Coats.flat(rgb), 0, 0, alpha, 1);
        }

        /**
         * What each face is painted: the ship's plates, trim and glow, and the sections painted their own way by cell.
         * Trim left alone takes the owner's colour, plates their own metal's, and glow as the module file has it. Below nought is
         * no coat.
         */
        record Coats(int plates, int trim, int glow, java.util.Map<Integer, int[]> cells, boolean flat) {
            static final Coats NONE = new Coats(-1, -1, 0xFFFFFF, java.util.Map.of(), false);

            static Coats of(ShipLayout l, int paint) {
                int plates = l.hullPaint(), trim = l.trimPaint() >= 0 ? l.trimPaint() : paint == 0xFFFFFF ? -1 : paint, glow = l.glowPaint() >= 0 ? l.glowPaint() : 0xFFFFFF;
                if (l.coats().isEmpty()) return new Coats(plates, trim, glow, java.util.Map.of(), false);
                java.util.Map<Integer, int[]> cells = new java.util.HashMap<>();
                for (ShipLayout.Coat c : l.coats())
                    cells.put(ShipMesh.cellKey(c.x(), c.y(), c.z()), new int[]{c.plates() >= 0 ? c.plates() : plates, c.trim() >= 0 ? c.trim() : trim, c.glow() >= 0 ? c.glow() : glow});
                return new Coats(plates, trim, glow, cells, false);
            }

            /** Everything one colour. */
            static Coats flat(int rgb) {
                return new Coats(rgb, rgb, rgb, java.util.Map.of(), true);
            }

            /** The colour a face of this box in this cell is tinted: its coat's, or its own metal's where it has none. */
            int tint(ShipMesh.Box b, int cell) {
                if (flat) return plates;
                if (b.mat() == ShipMesh.Mat.GLOW && glowLevel < 1) return dim(tint0(b, cell), glowLevel);
                return tint0(b, cell);
            }

            private static int dim(int rgb, float k) {
                return (int) ((rgb >> 16 & 255) * k) << 16 | (int) ((rgb >> 8 & 255) * k) << 8 | (int) ((rgb & 255) * k);
            }

            private int tint0(ShipMesh.Box b, int cell) {
                int[] own = cell < 0 ? null : cells.get(cell);
                return switch (b.mat()) {
                    case HULL -> b.tone(own != null ? own[0] : plates);
                    case TRIM, CLOTH -> b.tone(own != null ? own[1] : trim);
                    case GLOW -> own != null ? own[2] : glow;
                    default -> 0xFFFFFF;
                };
            }
        }

        public static void draw(ShipLayout l, PoseStack pose, MultiBufferSource buffers, int light, int overlay, int paint, float gear, float ramp) {
            draw(ShipMesh.model(l), l, pose, buffers, light, overlay, paint, gear, ramp);
        }

        /** Whether a ship's lamps are to be given to the shader pack as things that shine, and the light round the ship being drawn, or null. Render thread only. */
        private static boolean glowing;
        private static HullLight.Round round;
        /** The faces of a model that shine. */
        private static final java.util.Map<ShipMesh.Model, java.util.List<ShipMesh.Face>> LAMPS = new com.google.common.collect.MapMaker().weakKeys().makeMap();

        /** As above, with a model that isn't all of the ship. */
        static void draw(ShipMesh.Model m, ShipLayout l, PoseStack pose, MultiBufferSource buffers, int light, int overlay, int paint, float gear, float ramp) {
            Coats coats = Coats.of(l, paint);
            if (!m.faces().isEmpty()) quads(buffers.getBuffer(RenderType.entityCutoutNoCull(modules())), pose, m.faces(), ModuleSkin.current().sheet(), light, overlay, coats, gear, ramp, 0xFF, tall(l));
            // Once more as a spider's eyes are drawn: that is how packs know what shines.
            if (glowing) {
                java.util.List<ShipMesh.Face> lamps = LAMPS.computeIfAbsent(m, k -> k.faces().stream().filter(f -> f.box().mat().lit() && f.box().mat() != ShipMesh.Mat.FLAME).toList());
                if (!lamps.isEmpty()) quads(buffers.getBuffer(RenderType.eyes(modules())), pose, lamps, ModuleSkin.current().sheet(), light, overlay, coats, gear, ramp, 0xFF, tall(l));
            }
            if (!m.tools().isEmpty()) quads(buffers.getBuffer(RenderType.entityCutoutNoCull(PARTS)), pose, m.tools(), ShipMesh.partsSheet(), light, overlay, coats, 0, 0, 0xFF, tall(l));
        }

        private static final ResourceLocation PLAIN = ResourceLocation.withDefaultNamespace("textures/misc/white.png");

        /**
         * A ship in a staged moment ({@code client.moment}): in flight, its gear and ramp up and no weapons on its mounts. All
         * its lights are one colour, and come on from amidships to its ends.
         *
         * @param reveal how far along the ship the lights are on, 0 to 1; a little over 1 for all of them
         */
        public static void staged(ShipLayout l, PoseStack pose, MultiBufferSource buffers, int light, float[] glow, float reveal) {
            ShipMesh.Model m = ShipMesh.model(l);
            java.util.List<ShipMesh.Face> plain = new java.util.ArrayList<>(), lamps = new java.util.ArrayList<>();
            for (ShipMesh.Face f : m.faces()) (f.box().mat().lit() ? lamps : plain).add(f);
            quads(buffers.getBuffer(RenderType.entityCutoutNoCull(modules())), pose, plain, ModuleSkin.current().sheet(), light, OverlayTexture.NO_OVERLAY, Coats.of(l, 0xFFFFFF), 1, 1, 0xFF, tall(l));
            VertexConsumer vc = buffers.getBuffer(RenderType.entityCutoutNoCull(PLAIN));
            var last = pose.last();
            for (ShipMesh.Face f : lamps) {
                if (f.box().mat() == ShipMesh.Mat.FLAME) continue;
                float[] n = normal(f.side());
                float along = Math.abs((f.corners()[0][2] + f.corners()[2][2]) / 32f) / (float) m.frame().hl(), on = 0.10f + 0.90f * Math.max(0, Math.min(1, (reveal - along) * 8));
                for (float[] c : f.corners()) vc.addVertex(last, c[0] / 16f, c[1] / 16f, c[2] / 16f).setColor(glow[0] * on, glow[1] * on, glow[2] * on, 1).setUv(0.5f, 0.5f)
                        .setOverlay(OverlayTexture.NO_OVERLAY).setLight(LightTexture.FULL_BRIGHT).setNormal(last, n[0], n[1], n[2]);
            }
        }

        /** How much higher it is drawn than its cells are. */
        private static float tall(ShipLayout l) {
            return l.vehicle() ? ShipLayout.VEHICLE_TALL : 1;
        }

        /** Paint and plates are the trim's and the hull's colours, below nought for none. */
        static void quads(VertexConsumer vc, PoseStack pose, java.util.List<ShipMesh.Face> faces, ShipMesh.Sheet sheet, int light, int overlay, int paint, int plates, float tall) {
            quads(vc, pose, faces, sheet, light, overlay, new Coats(plates, paint, 0xFFFFFF, java.util.Map.of(), false), 0, 0, 0xFF, tall);
        }

        /** What the ship being drawn is doing: its flames, vanes and lamps follow it. Still for anything not flying. Render thread only. */
        static ShipAnim.Moment now = ShipAnim.Moment.STILL;
        /** How far some of its parts are drawn over their places, by cell, in blocks, and the pixels of the model to one: a vehicle's wheels on rough ground. Render thread only. */
        static java.util.Map<Integer, Float> lifts = java.util.Map.of();
        static float lifted;

        private static void quads(VertexConsumer vc, PoseStack pose, java.util.List<ShipMesh.Face> faces, ShipMesh.Sheet sheet, int light, int overlay, Coats coats, float gear, float ramp, int alpha, float tall) {
            var last = pose.last();
            float aw = sheet.w(), ah = sheet.h();
            ShipAnim.Moment at = now;
            java.util.List<ShipMesh.Face> flames = null;
            float[] c = new float[3], n = new float[3];
            int[] each = round != null && round.faces() == faces ? round.light() : null;
            int i = -1;
            for (ShipMesh.Face f : faces) {
                i++;
                ShipMesh.Mat m = f.box().mat();
                java.util.List<ShipAnim.Motion> moving = f.motions();
                if (m == ShipMesh.Mat.FLAME) {
                    // Burnt on their own, see-through and adding light, once the opaque hull is drawn.
                    if (!at.isStill() && !at.gone(moving) && ShipFeel.flames()) {
                        if (flames == null) flames = new java.util.ArrayList<>();
                        flames.add(f);
                    }
                    continue;
                }
                int rgb = coats.tint(f.box(), f.cell());
                if (m.lit() && !moving.isEmpty()) rgb = dim(rgb, at.bright(moving));
                int argb = alpha << 24 | rgb;
                ShipMesh.Moves moves = f.box().moves();
                float up = moves == ShipMesh.Moves.STILL || ShipMesh.hinged(f.box()) ? 0 : ShipMesh.folded(moves) * (moves == ShipMesh.Moves.GEAR ? gear : ramp);
                if (!lifts.isEmpty()) up += lifts.getOrDefault(f.cell(), 0f) * lifted;
                int lit = m.lit() ? LightTexture.FULL_BRIGHT : light;
                System.arraycopy(normal(f.side()), 0, n, 0, 3);
                if (!moving.isEmpty()) {
                    at.turn(moving, n);
                    n[1] *= tall; // which the pose takes off again
                }
                float[][] uv = {{f.u(), f.v()}, {f.u() + f.w(), f.v()}, {f.u() + f.w(), f.v() + f.h()}, {f.u(), f.v() + f.h()}};
                for (int k = 0; k < 4; k++) {
                    System.arraycopy(f.corners()[k], 0, c, 0, 3);
                    if (!moving.isEmpty()) at.place(moving, c, tall);
                    vc.addVertex(last, c[0] / 16f, (c[1] + up) / 16f, c[2] / 16f).setColor(f.open() == null ? argb : alpha << 24 | Coats.dim(rgb, f.open()[k])).setUv(uv[k][0] / aw, uv[k][1] / ah)
                            .setOverlay(overlay).setLight(each == null || m.lit() ? lit : each[i * 4 + k]).setNormal(last, n[0], n[1], n[2]);
                }
            }
            if (flames != null && Minecraft.getInstance().renderBuffers() != null) ShipPlumes.draw(flames, at, last.pose());
        }

        /** A colour at this share of its brightness, never quite out: an unlit lamp still shows its glass. */
        private static int dim(int rgb, float k) {
            float m = 0.18f + 0.82f * Math.max(0, Math.min(1, k));
            return (int) ((rgb >> 16 & 255) * m) << 16 | (int) ((rgb >> 8 & 255) * m) << 8 | (int) ((rgb & 255) * m);
        }
    }
}
