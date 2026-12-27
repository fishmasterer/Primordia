package dev.primordia.core.battle;

import dev.primordia.core.civ.war.Troop;
import dev.primordia.core.field.FieldLand;
import dev.primordia.core.field.FieldPlace;
import dev.primordia.core.field.FieldPlan;
import dev.primordia.core.field.FieldSize;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.RoundRectangle2D;
import java.awt.image.BufferedImage;
import java.awt.image.DataBufferByte;
import java.io.BufferedOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Draws a simulated battle from above, for people to judge whether it looks like one: {@code ./gradlew battleReplay}. It is a drawing of
 * {@link BattleSim}, not a picture of the game.
 */
public final class BattleReplay {
    static final int WIDE = 1080, HIGH = 1350, TOP = 160, MAP = 1080;
    static final Color[] SIDE = {new Color(0x3F8FE8), new Color(0xE8503A)}, DARK = {new Color(0x143A6B), new Color(0x6E1A10)};
    private static final Color INK = new Color(0x14181C), PAPER = new Color(0xF3EFE4), DIM = new Color(0xB9B4A6);

    private final BattleSim sim;
    private final Battle battle;
    private final BufferedImage land;
    private final double scale;
    private final String title, names[];
    private final List<double[]> fallen = new ArrayList<>();
    private final Map<Fighter, Boolean> down = new HashMap<>();
    /** The part of the field that is shown: its middle and half its width, in blocks. It follows the fight. */
    private double viewX, viewZ, viewHalf;

    BattleReplay(BattleSim sim, FieldPlan plan, String title, String a, String b) {
        this.sim = sim;
        this.battle = sim.battle;
        this.title = title;
        this.names = new String[]{a, b};
        this.scale = 6;
        this.land = land(plan, battle.size, (int) scale);
        viewHalf = battle.size.half();
    }

    // ---- the ground --------------------------------------------------------------------------------------------

    private static int colour(String block) {
        return switch (block) {
            case "grass_block" -> 0x7FA652;
            case "dirt", "coarse_dirt" -> 0x8A6A48;
            case "podzol" -> 0x6E5A34;
            case "gravel" -> 0x8E8A84;
            case "sand" -> 0xDCCF9C;
            case "sandstone", "cut_sandstone" -> 0xD0BF8A;
            case "red_sand" -> 0xBF6A2C;
            case "snow_block" -> 0xF2F6F8;
            case "mud", "packed_mud" -> 0x54483F;
            case "stone", "andesite" -> 0x868686;
            case "cobblestone", "stone_bricks" -> 0x7A7A78;
            case "mossy_cobblestone", "mossy_stone_bricks" -> 0x6E7A5C;
            default -> block.contains("terracotta") ? 0xA9592F : 0x8A8A80;
        };
    }

