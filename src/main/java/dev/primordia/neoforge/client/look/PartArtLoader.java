package dev.primordia.neoforge.client.look;

import com.mojang.blaze3d.platform.NativeImage;
import dev.primordia.core.look.ArtLookup;
import dev.primordia.core.look.GeoModel;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.PartArt;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Loads hand-built part art from resource packs: assets/&lt;ns&gt;/parts/&lt;part&gt;/geo.json with texture.png,
 * mask.png and an optional glow.png and anim.json beside it. The part id is &lt;ns&gt;:&lt;part&gt;. Reloads with F3+T.
 */
public final class PartArtLoader implements ResourceManagerReloadListener {
    public static final PartArtLoader INSTANCE = new PartArtLoader();
    private static final org.slf4j.Logger LOGGER = com.mojang.logging.LogUtils.getLogger();

    private volatile Map<String, PartArt> arts = Map.of();

    /**
     * Tier ids (spikes_back_2) use their own art when a pack has it, else the nearest lower tier's (tier IV has no
     * art of its own yet, so it wears tier III's), and the base part's art otherwise.
     */
    public ArtLookup lookup() {
        return dev.primordia.core.look.WeaponLook.artWith(id -> {
            PartArt own = arts.get(id);
            if (own != null) return Optional.of(own);
            String base = dev.primordia.core.part.PartTiers.baseOf(id);
            for (int t = dev.primordia.core.part.PartTiers.tierOf(id) - 1; t >= 1; t--) {
                PartArt lower = arts.get(dev.primordia.core.part.PartTiers.id(base, t));
                if (lower != null) return Optional.of(lower);
            }
            return Optional.empty();
        });
    }

    @Override
    public void onResourceManagerReload(ResourceManager manager) {
        Map<String, PartArt> out = new HashMap<>();
        var found = manager.listResources("parts", rl -> rl.getPath().endsWith("/geo.json"));
        for (var e : found.entrySet()) {
            ResourceLocation geoLoc = e.getKey();
            String path = geoLoc.getPath(); // parts/<part>/geo.json
            String dir = path.substring(0, path.length() - "geo.json".length());
            String part = dir.substring("parts/".length(), dir.length() - 1);
            try (InputStream in = e.getValue().open()) {
                GeoModel geo = GeoModel.parse(new String(in.readAllBytes(), StandardCharsets.UTF_8));
                Img tex = image(manager, ResourceLocation.fromNamespaceAndPath(geoLoc.getNamespace(), dir + "texture.png"));
                Img mask = image(manager, ResourceLocation.fromNamespaceAndPath(geoLoc.getNamespace(), dir + "mask.png"));
                Img glow = image(manager, ResourceLocation.fromNamespaceAndPath(geoLoc.getNamespace(), dir + "glow.png"));
                if (tex == null || mask == null) throw new IOException("texture.png and mask.png are required");
                String id = geoLoc.getNamespace() + ":" + part;
                var animRes = manager.getResource(ResourceLocation.fromNamespaceAndPath(geoLoc.getNamespace(), dir + "anim.json"));
                dev.primordia.core.look.PartAnim anim = dev.primordia.core.look.PartAnim.NONE;
                if (animRes.isPresent()) try (InputStream ain = animRes.get().open()) {
                    anim = dev.primordia.core.look.PartAnim.parse(new String(ain.readAllBytes(), StandardCharsets.UTF_8));
                }
                out.put(id, new PartArt(id, geo, tex, mask, glow, anim));
            } catch (Exception ex) {
                LOGGER.warn("Skipping part art {}: {}", geoLoc, ex.toString());
            }
        }
        arts = Map.copyOf(out);
        CreatureLooks.clear();
        LOGGER.info("Loaded art for {} parts", out.size());
    }

    static Img image(ResourceManager manager, ResourceLocation loc) throws IOException {
        var res = manager.getResource(loc);
        if (res.isEmpty()) return null;
        try (InputStream in = res.get().open(); NativeImage n = NativeImage.read(in)) {
            Img img = new Img(n.getWidth(), n.getHeight());
            for (int y = 0; y < n.getHeight(); y++) {
                for (int x = 0; x < n.getWidth(); x++) {
                    int abgr = n.getPixelRGBA(x, y); // NativeImage stores ABGR
                    int a = abgr >>> 24, b = (abgr >> 16) & 255, g = (abgr >> 8) & 255, r = abgr & 255;
                    img.set(x, y, (a << 24) | (r << 16) | (g << 8) | b);
                }
            }
            return img;
        }
    }
}
