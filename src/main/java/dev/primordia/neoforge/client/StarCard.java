package dev.primordia.neoforge.client;

import com.mojang.blaze3d.systems.RenderSystem;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.faction.Stance;
import dev.primordia.core.lineage.Path;
import dev.primordia.core.social.Feeling;
import dev.primordia.core.voyage.EmpireRules;
import dev.primordia.core.voyage.Spice;
import dev.primordia.core.voyage.StarBars;
import dev.primordia.core.voyage.StarBars.Door;
import dev.primordia.core.voyage.StarCardPlan;
import dev.primordia.core.voyage.ship.ShipLayout;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Glass;
import dev.primordia.neoforge.client.ui.Tidepool;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import org.lwjgl.opengl.GL11;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.List;

/**
 * The card for a star that can be won (docs/empires-and-spice.md, "The card for a star"): it lies over the galaxy map, which goes on drawing
 * the star and its worlds behind it. Each way hangs on what it is won by, their ships, their world and their trading post, and has its bar
 * along the bottom; two lines and one gold button are about the way that is picked. A star of a planet's own people has one bar, their
 * friendship. What it says is worked out from what {@code voyage.StarCards} sent. The rows of the map's own panel are here too.
 */
final class StarCard {
    /** Something in the picture, in GUI pixels: its middle and how big it is. */
    record Place(double x, double y, double r) {}

    /** What the card needs of the map it lies over. */
    interface Scene {
        /** The star's worlds that are in sight, the one the view is of first. */
        List<Place> places();

        /** Whether the ship is at this star. */
        boolean here();

        /** Why the ship can't be sent, or null. */
        @Nullable String refusal();

        ShipLayout ship();

        /** The town sets out to win the star this way: {@code StarFollow}. */
        void follow(String way);

        void fly();

        void hail();

        /** Back out among the stars. */
        void out();

        /** On to the star's worlds, to land. */
        void worlds();
    }

    private static final int WHITE = 0xFFFFFAEA, SOFT = 0xFFCDBF9F, GOLD = 0xFFF0C766, GOOD = 0xFF8FD08A, BAD = 0xFFF09A7C;
    /** In the order they stand along the bottom. */
    private static final Bar[] WAYS = {Bar.FORCE, Bar.SWAY, Bar.TRADE};

    /** One way to win the star: how full its bar is, its door, and every line about it. */
    private record Way(Bar bar, String name, int full, Door door, String tag, String hint, boolean gains, String first, String second) {}

    private final Scene scene;
    private final String star, holder;
    private final int colour, holds, mine, meter;
    private final boolean people, war;
    private final List<ShipLayout> fleet = new ArrayList<>();
    private final List<Way> ways = new ArrayList<>();
    private final List<StarCardPlan.Tag> tags = new ArrayList<>();
    private int picked;
    private StarCardPlan plan;