    /** The field from above, a square of so many pixels for each block, lit from the north-west. */
    static BufferedImage land(FieldPlan plan, FieldSize size, int px) {
        int half = size.half(), wide = size.across;
        int[][] h = new int[wide + 2][wide + 2];
        for (int z = -1; z <= wide; z++) for (int x = -1; x <= wide; x++) h[z + 1][x + 1] = plan.ground(x - half, z - half);
        BufferedImage out = new BufferedImage(wide * px, wide * px, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        boolean snow = plan.place().land().biome.contains("snow");
        for (int z = 0; z < wide; z++) for (int x = 0; x < wide; x++) {
            int y = h[z + 1][x + 1], c;
            boolean ice = plan.frozen(x - half, z - half);
            if (y < FieldPlan.WATER) c = ice ? 0xBCD8EA : FieldPlan.WATER - y > 1 ? 0x2F62A8 : 0x4C86BF;
            else c = snow && plan.block(x - half, z - half, y, 0, 0).equals("grass_block") ? 0xE9EEF1 : colour(plan.block(x - half, z - half, y, 0, 0));
            int up = Math.max(-3, Math.min(3, y - h[z][x] + (y - h[z + 1][x]) + (y - h[z][x + 1])));
            double light = y < FieldPlan.WATER && !ice ? 1 : 1 + up * 0.07 + (y - 70) * 0.012;
            for (FieldPlan.Piece p : plan.pieces(x - half, z - half)) if (p.up() == 2) {
                c = colour(p.block());
                light = 0.72;
            }
            g.setColor(new Color(tone(c >> 16 & 255, light), tone(c >> 8 & 255, light), tone(c & 255, light)));
            g.fillRect(x * px, z * px, px, px);
        }
        // Height lines, every four blocks: hills read at a glance.
        g.setColor(new Color(0, 0, 0, 38));
        for (int z = 0; z < wide; z++) for (int x = 0; x < wide; x++) {
            int y = h[z + 1][x + 1];
            if (y < FieldPlan.WATER) continue;
            if (Math.floorDiv(y, 4) != Math.floorDiv(h[z + 1][x + 2], 4)) g.fillRect((x + 1) * px - 1, z * px, 2, px);
            if (Math.floorDiv(y, 4) != Math.floorDiv(h[z + 2][x + 1], 4)) g.fillRect(x * px, (z + 1) * px - 1, px, 2);
        }
        int leaf = snow ? 0x4F6F5C : plan.place().land().biome.equals("savanna") ? 0x8C9440 : 0x3F6B2E;
        for (int z = -half; z < half; z += 16) for (int x = -half; x < half; x += 16) for (FieldPlan.Tree t : plan.trees(x, z)) {
            double r = (2.1 + ((t.x() * 31 + t.z() * 17) & 7) * 0.12) * px, cx = (t.x() + half + 0.5) * px, cz = (t.z() + half + 0.5) * px;
            g.setColor(new Color(0, 0, 0, 50));
            g.fill(new Ellipse2D.Double(cx - r + px * 0.5, cz - r + px * 0.6, r * 2, r * 2));
            g.setColor(new Color(leaf >> 16 & 255, leaf >> 8 & 255, leaf & 255, 165));
            g.fill(new Ellipse2D.Double(cx - r, cz - r, r * 2, r * 2));
        }
        g.dispose();
        return out;
    }

    private static int tone(int c, double by) {
        return (int) Math.max(0, Math.min(255, c * by));
    }

    // ---- one picture -------------------------------------------------------------------------------------------

    private void follow(boolean first) {
        double lx = 1e9, lz = 1e9, hx = -1e9, hz = -1e9;
        for (Army a : battle.armies()) for (Group g : a.groups()) if (!g.standing.isEmpty() && (!g.broken || a.broken && a.enemy.broken)) {
            lx = Math.min(lx, g.x);
            hx = Math.max(hx, g.x);
            lz = Math.min(lz, g.z);
            hz = Math.max(hz, g.z);
        }
        if (lx > hx || !first && battle.armies().stream().anyMatch(Army::broken)) return; // the chase leaves the picture
        double half = Math.max(40, Math.min(battle.size.half(), Math.max(hx - lx, hz - lz) / 2 + 17)), k = first ? 1 : 0.02, most = battle.size.half();
        viewHalf += (half - viewHalf) * k;
        viewX += ((lx + hx) / 2 - viewX) * k;
        viewZ += ((lz + hz) / 2 - viewZ) * k;
        viewX = Math.max(viewHalf - most, Math.min(most - viewHalf, viewX));
        viewZ = Math.max(viewHalf - most, Math.min(most - viewHalf, viewZ));
    }

    void draw(Graphics2D g, String clock) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        double px = MAP / (2 * viewHalf);
        AffineTransform was = g.getTransform();
        g.setClip(0, TOP, MAP, MAP);
        g.translate(MAP / 2.0 - viewX * px, TOP + MAP / 2.0 - viewZ * px);
        AffineTransform ground = new AffineTransform();
        ground.scale(px / scale, px / scale);
        ground.translate(-battle.size.half() * scale, -battle.size.half() * scale);
        g.drawImage(land, ground, null);
        // Those who fell stay where they fell, and are dim.
        for (Army a : battle.armies()) for (Fighter f : a.fighters()) if (f.fallen() && down.putIfAbsent(f, true) == null) fallen.add(new double[]{f.x, f.z, a.id});
        for (double[] d : fallen) {
            g.setColor(new Color(DARK[(int) d[2]].getRed(), DARK[(int) d[2]].getGreen(), DARK[(int) d[2]].getBlue(), 130));
            double r = 0.5 * px;
            g.setStroke(new BasicStroke((float) (0.28 * px)));
            g.draw(new Line2D.Double(d[0] * px - r, d[1] * px - r, d[0] * px + r, d[1] * px + r));
            g.draw(new Line2D.Double(d[0] * px - r, d[1] * px + r, d[0] * px + r, d[1] * px - r));
        }
        for (int i = sim.shots.size() - 1; i >= 0 && battle.now() - sim.shots.get(i).tick() < 14; i--) {
            BattleSim.Shot s = sim.shots.get(i);
            double t = (battle.now() - s.tick()) / 14.0, u = Math.max(0, t - 0.25);
            g.setColor(new Color(255, 246, 190, 230));
            g.setStroke(new BasicStroke((float) Math.max(2, 0.22 * px)));
            g.draw(new Line2D.Double((s.x() + (s.tx() - s.x()) * u) * px, (s.z() + (s.tz() - s.z()) * u) * px, (s.x() + (s.tx() - s.x()) * t) * px, (s.z() + (s.tz() - s.z()) * t) * px));
        }
        for (Army a : battle.armies()) for (Fighter f : a.fighters()) if (f.up()) body(g, f, px);
        List<double[]> taken = new ArrayList<>();
        for (Army a : battle.armies()) if (!a.mob) for (Group o : a.groups()) if (!o.standing.isEmpty() && (!o.broken || battle.now() - o.brokeAt < 160)) banner(g, o, px, taken);
        g.setTransform(was);
        g.setClip(null);
        head(g, clock);
        foot(g);
    }

