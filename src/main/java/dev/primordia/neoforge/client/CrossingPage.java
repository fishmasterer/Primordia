package dev.primordia.neoforge.client;

import dev.primordia.core.galaxy.MapCamera;
import dev.primordia.core.galaxy.Star;
import dev.primordia.core.galaxy.StarPlanets;
import dev.primordia.core.voyage.CrossingRules;
import dev.primordia.core.voyage.Kindling;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.GalaxyMapScreen.Dot;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.voyage.GloamPeace;
import dev.primordia.neoforge.voyage.VoyagePayloads;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/**
 * The Crossing board (docs/crossing.md): the galaxy map with the way to the Kiln on it, what the trip would be like if the ship left
 * now, the four lines it hangs on, and one button that raises the picked line. It bars nobody whose drive is strong enough.
 * {@link GalaxyMapScreen} draws the galaxy under it. In fine pixels.
 */
final class CrossingPage {
    private static final int EDGE = PlaceScreen.EDGE, WHITE = PlaceScreen.WHITE, SOFT = PlaceScreen.SOFT, GOLD = PlaceScreen.GOLD, GOOD = PlaceScreen.GOOD, BAD = PlaceScreen.BAD;
    private static final int PINK = 0xFFE87A90, BOX = 0xE83A291C, RIM = 0xFF6E5A3C;
    private static final String[] ICONS = {"compass_ship", "order_follow", "armour", "attack"};

    /** One of the four lines as the server says it. */
    private record Line(CrossingRules.Id id, boolean strong, String says, Object[] args) {
        String name(boolean narrow) { return tr((narrow ? "name." : "line.") + id.id); }
    }

    /** What would raise a line: a sentence, and a button if there is somewhere to go or somebody to ask. */
    private record Raise(String advice, String label, @Nullable Runnable run) {}

    /** One of the Gloam's worlds once the town holds the Kindling: woken, or asleep and near. Without a star it is one the map doesn't show yet. */
    private record Wake(String name, @Nullable Dot star, String planet, boolean woken) {}

    private final GalaxyMapScreen map;
    private final AtlasMarks<Dot> marks = new AtlasMarks<>();
    private List<Line> lines = List.of();
    private List<Wake> wakes = List.of();
    private List<String> lent = List.of();
    private List<ShipLayout> beside = List.of();
    private int picked;
    private double w, h;
    /** How wide the words at the bottom may be: what the buttons leave. */
    private double room;

    CrossingPage(GalaxyMapScreen map) {
        this.map = map;
    }

    void read() {
        List<Line> all = new ArrayList<>();
        ListTag sent = map.crossing.getList("Lines", Tag.TAG_COMPOUND);
        for (CrossingRules.Id id : CrossingRules.Id.values()) for (Tag t : sent) {
            CompoundTag l = (CompoundTag) t;
            if (l.getString("Id").equals(id.id)) all.add(new Line(id, l.getBoolean("Strong"), l.getString("Says"), args(l.getList("Args", Tag.TAG_STRING))));
        }
        lines = all;
        ListTag allies = map.crossing.getList("Allies", Tag.TAG_COMPOUND);
        lent = allies.stream().map(t -> ((CompoundTag) t).getString("Id")).toList();
        beside = allies.stream().flatMap(t -> ShipLayout.decode(((CompoundTag) t).getString("Design")).stream()).limit(2).toList();
    }

    /** It opens on the first weak line, the one that most needs the player. */
    void open() {
        picked = 0;
        if (waking()) {
            wakes = wakes();
            for (int i = wakes.size() - 1; i >= 0; i--) if (!wakes.get(i).woken()) picked = i;
        } else for (int i = lines.size() - 1; i >= 0; i--) if (!lines.get(i).strong()) picked = i;
    }

    // ---- the Gloam's worlds, once the Kiln is lit --------------------------------------------------------------

    /** Whether the board lists the Gloam's worlds to wake instead of what the trip hangs on. */
    private boolean waking() {
        return map.crossing.contains("Woken");
    }

    private ListTag woken() {
        return map.crossing.getList("Woken", Tag.TAG_COMPOUND);
    }