    /** The card of an empire's star, or with no holder of a people's. */
    StarCard(Scene scene, CompoundTag empires, int address, String star, @Nullable String id) {
        this.scene = scene;
        this.star = star;
        people = id == null;
        CompoundTag e = people ? new CompoundTag() : empires.getCompound("Empires").getCompound(id);
        holder = e.getString("Name");
        colour = 0xFF000000 | Tidepool.lighten(e.getInt("Colour"));
        holds = e.getInt("Stars");
        mine = empires.getInt("Stars");
        meter = e.getInt("Meter");
        Stance stance = stance(e.getString("Stance"));
        war = stance == Stance.WAR;
        for (Tag t : e.getList("Fleet", Tag.TAG_STRING)) ShipLayout.decode(t.getAsString()).ifPresent(fleet::add);
        if (people) {
            int full = empires.getCompound("People").getInt("" + address);
            ways.add(new Way(Bar.SWAY, tr("friends"), full, Door.OPEN, tr("tag.people"), tr("hint.people"), false, tr("first.people"), tr("second.people")));
            return;
        }
        int ships = empires.getInt("Ships"), beaten = empires.getCompound("Force").getInt("" + address), trade = e.getInt("Trade");
        boolean home = e.getInt("Home") == address, hq = home && !e.getString("Hq").isEmpty(), gave = e.getBoolean("Gave");
        Door force = StarBars.force(ships);
        ways.add(new Way(Bar.FORCE, Bar.FORCE.displayName, beaten, force, tr("tag.force", ships, StarBars.SHIPS_OPEN), beaten > 0 ? tr("hint.force.some", beaten) : tr("hint.force"), beaten > 0,
                tr(war ? "first.force.war" : "first.force.peace"), tr(force == Door.OPEN ? "second.force.open" : "second.force", StarBars.SHIPS_OPEN)));

        Door sway = home || gave ? Door.SHUT : StarBars.influence(stance, meter);
        String why = home ? "home" : gave ? "gave" : word(sway);
        ways.add(new Way(Bar.SWAY, Bar.SWAY.displayName, home || gave ? 0 : e.getInt("Influence"), sway, tr("tag.influence." + why),
                sway == Door.OPEN ? tr("hint.influence.open", e.getInt("InfluenceDay")) : tr(home || gave ? "hint.none" : "hint.influence"), sway == Door.OPEN, tr("first.influence." + why), hq ? visit(e) : tr("second.influence." + (home || gave ? "none" : "all"))));

        Door sell = home ? Door.SHUT : StarBars.trade(stance, meter, trade >= 0);
        boolean full = sell == Door.OPEN && trade >= StarBars.FULL;
        String how = home ? "home" : full ? "full" : sell == Door.HALF && meter >= EmpireRules.PACT_MIN ? "pact" : word(sell);
        String craved = Spice.byId(e.getString("Craves")).map(HailScreen::spiceName).orElse("");
        ways.add(new Way(Bar.TRADE, Bar.TRADE.displayName, home ? 0 : Math.max(0, trade), sell, sell == Door.OPEN && !full && !craved.isEmpty() ? tr("tag.trade.craves", craved) : tr("tag.trade." + how),
                full ? tr("hint.trade.full") : sell == Door.OPEN ? tr(e.getBoolean("Route") ? "hint.trade.route" : "hint.trade.pact_day", Math.max(1, e.getInt("TradeDay"))) : tr(home ? "hint.none" : "hint.trade"), sell == Door.OPEN,
                tr("first.trade." + how, StarBars.FULL - trade, EmpireRules.PACT_MIN), hq ? visit(e) : home ? tr("second.influence.none") : full ? tr("second.trade.full") : craved.isEmpty() ? tr("second.trade.plain") : tr("second.trade", craved)));
        picked = StarBars.leading(ways.stream().mapToInt(Way::full).toArray(), ways.stream().map(Way::door).toArray(Door[]::new));
    }

    /** Whether an empire's star has a card: one of an empire the town has met, and not the Gloam's. */
    static boolean winnable(CompoundTag empires, String holder) {
        CompoundTag e = empires.getCompound("Empires").getCompound(holder);
        return e.getBoolean("Met") && !e.getBoolean("Core") && e.contains("Trade", Tag.TAG_INT);
    }

    /** Where an empire's headquarters is: a station or a city, and at which world once the star has been charted. */
    static String headquarters(CompoundTag e) {
        String key = "voyage.map.hq." + e.getString("Hq"), at = e.getString("HqAt");
        return at.isEmpty() ? Tidepool.tr(key) + "." : Tidepool.tr(key + ".at", at);
    }

    /** As above, as what else there is to do about a home star. */
    private static String visit(CompoundTag e) {
        String key = "second.hq." + e.getString("Hq"), at = e.getString("HqAt");
        return at.isEmpty() ? tr(key) : tr(key + ".at", at);
    }

    /** What the last one like it had picked, after the map was sent again. */
    StarCard like(@Nullable StarCard was) {
        if (was != null && was.star.equals(star) && was.picked < ways.size()) picked = was.picked;
        return this;
    }

    private static String tr(String key, Object... args) {
        return Tidepool.tr("voyage.win.card." + key, args);
    }

    /** The words of a small window where it has its own. */
    private String brief(String key, Object... args) {
        return tr(plan.small ? key + ".short" : key, args);
    }

    // ---- what is pressed ----------------------------------------------------------------------------------------------------

    /** The buttons, where they go in a window this large. */
    List<FinePress> buttons(int width, int height) {
        plan = new StarCardPlan(Fine.from(width), Fine.from(height), t -> Tidepool.font().width(t));
        FinePress back = FinePress.word(tr("back"), scene::out), worlds = FinePress.word(tr("worlds"), scene::worlds), gold = FinePress.gold(tr("do." + word()), this::act);
        gold.active = scene.here() || scene.refusal() == null;
        double[][] words = plan.words(back.wide(), worlds.wide());
        List<FinePress> out = new ArrayList<>(List.of(back.at(words[0][0], words[0][1]), worlds.at(words[1][0], words[1][1])));
        FinePress talk = !people && scene.here() && !hails() ? FinePress.plaque(tr("do.talk"), scene::hail) : null;
        double[][] at = plan.buttons(gold.wide(), talk == null ? 0 : talk.wide());
        out.add(gold.at(at[0][0], at[0][1]));
        if (talk != null) out.add(talk.at(at[1][0], at[1][1]));
        return out;
    }