    private void body(Graphics2D g, Fighter f, double px) {
        double r = Math.max(5.5, f.body * 0.58 * px) * (f.captain() ? 1.25 : 1), x = f.x * px, z = f.z * px;
        boolean ran = f.runs() || f.group == null ? f.army.broken : f.group.broken;
        AffineTransform was = g.getTransform();
        g.translate(x, z);
        g.rotate(Math.atan2(f.faceZ, f.faceX));
        Path2D p = new Path2D.Double(); // a blunt arrow: which way it faces is what matters
        p.moveTo(r * 1.45, 0);
        p.lineTo(r * 0.2, r);
        p.lineTo(-r, r * 0.8);
        p.lineTo(-r, -r * 0.8);
        p.lineTo(r * 0.2, -r);
        p.closePath();
        Color c = SIDE[f.army.id];
        if (ran) c = new Color(c.getRed(), c.getGreen(), c.getBlue(), 120);
        g.setColor(c);
        g.fill(p);
        g.setColor(f.captain() || f.leader() ? new Color(0xFFE27A) : new Color(DARK[f.army.id].getRed(), DARK[f.army.id].getGreen(), DARK[f.army.id].getBlue(), ran ? 90 : 255));
        g.setStroke(new BasicStroke((float) Math.max(1.2, (f.leader() ? 0.3 : 0.16) * px)));
        g.draw(p);
        g.setTransform(was);
    }

    static String name(Group g) {
        return switch (g.type) {
            case LINE -> g.has(Troop.Trait.SHIELDED) ? "Shields" : g.has(Troop.Trait.BRACED) ? "Horns" : "Line";
            case SHOCK -> "Maulers";
            case SKIRMISHERS -> "Throwers";
            case SHOTS -> "Shooters";
            case RIDERS -> "Runners";
            case HEAVY_RIDERS -> "Rammers";
            case RUNNING_SHOTS -> "Running shots";
        };
    }