    /** As many worlds as the stage asks for: those woken first, then the nearest to the ship at the Gloam's stars on this map. */
    private List<Wake> wakes() {
        List<Wake> out = new ArrayList<>();
        List<String> done = new ArrayList<>();
        for (Tag t : woken()) {
            CompoundTag c = (CompoundTag) t;
            done.add(c.getString("Planet"));
            if (out.size() < Kindling.WAKE) out.add(new Wake(c.getString("Name"), c.contains("Star") ? map.stars.get(c.getInt("Star")) : null, c.getString("Planet"), true));
        }
        Dot here = map.stars.get(map.at);
        for (Dot d : map.stars.values().stream().filter(d -> theirs(d) && d.charted()).sorted(Comparator.comparingDouble(here::distance).thenComparingInt(Dot::address)).toList())
            for (GalaxyMapScreen.World v : map.worlds(d)) {
                if (out.size() >= Kindling.WAKE) return out;
                if (v.planet() != null && (v.planet().ring() == 0 || !v.planet().reachable())) continue;
                String id = v.id().isEmpty() && v.stub() >= 0 ? StarPlanets.id(d.address(), v.stub()).dimension() : v.id();
                if (!done.contains(id)) out.add(new Wake(v.planet() != null ? v.planet().name() : GalaxyPage.name(d) + " " + v.label(), d, id, false));
            }
        while (out.size() < Kindling.WAKE) out.add(new Wake(tr("wake.unknown"), null, "", false));
        return out;
    }

    private boolean finished() {
        return woken().size() >= Kindling.WAKE;
    }

    private Raise raise(Wake v) {
        if (v.star() == null) return new Raise(v.woken() || finished() ? "" : tr("wake.do.chart"), "", null);
        String advice = v.woken() || finished() ? "" : tr(map.crossing.getInt("Left") > 0 ? "wake.do" : "wake.do.empty");
        return v.woken() ? new Raise(advice, "", null) : new Raise(advice, tr("go", v.name()), () -> map.show(v.star().address(), v.planet(), ""));
    }

    private int boxCount() {
        return waking() ? wakes.size() : lines.size();
    }

    /** What would raise the picked box. */
    private Raise raise() {
        if (boxCount() == 0) return new Raise("", "", null);
        return waking() ? raise(wakes.get(picked)) : raise(lines.get(picked));
    }

    /** Ships of allies to draw beside the pilot's own; a narrow window has no room for them. */
    List<ShipLayout> beside() {
        return narrow() ? List.of() : beside;
    }

    private static String tr(String key, Object... args) {
        return Tidepool.tr("voyage.crossing." + key, args);
    }

    private static Object[] args(ListTag l) {
        return l.stream().map(Tag::getAsString).toArray();
    }

    private boolean narrow() {
        return Fine.from(map.width) < 430;
    }

    private boolean fitted() {
        return map.crossing.getBoolean("Open");
    }

    // ---- what raises a line -----------------------------------------------------------------------------------

    private Raise raise(Line l) {
        if (l.strong()) return new Raise("", "", null);
        return switch (l.id()) {
            case STATIONS -> {
                if (l.says().endsWith(".no_way")) yield yard("lighter");
                if (l.says().endsWith(".dry")) yield yard("tank");
                Dot d = map.crossing.contains("Station") ? map.stars.get(map.crossing.getInt("Station")) : null;
                yield d == null ? new Raise(tr("do.stations.none"), "", null) : new Raise(tr("do.stations", GalaxyPage.name(d)), tr("go", GalaxyPage.name(d)), () -> map.closer(d));
            }
            case FLEET -> l.says().endsWith(".home") ? new Raise("", "", null) : fleet(); // at peace with the Gloam nobody comes, and nobody new allies
            case SHIP -> yard(l.says().endsWith(".crippled") ? "mend" : "ship");
            case GLOAM -> new Raise(tr("do.gloam"), tr("hail_gloam"), () -> PacketDistributor.sendToServer(new VoyagePayloads.EnvoyAct(GloamPeace.PLACE, "open", "")));
        };
    }

    /** The Shipyard stands on the pad at home. */
    private Raise yard(String what) {
        Dot home = map.stars.values().stream().filter(d -> d.role().equals(Star.Role.HOME.id)).findFirst().orElse(null);
        boolean go = home != null && home.address() != map.at;
        return new Raise(tr("do." + what), go ? tr("home") : "", go ? () -> map.closer(home) : null);
    }

