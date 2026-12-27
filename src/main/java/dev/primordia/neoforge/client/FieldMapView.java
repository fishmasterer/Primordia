package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.NativeImage;
import dev.primordia.core.field.FieldMap;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.network.FieldGroupsPayload;
import dev.primordia.neoforge.network.FieldMapPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;

/** A battlefield from above, with every group the player's side knows of: small beside the orders, and the whole of {@link BattleMapScreen}. */
final class FieldMapView {
    private FieldMapView() {}

    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_map");
    private static final int OURS = 0xFF6EC5E9, THEIRS = 0xFFE5646B, PICKED = 0xFFFFD65A, EDGE = 0xFF070D10;

    @Nullable private static FieldMapPayload ground;

    static void accept(FieldMapPayload msg) {
        if (!msg.map().sound()) return;
        ground = msg;
        Minecraft mc = Minecraft.getInstance();
        String land = mc.level == null ? "" : mc.level.dimension().location().getPath();
        FieldMap m = msg.map();
        int wide = m.wide();
        NativeImage image = new NativeImage(wide, wide, false);
        for (int z = 0; z < wide; z++) for (int x = 0; x < wide; x++) {
            // Lit from the north-west, so that hills stand out.
            int rise = m.height(x, z) - m.height(Math.max(0, x - 1), Math.max(0, z - 1));
            double light = m.what(x, z) == FieldMap.What.WET || m.what(x, z) == FieldMap.What.DEEP ? 1 : 0.72 + m.height(x, z) * 0.012 + Mth.clamp(rise, -3, 3) * 0.09;
            int c = colour(m.what(x, z), land);
            image.setPixelRGBA(x, z, FastColor.ABGR32.color(255, lit(c, light), lit(c >> 8, light), lit(c >> 16, light)));
        }
        mc.getTextureManager().register(TEXTURE, new DynamicTexture(image)); // the last one is closed with it
    }

    private static int lit(int channel, double light) {
        return Mth.clamp((int) Math.round((channel & 255) * light), 0, 255);
    }

    private static int colour(FieldMap.What what, String land) {
        return switch (what) {
            case OPEN -> land.endsWith("desert") ? 0xD9C98C : land.endsWith("badlands") ? 0xB9683A : land.endsWith("snow") ? 0xDCE6EA : land.endsWith("savanna") ? 0xA8A05A
                    : land.endsWith("swamp") ? 0x66734A : land.endsWith("jungle") ? 0x4F9440 : 0x7BA653;
            case WOOD -> land.endsWith("snow") ? 0x6F8A7C : 0x3F6B34;
            case WET -> 0x6FA9D6;
            case DEEP -> 0x3A6BA8;
            case SOLID -> 0x8A8578;
        };
    }

    static boolean known() {
        return ground != null;
    }

    /** Where a spot of a map drawn {@code size} wide is in the world: x and z. */
    static double[] world(double px, double py, int size) {
        double half = ground.map().half();
        return new double[]{ground.middle() + (px / size * 2 - 1) * half, (py / size * 2 - 1) * half};
    }

    /** Where a group's middle is in the world: x and z. */
    static double[] place(FieldGroupsPayload.Row r) {
        return new double[]{(ground == null ? 0 : ground.middle()) + r.x(), r.z()};
    }

    static double[] place(FieldGroupsPayload.Foe f) {
        return new double[]{(ground == null ? 0 : ground.middle()) + f.x(), f.z()};
    }

    private static int at(double fromMiddle, int size) {
        double half = ground.map().half();
        return (int) Math.round(Mth.clamp((fromMiddle / half + 1) / 2, 0, 1) * size);
    }

    /** Which of the enemy's groups is drawn at a spot, or null. */
    @Nullable
    static FieldGroupsPayload.Foe foe(double px, double py, int size) {
        FieldGroupsPayload.Foe best = null;
        double least = 9;
        for (FieldGroupsPayload.Foe f : BattleOrdersClient.foes()) {
            double d = Math.hypot(at(f.x(), size) - px, at(f.z(), size) - py);
            if (d < least) {
                least = d;
                best = f;
            }
        }
        return best;
    }

    static void draw(GuiGraphics g, Font font, int x, int y, int size, boolean names) {
        if (ground == null) return;
        int wide = ground.map().wide();
        g.fill(x - 2, y - 2, x + size + 2, y + size + 2, EDGE);
        g.blit(TEXTURE, x, y, size, size, 0, 0, wide, wide, wide, wide);
        for (FieldGroupsPayload.Foe f : BattleOrdersClient.foes())
            banner(g, font, x + at(f.x(), size), y + at(f.z(), size), f.now() && !f.broken() ? THEIRS : THEIRS & 0xFFFFFF | 0x90000000, EDGE, f.count(), names);
        for (FieldGroupsPayload.Row r : BattleOrdersClient.groups()) if (r.count() > 0)
            banner(g, font, x + at(r.x(), size), y + at(r.z(), size), r.broken() ? OURS & 0xFFFFFF | 0x90000000 : OURS, BattleOrdersClient.has(BattleOrdersClient.picked(), r) ? PICKED : EDGE, r.count(), names);
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        // The player: a dot, and a line the way they look.
        int px = x + at(p.getX() - ground.middle(), size), py = y + at(p.getZ(), size);
        double yaw = Math.toRadians(p.getYRot());
        for (int i = 2; i < 8; i++) g.fill(px + (int) Math.round(-Math.sin(yaw) * i), py + (int) Math.round(Math.cos(yaw) * i), px + (int) Math.round(-Math.sin(yaw) * i) + 1, py + (int) Math.round(Math.cos(yaw) * i) + 1, 0xFFFFFFFF);
        g.fill(px - 2, py - 2, px + 3, py + 3, EDGE);
        g.fill(px - 1, py - 1, px + 2, py + 2, 0xFFFFFFFF);
    }

    /** A flag on its pole, which stands on the group's middle. */
    private static void banner(GuiGraphics g, Font font, int x, int y, int colour, int edge, int count, boolean names) {
        int w = names ? font.width(String.valueOf(count)) + 5 : 6, h = names ? 11 : 5, top = y - h - (names ? 5 : 3);
        g.fill(x, top, x + 1, y + 1, edge);
        g.fill(x, top - 1, x + w + 2, top + h + 1, edge);
        g.fill(x + 1, top, x + w + 1, top + h, colour);
        if (names) g.drawString(font, String.valueOf(count), x + 4, top + 2, Tidepool.INK, false);
    }
}