    /** A group's banner: what it is, how many stand, what it is doing, and its nerve. It stands clear of the other banners and of the fighters. */
    private void banner(Graphics2D g, Group o, double px, List<double[]> taken) {
        String name = name(o) + " " + o.count(), doing = o.broken ? "Broken" : o.job().displayName;
        Font big = new Font("SansSerif", Font.BOLD, 20), small = new Font("SansSerif", Font.PLAIN, 19);
        FontMetrics fb = g.getFontMetrics(big), fs = g.getFontMetrics(small);
        int w = Math.max(fb.stringWidth(name), fs.stringWidth(doing)) + 16, h = 55;
        double side = o.army.home.z != 0 ? o.army.home.z : 1, bx = o.x * px, by = o.z * px;
        double left = (viewX - viewHalf) * px + 4, right = (viewX + viewHalf) * px - w - 4, top = (viewZ - viewHalf) * px + 4, low = (viewZ + viewHalf) * px - h - 4;
        double x = 0, y = 0, least = 1e18;
        for (int up = 0; up < 6; up++) for (int across = -3; across <= 3; across++) {
            double tx = Math.max(left, Math.min(right, bx - w / 2.0 + across * 62)), ty = Math.max(top, Math.min(low, by + side * (52 + up * 40) - h / 2.0));
            double bad = Math.hypot(tx + w / 2.0 - bx, ty + h / 2.0 - by);
            for (double[] t : taken) if (tx < t[0] + t[2] + 4 && t[0] < tx + w + 4 && ty < t[1] + h + 4 && t[1] < ty + h + 4) bad += 900;
            for (Army a : battle.armies()) for (Fighter f : a.fighters()) if (f.up() && f.x * px > tx - 6 && f.x * px < tx + w + 6 && f.z * px > ty - 6 && f.z * px < ty + h + 6) bad += 45;
            double[] was = at.get(o); // stays where it was, unless there is a good reason
            if (was != null) bad += 0.5 * Math.hypot(tx - bx - was[0], ty - by - was[1]);
            if (bad < least) {
                least = bad;
                x = tx;
                y = ty;
            }
        }
        double[] was = at.get(o);
        if (was != null) { // and moves there smoothly
            x = bx + was[0] + (x - bx - was[0]) * 0.2;
            y = by + was[1] + (y - by - was[1]) * 0.2;
        }
        at.put(o, new double[]{x - bx, y - by});
        taken.add(new double[]{x, y, w});
        if (!o.broken) {
            g.setStroke(new BasicStroke(2));
            g.setColor(new Color(255, 255, 255, 110));
            g.draw(new Line2D.Double(x + w / 2.0, y + h / 2.0 < by ? y + h : y, bx, by));
        }
        g.setColor(new Color(DARK[o.army.id].getRed(), DARK[o.army.id].getGreen(), DARK[o.army.id].getBlue(), o.broken ? 120 : 215));
        g.fill(new RoundRectangle2D.Double(x, y, w, h, 9, 9));
        g.setColor(o.broken ? DIM : Color.WHITE);
        g.setFont(big);
        g.drawString(name, (float) x + 8, (float) y + 20);
        g.setFont(small);
        g.setColor(o.broken ? DIM : new Color(0xFFE9A8));
        g.drawString(doing, (float) x + 8, (float) y + 40);
        g.setColor(new Color(0, 0, 0, 120));
        g.fill(new RoundRectangle2D.Double(x + 8, y + 46, w - 16, 5, 4, 4));
        g.setColor(o.nerve() > 50 ? new Color(0x8FE07A) : o.nerve() > 25 ? new Color(0xF2C14E) : new Color(0xFF7A66));
        g.fill(new RoundRectangle2D.Double(x + 8, y + 46, (w - 16) * o.nerve() / 100, 5, 4, 4));
    }

    private final Map<Group, double[]> at = new HashMap<>();