    /** An ally whose ship isn't here yet, or else the empire that likes the town best, at its star nearest to the ship. */
    private Raise fleet() {
        CompoundTag all = map.empires.getCompound("Empires");
        Dot here = map.stars.get(map.at);
        Optional<String> best = all.getAllKeys().stream().filter(id -> {
            CompoundTag e = all.getCompound(id);
            return e.getBoolean("Met") && !e.getBoolean("Core") && !e.getString("Stance").equals("WAR") && !lent.contains(id) && !map.theirs.getOrDefault(id, List.of()).isEmpty();
        }).max(Comparator.comparingInt(id -> (ally(all.getCompound(id)) ? 1000 : 0) + all.getCompound(id).getInt("Meter")));
        if (best.isEmpty()) return new Raise(tr("do.fleet.nobody"), "", null);
        CompoundTag e = all.getCompound(best.get());
        Dot at = map.theirs.get(best.get()).stream().min(Comparator.comparingDouble(here::distance)).orElseThrow();
        String advice = tr(ally(e) ? "do.fleet.ally" : "do.fleet", e.getString("Name"));
        return at.address() == map.at
                ? new Raise(advice, tr("hail"), () -> PacketDistributor.sendToServer(new VoyagePayloads.EnvoyAct(dev.primordia.core.galaxy.EmpireLand.STAR + map.at, "open", "")))
                : new Raise(advice, tr("go", GalaxyPage.name(at)), () -> map.closer(at));
    }

    private static boolean ally(CompoundTag e) {
        return e.getString("Stance").equals("ALLIED");
    }

    // ---- buttons and the mouse --------------------------------------------------------------------------------

    void init() {
        w = Fine.from(map.width);
        h = Fine.from(map.height);
        if (waking()) wakes = wakes();
        picked = Math.max(0, Math.min(picked, boxCount() - 1));
        Raise r = raise();
        double x = w - EDGE, y = h - (narrow() ? 30 : 38);
        if (r.run() != null) {
            FinePress b = FinePress.gold(r.label(), r.run());
            b.active = !map.busy();
            x -= b.wide();
            map.place(b).at(x, y);
            x -= 10;
        }
        if (fitted() && !waking()) { // never hidden once the drive is right, however weak the lines are
            String no = map.hopRefusal(), label = tr(narrow() ? "set_out.short" : "set_out");
            FinePress b = r.run() == null ? FinePress.gold(label, map::go) : narrow() ? FinePress.word(label, map::go).colour(WHITE) : FinePress.plaque(label, map::go);
            b.active = no == null && !map.busy() && !map.readOnly();
            PlaceScreen.tip(b, Component.literal(no != null ? Tidepool.tr("voyage.chart.why_hop." + no) : map.readOnly() ? Tidepool.tr("voyage.chart.read_only") : tr("set_out.tip")));
            x -= b.wide();
            map.place(b).at(x, b.bone() ? y : y + 4);
            x -= 10;
        }
        room = x - EDGE;
        FinePress back = FinePress.word(tr("back"), map::galaxy);
        map.place(back).at(w - EDGE - back.wide(), boxes() - 14);
    }

    private double boxes() {
        return h - (narrow() ? 76 : 86);
    }

    private double high() {
        return narrow() ? 27 : 32;
    }

    private double wide() {
        int n = waking() ? Kindling.WAKE : CrossingRules.Id.values().length;
        return (w - 2 * EDGE - 5 * (n - 1)) / n;
    }

    /** The line whose box is at a place in fine pixels, or -1. */
    private int box(double x, double y) {
        if (y < boxes() || y >= boxes() + high()) return -1;
        for (int i = 0; i < boxCount(); i++) if (x >= left(i) && x < left(i) + wide()) return i;
        return -1;
    }

    private double left(int i) {
        return EDGE + i * (wide() + 5);
    }

    /** A click in GUI pixels: whether it was on one of the lines. */
    boolean press(double x, double y) {
        int i = box(Fine.from(x), Fine.from(y));
        if (i < 0) return false;
        picked = i;
        Tidepool.click();
        return true;
    }

