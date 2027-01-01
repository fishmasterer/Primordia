package dev.primordia.neoforge.client;

import dev.primordia.core.civ.hero.Duty;
import dev.primordia.core.civ.rival.AtlasRace;
import dev.primordia.core.civ.rival.AtlasView;
import dev.primordia.core.civ.mood.TownMood;
import dev.primordia.core.civ.rival.Bar;
import dev.primordia.core.civ.rival.WayIn;
import dev.primordia.core.civ.rival.Doors;
import dev.primordia.core.civ.rival.RivalCityRules;
import dev.primordia.core.civ.rival.WarMap;
import dev.primordia.core.civ.rival.atlas.Ground;
import dev.primordia.core.civ.rival.atlas.Lens;
import dev.primordia.core.civ.rival.atlas.Models;
import dev.primordia.core.civ.rival.atlas.Site;
import dev.primordia.core.civ.rival.atlas.Way;
import dev.primordia.core.social.Feeling;
import dev.primordia.neoforge.Primordia;
import dev.primordia.neoforge.civ.rival.CityTalk;
import dev.primordia.neoforge.civ.war.WorldSight;
import dev.primordia.neoforge.client.ui.Fine;
import dev.primordia.neoforge.client.ui.FinePress;
import dev.primordia.neoforge.client.ui.Theme;
import dev.primordia.neoforge.client.ui.Tidepool;
import dev.primordia.neoforge.entity.CreatureEntity;
import dev.primordia.neoforge.network.AtlasNationPayload;
import dev.primordia.neoforge.network.AtlasPlacePayload;
import dev.primordia.neoforge.network.CityTalkActionPayload;
import dev.primordia.neoforge.network.HeroActionPayload;
import dev.primordia.neoforge.network.HeroPickPayload;
import dev.primordia.neoforge.network.OpenAtlasPayload;
import dev.primordia.neoforge.network.WarMapPayload;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.Style;
import net.neoforged.neoforge.network.PacketDistributor;
import org.lwjgl.glfw.GLFW;

import javax.annotation.Nullable;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The Atlas (docs/atlas.md): the town's world as a small land of blocks, looked down on from high in the south, with clouds over what
 * nobody of the town has seen. Everything known stands on it. A click picks something, and one can go down beside it, where a
 * city's leader waits and the three ways to win it are told. Four words choose what stands in the light: all of it, what is
 * yours, trade, or war.
 */
public class AtlasScreen extends Screen implements Slides {
    private static final int EDGE = PlaceScreen.EDGE, WHITE = PlaceScreen.WHITE, SOFT = PlaceScreen.SOFT, GOLD = PlaceScreen.GOLD, GOOD = PlaceScreen.GOOD, BAD = PlaceScreen.BAD;
    private static final int FREE = 0xE8DFC4, WAR = 0xC03A32, ALLY = 0x3E8E4E, PLAN = 0xE6BC3C;

    /** What stands in the light. */
    private enum Show { ALL, YOURS, TRADE, WAR }

    private enum Is { HALL, CITY, TOWN, TRIBE, SPRING, POST, NODE, WRECK, DUE, PLAN, MEMBER, BAND, STOP, PARTY, SIEGE, CASTLE }

    /**
     * Something on the map.
     *
     * @param index its place in the list it came from
     * @param site  its place among the sites that have ground of their own, or -1
     * @param line  what it is, in a line
     */
    private record Thing(Is is, int index, int site, int x, int z, String name, String line, boolean yours) {}

    private OpenAtlasPayload atlas;
    private final AtlasLandView land = new AtlasLandView();
    private final List<Thing> things = new ArrayList<>();
    private final List<Site> sites = new ArrayList<>();
    private Show show = Show.ALL;
    /** What is picked, and what the mouse is over. */
    @Nullable private Thing picked, hot;

    // ---- the view: where it is, and where it is going. Blocks.
    /** The sites that are out of the way now. */
    private Set<Integer> away = Set.of();
    private double x, z, far, near, toX, toZ, toFar, widest;
    private boolean beside;
    private long last;
    private double w, h;

    /** The city gone up to, as the server tells of it, and its leader. */
    @Nullable private AtlasPlacePayload place;
    @Nullable private CreatureEntity leader;

    /** The first look at a rival city goes to its gate, its crowd and its market, {@link #VISIT} milliseconds each, before it shows all three. */
    private static final List<Bar> WALK = List.of(Bar.FORCE, Bar.SWAY, Bar.TRADE);
    private static final long VISIT = 2000;
    /** Which of them it is at, or -1; since when, 0 until the view has come down beside the city; and how close it stands, 1 being all of the city. */
    private int walk = -1;
    private long walkAt;
    private double close = 1;
    /** The way picked to win the city gone up to. */
    @Nullable private Bar way;

    /** A plan being pinned: choosing its place, then writing it at (pinX, pinZ). */
    private boolean placing, writing;
    private int pinX, pinZ;
    /** The captain a place is chosen for instead of a plan. {@code waiting} is one for whom the map is on its way. */
    @Nullable private UUID captain;
    @Nullable private static UUID waiting;
    /** How many soldiers from home the captain sets out with; 0 for one who has a party. */
    private static int troops;
    private EditBox plan;
    private String draft = "";

    /** Where a press on the land began, and whether it has become a drag. */
    private boolean pressed, dragged;
    private double pressX, pressY;

    public AtlasScreen(OpenAtlasPayload atlas) {
        super(Component.literal("Atlas"));
        take(atlas);
        fit();
        far = Math.min(widest, toFar * 1.35);
    }

