package dev.primordia.neoforge.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.math.Axis;
import dev.primordia.core.field.FieldMap;
import dev.primordia.core.field.GroupMood;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.network.FieldGroupsPayload;
import dev.primordia.neoforge.network.FieldMapPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.util.Mth;

import javax.annotation.Nullable;

/** A battlefield from above, with every group the player's side knows of: small beside the orders, large on {@link BattleMapScreen}. */
final class FieldMapView {
    private FieldMapView() {}

    /** The picture of the ground, made anew for each size it is drawn at, so that each of its dots is one of the style's. */
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(Primordia.MODID, "field_map");
    /** Heights between two lines on the map, and what is left of the ground's own colours. */
    private static final int LINES = 3;
    private static final double DULL = 0.78;

    @Nullable private static FieldMapPayload ground;
    private static String land = "";
    private static int drawn;

    static void accept(FieldMapPayload msg) {
        if (!msg.map().sound()) return;
        ground = msg;
        Minecraft mc = Minecraft.getInstance();
        land = mc.level == null ? "" : mc.level.dimension().location().getPath();
        drawn = 0;
    }

    private static void picture(int dots) {
        if (drawn == dots) return;
        drawn = dots;
        FieldMap m = ground.map();
        NativeImage image = new NativeImage(dots, dots, false);
        for (int z = 0; z < dots; z++) for (int x = 0; x < dots; x++) {
            FieldMap.What what = m.what(x * m.wide() / dots, z * m.wide() / dots);
            boolean water = what == FieldMap.What.WET || what == FieldMap.What.DEEP;
            // Lit from the north-west, so that hills stand out, with a thin line at every few blocks of height.
            double high = height(m, x, z, dots), rise = high - height(m, x - 2, z - 2, dots), light = water ? 1 : 0.8 + high * 0.01 + Mth.clamp(rise, -2, 2) * 0.09;
            int step = (int) Math.floor(high / LINES);
            if (!water && (step != (int) Math.floor(height(m, x - 1, z, dots) / LINES) || step != (int) Math.floor(height(m, x, z - 1, dots) / LINES))) light *= 0.86;
            int c = colour(what, land);
            light *= DULL;
            image.setPixelRGBA(x, z, FastColor.ABGR32.color(255, lit(c, light), lit(c >> 8, light), lit(c >> 16, light)));
        }
        Minecraft.getInstance().getTextureManager().register(TEXTURE, new DynamicTexture(image)); // the last one is closed with it
    }