    @Nullable
    Dot named(double x, double y) {
        return marks.at(Fine.from(x), Fine.from(y));
    }

    // ---- drawing ----------------------------------------------------------------------------------------------

    void draw(GuiGraphics g, int mouseX, int mouseY, @Nullable Dot hot) {
        w = Fine.from(map.width);
        h = Fine.from(map.height);
        Font font = map.font();
        try (Fine f = Fine.open(g)) {
            g.fillGradient(0, 0, (int) Math.ceil(w), 54, 0x8A0A0708, 0x000A0708);
            f.shade(0, h - 108, w, 108, 0xD20A0708, true);
            marks.start(w, h - 50, narrow(), 2, dev.primordia.core.civ.rival.AtlasRace.Tally.NONE);
            if (!waking()) way(f);
            tags(font, hot);
            marks.drawTags(f, hot, stationPicked());
            if (waking()) wakingHead(f, font);
            else head(f, font);
            int over = box(Fine.from(mouseX), Fine.from(mouseY));
            for (int i = 0; i < boxCount(); i++) {
                if (waking()) wake(f, font, i, i == over);
                else line(f, font, i, i == over);
            }
            if (waking()) wakingFoot(f, font);
            else if (!lines.isEmpty()) foot(f, font, lines.get(picked));
        }
    }

    private void head(Fine f, Font font) {
        f.say(Tidepool.title(Tidepool.fitTitle(font, tr("title"), (int) (w * 0.5))), EDGE, 9, WHITE, 0);
        String odd = tr("odd." + map.crossing.getString("Odds"));
        String now = narrow() ? odd.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + odd.substring(1) : tr(fitted() ? "now" : "then", odd);
        f.say(Component.literal(Tidepool.fit(font, now, (int) (w * 0.5))), EDGE, 24, GOLD, 0);
        if (!narrow()) f.say(Component.literal(tr("strong." + lines.stream().filter(Line::strong).count())), EDGE, 36, SOFT, 0);
        double r = w - EDGE;
        f.say(Component.literal(tr("level", map.drive())), r, 9, WHITE, 1);
        String no = fitted() ? map.hopRefusal() : null;
        if (no != null) { // the drive is right, and still it can't go: why "Set out now" is grey, said where it is seen
            int y = 22;
            for (String s : split(font, Tidepool.tr("voyage.chart.why_hop." + no), w * 0.42)) {
                f.say(Component.literal(s), r, y, no.equals("already_there") ? SOFT : BAD, 1);
                y += 11;
            }
        } else if (fitted()) f.say(Component.literal(tr(narrow() ? "enough.short" : "enough")), r, 22, GOOD, 1);
        else { // what the drive needs, where it would say that it is strong enough
            int y = 22;
            for (String s : split(font, tr(map.crossing.getString("Drive"), args(map.crossing.getList("DriveArgs", Tag.TAG_STRING))), w * 0.42)) {
                f.say(Component.literal(s), r, y, BAD, 1);
                y += 11;
            }
        }
    }

    private void wakingHead(Fine f, Font font) {
        f.say(Tidepool.title(Tidepool.fitTitle(font, tr("wake.title"), (int) (w * 0.5))), EDGE, 9, WHITE, 0);
        f.say(Component.literal(Tidepool.fit(font, finished() ? tr("wake.all") : tr("wake.count", woken().size(), Kindling.WAKE), (int) (w * 0.5))), EDGE, 24, finished() ? GOOD : GOLD, 0);
        f.say(Component.literal(tr(narrow() ? "wake.left.short" : "wake.left", map.crossing.getInt("Left"))), w - EDGE, 9, WHITE, 1);
    }

    private void wake(Fine f, Font font, int i, boolean over) {
        Wake v = wakes.get(i);
        double x = left(i), y = boxes();
        boolean on = i == picked;
        f.box(x, y, wide(), high(), on || over ? GOLD : RIM);
        f.box(x + 1, y + 1, wide() - 2, high() - 2, 0xFF000000 | BOX);
        f.say(Component.literal(Tidepool.fit(font, v.name(), (int) wide() - 10)), x + 5, y + (narrow() ? 4 : 5), on ? GOLD : WHITE, 0);
        String under = v.woken() ? tr("wake.woken") : v.star() == null ? "" : tr("wake.asleep");
        f.say(Component.literal(Tidepool.fit(font, under, (int) wide() - 10)), x + 5, y + (narrow() ? 15 : 18), v.woken() ? GOOD : SOFT, 0);
    }

