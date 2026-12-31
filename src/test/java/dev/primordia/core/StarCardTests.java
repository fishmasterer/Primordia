package dev.primordia.core;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.primordia.core.galaxy.EmpireGen;
import dev.primordia.core.galaxy.Galaxy;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.StarBars;
import dev.primordia.core.voyage.StarBars.Door;
import dev.primordia.core.voyage.StarCardPlan;
import dev.primordia.core.voyage.StarCardPlan.Line;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.ToDoubleFunction;

/**
 * The card for a star, laid out as the game does with the widths of its own letters, the longest names there are and every line it can say,
 * at the smallest window, a phone's and a computer's: no words leave their room, and none cross.
 */
public final class StarCardTests {
    private static final Path ASSETS = Path.of("src/main/resources/assets/primordia");
    private static final String P = "primordia.ui.voyage.win.";
    private static final double[][] SIZES = {{320, 240}, {427, 240}, {480, 270}, {640, 360}, {854, 480}, {960, 540}};
    private static int passed, failed;
    private static JsonObject lang;
    private static ToDoubleFunction<String> body, title;
    /** The longest name a star's world has. */
    private static String world;

    public static void main(String[] args) throws IOException {
        lang = JsonParser.parseString(Files.readString(ASSETS.resolve("lang/en_us.json"))).getAsJsonObject();
        body = font("body", 9, s -> s.length() * 6.0);
        title = font("title", 12, body);
        leads();
        String star = longest(starNames(), title), of = longest(empires(), body), spice = longest(java.util.Arrays.stream(Spice.values()).map(s -> lang.get("item.primordia." + s.id).getAsString()).toList(), body);
        world = longest(starNames(), body) + " VIII";
        for (double[] size : SIZES) lay(size[0], size[1], star, of, spice);
        System.out.println("StarCardTests: " + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }

    static void leads() {
        Door o = Door.OPEN, h = Door.HALF, s = Door.SHUT;
        check("the card opens on the bar furthest along", StarBars.leading(new int[]{0, 0, 62}, new Door[]{o, o, s}) == 2);
        check("of equal bars on the door most open", StarBars.leading(new int[]{0, 0, 0}, new Door[]{s, h, s}) == 1);
        check("and else on the first", StarBars.leading(new int[]{0, 0, 0}, new Door[]{h, h, h}) == 0);
    }

    private static void lay(double w, double h, String star, String of, String spice) {
        String at = (int) w + "x" + (int) h + ": ";
        boolean small = new StarCardPlan(w, h, body).small;
        List<String> golds = lines("card.do.", spice), firsts = lines("card.first.", spice), seconds = lines("card.second.", spice);
        // Why the ship can't go stands in place of the second line, beside the shorter buttons of a ship that is elsewhere.
        for (String k : lang.keySet()) if (k.startsWith("primordia.ui.voyage.chart.why_hop.")) seconds.add(lang.get(k).getAsString());
        String plain = say("card.do.talk");
        for (String gold : golds) {
            boolean two = gold.equals(say("card.do.city"));
            StarCardPlan p = new StarCardPlan(w, h, body);
            double back = body.applyAsDouble(say("card.back")), on = body.applyAsDouble(say("card.worlds"));
            double[][] words = p.words(back, on), buttons = p.buttons(button(gold), two ? button(plain) : 0);
            List<Box> fixed = new ArrayList<>(List.of(new Box("back", words[0][0], words[0][1], back, 9), new Box("worlds", words[1][0], words[1][1], on, 9), new Box(gold, buttons[0][0], buttons[0][1], button(gold), 14)));
            if (two) fixed.add(new Box(plain, buttons[1][0], buttons[1][1], button(plain), 14));

            List<Line> all = new ArrayList<>();
            List<Line> right = p.standing("Friendly", brief(small, "card.standing"));
            all.addAll(right);
            all.addAll(p.head(star, title.applyAsDouble(star), brief(small, "card.head.of", of, "12"), longest(List.of(brief(small, "card.head.win", "88"), brief(small, "card.head.first")), body), right.stream().mapToDouble(Line::w).max().orElse(0) + 12));
            if (!small) all.add(p.over(longest(List.of(say("card.win", star), say("card.win.people", star)), body)));
            String hint = longest(lines("card.hint.", spice), body);
            for (int i = 0; i < 3; i++) all.addAll(p.way(i, "Influence", "100", hint));
            all.addAll(p.way(0, say("card.friends"), "100", hint).subList(0, 1));
            List<Box> boxes = new ArrayList<>(fixed);
            for (Line l : all) boxes.add(room(at, l));
            boxes.remove(boxes.size() - 1); // a people's one bar stands where the first of three does
            sound(at + gold, boxes, w, h);
            double[] track = p.track(0, body.applyAsDouble("Influence"));
            check(at + "a bar has a length", track[2] > 60);

            for (String first : firsts) for (String second : seconds) {
                List<Line> about = p.about("Influence", first, second);
                check(at + "no more than three rows: " + first + " / " + second, about.size() <= 3);
                List<Box> with = new ArrayList<>(boxes);
                for (Line l : about) with.add(room(at, l));
                sound(at + gold + " / " + first + " / " + second, with, w, h);
            }
        }
        // The tags, all wanting one place, and at the corners.
        String tag = longest(lines("card.tag.", spice), body);
        for (double[] want : new double[][]{{w / 2, h / 2}, {0, 0}, {w, h}, {w, 0}}) {
            StarCardPlan p = new StarCardPlan(w, h, body);
            List<StarCardPlan.Tag> tags = new ArrayList<>();
            for (int i = 0; i < 3; i++) {
                StarCardPlan.Tag t = p.tag(i, want[0], want[1], "Influence: half open", tag, tags);
                if (i == 0) check(at + "the picked way always has its tag", t != null);
                if (t != null) tags.add(t);
            }
            check(at + "a computer has room for all three", small || tags.size() == 3);
            List<Box> boxes = new ArrayList<>();
            for (var t : tags) boxes.add(new Box("tag " + t.way(), t.x(), t.y(), t.w(), t.h()));
            boxes.add(new Box("the head", 0, 0, w, small ? 35 : 42));
            if (small) boxes.add(new Box("the words at the right", w - 9 - body.applyAsDouble(say("card.back")), 36, body.applyAsDouble(say("card.back")), 22));
            boxes.add(new Box("the foot", 0, p.foot(), w, h - p.foot()));
            sound(at + "tags", boxes, w, h);
        }
    }

    // ---- boxes ---------------------------------------------------------------------------------------------------------------

    private record Box(String name, double x, double y, double w, double h) {}

    private static Box room(String at, Line l) {
        check(at + "\"" + l.text() + "\" is " + l.w() + " wide and has " + l.room(), l.w() <= l.room() + 0.01);
        return new Box(l.text(), l.x(), l.y(), l.w(), StarCardPlan.LINE);
    }

    private static void sound(String at, List<Box> boxes, double w, double h) {
        String bad = "";
        for (int i = 0; i < boxes.size(); i++) {
            Box a = boxes.get(i);
            if (a.x < 0 || a.y < 0 || a.x + a.w > w + 0.01 || a.y + a.h > h + 0.01) bad += " [" + a.name + "] leaves the window;";
            for (Box b : boxes.subList(i + 1, boxes.size()))
                if (a.x < b.x + b.w && b.x < a.x + a.w && a.y < b.y + b.h && b.y < a.y + a.h) bad += " [" + a.name + "] crosses [" + b.name + "];";
        }
        check(at + bad, bad.isEmpty());
    }

    // ---- words ---------------------------------------------------------------------------------------------------------------

    private static double button(String s) { return body.applyAsDouble(s) + 15; }

    private static String say(String key, String... args) {
        String s = lang.get(P + key).getAsString();
        for (String a : args) s = s.replaceFirst("%(\\d\\$)?s", a);
        return s;
    }

    private static String brief(boolean small, String key, String... args) { return say(small ? key + ".short" : key, args); }

    /** Every line whose key starts so, with the longest there can be put in. */
    private static List<String> lines(String start, String spice) {
        List<String> out = new ArrayList<>();
        for (String k : lang.keySet()) if (k.startsWith(P + start)) out.add(lang.get(k).getAsString().replaceAll("%(\\d\\$)?s", k.contains("trade.craves") || k.endsWith("second.trade") ? spice : k.contains("second.hq.") ? world : "88"));
        check("there are lines at " + start, !out.isEmpty());
        return out;
    }

    private static String longest(List<String> all, ToDoubleFunction<String> font) {
        return all.stream().max(java.util.Comparator.comparingDouble(font)).orElseThrow();
    }

    private static List<String> starNames() {
        List<String> out = new ArrayList<>();
        for (long seed = 1; seed <= 6; seed++) Galaxy.generate(seed, 300).stars().forEach(s -> out.add(s.name()));
        return out;
    }

    private static List<String> empires() throws IOException {
        List<String> out = new ArrayList<>();
        try (var files = Files.walk(Path.of("src/main/resources/data"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".json") && p.getParent().getFileName().toString().startsWith("empire")).toList()) {
                JsonObject o = JsonParser.parseString(Files.readString(f)).getAsJsonObject();
                if (o.has("name")) out.add(o.get("name").getAsString());
                if (o.has("names")) for (JsonElement n : (JsonArray) o.get("names")) out.add(n.getAsString());
            }
        }
        check("the written empires were found", !out.isEmpty());
        for (long seed = 1; seed <= 6; seed++) EmpireGen.generate(Galaxy.generate(seed, 300), seed, Map.of()).values().forEach(r -> out.add(r.empire().name()));
        return out;
    }

