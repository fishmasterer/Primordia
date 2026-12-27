package dev.primordia.neoforge.client.look;

import com.mojang.blaze3d.platform.NativeImage;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.TroopBody;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Builds each genome's {@link CreatureLook} once and keeps its atlas (and glow layer) uploaded as textures.
 * Keyed by the genome itself (a record, so equal designs share one entry) and how old a troop is drawn; the least recently drawn are
 * released past {@link #MAX}.
 */
public final class CreatureLooks {
    /** What bodies are drawn with: every part, and those only troops grow. */
    private static final dev.primordia.core.part.PartLookup PARTS = dev.primordia.core.look.WeaponLook.with(dev.primordia.core.look.TroopParts.with(PartDataLoader.INSTANCE));

    private CreatureLooks() {}

    static final int MAX = 160;

    public record Entry(CreatureLook look, ResourceLocation atlas, ResourceLocation glow, int width, int height) {}

    private record Key(Genome genome, TroopBody troop) {}

    private static final Map<Key, Entry> CACHE = new LinkedHashMap<>(16, 0.75f, true);
    private static int counter;
    /** Bumped whenever an entry is released, so holders of an Entry know to fetch it again. */
    private static int evictions;

    public static int evictions() { return evictions; }

    /** The look for a genome, or null if the client has no part art loaded (fall back to the plain boxes). */
    public static Entry get(Genome genome, CreatureRig rig) {
        return get(genome, rig, TroopBody.NONE);
    }

    public static Entry get(Genome genome, CreatureRig rig, TroopBody troop) {
        Key key = new Key(genome, troop);
        Entry e = CACHE.get(key);
        if (e != null) return e;
        CreatureLook look = CreatureLook.build(genome, PARTS, rig, PartArtLoader.INSTANCE.lookup(), troop);
        int id = counter++;
        ResourceLocation atlas = register("creature_look/" + id, look.atlas());
        ResourceLocation glow = look.glows() ? register("creature_look/" + id + "_glow", look.glow()) : null;
        e = new Entry(look, atlas, glow, look.atlas().w(), look.atlas().h());
        CACHE.put(key, e);
        if (CACHE.size() > MAX) {
            Iterator<Map.Entry<Key, Entry>> it = CACHE.entrySet().iterator();
            release(it.next().getValue());
            it.remove();
        }
        return e;
    }

    static ResourceLocation register(String path, Img img) {
        NativeImage n = new NativeImage(img.w(), img.h(), true);
        for (int y = 0; y < img.h(); y++) {
            for (int x = 0; x < img.w(); x++) {
                int c = img.get(x, y);
                int a = c >>> 24, r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                n.setPixelRGBA(x, y, (a << 24) | (b << 16) | (g << 8) | r);
            }
        }
        ResourceLocation loc = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, path);
        Minecraft.getInstance().getTextureManager().register(loc, new DynamicTexture(n));
        return loc;
    }

    static void release(Entry e) {
        evictions++;
        var tm = Minecraft.getInstance().getTextureManager();
        tm.release(e.atlas());
        if (e.glow() != null) tm.release(e.glow());
    }

    /** Drops every look (after a resource reload or when parts change). */
    public static void clear() {
        Minecraft.getInstance().execute(() -> {
            for (Entry e : CACHE.values()) release(e);
            CACHE.clear();
            evictions++;
            dev.primordia.neoforge.client.CreatureMeshes.clear();
        });
    }
}