    private void wakingFoot(Fine f, Font font) {
        Wake v = wakes.get(picked);
        double y = h - (narrow() ? 43 : 47);
        String at = v.star() == null || narrow() ? "" : "  " + tr("wake.at", GalaxyPage.name(v.star()));
        f.say(Component.literal(Tidepool.fit(font, v.name() + at, (int) room)), EDGE, y, WHITE, 0);
        f.say(Component.literal(Tidepool.fit(font, v.name(), (int) room)), EDGE, y, GOLD, 0);
        for (String s : split(font, raise(v).advice(), room).stream().limit(3).toList()) f.say(Component.literal(s), EDGE, y += 11, SOFT, 0);
    }

    private static List<String> split(Font font, String text, double room) {
        return font.getSplitter().splitLines(text, (int) Math.max(60, room), Style.EMPTY).stream().map(s -> s.getString().strip()).toList();
    }

    private void line(Fine f, Font font, int i, boolean over) {
        Line l = lines.get(i);
        double x = left(i), y = boxes(), wide = wide();
        boolean on = i == picked;
        f.box(x, y, wide, high(), on || over ? GOLD : RIM);
        f.box(x + 1, y + 1, wide - 2, high() - 2, 0xFF000000 | BOX);
        String mark = tr(l.strong() ? "strong" : "weak");
        int colour = l.strong() ? GOOD : BAD;
        if (narrow()) {
            f.say(Component.literal(Tidepool.fit(font, l.name(true), (int) wide - 10)), x + 5, y + 4, on ? GOLD : WHITE, 0);
            f.say(Component.literal(mark), x + 5, y + 15, colour, 0);
            return;
        }
        f.icon(ICONS[l.id().ordinal()], x + 5, y + 5);
        f.say(Component.literal(Tidepool.fit(font, l.name(false), (int) wide - 30 - font.width(mark))), x + 18, y + 5, on ? GOLD : WHITE, 0);
        f.say(Component.literal(mark), x + wide - 5, y + 5, colour, 1);
        f.say(Component.literal(Tidepool.fit(font, tr("short." + l.says(), l.args()), (int) wide - 10)), x + 5, y + 18, SOFT, 0);
    }

    /** What the picked line says in full, and what would raise it. */
    private void foot(Fine f, Font font, Line l) {
        String name = tr("line." + l.id().id), says = tr(l.says(), l.args()), advice = raise(l).advice();
        double y = h - (narrow() ? 43 : 47);
        if (narrow()) { // room for one of the two: what to do, if there is something
            f.say(Component.literal(name), EDGE, y, GOLD, 0);
            for (String s : split(font, advice.isEmpty() ? says : advice, room).stream().limit(3).toList()) f.say(Component.literal(s), EDGE, y += 11, WHITE, 0);
            return;
        }
        boolean first = true;
        for (String s : split(font, name + "  " + says, room).stream().limit(3).toList()) {
            f.say(Component.literal(s), EDGE, y, WHITE, 0);
            if (first) f.say(Component.literal(name), EDGE, y, GOLD, 0);
            first = false;
            y += 11;
        }
        for (String s : split(font, advice, room)) if (y < h - 8) {
            f.say(Component.literal(s), EDGE, y, SOFT, 0);
            y += 11;
        }
    }

    /** Where a spot of the galaxy is, in fine pixels, or null behind the viewer. */
    @Nullable
    private double[] at(double x, double y, double up) {
        MapCamera.Spot s = map.camera.spot(x, y, up);
        return s.shown() ? new double[]{Fine.from(map.midX() + s.x()), Fine.from(map.midY() + s.y())} : null;
    }

    @Nullable
    private double[] at(Dot d) {
        double[] p = d.at();
        return at(p[0], p[1], p[2]);
    }

