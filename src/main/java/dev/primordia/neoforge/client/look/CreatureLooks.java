package dev.primordia.neoforge.client.look;

import com.mojang.blaze3d.platform.NativeImage;
import dev.primordia.core.anim.CreatureRig;
import dev.primordia.core.genome.Genome;
import dev.primordia.core.look.CreatureLook;
import dev.primordia.core.look.FaceInput;
import dev.primordia.core.look.Img;
import dev.primordia.core.look.LivingSkin;
import dev.primordia.core.look.SeaFace;
import dev.primordia.core.look.TroopBody;
import dev.primordia.core.look.UseMarks;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ground.Grounding;
import dev.primordia.neoforge.data.PartDataLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.jetbrains.annotations.Nullable;

import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Builds each genome's {@link CreatureLook} once and keeps its atlas (and glow layer) uploaded as textures.
 * Keyed by the genome itself (a record, so equal designs share one entry) and how old a troop is drawn; the least recently drawn are
 * released past {@link #MAX}. A player's body may have marks of use on top, which are part of the key.
 */
public final class CreatureLooks {
    /** What bodies are drawn with: every part, and those only troops grow. */
    public static final dev.primordia.core.part.PartLookup PARTS = dev.primordia.core.look.WeaponLook.with(dev.primordia.core.look.TroopParts.with(PartDataLoader.INSTANCE));

    private CreatureLooks() {}

    static final int MAX = 160;
    private static final CreatureRig.Motion REST = new CreatureRig.Motion(0, 0, 0, 0);

    /** @param skin what the atlas is when creatures are drawn richly, or null: then it is the look's own */
    public record Entry(CreatureLook look, ResourceLocation atlas, ResourceLocation glow, int width, int height, @Nullable LivingSkin skin) {
        /** How much higher than its bones alone ask for the body stands ({@link CreatureLook#lift}). */
        public double lift() { return look == null ? 0 : look.lift(); }
    }

    private record Key(Genome genome, TroopBody troop, boolean sea, int marks) {}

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
        return get(genome, rig, troop, SeaFace.of(genome, PARTS));
    }

    /** Whether a body has the face of a small swimmer. Ask it of the whole body: with its legs left out, any plain body would. */
    public static boolean sea(Genome body) {
        return SeaFace.of(body, PARTS);
    }

    public static Entry get(Genome genome, CreatureRig rig, TroopBody troop, boolean sea) {
        Key key = new Key(genome, troop, sea, 0);
        Entry e = CACHE.get(key);
        if (e != null) {
            rig.stand(e.look().feet()); // the look was built with another rig of this creature
            return e;
        }
        CreatureLook look = CreatureLook.build(genome, PARTS, rig, PartArtLoader.INSTANCE.lookup(), troop, sea);
        int id = counter++;
        LivingSkin skin = Grounding.on() ? LivingSkin.of(look, look.mesh(PARTS, rig, rig.pose(REST, CreatureRig.FLAT, look.lift()), REST, 0, FaceInput.NONE)) : null;
        Img img = skin == null ? look.atlas() : skin.atlas(), lit = look.glow();
        if (skin != null && look.glows()) { // both are drawn with the same coordinates, so they have to be the same size
            lit = new Img(img.w(), img.h());
            lit.blit(look.glow(), 0, 0);
        }
        ResourceLocation atlas = register("creature_look/" + id, img);
        ResourceLocation glow = look.glows() ? register("creature_look/" + id + "_glow", lit) : null;
        return keep(key, new Entry(look, atlas, glow, img.w(), img.h(), skin));
    }

    private static Entry keep(Key key, Entry e) {
        CACHE.put(key, e);
        if (CACHE.size() > MAX) {
            Iterator<Map.Entry<Key, Entry>> it = CACHE.entrySet().iterator();
            release(it.next().getValue());
            it.remove();
        }
        return e;
    }

    /** The same look on a skin with the marks of use ({@link UseMarks#of}), which is a texture of its own. */
    public static Entry get(Genome genome, CreatureRig rig, int marks) {
        if (marks == 0) return get(genome, rig);
        Key key = new Key(genome, TroopBody.NONE, SeaFace.of(genome, PARTS), marks);
        Entry e = CACHE.get(key);
        if (e != null) {
            rig.stand(e.look().feet());
            return e;
        }
        Entry plain = get(genome, rig);
        CreatureLook look = plain.look();
        CreatureLook.Mesh rest = look.mesh(PARTS, rig, rig.pose(REST, CreatureRig.FLAT, look.lift()), REST, 0, FaceInput.NONE);
        Img img = UseMarks.on(look, plain.skin() == null ? look.atlas() : plain.skin().atlas(), rest, PARTS, marks);
        int id = counter++;
        ResourceLocation glow = null;
        if (look.glows()) {
            Img lit = new Img(img.w(), img.h());
            lit.blit(look.glow(), 0, 0);
            glow = register("creature_look/" + id + "_glow", lit);
        }
        return keep(key, new Entry(look, register("creature_look/" + id, img), glow, img.w(), img.h(), plain.skin()));
    }

    public static ResourceLocation register(String path, Img img) {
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
            dev.primordia.neoforge.client.ArmourRenderer.clear();
        });
    }
}
