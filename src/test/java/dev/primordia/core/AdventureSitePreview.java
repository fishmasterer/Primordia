package dev.primordia.core;

import dev.primordia.core.galaxy.Site;
import dev.primordia.core.voyage.adventure.SitePieces;
import dev.primordia.core.voyage.adventure.SitePieces.At;
import dev.primordia.core.voyage.adventure.SitePieces.Cell;
import dev.primordia.core.voyage.adventure.SitePieces.Mat;
import dev.primordia.core.voyage.adventure.SitePlan;
import dev.primordia.core.voyage.adventure.Way;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.Polygon;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import java.util.Map;

/** Draws an adventure's sites without the game: {@code AdventureSitePreview <folder>} writes every ruin from outside, and every piece cut open. */
public final class AdventureSitePreview {
    private static final int S = 9;

    public static void main(String[] a) throws Exception {
        File to = new File(a[0]);
        to.mkdirs();
        Site.Kind[] kinds = {Site.Kind.STONES, Site.Kind.HALL, Site.Kind.WRECK, Site.Kind.BONES, Site.Kind.TOWER, Site.Kind.IDOL};
        Way[] ways = {Way.FLOODED, Way.GAP, Way.CRAWL, Way.DARK, Way.FOUL, Way.DOOR};
        BufferedImage all = new BufferedImage(3 * 760, 2 * 640, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = all.createGraphics();
        sky(g, all);
        for (int i = 0; i < kinds.length; i++) {
            SitePlan plan = new SitePlan(List.of(new SitePlan.Piece(Way.GUARDED, i), new SitePlan.Piece(ways[i], i % 2 == 0 ? 0 : 2), new SitePlan.Piece(ways[(i + 2) % 6], 1)), i == 5 ? 1 : 0);
            draw(g, SitePieces.build(kinds[i], plan, 5 + i), 380 + i % 3 * 760, 400 + i / 3 * 640, 99, true);
            label(g, kinds[i].id(), 20 + i % 3 * 760, 30 + i / 3 * 640);
        }
        ImageIO.write(all, "png", new File(to, "sites.png"));
        BufferedImage cut = new BufferedImage(3 * 520, 7 * 330, BufferedImage.TYPE_INT_RGB);
        g = cut.createGraphics();
        sky(g, cut);
        for (Way w : Way.values()) for (int n = 0; n < Way.PIECES; n++) {
            SitePlan plan = new SitePlan(List.of(new SitePlan.Piece(Way.GUARDED, n), new SitePlan.Piece(w == Way.GUARDED ? Way.DOOR : w, n), new SitePlan.Piece(Way.DARK, 0)), 0);
            Map<At, Cell> site = SitePieces.build(Site.Kind.STONES, plan, 9);
            Map<At, Cell> part = new java.util.LinkedHashMap<>();
            int cutAt = w == Way.GAP && n == 2 ? 5 : w == Way.DARK ? 3 : 4;
            // The arm alone, cut along its near wall and roof, with the long side to the eye.
            site.forEach((at, c) -> {
                int u = w == Way.GUARDED ? at.x() : at.z(), v = w == Way.GUARDED ? at.z() : -at.x();
                if (u >= 6 && u <= 21 && Math.abs(v) <= 4 && v < 4 && at.y() < cutAt) part.put(new At(u, at.y(), v), c);
            });
            draw(g, part, 130 + n * 520, 110 + w.ordinal() * 330, 99, false);
            label(g, w.id + " " + n, 14 + n * 520, 24 + w.ordinal() * 330);
        }
        ImageIO.write(cut, "png", new File(to, "pieces.png"));
    }

    private static void sky(Graphics2D g, BufferedImage b) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setColor(new Color(0xB9CDBF));
        g.fillRect(0, 0, b.getWidth(), b.getHeight());
    }

    private static void label(Graphics2D g, String s, int x, int y) {
        g.setColor(Color.BLACK);
        g.setFont(g.getFont().deriveFont(18f));
        g.drawString(s, x, y);
    }

    private static Color color(Mat m) {
        return new Color(switch (m) {
            case WALL, FOOTING, STEP -> 0x8C8F86;
            case TRIM -> 0xB9A878;
            case LIGHT, LAMP_LIT -> 0xFFE9A0;
            case LADDER -> 0x9A7442;
            case HULL -> 0xE4E8E8;
            case BAND -> 0x2A8C96;
            case GLASS -> 0x35304A;
            case BONE -> 0xEFE7C8;
            case METAL -> 0x4FA48A;
            case EARTH -> 0x7A5738;
            case ROOTS -> 0x9A7550;
            case WATER -> 0x3F7BD8;
            case MAGMA -> 0xD9601E;
            case ICE -> 0x9FC4FA;
            case SPORES -> 0x1F5C5E;
            case GATE -> 0x3E6E62;
            case BOULDER -> 0x5E5852;
            case LAMP -> 0x6B4A34;
            case AIR -> 0;
        });
    }

    private static void draw(Graphics2D g, Map<At, Cell> site, int cx, int cy, int top, boolean ground) {
        java.util.function.Predicate<At> full = at -> {
            Cell c = site.get(at);
            return c != null && c.mat() != Mat.AIR && at.y() <= top;
        };
        List<At> order = site.keySet().stream().filter(full).filter(at -> !ground || at.y() >= -1)
                .sorted(java.util.Comparator.comparingInt((At at) -> at.x() + at.z() + at.y())).toList();
        for (At at : order) {
            int px = cx + (at.x() - at.z()) * S, py = cy + (at.x() + at.z()) * S / 2 - at.y() * S;
            Color c = color(site.get(at).mat());
            int n = Math.floorMod(at.x() * 31 + at.y() * 17 + at.z() * 13, 7) * 2;
            c = new Color(Math.max(0, c.getRed() - n), Math.max(0, c.getGreen() - n), Math.max(0, c.getBlue() - n));
            boolean ladder = site.get(at).mat() == Mat.LADDER;
            if (ladder) continue;
            if (!full.test(new At(at.x(), at.y() + 1, at.z()))) face(g, c, 1.0, px, py, new int[]{0, S, 0, -S}, new int[]{-S / 2 - S, -S, -S / 2, -S});
            if (!full.test(new At(at.x() + 1, at.y(), at.z()))) face(g, c, 0.62, px, py, new int[]{0, S, S, 0}, new int[]{-S / 2, -S, 0, S / 2});
            if (!full.test(new At(at.x(), at.y(), at.z() + 1))) face(g, c, 0.8, px, py, new int[]{0, -S, -S, 0}, new int[]{-S / 2, -S, 0, S / 2});
        }
    }

    private static void face(Graphics2D g, Color c, double lit, int x, int y, int[] xs, int[] ys) {
        Polygon p = new Polygon();
        for (int i = 0; i < 4; i++) p.addPoint(x + xs[i], y + ys[i]);
        g.setColor(new Color((int) (c.getRed() * lit), (int) (c.getGreen() * lit), (int) (c.getBlue() * lit)));
        g.fillPolygon(p);
        g.setColor(new Color(0, 0, 0, 40));
        g.drawPolygon(p);
    }
}
