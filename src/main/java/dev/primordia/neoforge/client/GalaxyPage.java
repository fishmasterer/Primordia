package dev.primordia.neoforge.client;

import dev.primordia.core.civ.rival.AtlasRace;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.galaxy.EmpireSpace;
import dev.primordia.core.galaxy.MapCamera;
import dev.primordia.core.galaxy.MapLight;
import dev.primordia.core.galaxy.Star;
import dev.primordia.neoforge.client.GalaxyMapScreen.Dot;
import dev.primordia.neoforge.client.GalaxyMapScreen.Holder;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * What lies over the galaxy map while it is out among the stars, in the Atlas's style: the squares of your stars and the empires
 * you have met at the top left, what presses at the top right, names, routes, two lines on the picked star, what to light up
 * and the button that goes closer. {@link GalaxyMapScreen} draws the galaxy under it and keeps the camera. In fine pixels.
 */
final class GalaxyPage {
    private static final int EDGE = PlaceScreen.EDGE, WHITE = PlaceScreen.WHITE, SOFT = PlaceScreen.SOFT, GOLD = PlaceScreen.GOLD, GOOD = PlaceScreen.GOOD, BAD = PlaceScreen.BAD;
    private static final int PINK = 0xFFE87A90, TEAL = 0xFF7FE3D4, EMPTY = 0x2A1E16, INK = 0xFF1A110B;
    /** Your own stars, whatever colour your town has to others. */
    static final int YOURS = 0xE0B040;
    /** How far off names of stars that matter to nobody are still shown, and how many lines stand at the top right. */
    private static final double NAMED = 190;
    private static final int LINES = 5;

    private final GalaxyMapScreen map;
    private final AtlasMarks<Dot> marks = new AtlasMarks<>();
    private MapLight show = MapLight.ALL;
    private CompoundTag nation = new CompoundTag();
    private Set<Integer> counts = Set.of();
    /** The star of each empire its Trade and Influence are shown at: the nearest to your own. */
    private Map<String, Integer> shown = Map.of();
    /** The headquarters of the empires the town has met, by star. */
    private Map<Integer, CompoundTag> homes = Map.of();
    private AtlasRace.Tally tally = AtlasRace.Tally.NONE;
    private double w, h, mx, my;
    private int lines;
    private boolean overNations;

    GalaxyPage(GalaxyMapScreen map) {
        this.map = map;
    }

    /** The server sent the map: works out what stays the same until it does again. */
    void read(CompoundTag nation) {
        this.nation = nation;
        counts = new HashSet<>();
        for (int a : nation.getIntArray("Counts")) if (map.stars.containsKey(a)) counts.add(a);
        Map<String, Integer> stars = new HashMap<>(), nearest = new HashMap<>();
        List<Dot> own = map.stars.values().stream().filter(d -> yours(d) || d.role().equals(Star.Role.HOME.id)).toList();
        Map<String, Double> far = new HashMap<>();
        for (Dot d : map.stars.values()) {
            Holder o = map.owner(d).orElse(null);
            if (o == null) continue;
            stars.merge(o.id(), 1, Integer::sum);
            if (o.id().equals(mine()) || empire(o.id()).getInt("Home") == d.address() && empire(o.id()).contains("Home")) continue;
            double off = own.stream().mapToDouble(d::distance).min().orElse(0);
            if (off < far.getOrDefault(o.id(), 1e9)) {
                far.put(o.id(), off);
                nearest.put(o.id(), d.address());
            }
        }
        shown = nearest;
        List<AtlasRace.Nation> all = new ArrayList<>();
        Map<String, String> bands = new HashMap<>();
        all.add(new AtlasRace.Nation("", YOURS, counts.size(), 100, true));
        CompoundTag met = map.empires.getCompound("Empires");
        homes = new HashMap<>();
        for (String id : met.getAllKeys()) {
            CompoundTag e = met.getCompound(id);
            if (!e.getBoolean("Met")) continue;
            if (!e.getString("Hq").isEmpty()) homes.put(e.getInt("Home"), e);
            String name = shortly(e.getString("Name"));
            all.add(new AtlasRace.Nation(name, e.getInt("Colour"), Math.max(1, Math.max(e.getInt("Stars"), stars.getOrDefault(id, 0))), e.getInt("Meter"), false));
            if (e.getString("Stance").equals("WAR") || e.getString("Stance").equals("ALLIED")) bands.put(name, stance(e));
        }
        int need = nation.getInt("Need"), own4 = (int) counts.stream().filter(a -> yours(map.stars.get(a))).count();
        List<Integer> allies = counts.stream().sorted().map(map.stars::get).filter(d -> !yours(d)).map(d -> map.owner(d).map(Holder::colour).orElse(YOURS)).toList();
        tally = need == 0 ? AtlasRace.Tally.NONE : new AtlasRace.Tally(Math.max(need, counts.size()), all);
        marks.told(new AtlasMarks.Told(MapLight.squares(own4, YOURS, allies, need, EMPTY), Tidepool.tr(counts.size() < need ? "voyage.map.hold" : "voyage.map.holds", counts.size(), need), "voyage.map.nation", bands));
    }