    static void open(OpenAtlasPayload msg) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof AtlasScreen s) {
            s.take(msg);
            s.widen();
            if (msg.onWar()) s.show = Show.WAR;
            s.rebuildWidgets();
        } else mc.setScreen(new AtlasScreen(msg));
        if (waiting != null && mc.screen instanceof AtlasScreen s) s.placeFor(waiting, troops);
        waiting = null;
    }

    /** Opens the map to choose a spot for a captain to guard. */
    static void openPlacing(UUID hero, int with) {
        troops = with;
        waiting = hero;
        PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.AGAIN, 0, 0, ""));
    }

    /** The next click on the land is where a captain is to stand guard. */
    void placeFor(UUID hero, int with) {
        troops = with;
        captain = hero;
        placing = true;
        picked = null;
        beside = false;
        if (minecraft != null) rebuildWidgets();
    }

    /** What the server tells of the city that was gone up to. */
    public static void place(AtlasPlacePayload msg) {
        if (!(Minecraft.getInstance().screen instanceof AtlasScreen s) || s.picked == null || s.picked.x() != msg.x() || s.picked.z() != msg.z()) return;
        s.place = msg;
        s.way = msg.pick().orElse(null);
        if (msg.walk() && msg.doors().isPresent() && s.walk < 0) {
            s.walk = 0;
            s.walkAt = 0;
        }
        s.leader = msg.body().map(body -> {
            CreatureEntity c = Primordia.CREATURE.get().create(s.minecraft.level);
            if (c == null) return null;
            c.setGenome(body);
            c.setDress(msg.dress());
            c.setId(-7090);
            c.setPos(s.minecraft.player.position());
            return c;
        }).orElse(null);
        s.rebuildWidgets();
    }

    // ---- a nation ---------------------------------------------------------------------------------------------------

    /** The nation chosen in the list, and what the server told of it, once it has. */
    @Nullable private AtlasRace.Nation chosen;
    @Nullable private AtlasNation nation;

    /** The Atlas turns to a nation, or back to everything. */
    void choose(@Nullable AtlasRace.Nation n) {
        chosen = n;
        nation = null;
        if (n != null) {
            picked = null;
            PacketDistributor.sendToServer(new AtlasNationPayload.Ask(n.name(), n.colour()));
        }
        rebuildWidgets();
    }

    /** What the server tells of the nation that was chosen. */
    public static void nation(AtlasNationPayload msg) {
        if (!(Minecraft.getInstance().screen instanceof AtlasScreen s) || s.chosen == null || !s.chosen.name().equals(msg.name()) || s.chosen.colour() != msg.colour()) return;
        s.nation = new AtlasNation(msg);
        s.rebuildWidgets();
    }

    /** Talk to its ruler, and send a hero to the city it wants. */
    private FinePress[] nationPresses() {
        List<FinePress> out = new ArrayList<>();
        nation.of().places().stream().filter(p -> p.role() == AtlasNationPayload.Role.SEAT).findFirst()
                .ifPresent(p -> out.add(FinePress.word(Tidepool.tr(narrow() ? "atlas.nation.talk.short" : "atlas.nation.talk", nation.of().ruler()), () -> talk(CityTalk.to(p.x(), p.z())))));
        nation.of().move().filter(m -> !m.first()).flatMap(m -> things.stream().filter(t -> t.is() == Is.CITY && nation.target(t.x(), t.z())).findFirst())
                .ifPresent(t -> out.add(FinePress.gold(Tidepool.tr("atlas.nation.send", t.name()), () -> HeroPickScreen.askSend(t.x(), t.z()))));
        return out.toArray(FinePress[]::new);
    }

    // ---- what is on it ----------------------------------------------------------------------------------------------

    private void take(OpenAtlasPayload now) {
        OpenAtlasPayload was = atlas;
        atlas = now;
        if (now.onWar()) show = Show.WAR;
        Thing old = picked;
        things.clear();
        sites.clear();
        gather();
        pressing = press();
        picked = old == null ? null : things.stream().filter(t -> t.is() == old.is() && t.x() == old.x() && t.z() == old.z()).findFirst().orElse(null);
        if (picked == null) beside = false;
        hot = null;
        if (chosen != null) choose(now.tally().others().stream().filter(n -> n.name().equals(chosen.name()) && n.colour() == chosen.colour()).findFirst().orElse(null));
        List<Way> ways = now.roads().stream().map(r -> new Way(r.xs(), r.zs(), r.paved(), r.red())).toList();
        if (was != null && was.realms().equals(now.realms()) && was.roads().equals(now.roads()) && sites.equals(laid) && was.land().same(now.land())) return;
        laid = List.copyOf(sites);
        List<Site> stand = laid;
        land.show(() -> new Ground(now.land(), stand, now.realms(), ways));
    }

    /** The sites the land was last laid with. */
    private List<Site> laid = List.of();

    private void thing(Is is, int index, Site.Kind kind, int x, int z, int colour, String state, String name, String line, boolean yours) {
        thing(is, index, new Site(kind, x, z, colour, state), name, line, yours);
    }

    private void thing(Is is, int index, Site site, String name, String line, boolean yours) {
        sites.add(site);
        things.add(new Thing(is, index, sites.size() - 1, site.x(), site.z(), name, line, yours));
    }

    private void gather() {
        var a = atlas;
        thing(Is.HALL, 0, new Site(Site.Kind.HALL, a.hallX(), a.hallZ(), a.realms().isEmpty() ? PLAN : a.realms().get(0).colour(), "", a.reach()), a.town(), Tidepool.tr("atlas.yours"), true);
        for (int i = 0; i < a.cities().size(); i++) {
            var c = a.cities().get(i);
            if (c.met()) thing(Is.CITY, i, new Site(Site.sized(c.size()), c.x(), c.z(), c.colour(), "", c.ring() / 2), c.name(), where(cap(c.size()), c.x(), c.z()), !c.held().isEmpty());
            else thing(Is.CITY, i, Site.Kind.RUMOUR, c.x(), c.z(), FREE, "", c.name(), where(Tidepool.tr("atlas.rumoured"), c.x(), c.z()), false);
        }
        for (int i = 0; i < a.towns().size(); i++) {
            var t = a.towns().get(i);
            thing(Is.TOWN, i, new Site(Site.Kind.TOWN, t.x(), t.z(), stance(t.stance()), "", t.reach()), t.name(), Tidepool.tr("atlas.town." + (t.stance().equals("war") || t.stance().equals("allied") ? t.stance() : "neutral")), false);
        }
        for (int i = 0; i < a.tribes().size(); i++) {
            var t = a.tribes().get(i);
            if (t.kind().equals(AtlasView.CASTLE)) {
                thing(Is.CASTLE, i, Site.Kind.CASTLE, t.x(), t.z(), t.colour(), "", t.name(), t.line(), !a.realms().isEmpty() && t.colour() == (a.realms().get(0).colour() & 0xFFFFFF));
                continue;
            }
            thing(Is.TRIBE, i, Site.Kind.CAMP, t.x(), t.z(), t.colour(), "", t.name(), t.line(), t.kind().equals(AtlasView.TRIBE_YOURS) || t.kind().equals(AtlasView.TRIBE_WON));
        }
        for (int i = 0; i < a.springs().size(); i++) {
            var s = a.springs().get(i);
            thing(Is.SPRING, i, Site.Kind.SPRING, s.x(), s.z(), switch (s.state()) { case "yours" -> 0x58B068; case "free" -> FREE; case "eyed" -> 0xE0B030; default -> 0xC84848; }, s.cave(), s.name(), s.line(), s.state().equals("yours"));
        }
        for (int i = 0; i < a.posts().size(); i++) {
            var p = a.posts().get(i);
            thing(Is.POST, i, Site.Kind.POST, p.x(), p.z(), p.daysLeft() > 0 ? PLAN : 0x8A8A84, "", Tidepool.tr("atlas.post", p.kind()),
                    p.daysLeft() > 0 ? Tidepool.tr("atlas.post.line", p.yield(), p.daysLeft()) : Tidepool.tr("atlas.post.faded"), true);
        }
        for (int i = 0; i < a.nodes().size(); i++) {
            var n = a.nodes().get(i);
            if (a.posts().stream().noneMatch(p -> p.x() == n.x() && p.z() == n.z())) thing(Is.NODE, i, Site.Kind.NODE, n.x(), n.z(), 0, "", n.kind(), Tidepool.tr("atlas.node"), true);
        }
        for (int i = 0; i < a.wrecks().size(); i++) {
            var v = a.wrecks().get(i);
            thing(Is.WRECK, i, Site.Kind.WRECK, v.x(), v.z(), 0, "", Tidepool.tr("atlas.wreck", v.name()), v.line(), true);
        }
        for (int i = 0; i < a.roads().size(); i++) {
            var r = a.roads().get(i);
            if (r.stopped()) things.add(new Thing(Is.STOP, i, -1, r.stopX(), r.stopZ(), Tidepool.tr("atlas.stop"), Tidepool.tr("atlas.stop.line", r.to()), true));
        }
        var war = a.war();
        for (int i = 0; i < war.due().size(); i++) {
            var d = war.due().get(i);
            things.add(new Thing(Is.DUE, i, -1, d.x(), d.z(), Tidepool.tr("atlas.war.due"), d.line(), true));
        }
        for (int i = 0; i < war.pins().size(); i++) {
            var p = war.pins().get(i);
            things.add(new Thing(Is.PLAN, i, -1, p.x(), p.z(), p.text(), Tidepool.tr("atlas.war.by", p.by()), true));
        }
        for (int i = 0; i < war.members().size(); i++) {
            var m = war.members().get(i);
            things.add(new Thing(Is.MEMBER, i, -1, m.x(), m.z(), m.name(), Tidepool.tr("atlas.member"), true));
        }
        for (int i = 0; i < war.bands().size(); i++) {
            var b = war.bands().get(i);
            if (!b.task().isEmpty()) things.add(new Thing(Is.BAND, i, -1, b.x(), b.z(), b.name(), Tidepool.tr("hero.task." + b.task()) + ". " + Tidepool.tr("atlas.war.troops", b.troops()), true));
        }
        gatherSight();
    }

    /** Whom the town sees on the roads, and the sieges among its rivals. */
    private void gatherSight() {
        var sight = atlas.war().sight();
        for (int i = 0; i < sight.sieges().size(); i++) {
            var s = sight.sieges().get(i);
            things.add(new Thing(Is.SIEGE, i, -1, s.x(), s.z(), Tidepool.tr("atlas.siege"), s.line(), false));
        }
        for (int i = 0; i < sight.parties().size(); i++) {
            var p = sight.parties().get(i);
            things.add(new Thing(Is.PARTY, i, -1, p.x(), p.z(), p.name(), p.line(), false));
        }
    }

    @Nullable
    private WorldSight.Seen party(Thing t) { return t.is() == Is.PARTY ? atlas.war().sight().parties().get(t.index()) : null; }

    private String where(String what, int px, int pz) {
        int dx = px - atlas.hallX(), dz = pz - atlas.hallZ();
        return Tidepool.tr("atlas.where", what, (int) Math.round(Math.hypot(dx, dz)), AtlasView.direction(dx, dz));
    }

    private static String cap(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }

    private static int stance(String stance) {
        return switch (stance) { case "war" -> WAR; case "allied" -> ALLY; default -> FREE; };
    }

    @Nullable
    private OpenAtlasPayload.City city(@Nullable Thing t) { return t != null && t.is() == Is.CITY ? atlas.cities().get(t.index()) : null; }

    /** The civilization a city belongs to, if the town knows it: its border has its colour. */
    @Nullable
    private OpenAtlasPayload.Nation nation(OpenAtlasPayload.City c) {
        for (var n : atlas.war().nations()) if (n.x() == c.x() && n.z() == c.z()) return n;
        for (var n : atlas.war().nations()) if (c.met() && n.colour() == c.colour()) return n;
        return null;
    }

    /** Whether something stands in the light now. */
    private boolean lit(Thing t) {
        if (nation != null) return t.site() >= 0 ? nation.lit(t.x(), t.z()) : party(t) != null && party(t).colour() == nation.of().colour();
        return switch (show) {
            case ALL -> true;
            case YOURS -> t.yours() && t.is() != Is.DUE;
            case TRADE -> t.is() == Is.HALL || t.is() == Is.POST || t.is() == Is.SPRING || t.is() == Is.STOP || party(t) != null && party(t).kind() != WorldSight.Kind.LORD && party(t).kind() != WorldSight.Kind.PATROL && party(t).kind() != WorldSight.Kind.ARMY || t.is() == Is.CITY && atlas.cities().get(t.index()).met();
            case WAR -> t.is() == Is.HALL || t.is() == Is.CITY || t.is() == Is.CASTLE || t.is() == Is.TOWN || t.site() < 0 && t.is() != Is.STOP && (party(t) == null || party(t).kind() != WorldSight.Kind.CARAVAN);
        };
    }

    private boolean lit(int site) {
        for (Thing t : things) if (t.site() == site) return lit(t);
        return true;
    }

    // ---- the view ---------------------------------------------------------------------------------------------------

    /** Shows every city, town and the Hall, as far as that is still a view to look at; else the Hall and what is near. */
    private void fit() {
        double x0 = atlas.hallX() - 200, x1 = atlas.hallX() + 200, z0 = atlas.hallZ() - 160, z1 = atlas.hallZ() + 160;
        for (Thing t : things) if (t.is() == Is.CITY || t.is() == Is.TOWN) {
            x0 = Math.min(x0, t.x());
            x1 = Math.max(x1, t.x());
            z0 = Math.min(z0, t.z());
            z1 = Math.max(z1, t.z());
        }
        double all = Math.max((x1 - x0) * 0.85, (z1 - z0) * 1.25) + 160;
        widest = Math.max(Lens.CLOSEST * 1.5, Math.min(Lens.FARTHEST, all * 1.3));
        toFar = Math.max(Lens.CLOSEST, Math.min(widest, Math.min(all, 2600)));
        boolean whole = all <= 2600;
        x = toX = whole ? (x0 + x1) / 2 : atlas.hallX();
        z = toZ = whole ? (z0 + z1) / 2 : atlas.hallZ();
    }

    /** After news: how far off one can go now, with the view left where it is. */
    private void widen() {
        double atX = x, atZ = z, goX = toX, goZ = toZ, goFar = toFar;
        fit();
        x = atX;
        z = atZ;
        toX = goX;
        toZ = goZ;
        toFar = Math.min(widest, goFar);
    }

    /** The view never leaves the town's part of the world behind. */
    private void keepNear() {
        double r = atlas.radius();
        toX = Math.max(atlas.hallX() - r, Math.min(atlas.hallX() + r, toX));
        toZ = Math.max(atlas.hallZ() - r, Math.min(atlas.hallZ() + r, toZ));
    }

    /** Moves the view on its way. */
    private void glide() {
        long now = Util.getMillis();
        double k = last == 0 ? 0 : 1 - Math.exp(-Math.min(200, now - last) / 130.0);
        last = now;
        x += (toX - x) * k;
        z += (toZ - z) * k;
        far *= Math.pow(toFar / far, k);
        near += ((beside ? 1 : 0) - near) * k;
        close += ((walking() ? 0.5 : 1) - close) * k;
        if (walking()) goRound(now);
        if (near < 0.002 && !beside) near = 0;
        if (near > 0.998) near = 1;
    }

    /** Where the middle of the view is, in GUI pixels: a place gone up to stands a little to the right of its leader. */
    private double midX() { return width * (0.5 + 0.07 * near); }

    private double midY() { return height * (0.52 - 0.05 * near); }

    private Lens lens() {
        int level = land.level(far);
        Ground g = land.ground();
        double room = 9, lean = Lens.LOW, y = 2;
        Ground.Stand s = near > 0 && picked != null ? stand(picked) : null;
        if (s != null && g != null) {
            Lens there = g.beside(level, far, s);
            room = there.room() * close;
            lean = there.lean();
            y += (there.y() - 2) * near;
        }
        return new Lens(level, x, z, far, y, near, room, lean);
    }

    /** The sites that would stand in front of the place you are beside: they sink into the ground as you come closer. */
    private Set<Integer> before() {
        Ground g = land.ground();
        Ground.Stand s = near > 0 && picked != null ? stand(picked) : null;
        return s == null ? Set.of() : g.before(g.beside(land.level(far), far, s), s);
    }

    /** Whether something with no ground of its own stands in front of the place you are beside. What is at that place itself may. */
    private boolean before(double[] at) {
        Ground g = land.ground();
        Ground.Stand s = beside && picked != null ? stand(picked) : null;
        if (s == null) return false;
        int level = land.level(far);
        Lens there = g.beside(level, far, s);
        double wide = there.wide(), px = at[0] / wide, pz = at[1] / wide, size = there.size();
        return Math.hypot(px - s.x(), pz - s.z()) > there.room() * size + 2.5 * size && g.hides(there, s, px, g.high(level, px, pz), pz, 2 * size, 4.4 * size);
    }

    /** How something with ground of its own stands on the level that is on show, or null if that has no room for it. */
    @Nullable
    private Ground.Stand stand(Thing t) {
        Ground g = land.ground();
        if (g == null || t.site() < 0) return null;
        // The land on show may be the one from before the last news, with other places on it.
        Site is = sites.get(t.site());
        for (Ground.Stand s : g.shown(land.level(far))) {
            Site at = g.sites().get(s.site());
            if (at.x() == is.x() && at.z() == is.z() && at.kind() == is.kind()) return s;
        }
        return null;
    }

    /** Where you are drawn, in blocks. */
    private double[] you() {
        Ground g = land.ground();
        return g == null ? new double[]{atlas.youX() + 0.5, atlas.youZ() + 0.5} : g.drawn(land.level(far), far, atlas.youX() + 0.5, atlas.youZ() + 0.5);
    }

    /**
     * Where something with no ground of its own is drawn, in blocks. What is really at a place stands outside it, on the side
     * of the viewer, each a little further round; what is only near one stands on the side of it where it is.
     */
    private double[] spot(Thing t) {
        Ground g = land.ground();
        double tx = t.x(), tz = t.z();
        if (g == null) return new double[]{tx, tz};
        int level = land.level(far);
        Ground.Stand s = g.in(level, tx, tz);
        if (s == null) return g.outside(level, far, tx, tz, 2);
        double wide = Ground.wide(level), room = (g.sites().get(s.site()).kind().room * s.size() + 2) * Lens.size(level, far) * wide;
        double way = Math.toRadians(60 - 32 * (things.indexOf(t) % 4));
        return new double[]{s.x() * wide + Math.cos(way) * room, s.z() * wide + Math.sin(way) * room};
    }

    /** Where something is on the screen, in fine pixels: its middle, the top of it, and how far it reaches to each side. Null while it isn't in sight. */
    @Nullable
    private double[] at(Lens l, Thing t) {
        Ground g = land.ground();
        if (g == null) return null;
        double px, py, pz, room, tall;
        if (t.site() >= 0) {
            Ground.Stand s = stand(t);
            if (s == null) return null;
            Site.Kind k = sites.get(t.site()).kind();
            double size = s.size() * l.size();
            px = s.x();
            py = s.y();
            pz = s.z();
            room = k.room * size * 0.9;
            tall = size * (k == Site.Kind.CASTLE ? 6 : k.tall);
        } else {
            double[] spot = spot(t);
            px = spot[0] / l.wide();
            pz = spot[1] / l.wide();
            py = g.high(l.level(), px, pz);
            room = 1.6 * l.size();
            tall = 4.4 * l.size();
        }
        double[] low = l.project(px, py, pz, midX(), midY(), height), high = l.project(px, py + tall, pz - room * 0.3, midX(), midY(), height);
        if (low[2] < 1) return null;
        return new double[]{Fine.from(low[0]), Fine.from(low[1]), Fine.from(high[1]), Fine.from(room / low[2] * l.focal(height))};
    }

    /** What is under a spot of the screen, in fine pixels: small things before the large ones they stand by. */
    @Nullable
    private Thing under(Lens l, double mx, double my) {
        if (marks.over(mx, my)) return marks.at(mx, my);
        Thing best = null;
        double least = 1;
        for (Thing t : things) {
            double[] a = at(l, t);
            if (a == null) continue;
            double mid = (a[1] + a[2]) / 2, up = Math.max(5, (a[1] - a[2]) / 2 + a[3] * 0.35), d = Math.hypot((mx - a[0]) / Math.max(6, a[3]), (my - mid) / up) * (0.6 + 0.4 * Math.min(1, a[3] / 40));
            if (d < least) {
                least = d;
                best = t;
            }
        }
        return best;
    }

    /** The spot of the world under a spot of the screen, in blocks. */
    @Nullable
    private double[] ground(double mx, double my) {
        Lens l = lens();
        double[] at = l.ground(mx, my, midX(), midY(), height, 2);
        Ground g = land.ground();
        for (int i = 0; i < 3 && at != null && g != null; i++) at = l.ground(mx, my, midX(), midY(), height, g.high(l.level(), at[0] / l.wide(), at[1] / l.wide()));
        return at;
    }

    // ---- going about ------------------------------------------------------------------------------------------------

    private void pick(@Nullable Thing t) {
        if (t != null) {
            chosen = null;
            nation = null;
        }
        picked = t;
        if (!beside) {
            place = null;
            leader = null;
        }
        rebuildWidgets();
    }

    // ---- the first walk round a rival city ----------------------------------------------------------------------------

    private boolean walking() { return walk >= 0 && beside && place != null && place.doors().isPresent(); }

    /** On to the next of its three places once the time at this one is over. */
    private void goRound(long now) {
        if (near < 0.9) return;
        if (walkAt == 0) walkAt = now;
        if (now - walkAt >= VISIT) visitNext();
        else toward(WALK.get(walk));
    }

    private void visitNext() {
        walkAt = Util.getMillis();
        if (++walk < WALK.size()) toward(WALK.get(walk));
        else endWalk();
    }

    private void endWalk() {
        walk = -1;
        PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.WALKED, 0, 0, ""));
        if (picked != null) {
            toX = picked.x();
            toZ = picked.z();
        }
        rebuildWidgets();
    }

    private void toward(Bar b) {
        Ground.Stand s = picked == null ? null : stand(picked);
        if (s == null) return;
        int level = land.level(far);
        double[] at = door(b);
        double room = land.ground().sites().get(s.site()).kind().room * s.size() * Lens.size(level, far) * Ground.wide(level);
        toX = picked.x() + at[0] * room;
        toZ = picked.z() + at[2] * room * 0.5;
    }

    /** Where a way in is, from the middle of a city and as shares of its room: the gate, the crowd before the wall, and the market. */
    private static double[] door(Bar b) {
        return switch (b) {
            case FORCE -> new double[]{0.1, 0.5, 0.1};
            case SWAY -> new double[]{-0.85, 0.3, 0.2};
            case TRADE -> new double[]{0.95, 0.3, 0.2};
        };
    }

    /** How open a way is and why, in a line under its name. */
    private String why(Bar b, Doors d) {
        return switch (b) {
            case FORCE -> d.machines() > 0 ? Tidepool.tr("atlas.way.force.why.machines", d.defenders(), d.soldiers(), d.machines()) : Tidepool.tr("atlas.way.force.why", d.defenders(), d.soldiers());
            case SWAY -> Tidepool.tr("atlas.way.sway.why", Tidepool.tr("town.mood.band." + TownMood.band(d.mood()).id()), d.lit(), TownMood.PIPS);
            case TRADE -> Tidepool.tr("atlas.way.trade.why", place.leader(), Tidepool.bandName(d.standing()));
        };
    }

    private static String key(Bar b) { return "atlas.way." + b.name().toLowerCase(java.util.Locale.ROOT); }

    private static String key(Bar b, WayIn w) { return key(b) + "." + w.name().toLowerCase(java.util.Locale.ROOT); }

    /** What would open it, in a sentence. */
    private static String how(Bar b, Doors d) {
        WayIn w = d.way(b);
        return b == Bar.FORCE ? Tidepool.tr(key(b, w) + ".how", d.needed(true), d.needed(false)) : Tidepool.tr(key(b, w) + ".how");
    }

    /** The way whose bar is under the mouse, while one can be picked. */
    @Nullable
    private Bar wayAt(double px, double py) {
        if (!beside || walking() || place == null || place.doors().isEmpty() || py < waysY() + 12 || py > waysY() + 40) return null;
        int n = (int) Math.floor((px - EDGE) / eachWay());
        return n < 0 || n >= Bar.values().length ? null : Bar.values()[n];
    }

    /** The room each of the three bars has. */
    private double eachWay() { return ((wide() ? w * 0.68 : w - EDGE) - EDGE) / 3; }

    /** Down beside what is picked. */
    private void closer() {
        if (picked == null) return;
        place = null;
        leader = null;
        toX = picked.x();
        toZ = picked.z();
        beside = picked.site() >= 0 && stand(picked) != null;
        if (!beside) toFar = Math.max(Lens.CLOSEST, toFar / 2);
        var c = city(picked);
        if (c != null && c.met()) PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.CLOSER, c.x(), c.z(), ""));
        rebuildWidgets();
    }

    private void back() {
        if (walking()) endWalk();
        beside = false;
        rebuildWidgets();
    }

    /** The next thing in the light, going from west to east. */
    private void step(int by) {
        List<Thing> all = things.stream().filter(this::lit).filter(t -> t.site() < 0 || stand(t) != null).sorted(Comparator.comparingInt(Thing::x).thenComparingInt(Thing::z)).toList();
        if (all.isEmpty()) return;
        int i = all.indexOf(picked);
        Thing next = all.get(i < 0 ? 0 : Math.floorMod(i + by, all.size()));
        boolean was = beside;
        picked = next;
        toX = next.x();
        toZ = next.z();
        if (was) closer();
        else pick(next);
    }

    private void zoom(double by) {
        if (beside) {
            if (by > 1) back();
            return;
        }
        if (by < 1 && toFar <= Lens.CLOSEST * 1.01 && picked != null) {
            closer();
            return;
        }
        toFar = Math.max(Lens.CLOSEST, Math.min(widest, toFar * by));
    }

    // ---- the buttons ------------------------------------------------------------------------------------------------

    @Override
    protected void init() {
        this.font = Tidepool.font();
        w = Fine.from(width);
        h = Fine.from(height);
        plan = null;
        if (writing) {
            slip();
            return;
        }
        if (beside && picked != null) {
            besides();
            return;
        }
        if (placing) {
            end(h - 19, FinePress.word(Tidepool.tr("atlas.war.cancel"), this::stopPlacing));
            return;
        }
        row = false;
        List<FinePress> words = new ArrayList<>();
        for (Show s : Show.values()) words.add(FinePress.word(Tidepool.tr("atlas.show." + s.name().toLowerCase(java.util.Locale.ROOT)), () -> {
            show = s;
            chosen = null;
            nation = null;
            if (s == Show.WAR) PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.LOOK, 0, 0, ""));
            if (picked != null && !lit(picked)) pick(null);
            else rebuildWidgets();
        }).on(() -> show == s));
        double need = words.stream().mapToInt(FinePress::wide).sum() + 13 * words.size();
        FinePress[] act = act();
        if (narrow()) {
            // The words and < > stand at the left and the buttons at the right, or the words over all of them if that is too much for one row.
            List<FinePress> buttons = new ArrayList<>();
            for (FinePress b : act) if (b.bone()) buttons.add(b);
                else words.add(b);
            double all = 11 * words.size() + words.stream().mapToInt(FinePress::wide).sum() + buttons.stream().mapToInt(b -> b.wide() + 9).sum();
            row = all <= w - 2 * EDGE;
            if (row) {
                double at = EDGE;
                for (FinePress b : words) at += addRenderableWidget(b).at(at, h - 15).wide() + 11;
                end(h - 19, buttons.toArray(FinePress[]::new));
            } else words.subList(Show.values().length, words.size()).clear();
        }
        if (!row) {
            double left = end(h - 19, act), wx = narrow() ? w - EDGE - need + 13 : left - need, wy = narrow() ? h - 33 : h - 15;
            for (FinePress b : words) wx += addRenderableWidget(b).at(wx, wy).wide() + 13;
        }
        double y = h / 2 - 14;
        for (var b : List.of(PlaceScreen.tip(FinePress.word("+", () -> zoom(1 / 1.5)), Component.literal(Tidepool.tr("atlas.zoom_in"))),
                PlaceScreen.tip(FinePress.word("-", () -> zoom(1.5)), Component.literal(Tidepool.tr("atlas.zoom_out"))))) {
            addRenderableWidget(b).at(w - EDGE - b.wide(), y);
            y += 16;
        }
    }

    /** Whether a narrow window has all its words and buttons in one row. */
    private boolean row;

    private boolean narrow() { return w < 430; }

    /** What can be done with what is picked, the likeliest last. */
    private FinePress[] act() {
        if (nation != null) return nationPresses();
        List<FinePress> out = new ArrayList<>();
        FinePress next = PlaceScreen.tip(FinePress.word(">", () -> step(1)), Component.literal(Tidepool.tr("atlas.next")));
        FinePress before = PlaceScreen.tip(FinePress.word("<", () -> step(-1)), Component.literal(Tidepool.tr("atlas.before")));
        if (show == Show.WAR) out.add(FinePress.plaque(Tidepool.tr("atlas.war.pin_tool"), () -> {
            placing = true;
            captain = null;
            pick(null);
        }));
        out.add(before);
        out.add(next);
        if (picked == null) return out.toArray(FinePress[]::new);
        if (picked.is() == Is.BAND && atlas.war().bands().get(picked.index()).yours())
            out.add(FinePress.gold(Tidepool.tr("atlas.duty"), () -> HeroPickScreen.ask(atlas.war().bands().get(picked.index()).hero())));
        else if (picked.is() == Is.PLAN && atlas.war().pins().get(picked.index()).yours())
            out.add(FinePress.plaque(Tidepool.tr("atlas.war.unpin"), () -> PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.UNPIN, atlas.war().pins().get(picked.index()).id(), 0, ""))));
        else out.add(FinePress.gold(Tidepool.tr("atlas.closer"), this::closer));
        return out.toArray(FinePress[]::new);
    }

    /** Puts buttons at the right end of a line, the last one furthest right. Returns where the first begins. */
    private double end(double y, FinePress... all) {
        double at = w - EDGE;
        for (int i = all.length - 1; i >= 0; i--) {
            FinePress b = addRenderableWidget(all[i]);
            at -= b.wide();
            b.at(at, b.bone() ? y : y + 4);
            at -= 9;
        }
        return at;
    }

    private void besides() {
        var c = city(picked);
        if (walking()) {
            end(h - 19, FinePress.word(Tidepool.tr("atlas.walk.skip"), this::endWalk));
            return;
        }
        end(waysY() - 2, FinePress.word(Tidepool.tr("atlas.back"), this::back));
        if (c == null || !c.met()) return;
        // A hero can be sent once the town holds a second city.
        FinePress send = atlas.cities().stream().allMatch(o -> o.held().isEmpty()) ? null : FinePress.plaque(Tidepool.tr("atlas.send"), () -> HeroPickScreen.askSend(c.x(), c.z()));
        if (!c.held().isEmpty()) {
            if (send != null) end(h - 19, send);
            return;
        }
        String who = place == null ? Tidepool.tr("atlas.write") : Tidepool.tr("atlas.write.to", place.leader());
        FinePress raid = FinePress.plaque(Tidepool.tr("atlas.raid"), () -> talk(CityTalk.raid(c.x(), c.z()))), write = FinePress.gold(who, () -> talk(CityTalk.to(c.x(), c.z())));
        if (send == null) end(h - 19, raid, write);
        else end(h - 19, send, raid, write);
    }

    private static void talk(String what) {
        PacketDistributor.sendToServer(new CityTalkActionPayload(CityTalk.LETTER, what));
    }

    /** The line a plan is written on. */
    private void slip() {
        double unit = 1 / Fine.from(1);
        plan = addRenderableWidget(new EditBox(font, (int) (EDGE * unit), (int) ((h - 21) * unit), (int) (Math.min(220, w - 2 * EDGE - 130) * unit), 16, Component.literal(Tidepool.tr("atlas.war.plan"))));
        plan.setMaxLength(WarMap.TEXT);
        plan.setHint(Component.literal(Tidepool.tr("atlas.war.hint")));
        plan.setValue(draft);
        plan.setResponder(t -> draft = t);
        setInitialFocus(plan);
        end(h - 19, FinePress.word(Tidepool.tr("atlas.war.cancel"), this::stopPlacing), FinePress.gold(Tidepool.tr("atlas.war.pin"), this::pin));
    }

    private void pin() {
        if (draft.isBlank()) return;
        PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.PIN, pinX, pinZ, draft));
        stopPlacing();
    }

    private void stopPlacing() {
        placing = writing = false;
        captain = null;
        draft = "";
        rebuildWidgets();
    }

    // ---- drawing ----------------------------------------------------------------------------------------------------

    private final AtlasMarks<Thing> marks = new AtlasMarks<>();
    @Nullable private List<String> tip;
    private double mx, my;

    @Override
    public void renderBackground(GuiGraphics g, int mouseX, int mouseY, float partialTick) {}

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void removed() {
        land.close();
        super.removed();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        glide();
        Lens l = lens();
        mx = Fine.from(mouseX);
        my = Fine.from(mouseY);
        tip = null;
        hot = pressed && dragged || beside || onButton(mouseX, mouseY) ? null : under(l, mx, my);
        g.flush();
        Thing lead = hot != null ? hot : picked;
        away = before();
        land.draw(l, midX(), midY(), width, height, beside ? s -> true : this::lit, lead == null || beside ? -1 : lead.site(), away, Math.max(0, 1 - near * 1.5), tokens(), bodies(l));
        marks.start(w, h, narrow(), news(), told() ? atlas.tally() : AtlasRace.Tally.NONE);
        names(l);
        try (Fine f = Fine.open(g)) {
            if (!beside) ways(f, l);
            if (!beside) moveWay(f, l);
            g.fillGradient(0, 0, (int) Math.ceil(w), 58, 0x9A120B08, 0x00120B08);
            double down = beside ? waysY() - 34 : h - 62;
            f.shade(0, down, w, h - down, 0xD8120B08, true);
            marks.drawTags(f, hot, picked != null || nation == null ? picked : things.stream().filter(t -> t.site() >= 0 && nation.target(t.x(), t.z())).findFirst().orElse(null));
            if (writing) f.say(Component.literal(Tidepool.tr("atlas.war.plan")), EDGE, h - 34, GOLD, 0);
            else if (placing) f.say(Component.literal(Tidepool.tr(captain == null ? "atlas.war.place" : "atlas.war.guard")), EDGE, h - 15, GOLD, 0);
            else if (beside && picked != null) close(f);
            else over(f);
        }
        for (var r : renderables) r.render(g, mouseX, mouseY, pt);
        if (tip != null) Theme.CIV.tooltip(g, font, tip, mouseX, mouseY, width, height);
    }

    /** Whether the words over the whole land are on show, with who holds what. */
    private boolean told() { return !beside && !writing && !placing; }

    /** The dotted ways ahead of those who go to trade or to attack, as far as the town knows where. */
    private void ways(Fine f, Lens l) {
        Ground g = land.ground();
        if (g == null) return;
        for (Thing t : things) {
            var p = party(t);
            if (p != null && p.kind() == WorldSight.Kind.CIRCLE && lit(t)) circle(f, l, g, p);
            if (p == null || !p.way() || !lit(t)) continue;
            double[] from = spot(t);
            double x0 = from[0] / l.wide(), z0 = from[1] / l.wide(), x1 = p.toX() / l.wide(), z1 = p.toZ() / l.wide(), all = Math.hypot(x1 - x0, z1 - z0);
            // It ends at the wall of the place it goes to.
            Ground.Stand s = g.in(l.level(), p.toX(), p.toZ());
            double end = all < 0.01 ? 0 : 1 - (s == null ? 0 : g.sites().get(s.site()).kind().room * s.size() * l.size() * 0.9 / all);
            List<double[]> line = new ArrayList<>();
            for (int i = 0; i <= 24 && end > 0; i++) {
                double k = end * i / 24, px = x0 + (x1 - x0) * k, pz = z0 + (z1 - z0) * k;
                double[] at = l.project(px, g.high(l.level(), px, pz) + 0.2, pz, midX(), midY(), height);
                if (at[2] < 1) break; // behind the viewer
                line.add(new double[]{Fine.from(at[0]), Fine.from(at[1])});
            }
            marks.way(f, line, p.colour());
        }
    }

    /** A dotted circle on the land: what is looked for is somewhere in it. */
    private void circle(Fine f, Lens l, Ground g, WorldSight.Seen p) {
        double wide = p.toX() - p.x();
        List<double[]> line = new ArrayList<>();
        for (int i = 0; i <= 48; i++) {
            double a = i * Math.PI / 24, px = (p.x() + Math.cos(a) * wide) / l.wide(), pz = (p.z() + Math.sin(a) * wide) / l.wide();
            double[] at = l.project(px, g.high(l.level(), px, pz) + 0.2, pz, midX(), midY(), height);
            if (at[2] < 1) return; // behind the viewer
            line.add(new double[]{Fine.from(at[0]), Fine.from(at[1])});
        }
        marks.way(f, line, p.colour());
    }

    /** The dotted way of the chosen nation's move, from the city it sets out from to its target. */
    private void moveWay(Fine f, Lens l) {
        Ground g = land.ground();
        if (g == null || nation == null || nation.of().move().isEmpty()) return;
        var m = nation.of().move().get();
        List<double[]> line = new ArrayList<>();
        for (int i = 0; i <= 24; i++) {
            double k = i / 24.0, px = (m.fromX() + (m.x() - m.fromX()) * k) / l.wide(), pz = (m.fromZ() + (m.z() - m.fromZ()) * k) / l.wide();
            double[] at = l.project(px, g.high(l.level(), px, pz) + 0.2, pz, midX(), midY(), height);
            if (at[2] < 1) break; // behind the viewer
            line.add(new double[]{Fine.from(at[0]), Fine.from(at[1])});
        }
        marks.way(f, line, nation.of().colour());
    }

    private boolean onButton(double x, double y) { return getChildAt(x, y).isPresent(); }

    private List<AtlasLandView.Token> tokens() {
        List<AtlasLandView.Token> out = new ArrayList<>();
        for (Thing t : things) if (t.site() < 0 && lit(t)) {
            double[] at = spot(t);
            if (before(at)) continue;
            var party = party(t);
            Models.Token what = switch (t.is()) {
                case DUE -> Models.Token.DUE;
                case PLAN -> Models.Token.PLAN;
                case MEMBER -> Models.Token.MEMBER;
                case BAND -> Models.Token.TENT;
                case SIEGE -> Models.Token.SIEGE;
                case PARTY -> switch (party.kind()) { case LORD, PATROL -> Models.Token.LORD; case ARMY -> Models.Token.ARMY; case ROBBERS -> Models.Token.ROBBERS; case CARAVAN -> Models.Token.CARAVAN; case TRACKS -> Models.Token.STOP; case HIDEOUT -> Models.Token.TENT; case HEARD, CIRCLE -> Models.Token.RING; case ASKED -> Models.Token.PLAN; };
                default -> Models.Token.STOP;
            };
            int colour = switch (t.is()) {
                case PLAN -> PLAN;
                case MEMBER -> ALLY;
                case BAND -> sites.get(0).colour();
                case SIEGE -> atlas.war().sight().sieges().get(t.index()).colour();
                case PARTY -> party.colour();
                default -> WAR;
            };
            // Whoever is on the road looks where they go; robbers sit by their fire.
            boolean goes = party != null && party.kind() != WorldSight.Kind.ROBBERS && party.kind() != WorldSight.Kind.CIRCLE && Math.hypot(party.toX() - t.x(), party.toZ() - t.z()) > 8;
            float yaw = goes ? (float) Math.toDegrees(Math.atan2(party.toX() - t.x(), t.z() - party.toZ())) : 0;
            out.add(new AtlasLandView.Token(what, colour, at[0], at[1], yaw, 1));
        }
        // Your dart lies on the ground with its tip on the spot. Hung over it, it would seem to be north of there. It breathes about its tip.
        double[] me = you();
        if (!beside) out.add(new AtlasLandView.Token(Models.Token.YOU, 0xE03030, me[0], me[1], atlas.youYaw() + 180, 1.05 + Math.sin(Util.getMillis() / 400.0) * 0.07));
        return out;
    }

    private List<AtlasLandView.Body> bodies(Lens l) {
        Ground.Stand s = leader == null || picked == null || near < 0.25 ? null : stand(picked);
        if (s == null) return List.of();
        double room = land.ground().sites().get(s.site()).kind().room * s.size() * l.size(), bx = s.x() - room * 0.72, bz = s.z() + room * 0.86;
        return List.of(new AtlasLandView.Body(leader, bx, land.ground().high(l.level(), bx, bz), bz, -24, room * 0.62));
    }

    // ---- names ------------------------------------------------------------------------------------------------------

    /** The names of what stands in the light, those that matter most first: a name with no room is left out, unless it is picked. */
    private void names(Lens l) {
        if (land.ground() == null) return;
        if (beside && picked != null) {
            besideNames(l);
            return;
        }
        List<Thing> order = new ArrayList<>();
        if (hot != null) order.add(hot);
        if (picked != null && picked != hot) order.add(picked);
        int least = order.size();
        for (Thing t : things) if (lit(t) && t != hot && t != picked) order.add(t);
        order.subList(least, order.size()).sort(Comparator.comparingInt(this::rank));
        for (int i = 0; i < order.size(); i++) {
            Thing t = order.get(i);
            double[] a = at(l, t);
            if (a == null || i >= least && small(t, a)) continue;
            if (nation != null && t.site() >= 0) { // the target first: it is the one that must have room
                marks.tag(font, a[0], a[2], t.name(), nation.colour(t.x(), t.z()), nation.under(t.x(), t.z(), narrow()), nation.underColour(t.x(), t.z()), nation.lead(t.x(), t.z()).orElse(null), t, i < least || nation.target(t.x(), t.z()));
                continue;
            }
            // A narrow window has no room for second lines.
            marks.tag(font, a[0], a[2], t.name(), t == picked ? GOLD : colour(t), narrow() ? "" : under(t), offers(t) && show == Show.ALL ? Tidepool.mix(Bar.TRADE.colour(), 0xFFFFFFFF, 0.3) : SOFT, lead(t).orElse(null), t, i < least);
        }
        // Over the dart, which may lie north of its tip.
        double[] you = you();
        double px = you[0] / l.wide(), pz = you[1] / l.wide(), south = Math.cos(Math.toRadians(atlas.youYaw()));
        double[] me = l.project(px, land.ground().high(l.level(), px, pz) + 0.8 * l.size(), pz - (Math.max(0, 3.7 * south) + 1.5 * Math.sqrt(1 - south * south)) * l.size(), midX(), midY(), height);
        if (me[2] > 1 && Math.hypot(atlas.youX() - atlas.hallX(), atlas.youZ() - atlas.hallZ()) > far * 0.12) tag(Fine.from(me[0]), Fine.from(me[1]), Tidepool.tr("atlas.you"), 0xFFFF9A8A, "", SOFT, null, false);
    }

    /** Which names come first where there is no room for all: whoever is on the move, the Hall, cities somebody is winning, then the rest by size. */
    private int rank(Thing t) {
        if (nation != null && t.site() >= 0) return nation.target(t.x(), t.z()) ? -1 : nation.role(t.x(), t.z()).map(Enum::ordinal).orElse(9);
        return t.site() < 0 ? 0 : t.is() == Is.HALL ? 1 : lead(t).isPresent() ? 2 : 3 + sites.get(t.site()).kind().ordinal();
    }

    /** Who is furthest along with winning a city. */
    private Optional<AtlasRace.Lead> lead(Thing t) {
        var c = city(t);
        return c == null || !c.met() ? Optional.empty() : AtlasRace.furthest(c.leads());
    }

    /** Whether your Trade at a city is full, so that it can be bought. */
    private boolean offers(Thing t) {
        var c = city(t);
        return c != null && c.met() && c.held().isEmpty() && c.bars().trade() >= RivalCityRules.JOIN;
    }

    /** Whether something is too small a matter to be named at this distance. */
    private boolean small(Thing t, double[] a) {
        return switch (t.is()) {
            case TRIBE -> a[3] < 13 && show != Show.YOURS || far > 1500;
            case SPRING, POST, NODE, WRECK -> far > 700 && show == Show.ALL;
            case PARTY -> party(t).kind() != WorldSight.Kind.ARMY && far > 1200;
            case CASTLE -> far > 2600;
            default -> false;
        };
    }

    private int colour(Thing t) {
        if (t.is() == Is.HALL) return 0xFFB9D2FF;
        if (t.is() == Is.DUE || t.is() == Is.STOP || t.is() == Is.SIEGE) return BAD;
        var c = city(t);
        if (c != null && !c.met()) return SOFT;
        if (t.is() == Is.TOWN) return switch (atlas.towns().get(t.index()).stance()) { case "war" -> BAD; case "allied" -> GOOD; default -> WHITE; };
        return t.yours() ? 0xFFB9D2FF : WHITE;
    }

    /** What stands under a name now: how a city matters to what is on show. */
    private String under(Thing t) {
        var c = city(t);
        if (c != null && !c.met()) return Tidepool.tr("atlas.somewhere");
        if (t.is() == Is.HALL) return Tidepool.tr("atlas.yours");
        if (t.is() == Is.DUE || c == null) return "";
        if (show == Show.TRADE) return Tidepool.tr(route(c) != null && route(c).open() ? "atlas.route" : "atlas.route.none");
        if (show == Show.WAR && nation(c) != null) return nation(c).name();
        return !c.held().isEmpty() ? Tidepool.tr("atlas.yours.city") : offers(t) ? Tidepool.tr("atlas.offers") : c.mood();
    }

    @Nullable
    private OpenAtlasPayload.Route route(OpenAtlasPayload.City c) {
        for (var r : atlas.routes()) if (r.city().equals(c.name())) return r;
        return null;
    }

    private void besideNames(Lens l) {
        Ground g = land.ground();
        Ground.Stand s = stand(picked);
        if (s == null) return;
        double room = g.sites().get(s.site()).kind().room * s.size() * l.size();
        if (place != null) {
            double bx = s.x() - room * 0.72, bz = s.z() + room * 0.86;
            if (leader != null) spot(l, bx, g.high(l.level(), bx, bz) + room * 0.66, bz, place.leader(), GOLD, place.title(), SOFT);
            else spot(l, s.x(), s.y() + room * 0.5, s.z() + room * 0.7, place.leader(), GOLD, place.title(), SOFT);
            if (place.doors().isPresent()) {
                Doors d = place.doors().get();
                for (Bar b : WALK) if (!walking() || b == WALK.get(walk)) {
                    double[] at = door(b);
                    boolean best = b == d.best() && d.way(b) != WayIn.SHUT;
                    double up = b == Bar.FORCE && g.sites().get(s.site()).kind() == Site.Kind.CITY ? 0.86 : at[1];
                    spot(l, s.x() + room * at[0], s.y() + room * up, s.z() + room * at[2], Tidepool.tr(key(b, d.way(b))), walking() ? WHITE : best ? GOLD : d.way(b) == WayIn.SHUT ? SOFT : WHITE, why(b, d), SOFT);
                }
                return;
            }
            spot(l, s.x() + room * 0.1, s.y() + room * (g.sites().get(s.site()).kind() == Site.Kind.CITY ? 0.86 : 0.6), s.z() - room * 0.3, place.guards(), WHITE, "", SOFT);
            spot(l, s.x() + room * 0.95, s.y() + room * 0.2, s.z() + room * 0.1, place.goods(), WHITE, "", SOFT);
        }
        for (Thing t : things) if (t != picked && t.site() >= 0 && sites.get(t.site()).kind().stays()) {
            Ground.Stand o = stand(t);
            if (o == null || away.contains(o.site())) continue;
            double[] a = at(l, t);
            if (a != null && a[2] > 46 && a[2] < waysY() - 60) tag(a[0], a[2], t.name(), colour(t), "", SOFT, null, false);
        }
    }

    private void spot(Lens l, double px, double py, double pz, String line, int colour, String under, int underColour) {
        double[] s = l.project(px, py, pz, midX(), midY(), height);
        if (s[2] > 1 && !line.isEmpty()) tag(Fine.from(s[0]), Fine.from(s[1]), line, colour, under, underColour, null, true);
    }

    private void tag(double px, double py, String line, int colour, String under, int underColour, @Nullable Thing of, boolean must) {
        marks.tag(font, px, py, line, colour, under, underColour, null, of, must);
    }

    // ---- words over the land ----------------------------------------------------------------------------------------

    /** What presses, the worst first: what is due, then who is winning a city of yours. Up to three lines stand at the top right. */
    private List<String> pressing = List.of();

    private int news() { return Math.min(3, pressing().size()); }

    /** The same while a nation is chosen: when its move lands. */
    private List<String> pressing() {
        if (nation == null) return pressing;
        String when = nation.when(narrow());
        return when.isEmpty() ? List.of() : nation.early() && !narrow() ? List.of(when, Tidepool.tr("atlas.nation.early")) : List.of(when);
    }

    private List<String> press() {
        List<String> out = new ArrayList<>(atlas.war().due().stream().map(OpenAtlasPayload.Due::line).toList());
        record Threat(String city, AtlasRace.Lead by) {}
        List<Threat> all = new ArrayList<>();
        for (var c : atlas.cities()) if (!c.held().isEmpty()) AtlasRace.threats(c.leads()).stream().findFirst().ifPresent(l -> all.add(new Threat(c.name(), l)));
        all.sort(Comparator.comparingInt(t -> -t.by().points()));
        for (Threat t : all) out.add(Tidepool.tr("atlas.news." + t.by().bar().name().toLowerCase(java.util.Locale.ROOT), t.by().who(), t.city()));
        return out;
    }

    private void over(Fine f) {
        f.say(Tidepool.title(Tidepool.fitTitle(font, Tidepool.tr("atlas.name"), (int) (w * 0.5))), EDGE, 9, WHITE, 0);
        if (!narrow() && nation != null) line(f, Tidepool.tr("atlas.nation.title", nation.of().name()), EDGE, 24, w * 0.45, nation.ink(), List.of());
        else if (!narrow()) line(f, Tidepool.tr("atlas.clouds"), EDGE, 24, news() == 0 ? w - 2 * EDGE : w * 0.45, SOFT, List.of());
        for (int i = 0; i < news(); i++) {
            String d = pressing().get(i), fit = Tidepool.fit(font, d, (int) (w * 0.48));
            f.say(Component.literal(fit), w - EDGE, 9 + i * 11, nation != null && i > 0 ? SOFT : BAD, 1);
            if (mx > w - EDGE - font.width(fit) && my >= 8 + i * 11 && my < 19 + i * 11) tip = split(List.of(d));
        }
        List<String> held = marks.drawTally(f, font, mx, my, chosen);
        if (held != null && tip == null) tip = split(held);
        Thing t = hot != null ? hot : picked;
        double y = h - (narrow() ? 47 : 26), room = narrow() ? w - 2 * EDGE : w * 0.5 - EDGE;
        if (t == null && nation != null) {
            double after = EDGE + font.width(Tidepool.fit(font, nation.of().name(), (int) room)) + 5;
            line(f, nation.of().name(), EDGE, y, room, nation.ink(), List.of());
            line(f, nation.does(narrow()), after, y, EDGE + room - after, WHITE, List.of());
            line(f, nation.why(), EDGE, y + 12, room, SOFT, List.of());
            return;
        }
        if (t == null) {
            if (narrow()) line(f, Tidepool.tr("atlas.hint.short"), EDGE, row ? y + 12 : h - 15, w * 0.55, SOFT, List.of()); // under the words, if those have a row of their own
            else line(f, Tidepool.tr("atlas.hint"), EDGE, y + 12, room, SOFT, List.of());
            return;
        }
        line(f, t.name(), EDGE, y, room, GOLD, List.of());
        String race = race(t);
        if (!race.isEmpty() && narrow()) { // one line has to do
            line(f, race, EDGE, y + 12, room, WHITE, List.of(about(t)));
            return;
        }
        double after = EDGE + font.width(Tidepool.fit(font, t.name(), (int) room)) + 8;
        if (!race.isEmpty() && after < EDGE + room - 40) line(f, race, after, y, EDGE + room - after, WHITE, List.of());
        line(f, about(t), EDGE, y + 12, narrow() ? w - 2 * EDGE : room, SOFT, List.of());
    }

    /** Who is winning a city, in a sentence; nothing for anything else. */
    private String race(Thing t) {
        var c = city(t);
        if (c == null || !c.met()) return "";
        if (offers(t)) return Tidepool.tr(narrow() ? "atlas.race.offer.short" : "atlas.race.offer");
        return lead(t).map(l -> l.yours() ? Tidepool.tr("atlas.race.you", l.bar().displayName, l.points()) : Tidepool.tr("atlas.race.they", l.who(), l.bar().displayName, l.points()))
                .orElseGet(() -> Tidepool.tr(c.held().isEmpty() ? "atlas.race.none" : "atlas.race.safe"));
    }

    /** One line on something: for a city, how it feels, or how firmly you hold it, and whose it is. */
    private String about(Thing t) {
        var c = city(t);
        if (c == null || !c.met()) return t.line();
        List<String> out = new ArrayList<>(List.of(t.line()));
        if (show == Show.WAR && nation(c) != null) out.addAll(0, nation(c).lines());
        else out.add(c.held().isEmpty() ? Tidepool.bandName(c.relation()) : Tidepool.tr("city.bar.loyalty") + " " + c.loyalty());
        return String.join(". ", out.stream().map(s -> s.endsWith(".") ? s.substring(0, s.length() - 1) : s).toList()) + ".";
    }

    /** A line that is cut where it has no more room; the mouse over it says all of it, and what more there is to say. */
    private void line(Fine f, String text, double lx, double ly, double room, int colour, List<String> more) {
        String fit = Tidepool.fit(font, text, (int) Math.max(20, room));
        f.say(Component.literal(fit), lx, ly, colour, 0);
        if (mx < lx || mx > lx + font.width(fit) || my < ly - 1 || my > ly + 10 || fit.equals(text) && more.isEmpty()) return;
        List<String> all = new ArrayList<>();
        if (!fit.equals(text) || more.isEmpty()) all.add(text);
        all.addAll(more);
        tip = split(all);
    }

    private List<String> split(List<String> lines) {
        List<String> out = new ArrayList<>();
        for (String s : lines) {
            String in = s.startsWith("  ") ? "  " : "";
            font.getSplitter().splitLines(s.strip(), 220, Style.EMPTY).forEach(q -> out.add(in + q.getString().strip()));
        }
        return out;
    }

    // ---- beside a place ---------------------------------------------------------------------------------------------

    /** Whether the three ways and the buttons are in one row. */
    private boolean wide() { return w >= 560; }

    private double waysY() { return h - (wide() ? 46 : 62); }

    private void close(Fine f) {
        var c = city(picked);
        f.say(Tidepool.title(Tidepool.fitTitle(font, picked.name(), (int) (w * 0.6))), EDGE, 9, WHITE, 0);
        if (c == null || !c.met()) {
            plainly(f);
            return;
        }
        Feeling feels = Feeling.of(c.relation());
        f.icon(feels.icon, EDGE, 24);
        line(f, Tidepool.tr("atlas.feels", Tidepool.bandName(c.relation())), EDGE + 12, 24, w * 0.6, c.relation() < 0 ? BAD : c.relation() > 0 ? GOOD : SOFT, c.feeling());
        List<String> card = new ArrayList<>(c.card());
        if (nation(c) != null) {
            card.add(nation(c).name());
            nation(c).lines().forEach(s -> card.add("  " + s));
        }
        line(f, place == null ? picked.line() : place.line(), EDGE, 36, w * 0.6, SOFT, card);
        if (!c.people().isEmpty()) line(f, Tidepool.tr("its_people") + ": " + PeopleWords.lives(c.people()), EDGE, 48, w * 0.6, SOFT, PeopleWords.more(c.people()));
        double y = waysY();
        if (walking()) {
            Bar b = WALK.get(walk);
            f.say(Component.literal(b.displayName), EDGE, y, GOLD, 0);
            line(f, Tidepool.tr((b == Bar.SWAY ? key(b, place.doors().orElseThrow().way(b)) : key(b)) + ".walk"), EDGE, y + 13, w - 2 * EDGE, WHITE, List.of());
            return;
        }
        if (!c.held().isEmpty()) {
            line(f, Tidepool.tr("atlas.held", c.name()), EDGE, y, w * 0.7, GOLD, List.of());
            // Your loyalty there, and beside it what others are winning it from you with.
            List<AtlasRace.Lead> threats = AtlasRace.threats(c.leads());
            double room = threats.isEmpty() ? Math.min(240, w - 2 * EDGE) : (w - 2 * EDGE) / (1 + threats.size());
            way(f, "heart_social", Tidepool.tr("city.bar.loyalty"), c.loyalty(), threats.isEmpty() ? String.join(". ", c.progress().subList(Math.min(1, c.progress().size()), c.progress().size())) : "", EDGE, y + 15, room - (threats.isEmpty() ? 0 : 10), null, c.progress());
            for (int i = 0; i < threats.size(); i++) {
                AtlasRace.Lead l = threats.get(i);
                way(f, icon(l.bar()), l.bar().displayName, l.points(), Tidepool.tr("atlas.race.they.short", l.who()), EDGE + (i + 1) * room, y + 15, room - 10, l, c.progress());
            }
            return;
        }
        String limit = place == null ? "" : place.limit();
        line(f, Tidepool.tr(place != null && place.doors().isPresent() && way == null ? "atlas.win.pick" : "atlas.win", c.name()) + (limit.isEmpty() ? "" : ". " + limit), EDGE, y, w * 0.7, GOLD, c.progress());
        double each = eachWay();
        Bar over = wayAt(mx, my);
        for (Bar b : Bar.values()) {
            List<String> more = new ArrayList<>();
            if (place != null) place.doors().ifPresent(d -> more.addAll(List.of(Tidepool.tr(key(b, d.way(b))) + ". " + why(b, d) + ".", "  " + how(b, d))));
            if (b == Bar.TRADE && route(c) != null) more.addAll(route(c).lines());
            for (String s : c.card()) if (b == Bar.SWAY && (s.startsWith("Influence") || s.contains("lean to you")) || b == Bar.FORCE && s.startsWith("Force")) more.add(s.strip());
            AtlasRace.Lead lead = c.leads().stream().filter(l -> l.bar() == b).findFirst().orElse(new AtlasRace.Lead(b, 0, "", 0, true));
            String next = place == null || place.steps().size() < 3 ? "" : place.steps().get(b.ordinal());
            if (!lead.yours()) {
                more.add(0, Tidepool.tr("atlas.race.they", lead.who(), b.displayName, lead.points()));
                next = Tidepool.tr("atlas.race.they.short", lead.who()) + (next.isEmpty() ? "" : ". " + next);
            }
            way(f, icon(b), b.displayName, lead.points(), next, EDGE + b.ordinal() * each, y + 15, each - 10, lead, more);
            if (b == way || b == over) f.box(EDGE + b.ordinal() * each, y + 38, each - 10, 1, b == way ? GOLD : SOFT);
        }
    }

    private static String icon(Bar b) { return switch (b) { case TRADE -> "coin"; case SWAY -> "heart_social"; case FORCE -> "banner"; }; }

    /** One bar of three: what it is, how full it is and by whom, and what fills it next. {@code lead} is null for your loyalty, which nobody else has a part in. */
    private void way(Fine f, String icon, String name, int full, String next, double px, double py, double room, @Nullable AtlasRace.Lead lead, List<String> more) {
        f.icon(icon, px, py);
        double from = px + 13, bar = from + font.width(name) + 6, number = font.width("" + full);
        f.say(Component.literal(name), from, py, WHITE, 0);
        int wide = (int) Math.min(110, px + room - bar - number - 8);
        if (wide >= 14 && lead == null) f.bar(6, bar, py + 2, wide, Fine.YOU, full / 100.0);
        else if (wide >= 14) AtlasMarks.bar(f, bar, py + 1, wide, lead.points() == 0 ? null : lead);
        f.say(Component.literal("" + full), wide >= 14 ? bar + wide + 6 : bar, py, WHITE, 0);
        if (mx >= px && mx < px + room && my >= py - 1 && my < py + 11 && !more.isEmpty()) tip = split(more);
        line(f, next, from, py + 12, px + room - from, SOFT, more);
    }

    /** What there is to say of a place that is no city: its line, and your own town's sheet. */
    private void plainly(Fine f) {
        double y = 24;
        for (String s : split(List.of(picked.line()))) {
            f.say(Component.literal(s), EDGE, y, SOFT, 0);
            y += 11;
        }
        if (picked.is() != Is.HALL) return;
        double at = EDGE, down = waysY() + 6;
        for (String s : atlas.sheet()) {
            if (at > EDGE && at + font.width(s) > w - EDGE) {
                at = EDGE;
                down += 12;
            }
            f.say(Component.literal(s.strip()), at, down + 6, WHITE, 0);
            at += font.width(s) + 16;
        }
    }

    // ---- the mouse and the keys -------------------------------------------------------------------------------------

    @Override
    public boolean mouseScrolled(double px, double py, double dx, double dy) {
        if (dy == 0) return false;
        double[] held = beside ? null : ground(px, py);
        double was = toFar;
        zoom(Math.pow(1.3, -dy));
        if (held != null && !beside && toFar != was) { // what the mouse is over stays under it
            double k = 1 - toFar / was;
            toX += (held[0] - toX) * k;
            toZ += (held[1] - toZ) * k;
            keepNear();
        }
        return true;
    }

    @Override
    public boolean mouseClicked(double px, double py, int button) {
        if (super.mouseClicked(px, py, button)) return true;
        if (button != 0) return false;
        pressed = true;
        dragged = false;
        pressX = px;
        pressY = py;
        return true;
    }

    @Override
    public dev.primordia.core.phone.Finger.Slide slide(double x, double y, double dx, double dy) {
        return Slides.covered(this, x, y) ? dev.primordia.core.phone.Finger.Slide.NONE : dev.primordia.core.phone.Finger.Slide.DRAG;
    }


    @Override
    public boolean mouseDragged(double px, double py, int button, double dx, double dy) {
        if (!pressed) return super.mouseDragged(px, py, button, dx, dy);
        if (!dragged && Math.hypot(px - pressX, py - pressY) > 3) {
            dragged = true;
            dx = px - pressX;
            dy = py - pressY;
        }
        if (dragged && !beside) {
            Lens l = lens();
            double blocks = far / l.focal(height);
            toX -= dx * blocks;
            toZ -= dy * blocks / Math.sin(l.tilt());
            keepNear();
            x = toX;
            z = toZ;
        }
        return true;
    }

    @Override
    public boolean mouseReleased(double px, double py, int button) {
        if (!pressed) return super.mouseReleased(px, py, button);
        pressed = false;
        if (walking()) {
            visitNext();
            return true;
        }
        Bar b = dragged ? null : wayAt(Fine.from(px), Fine.from(py));
        if (b != null) {
            way = b;
            PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.WAY, picked.x(), picked.z(), b.name()));
            return true;
        }
        if (dragged || beside) return true;
        if (placing) put(ground(px, py));
        else if (!writing) {
            AtlasRace.Nation n = marks.nation(font, Fine.from(px), Fine.from(py));
            Thing t = n != null ? null : under(lens(), Fine.from(px), Fine.from(py));
            if (n != null) choose(chosen != null && chosen.equals(n) ? null : n);
            else if (t == null && chosen != null) choose(null);
            else if (t != null && t == picked) closer();
            else pick(t);
        }
        return true;
    }

    /** A place is chosen: for a captain to guard, or to write a plan for. */
    private void put(@Nullable double[] at) {
        if (at == null) return;
        if (land.ground() != null) at = land.ground().meant(land.level(far), far, at[0], at[1]);
        pinX = (int) Math.round(at[0]);
        pinZ = (int) Math.round(at[1]);
        placing = false;
        if (captain == null) writing = true;
        else {
            PacketDistributor.sendToServer(new HeroActionPayload(HeroActionPayload.Action.DUTY, captain, (troops > 0 ? HeroPickPayload.LEAD + ":" + troops + ":" : "") + Duty.guard(pinX, pinZ).asked()));
            PacketDistributor.sendToServer(new WarMapPayload(WarMapPayload.AGAIN, 0, 0, ""));
            captain = null;
        }
        rebuildWidgets();
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if (writing && (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER)) {
            pin();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && (writing || placing)) {
            stopPlacing();
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && chosen != null) {
            choose(null);
            return true;
        }
        if (key == GLFW.GLFW_KEY_ESCAPE && beside) {
            back();
            return true;
        }
        if (super.keyPressed(key, scan, mods)) return true;
        if (writing) return false;
        if (minecraft.options.keyInventory.matches(key, scan)) {
            onClose();
            return true;
        }
        return false;
    }

    /** What it shows, for {@code AtlasShots}. */
    OpenAtlasPayload shown() { return atlas; }

    /** For the pictures: turned to a nation. */
    void show(AtlasNationPayload n) {
        beside = false;
        picked = null;
        chosen = atlas.tally().others().stream().filter(o -> o.name().equals(n.name())).findFirst().orElse(null);
        nation = new AtlasNation(n);
        rebuildWidgets();
    }

    /** For the pictures: the walk round the city it is beside, as a first look has it, or the end of that. */
    void show(int visit) {
        if (visit < 0 && walking()) endWalk();
        walk = visit;
        walkAt = 0;
        rebuildWidgets();
    }

    /** For the pictures ({@code CivShots}, {@code AtlasShots}): beside the closest met city, or back over the land. */
    void show(boolean card) {
        if (!card) {
            pick(null);
            back();
            return;
        }
        for (Thing t : things) if (city(t) != null && city(t).met()) {
            picked = t;
            closer();
            return;
        }
    }
}
