package dev.primordia.neoforge.client;

import dev.primordia.core.civ.vehicle.VehicleLooks;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.GuiGraphics;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

/**
 * The room the vehicle editor is drawn in: a wheelwright's shop, with a timber wall, banners in the player's colours and a
 * round floor of planks that turns with the vehicle. Its pictures are made by tools/art/make_ui_workshop.py.
 */
final class VehicleWorkshopLook {
    private VehicleWorkshopLook() {}

    private static final int POSTS = 118, BANNERS = 70, BEAM = 22, BANNER_W = 36, BANNER_H = 72;
    /** The floor: how far it reaches, its iron rim, how thick it is, and how far under the build space it lies, in cells. */
    private static final float REACH = 5.2f, RIM = 0.28f, THICK = 0.4f, LOW = -0.35f;
    private static final int ROUND = 48, CHALK = 0x38F0E6CD;
    private static List<ShipPreview.Plate> boards;
    private static ShipLayout.Space laidFor;

    static void sprite(GuiGraphics g, String part, int x, int y, int w, int h) {
        g.blitSprite(Tidepool.sprite(Theme.WORKSHOP.part(part)), x, y, w, h);
    }

    /** The wall, with banners where nothing else stands: between {@code from} and {@code to}. */
    static void wall(GuiGraphics g, int width, int height, int from, int to, VehicleLooks looks) {
        sprite(g, "wall", 0, 0, width, height);
        sprite(g, "beam", 0, BEAM, width, 11);
        for (int x = POSTS + 32; x < width; x += POSTS) sprite(g, "post", x, 0, 12, height);
        com.mojang.blaze3d.systems.RenderSystem.enableBlend();
        com.mojang.blaze3d.systems.RenderSystem.defaultBlendFunc();
        for (int x = from + 8; x + BANNER_W < to - 6; x += BANNERS) {
            dyed(g, "banner", x, 7, looks.paint());
            dyed(g, "banner_trim", x, 7, looks.accent());
        }
        sprite(g, "light", 0, 0, width, height);
        com.mojang.blaze3d.systems.RenderSystem.disableBlend();
    }

    private static void dyed(GuiGraphics g, String part, int x, int y, int rgb) {
        g.setColor((rgb >> 16 & 255) / 255f, (rgb >> 8 & 255) / 255f, (rgb & 255) / 255f, 1);
        sprite(g, part, x, y, BANNER_W, BANNER_H);
        g.setColor(1, 1, 1, 1);
    }

    /** The floor under the build space, with chalk lines a cell apart, and the vehicle's shadow on it. */
    static void floor(List<ShipPreview.Plate> out, ShipLayout.Space space, ShipLayout vehicle) {
        if (boards == null || !space.equals(laidFor)) {
            boards = lay(space);
            laidFor = space;
        }
        out.addAll(boards);
        if (vehicle.modules().isEmpty()) return;
        float x0 = 99, x1 = -99, z0 = 99, z1 = -99;
        for (ShipLayout.Placed p : vehicle.modules()) for (ShipLayout.Cell c : p.cells()) {
            x0 = Math.min(x0, c.x());
            x1 = Math.max(x1, c.x() + 1);
            z0 = Math.min(z0, c.z());
            z1 = Math.max(z1, c.z() + 1);
        }
        // Darkest in the middle, in rings side by side: none lies over another.
        float y = LOW + 0.012f, step = 0.14f, in = 0.21f;
        x0 += in;
        z0 += in;
        x1 -= in;
        z1 -= in;
        out.add(level(x0, z0, x1, z1, y, 0x78000000));
        for (int i = 3; i >= 0; i--) {
            int shade = 0x1C * (i + 1) - 8 << 24;
            out.add(level(x0 - step, z0 - step, x1 + step, z0, y, shade));
            out.add(level(x0 - step, z1, x1 + step, z1 + step, y, shade));
            out.add(level(x0 - step, z0, x0, z1, y, shade));
            out.add(level(x1, z0, x1 + step, z1, y, shade));
            x0 -= step;
            z0 -= step;
            x1 += step;
            z1 += step;
        }
    }