    // ---- what a star is to the town ---------------------------------------------------------------------------

    /** The town's own holder id, or something no star is held by. */
    String mine() {
        return nation.getString("Town").isEmpty() ? "-" : nation.getString("Town");
    }

    private boolean yours(@Nullable Dot d) {
        return d != null && d.empire().equals(mine());
    }

    private CompoundTag empire(String id) {
        return map.empires.getCompound("Empires").getCompound(id);
    }

    private static String shortly(String name) {
        return name.startsWith("the ") ? name.substring(4) : name;
    }

    private static String stance(CompoundTag e) {
        String s = e.getString("Stance");
        return s.equals("WAR") || s.equals("ALLIED") ? Tidepool.tr("voyage.stance." + s.toLowerCase(Locale.ROOT)) : Tidepool.bandName(e.getInt("Meter"));
    }

    /** Whether a star stands in the light now. */
    boolean lit(Dot d) {
        if (show == MapLight.ALL) return true;
        Holder o = map.owner(d).orElse(null);
        CompoundTag e = o == null ? new CompoundTag() : empire(o.id());
        return show.lit(new MapLight.Star(yours(d) || d.role().equals(Star.Role.HOME.id), counts.contains(d.address()), e.getBoolean("Met"), e.getString("Stance").equals("WAR"), o != null && o.core(), map.alarmed(d.address(), null)));
    }

    /** Whether an empire's border does. */
    boolean lit(int colour) {
        return show != MapLight.YOURS || colour == YOURS;
    }

    /** How far the town is with winning a star, by the way furthest along; null where it has not begun. */
    @Nullable
    private AtlasRace.Lead lead(Dot d) {
        Holder o = map.owner(d).orElse(null);
        if (yours(d)) return null;
        List<AtlasRace.Lead> all = new ArrayList<>();
        String key = "" + d.address();
        if (o == null) {
            if (d.people()) all.add(lead(Bar.SWAY, map.empires.getCompound("People").getInt(key)));
        } else if (!o.core()) {
            CompoundTag e = empire(o.id());
            all.add(lead(Bar.FORCE, map.empires.getCompound("Force").getInt(key)));
            // These two are filled with the empire as a whole, and win any star but its home.
            boolean here = !(e.contains("Home") && e.getInt("Home") == d.address()) && (d.address() == map.star || shown.getOrDefault(o.id(), -1) == d.address());
            if (here) all.add(lead(Bar.TRADE, e.getInt("Trade")));
            if (here && !e.getBoolean("Gave")) all.add(lead(Bar.SWAY, e.getInt("Influence")));
        }
        return AtlasRace.furthest(all).filter(l -> l.points() > 0).orElse(null);
    }

    private static AtlasRace.Lead lead(Bar bar, int points) {
        return new AtlasRace.Lead(bar, Math.min(100, points), "", YOURS, true);
    }

