package dev.primordia.neoforge.client;

import dev.primordia.core.hud.Hearts;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.PrimordiaClientConfig;
import dev.primordia.neoforge.PrimordiaConfig;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.resources.ResourceLocation;

import java.util.HashMap;
import java.util.Map;

/**
 * Minecraft's hearts, hunger and armour in Primordia's colours, where the hearts a blow just took stay for a moment as clawed bone
 * (docs/hearts.md). Minecraft still lays out and draws its bars ({@code GuiMixin}); only the pictures are swapped ({@link Hearts}), so
 * whatever other mods do to them goes on working.
 */
public final class HeartsHud {
    private HeartsHud() {}

    private static final ResourceLocation CLAWS = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "hud/claws"), HALF_CLAWS = CLAWS.withSuffix("_half");
    private static final Map<ResourceLocation, ResourceLocation> OURS = new HashMap<>(), CALM = new HashMap<>();
    private static boolean flash;

    private static boolean on() { return PrimordiaConfig.get(PrimordiaClientConfig.OWN_HEARTS); }

    /** Whether the hearts from {@code health} to {@code before} are drawn: all the while they count as lost, and not only as the bar flashes. */
    public static boolean shows(int health, int before, boolean flashes) {
        flash = flashes;
        return flashes || before > health && on();
    }

    /** One icon of Minecraft's, {@code draw}n as ours. */
    public static void draw(GuiGraphics g, ResourceLocation icon, int x, int y, java.util.function.Consumer<ResourceLocation> draw) {
        if (!on() || !icon.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)) {
            draw.accept(icon);
            return;
        }
        draw.accept((flash ? OURS : CALM).computeIfAbsent(icon, i -> i.withPath(Hearts.ours(i.getPath(), flash))));
        if (Hearts.lost(icon.getPath())) g.blitSprite(Hearts.half(icon.getPath()) ? HALF_CLAWS : CLAWS, x, y, 9, 9);
    }

    /** A row of sockets with the first {@code lost} of its hearts just torn out, for a last scene. */
    public static void row(GuiGraphics g, int hearts, int lost, double left, double top) {
        flash = false;
        g.pose().pushPose();
        g.pose().translate(left, top, 0);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        for (int i = hearts - 1; i >= 0; i--) {
            int x = 8 * i;
            one(g, "container", x);
            if (i < lost) one(g, "full_blinking", x);
        }
        g.pose().popPose();
    }

    private static void one(GuiGraphics g, String name, int x) { draw(g, ResourceLocation.withDefaultNamespace("hud/heart/" + name), x, 0, s -> g.blitSprite(s, x, 0, 9, 9)); }
}