    /** What the gold button does for the way that is picked. */
    private String word() {
        Way at = ways.get(picked);
        boolean here = scene.here();
        if (people) return here ? "land" : "fly";
        return switch (at.bar) {
            case FORCE -> war ? here ? "city" : "fly_fight" : here ? "talk" : "fly_talk";
            case TRADE -> at.door == Door.SHUT ? here ? "talk" : "fly_talk" : at.door == Door.OPEN && at.full >= StarBars.FULL ? here ? "offer" : "fly_offer" : here ? "sell" : "fly_sell";
            default -> here ? "talk" : "fly_talk";
        };
    }

    /** Whether the gold button opens the hail. */
    private boolean hails() {
        return scene.here() && !people && !word().equals("city");
    }

    private void follow() { scene.follow(people ? "people" : ways.get(picked).bar == Bar.SWAY ? "influence" : ways.get(picked).bar.name().toLowerCase(java.util.Locale.ROOT)); }

    private void act() {
        follow();
        if (!scene.here()) scene.fly();
        else if (hails()) scene.hail();
        else scene.worlds();
    }

    /** A click on a bar or a tag picks its way; on the picked one again it does what the gold button does. Whether the card's buttons changed. */
    boolean clicked(double mx, double my) {
        double x = Fine.from(mx), y = Fine.from(my);
        int on = -1;
        if (y >= plan.bars() - 4 && y < plan.bars() + (plan.small ? 18 : 24)) for (int i = 0; i < ways.size(); i++) if (x >= plan.left(i) && x < plan.left(i) + plan.column()) on = i;
        for (StarCardPlan.Tag t : tags) if (x >= t.x() && x < t.x() + t.w() && y >= t.y() && y < t.y() + t.h()) on = t.way();
        if (on < 0) return false;
        Tidepool.click();
        if (on != picked) {
            picked = on;
            follow();
        } else if (scene.here() || scene.refusal() == null) act();
        return true;
    }

    // ---- drawing ------------------------------------------------------------------------------------------------------------

    /** Their ships and the reader's, over the map's picture and under every word. */
    void ships(GuiGraphics g, int width, int height) {
        List<Place> places = scene.places();
        double t = Util.getMillis() / 1000.0;
        Place main = main(places, width, height);
        double r = main.r;
        if (!people && !fleet.isEmpty()) {
            Place post = post(places, main, width);
            ship(g, fleet.getLast(), post.x + post.r * 1.1, post.y + post.r * 0.45 + Math.sin(t * 0.7) * 1.5, r * 0.8, 68);
            ship(g, fleet.getLast(), main.x + r * 1.3, main.y + r * 0.05 + Math.sin(t * 0.8 + 1) * 1.5, r * 1.05, -72);
            ship(g, fleet.getFirst(), main.x + r * 0.35, main.y + r * 0.62 + Math.sin(t * 0.6 + 2) * 1.5, r * 1.6, 74);
        }
        if (scene.here()) ShipPreview.fly(g, scene.ship(), main.x - r * 2.1, main.y + r * 0.75 + Math.sin(t * 0.6) * 1.5, (float) (r * 1.35), 72, 16, (float) Math.sin(t * 0.5) * 3,
                ShipClient.speciesPaint(Minecraft.getInstance().player));
        RenderSystem.clear(GL11.GL_DEPTH_BUFFER_BIT, Minecraft.ON_OSX);
    }

    private static void ship(GuiGraphics g, ShipLayout d, double x, double y, double length, double bearing) {
        ShipPreview.fly(g, d, x, y, (float) length, (float) bearing, 14, 0, -1);
    }

    /** The world the view is of; a place in the middle for a star that has none in sight. */
    private static Place main(List<Place> places, int width, int height) {
        return places.isEmpty() ? new Place(width * 0.5, height * 0.45, height * 0.12) : places.get(0);
    }

    /** The world their trading post is at: another in sight, to the right if one is; else a place out to the right of the first. */
    private static Place post(List<Place> places, Place main, int width) {
        Place best = null;
        for (Place p : places.subList(Math.min(1, places.size()), places.size())) {
            if (Math.hypot(p.x - main.x, p.y - main.y) < main.r * 1.7) continue;
            if (best == null || (p.x > main.x) == (best.x > main.x) && p.r > best.r || p.x > main.x && best.x < main.x) best = p;
        }
        return best != null ? best : new Place(Math.min(width * 0.86, main.x + main.r * 2.6), main.y - main.r * 0.7, main.r * 0.2);
    }