    /** How the game measures a bitmap font of the mod's: to the last column with ink, and one more. */
    private static ToDoubleFunction<String> font(String name, int height, ToDoubleFunction<String> other) throws IOException {
        JsonArray providers = JsonParser.parseString(Files.readString(ASSETS.resolve("font/" + name + ".json"))).getAsJsonObject().getAsJsonArray("providers");
        Map<Integer, Double> wide = new HashMap<>();
        for (JsonElement e : providers) {
            JsonObject p = e.getAsJsonObject();
            if (p.get("type").getAsString().equals("space")) p.getAsJsonObject("advances").entrySet().forEach(a -> wide.put(a.getKey().codePointAt(0), a.getValue().getAsDouble()));
            if (!p.get("type").getAsString().equals("bitmap")) continue;
            BufferedImage img = ImageIO.read(ASSETS.resolve("textures/font/" + name + ".png").toFile());
            JsonArray rows = p.getAsJsonArray("chars");
            int cols = rows.get(0).getAsString().length(), cw = img.getWidth() / cols, ch = img.getHeight() / rows.size();
            for (int r = 0; r < rows.size(); r++) for (int c = 0; c < cols; c++) {
                int code = rows.get(r).getAsString().charAt(c), last = 0;
                if (code == 0) continue;
                for (int x = 0; x < cw; x++) for (int y = 0; y < ch; y++) if (img.getRGB(c * cw + x, r * ch + y) >>> 24 != 0) last = x + 1;
                wide.put(code, Math.floor(0.5 + last * (double) height / ch) + 1);
            }
        }
        return s -> s.codePoints().mapToDouble(c -> wide.containsKey(c) ? wide.get(c) : other.applyAsDouble(Character.toString(c))).sum();
    }

    private static void check(String what, boolean ok) {
        if (ok) passed++;
        else {
            failed++;
            if (failed <= 40) System.out.println("FAILED: " + what);
        }
    }
}
