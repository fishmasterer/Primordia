package dev.primordia.core.battle;

import dev.primordia.core.field.FieldLand;
import dev.primordia.core.field.FieldPlace;
import dev.primordia.core.field.FieldPlan;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.List;

/** The same two lines meeting close up, one above the other: how soldiers fought before {@link Melee} and {@link Fear}, and how they do now. */
final class CloseReplay {
    private static final int W = BattleReplay.WIDE, H = BattleReplay.HIGH, HEAD = 84, BAR = 50, FOOT = 126, PANEL = (H - HEAD - FOOT) / 2, VIEW = PANEL - BAR;
    private static final Color INK = new Color(0x14181C), PAPER = new Color(0xF3EFE4), DIM = new Color(0xB9B4A6), GUARD = new Color(0xFFF3B0), WIND = new Color(0xFF9F2E);
    private static final String TROOPS = "platebearers:12 longhorns:12";
    /** Blocks across the picture, and ticks shown before and after the lines meet. */
    private static final double ACROSS = 29;
    private static final int BEFORE = 50, AFTER = 980;

    private final BattleSim sim;
    private final Battle battle;
    private final BufferedImage land;
    private final List<double[]> fallen = new ArrayList<>();
    private double x, z;

    private CloseReplay(FieldPlace place, BufferedImage land, boolean timed, int seed) {
        this.land = land;
        BattleSim first = start(place, timed, seed);
        while (first.battle.metAt() > 100_000) first.tick();
        double[] at = middle(first.battle);
        sim = start(place, timed, seed); // the same battle, stopped a little earlier
        while (sim.battle.now() < first.battle.now() - BEFORE) sim.tick();
        battle = sim.battle;
        x = at[0];
        z = at[1];
    }

    private static BattleSim start(FieldPlace place, boolean timed, int seed) {
        BattleSim s = Fights.of(place, new Fights.Side("a", TROOPS, 5, 0.5, true, false), new Fights.Side("b", TROOPS, 5, 0.5, true, false), seed);
        for (Army a : s.battle.armies()) {
            a.timed = timed;
            s.battle.plan(a, Plan.PUSH_TOGETHER);
        }
        return s;
    }

    /** Where it is thickest: the middle of those who have a foe close by. */
    private static double[] middle(Battle b) {
        double x = 0, z = 0;
        int n = 0;
        for (Army a : b.armies()) for (Fighter f : a.fighters()) if (f.up() && f.foe != null && f.off(f.foe) < 5) {
            x += f.x;
            z += f.z;
            n++;
        }
        return n < 4 ? null : new double[]{x / n, z / n};
    }

    private void tick() {
        if (battle.over()) return;
        List<Fighter> up = new ArrayList<>();
        for (Army a : battle.armies()) for (Fighter f : a.fighters()) if (f.up()) up.add(f);
        sim.tick();
        for (Fighter f : up) if (f.fallen()) fallen.add(new double[]{f.x, f.z, f.army.id});
        if (battle.armies().stream().anyMatch(Army::broken)) return; // the chase leaves the picture
        double[] to = middle(battle);
        if (to != null) {
            x += (to[0] - x) * 0.012;
            z += (to[1] - z) * 0.012;
        }
    }