    private void head(Graphics2D g, String clock) {
        g.setColor(INK);
        g.fillRect(0, 0, WIDE, TOP);
        g.setColor(PAPER);
        g.setFont(new Font("SansSerif", Font.BOLD, 34));
        g.drawString(title, 24, 46);
        g.setFont(new Font("SansSerif", Font.PLAIN, 24));
        g.setColor(DIM);
        g.drawString(clock, WIDE - 24 - g.getFontMetrics().stringWidth(clock), 44);
        for (Army a : battle.armies()) {
            int x = a.id == 0 ? 24 : WIDE / 2 + 12, w = WIDE / 2 - 36;
            g.setFont(new Font("SansSerif", Font.BOLD, 26));
            g.setColor(SIDE[a.id]);
            String plan = a.broken ? "Broken, running" : a.mob ? "No plan: each to the nearest" : a.plan() == null ? "" : a.plan().displayName;
            g.drawString(names[a.id] + "  " + a.up(), x, 88);
            g.setColor(PAPER);
            g.setFont(new Font("SansSerif", Font.PLAIN, 26));
            g.drawString(plan, x, 120);
            g.setColor(new Color(0x343A40));
            g.fillRect(x, 134, w, 12);
            g.setColor(SIDE[a.id]);
            g.fillRect(x, 134, (int) (w * a.nerve() / 100), 12);
        }
    }

    private void foot(Graphics2D g) {
        int y = TOP + MAP;
        g.setColor(INK);
        g.fillRect(0, y, WIDE, HIGH - y);
        Battle.Note last = null, before = null;
        for (Battle.Note n : battle.notes()) if (n.tick() > 40 && battle.now() - n.tick() < 400 && !(n.kind().equals("captain"))) {
            before = last;
            last = n;
        }
        g.setFont(new Font("SansSerif", Font.PLAIN, 27));
        int line = y + 34;
        for (Battle.Note n : new Battle.Note[]{before, last}) if (n != null) {
            g.setColor(SIDE[n.army().id]);
            String s = names[n.army().id] + ": " + switch (n.kind()) {
                case "plan" -> "changes plan to “" + n.text() + "”";
                case "broke" -> name(n.group()) + (n.group().standing.isEmpty() ? " are wiped out" : " break and run");
                case "rally" -> name(n.group()) + " stand again";
                case "leader" -> "the leader is down";
                default -> "the army breaks and runs";
            };
            g.drawString(s, 24, line);
            line += 32;
        }
        g.setColor(DIM);
        g.setFont(new Font("SansSerif", Font.PLAIN, 21));
        g.drawString("Simulation drawn from above, not the game. Bars show Nerve.", 24, HIGH - 14);
    }

    // ---- many pictures -----------------------------------------------------------------------------------------

    static String clock(int tick) {
        return tick / 1200 + ":" + String.format("%02d", tick / 20 % 60);
    }

    static void rgb(byte[] bgr, byte[] rgb) {
        for (int i = 0; i < bgr.length; i += 3) {
            rgb[i] = bgr[i + 2];
            rgb[i + 1] = bgr[i + 1];
            rgb[i + 2] = bgr[i];
        }
    }

    /** Writes the battle as raw pictures, one every so many ticks, until a few seconds after its end. */
    static void film(BattleReplay r, OutputStream to, int every, int most) throws IOException {
        BufferedImage img = new BufferedImage(WIDE, HIGH, BufferedImage.TYPE_3BYTE_BGR);
        Graphics2D g = img.createGraphics();
        byte[] data = ((DataBufferByte) img.getRaster().getDataBuffer()).getData(), rgb = new byte[data.length];
        while (r.battle.now() < 300) r.sim.tick(); // the first steps are the same in every battle
        r.follow(true);
        int after = 0;
        while (r.battle.now() < most && after < 110) {
            for (int i = 0; i < every && !r.battle.over(); i++) r.sim.tick();
            if (r.battle.over() || r.battle.armies().stream().anyMatch(Army::broken)) after++;
            r.follow(false);
            r.draw(g, clock(r.battle.now()));
            rgb(data, rgb);
            to.write(rgb);
        }
    }