    /** The ship's star and the stops this map shows, the Kiln last. */
    private List<Dot> stops() {
        List<Dot> out = new ArrayList<>(List.of(map.stars.get(map.at)));
        for (int a : map.crossing.getIntArray("Route")) if (map.stars.containsKey(a)) out.add(map.stars.get(a));
        return out;
    }

    private boolean theirs(Dot d) {
        return Math.hypot(d.x(), d.y()) <= map.gloamRadius();
    }

    /** The dotted way: gold as far as the Gloam's space, then pink. */
    private void way(Fine f) {
        List<Dot> all = stops();
        for (int i = 1; i < all.size(); i++) {
            double[] a = at(all.get(i - 1)), b = at(all.get(i));
            if (a != null && b != null && Math.hypot(a[0] - b[0], a[1] - b[1]) < 4 * (w + h)) marks.way(f, List.of(a, b), (theirs(all.get(i)) ? PINK : GOLD) & 0xFFFFFF);
        }
    }

    /** The star the picked box is about, if it is about one. */
    @Nullable
    private Dot stationPicked() {
        if (waking()) return wakes.isEmpty() ? null : wakes.get(picked).star();
        return !lines.isEmpty() && lines.get(picked).id() == CrossingRules.Id.STATIONS && !lines.get(picked).strong() && map.crossing.contains("Station") ? map.stars.get(map.crossing.getInt("Station")) : null;
    }

    /** Whether this is the stop where a Depot or an ally with your Embassy serves the ship. */
    private boolean depot(Dot d) {
        return map.crossing.contains("Depot") && map.crossing.getInt("Depot") == d.address();
    }

    /** The ship's star and those of the worlds listed. */
    private List<Dot> wakeStars() {
        return java.util.stream.Stream.concat(java.util.stream.Stream.of(map.stars.get(map.at)), wakes.stream().map(Wake::star).filter(java.util.Objects::nonNull)).distinct().toList();
    }

    private void tags(Font font, @Nullable Dot hot) {
        List<Dot> all = waking() ? wakeStars() : stops();
        Dot station = stationPicked();
        int warps = map.crossing.getInt("Warps");
        for (Dot d : all) {
            double[] p = at(d);
            if (p == null) continue;
            boolean kiln = d.role().equals(Star.Role.CENTRE.id), here = d.address() == map.at, yours = map.yours(d);
            if (!kiln && !here && !yours && !waking() && !depot(d) && d != station && d != hot) continue;
            String under = kiln && !here ? warps == 0 ? "" : tr(narrow() ? "jumps" : "jumps_away", warps) : here ? Tidepool.tr("voyage.map.here") : waking() ? "" : depot(d) ? tr(map.crossing.getBoolean("Embassy") ? "embassy" : "depot") : yours ? tr("refuel") : d == station ? tr("no_colony") : "";
            marks.tag(font, p[0], p[1] - (kiln ? 11 : here ? 15 : 6), GalaxyPage.name(d), kiln ? WHITE : GOLD, under, SOFT, null, d, true);
        }
        if (hot != null && !all.contains(hot)) {
            double[] p = at(hot);
            if (p != null) marks.tag(font, p[0], p[1] - 6, GalaxyPage.name(hot), WHITE, "", SOFT, null, hot, true);
        }
        if (map.kilnLit) return;
        boolean war = !lines.isEmpty() && !lines.get(lines.size() - 1).strong();
        Dot first = all.stream().skip(1).filter(d -> theirs(d) && !d.role().equals(Star.Role.CENTRE.id)).findFirst().orElse(null);
        double[] p = first == null ? null : at(first);
        if (war && p != null) marks.tag(font, p[0] + 20, p[1] + 26, tr(narrow() ? "each.short" : "each", map.crossing.getInt("Each")), PINK, "", SOFT, null, null, false);
        if (narrow()) return;
        double[] edge = null; // the lowest point of their border on the screen
        for (int i = 0; i < 24; i++) {
            double a = Math.PI * i / 12;
            double[] q = at(Math.cos(a) * map.gloamRadius(), Math.sin(a) * map.gloamRadius(), 0);
            if (q != null && (edge == null || q[1] > edge[1])) edge = q;
        }
        if (edge != null) marks.tag(font, edge[0], edge[1] + 16, tr("space"), PINK, "", SOFT, null, null, false);
    }
}