    private void draw(Graphics2D g, int top, String title) {
        g.setColor(INK);
        g.fillRect(0, top, W, BAR);
        g.setFont(new Font("SansSerif", Font.BOLD, 28));
        g.setColor(PAPER);
        g.drawString(title, 24, top + 35);
        g.setFont(new Font("SansSerif", Font.PLAIN, 25));
        int at = W - 24;
        for (int i = 1; i >= 0; i--) {
            Army a = battle.armies().get(i);
            int runs = 0, holds = 0;
            for (Fighter f : a.fighters()) if (f.up() && !f.leader()) if (f.runs() || f.group().broken()) runs++;
            else holds++;
            String s = (i == 0 ? "Blue " : "Red ") + holds + " fighting, " + runs + " running";
            at -= g.getFontMetrics().stringWidth(s);
            g.setColor(BattleReplay.SIDE[i]);
            g.drawString(s, at, top + 35);
            at -= 28;
        }
        double px = W / ACROSS;
        AffineTransform was = g.getTransform();
        g.setClip(0, top + BAR, W, VIEW);
        g.translate(W / 2.0 - x * px, top + BAR + VIEW / 2.0 - z * px);
        AffineTransform ground = new AffineTransform();
        ground.scale(px / 6, px / 6);
        ground.translate(-battle.size.half() * 6, -battle.size.half() * 6);
        g.drawImage(land, ground, null);
        for (double[] d : fallen) {
            Color c = BattleReplay.DARK[(int) d[2]];
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 120));
            g.setStroke(new BasicStroke((float) (0.2 * px)));
            double r = 0.32 * px;
            g.draw(new Line2D.Double(d[0] * px - r, d[1] * px - r, d[0] * px + r, d[1] * px + r));
            g.draw(new Line2D.Double(d[0] * px - r, d[1] * px + r, d[0] * px + r, d[1] * px - r));
        }
        for (Army a : battle.armies()) for (Fighter f : a.fighters()) if (f.up()) body(g, f, px);
        g.setTransform(was);
        g.setClip(null);
    }

    private void body(Graphics2D g, Fighter f, double px) {
        int now = battle.now();
        boolean ran = f.runs() || (f.group() == null ? f.army.broken() : f.group().broken());
        double r = f.body * 0.46 * px;
        AffineTransform was = g.getTransform();
        g.translate(f.x * px, f.z * px);
        g.rotate(Math.atan2(f.faceZ, f.faceX));
        double lean = f.winding(now) > 0 ? -0.22 * f.winding(now) * px : f.lands ? 0.3 * px : 0;
        g.translate(lean, 0);
        Path2D p = new Path2D.Double();
        p.moveTo(r * 1.4, 0);
        p.lineTo(r * 0.25, r);
        p.lineTo(-r, r * 0.85);
        p.lineTo(-r, -r * 0.85);
        p.lineTo(r * 0.25, -r);
        p.closePath();
        Color c = BattleReplay.SIDE[f.army.id], d = BattleReplay.DARK[f.army.id];
        double well = Math.max(0, f.health / f.whole);
        c = new Color(mix(d.getRed(), c.getRed(), well), mix(d.getGreen(), c.getGreen(), well), mix(d.getBlue(), c.getBlue(), well), ran ? 125 : 255); // the darker, the worse hurt
        g.setColor(now - sim.hitAt.getOrDefault(f, -99) < 4 ? Color.WHITE : c);
        g.fill(p);
        g.setStroke(new BasicStroke((float) (0.08 * px)));
        g.setColor(f.captain() || f.leader() ? new Color(0xFFE27A) : new Color(d.getRed(), d.getGreen(), d.getBlue(), ran ? 110 : 255));
        g.draw(p);
        if (f.winding(now) > 0) { // drawn round it as the blow comes
            g.setColor(WIND);
            g.setStroke(new BasicStroke((float) (0.13 * px), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double o = r * 1.45, w = 150 * f.winding(now);
            g.draw(new Arc2D.Double(-o, -o, 2 * o, 2 * o, 180 - w / 2, w, Arc2D.OPEN));
        }
        boolean turned = now - sim.turnedAt.getOrDefault(f, -99) < 6;
        if (f.guards(now) || turned) {
            g.setColor(turned ? Color.WHITE : GUARD);
            g.setStroke(new BasicStroke((float) ((turned ? 0.24 : 0.15) * px), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            double o = r * 1.7;
            g.draw(new Arc2D.Double(-o, -o, 2 * o, 2 * o, -48, 96, Arc2D.OPEN));
        }
        g.setTransform(was);
    }

    private static int mix(int a, int b, double t) {
        return (int) Math.round(a + (b - a) * t);
    }

    private static void frame(Graphics2D g, CloseReplay old, CloseReplay now, int tick) {
        g.setColor(INK);
        g.fillRect(0, 0, W, H);
        g.setColor(PAPER);
        g.setFont(new Font("SansSerif", Font.BOLD, 34));
        g.drawString("Close fighting, before and after", 24, 54);
        g.setFont(new Font("SansSerif", Font.PLAIN, 25));
        g.setColor(DIM);
        String clock = tick < BEFORE ? "Lines closing" : (tick - BEFORE) / 20 + " s after they meet";
        g.drawString(clock, W - 24 - g.getFontMetrics().stringWidth(clock), 52);
        old.draw(g, HEAD, "Before");
        now.draw(g, HEAD + PANEL, "After");
        int y = H - FOOT + 38;
        g.setFont(new Font("SansSerif", Font.PLAIN, 25));
        g.setStroke(new BasicStroke(5, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(WIND);
        g.draw(new Arc2D.Double(24, y - 22, 28, 28, 105, 150, Arc2D.OPEN));
        g.setColor(GUARD);
        g.draw(new Arc2D.Double(262, y - 22, 28, 28, -48, 96, Arc2D.OPEN));
        g.setColor(BattleReplay.DARK[0]);
        g.fill(new Ellipse2D.Double(470, y - 20, 24, 24));
        g.setColor(new Color(0x3F, 0x8F, 0xE8, 125));
        g.fill(new Ellipse2D.Double(690, y - 20, 24, 24));
        g.setColor(PAPER);
        g.drawString("winding up", 64, y);
        g.drawString("guarding", 304, y);
        g.drawString("badly hurt", 506, y);
        g.drawString("running away", 726, y);
        g.setColor(DIM);
        g.setFont(new Font("SansSerif", Font.PLAIN, 22));
        g.drawString("Simulation drawn from above, not the game. Same troops and same ground in both.", 24, H - 30);
    }

    /** Films it, or with stills makes a sheet of nine moments. */
    static void make(String out, File stills) throws Exception {
        FieldPlace place = Fights.place(FieldLand.MEADOW, 0.1, false, 0.05, 14);
        BufferedImage land = BattleReplay.land(FieldPlan.of(place), dev.primordia.core.field.FieldSize.of(48), 6);
        CloseReplay old = new CloseReplay(place, land, true, 22), now = new CloseReplay(place, land, false, 22);
        BufferedImage img = new BufferedImage(W, H, BufferedImage.TYPE_3BYTE_BGR);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        byte[] data = ((DataBufferByte) img.getRaster().getDataBuffer()).getData(), rgb = new byte[data.length];
        BufferedImage sheet = new BufferedImage(W * 3 / 2, H * 3 / 2, BufferedImage.TYPE_INT_RGB);
        Process ffmpeg = stills == null ? BattleReplay.ffmpeg(out) : null;
        try (OutputStream to = ffmpeg == null ? OutputStream.nullOutputStream() : new BufferedOutputStream(ffmpeg.getOutputStream(), 1 << 20)) {
            for (int t = 0, n = 0; t < BEFORE + AFTER; t++) {
                old.tick();
                now.tick();
                boolean still = t % 100 == 60;
                if (stills != null && !still) continue;
                frame(g, old, now, t);
                if (stills == null) {
                    BattleReplay.rgb(data, rgb);
                    to.write(rgb);
                } else if (n < 9) {
                    Graphics2D s = sheet.createGraphics();
                    s.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
                    s.drawImage(img, n % 3 * W / 2, n / 3 * H / 2, W / 2, H / 2, null);
                    n++;
                }
            }
        }
        if (stills != null) ImageIO.write(sheet, "png", stills);
        else if (ffmpeg.waitFor() != 0) throw new IOException("ffmpeg failed");
    }
}