    void draw(GuiGraphics g, int width, int height) {
        List<Place> places = scene.places();
        Place main = main(places, width, height), post = post(places, main, width);
        try (Fine f = Fine.open(g)) {
            f.shade(0, plan.foot() - 26, f.w, 26, 0xE60A0810, true);
            f.box(0, plan.foot(), f.w, f.h - plan.foot(), 0xE60A0810);
            f.fade(-f.w * 0.1, 0, f.w * 0.6, 46, 0x700A0810, true);
            head(f);
            tags.clear();
            // The picked one goes first, where it belongs; the others make room, or stay away.
            for (int n = 0; n < ways.size(); n++) {
                int i = n == 0 ? picked : n <= picked ? n - 1 : n;
                Way way = ways.get(i);
                double[] at = people ? new double[]{main.x, main.y - main.r * 1.15} : way.bar == Bar.SWAY ? new double[]{main.x - main.r * 0.75, main.y - main.r * 0.15}
                        : way.bar == Bar.TRADE ? new double[]{post.x, post.y - post.r - 13} : new double[]{main.x + main.r * 1.75, main.y + main.r * 0.42};
                tag(f, way, plan.tag(i, at[0] / f.unit, at[1] / f.unit, over(way), way.tag, tags));
            }
            for (int i = 0; i < ways.size(); i++) bar(f, i);
            Way way = ways.get(picked);
            String no = scene.here() ? null : scene.refusal();
            if (!plan.small && !people) f.say(line(way.name), StarCardPlan.EDGE, f.h - 33, way.bar.colour(), 0);
            var about = plan.about(people ? "" : way.name, way.first, no == null ? way.second : no);
            int left = way.first.length();
            for (var l : about) {
                put(f, l, left > 0 ? plan.small ? GOLD : WHITE : no == null ? SOFT : BAD);
                left -= l.text().length() + 1;
            }
        }
    }

    private void head(Fine f) {
        String band = Tidepool.bandName(meter);
        var right = plan.standing(band, brief("standing"));
        Component title = Tidepool.title(star);
        var head = plan.head(star, Tidepool.font().width(title), people ? brief("head.people") : brief("head.of", holder, holds), mine == 0 ? brief("head.first") : brief("head.win", mine + 1),
                people ? 0 : right.stream().mapToDouble(StarCardPlan.Line::w).max().orElse(0) + 12);
        f.say(title, head.get(0).x(), head.get(0).y(), WHITE, 0);
        put(f, head.get(1), people ? SOFT : colour);
        put(f, head.get(2), GOLD);
        if (people) return;
        Feeling face = Feeling.of(meter);
        put(f, right.get(0), face.colour());
        f.icon(face.icon, right.get(0).x() - 12, 9);
        put(f, right.get(1), SOFT);
    }

    private static Component line(String s) { return Component.literal(s); }

    private static void put(Fine f, StarCardPlan.Line l, int colour) {
        f.say(line(l.w() <= l.room() ? l.text() : Tidepool.fit(Tidepool.font(), l.text(), (int) l.room())), l.x(), l.y(), colour, 0);
    }

    private String over(Way way) {
        return people ? way.name : tr("door", way.name, Tidepool.tr("voyage.win.door." + word(way.door)).toLowerCase(java.util.Locale.ROOT));
    }

    private void tag(Fine f, Way way, @Nullable StarCardPlan.Tag t) {
        if (t == null) return;
        tags.add(t);
        f.box(t.x(), t.y(), t.w(), t.h(), 0x9A0A0810);
        f.say(line(over(way)), t.x() + t.w() / 2, t.y() + 2, way.bar.colour(), 0.5);
        f.say(line(way.tag), t.x() + t.w() / 2, t.y() + 12, way.door == Door.OPEN ? WHITE : SOFT, 0.5);
        if (t.way() == picked) f.box(t.x(), t.y() + t.h(), t.w(), 1, way.bar.colour());
    }