    // ---- the buttons ------------------------------------------------------------------------------------------

    private boolean narrow() {
        return w < 430;
    }

    void init() {
        w = Fine.from(map.width);
        h = Fine.from(map.height);
        List<FinePress> words = new ArrayList<>();
        for (MapLight s : MapLight.values()) words.add(FinePress.word(Tidepool.tr("voyage.map.show." + s.id), () -> show = s).on(() -> show == s));
        words.add(tip(FinePress.word(Tidepool.tr("voyage.map.crossing"), map::crossing), "voyage.map.crossing.tip"));
        FinePress closer = FinePress.gold(Tidepool.tr("voyage.map.closer"), () -> map.closer(map.stars.get(map.star)));
        FinePress before = tip(FinePress.word("<", () -> step(-1)), "voyage.map.before"), next = tip(FinePress.word(">", () -> step(1)), "voyage.map.next");
        closer.active = !map.busy();
        if (narrow()) { // the words and < > at the left, the button at the right
            words.add(before);
            words.add(next);
            map.place(closer).at(w - EDGE - closer.wide(), h - 19);
            double all = words.stream().mapToInt(FinePress::wide).sum(), gap = Math.max(4, Math.min(11, (w - 2 * EDGE - closer.wide() - 6 - all) / words.size())), x = EDGE;
            for (FinePress b : words) x += map.place(b).at(x, h - 15).wide() + gap;
        } else {
            double x = w - EDGE - next.wide();
            map.place(next).at(x, h - 15);
            x -= 9 + before.wide();
            map.place(before).at(x, h - 15);
            x -= 9 + closer.wide();
            map.place(closer).at(x, h - 19);
            x -= 15;
            for (int i = words.size() - 1; i >= 0; i--) {
                x -= words.get(i).wide();
                map.place(words.get(i)).at(x, h - 15);
                x -= 13;
            }
        }
        double y = h / 2 - 14;
        for (FinePress b : List.of(tip(FinePress.word("+", () -> map.wheel(1)), "atlas.zoom_in"), tip(FinePress.word("-", () -> map.wheel(-1)), "atlas.zoom_out"))) {
            map.place(b).at(w - EDGE - b.wide(), y);
            y += 16;
        }
        presses();
    }

    /** What presses and who is about, at the top right: each is a place to go or somebody to answer. */
    private void presses() {
        lines = 0;
        if (!ShipClient.callers().isEmpty()) line(Tidepool.tr("voyage.talk.answer", ShipClient.callers().get(0).name()), GOLD, ShipClient::answerCall);
        for (var a : map.alarms) if (map.stars.containsKey(a.star()) && lines < LINES)
            line(a.until() == 0 ? Tidepool.tr("voyage.chart.alarm_now", a.name()) : Tidepool.tr("voyage.chart.alarm", a.name(), Math.max(0, a.until() - net.minecraft.Util.getMillis()) / 60_000 + 1), BAD, () -> map.show(a.star(), a.planet(), ""));
        for (var m : map.mates) if (map.stars.containsKey(m.star()) && lines < LINES) line(map.mate(m), TEAL, () -> map.show(m.star(), m.planet(), m.name()));
        if (nation.contains("Best") && map.stars.containsKey(best().getInt("Star")) && lines < LINES)
            line(Tidepool.tr("voyage.map.best", best().getString("Name")), GOLD, () -> map.show(best().getInt("Star"), best().getString("Planet"), ""));
        if (!map.hunts.isEmpty()) line(map.hunt < 0 ? Tidepool.tr("voyage.chart.hunts", map.hunts.size()) : Tidepool.tr("voyage.chart.hunt", map.hunt + 1, map.hunts.size()), SOFT, map::nextHunt);
        if (!dev.primordia.neoforge.voyage.Empires.all().isEmpty()) line(Tidepool.tr("voyage.map.news"), SOFT, map::openEmpires);
    }