    /** Stills of one battle side by side, for looking at while working on it. */
    static void sheet(BattleReplay r, File out, int from, int every, int across, int count) throws IOException {
        BufferedImage all = new BufferedImage(WIDE / 2 * across, HIGH / 2 * ((count + across - 1) / across), BufferedImage.TYPE_INT_RGB);
        Graphics2D a = all.createGraphics();
        a.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        BufferedImage img = new BufferedImage(WIDE, HIGH, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = img.createGraphics();
        r.follow(true);
        for (int i = 0; i < count; i++) {
            int until = from + i * every;
            while (r.battle.now() < until && !r.battle.over()) {
                r.sim.tick();
                if (r.battle.now() % 3 == 0) r.follow(false);
            }
            r.draw(g, clock(r.battle.now()));
            a.drawImage(img, i % across * WIDE / 2, i / across * HIGH / 2, WIDE / 2, HIGH / 2, null);
        }
        ImageIO.write(all, "png", out);
    }

    // ---- the films ---------------------------------------------------------------------------------------------

    /** A battle worth showing: where, who and with what plans; null leaves the plan to the commander. */
    private record Film(String key, String title, FieldPlace place, String blue, String red, boolean mob, Plan bluePlan, Plan redPlan, long seed) {}

    private static final Film[] FILMS = {
            new Film("old", "Battle AI against the old way", Fights.place(FieldLand.SAVANNA, 0.2, false, 0.1, 14), Fights.MIXED, Fights.MIXED, true, Plan.HAMMER_AND_ANVIL, null, 2),
            new Film("hammer", "Hammer and anvil meets Push together", Fights.place(FieldLand.SAVANNA, 0.2, false, 0.1, 14), Fights.MIXED, Fights.MIXED, false, Plan.HAMMER_AND_ANVIL, Plan.PUSH_TOGETHER, 100),
            new Film("crossing", "Push together meets Hold the crossing", Fights.place(FieldLand.MEADOW, 0.3, true, 0.3, 21), Fights.MIXED, Fights.WALL, false, Plan.PUSH_TOGETHER, Plan.HOLD_THE_CROSSING, 1),
    };

    /** Takes raw pictures and makes an MP4 of them. */
    static Process ffmpeg(String out) throws IOException {
        return new ProcessBuilder("ffmpeg", "-y", "-loglevel", "error", "-f", "rawvideo", "-pix_fmt", "rgb24", "-s", WIDE + "x" + HIGH, "-r", "24", "-i", "-",
                "-c:v", "libx264", "-preset", "fast", "-crf", "27", "-pix_fmt", "yuv420p", "-movflags", "+faststart", out).redirectError(ProcessBuilder.Redirect.INHERIT).start();
    }

    /** {@code out.mp4 all|key|close [stills.png]}: films to an MP4 a phone plays, or with a third argument makes stills only. */
    public static void main(String[] args) throws Exception {
        if (args[1].equals("close")) {
            CloseReplay.make(args[0], args.length > 2 ? new File(args[2]) : null);
            return;
        }
        Process ffmpeg = args.length > 2 ? null : ffmpeg(args[0]);
        try (OutputStream to = ffmpeg == null ? OutputStream.nullOutputStream() : new BufferedOutputStream(ffmpeg.getOutputStream(), 1 << 20)) {
            for (Film f : FILMS) if (args[1].equals("all") || args[1].equals(f.key)) {
                BattleSim sim = Fights.of(f.place, new Fights.Side("a", f.blue, 5, 0.5, true, false), new Fights.Side("b", f.red, 5, 0.5, false, f.mob), f.seed);
                if (f.bluePlan != null) sim.battle.plan(sim.battle.armies().get(0), f.bluePlan);
                if (f.redPlan != null) sim.battle.plan(sim.battle.armies().get(1), f.redPlan);
                BattleReplay r = new BattleReplay(sim, FieldPlan.of(f.place), f.title, "Blue", f.mob ? "Red, the old way" : "Red");
                if (args.length > 2) sheet(r, new File(args[2]), 500, 180, 4, 12);
                else film(r, to, 4, 3600);
                System.out.println(f.title + ": " + Fights.run(sim, args.length > 2));
            }
        }
        if (ffmpeg != null && ffmpeg.waitFor() != 0) throw new IOException("ffmpeg failed");
    }
}
