package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;
import dev.primordia.core.arena.LairMapArt;
import dev.primordia.neoforge.MapMarkers;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.progress.ApexDesigns;
import dev.primordia.neoforge.progress.LairMaps;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MapItem;
import net.minecraft.world.level.saveddata.maps.MapDecoration;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.client.event.RenderItemInFrameEvent;
import org.joml.Matrix4f;
import org.slf4j.Logger;

import java.io.IOException;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/** Shows an apex lair map as its painted hide (docs/lair-maps.md), in the hand and in item frames. What is on it comes from {@link LairMapArt}. */
@EventBusSubscriber(modid = Primordia.MODID, value = Dist.CLIENT)
public final class LairMapPainter {
    private LairMapPainter() {}

    private static final Logger LOG = com.mojang.logging.LogUtils.getLogger();
    /** In a frame the whole hide, with all that is tied to it, fits on the one block. */
    private static final float FRAMED = (float) LairMapArt.LAND / LairMapArt.SIZE;
    private static final int KEPT = 16;

    private record Key(ApexDesigns.Lair land, MapId id) {}

    /** A map's picture, and the colours it was made from. */
    private record Painted(ResourceLocation texture, int colours) {}

    private static final Map<Key, Painted> PAINTED = new LinkedHashMap<>(16, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Key, Painted> eldest) {
            if (size() <= KEPT) return false;
            Minecraft.getInstance().getTextureManager().release(eldest.getValue().texture());
            return true;
        }
    };

    /** Which land's lair this map leads to, or null for any other map, and for one from before they were painted. */
    @javax.annotation.Nullable
    private static ApexDesigns.Lair land(ItemStack stack) {
        String name = stack.get(Primordia.LAIR_MAP.get());
        return name == null ? null : ApexDesigns.Lair.byName(name);
    }

    /** Which of its icons a map in the inventory has: none, or its land's (assets/minecraft/models/item/filled_map.json). */
    static void icons() {
        ItemProperties.register(Items.FILLED_MAP, ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "lair"), (stack, level, entity, seed) -> {
            ApexDesigns.Lair land = land(stack);
            return land == null ? 0 : (land.ordinal() + 1) / 100f;
        });
    }

    /** In the hand, in one or both: called with the hand's own place set, instead of Minecraft's paper. False if this is no lair map. */
    public static boolean inHand(PoseStack pose, MultiBufferSource buffers, int light, ItemStack stack) {
        ApexDesigns.Lair land = land(stack);
        ResourceLocation hide = land == null ? null : hide(stack, land);
        if (hide == null) return false;
        pose.mulPose(Axis.YP.rotationDegrees(180));
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        pose.scale(0.38f, 0.38f, 0.38f);
        pose.translate(-0.5f, -0.5f, 0);
        pose.scale(1f / 128, 1f / 128, 1f / 128);
        draw(pose, buffers, light, stack, hide, false);
        return true;
    }

    @SubscribeEvent
    public static void frame(RenderItemInFrameEvent e) {
        ApexDesigns.Lair land = land(e.getItemStack());
        ResourceLocation hide = land == null ? null : hide(e.getItemStack(), land);
        if (hide == null) return;
        e.setCanceled(true);
        PoseStack pose = e.getPoseStack();
        pose.pushPose();
        pose.mulPose(Axis.ZP.rotationDegrees(180));
        pose.scale(FRAMED / 128, FRAMED / 128, 1f / 128);
        pose.translate(-64, -64, -1);
        int light = e.getItemFrameEntity().getType() == EntityType.GLOW_ITEM_FRAME ? LightTexture.FULL_BRIGHT : e.getPackedLight();
        draw(pose, e.getMultiBufferSource(), light, e.getItemStack(), hide, true);
        pose.popPose();
    }

    private static void draw(PoseStack pose, MultiBufferSource buffers, int light, ItemStack stack, ResourceLocation hide, boolean framed) {
        float a = -LairMapArt.MARGIN, b = LairMapArt.SIZE - LairMapArt.MARGIN;
        quad(pose.last().pose(), buffers.getBuffer(RenderType.text(hide)), a, b, b, a, 0, 0, 0, 1, 1, light);
        MapItemSavedData data = MapItem.getSavedData(stack, Minecraft.getInstance().level);
        if (data == null) return;
        int n = 0;
        for (MapDecoration d : data.getDecorations()) {
            if (d.type().is(MapMarkers.TUSKED_SKULL.getKey()) || framed && !d.renderOnFrame()) continue; // the lair is painted on already
            TextureAtlasSprite s = Minecraft.getInstance().getMapDecorationTextures().get(d);
            pose.pushPose();
            pose.translate(d.x() / 2f + 64, d.y() / 2f + 64, -0.02f);
            pose.mulPose(Axis.ZP.rotationDegrees(d.rot() * 360 / 16f));
            pose.scale(4, 4, 3);
            pose.translate(-0.125f, 0.125f, 0);
            quad(pose.last().pose(), buffers.getBuffer(RenderType.text(s.atlasLocation())), -1, 1, 1, -1, n++ * -0.001f, s.getU0(), s.getV1(), s.getU1(), s.getV0(), light);
            pose.popPose();
        }
    }

    /** From ({@code x0}, {@code low}) to ({@code x1}, {@code high}): {@code low} is the side with the larger y, which gets {@code v1}. */
    private static void quad(Matrix4f at, VertexConsumer to, float x0, float low, float x1, float high, float z, float u0, float v0, float u1, float v1, int light) {
        to.addVertex(at, x0, low, z).setColor(-1).setUv(u0, v1).setLight(light);
        to.addVertex(at, x1, low, z).setColor(-1).setUv(u1, v1).setLight(light);
        to.addVertex(at, x1, high, z).setColor(-1).setUv(u1, v0).setLight(light);
        to.addVertex(at, x0, high, z).setColor(-1).setUv(u0, v0).setLight(light);
    }

    // ---- its picture ---------------------------------------------------------------------------------------------

    /** The painted hide, made when it is first seen and again if its map changes; null while its map is still on its way. */
    @javax.annotation.Nullable
    private static ResourceLocation hide(ItemStack stack, ApexDesigns.Lair land) {
        MapId id = stack.get(DataComponents.MAP_ID);
        MapItemSavedData data = MapItem.getSavedData(stack, Minecraft.getInstance().level);
        if (id == null || data == null) return null;
        Key key = new Key(land, id);
        int colours = Arrays.hashCode(data.colors);
        Painted had = PAINTED.get(key);
        if (had != null && had.colours() == colours) return had.texture();
        LairMapArt.Ground[] ground = LairMaps.ground(data);
        if (ground == null) return null;
        String name = land.name().toLowerCase(Locale.ROOT);
        int[] art = art(name);
        if (art == null) return null;
        int[] drawn = LairMapArt.compose(art, ground, colours);
        NativeImage image = new NativeImage(LairMapArt.SIZE, LairMapArt.SIZE, false);
        for (int i = 0; i < drawn.length; i++) image.setPixelRGBA(i % LairMapArt.SIZE, i / LairMapArt.SIZE, FastColor.ABGR32.fromArgb32(drawn[i]));
        ResourceLocation at = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "lair_map/" + name + "_" + id.id());
        Minecraft.getInstance().getTextureManager().register(at, new DynamicTexture(image)); // lets go of the one it had
        PAINTED.put(key, new Painted(at, colours));
        return at;
    }

    @javax.annotation.Nullable
    private static int[] art(String land) {
        ResourceLocation at = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "textures/map/lair/" + land + ".png");
        try (var in = Minecraft.getInstance().getResourceManager().open(at); NativeImage i = NativeImage.read(in)) {
            if (i.getWidth() != LairMapArt.WIDE || i.getHeight() != LairMapArt.HIGH) throw new IOException("it is " + i.getWidth() + " by " + i.getHeight());
            int[] out = i.getPixelsRGBA();
            for (int k = 0; k < out.length; k++) out[k] = FastColor.ARGB32.color(FastColor.ABGR32.alpha(out[k]), FastColor.ABGR32.red(out[k]), FastColor.ABGR32.green(out[k]), FastColor.ABGR32.blue(out[k]));
            return out;
        } catch (IOException e) {
            LOG.warn("No picture for the lair map of {}", at, e);
            return null;
        }
    }

    /** Another resource pack may draw them otherwise. */
    @SubscribeEvent
    public static void reload(RegisterClientReloadListenersEvent e) {
        e.registerReloadListener((net.minecraft.server.packs.resources.ResourceManagerReloadListener) m -> {
            PAINTED.values().forEach(p -> Minecraft.getInstance().getTextureManager().release(p.texture()));
            PAINTED.clear();
        });
    }
}