    private static List<ShipPreview.Plate> lay(ShipLayout.Space s) {
        List<ShipPreview.Plate> out = new ArrayList<>();
        float cx = s.x0() + s.wide() / 2f, cz = s.z0() + s.length() / 2f;
        for (int i = 0; i < ROUND; i++) {
            double a = 2 * Math.PI * i / ROUND, b = 2 * Math.PI * (i + 1) / ROUND;
            float ax = (float) Math.cos(a), az = (float) Math.sin(a), bx = (float) Math.cos(b), bz = (float) Math.sin(b), wide = REACH + RIM, in = REACH - 0.06f;
            out.add(new ShipPreview.Plate(new float[]{cx + ax * wide, LOW, cz + az * wide, cx + bx * wide, LOW, cz + bz * wide,
                    cx + bx * wide, LOW - THICK, cz + bz * wide, cx + ax * wide, LOW - THICK, cz + az * wide}, i % 2 == 0 ? 0xFF24150B : 0xFF2A190E));
            out.add(new ShipPreview.Plate(new float[]{cx + ax * in, LOW, cz + az * in, cx + bx * in, LOW, cz + bz * in,
                    cx + bx * wide, LOW, cz + bz * wide, cx + ax * wide, LOW, cz + az * wide}, i % 2 == 0 ? 0xFF35373B : 0xFF3A3C41));
            if (i % 3 == 0) {
                float x = cx + ax * (REACH + RIM / 2), z = cz + az * (REACH + RIM / 2);
                out.add(level(x - 0.05f, z - 0.05f, x + 0.05f, z + 0.05f, LOW + 0.006f, 0xFF8C9298));
            }
        }
        // Two planks to a cell, each cut once along its length, and a dark gap between one and the next.
        Random r = new Random(7);
        float wide = 0.5f, gap = 0.018f;
        int rows = (int) Math.ceil(REACH / wide);
        for (int i = -rows; i < rows; i++) {
            float x0 = Math.max(-REACH, i * wide), x1 = Math.min(REACH, (i + 1) * wide);
            float e0 = (float) Math.sqrt(Math.max(0, REACH * REACH - x0 * x0)), e1 = (float) Math.sqrt(Math.max(0, REACH * REACH - x1 * x1));
            if (Math.max(e0, e1) <= 0) continue;
            out.add(plank(cx, cz, x0, x1, -e0, -e1, e0, e1, LOW, 0xFF24150B));
            float cut = (r.nextFloat() - 0.5f) * 5, c = Math.max(-Math.min(e0, e1), Math.min(Math.min(e0, e1), cut));
            out.add(plank(cx, cz, x0 + gap, x1 - gap, -e0, -e1, c - gap, c - gap, LOW + 0.004f, wood(r)));
            out.add(plank(cx, cz, x0 + gap, x1 - gap, c + gap, c + gap, e0, e1, LOW + 0.004f, wood(r)));
        }
        float thin = 0.015f, y = LOW + 0.008f, sx = s.x0(), sz = s.z0(), ex = sx + s.wide(), ez = sz + s.length();
        for (int x = 0; x <= s.wide(); x++) out.add(level(sx + x - thin, sz, sx + x + thin, ez, y, CHALK));
        for (int z = 0; z <= s.length(); z++) out.add(level(sx, sz + z - thin, ex, sz + z + thin, y, CHALK));
        return List.copyOf(out);
    }

    private static int wood(Random r) {
        float k = 0.62f + r.nextFloat() * 0.2f;
        return 0xFF000000 | (int) (0x80 * k) << 16 | (int) (0x58 * k) << 8 | (int) (0x2F * k);
    }

    private static ShipPreview.Plate plank(float cx, float cz, float x0, float x1, float a0, float a1, float b0, float b1, float y, int argb) {
        return new ShipPreview.Plate(new float[]{cx + x0, y, cz + a0, cx + x1, y, cz + a1, cx + x1, y, cz + b1, cx + x0, y, cz + b0}, argb);
    }

    private static ShipPreview.Plate level(float x0, float z0, float x1, float z1, float y, int argb) {
        return new ShipPreview.Plate(new float[]{x0, y, z0, x1, y, z0, x1, y, z1, x0, y, z1}, argb);
    }
}