    /** The height at a dot, evened out between the middles of the cells round it. */
    private static double height(FieldMap m, int x, int z, int dots) {
        int most = m.wide() - 1;
        double cx = Mth.clamp((x + 0.5) * m.wide() / dots - 0.5, 0, most), cz = Mth.clamp((z + 0.5) * m.wide() / dots - 0.5, 0, most);
        int x0 = (int) cx, z0 = (int) cz, x1 = Math.min(most, x0 + 1), z1 = Math.min(most, z0 + 1);
        return Mth.lerp2(cx - x0, cz - z0, m.height(x0, z0), m.height(x1, z0), m.height(x0, z1), m.height(x1, z1));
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
        return new double[]{(ground == null || BattleHud.siege() ? 0 : ground.middle()) + r.x(), r.z()};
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

    private static void ground(Fine f, double x, double y, double size) {
        int dots = (int) Math.round(size * 2);
        picture(dots);
        f.g.pose().pushPose();
        f.g.pose().translate(x, y, 0);
        f.g.pose().scale(0.5f, 0.5f, 1);
        f.g.blit(TEXTURE, 0, 0, dots, dots, 0, 0, dots, dots, dots, dots);
        f.g.pose().popPose();
        f.rim(x, y, size, size);
    }

    private static double part(double fromMiddle) {
        return Mth.clamp((fromMiddle / ground.map().half() + 1) / 2, 0, 1);
    }

    /** Beside the orders, in fine pixels: a small block for each group, longer for more of them. */
    static void small(Fine f, double x, double y, double size) {
        if (ground == null) return;
        ground(f, x, y, size);
        for (FieldGroupsPayload.Foe e : BattleOrdersClient.foes()) if (e.count() > 0)
            block(f, x + part(e.x()) * size, y + part(e.z()) * size, e.count(), 0xCB4034, 0xFFC9A2, false, e.now() && !e.broken());
        for (FieldGroupsPayload.Foe e : BattleOrdersClient.friends()) if (e.count() > 0)
            block(f, x + part(e.x()) * size, y + part(e.z()) * size, e.count(), 0x4E8F9B, 0xB5E0FF, false, !e.broken());
        for (FieldGroupsPayload.Row r : BattleOrdersClient.groups()) if (r.count() > 0)
            block(f, x + part(r.x()) * size, y + part(r.z()) * size, r.count(), 0x3179CD, 0xB5E0FF, BattleOrdersClient.has(BattleOrdersClient.picked(), r), !r.broken());
        you(f, x, y, size);
    }

    private static void block(Fine f, double x, double y, int count, int colour, int light, boolean picked, boolean sure) {
        double wide = Mth.clamp(2 + count / 4.0, 4, 10), high = 3.5;
        int a = sure ? 0xFF000000 : 0x90000000;
        x -= wide / 2;
        y -= high / 2;
        f.box(x - 0.5, y - 0.5, wide + 1, high + 1, a | (picked ? 0xFFD86B : 0x140D0B));
        f.box(x, y, wide, high, a | colour);
        f.box(x, y, wide, 0.5, a | light);
    }

    private static void you(Fine f, double x, double y, double size) {
        var p = Minecraft.getInstance().player;
        if (p == null) return;
        f.g.pose().pushPose();
        f.g.pose().translate(x + part(p.getX() - ground.middle()) * size, y + part(p.getZ()) * size, 0);
        f.g.pose().mulPose(Axis.ZP.rotationDegrees(p.getYRot() + 180));
        f.sprite("arrow", -3, -3, 13, 15);
        f.g.pose().popPose();
    }

    /** The whole of the map's screen, in GUI pixels: the groups carry their pennants, with how many there are. */
    static void large(GuiGraphics g, int x, int y, int size) {
        if (ground == null) return;
        try (Fine f = Fine.open(g)) {
            double fx = Fine.from(x), fy = Fine.from(y), fs = Fine.from(size);
            if (fs < 180) { // no room for pennants beside each other
                small(f, fx, fy, fs);
                return;
            }
            ground(f, fx, fy, fs);
            for (FieldGroupsPayload.Foe e : BattleOrdersClient.foes()) if (e.count() > 0)
                pennant(f, fx + part(e.x()) * fs, fy + part(e.z()) * fs, BattleHud.pennant(false, e.sort(), e.broken() ? GroupMood.RUNNING : e.mood()), e.count(), Fine.THEM_TEXT, e.now());
            for (FieldGroupsPayload.Foe e : BattleOrdersClient.friends()) if (e.count() > 0)
                pennant(f, fx + part(e.x()) * fs, fy + part(e.z()) * fs, BattleHud.pennant(true, e.sort(), e.broken() ? GroupMood.RUNNING : e.mood()), e.count(), Fine.US_TEXT, true);
            for (FieldGroupsPayload.Row r : BattleOrdersClient.groups()) if (r.count() > 0)
                pennant(f, fx + part(r.x()) * fs, fy + part(r.z()) * fs, BattleHud.pennant(true, r.sort(), r.broken() ? GroupMood.RUNNING : r.mood()), r.count(),
                        BattleOrdersClient.has(BattleOrdersClient.picked(), r) ? Fine.NEWS : Fine.US_TEXT, true);
            you(f, fx, fy, fs);
        }
    }

    private static void pennant(Fine f, double x, double y, String sprite, int count, int ink, boolean now) {
        f.alpha(now ? 1 : 0.6);
        f.sprite(sprite, x - 4.75, y - 14, 19, 31);
        f.say(Component.literal(String.valueOf(count)), x + 6, y - 11, ink, 0);
        f.alpha(1);
    }
}