    private void bar(Fine f, int i) {
        Way way = ways.get(i);
        int c = way.bar.colour();
        if (i == 0 && !plan.small) put(f, plan.over(people ? tr("win.people", star) : tr("win", star)), GOLD);
        f.icon(Path.of(way.bar.wins).icon, plan.left(i), plan.bars());
        var lines = plan.way(i, way.name, "" + way.full, way.hint);
        put(f, lines.get(0), c);
        put(f, lines.get(1), WHITE);
        if (lines.size() > 2) put(f, lines.get(2), way.gains ? GOOD : SOFT);
        double[] at = plan.track(i, ways.stream().mapToDouble(o -> Tidepool.font().width(o.name)).max().orElse(0));
        track(f, at[0], at[1], at[2], way.full / (double) StarBars.FULL, c, way.full > 0 && way.full == ways.stream().mapToInt(Way::full).max().orElse(0));
        if (i == picked && ways.size() > 1) f.box(plan.left(i) - 1, plan.bars() + (plan.small ? 18 : 23), plan.column() + 2, 1, c);
    }

    private static void track(Fine f, double x, double y, double wide, double share, int colour, boolean leads) {
        f.box(x - 0.5, y - 0.5, wide + 1, 5, 0xFF140D0B);
        f.box(x, y, wide, 4, 0xFF4A3A2A);
        double full = wide * Math.clamp(share, 0, 1);
        f.box(x, y, full, 4, colour);
        f.box(x, y, full, 1, 0xFF000000 | Tidepool.lighten(colour));
        if (!leads) return;
        double at = Math.min(x + full, x + wide - 6);
        f.box(at, y - 4, 1, 9, GOLD);
        f.box(at + 1, y - 4, 5, 4, GOLD);
    }

    // ---- the rows of the map's own panel --------------------------------------------------------------------------------------

    /** The bars of an empire's star. {@code empires} is the map's part about empires. */
    static void empire(Glass.Column c, CompoundTag empires, String holder, int star) {
        CompoundTag e = empires.getCompound("Empires").getCompound(holder);
        if (!e.getBoolean("Met") || e.getBoolean("Core") || !e.contains("Trade", Tag.TAG_INT)) return;
        Stance stance = stance(e.getString("Stance"));
        int meter = e.getInt("Meter"), trade = e.getInt("Trade"), ships = empires.getInt("Ships");
        c.gap(3);
        c.words(Tidepool.tr("voyage.win.title"), Glass.GOLD);
        if (e.getInt("Home") == star) {
            if (!e.getString("Hq").isEmpty()) c.words(headquarters(e), Glass.BRIGHT);
            c.words(Tidepool.tr("voyage.win.home"), Glass.TEXT);
        } else {
            Door t = StarBars.trade(stance, meter, trade >= 0);
            way(c, Bar.TRADE, Math.max(0, trade), t, switch (t) {
                case OPEN -> trade >= StarBars.FULL ? "trade.full" : "trade.open";
                case HALF -> meter >= EmpireRules.PACT_MIN ? "trade.pact" : "trade.half";
                case SHUT -> "trade.shut";
            });
            Door i = StarBars.influence(stance, meter);
            if (e.getBoolean("Gave")) c.words(Tidepool.tr("voyage.win.influence.gave"), Glass.TEXT);
            else way(c, Bar.SWAY, e.getInt("Influence"), i, "influence." + word(i));
        }
        way(c, Bar.FORCE, empires.getCompound("Force").getInt("" + star), StarBars.force(ships), stance == Stance.WAR ? "force.war" : "force.peace", ships, StarBars.SHIPS_OPEN);
    }

    /** The one bar of a star that only its own people live at. */
    static void people(Glass.Column c, CompoundTag empires, int star) {
        c.gap(3);
        c.words(Tidepool.tr("voyage.win.people"), Glass.GOLD);
        c.bar(empires.getCompound("People").getInt("" + star), Bar.SWAY.colour());
        c.words(Tidepool.tr("voyage.win.people.how"), Glass.TEXT);
    }

    private static void way(Glass.Column c, Bar bar, int full, Door door, String line, Object... args) {
        c.row(bar.displayName + " " + full, Tidepool.tr("voyage.win.door." + word(door)), door == Door.OPEN ? 0xFF8FE08A : door == Door.HALF ? Glass.GOLD : Glass.LABEL);
        c.bar(full, bar.colour());
        c.words(Tidepool.tr("voyage.win." + line, args), Glass.TEXT);
        c.gap(2);
    }

    private static String word(Door d) {
        return d.name().toLowerCase(java.util.Locale.ROOT);
    }

    private static Stance stance(String name) {
        for (Stance s : Stance.values()) if (s.name().equals(name)) return s;
        return Stance.NEUTRAL;
    }
}
