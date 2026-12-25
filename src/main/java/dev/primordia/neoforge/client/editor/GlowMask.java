package dev.primordia.neoforge.client.editor;

import com.mojang.blaze3d.platform.NativeImage;
import dev.primordia.core.look.Img;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.look.CreatureLooks;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;

/**
 * A creature's atlas with every painted texel white: drawn over a part in one see-through colour, it lights up exactly
 * what the part's skin covers, not the clear corners of its boxes. Made again only when the look changes.
 */
final class GlowMask {
    private static final ResourceLocation AT = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "editor_glow_mask");

    private Img of;
    private DynamicTexture texture;

    ResourceLocation of(CreatureLooks.Entry look) {
        Img atlas = look.look().atlas();
        if (atlas == of) return AT;
        NativeImage px = texture == null ? null : texture.getPixels();
        boolean fits = px != null && px.getWidth() == atlas.w() && px.getHeight() == atlas.h();
        if (!fits) px = new NativeImage(atlas.w(), atlas.h(), false);
        for (int y = 0; y < atlas.h(); y++) for (int x = 0; x < atlas.w(); x++) px.setPixelRGBA(x, y, Img.alpha(atlas.get(x, y)) == 0 ? 0 : 0xFFFFFFFF);
        if (fits) texture.upload();
        else Minecraft.getInstance().getTextureManager().register(AT, texture = new DynamicTexture(px)); // lets go of the one before
        of = atlas;
        return AT;
    }

    void close() {
        if (texture != null) Minecraft.getInstance().getTextureManager().release(AT);
        texture = null;
        of = null;
    }
}