    private void line(String text, int colour, Runnable run) {
        FinePress b = FinePress.word(Tidepool.fit(map.font(), text, (int) (w * (narrow() ? 0.4 : 0.45))), run).colour(colour);
        map.place(b).at(w - EDGE - b.wide(), 9 + 12 * lines++);
    }

    private static FinePress tip(FinePress b, String key) {
        return PlaceScreen.tip(b, Component.literal(Tidepool.tr(key)));
    }

    /** On to the next star in the light that the town has a name for, from left to right. */
    private void step(int by) {
        List<Dot> all = map.stars.values().stream().filter(d -> (d.charted() || d.role().equals(Star.Role.CENTRE.id)) && lit(d)).sorted(Comparator.comparingDouble(Dot::x).thenComparingDouble(Dot::y)).toList();
        if (all.isEmpty()) return;
        int i = all.indexOf(map.stars.get(map.star));
        map.look(all.get(i < 0 ? 0 : Math.floorMod(i + by, all.size())));
    }

    // ---- the mouse --------------------------------------------------------------------------------------------

    /** The star whose name is at a place in GUI pixels. */
    @Nullable
    Dot named(double x, double y) {
        return marks.at(Fine.from(x), Fine.from(y));
    }

    /** A click in GUI pixels on something of the page's own that is no button. */
    boolean press() {
        if (overNations) map.openEmpires();
        return overNations;
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    /** Everything but the buttons. Returns what the mouse is over, in words. */
    List<String> draw(GuiGraphics g, int mouseX, int mouseY, @Nullable Dot hot) {
        w = Fine.from(map.width);
        h = Fine.from(map.height);
        mx = Fine.from(mouseX);
        my = Fine.from(mouseY);
        Font font = map.font();
        List<String> tip = List.of();
        try (Fine f = Fine.open(g)) {
            g.fillGradient(0, 0, (int) Math.ceil(w), 54, 0x8A0A0708, 0x000A0708);
            f.shade(0, h - 74, w, 74, 0xD20A0708, true);
            boolean clues = map.hunt >= 0;
            marks.start(w, h, narrow(), lines, clues ? AtlasRace.Tally.NONE : tally);
            routes(f);
            flags(f);
            names(font, hot);
            marks.drawTags(f, hot, map.stars.get(map.star));
            f.say(Tidepool.title(Tidepool.fitTitle(font, Tidepool.tr("voyage.map.title"), (int) (w * 0.5))), EDGE, 9, WHITE, 0);
            int need = nation.getInt("Need");
            if (!narrow() && !clues && need > 0) f.say(Component.literal(Tidepool.fit(font, Tidepool.tr(counts.size() < need ? "voyage.map.goal" : "voyage.map.goal.met", need), (int) (w * 0.5))), EDGE, 24, SOFT, 0);
            List<String> nations = marks.drawTally(f, font, mx, my, null);
            overNations = nations != null && my > (narrow() ? 34 : 48);
            if (nations != null) tip = split(font, nations);
            String cut = foot(f, font);
            if (cut != null) tip = split(font, List.of(cut));
        }
        return tip;
    }

    private static List<String> split(Font font, List<String> all) {
        return all.stream().flatMap(s -> font.getSplitter().splitLines(s, 220, Style.EMPTY).stream()).map(s -> s.getString().strip()).toList();
    }

    /** Where a spot of the galaxy is, in fine pixels, or null behind the viewer. */
    @Nullable
    private double[] at(double[] p) {
        MapCamera.Spot s = map.camera.spot(p[0], p[1], p[2]);
        return s.shown() ? new double[]{Fine.from(map.midX() + s.x()), Fine.from(map.midY() + s.y()), s.depth()} : null;
    }

    /** The dotted ways: where your spice goes, and the course to the picked star. */
    private void routes(Fine f) {
        int[] all = nation.getIntArray("Routes");
        if (show != MapLight.WAR) for (int i = 0; i + 1 < all.length; i += 2) way(f, List.of(all[i], all[i + 1]), YOURS);
        if (map.star == map.at || map.busy()) return;
        List<Integer> course = new ArrayList<>(List.of(map.at));
        if (map.inReach(map.stars.get(map.at), map.stars.get(map.star))) course.add(map.star);
        else map.route().ifPresent(r -> course.addAll(r.stars()));
        if (course.size() > 1) way(f, course, TEAL);
    }

    private void way(Fine f, List<Integer> stars, int colour) {
        List<double[]> line = new ArrayList<>();
        for (int a : stars) {
            Dot d = map.stars.get(a);
            double[] p = d == null ? null : at(d.at());
            if (p == null) break;
            line.add(p);
        }
        // Between far points off the screen there may be more dots than anyone needs.
        double long_ = 0;
        for (int i = 1; i < line.size(); i++) long_ += Math.hypot(line.get(i)[0] - line.get(i - 1)[0], line.get(i)[1] - line.get(i - 1)[1]);
        if (line.size() > 1 && long_ < 6 * (w + h)) marks.way(f, line, colour & 0xFFFFFF);
    }

    /** A flag in its empire's colour at each star with a headquarters, like the one on the bar of a contest. */
    private void flags(Fine f) {
        homes.forEach((star, e) -> {
            Dot d = map.stars.get(star);
            double[] p = d == null || !lit(d) || map.fade(d, map.camera.spot(d.at()[0], d.at()[1], d.at()[2])) < 0.5 ? null : at(d.at());
            if (p == null || p[0] < 0 || p[0] > w || p[1] < 0 || p[1] > h) return;
            double x = p[0] + 4, y = p[1] - 6;
            int colour = 0xFF000000 | Tidepool.lighten(e.getInt("Colour"));
            f.box(x - 0.5, y - 0.5, 8, 6, INK);
            f.box(x - 0.5, y - 0.5, 2, 11, INK);
            f.box(x, y, 7, 5, colour);
            f.box(x, y, 1, 10, colour);
        });
    }

    /** The names that matter most first: one with no room is left out, unless it is picked or under the mouse. */
    private void names(Font font, @Nullable Dot hot) {
        Dot picked = map.stars.get(map.star);
        List<Dot> order = new ArrayList<>();
        if (hot != null) order.add(hot);
        if (picked != hot && !map.busy()) order.add(picked);
        int must = order.size();
        for (Dot d : map.stars.values()) if (d != hot && d != picked && lit(d) && rank(d) < 5) order.add(d);
        order.subList(must, order.size()).sort(Comparator.comparingInt(this::rank));
        boolean empires = false;
        for (int i = 0; i < order.size(); i++) {
            Dot d = order.get(i);
            if (!empires && i >= must && rank(d) > 3) {
                empires(font);
                empires = true;
            }
            double[] p = at(d.at());
            if (p == null || i >= must && (p[0] < 0 || p[0] > w || p[1] < 0 || p[1] > h || map.fade(d, map.camera.spot(d.at()[0], d.at()[1], d.at()[2])) < 0.5)) continue;
            AtlasRace.Lead lead = lead(d);
            marks.tag(font, p[0], p[1] - (d.role().equals(Star.Role.CENTRE.id) ? 11 : d.address() == map.at ? 15 : 6), name(d), colour(d), best(d) && !narrow() ? pays() : narrow() || lead != null && i >= must && !homes.containsKey(d.address()) ? "" : under(d), best(d) ? GOLD : underColour(d), lead, d, i < must);
        }
        if (!empires) empires(font);
    }

    /** The Trade Post that pays best today for the spice the town has; empty if it has none. */
    private CompoundTag best() {
        return nation.getCompound("Best");
    }

    private boolean best(Dot d) {
        return nation.contains("Best") && best().getInt("Star") == d.address();
    }

    private String pays() {
        return Tidepool.tr("voyage.map.pays", Tidepool.number(best().getInt("Pays")), dev.primordia.core.voyage.Spice.byId(best().getString("Spice")).map(HailScreen::spiceName).orElse(""));
    }

    private int rank(Dot d) {
        if (map.alarmed(d.address(), null)) return 0;
        if (best(d)) return 1;
        if (d.address() == map.at || d.address() == map.light() || d.role().equals(Star.Role.CENTRE.id)) return 1;
        if (yours(d) || counts.contains(d.address()) || d.role().equals(Star.Role.HOME.id)) return 2;
        if (homes.containsKey(d.address()) || lead(d) != null) return 3;
        return d.charted() && map.camera.distance() <= NAMED ? 4 : 5;
    }

    static String name(Dot d) {
        return d.role().equals(Star.Role.CENTRE.id) ? Tidepool.tr("voyage.map.kiln") : d.charted() ? d.name() : Tidepool.tr("voyage.chart.uncharted");
    }

    private int colour(Dot d) {
        if (map.alarmed(d.address(), null)) return BAD;
        if (yours(d) || d.address() == map.star || d.address() == map.light() || d.role().equals(Star.Role.HOME.id)) return GOLD;
        return map.owner(d).filter(o -> !o.core()).map(o -> 0xFF000000 | Tidepool.lighten(o.colour())).orElse(WHITE);
    }

    private String under(Dot d) {
        if (map.alarmed(d.address(), null)) return Tidepool.tr("voyage.map.threat");
        List<String> who = map.who(d.address(), null);
        if (!who.isEmpty()) return String.join(", ", who);
        if (d.role().equals(Star.Role.CENTRE.id)) return Tidepool.tr(map.kilnLit ? "voyage.map.kiln.lit" : "voyage.map.kiln.held");
        if (d.role().equals(Star.Role.HOME.id)) return Tidepool.tr("voyage.chart.home");
        if (d.address() == map.light()) return Tidepool.tr("voyage.win.light"); // the first one a town could win
        if (d.address() == map.at) return Tidepool.tr("voyage.map.here");
        if (homes.containsKey(d.address())) return Tidepool.tr("voyage.map.hq." + homes.get(d.address()).getString("Hq"));
        String level = nation.getCompound("Worlds").getString("" + d.address());
        if (yours(d)) return level.isEmpty() ? Tidepool.tr("voyage.map.yours") : Tidepool.tr("voyage.map.level." + level);
        return counts.contains(d.address()) ? Tidepool.tr("voyage.map.ally") : "";
    }

    private int underColour(Dot d) {
        return map.alarmed(d.address(), null) ? BAD : !map.who(d.address(), null).isEmpty() ? TEAL : d.role().equals(Star.Role.CENTRE.id) && !map.kilnLit ? PINK : SOFT;
    }

    /** The largest empires' names over the middle of what is seen of their space, while that is large enough to tell apart. */
    private void empires(Font font) {
        if (EmpireSpace.REACH * map.camera.scale(map.camera.distance()) < 9) return;
        int n = 0;
        for (Holder o : map.named) {
            if (n >= 14) return;
            if (o.id().equals(mine()) || !lit(o.colour())) continue;
            double sum = 0, top = 1e9;
            int seen = 0;
            for (Dot d : map.theirs.get(o.id())) {
                double[] p = at(new double[]{d.x(), d.y(), 0});
                if (p == null || p[0] < 0 || p[0] > w || p[1] < 0 || p[1] > h) continue;
                sum += p[0];
                top = Math.min(top, p[1] - Fine.from(EmpireSpace.REACH * 0.7 * map.camera.scale(p[2])));
                seen++;
            }
            if (seen == 0) continue;
            boolean ally = empire(o.id()).getString("Stance").equals("ALLIED");
            marks.tag(font, sum / seen, top + 6, shortly(o.name()), 0xFF000000 | Tidepool.lighten(o.colour()), ally && !narrow() ? Tidepool.tr("voyage.map.allies") : "", SOFT, null, null, false);
            n++;
        }
    }

    // ---- the picked star ---------------------------------------------------------------------------------------

    /** Two lines on the picked star, or one in a narrow window. Returns the whole of a line that was cut, under the mouse. */
    @Nullable
    private String foot(Fine f, Font font) {
        Dot d = map.stars.get(map.star);
        String name = name(d), now = now(d), about = about(d);
        double y = h - (narrow() ? 46 : 26), room = narrow() ? w - 2 * EDGE : w * 0.5 - EDGE;
        double after = EDGE + font.width(Tidepool.fit(font, name, (int) room)) + 8;
        String cut = line(f, font, name, EDGE, y, room, GOLD), more = null;
        if (narrow()) more = line(f, font, now.isEmpty() ? about : now + " " + jumps(d), EDGE, y + 13, room, WHITE);
        else {
            if (!now.isEmpty() && after < EDGE + room - 40) cut = line(f, font, now, after, y, EDGE + room - after, WHITE);
            more = line(f, font, about, EDGE, y + 13, room, SOFT);
        }
        return more != null ? more : cut;
    }

    @Nullable
    private String line(Fine f, Font font, String text, double x, double y, double room, int colour) {
        String fit = Tidepool.fit(font, text, (int) Math.max(20, room));
        f.say(Component.literal(fit), x, y, colour, 0);
        return !fit.equals(text) && mx >= x && mx <= x + room && my >= y - 1 && my <= y + 10 ? text : null;
    }

    /** What matters most at a star now. */
    private String now(Dot d) {
        for (var a : map.alarms) if (a.star() == d.address()) return Tidepool.tr("voyage.chart.under_threat", a.name());
        if (d.role().equals(Star.Role.CENTRE.id)) return map.kilnLit || map.crossing.isEmpty() ? "" : Tidepool.tr("voyage.crossing.odds." + map.crossing.getString("Odds"));
        if (best(d)) return Tidepool.tr(best().getBoolean("Held") ? "voyage.map.best.aboard" : "voyage.map.best.stored", best().getString("Name"), pays());
        AtlasRace.Lead l = lead(d);
        if (l != null) return Tidepool.tr("voyage.map.lead", l.bar().displayName, l.points()) + (narrow() ? "" : l.points() < 100 ? "" : " " + Tidepool.tr("voyage.map.lead.full"));
        if (!d.sick().isEmpty()) return Tidepool.tr("voyage.chart.sick", d.sick()) + ".";
        String level = nation.getCompound("Worlds").getString("" + d.address());
        if (!level.isEmpty()) return Tidepool.tr("voyage.map.world", Tidepool.tr("voyage.map.level." + level));
        if (!d.charted()) return Tidepool.tr("voyage.map.uncharted");
        int n = map.worlds(d).size();
        return n == 0 ? Tidepool.tr("voyage.chart.no_planets") : Tidepool.tr(n == 1 ? "voyage.map.planet" : "voyage.map.planets", n);
    }

    /** Whose it is, how far off, and how they feel. */
    private String about(Dot d) {
        Holder o = map.owner(d).orElse(null);
        List<String> out = new ArrayList<>();
        out.add(yours(d) ? Tidepool.tr("voyage.map.own") : o != null ? Tidepool.tr("voyage.chart.held_by", o.name()) + "." : GalaxyMapScreen.kindName(d) + ".");
        if (homes.containsKey(d.address())) out.add(StarCard.headquarters(homes.get(d.address())));
        out.add(jumps(d));
        if (o != null && map.empires.getCompound("Empires").contains(o.id(), Tag.TAG_COMPOUND)) out.add((empire(o.id()).getBoolean("Met") ? stance(empire(o.id())) : Tidepool.tr("voyage.chart.not_met")) + ".");
        return String.join(" ", out);
    }

    private String jumps(Dot d) {
        if (d.address() == map.at) return Tidepool.tr("voyage.chart.why.already_there");
        String no = map.hopRefusal();
        if (no != null) return Tidepool.tr("voyage.chart.why_hop." + no);
        int n = map.inReach(map.stars.get(map.at), d) ? 1 : map.route().map(r -> r.hops()).orElse(0);
        return n == 0 ? "" : Tidepool.tr(n == 1 ? "voyage.map.jump" : "voyage.map.jumps", n);
    }
}
